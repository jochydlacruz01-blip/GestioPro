package com.gestiopro.app

import android.app.Activity
import android.os.Bundle
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/**
 * Hosts BiometricPrompt separately from the Compose document-picker activity.
 * FragmentActivity reserves the upper request-code bits for fragments, while
 * ComponentActivity owns Compose ActivityResultRegistry launches in MainActivity.
 */
class DeviceAuthenticationActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prompt = BiometricPrompt(
            this,
            ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    setResult(Activity.RESULT_OK)
                    finish()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    setResult(Activity.RESULT_CANCELED)
                    finish()
                }

                override fun onAuthenticationFailed() {
                    // A failed biometric attempt is not terminal; allow another attempt.
                }
            }
        )

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Desbloquear PrimordiaSyn")
            .setSubtitle("Confirma tu identidad con el bloqueo seguro del dispositivo.")
            .setDeviceCredentialAllowed(true)
            .build()

        // BiometricPrompt survives configuration changes through its Fragment.
        // Starting authenticate() again on recreation can show a second prompt.
        if (savedInstanceState == null) {
            prompt.authenticate(promptInfo)
        }
    }
}
