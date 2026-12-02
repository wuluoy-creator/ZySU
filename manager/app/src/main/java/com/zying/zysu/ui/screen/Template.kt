package com.zying.zysu.ui.screen

import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.theme.CouiTheme
import com.zying.zysu.ui.component.compat.AppGlyph
import com.zying.zysu.ui.theme.*
import com.zying.zysu.ui.component.*
import com.zying.zysu.ui.navigation.ManagerNavigator
import com.zying.zysu.ui.navigation.ManagerRoute
import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.getSystemService
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.lifecycle.viewmodel.compose.viewModel
import com.zying.zysu.R
import com.zying.zysu.ui.component.clickHapticFeedback
import com.zying.zysu.ui.viewmodel.TemplateViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * @author weishu
 * @date 2023/10/20.
 */

@Composable
fun AppProfileTemplateScreen(
    navigator: ManagerNavigator,
) {
    val viewModel = viewModel<TemplateViewModel>()
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    androidx.lifecycle.compose.LifecycleResumeEffect(viewModel) {
        val refresh = scope.launch { viewModel.fetchTemplates() }
        onPauseOrDispose { refresh.cancel() }
    }

    Page(
        topBar = {
            val context = LocalContext.current
            val clipboardManager = context.getSystemService<ClipboardManager>()
            val showToast = fun(msg: String) {
                scope.launch(Dispatchers.Main) {
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            }
            TopBar(
                onBack = dropUnlessResumed { navigator.popBackStack() },
                onSync = {
                    scope.launch { viewModel.fetchTemplates(true) }
                },
                onImport = {
                    scope.launch {
                        val clipboardText = clipboardManager?.primaryClip?.getItemAt(0)?.text?.toString()
                        if (clipboardText.isNullOrEmpty()) {
                            showToast(resources.getString(R.string.app_profile_template_import_empty))
                            return@launch
                        }
                        viewModel.importTemplates(
                            clipboardText,
                            {
                                showToast(resources.getString(R.string.app_profile_template_import_success))
                                viewModel.fetchTemplates(false)
                            },
                            showToast
                        )
                    }
                },
                onExport = {
                    scope.launch {
                        viewModel.exportTemplates(
                            {
                                showToast(resources.getString(R.string.app_profile_template_export_empty))
                            }
                        ) { text ->
                            clipboardManager?.setPrimaryClip(ClipData.newPlainText("", text))
                        }
                    }
                },
                )
        },
        floatingActionButton = {
            FloatingCommand(
                onClick = {
                    navigator.navigate(
                        ManagerRoute.TemplateEditor(
                            TemplateViewModel.TemplateInfo(),
                            false
                        )
                    )
                },
                icon = { Glyph(
                    AppGlyph.Add,
                    null,
                ) },
                description = stringResource(id = R.string.app_profile_template_create),
            )
        },
    ) { innerPadding ->
        val layoutDirection = LocalLayoutDirection.current
        RefreshRegion(
            modifier = Modifier.fillMaxSize(),
            isRefreshing = viewModel.isRefreshing,
            indicatorTopPadding = innerPadding.calculateTopPadding(),
            onRefresh = {
                scope.launch { viewModel.fetchTemplates() }
            }
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    ,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(
                    start = innerPadding.calculateStartPadding(layoutDirection) + 16.dp,
                    top = innerPadding.calculateTopPadding() + 8.dp,
                    end = innerPadding.calculateEndPadding(layoutDirection) + 16.dp,
                    bottom = innerPadding.calculateBottomPadding() + 96.dp,
                ),
            ) {
                items(
                    items = viewModel.templateList,
                    key = { template -> template.id },
                ) { template ->
                    TemplateItem(
                        navigator = navigator,
                        template = template,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TemplateItem(
    navigator: ManagerNavigator,
    template: TemplateViewModel.TemplateInfo,
) {
    Panel {
        DetailRow(
            modifier = Modifier
                .defaultMinSize(minHeight = 88.dp)
                .clickable {
                    navigator.navigate(ManagerRoute.TemplateEditor(template, !template.local))
                },
            container = Color.Transparent,
            leadingContent = { GlyphTile(AppGlyph.Security) },
            trailingContent = { Glyph(
                AppGlyph.NavigateNext,
                null,
            ) },
            headlineContent = {
                AppText(
                    text = template.name,
                    style = ZysuType.heading,
                )
            },
            supportingContent = {
                Column {
                    AppText(
                        text = "${template.id}${if (template.author.isEmpty()) "" else "@${template.author}"}",
                        style = ZysuType.supporting,
                        fontSize = ZysuType.supporting.fontSize,
                    )
                    AppText(
                        text = template.description,
                        style = ZysuType.supporting,
                        color = CouiTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow {
                        LabelText(label = "UID: ${template.uid}")
                        LabelText(label = "GID: ${template.gid}")
                        LabelText(label = template.context)
                        if (template.local) {
                            LabelText(label = "local")
                        } else {
                            LabelText(label = "remote")
                        }
                    }
                }
            },
        )
    }
}

@Composable
private fun TopBar(
    onBack: () -> Unit,
    onSync: () -> Unit = {},
    onImport: () -> Unit = {},
    onExport: () -> Unit = {},

) {
    val title: @Composable () -> Unit = {
        PageTitle(text = stringResource(R.string.settings_profile_template))
    }
    val navigationIcon: @Composable () -> Unit = {
        GlyphButton(onClick = onBack) {
            Glyph(
                AppGlyph.ArrowBack,
                contentDescription = stringResource(R.string.back),
            )
        }
    }
    val actions: @Composable RowScope.() -> Unit = {
        GlyphButton(onClick = onSync) {
            Glyph(
                AppGlyph.Sync,
                contentDescription = stringResource(id = R.string.app_profile_template_sync),
            )
        }

        var showDropdown by remember { mutableStateOf(false) }
        GlyphButton(onClick = { showDropdown = true }) {
            Glyph(
                imageVector = AppGlyph.Archive,
                contentDescription = stringResource(id = R.string.app_profile_import_export),
            )

            ActionMenu(
                expanded = showDropdown,
                onDismissRequest = {
                showDropdown = false
            },
                modifier = Modifier.clickHapticFeedback(),
            ) {
                add(CouiMenuItem(
                    value = {
                    onImport()
                    showDropdown = false
                },
                    text = stringResource(id = R.string.app_profile_import_from_clipboard),
                ))
                add(CouiMenuItem(
                    value = {
                    onExport()
                    showDropdown = false
                },
                    text = stringResource(id = R.string.app_profile_export_to_clipboard),
                ))
            }
        }
    }
    PageBar(
        title = title,
        navigationIcon = navigationIcon,
        actions = actions,
    )
}

@Composable
fun LabelText(label: String) {
    Box(
        modifier = Modifier
            .padding(top = 4.dp, end = 4.dp)
            .background(
                ZysuColors.accentWash.copy(alpha = 0.65f),
                shape = RoundedCornerShape(percent = 50)
            )
    ) {
        AppText(
            text = label,
            modifier = Modifier.padding(vertical = 4.dp, horizontal = 8.dp),
            style = ZysuType.caption,
            color = CouiTheme.colorScheme.onSurface,
        )
    }
}
