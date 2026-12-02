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
 *
 * **挂载命名空间**：KernelSU 系（ReSukiSU、KernelSU、APatch 等）默认让 su 进程留在
 * 应用的 mount 命名空间里。那里 `/data/user/0` 只挂载了本包目录、`/storage` 是应用视图，
 * 直接 `[ -d /data/user/0/com.aigo ]` 会得到假阴性。因此执行时依次尝试：
 * 1. `su -M`（Magisk 的 mount master）；
 * 2. `nsenter -t 1 -m`（进入 init 的挂载命名空间，KernelSU 系有效）；
 * 3. 直接执行（旧行为）。
 * 用同一个探针判断哪一种真能看到旧包目录，选中后跑完整脚本。
 */
@Singleton
class LegacyMigrationRunner @Inject constructor(
    private val suRunner: SuRunner
) {
    private companion object {
        const val SCRIPT_TIMEOUT_MS = 15 * 60 * 1000L
        const val PROBE_TIMEOUT_MS = 20_000L
    }

    /** 一次 root 脚本执行结果。 */
    data class ShellResult(val exitCode: Int, val output: String, val timedOut: Boolean = false) {
        val ok: Boolean get() = exitCode == 0 && !timedOut
    }

    /** 执行通道。检查阶段选定后，迁移阶段复用同一个，避免两次判断不一致。 */
    enum class Channel(val label: String) {
        /** `su -M`：Magisk 系。 */
        SuMountMaster("su -M"),

        /** `nsenter -t 1 -m`：KernelSU 系（含 ReSukiSU）。 */
        InitNamespace("nsenter -t 1 -m"),

        /** 直接在 su 的默认命名空间里跑。 */
        Direct("su"),
    }

    suspend fun isRootAvailable(): Boolean = suRunner.detect().available

    /**
     * 探测旧包数据目录在哪种通道下可见。
     *
     * 返回第一个能看见 [LegacyMigrationContract.LEGACY_DATA_DIR] 的通道；
     * 都看不见时返回 [Channel.Direct] 并把各通道的观察结果带回去，便于界面提示。
     */
    suspend fun detectChannel(): Pair<Channel, List<String>> {
        val notes = mutableListOf<String>()
        for (channel in Channel.entries) {
            val result = runOn(channel, probeScript(), PROBE_TIMEOUT_MS)
            val visible = result.output.contains("LEGACY_VISIBLE")
            notes += "${channel.label}: 退出码 ${result.exitCode}" +
                (if (visible) "，可见旧包目录" else "，看不到旧包目录")
            if (visible) return channel to notes
        }
        return Channel.Direct to notes
    }

    /** 探针：只读，不碰任何文件。 */
    private fun probeScript(): String = """
        set -u
        if [ -d ${LegacyMigrationContract.LEGACY_DATA_DIR} ]; then
          echo LEGACY_VISIBLE
        fi
        echo PROBE_DONE
    """.trimIndent()

    /** 按指定通道执行脚本。 */
    suspend fun run(
        channel: Channel,
        script: String,
        timeoutMs: Long = SCRIPT_TIMEOUT_MS
    ): ShellResult = runOn(channel, script, timeoutMs)

    /** 兼容旧调用：默认通道下执行。 */
    suspend fun run(script: String, timeoutMs: Long = SCRIPT_TIMEOUT_MS): ShellResult =
        runOn(Channel.Direct, script, timeoutMs)

    private suspend fun runOn(channel: Channel, script: String, timeoutMs: Long): ShellResult {
        val detection = suRunner.detect()
        val path = detection.path
        if (!detection.available || path == null) {
            return ShellResult(-1, "没有可用的 root（su 未授权或设备未 root）")
        }
        val result = when (channel) {
            Channel.SuMountMaster ->
                suRunner.runScript(path, script, timeoutMs, extraSuArgs = listOf("-M"))
            Channel.InitNamespace ->
                suRunner.runScript(path, script, timeoutMs, nsenterPid1 = true)
            Channel.Direct ->
                suRunner.runScript(path, script, timeoutMs)
        }
        return ShellResult(result.exitCode, result.output, result.timedOut)
    }
}
