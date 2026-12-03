package com.zying.zysu.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.ScaleFactor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.zying.zysu.R
import com.zying.zysu.ui.theme.HomeCardArtwork
import com.zying.zysu.ui.theme.HomeCardArtworkStore
import com.zying.zysu.ui.theme.HomeCardArtworkTransform
import com.zying.zysu.ui.theme.ZysuColors
import kotlin.math.roundToInt

internal class HomeCardArtworkEditor(
    val onChange: (HomeCardArtworkTransform) -> Unit,
    val onCommit: (HomeCardArtworkTransform) -> Unit,
)

@Composable
internal fun HomeMainCardArtwork(
    artwork: HomeCardArtwork,
    editor: HomeCardArtworkEditor?,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    var imageSize by remember(artwork.file) { mutableStateOf(Size.Zero) }
    Box(modifier) {
        HomeCardArtworkLayer(artwork, Modifier.matchParentSize()) { imageSize = it }
        content()
        if (editor != null && imageSize != Size.Zero) {
            ArtworkGestureTarget(artwork, imageSize, editor, Modifier.matchParentSize())
        }
    }
}

@Composable
private fun HomeCardArtworkLayer(
    artwork: HomeCardArtwork,
    modifier: Modifier = Modifier,
    onImageSize: (Size) -> Unit = {},
) {
    val file = artwork.file ?: return
    val context = LocalContext.current
    val request = remember(file, context) {
        ImageRequest.Builder(context).data(file).size(2048).allowHardware(false).crossfade(false).build()
    }
    var loaded by remember(file) { mutableStateOf(false) }
    val baseScale = if (artwork.crop) ContentScale.Crop else ContentScale.Fit
    val contentScale = remember(baseScale, artwork.scale) {
        object : ContentScale {
            override fun computeScaleFactor(srcSize: Size, dstSize: Size): ScaleFactor {
                val factor = baseScale.computeScaleFactor(srcSize, dstSize)
                return ScaleFactor(factor.scaleX * artwork.scale, factor.scaleY * artwork.scale)
            }
        }
    }
    val alignment = remember(artwork.offsetX, artwork.offsetY) {
        Alignment { image, viewport, _ ->
            IntOffset(
                ((viewport.width - image.width) / 2f + image.width * artwork.offsetX).roundToInt(),
                ((viewport.height - image.height) / 2f + image.height * artwork.offsetY).roundToInt(),
            )
        }
    }
    Box(modifier.clipToBounds().testTag("home-card-artwork")) {
        AsyncImage(
            model = request, contentDescription = null,
            contentScale = contentScale, alignment = alignment,
            onSuccess = {
                loaded = true
                val drawable = it.result.drawable
                onImageSize(Size(drawable.intrinsicWidth.coerceAtLeast(1).toFloat(), drawable.intrinsicHeight.coerceAtLeast(1).toFloat()))
            },
            onError = { loaded = false; onImageSize(Size.Zero) },
            modifier = Modifier.fillMaxSize()
                .then(if (loaded) Modifier.testTag("home-card-artwork-loaded") else Modifier),
        )
        val opacity = HomeCardArtworkStore.validOverlayOpacity(artwork.overlayOpacity)
        if (opacity > 0f) {
            val card = ZysuColors.opaqueCard
            val scrim = remember(card, opacity) {
                val clear = 1f - opacity
                Brush.verticalGradient(
                    0.28f to card.copy(alpha = opacity * opacity),
                    0.65f to card.copy(alpha = opacity),
                    1f to card.copy(alpha = 1f - clear * clear * clear),
                )
            }
            Box(Modifier.matchParentSize().background(scrim))
        }
    }
}

@Composable
private fun ArtworkGestureTarget(
    artwork: HomeCardArtwork,
    imageSize: Size,
    editor: HomeCardArtworkEditor,
    modifier: Modifier,
) {
    val currentTransform by rememberUpdatedState(artwork.transform)
    val currentEditor by rememberUpdatedState(editor)
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    val baseScale = if (artwork.crop) ContentScale.Crop else ContentScale.Fit

    fun adjust(zoom: Float = 1f, pan: Offset = Offset.Zero): Boolean {
        if (viewport == IntSize.Zero) return false
        val size = Size(viewport.width.toFloat(), viewport.height.toFloat())
        val next = currentTransform.move(imageSize, size, baseScale, size.center, pan, zoom)
        if (next == currentTransform) return false
        editor.onChange(next)
        editor.onCommit(next)
        return true
    }

    val description = stringResource(R.string.home_card_artwork_edit_image)
    val actions = listOf(
        CustomAccessibilityAction(stringResource(R.string.home_card_artwork_zoom_in)) { adjust(zoom = 1.25f) },
        CustomAccessibilityAction(stringResource(R.string.home_card_artwork_zoom_out)) { adjust(zoom = 0.8f) },
        CustomAccessibilityAction(stringResource(R.string.home_card_artwork_move_left)) { adjust(pan = Offset(-viewport.width / 10f, 0f)) },
        CustomAccessibilityAction(stringResource(R.string.home_card_artwork_move_right)) { adjust(pan = Offset(viewport.width / 10f, 0f)) },
        CustomAccessibilityAction(stringResource(R.string.home_card_artwork_move_up)) { adjust(pan = Offset(0f, -viewport.height / 10f)) },
        CustomAccessibilityAction(stringResource(R.string.home_card_artwork_move_down)) { adjust(pan = Offset(0f, viewport.height / 10f)) },
    )
    Box(modifier.onSizeChanged { viewport = it }.testTag("home-card-artwork-editor")
        .semantics { contentDescription = description; customActions = actions }
        .pointerInput(artwork.file, imageSize, baseScale) {
            awaitEachGesture {
                awaitFirstDown()
                val frame = Size(size.width.toFloat(), size.height.toFloat())
                val initial = currentTransform
                var transform = initial
                do {
                    val event = awaitPointerEvent()
                    if (event.changes.any { it.isConsumed }) break
                    val centroid = event.calculateCentroid(useCurrent = false)
                    val pan = event.calculatePan()
                    val zoom = event.calculateZoom()
                    if (centroid != Offset.Unspecified && (pan != Offset.Zero || zoom != 1f)) {
                        transform = transform.move(imageSize, frame, baseScale, centroid, pan, zoom)
                        currentEditor.onChange(transform)
                        event.changes.forEach { if (it.position != it.previousPosition) it.consume() }
                    }
                } while (event.changes.any { it.pressed })
                if (transform != initial) currentEditor.onCommit(transform)
            }
        },
    )
}

/** Keep the source point under the fingers stationary during zoom and store movement in image units. */
private fun HomeCardArtworkTransform.move(
    image: Size, frame: Size, baseScale: ContentScale, centroid: Offset, pan: Offset, zoom: Float,
): HomeCardArtworkTransform {
    val nextScale = HomeCardArtworkStore.validScale(scale * zoom)
    val factor = baseScale.computeScaleFactor(image, frame)
    val width = image.width * factor.scaleX
    val height = image.height * factor.scaleY
    val currentCenter = centroid - frame.center
    val zoomOffset = 1f / nextScale - 1f / scale
    val limit = HomeCardArtworkStore.MAX_OFFSET
    return HomeCardArtworkTransform(
        scale = nextScale,
        offsetX = (offsetX + (currentCenter.x * zoomOffset + pan.x / nextScale) / width).coerceIn(-limit, limit),
        offsetY = (offsetY + (currentCenter.y * zoomOffset + pan.y / nextScale) / height).coerceIn(-limit, limit),
    )
}
