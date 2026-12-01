package com.nox.feature.agent.domain.root

import javax.inject.Inject
import javax.inject.Singleton

/** Host-root command policy. Hard denies are evaluated before any user confirmation setting. */
@Singleton
class RootPolicyEngine @Inject constructor() {

    private companion object {
        val READ_ONLY_COMMANDS = setOf(
            "ls", "cat", "stat", "getprop", "ps", "id", "whoami", "uname", "df", "du",
            "readlink", "realpath", "grep", "head", "tail", "wc", "md5sum",
            "sha256sum", "lsattr", "logcat", "dumpsys", "uptime", "date", "echo",
            "printf", "which", "type", "printenv", "mount"
        )
        val PATH_READ_COMMANDS = setOf(
            "ls", "cat", "stat", "du", "readlink", "realpath", "grep",
            "head", "tail", "wc", "md5sum", "sha256sum", "lsattr"
        )
        val WRITE_COMMANDS = setOf("cp", "mkdir", "touch", "tee", "dd", "install", "ln", "settings")
        val DELETE_COMMANDS = setOf("rm", "rmdir")
        val MOVE_COMMANDS = setOf("mv")
        val PERMISSION_COMMANDS = setOf("chmod", "chown", "chgrp")
        val SYSTEM_PREFIXES = listOf(
            "/system", "/vendor", "/product", "/system_ext", "/boot", "/apex",
            "/init", "/init.rc", "/data/adb", "/data/system", "/data/misc", "/data/property",
            "/cache", "/metadata", "/persist", "/efs", "/dev", "/proc", "/sys", "/oem", "/odm"
        )
        val WORKSPACE_PREFIXES = listOf(
            "/data/local/tmp",
            "/storage/emulated/0/Android/data/${com.nox.BuildConfig.APPLICATION_ID}"
        )
        const val SHARED_ROOT = "/storage/emulated/0"
    }

    /**
     * `resolve` 必须在 su/root 命名空间内执行 realpath；失败时 fail-closed。
     * 未开启跨应用私有数据权限时，未知命令不放行，因为无法可靠检查其隐式文件访问。
     */
    suspend fun evaluate(
        argv: List<String>,
        allowOtherAppData: Boolean = false,
        resolve: suspend (String) -> String?
    ): RootVerdict {
        if (argv.isEmpty()) return RootVerdict.Deny("命令为空")
        val executable = argv.first()
        if (executable.contains('/')) {
            return RootVerdict.Deny("Root 工具只接受受控命令名，不接受模型指定的可执行文件路径")
        }
        val program = executable
        val args = argv.drop(1)

        if (program in setOf("sh", "bash", "dash", "zsh", "su", "busybox", "toybox")) {
            return RootVerdict.Deny("Root 工具不接受 shell/命令分发器，避免绕过路径策略；请使用单一具体命令")
        }
        if (program in setOf("python", "python3", "perl", "ruby", "node", "php", "lua")) {
            return RootVerdict.Deny("Root 工具不接受可执行任意文件访问的脚本解释器")
        }
        if (program == "umount") return RootVerdict.Deny("root 通道不允许卸载文件系统")
        if (program == "find") return RootVerdict.Deny("find 的表达式可间接读取或操作任意路径；Root 工具不开放 find")
        if (program == "mount" && args.any { it !in setOf("-l", "--list") }) {
            return RootVerdict.Deny("Root 工具只允许无参数或 -l/--list 的只读 mount 查询")
        }

        if (program == "setenforce") {
            return RootVerdict.Deny("Root 工具不允许修改 SELinux 强制模式")
        }
        if (program in setOf("chmod", "chown", "chgrp") && args.any {
                it == "--reference" || it.startsWith("--reference=") || it == "--from" || it.startsWith("--from=")
            }) {
            return RootVerdict.Deny("Root 权限修改命令不接受隐式参考文件")
        }
        if (program in setOf("cp", "mv", "ln", "install") && args.any {
                it in setOf("-t", "--target-directory") || it.startsWith("--target-directory=")
            }) {
            return RootVerdict.Deny("Root 文件命令不接受把目标路径藏在选项中的写法")
        }
        if (program == "settings" && args.firstOrNull() !in setOf("get", "list", "put", "delete")) {
            return RootVerdict.Deny("Root 工具只允许 settings get/list/put/delete")
        }
        if (program in setOf("logcat", "dumpsys") && !allowOtherAppData) {
            return RootVerdict.Deny(
                "$program 可能输出其他应用或敏感系统数据；请先单独开启「访问其他应用数据」"
            )
        }
        if (program == "logcat" && args.any {
                it == "-f" || it.startsWith("-f=") || it == "--file" || it.startsWith("--file=") ||
                    it == "-r" || it.startsWith("-r=") ||
                    it == "--rotate-kbytes" || it.startsWith("--rotate-kbytes=") ||
                    it == "-n" || it.startsWith("-n=") || it == "--size" || it.startsWith("--size=")
            }) {
            return RootVerdict.Deny("Root logcat 不允许将日志写入文件")
        }
        if (program in setOf("du", "ls", "cp", "mv", "ln") && args.any { it in setOf("-L", "-H", "--dereference", "--dereference-command-line") }) {
            return RootVerdict.Deny("Root 路径检查不允许命令跟随符号链接遍历")
        }
        if (program == "grep" && args.any {
                it in setOf("-R", "--dereference-recursive", "--recursive", "-f", "--file", "--exclude-from", "--include-from") ||
                    it.startsWith("--exclude-from=") || it.startsWith("--include-from=")
            }) {
            return RootVerdict.Deny("grep 的递归跟随链接或外部文件选项不允许通过 Root 工具执行")
        }
        val op = when {
            program == "settings" && args.firstOrNull() in setOf("get", "list") -> RootOp.READ
            program in READ_ONLY_COMMANDS -> RootOp.READ
            program in WRITE_COMMANDS -> RootOp.WRITE
            program in DELETE_COMMANDS -> RootOp.DELETE
            program in MOVE_COMMANDS -> RootOp.MOVE
            program in PERMISSION_COMMANDS -> RootOp.PERMISSION
            else -> null
        }
        if (op == null) {
            return RootVerdict.Deny("Root 工具只允许已知命令；该命令无法可靠判定文件访问范围")
        }
        val effectiveOp = op
        val rawPaths = extractPaths(program, args, effectiveOp)
        val requiresExplicitPaths = program in PATH_READ_COMMANDS ||
            program in (WRITE_COMMANDS - "settings") || program in DELETE_COMMANDS ||
            program in MOVE_COMMANDS || program in PERMISSION_COMMANDS
        if (requiresExplicitPaths && rawPaths.isEmpty()) {
            return RootVerdict.Deny("Root 文件命令必须给出明确的绝对路径")
        }
        if (program in PATH_READ_COMMANDS || program in WRITE_COMMANDS ||
            program in DELETE_COMMANDS || program in MOVE_COMMANDS || program in PERMISSION_COMMANDS
        ) {
            if (rawPaths.any { !it.startsWith("/") }) {
                return RootVerdict.Deny("Root 文件命令只接受明确的绝对路径，避免工作目录含义不确定")
            }
            if (program == "du" && rawPaths.isEmpty()) {
                return RootVerdict.Deny("递归文件命令必须提供明确的绝对起始路径")
            }
        }

        // 对路径参数强制进行 root 侧 realpath；解析失败的写类/未知命令一律拒绝。
        val targets = mutableListOf<RootTarget>()
        for (raw in rawPaths) {
            val real = resolve(raw)
                ?: return RootVerdict.Deny("无法在 root 命名空间解析路径：$raw")
            targets += RootTarget(real, effectiveOp, sourcePath = raw)
        }

        val hardProtected = targets.firstOrNull { isHardProtectedReadPath(it.realPath) }
        if (hardProtected != null) {
            return RootVerdict.Deny("Root 工具不允许读取 Android 系统凭证/服务数据区：${hardProtected.realPath}")
        }

        val recursive = (program == "du") ||
            (program == "ls" && args.any { it == "-R" || it == "--recursive" }) ||
            (program == "grep" && args.any { it == "-r" || it == "-R" || it == "--recursive" })
        if (recursive && targets.any { isHardRecursiveRoot(it.realPath) }) {
            return RootVerdict.Deny("禁止从系统数据根或文件系统根递归扫描")
        }

        if (!allowOtherAppData) {
            val sensitive = targets.firstOrNull { isOtherAppDataPath(it.realPath) }
            if (sensitive != null) {
                return RootVerdict.Deny(
                    "目标位于其他应用私有数据区：${sensitive.realPath}；请先单独开启「访问其他应用数据」"
                )
            }
            if (recursive && targets.any { isSensitiveTraversalRoot(it.realPath) }) {
                return RootVerdict.Deny("递归扫描范围包含其他应用私有数据；请先单独开启「访问其他应用数据」")
            }
        }

        // /data 只允许 Root 写入 App 私有目录（受单独开关控制）与 /data/local/tmp；
        // 其他 /data 子树属于系统/安装数据，不能因跳过确认而解锁。
        for (target in targets) {
            if (target.op == RootOp.READ || !under(target.realPath, "/data")) continue
            val allowedAppPrivate = isOwnAppPrivateDataPath(target.realPath) ||
                (allowOtherAppData && isAppPrivateDataPath(target.realPath))
            val allowedTemp = under(target.realPath, "/data/local/tmp")
            if (!allowedAppPrivate && !allowedTemp) {
                return RootVerdict.Deny("Root 写入仅允许 /data/local/tmp 或已单独授权的应用私有目录")
            }
        }

        // 系统关键区写入是不可覆盖的硬拒绝，与三个设置开关无关。
        for (target in targets) {
            if (target.op == RootOp.READ) continue
            if (target.realPath == "/") return RootVerdict.Deny("不允许修改根目录 /")
            val protected = SYSTEM_PREFIXES.firstOrNull { under(target.realPath, it) }
            if (protected != null) return RootVerdict.Deny("$protected 属于系统区域，root 通道只允许读取")
        }

        if (targets.isNotEmpty() && targets.all { it.op == RootOp.READ }) {
            return RootVerdict.Allow("只读命令", targets)
        }
        val writable = targets.filter { it.op != RootOp.READ }
        if (writable.isNotEmpty()) {
            val allWorkspaceWrites = writable.all { target ->
                target.op == RootOp.WRITE && WORKSPACE_PREFIXES.any { under(target.realPath, it) }
            }
            if (allWorkspaceWrites) return RootVerdict.Allow("工作区内的普通写入", targets)
        }
        if (writable.isNotEmpty() && writable.all { target ->
                WORKSPACE_PREFIXES.any { under(target.realPath, it) }
            }) {
            return RootVerdict.Ask(writable, "工作区内删除、移动或改权限需要确认")
        }
        if (writable.any { under(it.realPath, SHARED_ROOT) }) {
            return RootVerdict.Ask(targets, "共享存储的 Root 操作需要确认")
        }
        val mandatoryConfirmation =
            (program == "settings") || (program == "logcat") || (program == "dumpsys")
        return RootVerdict.Ask(
            targets = targets,
            reason = when {
                program == "settings" -> "settings 命令会读取或修改 Android 系统设置，每次都需要确认"
                program == "logcat" -> "Root 日志可能含其他应用数据，每次都需要确认"
                program == "dumpsys" -> "系统服务转储可能含敏感信息，每次都需要确认"
                rawPaths.isEmpty() -> "该 Root 命令需要逐次确认"
                else -> "该位置的 Root 操作需要逐次确认"
            },
            mandatoryConfirmation = mandatoryConfirmation
        )
    }

    private fun extractPaths(program: String, args: List<String>, op: RootOp): List<String> {
        if (program == "settings" || program == "setenforce" || program in setOf(
                "getprop", "ps", "id", "whoami", "uname", "df", "logcat", "dumpsys",
                "uptime", "date", "echo", "printf", "which", "type", "printenv", "mount", "find"
            )) return emptyList()
        if (program !in PATH_READ_COMMANDS && program !in WRITE_COMMANDS &&
            program !in DELETE_COMMANDS && program !in MOVE_COMMANDS && program !in PERMISSION_COMMANDS
        ) return emptyList()

        val positional = mutableListOf<String>()
        var skipNext = false
        for (arg in args) {
            if (skipNext) {
                skipNext = false
                continue
            }
            if (arg.startsWith("-")) {
                if (optionTakesValue(program, arg)) skipNext = true
                continue
            }
            if (arg.startsWith("if=") || arg.startsWith("of=")) {
                arg.substringAfter('=').takeIf(String::isNotBlank)?.let(positional::add)
                continue
            }
            if (arg.contains('=') && !arg.startsWith('/')) continue
            positional += arg
        }

        return when (program) {
            "grep" -> {
                // With -e/--regexp, regex values are options and every positional token is a file;
                // otherwise grep consumes its first positional token as the pattern.
                val hasRegexpOption = args.any {
                    it == "-e" || it == "--regexp" || it.startsWith("-e") || it.startsWith("--regexp=")
                }
                if (hasRegexpOption) positional else positional.drop(1)
            }
            // find 的起始目录必须是第一个位置参数；不接受默认 cwd，也不从后续表达式猜路径。
            "find" -> positional.take(1)
            "chmod", "chown", "chgrp" -> positional.drop(1)
            "cp", "mv", "ln" -> positional
            "dd" -> positional.filter { it.startsWith('/') }
            else -> positional
        }.distinct()
    }

    private fun optionTakesValue(program: String, option: String): Boolean = when (program) {
        "head", "tail" -> option in setOf("-n", "--lines", "-c", "--bytes")
        "grep" -> option in setOf("-e", "--regexp", "-m", "--max-count", "-A", "--after-context", "-B", "--before-context", "-C", "--context")
        "du" -> option in setOf("-d", "--max-depth")
        "mkdir", "install" -> option in setOf("-m", "--mode")
        "chown", "chgrp" -> option in setOf("--reference", "--from")
        "chmod" -> option in setOf("--reference")
        "stat" -> option in setOf("-c", "--format")
        else -> false
    }

    private fun isOtherAppDataPath(path: String): Boolean {
        val normalized = path.trimEnd('/').ifEmpty { "/" }
        val appExternalRoot = Regex("^/storage/emulated/\\d+/Android/(?:data|obb|media)$").matches(normalized)
        val appExternalPackage = Regex("^/storage/emulated/\\d+/Android/(?:data|obb|media)/([^/]+)(?:/.*)?$")
            .matchEntire(normalized)
            ?.groupValues?.getOrNull(1)
        if (appExternalRoot) return true
        if (appExternalPackage != null) return appExternalPackage != com.nox.BuildConfig.APPLICATION_ID

        // /data、credential-encrypted/device-encrypted data 根，以及 adoptable volume 用户根
        // 可枚举其他应用目录，因此也受开关保护。
        if (normalized == "/data" || normalized == "/data/data" ||
            normalized == "/data/user" || normalized == "/data/user_de" ||
            Regex("^/storage/emulated/\\d+/Android(?:/(?:data|obb|media))?$").matches(normalized) ||
            Regex("^/data/user(?:_de)?/\\d+$").matches(normalized) ||
            Regex("^/mnt/expand/[^/]+/user(?:_de)?/\\d+$").matches(normalized) ||
            Regex("^/mnt/expand/[^/]+$").matches(normalized)
        ) return true

        val packageName = when {
            normalized.startsWith("/data/data/") -> normalized.removePrefix("/data/data/").substringBefore('/')
            normalized.startsWith("/data/user/") -> normalized.removePrefix("/data/user/").split('/').getOrNull(1)
            normalized.startsWith("/data/user_de/") -> normalized.removePrefix("/data/user_de/").split('/').getOrNull(1)
            else -> null
        }
        if (packageName != null) {
            // 用户可以操作 AiGo 自己的私有目录；其他包一律需显式开关。
            return packageName != com.nox.BuildConfig.APPLICATION_ID
        }
        val expandedPackage = Regex("^/mnt/expand/[^/]+/user(?:_de)?/\\d+/([^/]+)(?:/.*)?$")
            .matchEntire(normalized)
            ?.groupValues?.getOrNull(1)
        return expandedPackage != null && expandedPackage != com.nox.BuildConfig.APPLICATION_ID
    }

    private fun isAppPrivateDataPath(path: String): Boolean =
        Regex("^/data/data/[^/]+(?:/.*)?$").matches(path) ||
            Regex("^/data/user(?:_de)?/\\d+/[^/]+(?:/.*)?$").matches(path) ||
            Regex("^/mnt/expand/[^/]+/user(?:_de)?/\\d+/[^/]+(?:/.*)?$").matches(path)

    private fun isOwnAppPrivateDataPath(path: String): Boolean {
        val normalized = path.trimEnd('/')
        val ownPackage = com.nox.BuildConfig.APPLICATION_ID
        return normalized == "/data/data/$ownPackage" ||
            normalized.startsWith("/data/data/$ownPackage/") ||
            Regex("^/data/user(?:_de)?/\\d+/$ownPackage(?:/.*)?$").matches(normalized)
    }

    private fun isHardProtectedReadPath(path: String): Boolean =
        listOf(
            "/data/system", "/data/system_ce", "/data/system_de", "/data/misc", "/data/misc_ce",
            "/data/misc_de", "/data/property", "/data/adb", "/metadata", "/persist", "/efs",
            "/proc", "/sys", "/dev"
        ).any { under(path, it) }

    private fun isHardRecursiveRoot(path: String): Boolean =
        path == "/" || path == "/data" || path == "/mnt" || path == "/proc" ||
            path == "/sys" || path == "/dev"

    private fun isSensitiveTraversalRoot(path: String): Boolean {
        val normalized = path.trimEnd('/').ifEmpty { "/" }
        return normalized == "/" || normalized == "/data" || normalized == "/mnt" ||
            normalized == "/storage" || normalized == "/storage/emulated" ||
            normalized.startsWith("/mnt/expand") ||
            Regex("^/storage/emulated/\\d+$").matches(normalized) ||
            Regex("^/storage/emulated/\\d+/Android$").matches(normalized)
    }

    private fun under(path: String, prefix: String): Boolean =
        path == prefix || path.startsWith("$prefix/")
}
