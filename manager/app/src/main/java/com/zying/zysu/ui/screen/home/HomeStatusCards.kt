package com.zying.zysu.ui.screen.home

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        HomeMainStatusCard(
            status, artwork, onInstall, onVersionDetails, artworkEditor,
            Modifier.weight(0.45f).fillMaxHeight(),
        )
        Column(
            Modifier.weight(0.55f).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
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
    val card = ZysuColors.opaqueCard
    val shadow = if (artwork.file == null) null else Shadow(card, Offset(0f, 1f), blurRadius = 4f)
    SurfaceBox(
        modifier = modifier.testTag("home-main-card").semantics {
            if (onInstall != null) onClick(label = install, action = null)
        },
        color = ZysuColors.cardSurface,
        shape = CouiPageDefaults.shape,
        onClick = onInstall,
    ) {
        HomeMainCardArtwork(artwork, artworkEditor, Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 4.dp).heightIn(min = 48.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlyphTile(
                        icon = when {
                            working -> AppGlyph.Shield
                            status.safeMode -> AppGlyph.Warning
                            else -> AppGlyph.Download
                        },
                        modifier = Modifier.size(36.dp),
                        tint = statusColor,
                    )
                    if (status.version != null) {
                        if (onVersionDetails != null) {
                            GlyphButton(onClick = onVersionDetails) {
                                Glyph(AppGlyph.Info, stringResource(R.string.home_layout_details),
                                    Modifier.size(20.dp), tint = colors.onSurface)
                            }
                        } else {
                            Glyph(AppGlyph.Info, null, Modifier.size(48.dp).padding(14.dp), tint = colors.onSurface)
                        }
                    }
                }
                Spacer(Modifier.weight(1f).heightIn(min = 6.dp))
                Column(
                    Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    AppText(
                        status.title,
                        Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite },
                        style = ZysuType.heading.copy(shadow = shadow),
                        fontSize = 22.sp,
                        lineHeight = 26.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    status.version?.let { version ->
                        AppText(
                            version.summary,
                            style = ZysuType.supporting.copy(shadow = shadow),
                            fontSize = 16.sp,
                            lineHeight = 20.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (status.badges.isNotEmpty()) {
                        AppText(status.badges.joinToString(" · "), style = ZysuType.caption.copy(shadow = shadow))
                    }
                }
            }
        }
    }
}
