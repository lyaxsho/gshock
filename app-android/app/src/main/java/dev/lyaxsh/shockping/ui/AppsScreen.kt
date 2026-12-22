package dev.lyaxsh.shockping.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import dev.lyaxsh.shockping.logic.AppRule
import dev.lyaxsh.shockping.logic.BeepPattern

data class AppItem(val pkg: String, val label: String, val icon: ImageBitmap?, val seen: Int)

@Composable
fun AppsContent(
    apps: List<AppItem>,
    loading: Boolean,
    selected: Set<String>,
    rules: Map<String, AppRule>,
    onToggle: (String, Boolean) -> Unit,
    onRule: (String, AppRule) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val matches = apps.filter { query.isBlank() || it.label.contains(query, ignoreCase = true) }
    val on = matches.filter { it.pkg in selected }.sortedBy { it.label.lowercase() }
    val off = matches.filter { it.pkg !in selected }.sortedWith(compareByDescending<AppItem> { it.seen }.thenBy { it.label.lowercase() })

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text("Apps", style = MaterialTheme.typography.headlineMedium)
            Text(
                "Pick which apps beep the watch, how they beep, and who gets through.",
                style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim,
            )
            Spacer(Modifier.size(12.dp))
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                placeholder = { Text("Search apps") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = fieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (loading) item { Text("Loading your apps…", color = Palette.TextDim, style = MaterialTheme.typography.bodyMedium) }
        if (!loading && matches.isEmpty()) item {
            Text("No app called \"$query\".", color = Palette.TextDim, style = MaterialTheme.typography.bodyMedium)
        }
        if (on.isNotEmpty()) {
            item { Heading("Beeping (${on.size})") }
            items(on, key = { it.pkg }) { app ->
                AppCard(app, true, rules[app.pkg] ?: AppRule(), { onToggle(app.pkg, it) }, { onRule(app.pkg, it) })
            }
        } else if (!loading && query.isBlank()) {
            item {
                SectionCard {
                    Text("No apps picked yet", style = MaterialTheme.typography.titleMedium)
                    Text("Tick an app below and it beeps your watch. Most-used apps are at the top.", style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
                }
            }
        }
        if (off.isNotEmpty()) {
            item { Heading("Other apps") }
            items(off, key = { it.pkg }) { app ->
                AppCard(app, false, AppRule(), { onToggle(app.pkg, it) }, {})
            }
        }
    }
}

@Composable
private fun Heading(text: String) {
    Text(text.uppercase(), style = MaterialTheme.typography.labelMedium, color = Palette.TextDim, modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Palette.Accent, unfocusedBorderColor = Palette.Outline,
    focusedContainerColor = Palette.Surface, unfocusedContainerColor = Palette.Surface,
    cursorColor = Palette.Accent,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppCard(app: AppItem, on: Boolean, rule: AppRule, onToggle: (Boolean) -> Unit, onRule: (AppRule) -> Unit) {
    Column(
        Modifier.fillMaxWidth()
            .background(Palette.Surface, CardShape)
            .border(1.dp, if (on) Palette.Accent.copy(alpha = 0.35f) else Palette.Outline.copy(alpha = 0.6f), CardShape),
    ) {
        Row(
            Modifier.fillMaxWidth().clickable { onToggle(!on) }.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                app.icon?.let { Image(it, null, Modifier.size(38.dp)) }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(app.label, style = MaterialTheme.typography.titleSmall)
                val sub = if (on) rule.summary() else if (app.seen > 0) "${app.seen} notifications seen" else null
                sub?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Palette.TextDim) }
            }
            Checkbox(
                checked = on, onCheckedChange = onToggle,
                colors = CheckboxDefaults.colors(checkedColor = Palette.Accent, checkmarkColor = Palette.OnAccent, uncheckedColor = Palette.Outline),
            )
        }
        AnimatedVisibility(on) {
            Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("How it beeps", style = MaterialTheme.typography.labelMedium, color = Palette.TextDim)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BeepPattern.entries.forEach { p ->
                        FilterChip(
                            selected = rule.pattern == p,
                            onClick = { onRule(rule.copy(pattern = p)) },
                            label = { Text(if (p == BeepPattern.RING) "Ring (calls)" else p.label) },
                            shape = RoundedCornerShape(12.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Palette.Accent, selectedLabelColor = Palette.OnAccent,
                                containerColor = Palette.SurfaceHigh, labelColor = Palette.Text,
                            ),
                        )
                    }
                }
                SettingRow(
                    "Only beep for VIPs",
                    "Beeps only when the name or message has one of your words. Checked on your phone, never saved.",
                    rule.vipOnly,
                ) { onRule(rule.copy(vipOnly = it)) }
                AnimatedVisibility(rule.vipOnly) { VipEditor(rule, onRule) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VipEditor(rule: AppRule, onRule: (AppRule) -> Unit) {
    var typed by remember { mutableStateOf("") }
    fun add() {
        val words = AppRule.parseKeywords(typed)
        if (words.isNotEmpty()) onRule(rule.copy(keywords = (rule.keywords + words).distinct()))
        typed = ""
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (rule.keywords.isEmpty()) {
            Text("Add a name or word, like Mom or urgent. Until you do, nothing from this app beeps.", style = MaterialTheme.typography.bodySmall, color = Palette.Amber)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            rule.keywords.forEach { w ->
                InputChip(
                    selected = false,
                    onClick = { onRule(rule.copy(keywords = rule.keywords - w)) },
                    label = { Text(w) },
                    trailingIcon = { Icon(Icons.Filled.Close, "Remove $w", Modifier.size(16.dp)) },
                    shape = RoundedCornerShape(12.dp),
                    colors = InputChipDefaults.inputChipColors(containerColor = Palette.SurfaceHigh, labelColor = Palette.Text),
                )
            }
        }
        OutlinedTextField(
            value = typed, onValueChange = { typed = it },
            placeholder = { Text("Add a name or word") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = fieldColors(),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { add() }),
            trailingIcon = { IconButton(onClick = { add() }) { Icon(Icons.Filled.Add, "Add", tint = Palette.Accent) } },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
