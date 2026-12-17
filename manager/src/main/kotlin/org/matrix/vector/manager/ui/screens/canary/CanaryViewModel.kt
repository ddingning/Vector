package org.matrix.vector.manager.ui.screens.canary

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.matrix.vector.manager.BuildConfig
import org.matrix.vector.manager.data.github.ClosedIssue
import org.matrix.vector.manager.data.repository.CanaryBoard
import org.matrix.vector.manager.data.repository.CanaryLayout
import org.matrix.vector.manager.di.ServiceLocator
import org.matrix.vector.manager.logW

class CanaryViewModel : ViewModel() {

    private val daemon = ServiceLocator.daemon
    private val github = ServiceLocator.github
    private val updates = ServiceLocator.frameworkUpdates

    private val closed = MutableStateFlow<List<ClosedIssue>>(emptyList())
    private val attempted = MutableStateFlow(false)

    val board: StateFlow<CanaryBoard> =
        combine(updates.state, closed, attempted) { state, issues, asked ->
                CanaryLayout.build(state, issues, asked)
            }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CanaryBoard())

    init {
        viewModelScope.launch {
            val installed =
                daemon
                    .getFrameworkVersionCode()
                    .getOrElse { e ->
                        logW("canary: framework version unavailable, using the manager's own", e)
                        0L
                    }
                    .takeIf { it > 0 } ?: BuildConfig.VERSION_CODE.toLong()
            updates.refresh(installed, daemon.getBuildStamp().getOrNull())
            attempted.value = true
        }
        viewModelScope.launch {
            closed.value = github.closedIssues()
        }
    }
}
