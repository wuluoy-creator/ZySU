package com.zying.zysu.ui.webui

import com.zying.zysu.ui.theme.*
import com.zying.zysu.ui.component.*
import android.content.Intent
import androidx.activity.result.ActivityResultLauncher
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.zying.zysu.R

@Composable
fun HandleWebUIEvent(
    webUIState: WebUIState,
    fileLauncher: ActivityResultLauncher<Intent>
) {
    when (val event = webUIState.uiEvent) {
        is WebUIEvent.ShowAlert -> {
            val showDialog = remember(event) { mutableStateOf(true) }
            if (showDialog.value) {
                ModalPanel(
                    onDismissRequest = {
                        webUIState.onAlertResult()
                        showDialog.value = false
                    },
                    primaryActions = {
                        ActionButton(
                            variant = ActionVariant.Quiet,
                            onClick = {
                                webUIState.onAlertResult()
                                showDialog.value = false
                            },
                        ) {
                            AppText(stringResource(R.string.confirm))
                        }
                    },
                    body = {
                        AppText(event.message)
                    },
                )
            }
        }

        is WebUIEvent.ShowConfirm -> {
            val showDialog = remember(event) { mutableStateOf(true) }
            if (showDialog.value) {
                ModalPanel(
                    onDismissRequest = {
                        webUIState.onConfirmResult(false)
                        showDialog.value = false
                    },
                    primaryActions = {
                        ActionButton(
                            variant = ActionVariant.Quiet,
                            onClick = {
                                webUIState.onConfirmResult(true)
                                showDialog.value = false
                            },
                        ) {
                            AppText(stringResource(R.string.confirm))
                        }
                    },
                    secondaryActions = {
                        ActionButton(
                            variant = ActionVariant.Quiet,
                            onClick = {
                                webUIState.onConfirmResult(false)
                                showDialog.value = false
                            },
                        ) {
                            AppText(stringResource(android.R.string.cancel))
                        }
                    },
                    body = {
                        AppText(event.message)
                    },
                )
            }
        }

        is WebUIEvent.ShowPrompt -> {
            val showDialog = remember(event) { mutableStateOf(true) }
            val state = remember(event) { mutableStateOf(event.defaultValue) }
            if (showDialog.value) {
                ModalPanel(
                    onDismissRequest = {
                        webUIState.onPromptResult(null)
                        showDialog.value = false
                    },
                    primaryActions = {
                        ActionButton(
                            variant = ActionVariant.Quiet,
                            onClick = {
                                webUIState.onPromptResult(state.value)
                                showDialog.value = false
                            },
                        ) {
                            AppText(stringResource(R.string.confirm))
                        }
                    },
                    secondaryActions = {
                        ActionButton(
                            variant = ActionVariant.Quiet,
                            onClick = {
                                webUIState.onPromptResult(null)
                                showDialog.value = false
                            },
                        ) {
                            AppText(stringResource(android.R.string.cancel))
                        }
                    },
                    body = {
                        Column {
                            FormField(
                                label = { AppText(event.message) },
                                value = state.value,
                                onValueChange = { state.value = it },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    },
                )
            }
        }

        is WebUIEvent.ShowFileChooser -> {
            LaunchedEffect(event) {
                try {
                    fileLauncher.launch(event.intent)
                } catch (_: Exception) {
                    webUIState.onFileChooserResult(null)
                }
            }
        }

        else -> {}
    }
}
