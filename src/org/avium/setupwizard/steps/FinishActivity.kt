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

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.ImageView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import org.avium.setupwizard.R
import org.avium.setupwizard.core.BaseSetupActivity
import org.avium.setupwizard.core.SetupStep
import org.avium.setupwizard.core.SystemProvisioningHelper

/**
 * Step 11: Celebration Finish screen matched 1:1 to the AviumUI 17.2 design.
 */
class FinishActivity : BaseSetupActivity() {

    override val currentStep: SetupStep = SetupStep.FINISH
    override val layoutResId: Int = R.layout.activity_finish

    private lateinit var heroImage: ImageView
    private var isCompleting: Boolean = false
    private var orbFloatAnimator: ObjectAnimator? = null

    override fun showBackButton(): Boolean = false

    override fun allowSystemBack(): Boolean = false

    override fun onSetupViews(savedInstanceState: Bundle?) {
        val root = findViewById<View>(R.id.finish_root)
        val footer = findViewById<View>(R.id.suw_footer_bar)
        applyEdgeToEdgeInsets(root, footer)

        heroImage = findViewById(R.id.finish_hero_image)
        populateSummaryChips(findViewById(R.id.finish_summary_chips))

        setupExpressiveFooter(
            primaryTextRes = R.string.action_enter_home,
            onPrimaryClick = { completeSetup() },
        )
    }

    override fun onResume() {
        super.onResume()
        if (!areAnimationsEnabled()) return
        val delta = -6f * resources.displayMetrics.density
        if (orbFloatAnimator?.isRunning != true) {
            orbFloatAnimator = ObjectAnimator.ofFloat(heroImage, View.TRANSLATION_Y, 0f, delta).apply {
                duration = 2300L
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.REVERSE
                interpolator = AccelerateDecelerateInterpolator()
                start()
            }
        }
    }

    override fun onPause() {
        orbFloatAnimator?.cancel()
        orbFloatAnimator = null
        if (::heroImage.isInitialized) {
            heroImage.translationY = 0f
        }
        super.onPause()
    }

    override fun onDestroy() {
        orbFloatAnimator?.cancel()
        orbFloatAnimator = null
        super.onDestroy()
    }

    private fun populateSummaryChips(chipGroup: ChipGroup) {
        chipGroup.removeAllViews()
        val labels = mutableListOf<String>()

        val isNight = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val themeRes = when {
            isNight && sessionState.pureBlackEnabled -> R.string.appearance_black_short
            isNight -> R.string.appearance_dark_short
            else -> R.string.appearance_light_short
        }
        labels.add(getString(themeRes))

        val pendingNavOverlay = SystemProvisioningHelper.getPendingNavOverlayPkg(this)
        val pendingNavHintVisible = SystemProvisioningHelper.getPendingNavHintVisible(this)
        val navLabel = when (pendingNavOverlay) {
            SetupStep.NAV_OVERLAY_THREE_BUTTON -> getString(R.string.navigation_three_short)
            else -> if (pendingNavHintVisible == false) {
                getString(R.string.finish_chip_gesture_no_hint)
            } else {
                getString(R.string.navigation_gesture_short)
            }
        }
        labels.add(navLabel)

        val maxHz = sessionState.maxRefreshRateHz
        if (maxHz >= 75) {
            labels.add(
                if (sessionState.lockRefreshRate) {
                    getString(R.string.features_rr_badge_high, maxHz)
                } else {
                    getString(R.string.features_rr_badge_auto, maxHz)
                },
            )
        }

        val islandEnabled = Settings.Secure.getInt(
            contentResolver,
            "avium_dynamic_island_enabled",
            1,
        ) == 1
        if (islandEnabled) {
            labels.add(getString(R.string.features_island_title))
        }

        val bgColor = resolveThemeColor(R.attr.suwContainer)
        val textColor = resolveThemeColor(R.attr.suwOnSurface)
        val density = resources.displayMetrics.density

        for (label in labels) {
            val chip = Chip(this).apply {
                text = label
                isClickable = false
                isFocusable = false
                isCheckable = false
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                chipBackgroundColor = ColorStateList.valueOf(bgColor)
                setTextColor(textColor)
                chipStrokeWidth = 0f
                chipCornerRadius = 999f
                textSize = 14f
                chipStartPadding = 12f * density
                chipEndPadding = 12f * density
                setEnsureMinTouchTargetSize(false)
            }
            chipGroup.addView(chip)
        }
    }

    private fun completeSetup() {
        if (isCompleting) return
        isCompleting = true
        setPrimaryButtonEnabled(false)
        SystemProvisioningHelper.completeSetupAndLaunchHome(this)
    }
}
