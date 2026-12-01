package com.nox.feature.settings.domain.migration

import com.nox.core.util.FileLogger
import com.nox.feature.agent.data.local.dao.ChatSessionDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 迁移后修正指向旧工作目录的记录。
 *
 * 宿主目录改名后，数据库与偏好里仍存着 `Download/AiGo/AiGo开发/...`。不修正的话，
 * 旧会话在工作区列表里会显示成「不可用」，用户点开也找不到文件。
 *
 * 这里只改字符串前缀，不碰文件；必须在数据复制完成、且新包重启读取新库之后执行。
 */
@Singleton
class LegacyPathRewriter @Inject constructor(
    private val chatSessionDao: ChatSessionDao
) {
    private companion object {
        const val TAG = "LegacyMigration"
    }

    data class Result(val sessions: Int, val problems: List<String>)

    suspend fun rewrite(): Result = withContext(Dispatchers.IO) {
        val source = LegacyMigrationContract.LEGACY_WORK_DIR
        val target = LegacyMigrationContract.LEGACY_WORK_DIR_TARGET
        val problems = mutableListOf<String>()
        val rows = runCatching { chatSessionDao.rewriteWorkspacePathPrefix(source, target) }
            .getOrElse { error ->
                FileLogger.e(TAG, "重写会话工作区路径失败", error)
                problems += "会话工作区路径重写失败：${error.message}"
                -1
            }
        Result(sessions = rows, problems = problems)
    }
}
