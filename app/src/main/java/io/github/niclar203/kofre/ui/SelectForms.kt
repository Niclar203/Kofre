package io.github.niclar203.kofre.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.niclar203.kofre.R
import io.github.niclar203.kofre.core.BulkRename
import io.github.niclar203.kofre.core.FileEntry
import io.github.niclar203.kofre.core.FileGroup
import io.github.niclar203.kofre.core.FileOps
import io.github.niclar203.kofre.core.FilePattern
import io.github.niclar203.kofre.core.MediaTypes
import io.github.niclar203.kofre.core.NameMatch
import io.github.niclar203.kofre.core.NumberOrder
import io.github.niclar203.kofre.core.Numbering

/** Select by name, by type or by both. Only offers the types present in [entries]. */
@Composable
fun SelectForm(entries: List<FileEntry>, alreadySelected: Int, onSelect: (FilePattern, add: Boolean) -> Unit) {
    var pattern by remember { mutableStateOf(FilePattern()) }
    var add by remember { mutableStateOf(alreadySelected > 0) }
    val groups = remember(entries) { entries.groupingBy { FileGroup.of(it) }.eachCount().toSortedMap() }
    val extensions = remember(entries) {
        entries.filter { !it.isDirectory }.map { MediaTypes.extension(it.name) }.filter { it.isNotEmpty() }.groupingBy { it }.eachCount().toList().sortedByDescending { it.second }.take(20)
    }
    val found = remember(entries, pattern) { entries.count(pattern::matches) }
    Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp), Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.select_by), Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(
            pattern.name, { pattern = pattern.copy(name = it) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), singleLine = true,
            label = { Text(stringResource(R.string.select_name)) }, shape = corner(12.dp),
        )
        ChipRow { NameMatch.entries.forEach { m -> FilterChip(pattern.match == m, { pattern = pattern.copy(match = m) }, { Text(stringResource(m.label)) }) } }
        SectionTitle(stringResource(R.string.select_type), Modifier.padding(start = 16.dp, top = 8.dp))
        ChipRow {
            groups.forEach { (g, n) ->
                FilterChip(g in pattern.groups, { pattern = pattern.copy(groups = pattern.groups.flip(g)) }, { Text("${stringResource(g.label)} · $n") })
            }
        }
        if (extensions.isNotEmpty()) ChipRow {
            extensions.forEach { (ext, n) ->
                FilterChip(ext in pattern.extensions, { pattern = pattern.copy(extensions = pattern.extensions.flip(ext)) }, { Text(".$ext · $n") })
            }
        }
        if (alreadySelected > 0) CheckRow(stringResource(R.string.select_add), add) { add = it }
        Button({ onSelect(pattern, add && alreadySelected > 0) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), enabled = found > 0) {
            Text(
                when {
                    pattern.isEmpty -> stringResource(R.string.select)
                    found == 0 -> stringResource(R.string.select_none)
                    else -> pluralStringResource(R.plurals.select_found, found, found)
                }
            )
        }
    }
}

private fun <T> Set<T>.flip(item: T) = if (item in this) this - item else this + item

@Composable
private fun CheckRow(text: String, value: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(value, role = Role.Checkbox, onValueChange = onChange).heightIn(min = 48.dp).padding(horizontal = 16.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
) {
    Checkbox(value, null)
    Text(text)
}

/** One name for all of them with their number. Shows how they will end up before touching anything. */
@Composable
fun NumberForm(entries: List<FileEntry>, siblings: List<FileEntry>, onRename: (Numbering) -> Unit) {
    var base by remember { mutableStateOf("") }
    var start by remember { mutableStateOf("1") }
    var zeros by remember { mutableStateOf(false) }
    var order by remember { mutableStateOf(NumberOrder.SHOWN) }
    val numbering = Numbering(base, start.toIntOrNull() ?: 1, zeros, order)
    val problem = if (base.isBlank()) null else FileOps.validateName(base.trim())
    val plan = remember(entries, numbering, problem) {
        if (base.isBlank() || problem != null) emptyList()
        else BulkRename.plan(entries, numbering) { dir -> siblings.filter { it.file.parentFile == dir }.map { it.name } }
    }
    Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp), Arrangement.spacedBy(8.dp)) {
        Text(pluralStringResource(R.plurals.rename_many, entries.size, entries.size), Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.titleLarge)
        Row(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                base, { base = it }, Modifier.weight(1f), singleLine = true, label = { Text(stringResource(R.string.rename_base)) }, isError = problem != null,
                supportingText = problem?.let { { Text(stringResource(it)) } }, shape = corner(12.dp),
            )
            OutlinedTextField(
                start, { start = it.filter(Char::isDigit).take(6) }, Modifier.width(112.dp), singleLine = true, label = { Text(stringResource(R.string.rename_start)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), shape = corner(12.dp),
            )
        }
        CheckRow(stringResource(R.string.rename_zeros), zeros) { zeros = it }
        SectionTitle(stringResource(R.string.rename_order), Modifier.padding(start = 16.dp))
        ChipRow { NumberOrder.entries.forEach { o -> FilterChip(order == o, { order = o }, { Text(stringResource(o.label)) }) } }
        if (plan.isNotEmpty()) Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(4.dp)) {
            (if (plan.size <= 4) plan else plan.take(3) + plan.takeLast(1)).forEachIndexed { i, (file, name) ->
                if (plan.size > 4 && i == 3) Text("…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                Text(
                    stringResource(R.string.rename_before, file.name), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
                )
            }
        }
        Button({ onRename(numbering) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), enabled = plan.isNotEmpty()) { Text(stringResource(R.string.rename)) }
    }
}
