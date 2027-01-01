package com.mrfilefixit.app.settings

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.mrfilefixit.app.R
import com.mrfilefixit.core.ui.components.ToolScaffold
import com.mrfilefixit.core.ui.theme.Dimens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The full privacy policy, shown inside the app so it reads offline and never sends the user to a web page.
 * The text lives in `assets/privacy/<language>.md` (English and Hindi) and matches `PRIVACY.md` and
 * `docs/privacy-policy.html`, the copy Play Console links to. Other languages show the English text.
 */
@Composable
fun PrivacyPolicyScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val language = LocalConfiguration.current.locales[0]?.language.orEmpty()
    val blocks by produceState(initialValue = emptyList<PolicyBlock>(), language) {
        value = withContext(Dispatchers.IO) { loadPolicy(context, language) }
    }
    ToolScaffold(title = stringResource(R.string.privacy_policy_title), onBack = onBack) { padding ->
        SelectionContainer {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(Dimens.SpaceM)
                    .widthIn(max = Dimens.CardMaxWidth)
                    .testTag("privacy_policy"),
                verticalArrangement = Arrangement.spacedBy(Dimens.SpaceS),
            ) {
                blocks.forEach { PolicyText(it) }
            }
        }
    }
}

@Composable
private fun PolicyText(block: PolicyBlock) {
    when (block.kind) {
        PolicyBlock.Kind.HEADING -> Text(
            block.text,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .padding(top = Dimens.SpaceS)
                .semantics { heading() },
        )
        PolicyBlock.Kind.NOTE -> Text(
            block.text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        PolicyBlock.Kind.PARAGRAPH -> Text(block.text, style = MaterialTheme.typography.bodyMedium)
    }
}

/** One block of the policy: a section heading, a small note (the date line) or a paragraph. */
internal data class PolicyBlock(val kind: Kind, val text: String) {
    enum class Kind { HEADING, NOTE, PARAGRAPH }
}

private fun loadPolicy(context: Context, language: String): List<PolicyBlock> {
    val file = if (language == "hi") "privacy/hi.md" else "privacy/en.md"
    return parsePolicy(context.assets.open(file).bufferedReader().use { it.readText() })
}

/**
 * Reads the small Markdown subset the policy files use: `# Title` (skipped, the top bar shows it),
 * `## Heading`, `_note_` lines and plain paragraphs separated by blank lines.
 */
internal fun parsePolicy(markdown: String): List<PolicyBlock> = markdown
    .split(Regex("\\n\\s*\\n"))
    .map { it.trim().replace('\n', ' ') }
    .filter { it.isNotEmpty() && !it.startsWith("# ") }
    .map { block ->
        when {
            block.startsWith("## ") -> PolicyBlock(PolicyBlock.Kind.HEADING, block.removePrefix("## ").trim())
            block.length > 1 && block.startsWith("_") && block.endsWith("_") ->
                PolicyBlock(PolicyBlock.Kind.NOTE, block.trim('_'))
            else -> PolicyBlock(PolicyBlock.Kind.PARAGRAPH, block)
        }
    }
