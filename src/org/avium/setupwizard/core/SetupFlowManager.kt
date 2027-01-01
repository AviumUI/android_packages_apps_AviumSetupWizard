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
import android.content.pm.PackageManager
import android.graphics.Color
import com.google.android.material.color.MaterialColors
import com.google.android.setupcompat.util.WizardManagerHelper
import com.google.android.setupdesign.util.ThemeHelper
import org.avium.setupwizard.R

/**
 * Central navigation coordinator for AviumSetupWizard.
 * Handles Glif Expressive intent extras, step-to-step progression, and animated transitions.
 */
object SetupFlowManager {

    const val EXTRA_STEP_NAME = "org.avium.setupwizard.EXTRA_STEP_NAME"
    const val EXTRA_BOOT_HANDOFF = "org.avium.setupwizard.EXTRA_BOOT_HANDOFF"

    private val RESTORE_CANDIDATE_ACTIONS = listOf(
        "com.stevesoltys.seedvault.RESTORE_BACKUP",
        "android.intent.action.RESTORE",
    )

    /**
     * Populates standard Setup Wizard / Glif Expressive extras onto [intent].
     */
    fun copySuwExtras(intent: Intent, source: Intent? = null): Intent {
        if (source != null) {
            WizardManagerHelper.copyWizardManagerExtras(source, intent)
        }
        intent.putExtra(WizardManagerHelper.EXTRA_IS_FIRST_RUN, true)
        intent.putExtra(WizardManagerHelper.EXTRA_IS_SETUP_FLOW, true)
        intent.putExtra(WizardManagerHelper.EXTRA_THEME, ThemeHelper.THEME_GLIF_EXPRESSIVE)
        intent.putExtra(WizardManagerHelper.EXTRA_USE_IMMERSIVE_MODE, true)
        return intent
    }

    /**
     * Creates a setup-flow [Intent] targeting [activityClass].
     */
    fun createSetupIntent(
        context: Context,
        activityClass: Class<out Activity>,
        source: Intent? = null,
    ): Intent {
        val intent = Intent(context, activityClass)
        return copySuwExtras(intent, source)
    }

    /**
     * Creates a setup-flow [Intent] targeting a [SetupStep].
     */
    fun createSetupIntent(
        context: Context,
        step: SetupStep,
        source: Intent? = null,
    ): Intent {
        val intent = Intent().apply {
            component = step.componentName(context)
            putExtra(EXTRA_STEP_NAME, step.name)
        }
        return copySuwExtras(intent, source)
    }

    /**
     * Creates a setup-flow [Intent] targeting a helper sub-activity (e.g. LocalePickerActivity).
     */
    fun createSubActivityIntent(
        context: Context,
        activityClassName: String,
        source: Intent? = null,
    ): Intent {
        val intent = Intent().apply {
            component = ComponentName(context.packageName, activityClassName)
        }
        return copySuwExtras(intent, source)
    }

    /**
     * Returns the next required [SetupStep] after [current], or null if [current] is the last step.
     */
    fun nextStepAfter(context: Context, current: SetupStep): SetupStep? {
        val steps = SetupStep.entries
        val startIndex = current.ordinal + 1
        for (i in startIndex until steps.size) {
            val candidate = steps[i]
            if (candidate.isStepRequired(context)) {
                return candidate
            }
        }
        return null
    }

    /**
     * Returns the previous required [SetupStep] before [current], or null if [current] is the first.
     */
    fun prevStepBefore(context: Context, current: SetupStep): SetupStep? {
        val steps = SetupStep.entries
        for (i in (current.ordinal - 1) downTo 0) {
            val candidate = steps[i]
            if (candidate.isStepRequired(context)) {
                return candidate
            }
        }
        return null
    }

    /**
     * Advances from [current] to the next applicable step, or completes provisioning if at the end.
     */
    fun goNext(activity: Activity, current: SetupStep) {
        AviumSetupApp.get(activity).sessionState.completedSteps.add(current)
        val next = nextStepAfter(activity, current)
        if (next != null) {
            val nextIntent = createSetupIntent(activity, next, activity.intent)
            activity.startActivity(nextIntent)
            applyForwardTransition(activity)
        } else {
            SystemProvisioningHelper.completeSetupAndLaunchHome(activity)
        }
    }

    /**
     * Navigates backward to the previous activity on the back stack with an expressive reverse slide.
     */
    fun goBack(activity: Activity) {
        activity.finish()
        applyBackwardTransition(activity)
    }

    fun applyForwardTransition(activity: Activity) {
        val backdropColor = MaterialColors.getColor(activity, R.attr.suwBg, Color.TRANSPARENT)
        activity.overrideActivityTransition(
            Activity.OVERRIDE_TRANSITION_OPEN,
            R.anim.suw_slide_next_in,
            R.anim.suw_slide_next_out,
            backdropColor,
        )
    }

    fun applyBackwardTransition(activity: Activity) {
        val backdropColor = MaterialColors.getColor(activity, R.attr.suwBg, Color.TRANSPARENT)
        activity.overrideActivityTransition(
            Activity.OVERRIDE_TRANSITION_CLOSE,
            R.anim.suw_slide_back_in,
            R.anim.suw_slide_back_out,
            backdropColor,
        )
    }

    /**
     * Resolves an available backup-restore activity (e.g., Seedvault) if present on this build.
     */
    fun findRestoreIntent(context: Context): Intent? {
        val pm = context.packageManager
        for (action in RESTORE_CANDIDATE_ACTIONS) {
            val candidate = Intent(action)
            copySuwExtras(candidate)
            val resolved = pm.resolveActivity(candidate, PackageManager.MATCH_DEFAULT_ONLY)
            if (resolved?.activityInfo != null &&
                resolved.activityInfo.packageName != context.packageName
            ) {
                return candidate
            }
        }
        return null
    }
}
