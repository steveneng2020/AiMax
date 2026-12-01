package com.nox.feature.agent.domain.root

import com.nox.core.util.FileLogger
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** 唯一 Root 执行入口：总开关 → tokenizer → su 检测 → 策略 → 单次确认 → 再校验 → su。 */
@Singleton
class RootCommandGateway @Inject constructor(
    private val suRunner: SuRunner,
    private val pathResolver: RootPathResolver,
    private val policyEngine: RootPolicyEngine,
    private val approvalManager: RootApprovalManager,
    private val settings: RootAccessSettingsStore
) {
    private companion object {
        const val TAG = "RootGateway"
    }

    suspend fun execute(command: String, sessionId: String, timeoutMs: Long): Result<RootExecResult> {
        val initial = settings.current()
        if (!initial.enabled) {
            audit(command, emptyList(), "DENY", "Root 总开关关闭", null)
            return Result.failure(SecurityException("Root 未启用；请在「软件权限 → Root 权限」中显式开启"))
        }

        val tokenized = RootTokenizer.tokenize(command)
        if (tokenized is RootTokenizer.Result.Rejected) {
            audit(command, emptyList(), "REJECTED", tokenized.reason, null)
            return Result.failure(IllegalArgumentException(tokenized.reason))
        }
        val argv = (tokenized as RootTokenizer.Result.Ok).argv
        val detection = suRunner.detect()
        if (!detection.available || detection.path == null) {
            audit(command, argv, "NO_ROOT", "未能从已探测路径获得 uid 0", null)
            return Result.failure(IllegalStateException("未检测到可用 su，或 su 未授予 AiMax root 权限"))
        }

        var confirmedOnce = false
        var approvedTargets: List<RootTarget>? = null
        var effectiveOptions: RootAccessOptions
        var executionArgv = argv
        while (true) {
            effectiveOptions = settings.current()
            if (!effectiveOptions.enabled) {
                audit(command, argv, "DENY", "执行期间 Root 总开关已关闭", null)
                return Result.failure(SecurityException("Root 已关闭，命令未执行"))
            }

            val verdict = evaluate(argv, effectiveOptions)
            if (verdict is RootVerdict.Deny) {
                audit(command, argv, "DENY", verdict.reason, null)
                return Result.failure(SecurityException("已拦截：${verdict.reason}"))
            }

            val mandatoryConfirmation = verdict is RootVerdict.Ask && verdict.mandatoryConfirmation
            val currentTargets = when (verdict) {
                is RootVerdict.Allow -> verdict.targets
                is RootVerdict.Ask -> verdict.targets
                is RootVerdict.Deny -> emptyList()
            }
            if (confirmedOnce && approvedTargets != currentTargets) {
                confirmedOnce = false
                approvedTargets = null
            }
            if (settings.current() != effectiveOptions) {
                confirmedOnce = false
                approvedTargets = null
                continue
            }
            if ((effectiveOptions.skipCommandConfirmation && !mandatoryConfirmation) || confirmedOnce) {
                executionArgv = canonicalizePaths(argv, verdict)
                break
            }

            val reason = when (verdict) {
                is RootVerdict.Allow -> verdict.reason
                is RootVerdict.Ask -> verdict.reason
                is RootVerdict.Deny -> error("Deny handled above")
            }
            val targets = when (verdict) {
                is RootVerdict.Allow -> verdict.targets
                is RootVerdict.Ask -> verdict.targets
                is RootVerdict.Deny -> emptyList()
            }
            val request = PendingRootApproval(
                id = UUID.randomUUID().toString(),
                sessionId = sessionId,
                argv = argv,
                targets = targets,
                reason = reason
            )
            val confirmationOptions = effectiveOptions
            if (approvalManager.awaitApproval(request) != RootApprovalChoice.ONCE) {
                audit(command, argv, "USER_DENY", "用户拒绝了本次 Root 命令", null)
                return Result.failure(SecurityException("用户拒绝了本次 Root 命令"))
            }
            if (settings.current() != confirmationOptions) {
                // 确认等待期间权限发生变化，丢弃旧批准并重新按新策略判定。
                confirmedOnce = false
                approvedTargets = null
                continue
            }
            confirmedOnce = true
            approvedTargets = targets
            // 回到循环顶部，重新检查总开关、敏感数据权限与命令策略。
        }

        audit(
            command,
            argv,
            "ALLOW",
            if (effectiveOptions.skipCommandConfirmation) "用户已开启跳过逐次确认" else "用户确认本次命令",
            if (effectiveOptions.skipCommandConfirmation) "skip-confirmation" else "once"
        )
        return runCatching { suRunner.runVerified(detection.path, executionArgv, timeoutMs) }
            .mapCatching { result ->
                if (result.timedOut) throw IllegalStateException("root 命令超时")
                if (result.exitCode != 0) throw IllegalStateException(result.output.ifBlank { "root 命令退出码 ${result.exitCode}" })
                result
            }
    }

    private suspend fun evaluate(argv: List<String>, options: RootAccessOptions): RootVerdict =
        policyEngine.evaluate(
            argv = argv,
            allowOtherAppData = options.allowOtherAppData,
            resolve = { pathResolver.resolve(it) }
        )

    /** 执行 realpath 解析过的路径，而非重新使用可能已经变化的符号链接/别名。 */
    private fun canonicalizePaths(argv: List<String>, verdict: RootVerdict): List<String> {
        val targets = when (verdict) {
            is RootVerdict.Allow -> verdict.targets
            is RootVerdict.Ask -> verdict.targets
            is RootVerdict.Deny -> emptyList()
        }
        val canonical = targets.mapNotNull { target ->
            target.sourcePath?.let { it to target.realPath }
        }.toMap()
        if (canonical.isEmpty()) return argv
        return argv.map { arg ->
            when {
                canonical.containsKey(arg) -> canonical.getValue(arg)
                arg.startsWith("if=") && canonical.containsKey(arg.removePrefix("if=")) ->
                    "if=${canonical.getValue(arg.removePrefix("if="))}"
                arg.startsWith("of=") && canonical.containsKey(arg.removePrefix("of=")) ->
                    "of=${canonical.getValue(arg.removePrefix("of="))}"
                else -> arg
            }
        }
    }

    private fun audit(rawCommand: String, argv: List<String>, verdict: String, reason: String, grant: String?) {
        FileLogger.i(
            TAG,
            "audit verdict=$verdict reason=$reason grant=${grant ?: "-"} " +
                "argv=[${argv.joinToString(" ")}] raw=${rawCommand.take(300)}"
        )
    }
}
