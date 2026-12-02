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
    /**
     * 是否把旧工作目录改名为 `AiMax开发`。**默认关**。
     *
     * 2026-12-02 事故：默认开 + 脚本无条件 `mv`，旧包 `com.aigo` 启动即崩、
     * 之后再也打不开——它的路径配置全指向旧名。旧包还装着时只允许关。
     */
    val renameWorkDir: Boolean = LegacyMigrationContract.WORK_DIR_RENAME_DEFAULT,
) {
    val running: Boolean get() = stage == LegacyMigrationContract.Stage.Running

    /** 旧包还在，就不许改名；界面据此禁用开关。 */
    val renameBlocked: Boolean get() = snapshot.legacyPackageInstalled
}

/**
 * 旧包数据迁移页的状态机。
 *
 * 检查是只读的；迁移会停两个包、改数据目录属主、（可选）改名宿主工作目录，必须显式确认。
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
                            // 旧包还在时把开关强制关掉，避免用户误开后再撞同一个坑。
                            renameWorkDir = it.renameWorkDir && !snapshot.legacyPackageInstalled,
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

    fun setRenameWorkDir(value: Boolean) {
        // 旧包仍装着时直接拒绝，而不是让脚本里那道保护去兜底——
        // 页面上的开关状态必须和脚本的真实行为一致，否则用户以为改了名其实没改。
        if (value && _state.value.snapshot.legacyPackageInstalled) return
        _state.update { it.copy(renameWorkDir = value) }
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
            manager.migrate(
                snapshot,
                workDirRename = _state.value.renameWorkDir,
                includeRootfs = _state.value.includeRootfs
            )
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

    /** 撤回被上一轮迁移改走的工作目录名（救旧包）。 */
    fun repairWorkDir() {
        if (_state.value.running) return
        _state.update { it.copy(stage = LegacyMigrationContract.Stage.Running, error = null) }
        viewModelScope.launch {
            manager.repairWorkDirRename()
                .onSuccess { text ->
                    _state.update {
                        it.copy(
                            stage = LegacyMigrationContract.Stage.Done,
                            message = text,
                            lastResult = text,
                        )
                    }
                    inspect()
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            stage = LegacyMigrationContract.Stage.Failed,
                            error = error.message ?: "撤回改名失败",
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
