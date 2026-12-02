package com.zying.zysu.ui.sumh

import com.itos.coui.layout.CouiPageDefaults
import com.zying.zysu.ui.component.compat.AppGlyph
import com.zying.zysu.ui.theme.*
import com.zying.zysu.ui.component.*
import com.zying.zysu.ui.screen.WorkspaceTabs
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.zying.zysu.R

@Composable
internal fun sumhCardShape(): Shape = CouiPageDefaults.shape

@Composable
internal fun SUMHControlGroup(
    content: @Composable ColumnScope.() -> Unit,
) {
    androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

@Composable
internal fun SUMHTopBar(
    onBack: () -> Unit,
    onRefresh: () -> Unit,
) {
    PageBar(
        title = {
            PageTitle(stringResource(R.string.sumh_title))
        },
        navigationIcon = {
            GlyphButton(onClick = onBack) {
                Glyph(
                    AppGlyph.ArrowBack,
                    stringResource(R.string.back),
                )
            }
        },
        actions = {
            GlyphButton(onClick = onRefresh) {
                Glyph(
                    AppGlyph.Refresh,
                    stringResource(R.string.sumh_rules_refresh),
                )
            }
        },
    )
}

@Composable
internal fun SUMHLogActions(content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

internal val SUMH_MAIN_SECTIONS = listOf(
    SUMHSection.Status, SUMHSection.Isolation, SUMHSection.Rules,
    SUMHSection.Kstat, SUMHSection.Maps, SUMHSection.Mount, SUMHSection.Diagnostics,
)

@Composable
internal fun SUMHTabs(
    selected: SUMHSection,
    enabled: Boolean = true,
    sections: List<SUMHSection> = SUMH_MAIN_SECTIONS,
    onSelect: (SUMHSection) -> Unit,
) {
    WorkspaceTabs(sections.map { stringResource(it.displayNameRes) }, sections.indexOf(selected).coerceAtLeast(0),
        onSelected = { onSelect(sections[it]) }, enabled = enabled)
}
