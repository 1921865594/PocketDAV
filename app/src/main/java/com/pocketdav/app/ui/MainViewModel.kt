package com.pocketdav.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.pocketdav.app.data.AppSettings
import com.pocketdav.app.data.ServerState
import com.pocketdav.app.data.ServerStatus
import com.pocketdav.app.data.SettingsRepository
import com.pocketdav.app.service.DavService
import com.pocketdav.app.service.RootSmbForwarder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext


enum class RootAccessState { UNKNOWN, CHECKING, GRANTED, DENIED }

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = SettingsRepository.get(app)
    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val settings = repo.settings
    val info = ServerState.info
    val stats = ServerState.stats
    val log = ServerState.log

    private val _rootAccess = MutableStateFlow(RootAccessState.UNKNOWN)
    val rootAccess: StateFlow<RootAccessState> = _rootAccess.asStateFlow()

    fun start() = DavService.start(getApplication())

    fun stop() = DavService.stop(getApplication())

    fun isActive() = info.value.status == ServerStatus.RUNNING || info.value.status == ServerStatus.STARTING

    fun update(transform: (AppSettings) -> AppSettings) = repo.update(transform)

    fun clearLog() = ServerState.clearLog()

    /** Explicit user action: this may display a Magisk/SuperSU authorization prompt. */
    fun checkRootAccess() {
        if (_rootAccess.value == RootAccessState.CHECKING) return
        uiScope.launch {
            _rootAccess.value = RootAccessState.CHECKING
            val granted = withContext(Dispatchers.IO) { RootSmbForwarder.hasRootAccess() }
            _rootAccess.value = if (granted) RootAccessState.GRANTED else RootAccessState.DENIED
        }
    }

    fun setRootSmbEnabled(enabled: Boolean) {
        if (!enabled) {
            repo.update { it.copy(rootSmbEnabled = false) }
            return
        }
        if (_rootAccess.value == RootAccessState.GRANTED) {
            repo.update { it.copy(rootSmbEnabled = true) }
        } else {
            checkRootAccess()
        }
    }

    override fun onCleared() {
        uiScope.cancel()
        super.onCleared()
    }
}
