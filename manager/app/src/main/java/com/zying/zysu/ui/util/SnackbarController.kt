package com.zying.zysu.ui.util

import androidx.compose.runtime.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private var activeNoticeOwner: SnackbarController? = null

enum class NoticeDuration(internal val millis: Long?) { Short(4_000), Long(10_000), Indefinite(null) }

class SnackbarController(private val scope: CoroutineScope) {
    internal data class Notice(val text: String, val actionLabel: String?, val dismissible: Boolean, val onAction: () -> Unit)

    internal var notice by mutableStateOf<Notice?>(null)
        private set
    private var expiry: Job? = null

    fun showSnackbar(
        message: String,
        actionLabel: String? = null,
        withDismissAction: Boolean = false,
        duration: NoticeDuration = if (actionLabel == null) NoticeDuration.Short else NoticeDuration.Indefinite,
        onAction: () -> Unit = {},
    ) {
        scope.launch(Dispatchers.Main.immediate) {
            activeNoticeOwner?.clear()
            activeNoticeOwner = this@SnackbarController
            notice = Notice(message, actionLabel, withDismissAction, onAction)
            expiry = duration.millis?.let { millis -> launch { delay(millis); clear() } }
        }
    }

    fun dismiss() {
        scope.launch(Dispatchers.Main.immediate) { clear() }
    }

    internal fun performAction() {
        val action = notice?.onAction ?: return
        clear()
        action()
    }

    private fun clear() {
        expiry?.cancel()
        expiry = null
        notice = null
        if (activeNoticeOwner === this) activeNoticeOwner = null
    }

    @Composable
    internal fun BindToComposition() {
        DisposableEffect(this) { onDispose { clear() } }
    }
}

@Composable
fun rememberSnackbarController(): SnackbarController {
    val scope = rememberCoroutineScope()
    return remember(scope) { SnackbarController(scope) }.also { it.BindToComposition() }
}
