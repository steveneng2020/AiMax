package com.nox.feature.agent.domain.root

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RootAccessSettingsStoreTest {
    companion object {
        @JvmStatic
        @BeforeClass
        fun guardContainerEnvironment() {
            val androidContainer = java.io.File("/system").exists() ||
                System.getProperty("java.library.path")?.contains("/data/app") == true
            assumeTrue("Robolectric native libraries are unavailable in the Android PRoot container", !androidContainer)
        }
    }

    private fun store(): RootAccessSettingsStore {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("root_access", Context.MODE_PRIVATE).edit().clear().commit()
        return RootAccessSettingsStore(context)
    }

    @Test
    fun allRootCapabilitiesDefaultOff() {
        val store = store()
        assertEquals(RootAccessOptions(), store.current())
        assertFalse(store.current().enabled)
        assertFalse(store.current().allowOtherAppData)
        assertFalse(store.current().skipCommandConfirmation)
    }

    @Test
    fun sensitiveAccessAndSkipConfirmationRequireRootEnabled() {
        val store = store()
        store.setAllowOtherAppData(true)
        store.setSkipCommandConfirmation(true)
        assertEquals(RootAccessOptions(), store.current())

        store.setEnabled(true)
        store.setAllowOtherAppData(true)
        store.setSkipCommandConfirmation(true)
        assertEquals(RootAccessOptions(true, true, true), store.current())
    }

    @Test
    fun disablingRootRevokesAllAdditionalCapabilities() {
        val store = store()
        store.setEnabled(true)
        store.setAllowOtherAppData(true)
        store.setSkipCommandConfirmation(true)
        store.setEnabled(false)
        assertEquals(RootAccessOptions(), store.current())
    }

    @Test
    fun optionsPersistAcrossStoreInstances() {
        val first = store()
        first.setEnabled(true)
        first.setAllowOtherAppData(true)
        val second = RootAccessSettingsStore(ApplicationProvider.getApplicationContext())
        assertTrue(second.current().enabled)
        assertTrue(second.current().allowOtherAppData)
        assertFalse(second.current().skipCommandConfirmation)
    }
}
