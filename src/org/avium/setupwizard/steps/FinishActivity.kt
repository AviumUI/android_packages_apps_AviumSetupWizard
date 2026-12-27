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

import android.os.Bundle
import com.google.android.setupcompat.template.FooterButton
import org.avium.setupwizard.R
import org.avium.setupwizard.core.BaseSetupActivity
import org.avium.setupwizard.core.SetupStep
import org.avium.setupwizard.core.SystemProvisioningHelper

/**
 * Step 10: Final completion screen that commits system provisioning and launches Home.
 */
class FinishActivity : BaseSetupActivity() {

    override val currentStep: SetupStep = SetupStep.FINISH
    override val layoutResId: Int = R.layout.activity_finish

    private var isCompleting: Boolean = false

    override fun showBackButton(): Boolean = false

    override fun allowSystemBack(): Boolean = false

    override fun onSetupViews(savedInstanceState: Bundle?) {
        setPrimaryButton(R.string.action_start, FooterButton.ButtonType.DONE) {
            completeSetup()
        }
        clearSecondaryButton()
    }

    private fun completeSetup() {
        if (isCompleting) return
        isCompleting = true
        setPrimaryButtonEnabled(false)
        SystemProvisioningHelper.completeSetupAndLaunchHome(this)
    }
}
