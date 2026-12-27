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

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.google.android.setupcompat.util.WizardManagerHelper

/**
 * Priority HOME trampoline for first-boot provisioning.
 *
 * If the device and user are already provisioned, immediately disables itself and hands off to
 * the real launcher. Otherwise locks down the status bar and launches [SetupStep.WELCOME].
 */
class SetupEntryActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (WizardManagerHelper.isDeviceProvisioned(this) &&
            WizardManagerHelper.isUserSetupComplete(this)
        ) {
            SystemProvisioningHelper.disableEntryAndLaunchHome(this)
            return
        }

        AviumSetupApp.get(this).setStatusBarDisabled(true)

        val welcomeIntent = SetupFlowManager.createSetupIntent(
            context = this,
            step = SetupStep.WELCOME,
            source = intent,
        )
        startActivity(welcomeIntent)
        finish()
    }
}
