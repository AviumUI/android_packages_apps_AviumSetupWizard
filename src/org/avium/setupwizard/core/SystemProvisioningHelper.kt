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
import android.view.WindowManagerPolicyConstants

/**
 * Executes the final Android 17 provisioning commit sequence and hands off cleanly to Home.
 */
object SystemProvisioningHelper {

    private const val TAG = "SystemProvisioning"
    private const val ACTION_SETUP_WIZARD_FINISHED =
        "com.google.android.setupwizard.SETUP_WIZARD_FINISHED"
    private const val PREFS_NAME = "avium_setup_wizard_state"
    private const val KEY_PENDING_NAV_OVERLAY = "pending_nav_overlay_pkg"
    private const val KEY_PENDING_NAV_HINT_SET = "pending_nav_hint_set"
    private const val KEY_PENDING_NAV_HINT_VISIBLE = "pending_nav_hint_visible"
    const val SETTING_NAVIGATION_BAR_HINT = "navigation_bar_hint"

    private fun setupPrefs(context: Context) =
        context.createDeviceProtectedStorageContext()
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * Persists the user's pending navigation choice to both in-memory session state and
     * Direct-Boot-safe preferences so it survives process restarts before Finish.
     */
    fun savePendingNavChoice(
        context: Context,
        overlayPkg: String,
        hintVisible: Boolean?,
    ) {
        val state = AviumSetupApp.get(context).sessionState
        state.pendingNavOverlayPkg = overlayPkg
        state.pendingNavHintVisible = hintVisible
        runCatching {
            setupPrefs(context).edit().apply {
                putString(KEY_PENDING_NAV_OVERLAY, overlayPkg)
                if (hintVisible != null) {
                    putBoolean(KEY_PENDING_NAV_HINT_SET, true)
                    putBoolean(KEY_PENDING_NAV_HINT_VISIBLE, hintVisible)
                } else {
                    putBoolean(KEY_PENDING_NAV_HINT_SET, false)
                    remove(KEY_PENDING_NAV_HINT_VISIBLE)
                }
            }.apply()
        }.onFailure { err ->
            Log.w(TAG, "Failed to persist pending navigation choice", err)
        }
    }

    fun getPendingNavOverlayPkg(context: Context): String? {
        val state = AviumSetupApp.get(context).sessionState
        state.pendingNavOverlayPkg?.let { return it }
        val persisted = runCatching {
            setupPrefs(context).getString(KEY_PENDING_NAV_OVERLAY, null)
        }.getOrNull()
        if (persisted != null) {
            state.pendingNavOverlayPkg = persisted
        }
        return persisted
    }

    fun getPendingNavHintVisible(context: Context): Boolean? {
        val state = AviumSetupApp.get(context).sessionState
        state.pendingNavHintVisible?.let { return it }
        val persisted = runCatching {
            val prefs = setupPrefs(context)
            if (prefs.getBoolean(KEY_PENDING_NAV_HINT_SET, false)) {
                prefs.getBoolean(KEY_PENDING_NAV_HINT_VISIBLE, true)
            } else {
                null
            }
        }.getOrNull()
        if (persisted != null) {
            state.pendingNavHintVisible = persisted
        }
        return persisted
    }

    private fun clearPendingNavChoice(context: Context) {
        val state = AviumSetupApp.get(context).sessionState
        state.pendingNavOverlayPkg = null
        state.pendingNavHintVisible = null
        runCatching {
            setupPrefs(context).edit()
                .remove(KEY_PENDING_NAV_OVERLAY)
                .remove(KEY_PENDING_NAV_HINT_SET)
                .remove(KEY_PENDING_NAV_HINT_VISIBLE)
                .apply()
        }.onFailure { err ->
            Log.w(TAG, "Failed to clear persisted pending navigation choice", err)
        }
    }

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
        val resolver = activity.contentResolver

        // 1. Apply deferred navigation overlay and hint visibility
        val pendingNavOverlayPkg = getPendingNavOverlayPkg(activity)
        val pendingNavHintVisible = getPendingNavHintVisible(activity)
        pendingNavOverlayPkg?.let { overlayPkg ->
            val applied = applyNavigationOverlay(overlayPkg, activity.userId)
            if (applied) {
                navModeForOverlay(overlayPkg)?.let { navMode ->
                    runCatching {
                        Settings.Secure.putString(
                            resolver,
                            Settings.Secure.NAVIGATION_MODE,
                            navMode.toString(),
                        )
                    }.onFailure { err ->
                        Log.w(TAG, "Failed to sync ${Settings.Secure.NAVIGATION_MODE}=$navMode", err)
                    }
                }
            }
        }
        pendingNavHintVisible?.let { hintVisible ->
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
        clearPendingNavChoice(activity)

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
     * Enables [packageName] exclusively within its overlay category for [userId].
     *
     * Uses the concrete calling user ID (default [UserHandle.myUserId]) rather than
     * [UserHandle.USER_CURRENT] (-2), because OverlayManagerService.handleIncomingUser enforces
     * INTERACT_ACROSS_USERS_FULL whenever userId != callingUserId.
     */
    fun applyNavigationOverlay(
        packageName: String,
        userId: Int = UserHandle.myUserId(),
    ): Boolean {
        val targetUserId = if (userId >= 0) userId else UserHandle.myUserId()
        return runCatching {
            val service = ServiceManager.getService(Context.OVERLAY_SERVICE)
            val overlayManager = IOverlayManager.Stub.asInterface(service)
            if (overlayManager == null) {
                Log.w(TAG, "IOverlayManager service unavailable for $packageName")
                false
            } else {
                val applied = overlayManager.setEnabledExclusiveInCategory(
                    packageName,
                    targetUserId,
                )
                if (applied) {
                    Log.i(TAG, "Enabled navigation overlay $packageName for user=$targetUserId")
                } else {
                    Log.w(
                        TAG,
                        "setEnabledExclusiveInCategory returned false for $packageName (user=$targetUserId)",
                    )
                }
                applied
            }
        }.onFailure { err ->
            Log.e(TAG, "Failed to enable navigation overlay $packageName for user=$targetUserId", err)
        }.getOrDefault(false)
    }

    private fun navModeForOverlay(packageName: String): Int? = when (packageName) {
        SetupStep.NAV_OVERLAY_GESTURAL -> WindowManagerPolicyConstants.NAV_BAR_MODE_GESTURAL
        SetupStep.NAV_OVERLAY_TWO_BUTTON -> WindowManagerPolicyConstants.NAV_BAR_MODE_2BUTTON
        SetupStep.NAV_OVERLAY_THREE_BUTTON -> WindowManagerPolicyConstants.NAV_BAR_MODE_3BUTTON
        else -> null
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
