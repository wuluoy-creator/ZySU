package ui.screen.moreSettings.component

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Item
import com.itos.coui.slider.Slider
import com.itos.coui.theme.CouiTheme
import com.zying.zysu.BuildConfig
import com.zying.zysu.R
import com.zying.zysu.integrity.KsudIntegrityStatus
import com.zying.zysu.ui.component.*
import com.zying.zysu.ui.component.compat.AppGlyph
import com.zying.zysu.ui.screen.home.HomeFact
import com.zying.zysu.ui.screen.home.HomeStatusCards
import com.zying.zysu.ui.screen.home.HomeStatusPresentation
import com.zying.zysu.ui.screen.home.homeReleaseLabel
import com.zying.zysu.ui.sumh.SUMHStatusSummaryCard
import com.zying.zysu.ui.sumh.util.SUMHUiAdapter
import com.zying.zysu.ui.theme.ArtworkImportResult
import com.zying.zysu.ui.theme.HomeCardArtwork
import com.zying.zysu.ui.theme.HomeCardArtworkStore
import com.zying.zysu.ui.theme.HomeCardArtworkTransform
import com.zying.zysu.ui.theme.ZysuColors
import com.zying.zysu.ui.theme.ZysuType
import com.zying.zysu.ui.theme.rememberHomeCardArtwork
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
internal fun HomeCardArtworkSetting() {
    val context = LocalContext.current.applicationContext
    val artwork = rememberHomeCardArtwork()
    val scope = rememberCoroutineScope()
    var expanded by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<Int?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !busy) scope.launch {
            busy = true
            error = null
            try {
                error = when (HomeCardArtworkStore.import(context, uri)) {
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
    val title = stringResource(R.string.home_card_artwork_title)
    Item(
        onClick = { error = null; expanded = true },
        icon = { Glyph(AppGlyph.Palette, null) },
        title = { AppText(title, style = ZysuType.heading) },
        summary = { AppText(stringResource(R.string.home_card_artwork_summary), style = ZysuType.supporting, color = CouiTheme.colorScheme.onSurfaceVariant) },
        trailing = { Glyph(CouiIcons.Outlined.Next, null) },
    )
    if (!expanded) return

    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val insets = WindowInsets.safeDrawing
    val viewport = LocalWindowInfo.current.containerSize.width - insets.getLeft(density, direction) - insets.getRight(density, direction)
    val homeWidth = with(density) { (viewport - 2 * CouiPageDefaults.horizontalMargin.roundToPx()).coerceIn(1, 840.dp.roundToPx()) }
    val showVersion = remember(context) { !context.getSharedPreferences("settings", 0).getBoolean("is_hide_version", false) }
    var transform by remember(artwork.file, artwork.transform) { mutableStateOf(artwork.transform) }
    var opacity by remember(artwork.overlayOpacity) { mutableFloatStateOf(artwork.overlayOpacity) }
    val editor = if (artwork.file != null && !busy) HomeCardArtworkEditor(
        onChange = { transform = it },
        onCommit = { HomeCardArtworkStore.setTransform(context, it) },
    ) else null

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
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                HomeCardArtworkPreview(artwork.withTransform(transform).copy(overlayOpacity = opacity), editor, homeWidth, showVersion)
                if (artwork.file == null) {
                    AppText(stringResource(R.string.home_card_artwork_help), style = ZysuType.supporting)
                } else {
                    AppText(stringResource(R.string.home_card_artwork_gestures), style = ZysuType.supporting)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        ChoicePill(!artwork.crop, { HomeCardArtworkStore.setCrop(context, false) },
                            label = { AppText(stringResource(R.string.home_card_artwork_fit)) }, enabled = !busy)
                        ChoicePill(artwork.crop, { HomeCardArtworkStore.setCrop(context, true) },
                            label = { AppText(stringResource(R.string.home_card_artwork_crop)) }, enabled = !busy)
                        ActionButton(
                            variant = ActionVariant.Quiet,
                            enabled = !busy,
                            onClick = {
                                transform = HomeCardArtworkTransform()
                                HomeCardArtworkStore.setTransform(context, transform)
                            },
                        ) { AppText(stringResource(R.string.home_card_artwork_reset)) }
                    }
                    val overlayLabel = stringResource(R.string.home_card_artwork_overlay)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        AppText(overlayLabel, Modifier.weight(1f), style = ZysuType.heading)
                        AppText(stringResource(R.string.home_card_artwork_percentage, (opacity * 100).roundToInt()), style = ZysuType.supporting)
                    }
                    Slider(
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = overlayLabel },
                        value = opacity,
                        onValueChange = { opacity = it },
                        onValueChangeFinished = { HomeCardArtworkStore.setOverlayOpacity(context, opacity) },
                        enabled = !busy,
                    )
                    AppText(stringResource(R.string.home_card_artwork_overlay_help), style = ZysuType.caption)
                }
                if (busy) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        ActivityIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        AppText(stringResource(R.string.home_card_artwork_busy))
                    }
                }
                error?.let { AppText(stringResource(it), color = ZysuColors.danger) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ActionButton(onClick = { picker.launch(arrayOf("image/*")) }, enabled = !busy, variant = ActionVariant.Tonal) {
                        AppText(stringResource(if (artwork.file == null) R.string.home_card_artwork_import else R.string.home_card_artwork_replace))
                    }
                    if (artwork.file != null) {
                        ActionButton(
                            enabled = !busy,
                            variant = ActionVariant.Quiet,
                            onClick = {
                                scope.launch {
                                    busy = true
                                    try {
                                        error = if (HomeCardArtworkStore.clear(context)) null else R.string.home_card_artwork_error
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

@Composable
private fun HomeCardArtworkPreview(artwork: HomeCardArtwork, editor: HomeCardArtworkEditor?, homeWidth: Int, showVersion: Boolean) {
    Layout(modifier = Modifier.fillMaxWidth(), content = {
        val version = if (showVersion) {
            HomeFact("preview", stringResource(R.string.service_card_version), homeReleaseLabel(BuildConfig.VERSION_NAME))
        } else null
        HomeStatusCards(
            status = HomeStatusPresentation(stringResource(R.string.home_working), installed = true, version = version),
            artwork = artwork,
            artworkEditor = editor,
            daemon = { modifier ->
                val bundled = BuildConfig.KSUD_BUNDLED_VERSION
                KsudStatusCard(bundled, bundled, KsudIntegrityStatus.MATCH, false, false, null,
                    null, onSync = {}, modifier = modifier)
            },
            kernel = { modifier ->
                SUMHStatusSummaryCard(SUMHUiAdapter.SUMHStatus.AVAILABLE, "1", null, onRefresh = {}, modifier = modifier)
            },
        )
    }) { measurables, constraints ->
        // Lay out at the home page's width first so the preview uses the same image framing.
        val card = measurables.single().measure(Constraints.fixedWidth(homeWidth))
        val previewWidth = constraints.maxWidth
        val scale = (previewWidth.toFloat() / homeWidth).coerceAtMost(1f)
        layout(previewWidth, (card.height * scale).roundToInt()) {
            card.placeWithLayer(((previewWidth - card.width * scale) / 2f).roundToInt(), 0) {
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0f, 0f)
            }
        }
    }
}
