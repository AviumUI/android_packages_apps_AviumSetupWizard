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

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.setupcompat.template.FooterButton
import org.avium.setupwizard.R
import org.avium.setupwizard.core.BaseSetupActivity
import org.avium.setupwizard.core.SetupFlowManager
import org.avium.setupwizard.core.SetupStep

/**
 * Step 5: Optional encrypted backup restore step (e.g. Seedvault).
 * Automatically skips when no restore provider is installed on the build.
 */
class RestoreStepActivity : BaseSetupActivity() {

    override val currentStep: SetupStep = SetupStep.RESTORE
    override val layoutResId: Int = R.layout.activity_restore_step

    private lateinit var cardSummary: TextView

    private var resolvedRestoreIntent: Intent? = null
    private var restoreCompleted = false

    private val restoreLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                restoreCompleted = true
                applyRestoreCompletedUi()
            }
        }

    override fun onSetupViews(savedInstanceState: Bundle?) {
        restoreCompleted = savedInstanceState?.getBoolean(KEY_RESTORE_COMPLETED, false) ?: false

        val restoreIntent = SetupFlowManager.findRestoreIntent(this)
        if (restoreIntent == null) {
            onNavigateNext()
            finish()
            return
        }
        resolvedRestoreIntent = restoreIntent

        cardSummary = findViewById(R.id.restore_card_summary)

        setSecondaryButton(
            textRes = R.string.action_skip,
            buttonType = FooterButton.ButtonType.SKIP,
        ) {
            onNavigateNext()
        }

        if (restoreCompleted) {
            applyRestoreCompletedUi()
        } else {
            setPrimaryButton(
                textRes = R.string.restore_action_launch,
                buttonType = FooterButton.ButtonType.NEXT,
            ) {
                launchRestoreProvider()
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_RESTORE_COMPLETED, restoreCompleted)
    }

    private fun launchRestoreProvider() {
        val baseIntent = resolvedRestoreIntent ?: SetupFlowManager.findRestoreIntent(this)
        if (baseIntent == null) {
            onNavigateNext()
            return
        }
        val launchIntent = SetupFlowManager.copySuwExtras(Intent(baseIntent), intent)
        runCatching {
            restoreLauncher.launch(launchIntent)
        }.onFailure { err ->
            Log.w(TAG, "Failed to launch backup restore provider", err)
        }
    }

    private fun applyRestoreCompletedUi() {
        if (!::cardSummary.isInitialized || isFinishing || isDestroyed) return
        cardSummary.setText(R.string.restore_status_done)
        setPrimaryButton(
            textRes = R.string.action_next,
            buttonType = FooterButton.ButtonType.NEXT,
        ) {
            onNavigateNext()
        }
    }

    companion object {
        private const val TAG = "RestoreStepActivity"
        private const val KEY_RESTORE_COMPLETED = "restore_completed"
    }
}
