package com.nox.feature.agent.domain.root

/** root 通道的路径操作类型，用于本次策略与确认展示。 */
enum class RootOp(val label: String) {
    READ("read"),
    WRITE("write"),
    DELETE("delete"),
    MOVE("move"),
    RENAME("rename"),
    MOUNT("mount"),
    PERMISSION("chmod"),
    OTHER("other")
}

/** 一次 root 调用解析出的目标：规范化后的绝对路径 + 操作类型。 */
data class RootTarget(val realPath: String, val op: RootOp, val sourcePath: String? = null)

/** 策略判定结果。DENY 优先于一切授权记录，无法被「始终允许」覆盖。 */
sealed interface RootVerdict {
    data class Allow(val reason: String, val targets: List<RootTarget> = emptyList()) : RootVerdict
    data class Ask(
        val targets: List<RootTarget>,
        val reason: String,
        /** 即使用户启用了跳过确认，此类操作仍必须逐次确认。 */
        val mandatoryConfirmation: Boolean = false
    ) : RootVerdict
    data class Deny(val reason: String) : RootVerdict
}

/** 用户在确认弹窗里的选择。 */
enum class RootApprovalChoice {
    /** 仅本次。 */
    ONCE,

    /** 拒绝本次执行。 */
    DENY
}

/** 待用户确认的 root 请求（UI 只读展示，不做判定）。 */
data class PendingRootApproval(
    val id: String,
    val sessionId: String,
    val argv: List<String>,
    val targets: List<RootTarget>,
    val reason: String,
    /** 选「始终允许」时实际写入授权表的范围：目录（覆盖写与删），或单个路径。 */
    val grantScope: String? = null,
)

/** su 执行结果。 */
data class RootExecResult(
    val output: String,
    val exitCode: Int,
    val timedOut: Boolean = false
)
