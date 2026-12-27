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

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.View
import com.google.android.material.button.MaterialButton
import com.google.android.setupcompat.template.FooterButton
import org.avium.setupwizard.R
import org.avium.setupwizard.core.BaseSetupActivity
import org.avium.setupwizard.core.SetupFlowManager
import org.avium.setupwizard.core.SetupStep
import java.util.Locale

/**
 * Step 1: Welcome screen for AviumSetupWizard.
 * Provides quick access to language selection, vision/accessibility settings,
 * emergency dialer (on telephony-capable devices), and the primary setup start action.
 */
class WelcomeActivity : BaseSetupActivity() {

    override val currentStep: SetupStep = SetupStep.WELCOME
    override val layoutResId: Int = R.layout.activity_welcome

    private lateinit var languageButton: MaterialButton
    private lateinit var visionSettingsButton: MaterialButton
    private lateinit var emergencyCallButton: MaterialButton

    override fun showBackButton(): Boolean = false

    override fun allowSystemBack(): Boolean = false

    override fun onSetupViews(savedInstanceState: Bundle?) {
        languageButton = findViewById(R.id.btn_language_picker)
        visionSettingsButton = findViewById(R.id.btn_vision_settings)
        emergencyCallButton = findViewById(R.id.btn_emergency_call)

        refreshLanguageLabel()
        languageButton.setOnClickListener {
            val pickerIntent = SetupFlowManager.createSubActivityIntent(
                context = this,
                activityClassName = SetupStep.LOCALE_PICKER_ACTIVITY_CLASS,
                source = intent,
            )
            startActivity(pickerIntent)
            SetupFlowManager.applyForwardTransition(this)
        }

        visionSettingsButton.setOnClickListener {
            launchVisionSettings()
        }

        val hasTelephony = packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)
        emergencyCallButton.visibility = if (hasTelephony) View.VISIBLE else View.GONE
        if (hasTelephony) {
            emergencyCallButton.setOnClickListener {
                launchEmergencyDialer()
            }
        }

        setPrimaryButton(
            textRes = R.string.action_get_started,
            buttonType = FooterButton.ButtonType.NEXT,
        ) {
            onNavigateNext()
        }
    }

    override fun onResume() {
        super.onResume()
        refreshLanguageLabel()
    }

    private fun refreshLanguageLabel() {
        if (!::languageButton.isInitialized) return
        val locale = Locale.getDefault()
        val displayName = locale.getDisplayName(locale).trim()
        languageButton.text = if (displayName.isEmpty()) {
            getString(R.string.welcome_language_button)
        } else {
            displayName.replaceFirstChar { ch ->
                if (ch.isLowerCase()) ch.titlecase(locale) else ch.toString()
            }
        }
    }

    private fun launchVisionSettings() {
        val suwAccessibilityIntent = SetupFlowManager.copySuwExtras(
            Intent(ACTION_ACCESSIBILITY_SETTINGS_FOR_SUW),
            intent,
        )
        val launched = runCatching {
            startActivity(suwAccessibilityIntent)
        }.isSuccess

        if (!launched) {
            val fallbackIntent = SetupFlowManager.copySuwExtras(
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
                intent,
            )
            runCatching {
                startActivity(fallbackIntent)
            }.onFailure { err ->
                Log.w(TAG, "Unable to launch accessibility settings", err)
            }
        }
    }

    private fun launchEmergencyDialer() {
        val emergencyIntent = Intent(ACTION_EMERGENCY_DIAL).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launched = runCatching {
            startActivity(emergencyIntent)
        }.isSuccess

        if (!launched) {
            runCatching {
                startActivity(Intent(Intent.ACTION_DIAL))
            }.onFailure { err ->
                Log.w(TAG, "Unable to launch emergency dialer", err)
            }
        }
    }

    companion object {
        private const val TAG = "WelcomeActivity"
        private const val ACTION_ACCESSIBILITY_SETTINGS_FOR_SUW =
            "android.settings.ACCESSIBILITY_SETTINGS_FOR_SUW"
        private const val ACTION_EMERGENCY_DIAL = "com.android.phone.EmergencyDialer.DIAL"
    }
}
