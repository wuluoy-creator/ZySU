package ui.screen.moreSettings.component

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.itos.coui.layout.Divider
import com.itos.coui.slider.Slider
import com.itos.coui.theme.CouiTheme
import com.zying.zysu.R
import com.zying.zysu.ui.component.*
import com.zying.zysu.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
internal fun FontAppearanceSetting() {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val appearance = LocalFontAppearance.current
    var draftScale by rememberSaveable(appearance.scale) { mutableFloatStateOf(appearance.scale) }
    var busy by remember { mutableStateOf(false) }
    var problem by rememberSaveable { mutableStateOf<CustomFontProblem?>(null) }
    val font = appearance.font
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !busy) scope.launch {
            busy = true
            problem = null
            try {
                withContext(Dispatchers.IO) {
                    val coroutine = currentCoroutineContext()
                    CustomFontStore.import(context, uri) { coroutine.ensureActive() }
                }
            } catch (error: CustomFontException) {
                problem = error.problem
            } finally {
                busy = false
            }
        }
    }
    val sizeLabel = stringResource(R.string.appearance_font_scale)
    PageGroup(title = stringResource(R.string.appearance_typography)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                AppText(sizeLabel, Modifier.weight(1f), style = ZysuType.heading)
                AppText(stringResource(R.string.home_card_artwork_percentage, (draftScale * 100).roundToInt()),
                    style = ZysuType.supporting)
            }
            Slider(
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = sizeLabel },
                value = draftScale,
                onValueChange = { draftScale = it },
                valueRange = FontScaleRange,
                steps = 12,
                showTickMarks = true,
                onValueChangeFinished = { saveFontScale(context, draftScale) },
            )
        }
        Divider()
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AppText(stringResource(R.string.custom_font_title), style = ZysuType.heading)
            AppText(stringResource(R.string.custom_font_summary), style = ZysuType.supporting,
                color = CouiTheme.colorScheme.onSurfaceVariant)
            font.name?.let { AppText(it, style = ZysuType.supporting) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ActionButton(
                    onClick = { picker.launch(arrayOf("*/*")) },
                    enabled = !busy,
                    variant = ActionVariant.Tonal,
                ) {
                    AppText(stringResource(if (font.name == null) R.string.custom_font_import else R.string.custom_font_replace))
                }
                if (font.typeface != null) {
                    ActionButton(
                        onClick = { selectCustomFont(context, !appearance.useCustomFont) },
                        enabled = !busy,
                        variant = ActionVariant.Quiet,
                    ) {
                        AppText(stringResource(if (appearance.useCustomFont) R.string.custom_font_revert else R.string.custom_font_use))
                    }
                }
                if (font.name != null || font.problem != null) {
                    ActionButton(
                        onClick = {
                            scope.launch {
                                busy = true
                                problem = null
                                try {
                                    withContext(Dispatchers.IO) { CustomFontStore.remove(context) }
                                } catch (error: CustomFontException) {
                                    problem = error.problem
                                } finally {
                                    busy = false
                                }
                            }
                        },
                        enabled = !busy,
                        variant = ActionVariant.Quiet,
                    ) { AppText(stringResource(R.string.custom_font_remove)) }
                }
            }
            if (busy) {
                ProgressTrack(Modifier.fillMaxWidth())
                AppText(stringResource(R.string.custom_font_importing), Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = ZysuType.caption)
            }
            (problem ?: font.problem)?.let { error ->
                AppText(
                    stringResource(when (error) {
                        CustomFontProblem.TOO_LARGE -> R.string.custom_font_too_large
                        CustomFontProblem.INVALID -> R.string.custom_font_invalid
                        CustomFontProblem.READ_FAILED -> R.string.custom_font_read_failed
                        CustomFontProblem.MISSING, CustomFontProblem.CORRUPT -> R.string.custom_font_missing
                    }),
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    color = ZysuColors.danger,
                    style = ZysuType.supporting,
                )
            }
        }
    }
}
