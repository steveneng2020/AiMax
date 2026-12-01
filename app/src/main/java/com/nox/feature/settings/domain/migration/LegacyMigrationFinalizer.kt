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
 * 做三件事：
 * 1. 读 [/data/local/tmp/aimax-migrate.status]，确认复制真的成功；
 * 2. 把数据库里指向旧工作目录的 `workspacePath` 改成新目录；
 * 3. 清理标记文件，并把结果留给设置页展示。
 *
 * 为什么不在迁移当次做完：那时本进程的 Room 连接正指着即将被替换的库文件，
 * 先写路径会把事务写进旧库，复制完就丢了。
 */
@Singleton
class LegacyMigrationFinalizer @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val pathRewriter: LegacyPathRewriter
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

        val status = runCatching {
            File(LegacyMigrationManager.STATUS_FILE).takeIf { it.isFile }?.readText()
        }.getOrNull()
        if (status == null) {
            // 标记在、状态文件不在：脚本没跑到写状态那步，按失败处理并保留现场。
            FileLogger.w(TAG, "迁移标记存在但状态文件缺失，保留现场待人工确认")
            marker.delete()
            writeResult("迁移未完成：未找到状态文件，数据可能已部分复制，请检查 ${
                "/data/user/0/${context.packageName}.migrate-backup"
            }")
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
        val rewrite = pathRewriter.rewrite()
        val summary = buildString {
            append("迁移完成：会话 ")
            append(map["SESSIONS"] ?: "?")
            append("、供应商 ")
            append(map["PROVIDERS"] ?: "?")
            append("、插件 ")
            append(map["PLUGINS"] ?: "?")
            append("、技能 ")
            append(map["SKILLS"] ?: "?")
            if (map["WORK_ACTION"] == "renamed") append("；工作目录已改名")
            append("；重写会话路径 ")
            append(rewrite.sessions)
            append(" 条")
            rewrite.problems.forEach { append("；").append(it) }
        }
        writeResult(summary)
        marker.delete()
        runCatching { File(LegacyMigrationManager.STATUS_FILE).delete() }
        FileLogger.i(TAG, summary)
        true
    }

    private fun writeResult(text: String) {
        runCatching { File(context.filesDir, RESULT_FILE).writeText(text) }
    }
}
