package com.nox.feature.settings.domain.migration

import com.nox.feature.agent.domain.root.SuRunner
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 在宿主 root 下执行迁移脚本。
 *
 * 为什么不复用 `Root` 工具：那条通道只接受单条白名单命令、逐次确认，而迁移要跑几十步
 * （停进程、判目录、复制、chown、restorecon、改名、核对）。这里改用「固定脚本 + 固定参数」：
 * 脚本内容由 [LegacyMigrationManager] 生成，路径写死在 [LegacyMigrationContract]，
 * 不接受任何外部输入，因此不存在把任意字符串拼进 root shell 的口子。
 */
@Singleton
class LegacyMigrationRunner @Inject constructor(
    private val suRunner: SuRunner
) {
    private companion object {
        const val SCRIPT_TIMEOUT_MS = 15 * 60 * 1000L
    }

    /** 一次 root 脚本执行结果。 */
    data class ShellResult(val exitCode: Int, val output: String, val timedOut: Boolean = false) {
        val ok: Boolean get() = exitCode == 0 && !timedOut
    }

    suspend fun isRootAvailable(): Boolean = suRunner.detect().available

    /** 脚本从 stdin 读入执行，不落盘、不拼参数。 */
    suspend fun run(script: String, timeoutMs: Long = SCRIPT_TIMEOUT_MS): ShellResult {
        val detection = suRunner.detect()
        val path = detection.path
        if (!detection.available || path == null) {
            return ShellResult(-1, "没有可用的 root（su 未授权或设备未 root）")
        }
        val result = suRunner.runScript(path, script, timeoutMs)
        return ShellResult(result.exitCode, result.output, result.timedOut)
    }
}
