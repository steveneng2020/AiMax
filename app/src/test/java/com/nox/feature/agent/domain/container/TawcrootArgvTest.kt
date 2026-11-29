package com.nox.feature.agent.domain.container

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * tawcroot argv 规范回归测试。
 *
 * 2026-11-30 实机事故：移植 tawcroot 时漏了 `--` 分隔符，一开开关容器里
 * 所有命令全部报 `tawcroot: unknown option: /bin/sh` 并退出——
 * Bash 工具、AI 的 execute_command、终端全部失效，只能手工去界面关掉开关。
 *
 * 这里锁住 tawcroot 与 PRoot 的三条硬性差异，防止再犯。
 */
class TawcrootArgvTest {

    private fun argv(vararg tail: String) = listOf(
        "/lib/arm64/libtawcroot.so",
        "-r", "/rootfs",
        "-b", "/dev:/dev",
        "-b", "/proc:/proc"
    ) + tail

    /** 合规形态：选项区结束后有 `--`，再跟命令。 */
    @Test
    fun compliantArgvHasNoProblems() {
        val ok = argv("--", "/bin/sh", "-c", "echo hi")
        assertEquals(emptyList<String>(), tawcrootArgvProblems(ok))
    }

    /**
     * 事故复现：漏掉 `--` 时 /bin/sh 落在选项区。
     * 这正是实机报 `unknown option: /bin/sh` 的成因。
     */
    @Test
    fun missingSeparatorIsReported() {
        val broken = argv("/bin/sh", "-c", "echo hi")
        val problems = tawcrootArgvProblems(broken)
        assertTrue(
            "应报缺少 -- 分隔符，实际: $problems",
            problems.any { it.contains("--") }
        )
    }

    /** `--` 后面必须有命令，否则等于没指定要跑什么。 */
    @Test
    fun separatorWithoutCommandIsReported() {
        val problems = tawcrootArgvProblems(argv("--"))
        assertTrue("应报 -- 之后没有命令，实际: $problems", problems.any { it.contains("没有命令") })
    }

    /** PRoot 专属的 -0（伪 root）在 tawcroot 上不存在。 */
    @Test
    fun prootOnlyFlagDashZeroIsReported() {
        val problems = tawcrootArgvProblems(argv("-0", "--", "/bin/sh"))
        assertTrue("应报 -0，实际: $problems", problems.any { it.contains("-0") })
    }

    /** PRoot 专属的 -w（工作目录）在 tawcroot 上不存在，用 cd 代替。 */
    @Test
    fun prootOnlyFlagWorkingDirIsReported() {
        val problems = tawcrootArgvProblems(argv("-w", "/root/workspace", "--", "/bin/sh"))
        assertTrue("应报 -w，实际: $problems", problems.any { it.contains("-w") })
    }

    /** `-b` 必须是 src:dst，缺冒号 tawcroot 直接 exit 84。 */
    @Test
    fun bindingWithoutColonIsReported() {
        val bad = listOf("/tawc", "-r", "/rootfs", "-b", "/dev", "--", "/bin/sh")
        val problems = tawcrootArgvProblems(bad)
        assertTrue("应报绑定不是 src:dst，实际: $problems", problems.any { it.contains("src:dst") })
    }

    /** `-b` 后面什么都没有。 */
    @Test
    fun bindingWithoutValueIsReported() {
        val bad = listOf("/tawc", "-r", "/rootfs", "-b")
        val problems = tawcrootArgvProblems(bad)
        assertTrue("应报缺少绑定值，实际: $problems", problems.any { it.contains("缺少绑定值") })
    }

    /** 只读绑定 `src:dst:ro` 也是合法形式，不该误报。 */
    @Test
    fun readOnlyBindingIsAccepted() {
        val ok = listOf("/tawc", "-r", "/rootfs", "-b", "/sys:/sys:ro", "--", "/bin/sh")
        assertEquals(emptyList<String>(), tawcrootArgvProblems(ok))
    }
}
