package ui.screen.moreSettings.component

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.*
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.zying.zysu.BuildConfig
import com.zying.zysu.R
import com.zying.zysu.integrity.KsudIntegrityStatus
import com.zying.zysu.ui.component.HomeCardArtworkEditor
import com.zying.zysu.ui.component.KsudStatusCard
import com.zying.zysu.ui.component.LocalHomeCardArtworkEditor
import com.zying.zysu.ui.component.LocalHomeCardArtworkPreview
import com.zying.zysu.ui.screen.home.*
import com.zying.zysu.ui.sumh.SUMHStatusSummaryCard
import com.zying.zysu.ui.sumh.util.SUMHUiAdapter
import com.zying.zysu.ui.theme.ArtworkImportResult
import com.zying.zysu.ui.theme.HomeCardArtworkStore
import com.zying.zysu.ui.theme.HomeCardArtworkTransform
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
            } finally { busy = false }
        }
    }
    SettingItem(
        icon = Icons.Outlined.Image, title = stringResource(R.string.home_card_artwork_title),
        subtitle = stringResource(R.string.home_card_artwork_summary), onClick = { expanded = true },
    )
    if (expanded) {
        val preferences = remember(context) { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
        val layout = rememberHomeLayout(preferences)
        val showVersion = !preferences.getBoolean("is_hide_version", false)
        val homeWidth = homePreviewWidth()
        var transform by remember(artwork.file, artwork.transform) { mutableStateOf(artwork.transform) }
        var overlayOpacity by remember(artwork.overlayOpacity) { mutableFloatStateOf(artwork.overlayOpacity) }
        val overlayTitle = stringResource(R.string.home_card_artwork_overlay)
        val editor = if (artwork.file != null && !busy) HomeCardArtworkEditor(
            onChange = { transform = it },
            onCommit = { HomeCardArtworkStore.setTransform(context, it) },
        ) else null
        AlertDialog(
            onDismissRequest = { if (!busy) expanded = false },
            title = { Text(stringResource(R.string.home_card_artwork_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (artwork.file != null) {
                        Text(stringResource(R.string.home_card_artwork_gestures), style = MaterialTheme.typography.bodySmall)
                    }
                    CompositionLocalProvider(
                        LocalHomeCardArtworkPreview provides artwork.withTransform(transform).copy(overlayOpacity = overlayOpacity),
                        LocalHomeCardArtworkEditor provides editor,
                    ) {
                        HomeCardArtworkPreview(layout, homeWidth, showVersion)
                    }
                    Text(stringResource(R.string.home_card_artwork_help), style = MaterialTheme.typography.bodySmall)
                    if (artwork.file != null) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(false to R.string.home_card_artwork_fit, true to R.string.home_card_artwork_crop).forEach { (crop, label) ->
                                FilterChip(selected = artwork.crop == crop, enabled = !busy,
                                    onClick = { HomeCardArtworkStore.setCrop(context, crop) }, label = { Text(stringResource(label)) })
                            }
                            TextButton(enabled = !busy, onClick = {
                                transform = HomeCardArtworkTransform()
                                HomeCardArtworkStore.setTransform(context, transform)
                            }) {
                                Text(stringResource(R.string.home_card_artwork_reset))
                            }
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(overlayTitle, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                            Text(stringResource(R.string.appearance_percentage, (overlayOpacity * 100).roundToInt()), style = MaterialTheme.typography.labelLarge)
                        }
                        Slider(value = overlayOpacity, onValueChange = { overlayOpacity = it }, enabled = !busy,
                            valueRange = 0f..1f,
                            onValueChangeFinished = { HomeCardArtworkStore.setOverlayOpacity(context, overlayOpacity) },
                            modifier = Modifier.testTag("home-artwork-overlay").semantics { contentDescription = overlayTitle })
                        Text(stringResource(R.string.home_card_artwork_overlay_help), style = MaterialTheme.typography.bodySmall)
                    }
                    if (busy) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text(stringResource(R.string.home_card_artwork_busy))
                    }
                    error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(enabled = !busy, onClick = { picker.launch(arrayOf("image/*")) }) {
                            Text(stringResource(if (artwork.file == null) R.string.home_card_artwork_import else R.string.home_card_artwork_replace))
                        }
                        if (artwork.file != null) TextButton(enabled = !busy, onClick = {
                            scope.launch {
                                busy = true
                                try { error = if (HomeCardArtworkStore.clear(context)) null else R.string.home_card_artwork_error }
                                finally { busy = false }
                            }
                        }) { Text(stringResource(R.string.home_card_artwork_remove)) }
                    }
                }
            },
            confirmButton = { TextButton(enabled = !busy, onClick = { expanded = false }) { Text(stringResource(R.string.home_card_artwork_close)) } },
        )
    }
}

@Composable
private fun homePreviewWidth(): Int {
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val windowWidth = LocalWindowInfo.current.containerSize.width
    val insets = WindowInsets.safeDrawing
    val safeWidth = windowWidth - insets.getLeft(density, direction) - insets.getRight(density, direction)
    return with(density) { minOf(safeWidth, HomeMaxWidth.roundToPx()) - 2 * HomeHorizontalPadding.roundToPx() }
}

@Composable
private fun HomeCardArtworkPreview(style: HomeLayoutStyle, homeWidth: Int, showVersion: Boolean) {
    Layout(
        modifier = Modifier.fillMaxWidth(),
        content = {
            val version = if (showVersion) {
                HomeFact("preview", stringResource(R.string.home_layout_kernel_module), homeReleaseLabel(BuildConfig.VERSION_NAME))
            } else null
            HomeLayoutContent(
                style = style,
                state = HomeLayoutState(
                    status = HomeStatusPresentation(
                        title = stringResource(R.string.home_working), installed = true, version = version,
                    ),
                ),
                daemon = { modifier ->
                    KsudStatusCard(
                        bundledVersion = BuildConfig.KSUD_BUNDLED_VERSION,
                        installedVersion = BuildConfig.KSUD_BUNDLED_VERSION,
                        integrity = KsudIntegrityStatus.MATCH,
                        loading = false, syncing = false, syncResult = null, syncUnavailableReason = null,
                        onSync = {}, modifier = modifier,
                    )
                },
                kernel = { modifier ->
                    SUMHStatusSummaryCard(
                        status = SUMHUiAdapter.SUMHStatus.AVAILABLE, version = "1", systemInfo = null,
                        onRefresh = {}, modifier = modifier,
                    )
                },
            )
        },
    ) { measurables, constraints ->
        // Use the same breakpoints and image proportions as Home before fitting the dialog.
        val previewWidth = constraints.maxWidth
        val layoutWidth = maxOf(homeWidth, previewWidth)
        val placeable = measurables.single().measure(Constraints.fixedWidth(layoutWidth))
        val scale = previewWidth.toFloat() / layoutWidth
        layout(previewWidth, (placeable.height * scale).roundToInt()) {
            placeable.placeWithLayer(0, 0) {
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0f, 0f)
            }
        }
    }
}
