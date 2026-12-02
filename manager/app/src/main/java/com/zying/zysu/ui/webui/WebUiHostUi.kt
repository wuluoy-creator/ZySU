package com.zying.zysu.ui.webui

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.itos.coui.dialog.CouiDialogAction
import com.zying.zysu.ui.component.AppText
import com.zying.zysu.ui.component.FormField
import com.zying.zysu.ui.component.ManagerDialog
import com.zying.zysu.ui.component.ActionButton
import com.zying.zysu.ui.component.ActionVariant
import com.zying.zysu.ui.component.SurfaceBox
import com.zying.zysu.ui.theme.ZysuTheme
import com.zying.zysu.ui.theme.ZysuType
import com.dergoogler.mmrl.webui.R as WebUiResources

internal sealed interface WebUiDialogRequest {
    val title: String
    val onClose: () -> Unit
}

// Constructor signatures match the requests emitted by the pinned WebUI-X library.
internal class WebUiConfirmation(
    override val title: String,
    val description: String,
    val onConfirm: () -> Unit,
    override val onClose: () -> Unit = {},
    val confirmLabel: String? = null,
    val cancelLabel: String? = null,
) : WebUiDialogRequest

@Suppress("UNUSED_PARAMETER")
internal class WebUiPrompt(
    override val title: String,
    val initialValue: String,
    onValueChange: ((String) -> Unit)? = null,
    val onConfirm: (String) -> Unit,
    override val onClose: () -> Unit,
    validate: ((String) -> Boolean)? = null,
) : WebUiDialogRequest

// Called by the WebUI-X bytecode patch after it discards the legacy dialog palette.
internal fun showWebUiConfirmation(context: Context, request: WebUiConfirmation) {
    enqueueWebUiDialog(context, request)
}

internal fun showWebUiPrompt(context: Context, request: WebUiPrompt) {
    enqueueWebUiDialog(context, request)
}

private fun enqueueWebUiDialog(context: Context, request: WebUiDialogRequest) {
    val activity = context as? WebUIXActivity
    if (activity == null) request.onClose() else activity.enqueueDialog(request)
}

@Composable
internal fun WebUiDialog(request: WebUiDialogRequest, finish: (() -> Unit) -> Unit) {
    val dismiss = { finish(request.onClose) }
    val ok = stringResource(android.R.string.ok)
    val cancel = stringResource(android.R.string.cancel)
    when (request) {
        is WebUiConfirmation -> ManagerDialog(
            title = request.title,
            message = request.description,
            primary = CouiDialogAction(request.confirmLabel ?: ok, onClick = { finish(request.onConfirm) }),
            secondary = CouiDialogAction(request.cancelLabel ?: cancel, onClick = dismiss),
            onDismissRequest = dismiss,
        )
        is WebUiPrompt -> {
            var value by rememberSaveable { mutableStateOf(request.initialValue) }
            ManagerDialog(
                title = request.title,
                primary = CouiDialogAction(ok, onClick = { finish { request.onConfirm(value) } }),
                secondary = CouiDialogAction(cancel, onClick = dismiss),
                onDismissRequest = dismiss,
            ) {
                FormField(value, { value = it }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            }
        }
    }
}

@Composable
internal fun WebUiErrorScreen(
    title: String,
    description: String,
    icon: Int? = null,
    suggestions: List<String> = emptyList(),
    errorCode: String,
    onRefresh: () -> Unit = {},
    moreInfoText: Int = WebUiResources.string.more_info,
    onMoreInfo: () -> Unit = {},
) {
    ZysuTheme {
        SurfaceBox(Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.fillMaxSize().systemBarsPadding()
                    .verticalScroll(rememberScrollState()).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            ) {
                if (icon != null) Image(painterResource(icon), null, Modifier.size(48.dp))
                AppText(title, style = ZysuType.pageTitle)
                WebUiErrorDescription(description)
                for (suggestion in suggestions) AppText(suggestion)
                AppText(errorCode, style = ZysuType.caption)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionButton(onClick = onRefresh) { AppText(stringResource(WebUiResources.string.refresh)) }
                    ActionButton(onClick = onMoreInfo, variant = ActionVariant.Outline) { AppText(stringResource(moreInfoText)) }
                }
            }
        }
    }
}

@Composable
internal fun WebUiErrorDescription(description: String) {
    AppText(description, style = ZysuType.body)
}
