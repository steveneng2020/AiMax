package com.nox.feature.agent.domain.root

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Root 的独立授权层。所有权限默认关闭，网关每次执行时重新读取。 */
data class RootAccessOptions(
    val enabled: Boolean = false,
    val allowOtherAppData: Boolean = false,
    val skipCommandConfirmation: Boolean = false
)

@Singleton
class RootAccessSettingsStore @Inject constructor(
    @ApplicationContext context: Context
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()

    private val mutableOptions = MutableStateFlow(readOptions())
    val options: StateFlow<RootAccessOptions> = mutableOptions.asStateFlow()

    fun current(): RootAccessOptions = synchronized(lock) {
        readOptions().also { mutableOptions.value = it }
    }

    fun setEnabled(enabled: Boolean) = update { current ->
        if (enabled) current.copy(enabled = true)
        else RootAccessOptions()
    }

    fun setAllowOtherAppData(allowed: Boolean) = update { current ->
        current.copy(allowOtherAppData = current.enabled && allowed)
    }

    fun setSkipCommandConfirmation(skip: Boolean) = update { current ->
        current.copy(skipCommandConfirmation = current.enabled && skip)
    }

    private inline fun update(transform: (RootAccessOptions) -> RootAccessOptions) {
        synchronized(lock) {
            val next = transform(readOptions())
            prefs.edit()
                .putBoolean(KEY_ENABLED, next.enabled)
                .putBoolean(KEY_OTHER_APP_DATA, next.allowOtherAppData)
                .putBoolean(KEY_SKIP_CONFIRMATION, next.skipCommandConfirmation)
                .apply()
            mutableOptions.value = next
        }
    }

    private fun readOptions() = RootAccessOptions(
        enabled = prefs.getBoolean(KEY_ENABLED, false),
        allowOtherAppData = prefs.getBoolean(KEY_ENABLED, false) &&
            prefs.getBoolean(KEY_OTHER_APP_DATA, false),
        skipCommandConfirmation = prefs.getBoolean(KEY_ENABLED, false) &&
            prefs.getBoolean(KEY_SKIP_CONFIRMATION, false)
    )

    private companion object {
        const val PREFS_NAME = "root_access"
        const val KEY_ENABLED = "root_enabled_v2"
        const val KEY_OTHER_APP_DATA = "root_other_app_data_v2"
        const val KEY_SKIP_CONFIRMATION = "root_skip_confirmation_v2"
    }
}
