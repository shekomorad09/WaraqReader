package app.waraq.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

/**
 * Settings with a clear, working language switcher (Arabic RTL default,
 * English LTR) and appearance choice. Choices persist via LanguageStore.
 */
@Composable
fun SettingsScreen(
    language: String,
    appearance: String,
    onLanguageChange: (String) -> Unit,
    onAppearanceChange: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    cacheBytes: Long = 0L,
    cacheFiles: Int = 0,
    cacheLimitBytes: Long = 150L * 1024 * 1024,
    onClearCache: () -> Long = { 0L },
    initialShowDiag: Boolean = false
) {
    var showDiag by remember { mutableStateOf(initialShowDiag) }
    if (showDiag) {
        DiagLogsScreen(onBack = { showDiag = false }, modifier = modifier)
        return
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
    ) {
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(
                    painter = painterResource(R.drawable.ic_back),
                    contentDescription = stringResource(R.string.back)
                )
            }
            Text(
                text = stringResource(R.string.settings),
                style = MaterialTheme.typography.headlineMedium
            )
        }
        Spacer(Modifier.height(18.dp))

        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(20.dp)) {
                Text(
                    text = stringResource(R.string.language),
                    style = MaterialTheme.typography.titleLarge
                )
                Spacer(Modifier.height(8.dp))
                LanguageOption(
                    label = stringResource(R.string.language_arabic),
                    selected = language == "ar",
                    onClick = { onLanguageChange("ar") }
                )
                LanguageOption(
                    label = stringResource(R.string.language_english),
                    selected = language == "en",
                    onClick = { onLanguageChange("en") }
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(20.dp)) {
                Text(
                    text = stringResource(R.string.appearance),
                    style = MaterialTheme.typography.titleLarge
                )
                Spacer(Modifier.height(8.dp))
                LanguageOption(
                    label = stringResource(R.string.appearance_system),
                    selected = appearance == "system",
                    onClick = { onAppearanceChange("system") }
                )
                LanguageOption(
                    label = stringResource(R.string.appearance_light),
                    selected = appearance == "light",
                    onClick = { onAppearanceChange("light") }
                )
                LanguageOption(
                    label = stringResource(R.string.appearance_dark),
                    selected = appearance == "dark",
                    onClick = { onAppearanceChange("dark") }
                )
            }
        }

        Spacer(Modifier.height(16.dp))
        CacheCard(
            initialBytes = cacheBytes,
            initialFiles = cacheFiles,
            limitBytes = cacheLimitBytes,
            onClearCache = onClearCache
        )
        Spacer(Modifier.height(16.dp))
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(20.dp)) {
                Text(
                    text = stringResource(R.string.diag_title),
                    style = MaterialTheme.typography.titleLarge
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.diag_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                OutlinedButton(onClick = { showDiag = true }) {
                    Text(stringResource(R.string.diag_open))
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        CollaborationBadge()
        Spacer(Modifier.height(24.dp))
    }
}

/**
 * Collaboration badge (v4.3): Google G, handshake, Muse spark, then the
 * trademark year isolated with bidi controls so RTL never flips the order.
 */
@Composable
private fun CollaborationBadge() {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = stringResource(R.string.collab_title),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            val badgeDescription = stringResource(R.string.cd_collab_badge)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.semantics(mergeDescendants = true) {
                    contentDescription = badgeDescription
                }
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_collab_google_g),
                    contentDescription = stringResource(R.string.cd_collab_google),
                    tint = androidx.compose.ui.graphics.Color.Unspecified,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text(text = "\uD83E\uDD1D", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.width(10.dp))
                Icon(
                    painter = painterResource(R.drawable.ic_collab_muse),
                    contentDescription = stringResource(R.string.cd_collab_muse),
                    tint = androidx.compose.ui.graphics.Color.Unspecified,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "\u2066\u2122 2026\u2069",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(12.dp))
            HorizontalDivider()
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.collab_notice),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun LanguageOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Text(text = label, style = MaterialTheme.typography.bodyLarge)
    }
}

/** Temporary mirror-cache card (v5.0): usage + confirmed clear. */
@Composable
private fun CacheCard(
    initialBytes: Long,
    initialFiles: Int,
    limitBytes: Long,
    onClearCache: () -> Long
) {
    var bytes by remember(initialBytes) { mutableLongStateOf(initialBytes) }
    var files by remember(initialFiles) { mutableStateOf(initialFiles) }
    var freed by remember { mutableLongStateOf(0L) }
    var confirm by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(20.dp)) {
            Text(
                text = stringResource(R.string.cache_title),
                style = MaterialTheme.typography.titleLarge
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(
                    R.string.cache_usage,
                    formatCacheBytes(bytes),
                    formatCacheBytes(limitBytes),
                    files
                ),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (freed > 0L) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(
                        R.string.cache_cleared, formatCacheBytes(freed)
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = { confirm = true },
                enabled = bytes > 0L
            ) {
                Text(stringResource(R.string.cache_clear))
            }
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.cache_clear_title)) },
            text = { Text(stringResource(R.string.cache_clear_body)) },
            confirmButton = {
                Button(onClick = {
                    freed = onClearCache()
                    bytes = 0L
                    files = 0
                    confirm = false
                }) { Text(stringResource(R.string.cache_clear)) }
            },
            dismissButton = {
                OutlinedButton(onClick = { confirm = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

private fun formatCacheBytes(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 0.1) {
        "%.1f MB".format(java.util.Locale.US, mb)
    } else {
        "%.0f KB".format(java.util.Locale.US, bytes / 1024.0)
    }
}
