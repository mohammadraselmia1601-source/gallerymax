package com.example.core.security

import android.content.Context
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

sealed class BiometricAvailability {
    data object BiometricAvailable : BiometricAvailability()
    data object DeviceCredentialOnly : BiometricAvailability()
    data class Unavailable(val reason: String) : BiometricAvailability()
}

object BiometricAuthHelper {

    fun checkAvailability(
        context: Context,
        allowDeviceCredential: Boolean
    ): BiometricAvailability {
        val manager = BiometricManager.from(context)
        val biometricStatus = manager.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.BIOMETRIC_WEAK
        )
        if (biometricStatus == BiometricManager.BIOMETRIC_SUCCESS) {
            return BiometricAvailability.BiometricAvailable
        }

        if (allowDeviceCredential) {
            val credStatus = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                manager.canAuthenticate(BiometricManager.Authenticators.DEVICE_CREDENTIAL)
            } else {
                @Suppress("DEPRECATION")
                manager.canAuthenticate()
            }
            if (credStatus == BiometricManager.BIOMETRIC_SUCCESS) {
                return BiometricAvailability.DeviceCredentialOnly
            }
        }

        val reason = when (biometricStatus) {
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE ->
                "This device has no biometric sensor. Enable a screen lock PIN/pattern/password to use device credential authentication."
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE ->
                "Biometric hardware is temporarily unavailable."
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED ->
                "No fingerprint or face biometrics are enrolled in Android Settings."
            BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED ->
                "A security update is required for biometric authentication."
            else ->
                "No biometric or device screen lock authentication is configured on this device."
        }
        return BiometricAvailability.Unavailable(reason)
    }

    fun authenticate(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        useBiometric: Boolean,
        allowDeviceCredential: Boolean,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                        errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON &&
                        errorCode != BiometricPrompt.ERROR_CANCELED
                    ) {
                        onError(errString.toString())
                    } else {
                        onError("Authentication cancelled")
                    }
                }

                override fun onAuthenticationFailed() {
                    // BiometricPrompt handles retry UI natively
                }
            }
        )

        val authenticators = buildAuthenticators(useBiometric, allowDeviceCredential)
        if (authenticators == 0) {
            onError("No authentication method enabled in settings or available on device.")
            return
        }

        val builder = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(authenticators)

        if ((authenticators and BiometricManager.Authenticators.DEVICE_CREDENTIAL) == 0) {
            builder.setNegativeButtonText("Cancel")
        }

        prompt.authenticate(builder.build())
    }

    private fun buildAuthenticators(useBiometric: Boolean, allowDeviceCredential: Boolean): Int {
        var flags = 0
        if (useBiometric) {
            flags = flags or BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.BIOMETRIC_WEAK
        }
        if (allowDeviceCredential) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                flags = flags or BiometricManager.Authenticators.DEVICE_CREDENTIAL
            }
        }
        return flags
    }
}
