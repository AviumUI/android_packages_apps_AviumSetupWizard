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

import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.WindowManagerPolicyConstants
import android.view.animation.PathInterpolator
import android.widget.TextView
import com.google.android.material.card.MaterialCardView
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.shape.CornerFamily
import com.google.android.material.shape.ShapeAppearanceModel
import org.avium.setupwizard.R
import org.avium.setupwizard.core.BaseSetupActivity
import org.avium.setupwizard.core.SetupStep
import org.avium.setupwizard.core.SystemProvisioningHelper

/**
 * Step 9: Animated Navigation stage + MD3E segmented cards (24dp/6dp).
 */
class NavigationActivity : BaseSetupActivity() {

    override val currentStep: SetupStep = SetupStep.NAVIGATION
    override val layoutResId: Int = R.layout.activity_navigation

    private lateinit var previewAppCard: View
    private lateinit var previewGestureBar: View
    private lateinit var previewGesturePill: View
    private lateinit var previewThreeBar: View
    private lateinit var previewCaption: TextView

    private lateinit var cardNavGesture: MaterialCardView
    private lateinit var labelNavGesture: TextView
    private lateinit var dotNavGesture: View
    private lateinit var cardNavThreeButton: MaterialCardView
    private lateinit var labelNavThree: TextView
    private lateinit var dotNavThree: View
    private lateinit var cardNavHint: MaterialCardView
    private lateinit var switchNavHint: MaterialSwitch

    private var hasGestureOverlay: Boolean = false
    private var hasThreeButtonOverlay: Boolean = false
    private var isGestureSelected: Boolean = true
    private var previewAnimator: AnimatorSet? = null

    override fun onSetupViews(savedInstanceState: Bundle?) {
        val root = findViewById<View>(R.id.navigation_root)
        val footer = findViewById<View>(R.id.suw_footer_bar)
        applyEdgeToEdgeInsets(root, footer)

        setupExpressiveHeader(
            eyebrowRes = R.string.eyebrow_navigation,
            titleRes = R.string.title_navigation_short,
            stepNumber = 2,
            totalSteps = 4,
        )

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

        previewAppCard = findViewById(R.id.nav_preview_app_card)
        previewGestureBar = findViewById(R.id.nav_preview_gesture_bar)
        previewGesturePill = findViewById(R.id.nav_preview_gesture_pill)
        previewThreeBar = findViewById(R.id.nav_preview_three_bar)
        previewCaption = findViewById(R.id.nav_preview_caption)

        cardNavGesture = findViewById(R.id.card_nav_gesture)
        labelNavGesture = findViewById(R.id.label_nav_gesture)
        dotNavGesture = findViewById(R.id.dot_nav_gesture)
        cardNavThreeButton = findViewById(R.id.card_nav_three_button)
        labelNavThree = findViewById(R.id.label_nav_three)
        dotNavThree = findViewById(R.id.dot_nav_three)
        cardNavHint = findViewById(R.id.card_nav_hint)
        switchNavHint = findViewById(R.id.switch_nav_hint)

        cardNavGesture.visibility = if (hasGestureOverlay) View.VISIBLE else View.GONE
        cardNavThreeButton.visibility = if (hasThreeButtonOverlay) View.VISIBLE else View.GONE

        val initialHintVisible = SystemProvisioningHelper.getPendingNavHintVisible(this)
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
        switchNavHint.setOnCheckedChangeListener { _, _ -> persistPendingChoice() }

        setupExpressiveFooter(
            primaryTextRes = R.string.action_next,
            onPrimaryClick = { onNavigateNext() },
            secondaryTextRes = R.string.action_back,
            onSecondaryClick = { onNavigateBack() },
        )
    }

    override fun onResume() {
        super.onResume()
        if (isGestureSelected) startGesturePreviewAnim()
    }

    override fun onPause() {
        stopGesturePreviewAnim()
        super.onPause()
    }

    override fun onDestroy() {
        stopGesturePreviewAnim()
        super.onDestroy()
    }

    override fun onNavigateNext() {
        if (hasGestureOverlay || hasThreeButtonOverlay) {
            persistPendingChoice()
        }
        super.onNavigateNext()
    }

    private fun resolveInitialGestureChoice(): Boolean {
        return when (SystemProvisioningHelper.getPendingNavOverlayPkg(this)) {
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
        val density = resources.displayMetrics.density
        val rBig = 24f * density
        val rSmall = 6f * density

        styleSegOption(cardNavGesture, labelNavGesture, dotNavGesture, isGestureSelected)
        styleSegOption(cardNavThreeButton, labelNavThree, dotNavThree, !isGestureSelected)

        cardNavHint.visibility = if (isGestureSelected) View.VISIBLE else View.GONE
        val threeBtnTopRadius = if (hasGestureOverlay) rSmall else rBig
        val threeBtnBottomRadius = if (isGestureSelected) rSmall else rBig
        cardNavThreeButton.shapeAppearanceModel = ShapeAppearanceModel.builder()
            .setTopLeftCorner(CornerFamily.ROUNDED, threeBtnTopRadius)
            .setTopRightCorner(CornerFamily.ROUNDED, threeBtnTopRadius)
            .setBottomLeftCorner(CornerFamily.ROUNDED, threeBtnBottomRadius)
            .setBottomRightCorner(CornerFamily.ROUNDED, threeBtnBottomRadius)
            .build()

        previewGestureBar.visibility = if (isGestureSelected) View.VISIBLE else View.GONE
        previewThreeBar.visibility = if (isGestureSelected) View.GONE else View.VISIBLE
        previewCaption.setText(
            if (isGestureSelected) R.string.navigation_gesture_short else R.string.navigation_three_short,
        )

        if (isGestureSelected) {
            startGesturePreviewAnim()
        } else {
            stopGesturePreviewAnim()
        }
    }

    private fun styleSegOption(
        card: MaterialCardView,
        label: TextView,
        dot: View,
        selected: Boolean,
    ) {
        card.setCardBackgroundColor(
            resolveThemeColor(if (selected) R.attr.suwPrimaryContainer else R.attr.suwSurface),
        )
        label.setTextColor(
            resolveThemeColor(if (selected) R.attr.suwOnPrimaryContainer else R.attr.suwOnSurface),
        )
        dot.visibility = if (selected) View.VISIBLE else View.INVISIBLE
    }

    private fun startGesturePreviewAnim() {
        stopGesturePreviewAnim()
        if (!areAnimationsEnabled()) return
        val density = resources.displayMetrics.density
        val interp = PathInterpolator(0.22f, 1f, 0.36f, 1f)

        val pillY = ObjectAnimator.ofFloat(previewGesturePill, View.TRANSLATION_Y, 0f, -18f * density).apply {
            duration = 1350L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            interpolator = interp
        }
        val cardY = ObjectAnimator.ofFloat(previewAppCard, View.TRANSLATION_Y, 0f, -12f * density).apply {
            duration = 1350L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            interpolator = interp
        }
        val cardSx = ObjectAnimator.ofFloat(previewAppCard, View.SCALE_X, 1f, 0.78f).apply {
            duration = 1350L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            interpolator = interp
        }
        val cardSy = ObjectAnimator.ofFloat(previewAppCard, View.SCALE_Y, 1f, 0.78f).apply {
            duration = 1350L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            interpolator = interp
        }

        previewAnimator = AnimatorSet().apply {
            playTogether(pillY, cardY, cardSx, cardSy)
            start()
        }
    }

    private fun stopGesturePreviewAnim() {
        previewAnimator?.cancel()
        previewAnimator = null
        if (::previewGesturePill.isInitialized) {
            previewGesturePill.translationY = 0f
            previewAppCard.translationY = 0f
            previewAppCard.scaleX = 1f
            previewAppCard.scaleY = 1f
        }
    }

    private fun persistPendingChoice() {
        val overlayPkg = if (isGestureSelected) {
            SetupStep.NAV_OVERLAY_GESTURAL
        } else {
            SetupStep.NAV_OVERLAY_THREE_BUTTON
        }
        val hintVisible = if (isGestureSelected) {
            switchNavHint.isChecked
        } else {
            null
        }
        SystemProvisioningHelper.savePendingNavChoice(this, overlayPkg, hintVisible)
    }
}
