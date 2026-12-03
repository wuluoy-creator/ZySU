package ui.screen.moreSettings.component

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.Item
import com.itos.coui.shape.CouiShape
import com.itos.coui.slider.Slider
import com.itos.coui.theme.CouiTheme
import com.zying.zysu.R
import com.zying.zysu.ui.component.*
import com.zying.zysu.ui.theme.AppBackgroundImage
import com.zying.zysu.ui.theme.AppBackgroundPreferences
import com.zying.zysu.ui.theme.ArtworkImportResult
import com.zying.zysu.ui.theme.LocalAppBackground
import com.zying.zysu.ui.theme.ZysuColors
import com.zying.zysu.ui.theme.ZysuType
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
internal fun AppBackgroundSetting() {
    val context = LocalContext.current.applicationContext
    val background = LocalAppBackground.current
    val scope = rememberCoroutineScope()
    var expanded by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<Int?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !busy) scope.launch {
            busy = true
            error = null
            try {
                error = when (AppBackgroundPreferences.import(context, uri)) {
                    ArtworkImportResult.Success -> null
                    ArtworkImportResult.TooLarge -> R.string.home_card_artwork_too_large
                    ArtworkImportResult.InvalidImage -> R.string.home_card_artwork_invalid
                    ArtworkImportResult.Failed -> R.string.home_card_artwork_error
                }
            } finally {
                busy = false
            }
        }
    }
    val title = stringResource(R.string.appearance_background)
    Item(
        onClick = { error = null; expanded = true },
        icon = { Glyph(CouiIcons.Outlined.Photo, null) },
        title = { AppText(title, style = ZysuType.heading) },
        summary = {
            AppText(stringResource(if (background.file == null) R.string.appearance_background_default else R.string.appearance_background_custom),
                style = ZysuType.supporting)
        },
        trailing = { Glyph(CouiIcons.Outlined.Next, null) },
    )
    if (!expanded) return

    var componentOpacity by rememberSaveable(background.file, background.componentOpacity) {
        mutableFloatStateOf(background.componentOpacity)
    }
    val savedOverlayOpacity = background.resolvedOverlayOpacity(CouiTheme.isDark)
    var overlayOpacity by rememberSaveable(background.file, savedOverlayOpacity) {
        mutableFloatStateOf(savedOverlayOpacity)
    }
    val componentOpacityLabel = stringResource(R.string.appearance_component_opacity)
    val overlayLabel = stringResource(R.string.appearance_background_overlay_opacity)
    val canAdjustOpacity = !busy && background.file != null
    ModalPanel(
        centered = true,
        onDismissRequest = { if (!busy) expanded = false },
        heading = { AppText(title) },
        primaryActions = {
            ActionButton(onClick = { expanded = false }, enabled = !busy, variant = ActionVariant.Quiet) {
                AppText(stringResource(R.string.home_card_artwork_close))
            }
        },
        body = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val backdrop = CouiTheme.colorScheme.background
                Box(Modifier.fillMaxWidth().height(108.dp).clip(CouiShape(16.dp)).background(backdrop),
                    contentAlignment = Alignment.Center) {
                    background.file?.let { AppBackgroundImage(it, backdrop, overlayOpacity, Modifier.matchParentSize()) }
                    SurfaceBox(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        shape = CouiShape(12.dp),
                        color = ZysuColors.opaqueCard.copy(alpha = componentOpacity),
                    ) {
                        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            AppText(componentOpacityLabel, Modifier.weight(1f), style = ZysuType.heading)
                            AppText(stringResource(R.string.home_card_artwork_percentage, (componentOpacity * 100).roundToInt()), style = ZysuType.supporting)
                        }
                    }
                }
                Slider(
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = componentOpacityLabel },
                    value = componentOpacity,
                    onValueChange = { componentOpacity = it },
                    onValueChangeFinished = { AppBackgroundPreferences.setComponentOpacity(context, componentOpacity) },
                    enabled = canAdjustOpacity,
                )
                AppText(stringResource(R.string.appearance_component_opacity_help), style = ZysuType.supporting,
                    color = CouiTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    AppText(overlayLabel, Modifier.weight(1f), style = ZysuType.heading)
                    AppText(stringResource(R.string.home_card_artwork_percentage, (overlayOpacity * 100).roundToInt()),
                        style = ZysuType.supporting)
                }
                Slider(
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = overlayLabel },
                    value = overlayOpacity,
                    onValueChange = { overlayOpacity = it },
                    onValueChangeFinished = { AppBackgroundPreferences.setOverlayOpacity(context, overlayOpacity) },
                    enabled = canAdjustOpacity,
                )
                if (busy) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        ActivityIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        AppText(stringResource(R.string.home_card_artwork_busy))
                    }
                }
                error?.let { AppText(stringResource(it), color = ZysuColors.danger) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ActionButton(onClick = { picker.launch(arrayOf("image/*")) }, enabled = !busy, variant = ActionVariant.Tonal) {
                        AppText(stringResource(if (background.file == null) R.string.home_card_artwork_import else R.string.home_card_artwork_replace))
                    }
                    if (background.file != null) {
                        ActionButton(
                            enabled = !busy,
                            variant = ActionVariant.Quiet,
                            onClick = {
                                scope.launch {
                                    busy = true
                                    try {
                                        error = if (AppBackgroundPreferences.remove(context)) null else R.string.home_card_artwork_error
                                    } finally {
                                        busy = false
                                    }
                                }
                            },
                        ) { AppText(stringResource(R.string.home_card_artwork_remove)) }
                    }
                }
            }
        },
    )
}
