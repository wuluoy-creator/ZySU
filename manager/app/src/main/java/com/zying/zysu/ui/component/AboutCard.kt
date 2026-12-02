package com.zying.zysu.ui.component

import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.theme.CouiTheme
import com.zying.zysu.ui.theme.*
import com.zying.zysu.ui.component.*
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.zying.zysu.BuildConfig
import com.zying.zysu.R


@Composable
fun AboutDialog(dismiss: () -> Unit) {
    ManagerDialog(
        title = stringResource(R.string.about),
        onDismissRequest = dismiss,
        primary = CouiDialogAction(stringResource(android.R.string.ok), dismiss),
    ) { AboutCardContent() }
}

@Composable
private fun AboutCardContent() {
    Column(
        modifier = Modifier.fillMaxWidth()
    ) {
        Row {
            AppLogo(
                modifier = Modifier.size(40.dp)
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column {

                AppText(
                    stringResource(id = R.string.app_name),
                    style = ZysuType.pageTitle.copy(fontWeight = FontWeight.Normal)
                )
                AppText(
                    BuildConfig.VERSION_NAME,
                    style = ZysuType.supporting
                )

                Spacer(modifier = Modifier.height(8.dp))

                val annotatedString = AnnotatedString.fromHtml(
                    htmlString = stringResource(
                        id = R.string.about_releases,
                        "<b><a href=\"https://github.com/wuluoy-creator/ZySU\">GitHub</a></b>",
                        "<b><a href=\"https://qun.qq.com/universal-share/share?ac=1&authKey=Xuczsi%2FuUDwLItMIXmPWROr7eqfRU0qszW9cceMbiUxvYNQ3DY2jZxOQOJ9%2B0tRH&busi_data=eyJncm91cENvZGUiOiIxODI2ODEyMzYiLCJ0b2tlbiI6IlNFWjgwd2ZVejlFRUU1Rk1yelo0SkM4WEVuUmJvUEY0Qnpjd1p4NFZ2UkF6T1NWQmcrUFRnT1JjM3hGdk05QVgiLCJ1aW4iOiIyOTk0MTMxODQ1In0%3D&data=2AxJZJ02w2wlYW9qKa4hSZBNUMzrIdamYW6cSmbiElJ_bGIN1rlhynhzLVVrRTrvikh_XykqOQ12PemXj4lsaQ&svctype=4&tempid=h5_group_info\">QQ</a></b>"
                    ),
                    linkStyles = TextLinkStyles(
                        style = SpanStyle(
                            color = CouiTheme.colorScheme.accent,
                            textDecoration = TextDecoration.Underline
                        ),
                        pressedStyle = SpanStyle(
                            color = CouiTheme.colorScheme.accent,
                            background = ZysuColors.accentWash,
                            textDecoration = TextDecoration.Underline
                        )
                    )
                )
                AppText(
                    text = annotatedString,
                    style = ZysuType.supporting
                )
            }
        }
    }
}
