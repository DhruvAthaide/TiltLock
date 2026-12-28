package com.dhruvathaide.tiltlock.ui

import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.dhruvathaide.tiltlock.R

/** Fingerprint or face, falling back to the device PIN, pattern or password. */
private val ALLOWED_AUTHENTICATORS: Int =
    // Strong biometrics cannot be combined with the device credential before Android 11.
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        BIOMETRIC_STRONG or DEVICE_CREDENTIAL
    } else {
        BIOMETRIC_WEAK or DEVICE_CREDENTIAL
    }

/** The system dismissed the prompt because the user or the app moved on. */
private val SILENT_ERRORS: Set<Int> = setOf(
    BiometricPrompt.ERROR_USER_CANCELED,
    BiometricPrompt.ERROR_CANCELED
)

fun Context.canUseDeviceUnlock(): Boolean =
    BiometricManager.from(this).canAuthenticate(ALLOWED_AUTHENTICATORS) ==
        BiometricManager.BIOMETRIC_SUCCESS

/** Create this in onCreate so a result still arrives after the activity is recreated. */
fun FragmentActivity.deviceUnlockPrompt(onSuccess: () -> Unit): BiometricPrompt {
    val callback = object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
            onSuccess()
        }

        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
            if (errorCode !in SILENT_ERRORS) {
                Toast.makeText(this@deviceUnlockPrompt, errString, Toast.LENGTH_SHORT).show()
            }
        }
    }
    return BiometricPrompt(this, ContextCompat.getMainExecutor(this), callback)
}

fun Context.deviceUnlockPromptInfo(): BiometricPrompt.PromptInfo =
    BiometricPrompt.PromptInfo.Builder()
        .setTitle(getString(R.string.prompt_unlock_title))
        .setAllowedAuthenticators(ALLOWED_AUTHENTICATORS)
        .build()
