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
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Bundle
import android.os.UserManager
import android.util.Log
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.setupcompat.template.FooterButton
import com.google.android.setupcompat.util.ResultCodes
import org.avium.setupwizard.R
import org.avium.setupwizard.core.BaseSetupActivity
import org.avium.setupwizard.core.SetupFlowManager
import org.avium.setupwizard.core.SetupStep

/**
 * Step 3: Network & Wi-Fi connection step.
 * Automatically opens the native Glif Expressive system Wi-Fi picker once on first entry when
 * disconnected, monitors live connectivity changes, and supports confirmed offline setup.
 */
class NetworkStepActivity : BaseSetupActivity() {

    override val currentStep: SetupStep = SetupStep.NETWORK
    override val layoutResId: Int = R.layout.activity_network_step

    private lateinit var statusIcon: ImageView
    private lateinit var statusTitle: TextView
    private lateinit var statusSummary: TextView
    private lateinit var openWifiButton: MaterialButton

    private var connectivityManager: ConnectivityManager? = null
    private var wifiManager: WifiManager? = null

    private var networkCallbackRegistered = false
    private var hasAutoLaunchedPicker = false
    private var offlineDialog: AlertDialog? = null

    private val wifiPickerLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val connected = isNetworkConnected()
            updateNetworkUi(connected)

            val code = result.resultCode
            if ((code == Activity.RESULT_OK || code == ResultCodes.RESULT_SKIP) && connected) {
                onNavigateNext()
            }
        }

    private val defaultNetworkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            runOnUiThread { refreshNetworkState() }
        }

        override fun onCapabilitiesChanged(
            network: Network,
            networkCapabilities: NetworkCapabilities,
        ) {
            runOnUiThread {
                val connected =
                    networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                updateNetworkUi(connected, networkCapabilities)
            }
        }

        override fun onLost(network: Network) {
            runOnUiThread { refreshNetworkState() }
        }

        override fun onUnavailable() {
            runOnUiThread { refreshNetworkState() }
        }
    }

    override fun onSetupViews(savedInstanceState: Bundle?) {
        hasAutoLaunchedPicker =
            savedInstanceState?.getBoolean(KEY_AUTO_LAUNCHED_PICKER, false) ?: false

        connectivityManager = getSystemService(ConnectivityManager::class.java)
        wifiManager = getSystemService(WifiManager::class.java)

        statusIcon = findViewById(R.id.network_status_icon)
        statusTitle = findViewById(R.id.network_status_title)
        statusSummary = findViewById(R.id.network_status_summary)
        openWifiButton = findViewById(R.id.btn_open_wifi_settings)

        enableWifiIfAllowed()

        openWifiButton.setOnClickListener {
            launchSystemWifiPicker()
        }

        setPrimaryButton(
            textRes = R.string.action_next,
            buttonType = FooterButton.ButtonType.NEXT,
            enabled = false,
        ) {
            onNavigateNext()
        }

        setSecondaryButton(
            textRes = R.string.action_set_up_offline,
            buttonType = FooterButton.ButtonType.SKIP,
        ) {
            showOfflineConfirmationDialog()
        }

        val connected = isNetworkConnected()
        updateNetworkUi(connected)

        if (savedInstanceState == null && !hasAutoLaunchedPicker && !connected) {
            hasAutoLaunchedPicker = true
            launchSystemWifiPicker()
        }
    }

    override fun onStart() {
        super.onStart()
        registerNetworkCallback()
        refreshNetworkState()
    }

    override fun onResume() {
        super.onResume()
        refreshNetworkState()
    }

    override fun onStop() {
        unregisterNetworkCallback()
        super.onStop()
    }

    override fun onDestroy() {
        offlineDialog?.dismiss()
        offlineDialog = null
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_AUTO_LAUNCHED_PICKER, hasAutoLaunchedPicker)
    }

    @Suppress("DEPRECATION")
    private fun enableWifiIfAllowed() {
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI)) return
        val userManager = getSystemService(UserManager::class.java)
        val isOwnerOrMain = userManager == null || userManager.isSystemUser || userManager.isMainUser
        if (!isOwnerOrMain) return

        runCatching {
            val wm = wifiManager ?: return
            if (!wm.isWifiEnabled) {
                wm.setWifiEnabled(true)
            }
        }.onFailure { err ->
            Log.w(TAG, "Failed to enable Wi-Fi automatically", err)
        }
    }

    private fun registerNetworkCallback() {
        if (networkCallbackRegistered) return
        val cm = connectivityManager ?: return
        runCatching {
            cm.registerDefaultNetworkCallback(defaultNetworkCallback)
            networkCallbackRegistered = true
        }.onFailure { err ->
            Log.w(TAG, "Failed to register default network callback", err)
        }
    }

    private fun unregisterNetworkCallback() {
        if (!networkCallbackRegistered) return
        runCatching {
            connectivityManager?.unregisterNetworkCallback(defaultNetworkCallback)
        }.onFailure { err ->
            Log.w(TAG, "Failed to unregister default network callback", err)
        }
        networkCallbackRegistered = false
    }

    private fun getActiveNetworkCapabilities(): NetworkCapabilities? {
        val cm = connectivityManager ?: return null
        val activeNetwork = cm.activeNetwork ?: return null
        return cm.getNetworkCapabilities(activeNetwork)
    }

    private fun isNetworkConnected(
        caps: NetworkCapabilities? = getActiveNetworkCapabilities(),
    ): Boolean {
        return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun refreshNetworkState() {
        if (isFinishing || isDestroyed || !::statusTitle.isInitialized) return
        val caps = getActiveNetworkCapabilities()
        updateNetworkUi(isNetworkConnected(caps), caps)
    }

    private fun updateNetworkUi(
        connected: Boolean,
        caps: NetworkCapabilities? = getActiveNetworkCapabilities(),
    ) {
        if (isFinishing || isDestroyed || !::statusTitle.isInitialized) return

        if (connected) {
            val ssid = resolveConnectedWifiSsid(caps)
            statusIcon.setImageResource(R.drawable.ic_check_circle)
            statusTitle.text = if (ssid != null) {
                getString(R.string.network_status_connected_ssid, ssid)
            } else {
                getString(R.string.network_status_connected)
            }
            statusSummary.setText(R.string.network_status_connected_summary)
            setPrimaryButtonEnabled(true)
            footerBarMixin?.secondaryButton?.visibility = View.GONE
        } else {
            statusIcon.setImageResource(R.drawable.ic_wifi)
            statusTitle.setText(R.string.network_status_disconnected)
            statusSummary.setText(R.string.network_status_disconnected_summary)
            setPrimaryButtonEnabled(false)
            footerBarMixin?.secondaryButton?.visibility = View.VISIBLE
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveConnectedWifiSsid(caps: NetworkCapabilities?): String? {
        val transportWifiInfo = caps?.transportInfo as? WifiInfo
        val fromCaps = sanitizeSsid(transportWifiInfo?.ssid)
        if (fromCaps != null) {
            return fromCaps
        }

        if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
            val fallbackInfo = runCatching { wifiManager?.connectionInfo }.getOrNull()
            return sanitizeSsid(fallbackInfo?.ssid)
        }
        return null
    }

    private fun sanitizeSsid(rawSsid: String?): String? {
        if (rawSsid.isNullOrBlank()) return null
        var cleaned = rawSsid.trim()
        if (cleaned.length >= 2 && cleaned.startsWith("\"") && cleaned.endsWith("\"")) {
            cleaned = cleaned.substring(1, cleaned.length - 1).trim()
        }
        if (cleaned.isEmpty() ||
            cleaned.equals(UNKNOWN_SSID, ignoreCase = true) ||
            cleaned.equals(HEX_ZERO_SSID, ignoreCase = true)
        ) {
            return null
        }
        return cleaned
    }

    private fun launchSystemWifiPicker() {
        val primaryIntent = buildWifiPickerIntent(ACTION_NETWORK_PROVIDER_SETUP)
        val resolvedPrimary =
            packageManager.resolveActivity(primaryIntent, PackageManager.MATCH_DEFAULT_ONLY)

        val targetIntent = if (resolvedPrimary != null) {
            primaryIntent
        } else {
            buildWifiPickerIntent(ACTION_PICK_WIFI_NETWORK)
        }

        runCatching {
            wifiPickerLauncher.launch(targetIntent)
        }.onFailure { err ->
            Log.w(TAG, "Unable to launch Wi-Fi picker (${targetIntent.action})", err)
        }
    }

    private fun buildWifiPickerIntent(action: String): Intent {
        return SetupFlowManager.copySuwExtras(Intent(action), intent).apply {
            putExtra(EXTRA_WIFI_ENABLE_NEXT_ON_CONNECT, true)
            putExtra(EXTRA_PREFS_SET_BACK_TEXT, null as String?)
        }
    }

    private fun showOfflineConfirmationDialog() {
        if (isFinishing || isDestroyed) return
        offlineDialog?.dismiss()
        offlineDialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.network_offline_dialog_title)
            .setMessage(R.string.network_offline_dialog_message)
            .setPositiveButton(R.string.action_continue) { _, _ ->
                onNavigateNext()
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    companion object {
        private const val TAG = "NetworkStepActivity"
        private const val ACTION_NETWORK_PROVIDER_SETUP =
            "android.settings.NETWORK_PROVIDER_SETUP"
        private const val ACTION_PICK_WIFI_NETWORK = "android.net.wifi.PICK_WIFI_NETWORK"
        private const val EXTRA_WIFI_ENABLE_NEXT_ON_CONNECT = "wifi_enable_next_on_connect"
        private const val EXTRA_PREFS_SET_BACK_TEXT = "extra_prefs_set_back_text"
        private const val KEY_AUTO_LAUNCHED_PICKER = "has_auto_launched_picker"
        private const val UNKNOWN_SSID = "<unknown ssid>"
        private const val HEX_ZERO_SSID = "0x"
    }
}
