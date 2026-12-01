package com.nox.feature.agent.domain.root

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RootCommandGatewayTest {
    private val suRunner = mockk<SuRunner>()
    private val pathResolver = mockk<RootPathResolver>()
    private val approvalManager = mockk<RootApprovalManager>()
    private val settings = mockk<RootAccessSettingsStore>()
    private val gateway = RootCommandGateway(
        suRunner = suRunner,
        pathResolver = pathResolver,
        policyEngine = RootPolicyEngine(),
        approvalManager = approvalManager,
        settings = settings
    )

    @Test
    fun disabledRootRejectsBeforeSuDetection() = runTest {
        every { settings.current() } returns RootAccessOptions()

        val result = gateway.execute("id -u", "session", 1_000)

        assertTrue(result.isFailure)
        coVerify(exactly = 0) { suRunner.detect() }
        coVerify(exactly = 0) { suRunner.runVerified(any(), any(), any()) }
    }

    @Test
    fun deniedApprovalNeverExecutesCommand() = runTest {
        every { settings.current() } returns RootAccessOptions(enabled = true)
        coEvery { suRunner.detect() } returns SuDetection(available = true, path = "/system/bin/su")
        coEvery { pathResolver.resolve("/storage/emulated/0/check.txt") } returns "/storage/emulated/0/check.txt"
        coEvery { approvalManager.awaitApproval(any()) } returns RootApprovalChoice.DENY

        val result = gateway.execute("touch /storage/emulated/0/check.txt", "session", 1_000)

        assertTrue(result.isFailure)
        coVerify(exactly = 1) { approvalManager.awaitApproval(match { it.targets.single().realPath == "/storage/emulated/0/check.txt" }) }
        coVerify(exactly = 0) { suRunner.runVerified(any(), any(), any()) }
    }

    @Test
    fun skipConfirmationDoesNotOverrideHardPolicyDenial() = runTest {
        every { settings.current() } returns RootAccessOptions(
            enabled = true,
            skipCommandConfirmation = true
        )
        coEvery { suRunner.detect() } returns SuDetection(available = true, path = "/system/bin/su")
        coEvery { pathResolver.resolve("/data/system/users/0.xml") } returns "/data/system/users/0.xml"

        val result = gateway.execute("touch /data/system/users/0.xml", "session", 1_000)

        assertTrue(result.isFailure)
        coVerify(exactly = 0) { approvalManager.awaitApproval(any()) }
        coVerify(exactly = 0) { suRunner.runVerified(any(), any(), any()) }
    }

    @Test
    fun explicitSkipCanRunOnlyACommandAllowedByPolicy() = runTest {
        every { settings.current() } returns RootAccessOptions(
            enabled = true,
            skipCommandConfirmation = true
        )
        coEvery { suRunner.detect() } returns SuDetection(available = true, path = "/system/bin/su")
        coEvery { pathResolver.resolve("/data/local/tmp/aimax-check") } returns "/data/local/tmp/aimax-check"
        coEvery { suRunner.runVerified(any(), any(), any()) } returns RootExecResult("", 0)

        val result = gateway.execute("touch /data/local/tmp/aimax-check", "session", 1_000)

        assertTrue(result.isSuccess)
        coVerify(exactly = 0) { approvalManager.awaitApproval(any()) }
        coVerify(exactly = 1) { suRunner.runVerified("/system/bin/su", listOf("touch", "/data/local/tmp/aimax-check"), 1_000) }
    }

    @Test
    fun mandatorySettingsConfirmationCannotBeSkipped() = runTest {
        every { settings.current() } returns RootAccessOptions(
            enabled = true,
            skipCommandConfirmation = true
        )
        coEvery { suRunner.detect() } returns SuDetection(available = true, path = "/system/bin/su")
        coEvery { approvalManager.awaitApproval(any()) } returns RootApprovalChoice.ONCE
        coEvery { suRunner.runVerified(any(), any(), any()) } returns RootExecResult("1", 0)

        val result = gateway.execute("settings get secure enabled_accessibility_services", "session", 1_000)

        assertTrue(result.isSuccess)
        coVerify(exactly = 1) { approvalManager.awaitApproval(match { it.reason.contains("settings") }) }
        coVerify(exactly = 1) { suRunner.runVerified("/system/bin/su", listOf("settings", "get", "secure", "enabled_accessibility_services"), 1_000) }
    }
}
