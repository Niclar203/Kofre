package io.github.niclar203.kofre

import java.util.Locale
import java.util.Date
import java.text.SimpleDateFormat
import io.github.niclar203.kofre.ui.BackupPasswordDialog
import android.net.Uri
import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.annotation.RequiresApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import io.github.niclar203.kofre.core.Lang
import io.github.niclar203.kofre.core.MediaKind
import io.github.niclar203.kofre.core.Settings
import io.github.niclar203.kofre.core.UiText
import io.github.niclar203.kofre.core.Vault
import io.github.niclar203.kofre.core.VaultSession
import io.github.niclar203.kofre.ui.AppTheme
import io.github.niclar203.kofre.ui.Sharing
import io.github.niclar203.kofre.ui.VaultScreen
import io.github.niclar203.kofre.ui.VaultStage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class VaultActivity : ComponentActivity() {
    private val files: FilesViewModel by viewModels()
    private val vault by lazy { Vault.get(this) }
    private var stage by mutableStateOf(VaultStage.LOCKED)
    private var items by mutableStateOf<List<Vault.Item>?>(null)
    private var wrong by mutableStateOf(false)
    private var checking by mutableStateOf(false)
    private var askedOnce = false

    /** Waiting for the user to unlock the way they unlock the phone, on another screen. */
    private var confirming = false

    private val confirmPhoneLock = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        confirming = false
        if (it.resultCode == Activity.RESULT_OK) stage = VaultStage.NEW_PIN
    }

    /** Password chosen while picking where to save the backup. */
    private var exportPassword: String? = null
    private var importing by mutableStateOf<Uri?>(null)

    private val saveBackup = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val password = exportPassword
        exportPassword = null
        if (uri != null && password != null) files.exportVault(uri, password)
    }
    private val openBackup = registerForActivityResult(ActivityResultContracts.OpenDocument()) { importing = it }

    private fun chooseBackupFile(password: String) {
        exportPassword = password
        // Picking the file takes the app off screen: it must not lock the folder.
        VaultSession.allowBriefExit()
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date())
        runCatching { saveBackup.launch(getString(R.string.vault_backup_file, day) + ".privada") }.onFailure { files.notify(UiText.Res(R.string.err_no_app)) }
    }

    private fun chooseBackup() {
        VaultSession.allowBriefExit()
        runCatching { openBackup.launch(arrayOf("*/*")) }.onFailure { files.notify(UiText.Res(R.string.err_no_app)) }
    }

    override fun attachBaseContext(base: Context) = super.attachBaseContext(Lang.wrap(base))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val settings = Settings.get(this)
        setContent {
            val s by settings.state.collectAsState()
            val fileState by files.state.collectAsState()
            LaunchedEffect(fileState.notice) {
                fileState.notice?.let {
                    Sharing.toast(this@VaultActivity, it.text.text(this@VaultActivity))
                    files.consumeNotice()
                }
            }
            AppTheme(s.theme, s.palette) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    VaultScreen(
                        stage, items, fileState.operation, wrong, checking, vault.lockedFor(), vault.biometrics, canUseBiometrics(), hasPhoneLock(),
                        onBack = ::finish, onPin = ::submitPin, onNewPin = ::savePin, onForgot = ::forgotPin, onBiometric = { if (Build.VERSION.SDK_INT >= 28) askBiometric() },
                        onToggleBiometric = { on -> vault.biometrics = on; stage = stage }, onChangePin = { stage = VaultStage.NEW_PIN },
                        onOpen = ::open, onRestore = { list -> files.unhide(list, ::load) }, onDelete = ::delete, onCancel = files::cancelOperation,
                        onExport = ::chooseBackupFile, onImport = ::chooseBackup,
                    )
                    importing?.let { uri ->
                        if (stage == VaultStage.OPEN) BackupPasswordDialog(create = false, { importing = null }) { password ->
                            importing = null
                            files.importVault(uri, password, ::load)
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        when {
            !vault.hasPin -> stage = VaultStage.WELCOME
            VaultSession.unlocked -> if (stage != VaultStage.NEW_PIN) showContent()
            confirming -> Unit
            // Includes a PIN change left halfway: the user must identify again.
            else -> {
                stage = VaultStage.LOCKED
                items = null
                if (vault.biometrics && canUseBiometrics() && !askedOnce && Build.VERSION.SDK_INT >= 28) {
                    askedOnce = true
                    askBiometric()
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        // When the session closes, nothing must stay drawn underneath.
        if (!VaultSession.unlocked) items = null
        askedOnce = false
    }

    private fun showContent() {
        stage = VaultStage.OPEN
        load()
    }

    private fun load() {
        lifecycleScope.launch { items = withContext(Dispatchers.IO) { vault.list() } }
    }

    private fun submitPin(pin: String) {
        if (checking) return
        checking = true
        lifecycleScope.launch {
            // Checking the PIN is slow on purpose, to slow down anyone trying many.
            val ok = withContext(Dispatchers.Default) { vault.check(pin) }
            checking = false
            wrong = !ok
            if (ok) {
                VaultSession.unlock()
                showContent()
            }
        }
    }

    private fun savePin(pin: String) {
        checking = true
        lifecycleScope.launch {
            withContext(Dispatchers.Default) { vault.setPin(pin) }
            checking = false
            wrong = false
            VaultSession.unlock()
            showContent()
            Sharing.toast(this@VaultActivity, getString(R.string.vault_pin_saved))
        }
    }

    private fun hasPhoneLock(): Boolean = getSystemService(KeyguardManager::class.java).isDeviceSecure

    /** Whoever can unlock the phone is its owner: they may set a new PIN. */
    @Suppress("DEPRECATION")
    private fun forgotPin() {
        val intent = getSystemService(KeyguardManager::class.java)
            .createConfirmDeviceCredentialIntent(getString(R.string.vault), getString(R.string.vault_forgot_text)) ?: return
        VaultSession.allowBriefExit()
        confirming = runCatching { confirmPhoneLock.launch(intent) }.isSuccess
    }

    private fun canUseBiometrics(): Boolean = when {
        Build.VERSION.SDK_INT >= 30 ->
            getSystemService(BiometricManager::class.java).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS
        Build.VERSION.SDK_INT == 29 -> @Suppress("DEPRECATION") (getSystemService(BiometricManager::class.java).canAuthenticate() == BiometricManager.BIOMETRIC_SUCCESS)
        Build.VERSION.SDK_INT == 28 -> packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_FINGERPRINT)
        else -> false
    }

    @RequiresApi(28)
    private fun askBiometric() {
        if (vault.lockedFor() > 0) return
        val builder = BiometricPrompt.Builder(this).setTitle(getString(R.string.vault)).setSubtitle(getString(R.string.vault_biometric_text))
            .setNegativeButton(getString(R.string.vault_use_pin), mainExecutor) { _, _ -> }
        if (Build.VERSION.SDK_INT >= 30) builder.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        runCatching {
            builder.build().authenticate(CancellationSignal(), mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    VaultSession.unlock()
                    showContent()
                }
            })
        }
    }

    private fun open(item: Vault.Item) {
        val all = items.orEmpty().filter { it.kind == item.kind }.map { it.file.path }
        when (item.kind) {
            MediaKind.VIDEO, MediaKind.AUDIO -> VideoActivity.open(this, item.file.path, all)
            MediaKind.IMAGE -> PhotoActivity.open(this, item.file.path, all)
            MediaKind.OTHER -> files.notify(UiText.Res(R.string.vault_take_out_first))
        }
    }

    private fun delete(list: List<Vault.Item>) {
        // Deleting halfway through a backup would leave it incomplete.
        if (FileTasks.current.value != null) return files.notify(UiText.Res(R.string.err_busy))
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { list.forEach(vault::delete) } }
            result.onFailure { files.notify(UiText.Problem(it)) }
            load()
        }
    }
}
