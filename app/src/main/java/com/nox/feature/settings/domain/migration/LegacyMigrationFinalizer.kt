package com.nox.feature.settings.domain.migration

import android.content.Context
import com.nox.core.util.FileLogger
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 迁移收尾：在迁移脚本停掉进程后的下一次启动执行。
 *
 * 做四件事：
 * 1. 修正本包数据目录属主（从旧包 `cp -a` 过来会带旧 uid，新包读不了）；
 * 2. 读新包 `filesDir/legacy-migration.status`，确认复制真的成功；
 * 3. 把数据库里指向旧工作目录的 `workspacePath` 改成新目录（仅在真改过名时才做）；
 * 4. 清理标记文件，并把结果留给设置页展示。
 *
 * 为什么不在迁移当次做完：那时本进程的 Room 连接正指着即将被替换的库文件，
 * 先写路径会把事务写进旧库，复制完就丢了。
 */
@Singleton
class LegacyMigrationFinalizer @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val pathRewriter: LegacyPathRewriter,
    private val manager: LegacyMigrationManager
) {
    private companion object {
        const val TAG = "LegacyMigration"
        const val RESULT_FILE = "legacy-migration-result"
    }

    /** 上次启动是否刚完成迁移；供设置页展示一次。 */
    fun pendingMarker(): File = File(context.filesDir, LegacyMigrationManager.PENDING_MARKER)

    fun lastResult(): String? = runCatching {
        File(context.filesDir, RESULT_FILE).takeIf { it.isFile }?.readText()
    }.getOrNull()

    fun clearLastResult() {
        runCatching { File(context.filesDir, RESULT_FILE).delete() }
    }

    /**
     * 若存在待收尾标记则执行收尾。返回 true 表示本次启动完成了一次迁移收尾。
     * 幂等：没有标记时什么都不做。
     */
    suspend fun finalizeIfNeeded(): Boolean = withContext(Dispatchers.IO) {
        val marker = pendingMarker()
        if (!marker.isFile) return@withContext false

        val statusFile = File(context.filesDir, LegacyMigrationContract.STATUS_FILE_NAME)
        val status = runCatching {
            statusFile.takeIf { it.isFile }?.readText()
        }.getOrNull()
        if (status == null) {
            // 标记在、状态文件不在：脚本没跑到写状态那步，按失败处理并保留现场。
            FileLogger.w(TAG, "迁移标记存在但状态文件缺失，保留现场待人工确认")
            marker.delete()
            writeResult(
                "迁移未完成：未找到状态文件 ${statusFile.absolutePath}，" +
                    "数据可能已部分复制，请检查 " +
                    "/data/user/0/${context.packageName}.migrate-backup"
            )
            return@withContext true
        }

        val map = status.lineSequence()
            .mapNotNull { line ->
                val i = line.indexOf('=')
                if (i <= 0) null else line.substring(0, i) to line.substring(i + 1)
            }
            .toMap()
        if (map["RESULT"] != "OK") {
            marker.delete()
            writeResult("迁移未完成：脚本报告 ${map["RESULT"] ?: "未知状态"}")
            return@withContext true
        }

        // 关键一步：修正旧工作目录的引用。失败不回滚数据，只报告。
        // 只有在脚本真的改过名（WORK_ACTION=renamed）时才改库里的路径，
        // 否则会把用户本来正确指向 AiGo开发 的会话全改成 AiMax开发。
        val rewrite = if (map["WORK_ACTION"] == "renamed") {
            pathRewriter.rewrite()
        } else {
            LegacyPathRewriter.Result(0, emptyList())
        }
        val summary = buildString {
            append("迁移完成：插件 ")
            append(map["PLUGINS"] ?: "?")
            append("、技能 ")
            append(map["SKILLS"] ?: "?")
            append("、数据库 ")
            append(formatBytes(map["DB_BYTES"]?.toLongOrNull() ?: 0L))
            when (map["WORK_ACTION"]) {
                "renamed" -> {
                    append("；工作目录已改名 ")
                    append(LegacyMigrationContract.LEGACY_WORK_DIR_TARGET)
                    append("；重写会话路径 ")
                    append(rewrite.sessions)
                    append(" 条")
                }
                else -> append("；工作目录未改名（旧包仍在用）")
            }
            rewrite.problems.forEach { append("；").append(it) }
        }
        writeResult(summary)
        marker.delete()
        runCatching { statusFile.delete() }
        FileLogger.i(TAG, summary)
        true
    }

    /**
     * 启动时自愈：修正本包自己的数据目录属主。
     *
     * 2026-12-02 实测事故：迁移脚本对 `files` 下的项只做了 restorecon 没做 chown，
     * 而它们是用 `cp -a` 从旧包复制的，**保留了旧包 uid 10696**；
     * 新包 uid 10664 读不了自己的文件：
     *
     *   FileNotFoundException: /data/user/0/com.aimax/files/datastore/
     *     container_prefs.preferences_pb: open failed: EACCES (Permission denied)
     *
     * 应用一启动就崩，用户连设置页都进不去，无法手动自救。
     * 所以必须在 Application.onCreate 最早期修，而且不依赖任何设置页开关。
     *
     * 正常情况（自己能读）探针直接返回 null，不付任何代价。
     *
     * @return 修好了返回提示，无需修复或失败返回 null。
     */
    suspend fun repairOwnDataOwnershipIfNeeded(): String? = withContext(Dispatchers.IO) {
        val probe = File(context.filesDir, "datastore").takeIf { it.isDirectory }
            ?: File(context.filesDir, "nox")
        if (probe != null && probe.canRead() && probe.list() != null) return@withContext null

        if (!manager.isRootAvailable()) {
            FileLogger.w(TAG, "数据目录不可读且无 root，无法自愈：${probe?.absolutePath}")
            return@withContext null
        }
        val result = manager.repairOwnDataOwnership()
        result.onFailure { FileLogger.w(TAG, "修正数据目录属主失败：${it.message}") }
        // 修完直接验证一次，避免「命令跑了但没生效」被当成成功。
        val healed = probe == null || (probe.canRead() && probe.list() != null)
        if (!healed) {
            FileLogger.w(TAG, "属主修正后仍不可读：${probe?.absolutePath}")
        }
        result.getOrNull()?.plus(if (healed) "（已验证可读）" else "（修正后仍不可读）")
    }

    /**
     * 启动时自愈：如果上一轮迁移把工作目录改走了，而旧包 `com.aigo` 还装着，
     * 那旧包现在启动就会崩（它所有路径配置都还指向旧名）。这里主动把目录改回去。
     *
     * 为什么放启动时做而不是等用户在设置页点：用户根本打不开旧包去找这个按钮。
     * 修完不动任何数据，只是把目录名恢复原状。
     *
     * @return 修好了返回提示文案，无需修复或修复失败返回 null。
     */
    suspend fun repairRenamedWorkDirIfNeeded(): String? = withContext(Dispatchers.IO) {
        // 只在确实是被改走的情况下动手：探测一次，代价是一次 root 脚本。
        val snapshot = manager.inspect().getOrNull() ?: return@withContext null
        if (!snapshot.needsWorkDirRepair) return@withContext null
        val result = manager.repairWorkDirRename()
        val message = result.getOrElse { error ->
            FileLogger.w(TAG, "自动撤回工作目录改名失败：${error.message}")
            return@withContext null
        }
        FileLogger.i(TAG, "已自动撤回工作目录改名（旧包仍装着）：$message")
        writeResult("已把工作目录改回 ${LegacyMigrationContract.LEGACY_WORK_DIR}，旧包可以正常打开了")
        message
    }

    private fun formatBytes(bytes: Long): String = when {
        bytes >= 1024L * 1024 * 1024 -> "%.1f GB".format(bytes / (1024.0 * 1024 * 1024))
        bytes >= 1024L * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024))
        bytes >= 1024L -> "%.1f KB".format(bytes / 1024.0)
        else -> "$bytes B"
    }

    private fun writeResult(text: String) {
        runCatching { File(context.filesDir, RESULT_FILE).writeText(text) }
    }
}
