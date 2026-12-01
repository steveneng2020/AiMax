package com.nox.feature.agent.domain.root

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RootPolicyEngineTest {
    private val engine = RootPolicyEngine()
    private suspend fun evaluate(vararg args: String, allowOtherAppData: Boolean = false): RootVerdict =
        engine.evaluate(args.toList(), allowOtherAppData) { it }

    @Test
    fun appPrivateDataIsDeniedByDefaultAndAllowedOnlyBySeparateSwitch() = runTest {
        val command = arrayOf("cat", "/data/user/0/com.example.bank/shared_prefs/auth.xml")
        assertTrue(evaluate(*command) is RootVerdict.Deny)
        val enabled = evaluate(*command, allowOtherAppData = true)
        assertTrue(enabled is RootVerdict.Allow)
    }

    @Test
    fun symlinkResolvedIntoAnotherAppDataIsDenied() = runTest {
        val verdict = engine.evaluate(listOf("cat", "/tmp/alias/token")) {
            "/data/data/com.example.bank/token"
        }
        assertTrue(verdict is RootVerdict.Deny)
    }

    @Test
    fun ownAppPrivateDataDoesNotRequireOtherAppSwitch() = runTest {
        val ownPath = "/data/user/0/${com.nox.BuildConfig.APPLICATION_ID}/files/state"
        assertTrue(evaluate("cat", ownPath) is RootVerdict.Allow)
    }

    @Test
    fun recursiveScanOfDataRootIsDeniedWithoutSensitiveSwitch() = runTest {
        assertTrue(evaluate("find", "/data", "-maxdepth", "2") is RootVerdict.Deny)
        assertTrue(evaluate("grep", "token", "/data/user/0/com.example.bank") is RootVerdict.Deny)
    }

    @Test
    fun rootWritesToSystemDirectoriesRemainHardDenied() = runTest {
        val verdict = evaluate("touch", "/system/bin/marker", allowOtherAppData = true)
        assertTrue(verdict is RootVerdict.Deny)
    }

    @Test
    fun systemServiceDataAndAndroidSystemDataRemainHardDenied() = runTest {
        assertTrue(evaluate("cat", "/data/system/users/0.xml", allowOtherAppData = true) is RootVerdict.Deny)
        assertTrue(evaluate("touch", "/data/system/users/0.xml", allowOtherAppData = true) is RootVerdict.Deny)
        assertTrue(evaluate("cat", "/proc/self/maps", allowOtherAppData = true) is RootVerdict.Deny)
    }

    @Test
    fun sharedAndroidAppDataRequiresSeparateToggle() = runTest {
        val path = "/storage/emulated/0/Android/data/com.example.bank/files/token"
        assertTrue(evaluate("cat", path) is RootVerdict.Deny)
        assertTrue(evaluate("cat", path, allowOtherAppData = true) is RootVerdict.Allow)
    }

    @Test
    fun diagnosticsRequireSensitiveDataToggleAndStillRequireConfirmation() = runTest {
        assertTrue(evaluate("logcat") is RootVerdict.Deny)
        assertTrue(evaluate("dumpsys", "activity", allowOtherAppData = true) is RootVerdict.Ask)
        assertTrue(evaluate("dumpsys", "activity", allowOtherAppData = true).let {
            it is RootVerdict.Ask && it.mandatoryConfirmation
        })
        assertTrue(evaluate("logcat", "-f=/data/local/tmp/out", allowOtherAppData = true) is RootVerdict.Deny)
    }

    @Test
    fun recursiveFilesystemRootsRemainDeniedEvenWithSensitiveToggle() = runTest {
        assertTrue(evaluate("du", "/data", allowOtherAppData = true) is RootVerdict.Deny)
        assertTrue(evaluate("ls", "-R", "/", allowOtherAppData = true) is RootVerdict.Deny)
    }

    @Test
    fun settingsMutationsRequireMandatoryConfirmation() = runTest {
        val put = evaluate("settings", "put", "secure", "enabled_accessibility_services", "x/y")
        assertTrue(put is RootVerdict.Ask && put.mandatoryConfirmation)
        val get = evaluate("settings", "get", "secure", "enabled_accessibility_services")
        assertTrue(get is RootVerdict.Ask && get.mandatoryConfirmation)
    }

    @Test
    fun onlyKnownSettingsSubcommandsAreAccepted() = runTest {
        assertTrue(evaluate("settings", "delete", "secure", "key") is RootVerdict.Ask)
        assertTrue(evaluate("settings", "reset", "secure") is RootVerdict.Deny)
    }

    @Test
    fun modelCannotSelectAlternateExecutablePaths() = runTest {
        assertTrue(evaluate("/system/bin/cat", "/etc/passwd") is RootVerdict.Deny)
        assertTrue(evaluate("busybox", "cat", "/etc/passwd") is RootVerdict.Deny)
    }

    @Test
    fun writesToNonAppSystemDataRemainDeniedEvenWithSensitiveToggle() = runTest {
        assertTrue(evaluate("touch", "/data/local/tmp/ok", allowOtherAppData = true) is RootVerdict.Allow)
        assertTrue(evaluate("touch", "/data/app/com.example.bank/base.apk", allowOtherAppData = true) is RootVerdict.Deny)
        assertTrue(evaluate("touch", "/data/system/users/0.xml", allowOtherAppData = true) is RootVerdict.Deny)
    }

    @Test
    fun interpretersAndUnknownCommandsAreDenied() = runTest {
        assertTrue(evaluate("sh", "-c", "cat /data/data/com.example.bank/x", allowOtherAppData = true) is RootVerdict.Deny)
        assertTrue(evaluate("python3", "-c", "print(1)", allowOtherAppData = true) is RootVerdict.Deny)
        assertTrue(evaluate("chmodx", "/tmp/x", allowOtherAppData = true) is RootVerdict.Deny)
    }

    @Test
    fun findExecAndSymlinkFollowingAreDenied() = runTest {
        assertTrue(evaluate("find", "/tmp", "-exec", "cat", "{}", ";") is RootVerdict.Deny)
        assertTrue(evaluate("find", "/tmp", "-L") is RootVerdict.Deny)
        assertTrue(evaluate("grep", "-R", "needle", "/tmp") is RootVerdict.Deny)
    }

    @Test
    fun externalWriteRequiresConfirmationButWorkspaceWriteIsClassifiedSafe() = runTest {
        assertTrue(evaluate("touch", "/storage/emulated/0/test.txt") is RootVerdict.Ask)
        assertTrue(evaluate("touch", "/storage/emulated/0/Android/data/com.aimax/tmp.txt") is RootVerdict.Allow)
    }

    @Test
    fun fileCommandsRequireExplicitAbsoluteTargets() = runTest {
        assertTrue(evaluate("cat") is RootVerdict.Deny)
        assertTrue(evaluate("cat", "relative.txt") is RootVerdict.Deny)
        assertTrue(evaluate("find", ".") is RootVerdict.Deny)
    }
}
