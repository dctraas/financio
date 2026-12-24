package com.financio.app

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import com.financio.app.ui.lock.AppLockGate
import com.financio.app.ui.nav.FinancioNavHost
import com.financio.app.ui.settings.SettingsViewModel
import com.financio.app.ui.theme.FinancioTheme
import dagger.hilt.android.AndroidEntryPoint

// BiometricPrompt needs a FragmentActivity host, hence this extends FragmentActivity rather
// than the plain ComponentActivity most Compose-only screens get away with.
@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    /** Set by the import-reminder notification (and cleared once the nav host has acted on it). */
    private var openImportRequest by androidx.compose.runtime.mutableStateOf(false)

    /** Bumped when the app comes back after more than [RELOCK_AFTER_MS] away - the lock gate then asks again. */
    private var relockCounter by androidx.compose.runtime.mutableIntStateOf(0)
    private var stoppedAt = 0L

    override fun onStop() {
        super.onStop()
        stoppedAt = android.os.SystemClock.elapsedRealtime()
    }

    override fun onStart() {
        super.onStart()
        if (stoppedAt != 0L && android.os.SystemClock.elapsedRealtime() - stoppedAt > RELOCK_AFTER_MS) relockCounter++
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(com.financio.app.notifications.NotificationHelper.EXTRA_OPEN_IMPORT, false)) openImportRequest = true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent?.getBooleanExtra(com.financio.app.notifications.NotificationHelper.EXTRA_OPEN_IMPORT, false) == true) openImportRequest = true
        enableEdgeToEdge()
        setContent {
            // Read outside FinancioTheme, not inside: the theme mode decides what FinancioTheme
            // itself renders with, so it can't wait for a ViewModel created inside its own content.
            val settingsViewModel: SettingsViewModel = hiltViewModel()
            val settingsState by settingsViewModel.uiState.collectAsState()

            // With the lock on, no screenshots and a blank thumbnail in Recente apps.
            androidx.compose.runtime.LaunchedEffect(settingsState.biometricLockEnabled) {
                if (settingsState.biometricLockEnabled) {
                    window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
                }
            }

            FinancioTheme(themeMode = settingsState.themeMode, textSize = settingsState.textSize) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    AppLockGate(
                        biometricLockEnabled = settingsState.biometricLockEnabled,
                        onRequestAuth = ::requestBiometricAuth,
                        relockCounter = relockCounter,
                    ) {
                        FinancioNavHost(
                            startTab = settingsState.startTab,
                            openImportRequest = openImportRequest,
                            onOpenImportHandled = { openImportRequest = false },
                        )
                    }
                }
            }
        }
    }

    private fun requestBiometricAuth(onSuccess: () -> Unit, onError: (String) -> Unit) {
        val manager = BiometricManager.from(this)
        val builder = BiometricPrompt.PromptInfo.Builder()
            .setTitle(getString(R.string.app_name))
            .setSubtitle("Ontgrendel om je transacties te bekijken")
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            val allowed = BIOMETRIC_WEAK or DEVICE_CREDENTIAL
            // Nothing enrolled and no screen lock: the phone itself is open, so there is nothing to ask. Settings warns about this.
            if (manager.canAuthenticate(allowed) != BiometricManager.BIOMETRIC_SUCCESS) { onSuccess(); return }
            builder.setAllowedAuthenticators(allowed)
        } else if (manager.canAuthenticate(BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS) {
            builder.setAllowedAuthenticators(BIOMETRIC_WEAK).setNegativeButtonText("Annuleren")
        } else if (getSystemService(android.app.KeyguardManager::class.java)?.isDeviceSecure == true) {
            // Android 8-10 cannot combine biometrics and the screen lock: a PIN-only phone used to get no lock at all.
            @Suppress("DEPRECATION")
            builder.setDeviceCredentialAllowed(true)
        } else {
            onSuccess()
            return
        }

        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                onError(errString.toString())
            }
        }
        BiometricPrompt(this, ContextCompat.getMainExecutor(this), callback).authenticate(builder.build())
    }

    private companion object {
        const val RELOCK_AFTER_MS = 30_000L
    }
}
