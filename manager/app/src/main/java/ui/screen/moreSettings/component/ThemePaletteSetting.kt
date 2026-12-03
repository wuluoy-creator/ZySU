package ui.screen.moreSettings.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.itos.coui.dialog.CouiDialogPlacement
import com.itos.coui.dialog.CouiSingleChoiceItem
import com.itos.coui.dialog.SingleChoiceDialog
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.Item
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.shape.CouiShape
import com.itos.coui.theme.CouiColorScheme
import com.itos.coui.theme.CouiTheme
import com.zying.zysu.R
import com.zying.zysu.ui.component.*
import com.zying.zysu.ui.component.compat.AppGlyph
import com.zying.zysu.ui.theme.*

@Composable
internal fun ThemePaletteSetting() {
    val context = LocalContext.current
    val selection = LocalThemePalette.current
    val dark = CouiTheme.isDark
    var choosing by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }
    val title = stringResource(R.string.appearance_theme_colors)
    Item(
        onClick = { choosing = true },
        icon = { Glyph(AppGlyph.Palette, null) },
        title = { AppText(title, style = ZysuType.heading) },
        summary = { AppText(stringResource(selection.palette.label), style = ZysuType.supporting) },
        trailing = { Glyph(CouiIcons.Outlined.Next, null) },
    )
    SingleChoiceDialog(
        visible = choosing,
        title = title,
        items = ThemePalette.entries.map { palette ->
            val colors = if (palette == ThemePalette.Custom) selection.custom(dark) ?: selection.colors(dark) else palette.colors(dark)
            CouiSingleChoiceItem(palette, stringResource(palette.label), icon = {
                Box(Modifier.size(24.dp).background(colors.accent, CouiCapsuleShape), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(10.dp).background(colors.background, CouiCapsuleShape))
                }
            })
        },
        selectedValue = selection.palette,
        onItemSelected = {
            choosing = false
            if (it == ThemePalette.Custom) editing = true else ThemePalettePreferences.select(context, it)
        },
        onDismissRequest = { choosing = false },
        placement = CouiDialogPlacement.Center,
    )
    if (editing) CustomPaletteEditor(
        selection = selection,
        initiallyDark = dark,
        onDismiss = { editing = false },
        onSave = { light, night ->
            ThemePalettePreferences.saveCustom(context, light, night)
            editing = false
        },
    )
}

@Composable
private fun CustomPaletteEditor(
    selection: ThemePaletteSelection,
    initiallyDark: Boolean,
    onDismiss: () -> Unit,
    onSave: (CouiColorScheme, CouiColorScheme) -> Unit,
) {
    var dark by rememberSaveable { mutableStateOf(initiallyDark) }
    fun initial(mode: Boolean) = PaletteRole.entries.map { role ->
        role.color(selection.custom(mode) ?: selection.colors(mode)).paletteHex()
    }
    var lightDraft by rememberSaveable(stateSaver = paletteDraftSaver) { mutableStateOf(initial(false)) }
    var darkDraft by rememberSaveable(stateSaver = paletteDraftSaver) { mutableStateOf(initial(true)) }
    val light = remember(lightDraft) { paletteDraft(lightDraft) }
    val night = remember(darkDraft) { paletteDraft(darkDraft) }
    val draft = if (dark) darkDraft else lightDraft
    val colors = (if (dark) night else light) ?: selection.colors(dark)
    ModalPanel(
        centered = true,
        heading = { AppText(stringResource(R.string.appearance_palette_custom)) },
        onDismissRequest = onDismiss,
        secondaryActions = {
            ActionButton(onClick = onDismiss, variant = ActionVariant.Quiet) { AppText(stringResource(android.R.string.cancel)) }
        },
        primaryActions = {
            ActionButton(enabled = light != null && night != null, onClick = { if (light != null && night != null) onSave(light, night) }) {
                AppText(stringResource(R.string.appearance_palette_apply))
            }
        },
        body = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoicePill(selected = !dark, onClick = { dark = false }, label = { AppText(stringResource(R.string.theme_light)) })
                    ChoicePill(selected = dark, onClick = { dark = true }, label = { AppText(stringResource(R.string.theme_dark)) })
                }
                Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        Modifier.fillMaxWidth().background(colors.background, CouiShape(14.dp)).padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(20.dp).background(colors.accent, CouiCapsuleShape))
                        AppText(stringResource(R.string.appearance_palette_preview),
                            Modifier.weight(1f).background(colors.card, CouiShape(8.dp)).padding(8.dp), color = colors.onSurface)
                    }
                    AppText(stringResource(R.string.appearance_palette_hex_help), style = ZysuType.supporting,
                        color = CouiTheme.colorScheme.onSurfaceVariant)
                    for (role in PaletteRole.entries) {
                        val entry = draft[role.ordinal]
                        val color = parsePaletteHex(entry)
                        FormField(
                            value = entry,
                            onValueChange = { value ->
                                val updated = draft.mapIndexed { index, previous -> if (index == role.ordinal) value else previous }
                                if (dark) darkDraft = updated else lightDraft = updated
                            },
                            label = { AppText(stringResource(role.label)) },
                            leadingIcon = {
                                Box(Modifier.size(24.dp).background(color ?: Color.Transparent, CouiCapsuleShape)
                                    .border(1.dp, CouiTheme.colorScheme.outlineVariant, CouiCapsuleShape))
                            },
                            supportingText = if (color == null) ({ AppText(stringResource(R.string.appearance_palette_hex_invalid)) }) else null,
                            isError = color == null,
                            singleLine = true,
                            textStyle = ZysuType.body.copy(fontFamily = FontFamily.Monospace),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        )
                    }
                }
            }
        },
    )
}

private val paletteDraftSaver = listSaver<List<String>, String>(save = { it }, restore = { it.toList() })

private fun paletteDraft(draft: List<String>): CouiColorScheme? =
    paletteFromColors(draft.map { parsePaletteHex(it) ?: return null })
