package io.github.niclar203.kofre.ui

import io.github.niclar203.kofre.core.VaultBackup
import io.github.niclar203.kofre.core.OnConflict
import io.github.niclar203.kofre.Conflict
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import io.github.niclar203.kofre.R
import io.github.niclar203.kofre.Refreshing
import io.github.niclar203.kofre.core.FileOps
import io.github.niclar203.kofre.core.MediaKind
import io.github.niclar203.kofre.core.MediaTypes
import io.github.niclar203.kofre.core.PhotoEditor
import io.github.niclar203.kofre.core.Preview
import io.github.niclar203.kofre.core.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

fun kindIcon(kind: MediaKind, directory: Boolean = false): ImageVector = when {
    directory -> Icons.Rounded.Folder
    kind == MediaKind.VIDEO -> Icons.Rounded.Movie
    kind == MediaKind.AUDIO -> Icons.Rounded.MusicNote
    kind == MediaKind.IMAGE -> Icons.Rounded.Image
    else -> Icons.AutoMirrored.Rounded.InsertDriveFile
}

/** Thumbnail with the type icon underneath: if there is no preview, the icon stays visible. */
@Composable
fun Thumbnail(
    path: String, modified: Long, modifier: Modifier = Modifier, iconSize: Dp = 28.dp, description: String? = null, fit: Boolean = false,
) {
    val kind = MediaTypes.kindOf(path)
    val context = LocalContext.current
    val request = remember(path, modified) {
        Preview.modelFor(path, modified)?.let {
            // The date is part of the key: an edited photo must not show the old thumbnail.
            ImageRequest.Builder(context).data(it).memoryCacheKeyExtra("modificado", modified.toString()).build()
        }
    }
    val (tile, drawing) = tileColors(kind)
    Box(modifier.background(tile), contentAlignment = Alignment.Center) {
        Icon(kindIcon(kind), null, Modifier.size(iconSize), tint = drawing)
        if (request != null) AsyncImage(request, description, Modifier.fillMaxSize(), contentScale = if (fit) ContentScale.Fit else ContentScale.Crop)
    }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, text: String, modifier: Modifier = Modifier, action: @Composable ColumnScope.() -> Unit = {}) {
    Column(
        // It scrolls even when everything fits, so that pulling down works here too.
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        EmptyIcon(icon)
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(
            text, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        action()
    }
}

/** [onConfirm] receives true if deleting forever was chosen, skipping the trash. */
@Composable
fun ConfirmDelete(count: Int, name: String?, trashDays: Int, onDismiss: () -> Unit, onConfirm: (forever: Boolean) -> Unit) {
    var forever by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (count == 1 && name != null) stringResource(R.string.delete_one, name) else pluralStringResource(R.plurals.delete_many, count, count)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    when {
                        forever -> stringResource(R.string.delete_forever_text)
                        trashDays == 0 -> stringResource(R.string.delete_trash_text_manual)
                        else -> pluralStringResource(R.plurals.delete_trash_text, trashDays, trashDays)
                    }
                )
                Row(
                    Modifier.fillMaxWidth().toggleable(forever, role = Role.Checkbox) { forever = it }.heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Checkbox(forever, null)
                    Text(stringResource(R.string.delete_forever_option))
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(forever) }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text(stringResource(if (forever) R.string.delete_forever else R.string.to_trash)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun ConfirmDialog(title: String, text: String, action: String, danger: Boolean = false, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(title) }, text = { Text(text) },
        confirmButton = {
            TextButton(
                onConfirm, colors = if (danger) ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error) else ButtonDefaults.textButtonColors(),
            ) { Text(action) }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun NameDialog(title: String, initial: String, action: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    // Only the name is selected, without the extension, so it is not changed by accident.
    val ext = MediaTypes.extension(initial)
    val end = if (ext.isEmpty()) initial.length else initial.length - ext.length - 1
    var value by remember { mutableStateOf(TextFieldValue(initial, TextRange(0, end))) }
    val focus = remember { FocusRequester() }
    val problem = if (value.text.isBlank()) null else FileOps.validateName(value.text.trim())
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value, { value = it }, Modifier.focusRequester(focus), singleLine = true, label = { Text(stringResource(R.string.name)) },
                isError = problem != null, supportingText = problem?.let { { Text(stringResource(it)) } },
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(value.text.trim()) }, enabled = value.text.isNotBlank() && problem == null) { Text(action) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** There is already something with that name at the destination. Shows both so they can be compared. */
@Composable
fun ConflictDialog(conflict: Conflict, onCancel: () -> Unit, onChoice: (OnConflict, forAll: Boolean) -> Unit) {
    var forAll by remember(conflict) { mutableStateOf(false) }
    val name = conflict.incoming.name
    @Composable
    fun option(title: Int, detail: String, choice: OnConflict) = Column(
        Modifier.fillMaxWidth().clickable { onChoice(choice, forAll) }.heightIn(min = 48.dp).padding(vertical = 6.dp), Arrangement.Center,
    ) {
        Text(stringResource(title), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.conflict_title, name), maxLines = 3, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Detail(stringResource(R.string.conflict_existing), describe(conflict.existing))
                Detail(stringResource(R.string.conflict_incoming), describe(conflict.incoming))
                Column {
                    if (conflict.folders) option(R.string.conflict_merge, stringResource(R.string.conflict_merge_text), OnConflict.REPLACE)
                    else option(R.string.replace, stringResource(R.string.conflict_replace_text), OnConflict.REPLACE)
                    option(R.string.conflict_keep, stringResource(R.string.conflict_keep_text), OnConflict.KEEP_BOTH)
                    option(R.string.conflict_skip, stringResource(if (conflict.move) R.string.conflict_skip_move else R.string.conflict_skip_copy), OnConflict.SKIP)
                }
                // A folder may hold more clashes inside, even if it is not known yet how many.
                if (conflict.others > 0 || conflict.folders) Row(
                    Modifier.fillMaxWidth().toggleable(forAll, role = Role.Checkbox) { forAll = it }.heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Checkbox(forAll, null)
                    Text(stringResource(R.string.conflict_all), style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {}, dismissButton = { TextButton(onCancel) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Password for the encrypted backup. With [create] it is typed twice, because a typo would make it useless. */
@Composable
fun BackupPasswordDialog(create: Boolean, onDismiss: () -> Unit, onPassword: (String) -> Unit) {
    var first by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    val short = create && first.isNotEmpty() && first.length < VaultBackup.MIN_PASSWORD
    val different = create && second.isNotEmpty() && second != first
    @Composable
    fun field(value: String, label: Int, error: String?, change: (String) -> Unit) = OutlinedTextField(
        value, change, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(label)) }, isError = error != null,
        supportingText = error?.let { { Text(it) } }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (create) R.string.vault_backup_save else R.string.vault_backup_restore)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(if (create) R.string.vault_backup_save_text else R.string.vault_backup_restore_text))
                field(first, R.string.archive_password, if (short) stringResource(R.string.password_short, VaultBackup.MIN_PASSWORD) else null) { first = it }
                if (create) field(second, R.string.password_repeat, if (different) stringResource(R.string.password_different) else null) { second = it }
            }
        },
        confirmButton = {
            TextButton({ onPassword(first) }, enabled = first.isNotEmpty() && (!create || (!short && second == first))) { Text(stringResource(R.string.continue_)) }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Before extracting. With [locked] it asks for the password, and does not go on until it is typed. */
@Composable
fun ExtractDialog(
    name: String, locked: Boolean, onDismiss: () -> Unit, onView: (password: String?) -> Unit = {}, onTest: (password: String?) -> Unit = {}, onExtract: (password: String?) -> Unit,
) {
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.unzip)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.unzip_text, name))
                if (locked) OutlinedTextField(
                    password, { password = it }, singleLine = true, label = { Text(stringResource(R.string.archive_password)) },
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
                val ready = !locked || password.isNotEmpty()
                Column {
                    TextButton({ onView(password.takeIf { locked }) }, enabled = ready) { Text(stringResource(R.string.archive_view)) }
                    TextButton({ onTest(password.takeIf { locked }) }, enabled = ready) { Text(stringResource(R.string.archive_test)) }
                }
            }
        },
        confirmButton = {
            TextButton({ onExtract(password.takeIf { locked }) }, enabled = !locked || password.isNotEmpty()) { Text(stringResource(R.string.unzip_action)) }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Scrolling row of options: with large text none of them gets cut off. */
@Composable
fun ChipRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) = Row(
    modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp), content = content,
)

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) = Text(
    text, modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
)

/** Top bar of secondary screens, with its back arrow. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackBar(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) = TopAppBar(
    title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
    actions = actions,
)

/** Looks for new files. While it does, it shows that it is on it instead of accepting more taps. */
@Composable
fun RefreshButton(refreshing: Refreshing, onClick: () -> Unit) {
    val busy = refreshing.pulling || refreshing.searching
    val label = stringResource(if (busy) R.string.refreshing else R.string.refresh)
    IconButton(onClick, Modifier.semantics { contentDescription = label }, enabled = !busy) {
        if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Icon(Icons.Rounded.Refresh, null)
    }
}

/** Pulling the list down from the very top looks for new files, the same as [RefreshButton]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PullToRefresh(refreshing: Refreshing, onRefresh: () -> Unit, content: @Composable BoxScope.() -> Unit) =
    PullToRefreshBox(refreshing.pulling, onRefresh, Modifier.fillMaxSize(), content = content)

object Sharing {
    private fun uri(context: Context, file: File) = FileProvider.getUriForFile(context, "${context.packageName}.archivos", file)

    /** If the user asked for it in Settings, photos are shared without the place where they were taken. */
    suspend fun share(context: Context, originals: List<File>) {
        if (originals.isEmpty()) return
        val strip = Settings.get(context).value.stripLocation
        val files = if (!strip) originals else withContext(Dispatchers.IO) {
            originals.map { f -> if (MediaTypes.kindOf(f) == MediaKind.IMAGE) PhotoEditor.withoutLocation(context, f) ?: f else f }
        }
        if (strip && originals.zip(files).any { (a, b) -> a === b && MediaTypes.kindOf(a) == MediaKind.IMAGE }) {
            toast(context, context.getString(R.string.share_location_kept))
        }
        runCatching {
            val uris = ArrayList(files.map { uri(context, it) })
            val types = files.map { MediaTypes.mimeOf(it.name) }.distinct()
            val type = when {
                types.size == 1 -> types.first()
                types.map { it.substringBefore('/') }.distinct().size == 1 -> types.first().substringBefore('/') + "/*"
                else -> "*/*"
            }
            val intent = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
            else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            intent.type = type
            intent.clipData = ClipData.newRawUri(null, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(Intent.createChooser(intent, null))
        }.onFailure { toast(context, context.getString(R.string.err_share)) }
    }

    fun openWithOtherApp(context: Context, file: File) {
        try {
            val intent = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri(context, file), MediaTypes.mimeOf(file.name))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            toast(context, context.getString(R.string.err_no_app))
        } catch (_: IllegalArgumentException) {
            toast(context, context.getString(R.string.err_share))
        }
    }

    /** Wallpaper, contact photo and whatever the phone offers. */
    fun useAs(context: Context, file: File) {
        runCatching {
            val intent = Intent(Intent.ACTION_ATTACH_DATA).setDataAndType(uri(context, file), MediaTypes.mimeOf(file.name))
                .putExtra("mimeType", MediaTypes.mimeOf(file.name)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(Intent.createChooser(intent, context.getString(R.string.use_as)))
        }.onFailure { toast(context, context.getString(R.string.err_no_app)) }
    }

    fun toast(context: Context, text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()
}
