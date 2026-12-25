package io.github.niclar203.kofre.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.niclar203.kofre.Operation
import io.github.niclar203.kofre.R
import io.github.niclar203.kofre.core.Format
import io.github.niclar203.kofre.core.MediaKind
import io.github.niclar203.kofre.core.Vault
import kotlinx.coroutines.delay

enum class VaultStage { WELCOME, NEW_PIN, LOCKED, OPEN }

@Composable
fun VaultScreen(
    stage: VaultStage, items: List<Vault.Item>?, operation: Operation?, wrong: Boolean, checking: Boolean, lockedFor: Long,
    biometricsOn: Boolean, biometricsAvailable: Boolean, phoneLock: Boolean,
    onBack: () -> Unit, onPin: (String) -> Unit, onNewPin: (String) -> Unit, onForgot: () -> Unit, onBiometric: () -> Unit,
    onToggleBiometric: (Boolean) -> Unit, onChangePin: () -> Unit, onOpen: (Vault.Item) -> Unit, onRestore: (List<Vault.Item>) -> Unit,
    onDelete: (List<Vault.Item>) -> Unit, onCancel: () -> Unit, onExport: (password: String) -> Unit = {}, onImport: () -> Unit = {},
) {
    var welcomed by remember { mutableStateOf(false) }
    when {
        stage == VaultStage.WELCOME && !welcomed -> Column(Modifier.fillMaxSize()) {
            BackBar(stringResource(R.string.vault), onBack)
            Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp).navigationBarsPadding(), Arrangement.spacedBy(16.dp)) {
                Icon(Icons.Rounded.Lock, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.vault_intro), style = MaterialTheme.typography.bodyLarge)
                Text(stringResource(R.string.vault_warning), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
                if (!phoneLock) Text(stringResource(R.string.vault_no_recovery), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
                Button({ welcomed = true }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.vault_create_pin)) }
            }
        }
        stage == VaultStage.WELCOME || stage == VaultStage.NEW_PIN -> NewPin(checking, onBack, onNewPin)
        stage == VaultStage.LOCKED -> EnterPin(wrong, checking, lockedFor, biometricsOn && biometricsAvailable, phoneLock, onBack, onPin, onForgot, onBiometric)
        else -> VaultContent(items, operation, biometricsOn, biometricsAvailable, onBack, onToggleBiometric, onChangePin, onOpen, onRestore, onDelete, onCancel, onExport, onImport)
    }
}

@Composable
private fun PinField(value: String, label: String, error: String?, action: ImeAction, modifier: Modifier = Modifier, onDone: () -> Unit, onChange: (String) -> Unit) =
    OutlinedTextField(
        value, { text -> onChange(text.filter(Char::isDigit).take(12)) }, modifier.fillMaxWidth(), singleLine = true, label = { Text(label) },
        visualTransformation = PasswordVisualTransformation(), isError = error != null, supportingText = error?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = action), keyboardActions = KeyboardActions { onDone() },
        textStyle = MaterialTheme.typography.headlineSmall.copy(textAlign = TextAlign.Center),
    )

@Composable
private fun NewPin(checking: Boolean, onBack: () -> Unit, onNewPin: (String) -> Unit) {
    var first by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val valid = first.length >= Vault.MIN_PIN && first == second
    Column(Modifier.fillMaxSize().imePadding()) {
        BackBar(stringResource(R.string.vault_create_pin), onBack)
        Column(Modifier.widthIn(max = 420.dp).verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.vault_pin_help, Vault.MIN_PIN))
            PinField(first, stringResource(R.string.vault_pin), null, ImeAction.Next, Modifier.focusRequester(focus), {}) { first = it }
            PinField(
                second, stringResource(R.string.vault_pin_repeat),
                if (second.length >= first.length && second.isNotEmpty() && second != first) stringResource(R.string.vault_pin_differs) else null, ImeAction.Done,
                onDone = { if (valid && !checking) onNewPin(first) },
            ) { second = it }
            Button({ onNewPin(first) }, Modifier.fillMaxWidth(), enabled = valid && !checking) { Text(stringResource(R.string.save)) }
        }
    }
}

@Composable
private fun EnterPin(
    wrong: Boolean, checking: Boolean, lockedFor: Long, biometrics: Boolean, phoneLock: Boolean,
    onBack: () -> Unit, onPin: (String) -> Unit, onForgot: () -> Unit, onBiometric: () -> Unit,
) {
    var pin by remember { mutableStateOf("") }
    var wait by remember(lockedFor > 0, wrong, checking) { mutableLongStateOf(lockedFor) }
    LaunchedEffect(lockedFor > 0, checking) {
        while (wait > 0) {
            delay(1000)
            wait -= 1000
        }
    }
    LaunchedEffect(checking) { if (!checking && wrong) pin = "" }
    val send = { if (pin.length >= Vault.MIN_PIN && !checking && wait <= 0) onPin(pin) }
    Column(Modifier.fillMaxSize().imePadding()) {
        BackBar(stringResource(R.string.vault), onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
        ) {
            Icon(Icons.Rounded.Lock, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
            val error = when {
                wait > 0 -> stringResource(R.string.vault_wait, Format.duration(wait))
                wrong && pin.isEmpty() -> stringResource(R.string.vault_wrong)
                else -> null
            }
            PinField(pin, stringResource(R.string.vault_pin), error, ImeAction.Done, Modifier.widthIn(max = 280.dp), send) { pin = it }
            if (checking) CircularProgressIndicator(Modifier.size(24.dp))
            Button(send, enabled = pin.length >= Vault.MIN_PIN && !checking && wait <= 0) { Text(stringResource(R.string.unlock)) }
            if (biometrics && wait <= 0) TextButton(onBiometric) {
                Icon(Icons.Rounded.Fingerprint, null)
                Text(stringResource(R.string.vault_use_biometric), Modifier.padding(start = 8.dp))
            }
            if (phoneLock) TextButton(onForgot) { Text(stringResource(R.string.vault_forgot)) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun VaultContent(
    items: List<Vault.Item>?, operation: Operation?, biometricsOn: Boolean, biometricsAvailable: Boolean, onBack: () -> Unit,
    onToggleBiometric: (Boolean) -> Unit, onChangePin: () -> Unit, onOpen: (Vault.Item) -> Unit, onRestore: (List<Vault.Item>) -> Unit,
    onDelete: (List<Vault.Item>) -> Unit, onCancel: () -> Unit, onExport: (password: String) -> Unit = {}, onImport: () -> Unit = {},
) {
    var selection by remember { mutableStateOf(emptySet<String>()) }
    val grid = rememberLazyGridState()
    var deleting by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var biometrics by remember { mutableStateOf(biometricsOn) }
    val selected = items.orEmpty().filter { it.id in selection }
    BackHandler(selected.isNotEmpty()) { selection = emptySet() }
    Column(Modifier.fillMaxSize()) {
        if (selected.isNotEmpty()) TopAppBar(
            title = { Text("${selected.size}") },
            navigationIcon = { IconButton({ selection = emptySet() }) { Icon(Icons.Rounded.Close, stringResource(R.string.cancel_selection)) } },
            actions = {
                IconButton({ onRestore(selected); selection = emptySet() }) { Icon(Icons.Rounded.LockOpen, stringResource(R.string.vault_take_out)) }
                IconButton({ deleting = true }) { Icon(Icons.Rounded.DeleteForever, stringResource(R.string.delete_forever)) }
            },
        ) else BackBar(stringResource(R.string.vault), onBack) {
            Box {
                IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.more)) }
                DropdownMenu(menu, { menu = false }) {
                    if (!items.isNullOrEmpty()) DropdownMenuItem({ Text(stringResource(R.string.vault_backup_save)) }, { menu = false; saving = true })
                    DropdownMenuItem({ Text(stringResource(R.string.vault_backup_restore)) }, { menu = false; onImport() })
                    DropdownMenuItem({ Text(stringResource(R.string.vault_change_pin)) }, { menu = false; onChangePin() })
                }
            }
        }
        operation?.let { OperationBar(it, onCancel) }
        if (biometricsAvailable) Row(
            Modifier.fillMaxWidth().toggleable(biometrics, role = Role.Switch) { biometrics = it; onToggleBiometric(it) }.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.vault_biometric), Modifier.weight(1f))
            Switch(biometrics, null)
        }
        when {
            items == null -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
            items.isEmpty() -> EmptyState(Icons.Rounded.Lock, stringResource(R.string.vault_empty), stringResource(R.string.vault_empty_text)) {
                TextButton(onImport) { Text(stringResource(R.string.vault_backup_restore)) }
            }
            else -> LazyVerticalGrid(
                GridCells.Adaptive(112.dp),
                Modifier.dragToSelect(grid.dragArea(), remember(items) { items.map { it.id } }, selection) { selection = it }, grid,
                contentPadding = PaddingValues(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(items, key = { it.id }) { item ->
                    val toggle = { selection = if (item.id in selection) selection - item.id else selection + item.id }
                    Box(
                        Modifier.aspectRatio(1f).combinedClickable(
                            onClick = { if (selected.isNotEmpty()) toggle() else onOpen(item) },
                        ).selectableItem(stringResource(R.string.select), toggle).semantics { contentDescription = item.name },
                    ) {
                        Thumbnail(item.file.path, item.addedAt, Modifier.fillMaxSize())
                        if (item.kind == MediaKind.VIDEO) DurationBadge(0, Modifier.align(Alignment.BottomEnd))
                        if (item.kind == MediaKind.AUDIO || item.kind == MediaKind.OTHER) Text(
                            item.name, Modifier.align(Alignment.BottomCenter).padding(6.dp), style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                        if (item.id in selection) SelectedOverlay()
                    }
                }
            }
        }
    }
    if (saving) BackupPasswordDialog(create = true, { saving = false }) { saving = false; onExport(it) }
    if (deleting) ConfirmDialog(
        pluralStringResource(R.plurals.delete_many, selected.size, selected.size), stringResource(R.string.vault_delete_text), stringResource(R.string.delete_forever), danger = true,
        onDismiss = { deleting = false },
    ) { deleting = false; onDelete(selected); selection = emptySet() }
}
