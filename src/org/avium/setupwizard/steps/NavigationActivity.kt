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
import android.provider.Settings
import android.view.View
import android.view.WindowManagerPolicyConstants
import android.widget.RadioButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.google.android.material.materialswitch.MaterialSwitch
import org.avium.setupwizard.R
import org.avium.setupwizard.core.BaseSetupActivity
import org.avium.setupwizard.core.SetupStep
import org.avium.setupwizard.core.SystemProvisioningHelper

/**
 * Step 9: Lets the user choose Gesture or 3-button navigation and gesture bar pill visibility.
 * Selections are queued in [sessionState] and committed at Finish so navigation chrome remains
 * stable throughout the wizard.
 */
class NavigationActivity : BaseSetupActivity() {

    override val currentStep: SetupStep = SetupStep.NAVIGATION
    override val layoutResId: Int = R.layout.activity_navigation

    private lateinit var cardNavGesture: MaterialCardView
    private lateinit var radioNavGesture: RadioButton
    private lateinit var cardNavThreeButton: MaterialCardView
    private lateinit var radioNavThreeButton: RadioButton
    private lateinit var cardNavHint: MaterialCardView
    private lateinit var switchNavHint: MaterialSwitch

    private var hasGestureOverlay: Boolean = false
    private var hasThreeButtonOverlay: Boolean = false
    private var isGestureSelected: Boolean = true

    override fun onSetupViews(savedInstanceState: Bundle?) {
        hasGestureOverlay = SystemProvisioningHelper.isOverlayPackageInstalled(
            this,
            SetupStep.NAV_OVERLAY_GESTURAL,
        )
        hasThreeButtonOverlay = SystemProvisioningHelper.isOverlayPackageInstalled(
            this,
            SetupStep.NAV_OVERLAY_THREE_BUTTON,
        )

        if (!hasGestureOverlay && !hasThreeButtonOverlay) {
            onNavigateNext()
            finish()
            return
        }

        cardNavGesture = findViewById(R.id.card_nav_gesture)
        radioNavGesture = findViewById(R.id.radio_nav_gesture)
        cardNavThreeButton = findViewById(R.id.card_nav_three_button)
        radioNavThreeButton = findViewById(R.id.radio_nav_three_button)
        cardNavHint = findViewById(R.id.card_nav_hint)
        switchNavHint = findViewById(R.id.switch_nav_hint)

        cardNavGesture.checkedIcon = null
        cardNavThreeButton.checkedIcon = null

        cardNavGesture.visibility = if (hasGestureOverlay) View.VISIBLE else View.GONE
        cardNavThreeButton.visibility = if (hasThreeButtonOverlay) View.VISIBLE else View.GONE

        // Switch checked = show navigation bar pill (matches navigation_hint_title/summary).
        val initialHintVisible = sessionState.pendingNavHintVisible
            ?: (Settings.Secure.getInt(
                contentResolver,
                SystemProvisioningHelper.SETTING_NAVIGATION_BAR_HINT,
                1,
            ) == 1)
        switchNavHint.isChecked = initialHintVisible

        isGestureSelected = resolveInitialGestureChoice()
        updateSelectionUi()
        persistPendingChoice()

        cardNavGesture.setOnClickListener {
            if (hasGestureOverlay && !isGestureSelected) {
                isGestureSelected = true
                updateSelectionUi()
                persistPendingChoice()
            }
        }

        cardNavThreeButton.setOnClickListener {
            if (hasThreeButtonOverlay && isGestureSelected) {
                isGestureSelected = false
                updateSelectionUi()
                persistPendingChoice()
            }
        }

        cardNavHint.setOnClickListener { switchNavHint.toggle() }
        switchNavHint.setOnCheckedChangeListener { _, _ ->
            persistPendingChoice()
        }

        setPrimaryButton(R.string.action_next) { onNavigateNext() }
        clearSecondaryButton()
    }

    override fun onNavigateNext() {
        if (hasGestureOverlay || hasThreeButtonOverlay) {
            persistPendingChoice()
        }
        super.onNavigateNext()
    }

    private fun resolveInitialGestureChoice(): Boolean {
        return when (sessionState.pendingNavOverlayPkg) {
            SetupStep.NAV_OVERLAY_GESTURAL -> hasGestureOverlay
            SetupStep.NAV_OVERLAY_THREE_BUTTON -> !hasThreeButtonOverlay
            else -> {
                val systemMode = runCatching {
                    resources.getInteger(com.android.internal.R.integer.config_navBarInteractionMode)
                }.getOrDefault(WindowManagerPolicyConstants.NAV_BAR_MODE_GESTURAL)
                val systemIsGesture =
                    systemMode == WindowManagerPolicyConstants.NAV_BAR_MODE_GESTURAL
                when {
                    systemIsGesture && hasGestureOverlay -> true
                    !hasThreeButtonOverlay -> true
                    else -> false
                }
            }
        }
    }

    private fun updateSelectionUi() {
        styleSelectableCard(cardNavGesture, radioNavGesture, isGestureSelected)
        styleSelectableCard(cardNavThreeButton, radioNavThreeButton, !isGestureSelected)
        cardNavHint.visibility = if (isGestureSelected) View.VISIBLE else View.GONE
    }

    private fun persistPendingChoice() {
        sessionState.pendingNavOverlayPkg = if (isGestureSelected) {
            SetupStep.NAV_OVERLAY_GESTURAL
        } else {
            SetupStep.NAV_OVERLAY_THREE_BUTTON
        }
        sessionState.pendingNavHintVisible = if (isGestureSelected) {
            switchNavHint.isChecked
        } else {
            null
        }
    }

    private fun styleSelectableCard(
        card: MaterialCardView,
        radio: RadioButton,
        selected: Boolean,
    ) {
        card.isChecked = selected
        radio.isChecked = selected

        val strokeColor = MaterialColors.getColor(
            card,
            if (selected) {
                androidx.appcompat.R.attr.colorPrimary
            } else {
                com.google.android.material.R.attr.colorOutlineVariant
            },
        )
        val backgroundColor = MaterialColors.getColor(
            card,
            if (selected) {
                com.google.android.material.R.attr.colorSecondaryContainer
            } else {
                com.google.android.material.R.attr.colorSurfaceContainerLow
            },
        )
        val strokeWidthPx = if (selected) {
            (SELECTED_STROKE_WIDTH_DP * resources.displayMetrics.density).toInt()
        } else {
            resources.getDimensionPixelSize(R.dimen.avium_card_stroke_width)
        }

        card.strokeColor = strokeColor
        card.strokeWidth = strokeWidthPx
        card.setCardBackgroundColor(backgroundColor)
    }

    companion object {
        private const val SELECTED_STROKE_WIDTH_DP = 2.5f
    }
}
