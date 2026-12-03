package com.zying.zysu.ui.component

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.itos.coui.search.SearchBar
import com.itos.coui.search.rememberCouiSearchBarState
import com.zying.zysu.R

@Composable
fun SearchHeader(
    title: @Composable () -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    onClose: () -> Unit = { onQueryChange("") },
    onBackClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    actions: @Composable RowScope.() -> Unit = {},
    accessories: (@Composable ColumnScope.() -> Unit)? = null,
) {
    PageBar(
        title = title,
        modifier = modifier,
        navigationIcon = { if (onBackClick != null) PageBackButton(onBackClick) },
        actions = actions,
        search = { PageSearch(query, onQueryChange, hint, onClose = onClose, enabled = enabled) },
        accessories = accessories,
    )
}

@Composable
internal fun PageSearch(
    query: String,
    onQueryChange: (String) -> Unit,
    hint: String,
    onClose: () -> Unit = { onQueryChange("") },
    enabled: Boolean = true,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val closeSearch = {
        expanded = false
        onClose()
    }
    BackHandler(enabled = expanded, onBack = closeSearch)
    SearchBar(
        modifier = Modifier.fillMaxWidth(),
        state = rememberCouiSearchBarState(expanded),
        query = query,
        onQueryChange = onQueryChange,
        onExpandedChange = { shown ->
            if (shown) expanded = true else closeSearch()
        },
        placeholder = hint,
        cancelText = stringResource(android.R.string.cancel),
        clearDescription = stringResource(R.string.log_viewer_clear_search),
        enabled = enabled,
    )
}
