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

package org.avium.setupwizard.core

import android.app.Activity
import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.SystemProperties
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager

/**
 * Ordered steps of AviumSetupWizard. Each step knows its Activity class name and
 * whether it is applicable on the current device hardware/runtime state.
 */
enum class SetupStep(val activityClassName: String) {
    WELCOME("org.avium.setupwizard.steps.WelcomeActivity"),
    SIM("org.avium.setupwizard.steps.SimCheckActivity"),
    NETWORK("org.avium.setupwizard.steps.NetworkStepActivity"),
    DATE_TIME("org.avium.setupwizard.steps.DateTimeActivity"),
    RESTORE("org.avium.setupwizard.steps.RestoreStepActivity"),
    LOCATION("org.avium.setupwizard.steps.LocationPrivacyActivity"),
    BIOMETRICS_LOCK("org.avium.setupwizard.steps.BiometricsLockActivity"),
    APPEARANCE("org.avium.setupwizard.steps.AppearanceActivity"),
    NAVIGATION("org.avium.setupwizard.steps.NavigationActivity"),
    AVIUM_FEATURES("org.avium.setupwizard.steps.AviumFeaturesActivity"),
    FINISH("org.avium.setupwizard.steps.FinishActivity");

    /**
     * Resolves the step's [Activity] class dynamically so core infrastructure remains
     * cleanly decoupled from step implementations.
     */
    val activityClass: Class<out Activity>
        get() = Class.forName(activityClassName).asSubclass(Activity::class.java)

    fun componentName(context: Context): ComponentName =
        ComponentName(context.packageName, activityClassName)

    /**
     * Returns true if this step should be shown to the user on the current device.
     */
    fun isStepRequired(context: Context): Boolean = when (this) {
        WELCOME -> true
        SIM -> isSimCheckRequired(context)
        NETWORK -> isNetworkStepRequired(context)
        DATE_TIME -> true
        RESTORE -> SetupFlowManager.findRestoreIntent(context) != null
        LOCATION -> true
        BIOMETRICS_LOCK -> isBiometricsOrLockSupported(context)
        APPEARANCE -> true
        NAVIGATION -> isNavigationChoiceSupported(context)
        AVIUM_FEATURES -> true
        FINISH -> true
    }

    companion object {
        const val LOCALE_PICKER_ACTIVITY_CLASS =
            "org.avium.setupwizard.steps.LocalePickerActivity"

        const val NAV_OVERLAY_GESTURAL =
            "com.android.internal.systemui.navbar.gestural"
        const val NAV_OVERLAY_THREE_BUTTON =
            "com.android.internal.systemui.navbar.threebutton"
        const val NAV_OVERLAY_TWO_BUTTON =
            "com.android.internal.systemui.navbar.twobutton"

        fun fromActivityClass(clazz: Class<out Activity>): SetupStep? =
            entries.firstOrNull { it.activityClassName == clazz.name }

        /**
         * Returns true only if this device actually has cellular/SIM hardware.
         *
         * Guards against Wi-Fi-only tablets (such as devices sharing a cellular SoC tree that
         * still declare FEATURE_TELEPHONY) by checking ro.radio.noril, ro.carrier=wifi-only,
         * ro.telephony.sim_slots.count, telephony subscription sub-features, voice/SMS/data
         * capability, active/supported modem count, and reported UICC slots.
         */
        fun hasSimHardware(context: Context): Boolean {
            val noRil = SystemProperties.get("ro.radio.noril", "").trim()
            if (noRil.equals("true", ignoreCase = true) ||
                noRil.equals("yes", ignoreCase = true) ||
                noRil.equals("y", ignoreCase = true) ||
                noRil == "1"
            ) {
                return false
            }
            if (SystemProperties.get("ro.carrier", "").trim()
                    .equals("wifi-only", ignoreCase = true)
            ) {
                return false
            }
            if (SystemProperties.getInt("ro.telephony.sim_slots.count", -1) == 0) {
                return false
            }

            val pm = context.packageManager
            if (!pm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) {
                return false
            }

            val vendorApiLevel = SystemProperties.getInt(
                "ro.vendor.api_level",
                Build.VERSION.DEVICE_INITIAL_SDK_INT,
            )
            val hasSubscriptionFeature =
                pm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION)
            if (vendorApiLevel >= Build.VENDOR_API_2024_Q2 && !hasSubscriptionFeature) {
                return false
            }
            val hasAnySimRadioFeature = hasSubscriptionFeature ||
                pm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_GSM) ||
                pm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_CDMA) ||
                pm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_EUICC)
            if (!hasAnySimRadioFeature) {
                return false
            }

            val tm = context.getSystemService(TelephonyManager::class.java) ?: return false
            val hasAnyCapability = runCatching {
                tm.isDeviceVoiceCapable || tm.isDeviceSmsCapable || tm.isDataCapable
            }.getOrDefault(false)
            if (!hasAnyCapability) {
                return false
            }

            val activeModemCount = runCatching { tm.activeModemCount }.getOrDefault(0)
            val supportedModemCount = runCatching { tm.supportedModemCount }.getOrDefault(0)
            if (activeModemCount <= 0 || supportedModemCount <= 0) {
                return false
            }

            val uiccSlots = runCatching { tm.uiccSlotsInfo }.getOrNull()
            if (uiccSlots != null && uiccSlots.isEmpty()) {
                return false
            }

            return true
        }

        /**
         * Returns true if the device supports cellular voice calling (e.g. for Emergency Dialer).
         */
        fun isVoiceCapable(context: Context): Boolean {
            if (!hasSimHardware(context)) return false
            val tm = context.getSystemService(TelephonyManager::class.java) ?: return false
            return runCatching { tm.isDeviceVoiceCapable }.getOrDefault(false)
        }

        /**
         * Show the SIM check step only on SIM-capable devices where no SIM is currently
         * ready or subscribed (so users can insert a SIM card or tap Skip).
         */
        private fun isSimCheckRequired(context: Context): Boolean {
            if (!hasSimHardware(context)) {
                return false
            }
            val tm = context.getSystemService(TelephonyManager::class.java) ?: return false
            val sm = context.getSystemService(SubscriptionManager::class.java)
            val activeSubs = runCatching { sm?.activeSubscriptionInfoList }.getOrNull()
            if (!activeSubs.isNullOrEmpty()) {
                return false
            }
            val slotCount = runCatching { tm.activeModemCount }.getOrDefault(0)
            if (slotCount <= 0) {
                return false
            }
            for (slot in 0 until slotCount) {
                val state = runCatching { tm.getSimState(slot) }
                    .getOrDefault(TelephonyManager.SIM_STATE_UNKNOWN)
                if (state == TelephonyManager.SIM_STATE_READY ||
                    state == TelephonyManager.SIM_STATE_PIN_REQUIRED ||
                    state == TelephonyManager.SIM_STATE_PUK_REQUIRED ||
                    state == TelephonyManager.SIM_STATE_NETWORK_LOCKED
                ) {
                    return false
                }
            }
            return true
        }

        /**
         * Show Network step if device has Wi-Fi or Telephony and does not already have
         * an active Ethernet internet connection.
         */
        private fun isNetworkStepRequired(context: Context): Boolean {
            val pm = context.packageManager
            val hasWifi = pm.hasSystemFeature(PackageManager.FEATURE_WIFI)
            val hasTelephony = hasSimHardware(context)
            if (!hasWifi && !hasTelephony) {
                return false
            }
            val cm = context.getSystemService(ConnectivityManager::class.java)
            if (cm != null) {
                val activeNetwork = cm.activeNetwork
                val caps = cm.getNetworkCapabilities(activeNetwork)
                if (caps != null &&
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                ) {
                    return false
                }
            }
            return true
        }

        private fun isBiometricsOrLockSupported(context: Context): Boolean {
            val pm = context.packageManager
            if (pm.hasSystemFeature(PackageManager.FEATURE_SECURE_LOCK_SCREEN)) {
                return true
            }
            return context.getSystemService(KeyguardManager::class.java) != null
        }

        private fun isNavigationChoiceSupported(context: Context): Boolean {
            return SystemProvisioningHelper.isOverlayPackageInstalled(
                context,
                NAV_OVERLAY_GESTURAL,
            ) || SystemProvisioningHelper.isOverlayPackageInstalled(
                context,
                NAV_OVERLAY_THREE_BUTTON,
            )
        }
    }
}
