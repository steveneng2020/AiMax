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

        /** 旧库副本目录名（本包 cacheDir 下）。 */
        private const val INSPECT_DIR_NAME = "legacy-inspect"

        /** 跨进程传递迁移结果：脚本写、下次启动读。放 /data/local/tmp 是因为它不属于任何一个包。 */
        const val STATUS_FILE = "/data/local/tmp/aimax-migrate.status"

        /** 迁移进行中的标记（本包私有），用于下次启动判断是否走收尾。 */
        const val PENDING_MARKER = "legacy-migration-pending"
    }

    private val newDataDir: String get() = "/data/user/0/${context.packageName}"

    /** 上一次尝试留下的现场；下次迁移前会整体删除重建。 */
    private val backupDir: String get() = "$newDataDir.migrate-backup"

    /**
     * 检查阶段临时存放旧库副本的目录（本包 cacheDir）。
     *
     * 放 cacheDir 而不是 filesDir：属主天然是本包，root 复制进去后进程直接可读，
     * 不必再 chown；且系统清理缓存时自动回收，不会留下垃圾。
     */
    private val inspectDir: String get() = File(context.cacheDir, INSPECT_DIR_NAME).absolutePath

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
            INSPECT='$inspectDir'
            INSPECT_ERR='$inspectDir.err'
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
                  # SQLite 头部偏移 60 的 user_version 是**大端**存储。
                  # 用 -tu4（本机小端）会把 74 读成 0x4A000000=1241513984，
                  # 于是被误判成「旧库 schema 远高于当前」而拒绝迁移。
                  # 直接按字节取：od -An -tu1 后按 大端 高位拼回去。
                  kv DB_SCHEMA "$(od -An -tu1 -j60 -N4 "${'$'}DB" 2>/dev/null | tr -s ' ' | sed 's/^ //' | awk '{print ${'$'}1*16777216 + ${'$'}2*65536 + ${'$'}3*256 + ${'$'}4}')"
                  # 宿主机没有 sqlite3，本包有 SQLite：把库拷到 cacheDir 让 Kotlin 精确计数。
                  # 必须 chown/chmod：root 复制出来的文件属主是 root、权限 600，
                  # 本包进程读不了，会静默退化成「读不到」。
                  APP_UID=$(stat -c %u "${'$'}TARGET" 2>/dev/null || echo 0)
                  mkdir -p "${'$'}INSPECT" 2>"${'$'}INSPECT_ERR" || true
                  if cp "${'$'}DB" "${'$'}INSPECT/nox_agent_db" 2>"${'$'}INSPECT_ERR"; then
                    # -wal/-shm 一并带上，否则最近写入的行看不到
                    [ -f "${'$'}{DB}-wal" ] && cp "${'$'}{DB}-wal" "${'$'}INSPECT/nox_agent_db-wal" 2>/dev/null || true
                    [ -f "${'$'}{DB}-shm" ] && cp "${'$'}{DB}-shm" "${'$'}INSPECT/nox_agent_db-shm" 2>/dev/null || true
                    chown -R "${'$'}APP_UID:${'$'}APP_UID" "${'$'}INSPECT" 2>/dev/null || true
                    chmod -R 0700 "${'$'}INSPECT" 2>/dev/null || true
                    chmod 0600 "${'$'}INSPECT"/* 2>/dev/null || true
                    echo DB_STAGED
                    echo "INSPECT_OWNER=$(stat -c %u "${'$'}INSPECT/nox_agent_db" 2>/dev/null || echo '?')"
                  else
                    echo "DB_COPY_FAILED=$(head -c 200 "${'$'}INSPECT_ERR" 2>/dev/null | tr '\n' ' ')"
                  fi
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
            val (sessions, providers, countError) = countLegacyRows()
            val diag = notes + buildList {
                countError?.let { add("计数：$it") }
                result.output.lineSequence()
                    .firstOrNull { it.startsWith("DB_COPY_FAILED=") }
                    ?.let { add(it.removePrefix("DB_COPY_FAILED=")) }
                result.output.lineSequence()
                    .firstOrNull { it.startsWith("INSPECT_OWNER=") }
                    ?.let { add("旧库副本属主 uid=${it.removePrefix("INSPECT_OWNER=")}") }
            }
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
                    diagnostics = diag,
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
            step guard
            [ -d "${'$'}LEGACY" ] || { echo 'ERR legacy missing'; exit 11; }
            [ "${'$'}TARGET" != "${'$'}LEGACY" ] || { echo 'ERR target equals legacy'; exit 12; }

            # Room 的 WAL 仍在写目标 databases：边写边替换会把新库覆盖成损坏状态，
            # 若边写边替换，新库会被旧 WAL 覆盖成损坏状态。
            # 先停旧包，避免它在我们复制期间继续写库。
            step stop
            am force-stop ${LegacyMigrationContract.LEGACY_PACKAGE} || true

            # 复制到暂存区而不是直接盖到目标：中途失败时目标仍是完整的旧数据。
            step stage
            STAGE="${'$'}TARGET.migrate-stage"
            rm -rf "${'$'}STAGE"
            mkdir -p "${'$'}STAGE" || { echo 'ERR stage mkdir'; exit 21; }

            # cp -a 在部分 SELinux 环境会因无法保留属性失败，退回 cp -r。
            for d in $copyList; do
              [ -e "${'$'}LEGACY/${'$'}d" ] || continue
              cp -a "${'$'}LEGACY/${'$'}d" "${'$'}STAGE/${'$'}d" 2>/dev/null || \
                cp -r "${'$'}LEGACY/${'$'}d" "${'$'}STAGE/${'$'}d" || { echo "ERR copy ${'$'}d"; exit 22; }
              echo "COPIED ${'$'}d"
            done

            # files 只搬应用数据；rootfs* 是容器系统（20+ GB），由界面选项决定。
            mkdir -p "${'$'}STAGE/files"
            for f in $filesKeep; do
              [ -e "${'$'}LEGACY/files/${'$'}f" ] || continue
              cp -a "${'$'}LEGACY/files/${'$'}f" "${'$'}STAGE/files/${'$'}f" 2>/dev/null || \
                cp -r "${'$'}LEGACY/files/${'$'}f" "${'$'}STAGE/files/${'$'}f" || { echo "ERR copy files/${'$'}f"; exit 23; }
              echo "COPIED files/${'$'}f"
            done
            if [ "${'$'}{includeRootfs:-false}" = "true" ]; then
              for r in "${'$'}LEGACY"/files/rootfs*; do
                [ -d "${'$'}r" ] || continue
                name=$(basename "${'$'}r")
                cp -a "${'$'}r" "${'$'}STAGE/files/${'$'}name" 2>/dev/null || \
                  cp -r "${'$'}r" "${'$'}STAGE/files/${'$'}name" || { echo "ERR copy ${'$'}name"; exit 24; }
                echo "COPIED ${'$'}name"
              done
            else
              echo ROOTFS_SKIPPED
            fi

            # 暂存区校验：库文件必须存在且非空，否则不动目标。
            SDB="${'$'}STAGE/databases/nox_agent_db"
            [ -s "${'$'}SDB" ] || { echo 'ERR staged db missing'; exit 25; }
            NEW_UID=$(stat -c %u "${'$'}TARGET" 2>/dev/null || echo 0)
            NEW_GID=$(stat -c %g "${'$'}TARGET" 2>/dev/null || echo 0)
            chown -R "${'$'}NEW_UID:${'$'}NEW_GID" "${'$'}STAGE" 2>/dev/null || true

            step swap
            # 先把目标里将被替换的项移入备份（只移不删，可回滚）。
            # 旧备份不能直接删：上一轮成功迁移的唯一回滚点就是它，删了就没有退路。
            # 留一份 .prev，再旧的才清。
            if [ -d "${'$'}BACKUP" ]; then
              rm -rf "${'$'}BACKUP.prev"
              mv "${'$'}BACKUP" "${'$'}BACKUP.prev" 2>/dev/null || rm -rf "${'$'}BACKUP"
            fi
            mkdir -p "${'$'}BACKUP" || { echo 'ERR backup mkdir'; exit 31; }
            for d in $staleList; do
              if [ -e "${'$'}TARGET/${'$'}d" ]; then
                mv "${'$'}TARGET/${'$'}d" "${'$'}BACKUP/${'$'}d" || { echo "ERR backup ${'$'}d"; exit 32; }
              fi
            done
            # 就位：暂存区里有的项逐个搬进目标
            for d in $staleList; do
              if [ -e "${'$'}STAGE/${'$'}d" ]; then
                mv "${'$'}STAGE/${'$'}d" "${'$'}TARGET/${'$'}d" || { echo "ERR install ${'$'}d"; exit 33; }
              fi
            done
            # files 是合并而非整体替换：容器 rootfs 等未迁移内容必须保留。
            # 目标里的同名项先移进备份再装新的，不能直接 rm -rf——中途失败会永久丢数据。
            if [ -d "${'$'}STAGE/files" ]; then
              mkdir -p "${'$'}TARGET/files" "${'$'}BACKUP/files"
              for f in $(ls -1 "${'$'}STAGE/files" 2>/dev/null); do
                if [ -e "${'$'}TARGET/files/${'$'}f" ]; then
                  mv "${'$'}TARGET/files/${'$'}f" "${'$'}BACKUP/files/${'$'}f" || { echo "ERR backup files/${'$'}f"; exit 35; }
                fi
                mv "${'$'}STAGE/files/${'$'}f" "${'$'}TARGET/files/${'$'}f" || { echo "ERR install files/${'$'}f"; exit 34; }
              done
            fi
            rm -rf "${'$'}STAGE"

            step own
            NEW_UID=$(stat -c %u "${'$'}TARGET")
            NEW_GID=$(stat -c %g "${'$'}TARGET")
            for d in $staleList; do
              [ -e "${'$'}TARGET/${'$'}d" ] && chown -R "${'$'}NEW_UID:${'$'}NEW_GID" "${'$'}TARGET/${'$'}d" 2>/dev/null || true
            done
            restorecon -R "${'$'}TARGET/databases" "${'$'}TARGET/shared_prefs" "${'$'}TARGET/files" 2>/dev/null || true

            step workdir
            if [ "${'$'}{workDirRename:-true}" != "true" ]; then
              echo WORK_SKIPPED
            elif [ -d "${'$'}WORK" ] && [ ! -d "${'$'}WORK_NEW" ]; then
              mv "${'$'}WORK" "${'$'}WORK_NEW" && echo WORK_RENAMED || echo WORK_RENAME_FAILED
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
              kv SESSIONS "$(ls -1 "${'$'}TARGET/databases" 2>/dev/null | wc -l)"
              kv WORK_ACTION "$( [ -d "${'$'}WORK_NEW" ] && echo renamed || echo none )"
              kv BACKUP_PATH "${'$'}BACKUP"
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
    /**
     * 用本包进程的 SQLite 读旧库副本，精确数会话与供应商。
     *
     * 失败时**不吞异常**：返回具体原因，界面直接展示。
     * 之前统一返回 `-1 to -1`，页面只显示「—」，无法区分「文件没拷过来」
     * 「属主不对读不了」「表名不存在」，导致同一个问题反复试错。
     */
    private fun countLegacyRows(): Triple<Int, Int, String?> {
        val dir = File(context.cacheDir, INSPECT_DIR_NAME)
        val db = File(dir, "nox_agent_db")
        if (!db.isFile) {
            return Triple(
                -1, -1,
                "旧库副本不存在：${db.absolutePath}（root 复制阶段未成功，dir exists=${dir.exists()}）"
            )
        }
        if (db.length() <= 0L) return Triple(-1, -1, "旧库副本为空：${db.length()} 字节")
        if (!db.canRead()) return Triple(-1, -1, "旧库副本不可读（属主/权限问题）：${db.absolutePath}")
        return runCatching {
            android.database.sqlite.SQLiteDatabase.openDatabase(
                db.absolutePath, null, android.database.sqlite.SQLiteDatabase.OPEN_READONLY
            ).use { conn ->
                fun count(table: String): Int =
                    conn.rawQuery("SELECT count(*) FROM $table", null).use { c ->
                        if (c.moveToFirst()) c.getInt(0) else -1
                    }
                // 不加 WHERE：旧库未必有 deletedAt 这类列，加了会让整条查询抛异常，
                // 把「读不到」误报成「0 个会话」。
                Triple(count("chat_sessions"), count("ai_providers"), null as String?)
            }
        }.getOrElse { e ->
            Triple(-1, -1, "读取旧库失败：${e.javaClass.simpleName}: ${e.message}")
        }.also {
            // 副本用完即删：里面是完整聊天记录，不该长期留在 cacheDir。
            runCatching {
                dir.listFiles()?.forEach { f -> f.delete() }
                dir.delete()
            }
        }
    }

    private fun parsePairs(output: String): Map<String, String> = output.lineSequence()
        .mapNotNull { line ->
            val i = line.indexOf('=')
            if (i <= 0) null else line.substring(0, i) to line.substring(i + 1)
        }
        .toMap()
}
