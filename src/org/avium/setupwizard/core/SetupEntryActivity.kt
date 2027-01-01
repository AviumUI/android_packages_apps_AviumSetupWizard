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
import android.graphics.Color
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import com.google.android.setupcompat.util.WizardManagerHelper

/**
 * Priority HOME trampoline for first-boot provisioning.
 *
 * Uses a pure-black, animation-free window so the final frame of the Avium bootanimation
 * hands off seamlessly into [WelcomeActivity] without any white flash or transition jump.
 */
class SetupEntryActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        if (WizardManagerHelper.isDeviceProvisioned(this) &&
            WizardManagerHelper.isUserSetupComplete(this)
        ) {
            SystemProvisioningHelper.disableEntryAndLaunchHome(this)
            return
        }

        val app = AviumSetupApp.get(this)
        app.setStatusBarDisabled(true)

        val welcomeIntent = SetupFlowManager.createSetupIntent(
            context = this,
            step = SetupStep.WELCOME,
            source = intent,
        ).apply {
            putExtra(SetupFlowManager.EXTRA_BOOT_HANDOFF, !app.sessionState.bootHandoffPlayed)
        }
        startActivity(welcomeIntent)
        overrideActivityTransition(Activity.OVERRIDE_TRANSITION_OPEN, 0, 0, Color.BLACK)
        finish()
        overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE, 0, 0, Color.BLACK)
    }
}
