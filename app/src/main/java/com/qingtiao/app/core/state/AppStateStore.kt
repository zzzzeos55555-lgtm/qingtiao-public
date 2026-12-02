package com.qingtiao.app.core.state

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Cross-process-local change signal shared by repositories that do not expose a
 * Room Flow directly, such as SharedPreferences settings and cloud sync.
 */
object AppStateStore {
    private val _revision = MutableStateFlow(0L)
    val revision = _revision.asStateFlow()

    fun notifyChanged() {
        _revision.update { it + 1L }
    }
}
