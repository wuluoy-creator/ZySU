package com.zying.zysu.ui.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.itos.coui.icons.CouiIcons
import com.itos.coui.theme.CouiTheme
import com.zying.zysu.R
import com.zying.zysu.ui.theme.ZysuType
import com.zying.zysu.ui.util.SnackbarController

@Composable
fun ZysuSnackbar(controller: SnackbarController, modifier: Modifier = Modifier) {
    val notice = controller.notice
    var presented by remember(controller) { mutableStateOf(notice) }
    if (notice != null) SideEffect { presented = notice }
    val colors = CouiTheme.colorScheme
    AnimatedVisibility(notice != null, modifier, enter = fadeIn(), exit = fadeOut()) {
        (notice ?: presented)?.let { message ->
            Panel(Modifier.widthIn(max = 520.dp).fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, color = colors.container) {
                AppText(message.text, Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 12.dp), style = ZysuType.supporting)
                if (message.actionLabel != null || message.dismissible) {
                    Row(Modifier.align(androidx.compose.ui.Alignment.End).padding(end = 8.dp)) {
                        message.actionLabel?.let { label ->
                            ActionButton(onClick = controller::performAction, variant = ActionVariant.Quiet) { AppText(label) }
                        }
                        if (message.dismissible) GlyphButton(onClick = controller::dismiss) {
                            Glyph(CouiIcons.Outlined.Close, stringResource(R.string.cancel))
                        }
                    }
                }
            }
        }
    }
}
