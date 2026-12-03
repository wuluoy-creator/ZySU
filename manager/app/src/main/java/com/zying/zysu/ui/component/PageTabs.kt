package com.zying.zysu.ui.component

import android.os.Build
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.itos.coui.chip.ChipTabRow
import com.itos.coui.chip.CouiChipTabItem

@Composable
internal fun PageTabs(
    labels: List<String>,
    selected: Int,
    onSelected: (Int) -> Unit,
    enabled: Boolean = true,
) {
    if (labels.isEmpty()) return
    val index = selected.coerceIn(labels.indices)
    val focusManager = LocalFocusManager.current
    val select: (Int) -> Unit = {
        if (it != index) {
            focusManager.clearFocus()
            onSelected(it)
        }
    }
    if (Build.VERSION.SDK_INT >= 34) {
        ChipTabRow(
            modifier = Modifier.fillMaxWidth(),
            items = labels.mapIndexed { i, label -> CouiChipTabItem(i, label) },
            selectedKey = index,
            enabled = enabled,
            onSelectedKeyChange = { select(it as Int) },
        )
    } else {
        Row(
            Modifier.fillMaxWidth().pageGutter().horizontalScroll(rememberScrollState()).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            labels.forEachIndexed { i, label ->
                ChoicePill(
                    selected = i == index,
                    enabled = enabled,
                    onClick = { select(i) },
                    label = { AppText(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
        }
    }
}
