/*
 * Copyright (C) 2026 The AviumUI Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.avium.setupwizard.steps

import android.app.KeyguardManager
import android.app.admin.DevicePolicyManager
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.biometrics.BiometricManager
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.avium.setupwizard.R
import org.avium.setupwizard.core.BaseSetupActivity
import org.avium.setupwizard.core.SetupFlowManager
import org.avium.setupwizard.core.SetupStep

/**
 * Step 7: Guides the user to set up a screen lock and optional biometric authentication.
 */
class BiometricsLockActivity : BaseSetupActivity() {

    override val currentStep: SetupStep = SetupStep.BIOMETRICS_LOCK
    override val layoutResId: Int = R.layout.activity_biometrics_lock

    private lateinit var cardScreenLock: MaterialCardView
    private lateinit var textScreenLockStatus: TextView
    private lateinit var iconScreenLockChevron: ImageView
    private lateinit var cardBiometrics: MaterialCardView
    private lateinit var textBiometricsStatus: TextView
    private lateinit var iconBiometricsChevron: ImageView

    private var keyguardManager: KeyguardManager? = null
    private var biometricManager: BiometricManager? = null
    private var skipDialog: AlertDialog? = null

    private var lastSecuredState: Boolean? = null
    private var lastHasBiometricHardware: Boolean? = null

    private val securitySetupLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        refreshSecurityState()
    }

    override fun onSetupViews(savedInstanceState: Bundle?) {
        keyguardManager = getSystemService(KeyguardManager::class.java)
        biometricManager = getSystemService(BiometricManager::class.java)

        cardScreenLock = findViewById(R.id.card_screen_lock)
        textScreenLockStatus = findViewById(R.id.text_screen_lock_status)
        iconScreenLockChevron = findViewById(R.id.icon_screen_lock_chevron)
        cardBiometrics = findViewById(R.id.card_biometrics)
        textBiometricsStatus = findViewById(R.id.text_biometrics_status)
        iconBiometricsChevron = findViewById(R.id.icon_biometrics_chevron)

        cardScreenLock.setOnClickListener { launchScreenLockSetup() }
        cardBiometrics.setOnClickListener { launchBiometricsSetup() }

        refreshSecurityState()
    }

    override fun onResume() {
        super.onResume()
        refreshSecurityState()
    }

    override fun onDestroy() {
        skipDialog?.dismiss()
        skipDialog = null
        super.onDestroy()
    }

    private fun refreshSecurityState() {
        val isDeviceSecure = keyguardManager?.isDeviceSecure == true
        val biometricStatus = queryBiometricStatus()
        val hasBiometricHardware =
            biometricStatus != BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE &&
                biometricStatus != BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE
        val isBiometricsEnrolled = biometricStatus == BiometricManager.BIOMETRIC_SUCCESS

        textScreenLockStatus.setText(
            if (isDeviceSecure) {
                R.string.security_screen_lock_configured
            } else {
                R.string.security_screen_lock_summary
            },
        )
        iconScreenLockChevron.setImageResource(
            if (isDeviceSecure) R.drawable.ic_check_circle else R.drawable.ic_chevron_right,
        )

        cardBiometrics.visibility = if (hasBiometricHardware) View.VISIBLE else View.GONE
        if (hasBiometricHardware) {
            textBiometricsStatus.setText(
                if (isBiometricsEnrolled) {
                    R.string.security_biometrics_configured
                } else {
                    R.string.security_biometrics_summary
                },
            )
            iconBiometricsChevron.setImageResource(
                if (isBiometricsEnrolled) {
                    R.drawable.ic_check_circle
                } else {
                    R.drawable.ic_chevron_right
                },
            )
        }

        if (lastSecuredState != isDeviceSecure || lastHasBiometricHardware != hasBiometricHardware) {
            lastSecuredState = isDeviceSecure
            lastHasBiometricHardware = hasBiometricHardware
            updateFooterButtons(isDeviceSecure, hasBiometricHardware)
        }
    }

    private fun updateFooterButtons(isDeviceSecure: Boolean, hasBiometricHardware: Boolean) {
        if (isDeviceSecure) {
            setPrimaryButton(R.string.action_next) { onNavigateNext() }
            clearSecondaryButton()
        } else {
            setPrimaryButton(R.string.action_continue) {
                if (hasBiometricHardware) {
                    launchBiometricsSetup()
                } else {
                    launchScreenLockSetup()
                }
            }
            setSecondaryButton(R.string.action_skip) { showSkipConfirmationDialog() }
        }
    }

    private fun queryBiometricStatus(): Int {
        val manager = biometricManager ?: return BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE
        return runCatching {
            manager.canAuthenticate(BIOMETRIC_AUTHENTICATORS)
        }.getOrElse { err ->
            Log.w(TAG, "Failed to query BiometricManager.canAuthenticate()", err)
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE
        }
    }

    private fun launchScreenLockSetup() {
        val setupIntent = SetupFlowManager.copySuwExtras(Intent(ACTION_SETUP_LOCK_SCREEN), intent)
        val fallbackIntent = SetupFlowManager.copySuwExtras(
            Intent(DevicePolicyManager.ACTION_SET_NEW_PASSWORD),
            intent,
        )
        val targetIntent = if (isIntentResolvable(setupIntent)) setupIntent else fallbackIntent
        runCatching {
            securitySetupLauncher.launch(targetIntent)
        }.onFailure { err ->
            Log.w(TAG, "Primary screen lock intent failed; retrying fallback", err)
            if (targetIntent !== fallbackIntent) {
                runCatching {
                    securitySetupLauncher.launch(fallbackIntent)
                }.onFailure { fallbackErr ->
                    Log.e(TAG, "Fallback screen lock intent also failed", fallbackErr)
                }
            }
        }
    }

    private fun launchBiometricsSetup() {
        val enrollIntent = SetupFlowManager.copySuwExtras(
            Intent(Settings.ACTION_BIOMETRIC_ENROLL).apply {
                putExtra(Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED, BIOMETRIC_AUTHENTICATORS)
            },
            intent,
        )
        if (!isIntentResolvable(enrollIntent)) {
            Log.w(TAG, "ACTION_BIOMETRIC_ENROLL unresolved; falling back to screen lock setup")
            launchScreenLockSetup()
            return
        }
        runCatching {
            securitySetupLauncher.launch(enrollIntent)
        }.onFailure { err ->
            Log.w(TAG, "Failed to launch ACTION_BIOMETRIC_ENROLL; falling back to screen lock", err)
            launchScreenLockSetup()
        }
    }

    private fun isIntentResolvable(target: Intent): Boolean =
        packageManager.resolveActivity(target, PackageManager.MATCH_DEFAULT_ONLY) != null

    private fun showSkipConfirmationDialog() {
        skipDialog?.dismiss()
        skipDialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.security_skip_dialog_title)
            .setMessage(R.string.security_skip_dialog_message)
            .setPositiveButton(R.string.action_skip_anyway) { _, _ -> onNavigateNext() }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    companion object {
        private const val TAG = "BiometricsLockStep"
        private const val ACTION_SETUP_LOCK_SCREEN = "com.android.settings.SETUP_LOCK_SCREEN"
        private const val BIOMETRIC_AUTHENTICATORS =
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.BIOMETRIC_WEAK
    }
}
