package com.zying.zysu.ui.screen.home

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.theme.CouiTheme
import com.zying.zysu.R
import com.zying.zysu.ui.component.*
import com.zying.zysu.ui.component.compat.AppGlyph
import com.zying.zysu.ui.theme.HomeCardArtwork
import com.zying.zysu.ui.theme.ZysuColors
import com.zying.zysu.ui.theme.ZysuType

@Composable
internal fun HomeStatusCards(
    status: HomeStatusPresentation,
    artwork: HomeCardArtwork,
    daemon: @Composable (Modifier) -> Unit,
    kernel: @Composable (Modifier) -> Unit,
    onInstall: (() -> Unit)? = null,
    onVersionDetails: (() -> Unit)? = null,
    artworkEditor: HomeCardArtworkEditor? = null,
) {
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        HomeMainStatusCard(
            status, artwork, onInstall, onVersionDetails, artworkEditor,
            Modifier.weight(0.45f).fillMaxHeight(),
        )
        Column(
            Modifier.weight(0.55f).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            daemon(Modifier.weight(1f))
            kernel(Modifier.weight(1f))
        }
    }
}

@Composable
private fun HomeMainStatusCard(
    status: HomeStatusPresentation,
    artwork: HomeCardArtwork,
    onInstall: (() -> Unit)?,
    onVersionDetails: (() -> Unit)?,
    artworkEditor: HomeCardArtworkEditor?,
    modifier: Modifier = Modifier,
) {
    val colors = CouiTheme.colorScheme
    val working = status.installed && !status.safeMode
    val statusColor = if (working) colors.accentOnSurface else ZysuColors.danger
    val install = stringResource(R.string.install)
    SurfaceBox(
        modifier = modifier.testTag("home-main-card").semantics {
            if (onInstall != null) onClick(label = install, action = null)
        },
        shape = CouiPageDefaults.shape,
        onClick = onInstall,
    ) {
        HomeMainCardArtwork(artwork, artworkEditor, Modifier.fillMaxSize()) {
            Column(
                Modifier.align(Alignment.CenterStart).fillMaxWidth().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    GlyphTile(AppGlyph.Shield, Modifier.size(32.dp))
                    AppText(stringResource(R.string.app_name), Modifier.semantics { heading() }, style = ZysuType.heading)
                }
                Row(
                    Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Glyph(if (working) AppGlyph.CheckCircle else AppGlyph.Warning, null, Modifier.size(18.dp), tint = statusColor)
                    AppText(status.title, style = ZysuType.supporting, color = statusColor)
                }
                status.version?.let { version ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            AppText(stringResource(R.string.service_card_version), style = ZysuType.caption, color = colors.onSurfaceVariant)
                            AppText(version.summary, style = ZysuType.heading, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (onVersionDetails != null) {
                            GlyphButton(onClick = onVersionDetails) {
                                Glyph(AppGlyph.Info, stringResource(R.string.home_layout_details), Modifier.size(18.dp), tint = colors.accentOnSurface)
                            }
                        }
                    }
                }
                if (status.badges.isNotEmpty()) {
                    AppText(status.badges.joinToString(" · "), color = colors.onSurfaceVariant, style = ZysuType.caption)
                }
            }
        }
    }
}
