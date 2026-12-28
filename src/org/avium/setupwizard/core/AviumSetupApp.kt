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

import android.app.Application
import android.app.StatusBarManager
import android.content.Context
import android.util.Log
import androidx.appcompat.app.AppCompatDelegate

/**
 * In-memory session state retained across Setup Wizard steps until provisioning completes.
 */
data class SetupSessionState(
    var pendingNavOverlayPkg: String? = null,
    var pendingNavHintVisible: Boolean? = null,
    var selectedThemeMode: Int = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
    var pureBlackEnabled: Boolean = false,
    val completedSteps: MutableSet<SetupStep> = linkedSetOf(),
    var statusBarLocked: Boolean = false,
    var bootHandoffPlayed: Boolean = false,
)

/**
 * Application entry point for AviumSetupWizard.
 * Manages transient setup session state and status bar lockdown during first-run provisioning.
 */
class AviumSetupApp : Application() {

    val sessionState: SetupSessionState = SetupSessionState()

    override fun onCreate() {
        super.onCreate()
        instance = this
    }

    /**
     * Disables or restores status bar expansion, notifications, recents, home, and search
     * while the device is going through initial setup.
     */
    fun setStatusBarDisabled(disabled: Boolean) {
        val statusBarManager = getSystemService(StatusBarManager::class.java)
        if (statusBarManager == null) {
            Log.w(TAG, "StatusBarManager unavailable; skipping status bar lockdown=$disabled")
            return
        }
        val flags = if (disabled) {
            StatusBarManager.DISABLE_EXPAND or
                StatusBarManager.DISABLE_NOTIFICATION_ICONS or
                StatusBarManager.DISABLE_NOTIFICATION_ALERTS or
                StatusBarManager.DISABLE_NOTIFICATION_TICKER or
                StatusBarManager.DISABLE_RECENT or
                StatusBarManager.DISABLE_HOME or
                StatusBarManager.DISABLE_SEARCH
        } else {
            StatusBarManager.DISABLE_NONE
        }
        runCatching {
            statusBarManager.disable(flags)
            sessionState.statusBarLocked = disabled
        }.onFailure { err ->
            Log.w(TAG, "Failed to update status bar disable flags (disabled=$disabled)", err)
        }
    }

    companion object {
        private const val TAG = "AviumSetupApp"

        @Volatile
        var instance: AviumSetupApp? = null
            private set

        fun get(context: Context): AviumSetupApp =
            context.applicationContext as AviumSetupApp
    }
}
