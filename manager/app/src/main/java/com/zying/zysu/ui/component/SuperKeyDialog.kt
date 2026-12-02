package com.zying.zysu.ui.component

import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.theme.CouiTheme
import com.zying.zysu.ui.component.compat.AppGlyph
import com.zying.zysu.ui.theme.*
import com.zying.zysu.ui.component.*
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.zying.zysu.R
import com.zying.zysu.superkey.encodeSuperKey
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * SuperKey authentication dialog state
 */
sealed interface SuperKeyAuthResult {
    data class Success(val superKey: String) : SuperKeyAuthResult
    object Canceled : SuperKeyAuthResult
    data class Error(val message: String) : SuperKeyAuthResult
}

interface SuperKeyDialogHandle {
    val isShown: Boolean
    fun show()
    fun hide()
    suspend fun awaitSuperKey(): SuperKeyAuthResult
}

class SuperKeyDialogState : SuperKeyDialogHandle {
    internal var isVisible by mutableStateOf(false)
        private set
    
    internal var onResult: ((SuperKeyAuthResult) -> Unit)? = null
    
    override val isShown: Boolean
        get() = isVisible

    override fun show() {
        isVisible = true
    }

    override fun hide() {
        isVisible = false
    }

    override suspend fun awaitSuperKey(): SuperKeyAuthResult {
        return kotlinx.coroutines.suspendCancellableCoroutine { continuation ->
            onResult = { result ->
                if (continuation.isActive) {
                    continuation.resumeWith(Result.success(result))
                }
                onResult = null
            }
            show()
            continuation.invokeOnCancellation {
                hide()
                onResult = null
            }
        }
    }

    internal fun submitResult(result: SuperKeyAuthResult) {
        onResult?.invoke(result)
        hide()
    }
}

@Composable
fun rememberSuperKeyDialog(): SuperKeyDialogHandle {
    return remember { SuperKeyDialogState() }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SuperKeyDialog(
    state: SuperKeyDialogHandle,
    title: String = stringResource(id = R.string.superkey_auth_title),
    subtitle: String = stringResource(id = R.string.superkey_auth_subtitle),
    onAuthenticate: suspend (String) -> Boolean,
    onResult: (SuperKeyAuthResult) -> Unit = {}
) {
    if (state !is SuperKeyDialogState) return

    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val failed = stringResource(R.string.superkey_auth_failed)
    val invalid = stringResource(R.string.superkey_invalid)
    var input by remember { mutableStateOf("") }
    var reveal by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var authJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    LaunchedEffect(state.isVisible) {
        if (!state.isVisible) {
            authJob?.cancel()
            input = ""
            reveal = false
            busy = false
            error = null
        }
    }
    fun finish(result: SuperKeyAuthResult) {
        state.submitResult(result)
        onResult(result)
    }
    val dismiss = { if (!busy) finish(SuperKeyAuthResult.Canceled) }
    ManagerDialog(
        title = title,
        message = subtitle,
        visible = state.isVisible,
        onDismissRequest = dismiss,
        properties = DialogProperties(dismissOnBackPress = !busy, dismissOnClickOutside = !busy, usePlatformDefaultWidth = false),
        primary = CouiDialogAction(stringResource(R.string.superkey_authenticate), onClick = {
            val key = input
            if (encodeSuperKey(key) == null) {
                error = invalid
            } else {
                busy = true
                keyboard?.hide()
                authJob = scope.launch {
                    try {
                        if (onAuthenticate(key)) finish(SuperKeyAuthResult.Success(key)) else error = failed
                    } catch (canceled: kotlinx.coroutines.CancellationException) {
                        throw canceled
                    } catch (failure: Exception) {
                        error = failure.message ?: failed
                    } finally {
                        busy = false
                    }
                }
            }
        }, enabled = input.isNotEmpty() && !busy, style = CouiDialogActionStyle.Primary),
        secondary = CouiDialogAction(stringResource(android.R.string.cancel), dismiss, enabled = !busy),
    ) {
        LaunchedEffect(state.isVisible) {
            if (state.isVisible) {
                delay(100)
                focus.requestFocus()
            }
        }
        Column(Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FormField(
                value = input,
                onValueChange = { input = it; error = null },
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                label = { AppText(stringResource(R.string.superkey_input_hint)) },
                placeholder = { AppText(stringResource(R.string.superkey_input_placeholder)) },
                visualTransformation = if (reveal) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { keyboard?.hide() }),
                singleLine = true, enabled = !busy, isError = error != null,
                supportingText = error?.let { { AppText(it) } },
                trailingIcon = {
                    GlyphButton(onClick = { reveal = !reveal }, enabled = !busy) {
                        Glyph(if (reveal) AppGlyph.VisibilityOff else AppGlyph.Visibility,
                            stringResource(if (reveal) R.string.hide_password else R.string.show_password))
                    }
                },
            )
            if (busy) ProgressTrack()
        }
    }
}
