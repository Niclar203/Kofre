package io.github.niclar203.kofre.ui

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.ScrollState
import io.github.niclar203.kofre.core.AppIcon
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.clip
import androidx.compose.material3.Checkbox
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.Image
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.niclar203.kofre.R
import io.github.niclar203.kofre.Tab
import io.github.niclar203.kofre.convert.AudioFormat
import io.github.niclar203.kofre.core.CrashLog
import io.github.niclar203.kofre.core.Palette
import io.github.niclar203.kofre.core.SettingsData
import io.github.niclar203.kofre.core.SubtitleSize
import io.github.niclar203.kofre.core.ThemeMode
import java.io.File

private data class Choice<T>(val value: T, val label: String)

@Composable
fun SettingsScreen(
    s: SettingsData, onBack: () -> Unit, change: ((SettingsData) -> SettingsData) -> Unit, onLanguage: (String) -> Unit,
    onEqualizer: () -> Unit, onReports: () -> Unit, onAbout: () -> Unit, onClearHistory: () -> Unit,
    onBackup: () -> Unit = {}, onRestoreBackup: () -> Unit = {}, icon: AppIcon = AppIcon.NEON, onIcon: (AppIcon, theme: Boolean) -> Unit = { _, _ -> },
) {
    var dialog by remember { mutableStateOf<(@Composable () -> Unit)?>(null) }
    var changingIcon by remember { mutableStateOf<AppIcon?>(null) }
    var confirmHistory by remember { mutableStateOf(false) }
    var hiddenOpen by remember { mutableStateOf(false) }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let(::treePath)?.let { path -> change { it.copy(outputDir = path) } }
    }

    @Composable
    fun <T> choice(title: String, value: T, options: List<Choice<T>>, pick: (T) -> Unit) {
        SettingRow(title, options.firstOrNull { it.value == value }?.label ?: value.toString()) {
            dialog = { ChoiceDialog(title, value, options, { dialog = null }) { dialog = null; pick(it) } }
        }
    }

    Column(Modifier.fillMaxSize()) {
        BackBar(stringResource(R.string.settings), onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).widthIn(max = 720.dp).align(Alignment.CenterHorizontally).padding(bottom = 32.dp)) {
            Group(R.string.set_look) {
                Text(stringResource(R.string.set_theme), Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                ChipRow { ThemeMode.entries.forEach { m -> FilterChip(s.theme == m, { change { it.copy(theme = m) } }, { Text(stringResource(m.label)) }) } }
                if (s.theme == ThemeMode.OLED) Text(
                    stringResource(R.string.theme_oled_text), Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(stringResource(R.string.set_palette), Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp))
                PaletteRow(s.palette) { p -> change { it.copy(palette = p) } }
                Text(stringResource(R.string.set_icon), Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp))
                IconRow(icon) { changingIcon = it }
                val languages = listOf(Choice("", stringResource(R.string.lang_system)), Choice("es", "Español"), Choice("en", "English"), Choice("pt", "Português"))
                choice(stringResource(R.string.set_language), s.language, languages, onLanguage)
                choice(stringResource(R.string.set_start), s.startTab, Tab.entries.map { Choice(it.ordinal, stringResource(it.label)) }) { v -> change { it.copy(startTab = v) } }
            }
            Group(R.string.set_video) {
                choice(stringResource(R.string.set_skip), s.skipSeconds, listOf(5, 10, 15, 20, 30, 60).map { Choice(it, stringResource(R.string.seconds, it)) }) { v ->
                    change { it.copy(skipSeconds = v) }
                }
                Toggle(R.string.set_auto_next, R.string.set_auto_next_text, s.autoNext) { v -> change { it.copy(autoNext = v) } }
                Toggle(R.string.set_resume, R.string.set_resume_text, s.resumeVideos) { v -> change { it.copy(resumeVideos = v) } }
                Toggle(R.string.set_gestures, R.string.set_gestures_text, s.gestures) { v -> change { it.copy(gestures = v) } }
                choice(stringResource(R.string.set_subtitles), s.subtitleSize, SubtitleSize.entries.map { Choice(it, stringResource(it.label)) }) { v ->
                    change { it.copy(subtitleSize = v) }
                }
                SettingRow(stringResource(R.string.gesture_guide), stringResource(R.string.gesture_guide_text)) { change { it.copy(gestureGuideSeen = false) } }
                SettingRow(stringResource(R.string.clear_history), stringResource(R.string.clear_history_text)) { confirmHistory = true }
            }
            Group(R.string.set_sound) {
                Toggle(R.string.set_resume_audio, R.string.set_resume_audio_text, s.resumeAudio) { v -> change { it.copy(resumeAudio = v) } }
                SettingRow(stringResource(R.string.equalizer), stringResource(if (s.equalizer.enabled) R.string.on else R.string.off), onEqualizer)
            }
            Group(R.string.set_photos) {
                choice(stringResource(R.string.set_slides), s.slideSeconds, listOf(2, 3, 4, 5, 8, 10, 15, 30).map { Choice(it, stringResource(R.string.seconds, it)) }) { v ->
                    change { it.copy(slideSeconds = v) }
                }
                Toggle(R.string.set_slides_shuffle, null, s.slideShuffle) { v -> change { it.copy(slideShuffle = v) } }
                Toggle(R.string.set_strip, R.string.set_strip_text, s.stripLocation) { v -> change { it.copy(stripLocation = v) } }
                SettingRow(
                    stringResource(R.string.hidden_albums),
                    if (s.hiddenFolders.isEmpty()) stringResource(R.string.hidden_albums_none) else pluralStringResource(R.plurals.elements, s.hiddenFolders.size, s.hiddenFolders.size),
                ) { hiddenOpen = true }
            }
            Group(R.string.set_convert) {
                choice(stringResource(R.string.set_format), s.convertFormat, AudioFormat.entries.map { Choice(it, "${it.label} · ${stringResource(it.detail)}") }) { v ->
                    change { it.copy(convertFormat = v) }
                }
                if (s.convertFormat.bitrates.isNotEmpty()) {
                    val current = s.convertBitrate.takeIf { it in s.convertFormat.bitrates } ?: s.convertFormat.bitrates.minBy { kotlin.math.abs(it - 192) }
                    choice(stringResource(R.string.quality), current, s.convertFormat.bitrates.map { Choice(it, "$it kbps") }) { v -> change { it.copy(convertBitrate = v) } }
                }
                SettingRow(stringResource(R.string.set_output), s.outputDir.ifEmpty { stringResource(R.string.set_output_default) }) {
                    runCatching { pickFolder.launch(null) }
                }
                if (s.outputDir.isNotEmpty()) SettingRow(stringResource(R.string.set_output_reset), null) { change { it.copy(outputDir = "") } }
            }
            Group(R.string.tab_files) {
                choice(
                    stringResource(R.string.set_trash), s.trashDays,
                    listOf(7, 15, 30, 60, 90).map { Choice(it, pluralStringResource(R.plurals.days, it, it)) } + Choice(0, stringResource(R.string.trash_never)),
                ) { v -> change { it.copy(trashDays = v) } }
            }
            Group(R.string.backup) {
                SettingRow(stringResource(R.string.backup_save), stringResource(R.string.backup_save_text), onBackup)
                SettingRow(stringResource(R.string.backup_restore), stringResource(R.string.backup_restore_text), onRestoreBackup)
            }
            Group(R.string.set_app) {
                val context = LocalContext.current
                val reports = remember { CrashLog.list(context).size }
                SettingRow(stringResource(R.string.reports), if (reports == 0) stringResource(R.string.reports_none) else pluralStringResource(R.plurals.elements, reports, reports), onReports)
                SettingRow(stringResource(R.string.about), stringResource(R.string.about_text), onAbout)
            }
        }
    }
    dialog?.invoke()
    changingIcon?.let { next -> IconDialog(next, s.palette, { changingIcon = null }) { theme -> changingIcon = null; onIcon(next, theme) } }
    if (confirmHistory) ConfirmDialog(
        stringResource(R.string.clear_history), stringResource(R.string.clear_history_confirm), stringResource(R.string.clear), danger = true, onDismiss = { confirmHistory = false },
    ) { confirmHistory = false; onClearHistory() }
    if (hiddenOpen) AlertDialog(
        onDismissRequest = { hiddenOpen = false }, title = { Text(stringResource(R.string.hidden_albums)) },
        text = {
            if (s.hiddenFolders.isEmpty()) Text(stringResource(R.string.hidden_albums_help))
            else LazyColumn {
                items(s.hiddenFolders.sorted()) { path ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(path, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        TextButton({ change { it.copy(hiddenFolders = it.hiddenFolders - path) } }) { Text(stringResource(R.string.show)) }
                    }
                }
            }
        },
        confirmButton = { TextButton({ hiddenOpen = false }) { Text(stringResource(R.string.close)) } },
    )
}

/** Turns what the folder picker returns into a normal path. */
internal fun treePath(uri: Uri): String? {
    val id = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull() ?: return null
    val volume = id.substringBefore(':')
    val rest = id.substringAfter(':', "")
    val root = when {
        volume == "primary" -> android.os.Environment.getExternalStorageDirectory().path
        volume == "raw" -> return rest
        // "home", "downloads"… are not storages and have no reliable path.
        volume.length == 9 && volume[4] == '-' -> "/storage/$volume"
        else -> return null
    }
    return if (rest.isEmpty()) root else "$root/$rest"
}

@Composable
private fun Group(@StringRes title: Int, content: @Composable ColumnScope.() -> Unit) {
    SectionTitle(stringResource(title), Modifier.padding(start = 32.dp, top = 24.dp, bottom = 8.dp))
    Surface(Modifier.fillMaxWidth().padding(horizontal = 16.dp), shape = corner(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, border = oledBorder()) {
        Column(Modifier.padding(vertical = 8.dp), content = content)
    }
}

@Composable
private fun SettingRow(title: String, detail: String?, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.Center) {
        Text(title)
        if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Toggle(@StringRes title: Int, @StringRes detail: Int?, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(value, role = Role.Switch, onValueChange = onChange).heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(stringResource(title))
            if (detail != null) Text(stringResource(detail), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(value, null)
    }
}

@Composable
private fun PaletteRow(current: Palette, onPick: (Palette) -> Unit) {
    val options = Palette.entries.filter { it != Palette.PHONE || Build.VERSION.SDK_INT >= 31 }
    Row(Modifier.horizontalScroll(scrollTo(options.indexOf(current), 84.dp)).padding(horizontal = 8.dp), Arrangement.spacedBy(4.dp)) {
        options.forEach { p ->
            val label = stringResource(p.label)
            Column(
                Modifier.selectable(p == current, role = Role.RadioButton) { onPick(p) }.padding(8.dp).widthIn(min = 64.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    Modifier.size(44.dp).clip(CircleShape).background(if (p == Palette.PHONE) SolidColor(MaterialTheme.colorScheme.surfaceContainerHighest) else halves(swatch(p)))
                        .border(if (p == current) 3.dp else 0.dp, if (p == current) MaterialTheme.colorScheme.onSurface else androidx.compose.ui.graphics.Color.Transparent, CircleShape)
                        .semantics { contentDescription = "" },
                    Alignment.Center,
                ) {
                    if (p == current) Icon(Icons.Rounded.Check, null, tint = if (p == Palette.PHONE) MaterialTheme.colorScheme.onSurface else androidx.compose.ui.graphics.Color.White)
                }
                Text(label, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

/** The row starts with the chosen option in view, even if it is at the end. [step]: the width of each option. */
@Composable
private fun scrollTo(index: Int, step: Dp): ScrollState = rememberScrollState(with(LocalDensity.current) { (step * (index - 1).coerceAtLeast(0)).roundToPx() })

private fun halves(colors: Pair<Color, Color>): Brush = if (colors.first == colors.second) SolidColor(colors.first)
else Brush.linearGradient(0f to colors.first, 0.5f to colors.first, 0.5f to colors.second, 1f to colors.second)

@Composable
private fun IconRow(current: AppIcon, onPick: (AppIcon) -> Unit) {
    Row(Modifier.horizontalScroll(scrollTo(current.ordinal, 92.dp)).padding(horizontal = 8.dp), Arrangement.spacedBy(4.dp)) {
        AppIcon.entries.forEach { icon ->
            Column(
                Modifier.selectable(icon == current, role = Role.RadioButton) { if (icon != current) onPick(icon) }.padding(8.dp).widthIn(min = 72.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val ring = if (icon == current) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(20.dp)) else Modifier
                Box(ring.padding(5.dp)) { AppIconImage(icon, 56.dp) }
                Text(stringResource(icon.label), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

/** The icon as a launcher shows it: of the 108 canvas only the central 72 are visible. */
@Composable
fun AppIconImage(icon: AppIcon, size: Dp) = Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.27f)), Alignment.Center) {
    val full = Modifier.requiredSize(size * 1.5f)
    Image(painterResource(icon.background), null, full)
    Image(painterResource(icon.drawing), null, full)
}

/** Android closes the app when its icon changes: the user is warned first, so it does not look like a crash. */
@Composable
fun IconDialog(icon: AppIcon, palette: Palette, onDismiss: () -> Unit, onChange: (theme: Boolean) -> Unit) {
    var theme by remember { mutableStateOf(true) }
    val different = icon.palette != palette
    AlertDialog(
        onDismissRequest = onDismiss, icon = { AppIconImage(icon, 72.dp) }, title = { Text(stringResource(icon.label)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.icon_change_text))
                if (different) Row(
                    Modifier.fillMaxWidth().toggleable(theme, role = Role.Checkbox) { theme = it }.heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Checkbox(theme, null)
                    Text(stringResource(R.string.icon_with_theme, stringResource(icon.palette.label)))
                }
            }
        },
        confirmButton = { TextButton({ onChange(different && theme) }) { Text(stringResource(R.string.icon_change)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun <T> ChoiceDialog(title: String, value: T, options: List<Choice<T>>, onDismiss: () -> Unit, onPick: (T) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                options.forEach { o ->
                    Row(
                        Modifier.fillMaxWidth().selectable(o.value == value, role = Role.RadioButton) { onPick(o.value) }.heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        RadioButton(o.value == value, null)
                        Text(o.label)
                    }
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

// region Reports and about

@Composable
fun ReportsScreen(onBack: () -> Unit, onShare: (File) -> Unit) {
    val context = LocalContext.current
    var reports by remember { mutableStateOf(CrashLog.list(context).also { CrashLog.markSeen(context) }) }
    var open by remember { mutableStateOf<File?>(null) }
    Column(Modifier.fillMaxSize()) {
        BackBar(stringResource(R.string.reports), onBack) {
            if (reports.isNotEmpty()) TextButton({ CrashLog.clear(context); reports = emptyList() }) { Text(stringResource(R.string.clear)) }
        }
        if (reports.isEmpty()) EmptyState(Icons.Rounded.TaskAlt, stringResource(R.string.reports_none), stringResource(R.string.reports_none_text))
        else LazyColumn {
            item { Text(stringResource(R.string.reports_help), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(reports) { f ->
                Row(Modifier.fillMaxWidth().clickable { open = f }.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(f.nameWithoutExtension, Modifier.weight(1f).padding(vertical = 16.dp))
                    IconButton({ onShare(f) }) { Icon(Icons.Rounded.Share, stringResource(R.string.share)) }
                }
            }
        }
    }
    open?.let { f ->
        AlertDialog(
            onDismissRequest = { open = null }, title = { Text(f.nameWithoutExtension) },
            text = { Text(remember(f) { f.readText().take(8000) }, Modifier.verticalScroll(rememberScrollState()), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace) },
            confirmButton = { TextButton({ open = null; onShare(f) }) { Text(stringResource(R.string.share)) } },
            dismissButton = { TextButton({ open = null }) { Text(stringResource(R.string.close)) } },
        )
    }
}

@Composable
fun AboutScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val version = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty() }
    Column(Modifier.fillMaxSize()) {
        BackBar(stringResource(R.string.about), onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.spacedBy(16.dp)) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.version, version))
            Text(stringResource(R.string.about_privacy))
            Text(stringResource(R.string.about_free))
            Text(
                SOURCE, Modifier.fillMaxWidth().clickable { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(SOURCE))) } }.padding(vertical = 8.dp),
                color = MaterialTheme.colorScheme.primary,
            )
            SectionTitle(stringResource(R.string.licenses))
            Text(stringResource(R.string.licenses_text))
            listOf(
                "libVLC 3.7 · LGPL 2.1 o posterior" to "https://www.videolan.org/vlc/libvlc.html",
                "FFmpeg (ffmpeg-kit) · LGPL 3" to "https://ffmpeg.org/legal.html",
                "Apache Commons Compress, IO, Lang, Codec · Apache 2.0" to "https://commons.apache.org/",
                "XZ for Java · 0BSD" to "https://tukaani.org/xz/java.html",
                "libarchive · BSD, Apache 2.0" to "https://github.com/libarchive/libarchive/blob/master/COPYING",
                "Jetpack Compose, Media3 · Apache 2.0" to "https://www.apache.org/licenses/LICENSE-2.0",
                "Coil · Apache 2.0" to "https://github.com/coil-kt/coil",
                stringResource(R.string.licenses_all) to "$SOURCE/blob/main/THIRD-PARTY-LICENSES.md",
            ).forEach { (name, url) ->
                Text(
                    name, Modifier.fillMaxWidth().clickable { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }.padding(vertical = 8.dp),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

// endregion

/** Where the app's source code is. */
private const val SOURCE = "https://github.com/Niclar203/kofre"
