package com.zying.zysu.ui.webui

import com.zying.zysu.ui.component.compat.AppGlyph
import com.zying.zysu.ui.theme.*
import com.zying.zysu.ui.component.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.zying.zysu.R
/** App-owned launch state; module HTML retains its own viewport and inset contract. */
@Composable
internal fun WebUILoadingScreen(onBack: () -> Unit) {
    Page(
        topBar = {
            PageBar(
                title = { PageTitle(stringResource(R.string.ui_module_webui)) },
                navigationIcon = {
                    GlyphButton(onClick = onBack) {
                        Glyph(
                            AppGlyph.ArrowBack,
                            stringResource(R.string.back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Box(
            Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).padding(20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Panel(Modifier.widthIn(max = 420.dp)) {
                Column(
                    Modifier.fillMaxWidth().padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    GlyphTile(AppGlyph.Extension)
                    AppText(stringResource(R.string.ui_webui_loading), textAlign = TextAlign.Center)
                    ActivityIndicator(
                        Modifier.size(28.dp),
                        strokeWidth = 3.dp,
                    )
                }
            }
        }
    }
}
