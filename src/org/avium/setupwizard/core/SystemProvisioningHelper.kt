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
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.om.IOverlayManager
import android.content.pm.PackageManager
import android.os.ServiceManager
import android.os.UserHandle
import android.os.UserManager
import android.provider.Settings
import android.util.Log

/**
 * Executes the final Android 17 provisioning commit sequence and hands off cleanly to Home.
 */
object SystemProvisioningHelper {

    private const val TAG = "SystemProvisioning"
    private const val ACTION_SETUP_WIZARD_FINISHED =
        "com.google.android.setupwizard.SETUP_WIZARD_FINISHED"
    const val SETTING_NAVIGATION_BAR_HINT = "navigation_bar_hint"

    /**
     * Completes device provisioning in the verified order:
     * 1. Apply deferred navigation bar overlay & gesture pill hint setting
     * 2. Commit DEVICE_PROVISIONED, USER_SETUP_COMPLETE (and TV_USER_SETUP_COMPLETE if Leanback)
     * 3. Restore StatusBarManager.DISABLE_NONE
     * 4. Disable SetupEntryActivity component
     * 5. Send SETUP_WIZARD_FINISHED broadcast
     * 6. Launch Home and finishAffinity()
     */
    fun completeSetupAndLaunchHome(activity: Activity) {
        val app = AviumSetupApp.get(activity)
        val state = app.sessionState
        val resolver = activity.contentResolver

        // 1. Apply deferred navigation overlay and hint visibility
        state.pendingNavOverlayPkg?.let { overlayPkg ->
            applyNavigationOverlay(overlayPkg)
        }
        state.pendingNavHintVisible?.let { hintVisible ->
            runCatching {
                Settings.Secure.putInt(
                    resolver,
                    SETTING_NAVIGATION_BAR_HINT,
                    if (hintVisible) 1 else 0,
                )
            }.onFailure { err ->
                Log.w(TAG, "Failed to persist $SETTING_NAVIGATION_BAR_HINT=$hintVisible", err)
            }
        }

        // 2. Commit provisioning flags
        val userManager = activity.getSystemService(UserManager::class.java)
        val isPrimaryOrMainUser =
            userManager == null || userManager.isSystemUser || userManager.isMainUser
        if (isPrimaryOrMainUser) {
            runCatching {
                Settings.Global.putInt(resolver, Settings.Global.DEVICE_PROVISIONED, 1)
            }.onFailure { err ->
                Log.e(TAG, "Failed to set DEVICE_PROVISIONED", err)
            }
        }

        runCatching {
            Settings.Secure.putInt(resolver, Settings.Secure.USER_SETUP_COMPLETE, 1)
        }.onFailure { err ->
            Log.e(TAG, "Failed to set USER_SETUP_COMPLETE", err)
        }

        if (activity.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)) {
            runCatching {
                Settings.Secure.putInt(resolver, Settings.Secure.TV_USER_SETUP_COMPLETE, 1)
            }.onFailure { err ->
                Log.w(TAG, "Failed to set TV_USER_SETUP_COMPLETE", err)
            }
        }

        // 3. Restore status bar
        app.setStatusBarDisabled(false)

        // 4. Disable SetupEntryActivity so Home resolves to the real launcher
        disableSetupEntryComponent(activity)

        // 5. Notify listeners that Setup Wizard finished
        runCatching {
            activity.sendBroadcast(Intent(ACTION_SETUP_WIZARD_FINISHED))
        }.onFailure { err ->
            Log.w(TAG, "Failed to send $ACTION_SETUP_WIZARD_FINISHED broadcast", err)
        }

        // 6. Launch Home and finish all wizard tasks
        launchHome(activity)
        activity.finishAffinity()
    }

    /**
     * Fast exit path when provisioning is already complete.
     */
    fun disableEntryAndLaunchHome(activity: Activity) {
        AviumSetupApp.get(activity).setStatusBarDisabled(false)
        disableSetupEntryComponent(activity)
        launchHome(activity)
        activity.finishAffinity()
    }

    /**
     * Enables [packageName] exclusively within its overlay category for the current user.
     */
    fun applyNavigationOverlay(packageName: String): Boolean {
        return runCatching {
            val service = ServiceManager.getService(Context.OVERLAY_SERVICE)
            val overlayManager = IOverlayManager.Stub.asInterface(service)
            if (overlayManager == null) {
                Log.w(TAG, "IOverlayManager service unavailable for $packageName")
                false
            } else {
                overlayManager.setEnabledExclusiveInCategory(packageName, UserHandle.USER_CURRENT)
            }
        }.onFailure { err ->
            Log.w(TAG, "Failed to enable navigation overlay $packageName", err)
        }.getOrDefault(false)
    }

    /**
     * Checks whether an overlay package (such as gestural or 3-button navbar) is installed.
     */
    fun isOverlayPackageInstalled(context: Context, packageName: String): Boolean {
        val pmFound = runCatching {
            context.packageManager.getPackageInfo(
                packageName,
                PackageManager.PackageInfoFlags.of(0),
            )
            true
        }.getOrDefault(false)
        if (pmFound) return true
        return runCatching {
            val om = IOverlayManager.Stub.asInterface(
                ServiceManager.getService(Context.OVERLAY_SERVICE),
            )
            om?.getOverlayInfo(packageName, UserHandle.myUserId()) != null
        }.getOrDefault(false)
    }

    private fun disableSetupEntryComponent(context: Context) {
        runCatching {
            val component = ComponentName(context, SetupEntryActivity::class.java)
            context.packageManager.setComponentEnabledSetting(
                component,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
        }.onFailure { err ->
            Log.e(TAG, "Failed to disable SetupEntryActivity", err)
        }
    }

    private fun launchHome(activity: Activity) {
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        runCatching {
            activity.startActivity(homeIntent)
        }.onFailure { err ->
            Log.e(TAG, "Failed to launch HOME activity", err)
        }
    }
}
