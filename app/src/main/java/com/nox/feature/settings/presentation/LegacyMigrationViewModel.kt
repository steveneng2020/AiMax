package com.nox.feature.settings.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nox.feature.settings.domain.migration.LegacyMigrationContract
import com.nox.feature.settings.domain.migration.LegacyMigrationFinalizer
import com.nox.feature.settings.domain.migration.LegacyMigrationManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LegacyMigrationUiState(
    val stage: LegacyMigrationContract.Stage = LegacyMigrationContract.Stage.Idle,
    val snapshot: LegacyMigrationContract.LegacySnapshot = LegacyMigrationContract.LegacySnapshot(),
    val message: String? = null,
    val error: String? = null,
    /** 上一次迁移收尾留下的结果；非空时页面顶部展示。 */
    val lastResult: String? = null,
    /** 是否连容器 rootfs（20+ GB）一起搬。默认不搬。 */
    val includeRootfs: Boolean = false,
) {
    val running: Boolean get() = stage == LegacyMigrationContract.Stage.Running
}

/**
 * 旧包数据迁移页的状态机。
 *
 * 检查是只读的；迁移会停两个包、改数据目录属主、改名宿主工作目录，必须显式确认。
 * 迁移脚本执行完会杀掉本进程，因此「迁移后」的结果来自 [LegacyMigrationFinalizer]。
 */
@HiltViewModel
class LegacyMigrationViewModel @Inject constructor(
    private val manager: LegacyMigrationManager,
    private val finalizer: LegacyMigrationFinalizer
) : ViewModel() {

    private val _state = MutableStateFlow(
        LegacyMigrationUiState(lastResult = finalizer.lastResult())
    )
    val state: StateFlow<LegacyMigrationUiState> = _state.asStateFlow()

    fun inspect() {
        if (_state.value.running) return
        _state.update {
            it.copy(stage = LegacyMigrationContract.Stage.Checking, error = null)
        }
        viewModelScope.launch {
            manager.inspect()
                .onSuccess { snapshot ->
                    _state.update {
                        it.copy(
                            stage = if (snapshot.installed) {
                                LegacyMigrationContract.Stage.Ready
                            } else {
                                LegacyMigrationContract.Stage.Idle
                            },
                            snapshot = snapshot,
                        )
                    }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            stage = LegacyMigrationContract.Stage.Failed,
                            error = error.message ?: "检查旧包失败",
                        )
                    }
                }
        }
    }

    fun setIncludeRootfs(value: Boolean) {
        _state.update { it.copy(includeRootfs = value) }
    }

    fun migrate() {
        val snapshot = _state.value.snapshot
        if (!snapshot.installed) {
            _state.update { it.copy(error = "未检测到旧包数据，请先点「重新检查」") }
            return
        }
        if (_state.value.running) return
        _state.update {
            it.copy(stage = LegacyMigrationContract.Stage.Running, error = null, message = "正在迁移…")
        }
        viewModelScope.launch {
            manager.migrate(snapshot, includeRootfs = _state.value.includeRootfs)
                .onSuccess {
                    _state.update {
                        it.copy(
                            stage = LegacyMigrationContract.Stage.Done,
                            message = "迁移已写入，应用即将重启；重启后完成收尾",
                        )
                    }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            stage = LegacyMigrationContract.Stage.Failed,
                            error = error.message ?: "迁移失败",
                        )
                    }
                }
        }
    }

    fun dismissLastResult() {
        finalizer.clearLastResult()
        _state.update { it.copy(lastResult = null) }
    }
}
