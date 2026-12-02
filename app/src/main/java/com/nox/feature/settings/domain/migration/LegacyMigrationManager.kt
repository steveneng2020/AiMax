package com.nox.feature.settings.domain.migration

import android.content.Context
import com.nox.core.util.FileLogger
import com.nox.feature.agent.data.local.database.AgentDatabase
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 旧包 `com.aigo` → 新包 `com.aimax` 的一次性全量迁移。
 *
 * 文件操作全部在 root 下用 shell 完成：
 * 1. 旧包目录属于另一个 uid，本进程直接 `File` 读会被 SELinux 拒绝；
 * 2. 复制后必须把属主改成本包 uid 并恢复 SELinux 上下文，否则新包起来仍读不到。
 *
 * 为什么要两段式：复制会整体替换本进程正在使用的数据库与 prefs，必须先把本进程停掉。
 * 所以脚本把复制做完、写下状态文件、再 `am force-stop` 本包；下次启动由
 * [LegacyMigrationFinalizer] 读状态文件，完成路径重写与结果上报。
 * 脚本参数全部来自 [LegacyMigrationContract] 与本包包名，不拼接用户输入。
 */
@Singleton
class LegacyMigrationManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val runner: LegacyMigrationRunner
) {
    companion object {
        private const val TAG = "LegacyMigration"
        private const val SCHEMA_VERSION = AgentDatabase.SCHEMA_VERSION
        private const val MIGRATE_TIMEOUT_MS = 15 * 60 * 1000L

        /** 跨进程传递迁移结果：脚本写、下次启动读。放 /data/local/tmp 是因为它不属于任何一个包。 */
        const val STATUS_FILE = "/data/local/tmp/aimax-migrate.status"

        /** 迁移进行中的标记（本包私有），用于下次启动判断是否走收尾。 */
        const val PENDING_MARKER = "legacy-migration-pending"
    }

    private val newDataDir: String get() = "/data/user/0/${context.packageName}"

    /** 上一次尝试留下的现场；下次迁移前会整体删除重建。 */
    private val backupDir: String get() = "$newDataDir.migrate-backup"

    /** 迁移只能在改名后的新包里执行。 */
    private fun targetProblem(): String? = when {
        context.packageName == LegacyMigrationContract.LEGACY_PACKAGE ->
            "当前运行的是旧包 ${LegacyMigrationContract.LEGACY_PACKAGE}，不能自我迁移"
        context.packageName != "com.aimax" ->
            "当前包名 ${context.packageName} 不是预期的 com.aimax，拒绝执行"
        else -> null
    }

    private val header: String
        get() = """
            set -eu
            PATH=/system/bin:/system/xbin
            LEGACY='${LegacyMigrationContract.LEGACY_DATA_DIR}'
            TARGET='$newDataDir'
            WORK='${LegacyMigrationContract.LEGACY_WORK_DIR}'
            WORK_NEW='${LegacyMigrationContract.LEGACY_WORK_DIR_TARGET}'
            BACKUP='$backupDir'
            STATUS='$STATUS_FILE'
            step() { echo "STEP $1"; }
            kv() { echo "$1=$2"; }
        """.trimIndent()

    /** 读取旧包的安装信息与数据规模，供界面展示与风险判断。 */
    suspend fun inspect(): Result<LegacyMigrationContract.LegacySnapshot> =
        withContext(Dispatchers.IO) {
            targetProblem()?.let { return@withContext Result.failure(IllegalStateException(it)) }
            if (!runner.isRootAvailable()) {
                return@withContext Result.failure(
                    IllegalStateException("没有可用的 root，无法读取旧包数据")
                )
            }
            // 先定通道：KernelSU 系默认命名空间里看不到别的包，直接跑会得到假阴性。
            val (channel, notes) = runner.detectChannel()
            val script = """
                $header
                step inspect
                kv SU_UID "$(id -u)"
                kv LEGACY_DIR "$([ -d "${'$'}LEGACY" ] && echo yes || echo no)"
                kv WORK_DIR "$([ -d "${'$'}WORK" ] && echo yes || echo no)"
                if [ ! -d "${'$'}LEGACY" ]; then
                  echo PACKAGE_DIR_MISSING
                  exit 0
                fi
                kv DATA_KB "$(du -sk "${'$'}LEGACY" 2>/dev/null | cut -f1)"
                TARGET_FREE=$(df -k "${'$'}TARGET" 2>/dev/null | tail -1 | awk '{print ${'$'}4}')
                kv TARGET_FREE_KB "${'$'}{TARGET_FREE:-0}"
                for d in ${LegacyMigrationContract.COPY_DIRS.joinToString(" ")}; do
                  if [ -d "${'$'}LEGACY/${'$'}d" ]; then
                    kv "SIZE_${'$'}d" "$(du -sk "${'$'}LEGACY/${'$'}d" 2>/dev/null | cut -f1)"
                  fi
                done
                # 容器 rootfs 里可重建的大目录：单独算体积，供界面告知会跳过多少。
                for r in "${'$'}LEGACY"/files/rootfs*; do
                  [ -d "${'$'}r" ] || continue
                  base=$(basename "${'$'}r")
                  kv "SIZE_${'$'}base" "$(du -sk "${'$'}r" 2>/dev/null | cut -f1)"
                done
                DB="${'$'}LEGACY/databases/nox_agent_db"
                if [ -f "${'$'}DB" ]; then
                  kv DB_BYTES "$(stat -c %s "${'$'}DB")"
                  kv DB_SCHEMA "$(head -c 64 "${'$'}DB" | od -An -tu4 -j60 -N4 2>/dev/null | tr -d ' ')"
                  # 把库拷到本包目录（不拷 -wal/-shm，只要计数）：
                  # 宿主机没有 sqlite3，本包有 SQLite，计数交给 Kotlin 做。
                  mkdir -p "${'$'}TARGET/.legacy-inspect" 2>/dev/null
                  cp "${'$'}DB" "${'$'}TARGET/.legacy-inspect/nox_agent_db" 2>/dev/null && \
                    echo DB_STAGED
                fi
                [ -d "${'$'}WORK" ] && echo WORK_DIR_EXISTS
                [ -d "${'$'}WORK_NEW" ] && echo WORK_TARGET_EXISTS
                for p in ${LegacyMigrationContract.WORK_DIR_CANDIDATES.joinToString(" ")}; do
                  if [ -d "${'$'}p" ]; then echo "WORK_FOUND=${'$'}p"; fi
                done
                echo INSPECT_DONE
            """.trimIndent()
            val result = runner.run(channel, script)
            if (result.output.contains("PACKAGE_DIR_MISSING")) {
                return@withContext Result.success(
                    LegacyMigrationContract.LegacySnapshot(
                        installed = false,
                        channel = channel.label,
                        diagnostics = notes,
                        foundWorkDirs = result.output.lineSequence()
                            .filter { it.startsWith("WORK_FOUND=") }
                            .map { it.removePrefix("WORK_FOUND=").trim() }
                            .filter { it.isNotEmpty() }
                            .toList(),
                    )
                )
            }
            if (!result.ok || !result.output.contains("INSPECT_DONE")) {
                return@withContext Result.failure(
                    IllegalStateException(
                        "检查旧包失败（${channel.label}，退出码 ${result.exitCode}）：" +
                            result.output.take(400)
                    )
                )
            }
            val map = parsePairs(result.output)
            val found = result.output.lineSequence()
                .filter { it.startsWith("WORK_FOUND=") }
                .map { it.removePrefix("WORK_FOUND=").trim() }
                .filter { it.isNotEmpty() }
                .toList()
            // 各项体积：SIZE_<name>（KB）。用于界面展示与判断跳过什么。
            val sizes = map.entries
                .filter { it.key.startsWith("SIZE_") }
                .associate { it.key.removePrefix("SIZE_") to (it.value.toLongOrNull() ?: 0L) }
            val dbBytes = map["DB_BYTES"]?.toLongOrNull() ?: 0L
            // 计数用 App 自己的 SQLite 读算：宿主机没有 sqlite3，grep 数不准（会数到触发器 SQL）。
            val (sessions, providers) = countLegacyRows()
            Result.success(
                LegacyMigrationContract.LegacySnapshot(
                    installed = true,
                    dataBytes = map["DATA_KB"]?.toLongOrNull()?.times(1024) ?: 0L,
                    databaseBytes = dbBytes,
                    sessionCount = sessions,
                    providerCount = providers,
                    schemaVersion = map["DB_SCHEMA"]?.toIntOrNull() ?: -1,
                    workDirExists = result.output.contains("WORK_DIR_EXISTS"),
                    workDirTargetExists = result.output.contains("WORK_TARGET_EXISTS"),
                    channel = channel.label,
                    diagnostics = notes,
                    foundWorkDirs = found,
                    sizeBreakdown = sizes,
                    targetFreeBytes = (map["TARGET_FREE_KB"]?.toLongOrNull() ?: 0L) * 1024,
                )
            )
        }

    /**
     * 执行迁移并停掉本进程。
     *
     * 返回 success 表示脚本已把数据就位；真正的核对在下次启动由 [LegacyMigrationFinalizer] 完成。
     * 顺序：停旧包 → 归档新包空数据 → 复制 → 改属主与上下文 → 改名工作目录 → 写状态 → 停本包。
     *
     * @param includeRootfs 是否连容器 rootfs（可达 20+ GB）一起搬。
     *   默认不搬：新包首启会自建，旧容器里的开发环境可事后单独拷。
     */
    suspend fun migrate(
        snapshot: LegacyMigrationContract.LegacySnapshot,
        workDirRename: Boolean = true,
        includeRootfs: Boolean = false
    ): Result<Unit> = withContext(Dispatchers.IO) {
        targetProblem()?.let { return@withContext Result.failure(IllegalStateException(it)) }
        if (!snapshot.installed) {
            return@withContext Result.failure(
                IllegalStateException(
                    "旧包 ${LegacyMigrationContract.LEGACY_PACKAGE} 未安装，没有可迁移的数据"
                )
            )
        }
        // schema 未知（-1，Android 上没有 sqlite3）时不拦：Room 自己会校验并报错。
        if (snapshot.schemaVersion in 1..Int.MAX_VALUE && snapshot.schemaVersion > SCHEMA_VERSION) {
            return@withContext Result.failure(
                IllegalStateException(
                    "旧库 schema=${snapshot.schemaVersion} 高于当前 $SCHEMA_VERSION，拒绝降级迁移"
                )
            )
        }

        if (snapshot.targetFreeBytes > 0 &&
            snapshot.dataBytes > 0 &&
            snapshot.targetFreeBytes < snapshot.dataBytes
        ) {
            return@withContext Result.failure(
                IllegalStateException(
                    "目标分区可用 ${snapshot.targetFreeBytes / (1024 * 1024)} MB，" +
                        "不足以容纳旧包数据 ${snapshot.dataBytes / (1024 * 1024)} MB；" +
                        "请先清理空间后重新检查"
                )
            )
        }

        // 先留标记：即使脚本中途崩，下次启动也能提示「迁移未完成」。
        runCatching {
            File(context.filesDir, PENDING_MARKER).writeText(
                "started=${System.currentTimeMillis()}\n"
            )
        }

        val copyList = LegacyMigrationContract.COPY_DIRS.joinToString(" ")
        val staleList = LegacyMigrationContract.STALE_DIRS.joinToString(" ")
        val filesKeep = LegacyMigrationContract.FILES_KEEP.joinToString(" ")
        val script = """
            $header
            workDirRename=${if (workDirRename) "true" else "false"}
            includeRootfs=${if (includeRootfs) "true" else "false"}
            step stop
            am force-stop ${LegacyMigrationContract.LEGACY_PACKAGE} || true

            step guard
            [ -d "${'$'}LEGACY" ] || { echo 'ERR legacy missing'; exit 11; }
            [ "${'$'}TARGET" != "${'$'}LEGACY" ] || { echo 'ERR target equals legacy'; exit 12; }

            step backup
            rm -rf "${'$'}BACKUP"
            mkdir -p "${'$'}BACKUP"

            step detach
            for d in $staleList; do
              if [ -e "${'$'}TARGET/${'$'}d" ]; then
                mv "${'$'}TARGET/${'$'}d" "${'$'}BACKUP/${'$'}d"
              fi
            done

            # cp -a 在部分 SELinux 环境会因无法保留属性失败，退回 cp -r。
            step copy
            for d in $copyList; do
              if [ -e "${'$'}LEGACY/${'$'}d" ]; then
                cp -a "${'$'}LEGACY/${'$'}d" "${'$'}TARGET/${'$'}d" 2>/dev/null || \
                  cp -r "${'$'}LEGACY/${'$'}d" "${'$'}TARGET/${'$'}d" || { echo "ERR copy ${'$'}d"; exit 13; }
                echo "COPIED ${'$'}d"
              fi
            done

            # files 只搬应用数据；rootfs* 是容器系统（20+ GB），由界面选项决定。
            step copyfiles
            mkdir -p "${'$'}TARGET/files"
            for f in $filesKeep; do
              if [ -e "${'$'}LEGACY/files/${'$'}f" ]; then
                cp -a "${'$'}LEGACY/files/${'$'}f" "${'$'}TARGET/files/${'$'}f" 2>/dev/null || \
                  cp -r "${'$'}LEGACY/files/${'$'}f" "${'$'}TARGET/files/${'$'}f" || { echo "ERR copy files/${'$'}f"; exit 14; }
                echo "COPIED files/${'$'}f"
              fi
            done
            if [ "${'$'}{includeRootfs:-false}" = "true" ]; then
              for r in "${'$'}LEGACY"/files/rootfs*; do
                [ -d "${'$'}r" ] || continue
                name=$(basename "${'$'}r")
                cp -a "${'$'}r" "${'$'}TARGET/files/${'$'}name" 2>/dev/null || \
                  cp -r "${'$'}r" "${'$'}TARGET/files/${'$'}name" || { echo "ERR copy ${'$'}name"; exit 15; }
                echo "COPIED ${'$'}name"
              done
            else
              echo ROOTFS_SKIPPED
            fi


            step own
            NEW_UID=$(stat -c %u "${'$'}TARGET")
            NEW_GID=$(stat -c %g "${'$'}TARGET")
            chown -R "${'$'}NEW_UID:${'$'}NEW_GID" "${'$'}TARGET"
            restorecon -R "${'$'}TARGET" 2>/dev/null || true

            step workdir
            if [ "${'$'}{workDirRename:-true}" != "true" ]; then
              echo WORK_SKIPPED
            elif [ -d "${'$'}WORK" ] && [ ! -d "${'$'}WORK_NEW" ]; then
              mv "${'$'}WORK" "${'$'}WORK_NEW"
              echo WORK_RENAMED
            elif [ -d "${'$'}WORK_NEW" ]; then
              echo WORK_TARGET_EXISTS_SKIP
            else
              echo WORK_MISSING
            fi

            step stat
            PLUGINS=$(ls -1 "${'$'}TARGET/files/nox/plugins/installed" 2>/dev/null | wc -l)
            SKILLS=$(ls -1 "${'$'}TARGET/files/nox/skills" 2>/dev/null | wc -l)
            {
              echo "RESULT=OK"
              kv PLUGINS "${'$'}PLUGINS"
              kv SKILLS "${'$'}SKILLS"
              kv WORK_ACTION "$( [ -d "${'$'}WORK_NEW" ] && echo renamed || echo none )"
            } > "${'$'}STATUS"
            chmod 0644 "${'$'}STATUS"
            echo MIGRATE_DONE

            step restart
            am force-stop ${context.packageName} || true
        """.trimIndent()

        // 复用检查阶段选定的通道：当时能看见旧包目录，执行阶段才可能看得见。
        val channel = LegacyMigrationRunner.Channel.entries
            .firstOrNull { it.label == snapshot.channel }
        if (channel == null) {
            return@withContext Result.failure(
                IllegalStateException("未识别检查时的执行通道（${snapshot.channel}），请重新检查后再迁移")
            )
        }
        val result = runner.run(channel, script, MIGRATE_TIMEOUT_MS)
        // 脚本最后一步会杀掉本进程，通常拿不到返回；拿到输出但没有 MIGRATE_DONE 说明中途失败。
        if (!result.output.contains("MIGRATE_DONE")) {
            FileLogger.e(TAG, "迁移脚本失败：${result.output.take(1500)}")
            runCatching { File(context.filesDir, PENDING_MARKER).delete() }
            return@withContext Result.failure(
                IllegalStateException(
                    "迁移失败（退出码 ${result.exitCode}）：${result.output.take(600)}"
                )
            )
        }
        Result.success(Unit)
    }

    /**
     * 用本包进程的 SQLite 读旧库副本，精确数会话与供应商。
     *
     * 宿主机没有 `sqlite3`，而 `grep` 会把触发器/建表语句里的
     * `INSERT INTO chat_sessions` 一起数进去，得出虚假的小数字。
     */
    private fun countLegacyRows(): Pair<Int, Int> {
        val staged = File(File(context.filesDir.parentFile, "io"), "x")
        // 库暂存在本包数据目录下，由 migrate 脚本的 target 路径写入。
        val dir = File(context.filesDir, "../.legacy-inspect").canonicalFile
        val db = File(dir, "nox_agent_db")
        if (!db.isFile || db.length() <= 0L) return -1 to -1
        return runCatching {
            android.database.sqlite.SQLiteDatabase.openDatabase(
                db.absolutePath, null, android.database.sqlite.SQLiteDatabase.OPEN_READONLY
            ).use { db0 ->
                fun count(table: String, where: String = ""): Int =
                    db0.rawQuery("SELECT count(*) FROM $table $where", null).use { c ->
                        if (c.moveToFirst()) c.getInt(0) else -1
                    }
                val sessions = count("chat_sessions", "WHERE deletedAt IS NULL")
                val providers = count("ai_providers")
                sessions to providers
            }
        }.getOrElse { -1 to -1 }
            .also { runCatching { db.delete() } }
    }

    private fun parsePairs(output: String): Map<String, String> = output.lineSequence()
        .mapNotNull { line ->
            val i = line.indexOf('=')
            if (i <= 0) null else line.substring(0, i) to line.substring(i + 1)
        }
        .toMap()
}
