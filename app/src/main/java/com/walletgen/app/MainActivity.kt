package com.walletgen.app

import android.os.Build
import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.walletgen.app.ui.WalletApp

class MainActivity : FragmentActivity() {
    private val viewModel: WalletViewModel by viewModels()

    private val notifPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notifPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }

        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            val bg = if (state.isOledMode) Color.Black else Color(0xFF0A0E1A)
            val surface = if (state.isOledMode) Color(0xFF080808) else Color(0xFF111827)

            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = bg,
                    surface = surface,
                    primary = Color(0xFF00E676)
                )
            ) {
                WalletApp(viewModel, ::showBiometricPrompt)
            }
        }
    }

    fun showBiometricPrompt(onSuccess: () -> Unit, onFail: () -> Unit) {
        val biometricManager = BiometricManager.from(this)
        val canAuth = biometricManager.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.BIOMETRIC_WEAK
        )

        if (canAuth != BiometricManager.BIOMETRIC_SUCCESS) {
            onFail()
            return
        }

        val executor = ContextCompat.getMainExecutor(this)
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                onSuccess()
            }
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                onFail()
            }
            override fun onAuthenticationFailed() {}
        }

        val prompt = BiometricPrompt(this, executor, callback)
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("EVM Wallet")
            .setSubtitle("Unlock with fingerprint")
            .setNegativeButtonText("Use PIN instead")
            .build()

        prompt.authenticate(promptInfo)
    }

    override fun onPause() {
        super.onPause()
        viewModel.resetAutoLock()
    }
}
