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

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.util.Log
import android.widget.ImageView
import android.widget.TextView
import com.google.android.setupcompat.template.FooterButton
import org.avium.setupwizard.R
import org.avium.setupwizard.core.BaseSetupActivity
import org.avium.setupwizard.core.SetupStep

/**
 * Step 2: Checks for a SIM card on telephony-capable devices.
 * Live-monitors SIM insertion and active subscriptions; auto-advances briefly once a SIM is ready,
 * or lets the user skip to configure mobile network later.
 */
class SimCheckActivity : BaseSetupActivity() {

    override val currentStep: SetupStep = SetupStep.SIM
    override val layoutResId: Int = R.layout.activity_sim_check

    private lateinit var statusIcon: ImageView
    private lateinit var statusTitle: TextView
    private lateinit var statusDescription: TextView

    private val mainHandler = Handler(Looper.getMainLooper())
    private var subscriptionManager: SubscriptionManager? = null
    private var telephonyManager: TelephonyManager? = null

    private var simReceiverRegistered = false
    private var subscriptionListenerRegistered = false
    private var hasAutoAdvanced = false
    private var hasNavigatedForward = false

    private val autoAdvanceRunnable = Runnable {
        if (!isFinishing && !isDestroyed && isSimReady()) {
            hasAutoAdvanced = true
            advanceOnce()
        }
    }

    private val simStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == ACTION_SIM_STATE_CHANGED) {
                refreshSimState()
            }
        }
    }

    private val subscriptionsChangedListener =
        object : SubscriptionManager.OnSubscriptionsChangedListener() {
            override fun onSubscriptionsChanged() {
                refreshSimState()
            }
        }

    override fun onSetupViews(savedInstanceState: Bundle?) {
        hasAutoAdvanced = savedInstanceState?.getBoolean(KEY_HAS_AUTO_ADVANCED, false) ?: false

        if (!SetupStep.hasSimHardware(this) ||
            (savedInstanceState == null && !SetupStep.SIM.isStepRequired(this))
        ) {
            onNavigateNext()
            finish()
            return
        }

        subscriptionManager = getSystemService(SubscriptionManager::class.java)
        telephonyManager = getSystemService(TelephonyManager::class.java)

        statusIcon = findViewById(R.id.sim_status_icon)
        statusTitle = findViewById(R.id.sim_status_title)
        statusDescription = findViewById(R.id.sim_status_description)

        setPrimaryButton(
            textRes = R.string.action_next,
            buttonType = FooterButton.ButtonType.NEXT,
            enabled = false,
        ) {
            advanceOnce()
        }

        setSecondaryButton(
            textRes = R.string.action_skip,
            buttonType = FooterButton.ButtonType.SKIP,
        ) {
            advanceOnce()
        }

        refreshSimState()
    }

    override fun onStart() {
        super.onStart()
        if (isFinishing) return
        registerSimMonitors()
        refreshSimState()
    }

    override fun onResume() {
        super.onResume()
        hasNavigatedForward = false
        if (!isFinishing) {
            refreshSimState()
        }
    }

    override fun onPause() {
        cancelAutoAdvance()
        super.onPause()
    }

    override fun onStop() {
        cancelAutoAdvance()
        unregisterSimMonitors()
        super.onStop()
    }

    override fun onDestroy() {
        cancelAutoAdvance()
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_HAS_AUTO_ADVANCED, hasAutoAdvanced)
    }

    private fun registerSimMonitors() {
        if (!simReceiverRegistered) {
            runCatching {
                registerReceiver(
                    simStateReceiver,
                    IntentFilter(ACTION_SIM_STATE_CHANGED),
                    Context.RECEIVER_EXPORTED,
                )
                simReceiverRegistered = true
            }.onFailure { err ->
                Log.w(TAG, "Failed to register SIM state broadcast receiver", err)
            }
        }

        if (!subscriptionListenerRegistered) {
            subscriptionManager?.let { sm ->
                runCatching {
                    sm.addOnSubscriptionsChangedListener(mainExecutor, subscriptionsChangedListener)
                    subscriptionListenerRegistered = true
                }.onFailure { err ->
                    Log.w(TAG, "Failed to register OnSubscriptionsChangedListener", err)
                }
            }
        }
    }

    private fun unregisterSimMonitors() {
        if (simReceiverRegistered) {
            runCatching {
                unregisterReceiver(simStateReceiver)
            }.onFailure { err ->
                Log.w(TAG, "Failed to unregister SIM state broadcast receiver", err)
            }
            simReceiverRegistered = false
        }

        if (subscriptionListenerRegistered) {
            runCatching {
                subscriptionManager?.removeOnSubscriptionsChangedListener(
                    subscriptionsChangedListener,
                )
            }.onFailure { err ->
                Log.w(TAG, "Failed to unregister OnSubscriptionsChangedListener", err)
            }
            subscriptionListenerRegistered = false
        }
    }

    private fun isSimReady(): Boolean {
        val activeSubs = runCatching {
            subscriptionManager?.activeSubscriptionInfoList
        }.getOrNull()
        if (!activeSubs.isNullOrEmpty()) {
            return true
        }

        val tm = telephonyManager ?: return false
        if (runCatching { tm.simState }.getOrDefault(TelephonyManager.SIM_STATE_UNKNOWN) ==
            TelephonyManager.SIM_STATE_READY
        ) {
            return true
        }

        val slotCount = runCatching { tm.activeModemCount }.getOrDefault(0)
        if (slotCount <= 0) {
            return false
        }
        for (slot in 0 until slotCount) {
            val state = runCatching { tm.getSimState(slot) }
                .getOrDefault(TelephonyManager.SIM_STATE_UNKNOWN)
            if (state == TelephonyManager.SIM_STATE_READY) {
                return true
            }
        }
        return false
    }

    private fun refreshSimState() {
        if (!::statusTitle.isInitialized || isFinishing || isDestroyed) return
        val ready = isSimReady()
        if (ready) {
            statusIcon.setImageResource(R.drawable.ic_check_circle)
            statusTitle.setText(R.string.sim_status_ready_title)
            statusDescription.setText(R.string.sim_status_ready_desc)
            setPrimaryButtonEnabled(true)

            if (!hasAutoAdvanced && !hasNavigatedForward) {
                cancelAutoAdvance()
                mainHandler.postDelayed(autoAdvanceRunnable, AUTO_ADVANCE_DELAY_MS)
            }
        } else {
            cancelAutoAdvance()
            statusIcon.setImageResource(R.drawable.ic_sim_card)
            statusTitle.setText(R.string.sim_status_missing_title)
            statusDescription.setText(R.string.sim_status_missing_desc)
            setPrimaryButtonEnabled(false)
        }
    }

    private fun cancelAutoAdvance() {
        mainHandler.removeCallbacks(autoAdvanceRunnable)
    }

    private fun advanceOnce() {
        cancelAutoAdvance()
        if (hasNavigatedForward || isFinishing || isDestroyed) return
        hasNavigatedForward = true
        onNavigateNext()
    }

    companion object {
        private const val TAG = "SimCheckActivity"
        private const val ACTION_SIM_STATE_CHANGED = "android.intent.action.SIM_STATE_CHANGED"
        private const val KEY_HAS_AUTO_ADVANCED = "has_auto_advanced"
        private const val AUTO_ADVANCE_DELAY_MS = 900L
    }
}
