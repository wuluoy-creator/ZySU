package com.zying.zysu.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.itos.coui.search.SearchBar
import com.itos.coui.search.rememberCouiSearchBarState
import com.itos.coui.theme.CouiTheme
import com.zying.zysu.R
import com.itos.coui.icons.CouiIcons

@Composable
fun SearchHeader(
    title: @Composable () -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    onClose: () -> Unit = { onQueryChange("") },
    onBackClick: (() -> Unit)? = null,
    onConfirm: (() -> Unit)? = null,
    dropdownContent: (@Composable () -> Unit)? = null,
    navigationActions: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(modifier) {
        PageBar(title = title, navigationIcon = {
            if (onBackClick != null) GlyphButton(onClick = onBackClick) { Glyph(CouiIcons.Outlined.Back, stringResource(R.string.back)) }
        }, actions = {
            navigationActions?.invoke()
            dropdownContent?.invoke()
        })
        SearchBar(
            modifier = Modifier.fillMaxWidth().background(CouiTheme.colorScheme.background)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            state = rememberCouiSearchBarState(expanded),
            query = query, onQueryChange = onQueryChange,
            onExpandedChange = { shown -> expanded = shown; if (!shown) onClose() },
            placeholder = hint, cancelText = stringResource(android.R.string.cancel),
            clearDescription = stringResource(R.string.log_viewer_clear_search), enabled = enabled,
            onSearch = { onConfirm?.invoke() },
        )
    }
}
