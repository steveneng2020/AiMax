package com.nox.feature.settings.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nox.feature.agent.domain.root.RootAccessOptions
import com.nox.feature.agent.domain.root.RootAccessSettingsStore
import com.nox.feature.agent.domain.root.SuRunner
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class RootAccessState(
    val checking: Boolean = false,
    val probed: Boolean = false,
    val available: Boolean = false,
    val suPath: String? = null,
    val options: RootAccessOptions = RootAccessOptions()
)

@HiltViewModel
class RootAccessViewModel @Inject constructor(
    private val suRunner: SuRunner,
    private val settings: RootAccessSettingsStore
) : ViewModel() {

    private val _state = MutableStateFlow(RootAccessState(options = settings.current()))
    val state: StateFlow<RootAccessState> = _state.asStateFlow()
    private var probeGeneration = 0L

    fun refresh(forceProbe: Boolean = false) {
        val generation = ++probeGeneration
        // Root 关闭时进入页面不运行 su；只有用户显式点“重新检测”才探测。
        val options = settings.current()
        if (!options.enabled && !forceProbe) {
            // A closed Root gate is not a reason to invoke su on page entry or refresh.
            _state.update { it.copy(checking = false, options = options) }
            return
        }
        _state.update { it.copy(checking = true, options = options) }
        viewModelScope.launch {
            val detection = runCatching { suRunner.detect() }.getOrNull()
            if (generation != probeGeneration) return@launch
            if (detection?.available != true && settings.current().enabled) settings.setEnabled(false)
            _state.update {
                it.copy(
                    checking = false,
                    probed = true,
                    available = detection?.available == true,
                    suPath = detection?.path,
                    options = settings.current()
                )
            }
        }
    }

    fun setEnabled(enabled: Boolean) {
        val generation = ++probeGeneration
        if (!enabled) {
            settings.setEnabled(false)
            _state.update { it.copy(options = settings.current(), available = false, probed = false, suPath = null) }
            return
        }
        _state.update { it.copy(checking = true) }
        viewModelScope.launch {
            val detection = runCatching { suRunner.detect() }.getOrNull()
            if (generation != probeGeneration) return@launch
            val available = detection?.available == true
            if (available) settings.setEnabled(true)
            _state.update {
                it.copy(
                    checking = false,
                    probed = true,
                    available = available,
                    suPath = detection?.path,
                    options = settings.current()
                )
            }
        }
    }

    fun setAllowOtherAppData(enabled: Boolean) {
        settings.setAllowOtherAppData(enabled)
        _state.update { it.copy(options = settings.current()) }
    }

    fun setSkipCommandConfirmation(enabled: Boolean) {
        settings.setSkipCommandConfirmation(enabled)
        _state.update { it.copy(options = settings.current()) }
    }
}
