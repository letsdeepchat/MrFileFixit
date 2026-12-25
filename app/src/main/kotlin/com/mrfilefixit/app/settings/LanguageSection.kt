package com.mrfilefixit.app.settings

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import com.mrfilefixit.app.R
import com.mrfilefixit.app.locale.AppLanguage
import com.mrfilefixit.app.locale.AppLocale
import com.mrfilefixit.core.ui.components.AnimatedIconButton
import com.mrfilefixit.core.ui.components.rememberLanguageSwitchIcon
import com.mrfilefixit.core.ui.theme.Dimens

/**
 * In-app language choice, on every Android version: each language by its own name with the English name under it,
 * so anyone can find their language whatever the app is showing now. The choice is kept (see [AppLocale]).
 */
@Composable
internal fun LanguageSection() {
    val context = LocalContext.current
    var current by remember { mutableStateOf(AppLocale.current(context)) }
    Column(Modifier.selectableGroup()) {
        AppLanguage.entries.forEach { language ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = Dimens.MinTouchTarget)
                    .selectable(current == language, role = Role.RadioButton) {
                        if (current != language) {
                            current = language
                            context.findActivity()?.let { AppLocale.apply(it, language) }
                        }
                    }
                    .testTag("settings_language_${language.name.lowercase()}"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = current == language, onClick = null)
                LanguageLabel(language, Modifier.padding(start = Dimens.SpaceM))
            }
        }
    }
}

@Composable
private fun LanguageLabel(language: AppLanguage, modifier: Modifier = Modifier) {
    val (native, english) = languageNames(language)
    Column(modifier) {
        Text(native, maxLines = 1, overflow = TextOverflow.Ellipsis)
        english?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The language's own name, and its English name (null for English itself and for "Phone language"). */
@Composable
private fun languageNames(language: AppLanguage): Pair<String, String?> = when (language) {
    AppLanguage.SYSTEM -> stringResource(R.string.settings_language_system) to null
    AppLanguage.ENGLISH -> stringResource(R.string.lang_native_en) to null
    AppLanguage.HINDI -> stringResource(R.string.lang_native_hi) to stringResource(R.string.lang_english_hi)
    AppLanguage.TAMIL -> stringResource(R.string.lang_native_ta) to stringResource(R.string.lang_english_ta)
    AppLanguage.TELUGU -> stringResource(R.string.lang_native_te) to stringResource(R.string.lang_english_te)
    AppLanguage.MALAYALAM -> stringResource(R.string.lang_native_ml) to stringResource(R.string.lang_english_ml)
    AppLanguage.KANNADA -> stringResource(R.string.lang_native_kn) to stringResource(R.string.lang_english_kn)
    AppLanguage.CHINESE_SIMPLIFIED ->
        stringResource(R.string.lang_native_zh) to stringResource(R.string.lang_english_zh)
    AppLanguage.SPANISH -> stringResource(R.string.lang_native_es) to stringResource(R.string.lang_english_es)
    AppLanguage.ARABIC -> stringResource(R.string.lang_native_ar) to stringResource(R.string.lang_english_ar)
    AppLanguage.KOREAN -> stringResource(R.string.lang_native_ko) to stringResource(R.string.lang_english_ko)
}

/**
 * The language switch in the Home top bar: the EN / हि icon, which opens a menu of the same choices as Settings (all
 * the app's languages, not only English and Hindi).
 */
@Composable
internal fun LanguageMenuButton(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        AnimatedIconButton(
            icon = rememberLanguageSwitchIcon(),
            contentDescription = stringResource(R.string.language_switch_cd),
            onClick = { open = true },
            // Multicolour icon: keep its own brand colours instead of a single tint.
            tint = Color.Unspecified,
            modifier = Modifier.testTag("home_language"),
        )
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            scrollState = rememberScrollState(),
        ) {
            val current = AppLocale.current(context)
            AppLanguage.entries.forEach { language ->
                DropdownMenuItem(
                    text = { LanguageLabel(language) },
                    leadingIcon = { RadioButton(selected = current == language, onClick = null) },
                    onClick = {
                        open = false
                        if (current != language) context.findActivity()?.let { AppLocale.apply(it, language) }
                    },
                    modifier = Modifier.testTag("home_language_${language.name.lowercase()}"),
                )
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
