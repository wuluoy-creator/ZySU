package com.zying.zysu.ui.screen

import com.itos.coui.theme.CouiTheme
import com.zying.zysu.ui.component.compat.AppGlyph
import com.zying.zysu.ui.theme.*
import com.zying.zysu.ui.component.*
import com.zying.zysu.ui.navigation.ManagerNavigator
import android.annotation.SuppressLint
import android.os.Environment
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.zying.zysu.R
import com.zying.zysu.ui.component.KeyEventBlocker
import com.zying.zysu.ui.util.LocalSnackbarHost
import com.zying.zysu.ui.util.runModuleAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

@SuppressLint("LocalContextGetResourceValueCall")
@Composable
fun ExecuteModuleActionScreen(navigator: ManagerNavigator, moduleId: String) {
    var text by rememberSaveable { mutableStateOf("") }
    var tempText : String
    val logContent = remember { StringBuilder() }
    val snackBarHost = LocalSnackbarHost.current
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    var isActionRunning by rememberSaveable { mutableStateOf(true) }

    val fromShortcut = remember(activity) {
        val intent = activity?.intent
        intent?.getStringExtra("shortcut_type") == "module_action"
    }

    BackHandler(enabled = isActionRunning) {
        // Disable back button if action is running
    }

    LaunchedEffect(Unit) {
        if (text.isNotEmpty()) {
            return@LaunchedEffect
        }
        withContext(Dispatchers.IO) {
            runModuleAction(
                moduleId = moduleId,
                onStdout = {
                    tempText = "$it\n"
                    if (tempText.startsWith("[H[J")) { // clear command
                        text = tempText.substring(6)
                    } else {
                        text += tempText
                    }
                    logContent.append(it).append("\n")
                },
                onStderr = {
                    logContent.append(it).append("\n")
                }
            )
        }
        isActionRunning = false
        if (fromShortcut) {
            activity?.let { act ->
                Toast.makeText(
                    act,
                    act.getString(R.string.module_action_success),
                    Toast.LENGTH_SHORT
                ).show()
                act.finish()
            }
        }
    }

    Page(
        topBar = {
            TopBar(
                isActionRunning = isActionRunning,
                onSave = {
                    if (!isActionRunning) {
                        scope.launch {
                            val format = SimpleDateFormat("yyyy-MM-dd-HH-mm-ss", Locale.getDefault())
                            val date = format.format(Date())
                            val file = File(
                                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                                "KernelSU_module_action_log_${date}.log"
                            )
                            file.writeText(logContent.toString())
                            snackBarHost.showSnackbar("Log saved to ${file.absolutePath}")
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            if (!isActionRunning) {
                FloatingCommand(
                    description = stringResource(R.string.close),
                    icon = {
                        Glyph(
                            AppGlyph.Close,
                            contentDescription = null,
                        )
                    },
                    onClick = {
                        if (fromShortcut && activity != null) {
                            activity.finish()
                        } else {
                            navigator.popBackStack()
                        }
                    },
                )
            }
        },
    ) { innerPadding ->
        KeyEventBlocker {
            it.key == Key.VolumeDown || it.key == Key.VolumeUp
        }
        Panel(
            modifier = Modifier
                .fillMaxSize(1f)
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Column(Modifier.fillMaxSize().verticalScroll(scrollState).padding(bottom = 88.dp)) {
                LaunchedEffect(text) {
                    scrollState.animateScrollTo(scrollState.maxValue)
                }
                AppText(
                    modifier = Modifier.padding(16.dp),
                    text = text,
                    fontSize = ZysuType.supporting.fontSize,
                    fontFamily = FontFamily.Monospace,
                    lineHeight = ZysuType.supporting.lineHeight,
                )
            }
        }
    }
}

@Composable
private fun TopBar(
    isActionRunning: Boolean,
    onSave: () -> Unit = {},

) {
    val title: @Composable () -> Unit = {
        PageTitle(
            text = stringResource(R.string.action),
        )
    }
    val actions: @Composable RowScope.() -> Unit = {
        GlyphButton(
            onClick = onSave,
            enabled = !isActionRunning,
        ) {
            Glyph(
                imageVector = AppGlyph.Save,
                contentDescription = stringResource(id = R.string.save_log),
            )
        }
    }
    PageBar(
        title = title,
        actions = actions,
    )
}
