package com.nox.feature.agent.domain.root

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

data class SuDetection(val available: Boolean, val path: String?)

/**
 * 单次 su 执行器：每次命令起一个独立进程，执行完即退出，不常驻、不保持会话。
 * 同时探测常见 PATH 与 Magisk / KernelSU / APatch 安装路径。
 */
@Singleton
class SuRunner @Inject constructor() {

    private companion object {
        const val MAX_OUTPUT_CHARS = 256 * 1024
        const val PROBE_TIMEOUT_MS = 8_000L
        val KNOWN_SU_PATHS = listOf(
            "/system/bin/su",
            "/system/xbin/su",
            "/sbin/su",
            "/su/bin/su",
            "/debug_ramdisk/su",
            "/data/adb/magisk/su",
            "/data/adb/ksu/bin/su",
            "/data/adb/ap/bin/su",
            "/data/adb/apatch/su"
        )
    }

    private val mutex = Mutex()
    @Volatile private var cachedSuPath: String? = null

    /** 按顺序探测常见 su 入口，只有确认实际 uid=0 才认定可用。 */
    suspend fun detect(): SuDetection = mutex.withLock {
        withContext(Dispatchers.IO) {
            val candidates = candidateSuPaths()
            for (path in candidates) {
                val result = runAt(path, listOf("id", "-u"), PROBE_TIMEOUT_MS)
                if (result.exitCode == 0 && result.output.trim() == "0") {
                    cachedSuPath = path
                    return@withContext SuDetection(true, path)
                }
                // 路径不存在/无法 exec 时继续试下一个；已启动但未获得 uid 0 或超时则停止，
                // 避免对同一个 Root 管理器连续触发多个授权弹窗。
                if (result.exitCode != -1 || result.timedOut) {
                    cachedSuPath = null
                    return@withContext SuDetection(false, path)
                }
            }
            cachedSuPath = null
            SuDetection(false, null)
        }
    }

    suspend fun isAvailable(): Boolean = detect().available

    suspend fun run(argv: List<String>, timeoutMs: Long): RootExecResult = mutex.withLock {
        withContext(Dispatchers.IO) {
            val path = cachedSuPath
                ?: return@withContext RootExecResult("su 尚未通过 uid 0 探测", -1)
            runVerifiedAt(path, argv, timeoutMs)
        }
    }

    /** Revalidate UID and launch through the same su path while holding the runner mutex. */
    suspend fun runVerified(path: String, argv: List<String>, timeoutMs: Long): RootExecResult = mutex.withLock {
        withContext(Dispatchers.IO) {
            runVerifiedAt(path, argv, timeoutMs)
        }
    }

    private fun runVerifiedAt(path: String, argv: List<String>, timeoutMs: Long): RootExecResult {
        if (argv.isEmpty()) return RootExecResult("命令为空", -1)
        if (cachedSuPath != path) return RootExecResult("su 探测状态已变化，拒绝执行", -1)
        val identity = runAt(path, listOf("id", "-u"), PROBE_TIMEOUT_MS)
        if (identity.exitCode != 0 || identity.output.trim() != "0" || identity.timedOut) {
            cachedSuPath = null
            return RootExecResult("su 实际 UID 不再是 0，拒绝执行", -1)
        }
        return runAt(path, argv, timeoutMs)
    }

    private fun candidateSuPaths(): List<String> {
        val pathCandidates = System.getenv("PATH").orEmpty()
            .split(File.pathSeparator)
            .filter(String::isNotBlank)
            .map { File(it, "su").absolutePath }
        return (listOfNotNull(cachedSuPath) + KNOWN_SU_PATHS + pathCandidates).distinct()
    }

    /**
     * 通过 `su -c "sh -s"` 执行从 stdin 读入的脚本。
     *
     * 迁移需要几十步 shell 操作，无法用单条白名单命令表达；脚本内容由 App 生成，
     * 不拼接任何外部输入，因此不需要经过 [RootTokenizer]。
     *
     * @param extraSuArgs 传给 su 的额外参数，例如 `-M`（Magisk 的 mount master）。
     */
    suspend fun runScript(
        suPath: String,
        script: String,
        timeoutMs: Long,
        extraSuArgs: List<String> = emptyList(),
        nsenterPid1: Boolean = false
    ): RootExecResult = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (cachedSuPath != suPath) return@withContext RootExecResult("su 探测状态已变化，拒绝执行", -1)
            val identity = runAt(suPath, listOf("id", "-u"), PROBE_TIMEOUT_MS)
            if (identity.exitCode != 0 || identity.output.trim() != "0" || identity.timedOut) {
                cachedSuPath = null
                return@withContext RootExecResult("su 实际 UID 不再是 0，拒绝执行", -1)
            }
            runScriptAt(suPath, script, timeoutMs, extraSuArgs, nsenterPid1)
        }
    }

    private fun runAt(suPath: String, argv: List<String>, timeoutMs: Long): RootExecResult {
        if (argv.isEmpty()) return RootExecResult("命令为空", -1)
        // Do not inherit su-manager/app PATH for command lookup: a writable PATH entry could
        // substitute a fake `cat`/`settings` despite the command-name allowlist.
        val shellCommand = "PATH=/system/bin:/system/xbin exec " +
            argv.joinToString(" ") { RootTokenizer.quote(it) }
        val invocation = listOf(suPath, "-c", shellCommand)
        return execute(invocation, timeoutMs)
    }

    /** 脚本走 stdin，不经 shell 命令行参数，避免长度上限与转义问题。 */
    private fun runScriptAt(
        suPath: String,
        script: String,
        timeoutMs: Long,
        extraSuArgs: List<String> = emptyList(),
        nsenterPid1: Boolean = false
    ): RootExecResult {
        // KernelSU 系（含 ReSukiSU）默认把 su 留在应用的 mount 命名空间里，
        // 那里 /data/user/0 只有本包、/storage 也是应用视图，看不到旧包数据。
        // 需要时用 nsenter 进入 init 的命名空间再跑脚本。
        val inner = if (nsenterPid1) {
            "PATH=/system/bin:/system/xbin nsenter -t 1 -m -- sh -s"
        } else {
            "PATH=/system/bin:/system/xbin sh -s"
        }
        val invocation = listOf(suPath) + extraSuArgs + listOf("-c", inner)
        var process: Process? = null
        return try {
            process = ProcessBuilder(invocation).redirectErrorStream(true).start()
            process.outputStream.bufferedWriter().use { it.write(script) }
            readOutput(process, timeoutMs)
        } catch (e: Exception) {
            RootExecResult(e.message ?: "执行失败", -1)
        } finally {
            process?.destroy()
        }
    }

    private fun execute(invocation: List<String>, timeoutMs: Long): RootExecResult {
        var process: Process? = null
        return try {
            process = ProcessBuilder(invocation).redirectErrorStream(true).start()
            readOutput(process, timeoutMs)
        } catch (e: Exception) {
            RootExecResult(e.message ?: "执行失败", -1)
        } finally {
            process?.destroy()
        }
    }

    private fun readOutput(process: Process, timeoutMs: Long): RootExecResult {
        val builder = StringBuilder()
        val activeProcess = process
        val reader = Thread {
            runCatching {
                activeProcess.inputStream.bufferedReader().useLines { lines ->
                    lines.forEach { line ->
                        if (builder.length < MAX_OUTPUT_CHARS) builder.append(line).append('\n')
                    }
                }
            }
        }
        reader.start()
        val finished = process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
        if (!finished) process.destroyForcibly()
        reader.join(2_000)
        return RootExecResult(
            output = builder.toString().trimEnd(),
            exitCode = if (finished) process.exitValue() else -1,
            timedOut = !finished
        )
    }
}
