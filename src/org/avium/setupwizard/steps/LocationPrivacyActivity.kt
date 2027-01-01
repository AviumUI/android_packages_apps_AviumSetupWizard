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

import android.location.LocationManager
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.util.Log
import com.google.android.material.card.MaterialCardView
import com.google.android.material.materialswitch.MaterialSwitch
import org.avium.setupwizard.R
import org.avium.setupwizard.core.BaseSetupActivity
import org.avium.setupwizard.core.SetupStep

/**
 * Step 6: Configures system location services and Wi-Fi / Bluetooth background scanning.
 */
class LocationPrivacyActivity : BaseSetupActivity() {

    override val currentStep: SetupStep = SetupStep.LOCATION
    override val layoutResId: Int = R.layout.activity_location_privacy

    private lateinit var cardLocation: MaterialCardView
    private lateinit var switchLocation: MaterialSwitch
    private lateinit var cardScanning: MaterialCardView
    private lateinit var switchScanning: MaterialSwitch

    private var locationManager: LocationManager? = null

    override fun onSetupViews(savedInstanceState: Bundle?) {
        locationManager = getSystemService(LocationManager::class.java)

        cardLocation = findViewById(R.id.card_location)
        switchLocation = findViewById(R.id.switch_location)
        cardScanning = findViewById(R.id.card_scanning)
        switchScanning = findViewById(R.id.switch_scanning)

        val initialLocationEnabled = savedInstanceState?.getBoolean(
            KEY_LOCATION_ENABLED,
            readInitialLocationEnabled(),
        ) ?: readInitialLocationEnabled()
        val initialScanningEnabled = savedInstanceState?.getBoolean(
            KEY_SCANNING_ENABLED,
            readInitialScanningEnabled(initialLocationEnabled),
        ) ?: readInitialScanningEnabled(initialLocationEnabled)

        switchLocation.isChecked = initialLocationEnabled
        switchScanning.isChecked = initialScanningEnabled
        updateScanningAvailability(initialLocationEnabled)

        cardLocation.setOnClickListener { switchLocation.toggle() }
        switchLocation.setOnCheckedChangeListener { _, isChecked ->
            updateScanningAvailability(isChecked)
        }

        cardScanning.setOnClickListener {
            if (switchScanning.isEnabled) {
                switchScanning.toggle()
            }
        }

        setPrimaryButton(R.string.action_next) { onNavigateNext() }
        clearSecondaryButton()
    }

    override fun onNavigateNext() {
        applyLocationAndScanningSettings()
        super.onNavigateNext()
    }

    private fun readInitialLocationEnabled(): Boolean {
        val manager = locationManager ?: return true
        return runCatching {
            manager.isLocationEnabledForUser(Process.myUserHandle())
        }.getOrElse { err ->
            Log.w(TAG, "Falling back to isLocationEnabled()", err)
            manager.isLocationEnabled
        }
    }

    @Suppress("DEPRECATION")
    private fun readInitialScanningEnabled(locationEnabled: Boolean): Boolean {
        val wifiScanRaw = Settings.Global.getInt(
            contentResolver,
            Settings.Global.WIFI_SCAN_ALWAYS_AVAILABLE,
            UNSET_VALUE,
        )
        val bleScanRaw = Settings.Global.getInt(
            contentResolver,
            Settings.Global.BLE_SCAN_ALWAYS_AVAILABLE,
            UNSET_VALUE,
        )
        val scanningActive = if (wifiScanRaw == UNSET_VALUE && bleScanRaw == UNSET_VALUE) {
            true
        } else {
            wifiScanRaw == 1 || bleScanRaw == 1
        }
        return locationEnabled && scanningActive
    }

    private fun updateScanningAvailability(locationEnabled: Boolean) {
        if (!locationEnabled) {
            switchScanning.isChecked = false
        }
        switchScanning.isEnabled = locationEnabled
        cardScanning.isEnabled = locationEnabled
        cardScanning.isClickable = locationEnabled
        cardScanning.alpha = if (locationEnabled) 1.0f else DISABLED_CARD_ALPHA
    }

    @Suppress("DEPRECATION")
    private fun applyLocationAndScanningSettings() {
        val locationEnabled = switchLocation.isChecked
        val scanVal = if (locationEnabled && switchScanning.isChecked) 1 else 0

        runCatching {
            locationManager?.setLocationEnabledForUser(locationEnabled, Process.myUserHandle())
        }.onFailure { err ->
            Log.w(TAG, "Failed to set location enabled=$locationEnabled", err)
        }

        runCatching {
            Settings.Global.putInt(
                contentResolver,
                Settings.Global.WIFI_SCAN_ALWAYS_AVAILABLE,
                scanVal,
            )
        }.onFailure { err ->
            Log.w(TAG, "Failed to persist WIFI_SCAN_ALWAYS_AVAILABLE=$scanVal", err)
        }

        runCatching {
            Settings.Global.putInt(
                contentResolver,
                Settings.Global.BLE_SCAN_ALWAYS_AVAILABLE,
                scanVal,
            )
        }.onFailure { err ->
            Log.w(TAG, "Failed to persist BLE_SCAN_ALWAYS_AVAILABLE=$scanVal", err)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (::switchLocation.isInitialized) {
            outState.putBoolean(KEY_LOCATION_ENABLED, switchLocation.isChecked)
        }
        if (::switchScanning.isInitialized) {
            outState.putBoolean(KEY_SCANNING_ENABLED, switchScanning.isChecked)
        }
    }

    companion object {
        private const val TAG = "LocationPrivacyStep"
        private const val KEY_LOCATION_ENABLED = "location_enabled"
        private const val KEY_SCANNING_ENABLED = "scanning_enabled"
        private const val UNSET_VALUE = -1
        private const val DISABLED_CARD_ALPHA = 0.5f
    }
}
