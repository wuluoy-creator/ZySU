package com.zying.zysu.ui.screen

import com.itos.coui.theme.CouiTheme
import com.zying.zysu.ui.component.compat.AppGlyph
import com.zying.zysu.ui.theme.*
import com.zying.zysu.ui.component.*
import com.zying.zysu.ui.navigation.ManagerNavigator
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.dropUnlessResumed
import com.zying.zysu.Natives
import com.zying.zysu.R
import com.zying.zysu.ui.component.profile.RootProfileConfig
import com.zying.zysu.ui.util.deleteAppProfileTemplate
import com.zying.zysu.ui.util.getAppProfileTemplate
import com.zying.zysu.ui.util.setAppProfileTemplate
import com.zying.zysu.ui.viewmodel.TemplateViewModel
import com.zying.zysu.ui.viewmodel.toJSON

/**
 * @author weishu
 * @date 2023/10/20.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TemplateEditorScreen(
    navigator: ManagerNavigator,
    initialTemplate: TemplateViewModel.TemplateInfo,
    readOnly: Boolean = true,
) {

    val isCreation = initialTemplate.id.isBlank()
    val autoSave = !isCreation

    var template by rememberSaveable {
        mutableStateOf(initialTemplate)
    }

    val author = if (initialTemplate.author.isNotEmpty()) "@${initialTemplate.author}" else ""
    val readOnlyHint = if (readOnly) {
        " - ${stringResource(id = R.string.app_profile_template_readonly)}"
    } else {
        ""
    }
    val titleSummary = "${initialTemplate.id}$author$readOnlyHint"

    Page(
        topBar = {
            val saveTemplateFailed = stringResource(id = R.string.app_profile_template_save_failed)
            val context = LocalContext.current

            TopBar(
                title = if (isCreation) {
                    stringResource(R.string.app_profile_template_create)
                } else if (readOnly) {
                    stringResource(R.string.app_profile_template_view)
                } else {
                    stringResource(R.string.app_profile_template_edit)
                },
                readOnly = readOnly,
                onBack = dropUnlessResumed { navigator.popBackStack() },
                onDelete = {
                    if (deleteAppProfileTemplate(template.id)) {
                        navigator.popBackStack()
                    }
                },
                onSave = {
                    if (saveTemplate(template, isCreation)) {
                        navigator.popBackStack()
                    } else {
                        Toast.makeText(context, saveTemplateFailed, Toast.LENGTH_SHORT).show()
                    }
                },
                )
        },
    ) { innerPadding ->
        Panel(
            modifier = Modifier
                .imePadding()

                .verticalScroll(rememberScrollState())
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .pointerInteropFilter {
                    // disable click and ripple if readOnly
                    readOnly
                },
        ) {
        if (titleSummary.isNotBlank()) {
            AppText(
                text = titleSummary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                style = ZysuType.supporting,
                color = CouiTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (isCreation) {
            var errorHint by remember {
                mutableStateOf("")
            }
            val idConflictError = stringResource(id = R.string.app_profile_template_id_exist)
            val idInvalidError = stringResource(id = R.string.app_profile_template_id_invalid)
            TextEdit(
                label = stringResource(id = R.string.app_profile_template_id),
                text = template.id,
                errorHint = errorHint,
                isError = errorHint.isNotEmpty()
            ) { value ->
                errorHint = if (isTemplateExist(value)) {
                    idConflictError
                } else if (!isValidTemplateId(value)) {
                    idInvalidError
                } else {
                    ""
                }
                template = template.copy(id = value)
            }
        }

        TextEdit(
            label = stringResource(id = R.string.app_profile_template_name),
            text = template.name
        ) { value ->
            template.copy(name = value).run {
                if (autoSave) {
                    if (!saveTemplate(this)) {
                        // failed
                        return@run
                    }
                }
                template = this
            }
        }
        TextEdit(
            label = stringResource(id = R.string.app_profile_template_description),
            text = template.description
        ) { value ->
            template.copy(description = value).run {
                if (autoSave) {
                    if (!saveTemplate(this)) {
                        // failed
                        return@run
                    }
                }
                template = this
            }
        }

        RootProfileConfig(fixedName = true,
            profile = toNativeProfile(template),
            onProfileChange = {
                template.copy(
                    uid = it.uid,
                    gid = it.gid,
                    groups = it.groups,
                    capabilities = it.capabilities,
                    context = it.context,
                    namespace = it.namespace,
                    rules = it.rules.split("\n")
                ).run {
                    if (autoSave) {
                        if (!saveTemplate(this)) {
                            // failed
                            return@run
                        }
                    }
                    template = this
                }
            })
        }
    }
}

fun toNativeProfile(templateInfo: TemplateViewModel.TemplateInfo): Natives.Profile {
    return Natives.Profile().copy(rootTemplate = templateInfo.id,
        uid = templateInfo.uid,
        gid = templateInfo.gid,
        groups = templateInfo.groups,
        capabilities = templateInfo.capabilities,
        context = templateInfo.context,
        namespace = templateInfo.namespace,
        rules = templateInfo.rules.joinToString("\n").ifBlank { "" })
}

fun isTemplateValid(template: TemplateViewModel.TemplateInfo): Boolean {
    if (template.id.isBlank()) {
        return false
    }

    if (!isValidTemplateId(template.id)) {
        return false
    }

    return true
}

fun saveTemplate(template: TemplateViewModel.TemplateInfo, isCreation: Boolean = false): Boolean {
    if (!isTemplateValid(template)) {
        return false
    }

    if (isCreation && isTemplateExist(template.id)) {
        return false
    }

    val json = template.toJSON()
    json.put("local", true)
    return setAppProfileTemplate(template.id, json.toString())
}

@Composable
private fun TopBar(
    title: String,
    readOnly: Boolean,
    onBack: () -> Unit,
    onDelete: () -> Unit = {},
    onSave: () -> Unit = {},

) {
    val titleContent: @Composable () -> Unit = {
        PageTitle(text = title)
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
        if (!readOnly) {
            GlyphButton(onClick = onDelete) {
                Glyph(
                    AppGlyph.DeleteForever,
                    contentDescription = stringResource(id = R.string.app_profile_template_delete),
                )
            }
            GlyphButton(onClick = onSave) {
                Glyph(
                    imageVector = AppGlyph.Save,
                    contentDescription = stringResource(id = R.string.app_profile_template_save),
                )
            }
        }
    }
    PageBar(
        title = titleContent,
        navigationIcon = navigationIcon,
        actions = actions,
    )
}

@Composable
private fun TextEdit(
    label: String,
    text: String,
    errorHint: String = "",
    isError: Boolean = false,
    onValueChange: (String) -> Unit = {}
) {
    DetailRow(
        container = Color.Transparent,
        headlineContent = {
        val keyboardController = LocalSoftwareKeyboardController.current
        FormField(
            value = text,
            modifier = Modifier.fillMaxWidth(),
            label = { AppText(label) },
            supportingText = {
                if (errorHint.isNotBlank()) {
                    AppText(
                        text = if (isError) errorHint else "",
                        style = ZysuType.supporting,
                        color = ZysuColors.danger
                    )
                }
            },
            isError = isError,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next
            ),
            keyboardActions = KeyboardActions(onDone = {
                keyboardController?.hide()
            }),
            onValueChange = onValueChange,
        )
    },
    )
}

private fun isValidTemplateId(id: String): Boolean {
    return Regex("""^([A-Za-z][A-Za-z\d_]*\.)*[A-Za-z][A-Za-z\d_]*$""").matches(id)
}

private fun isTemplateExist(id: String): Boolean {
    return getAppProfileTemplate(id).isNotBlank()
}
