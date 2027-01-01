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

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.doOnPreDraw
import org.avium.setupwizard.R
import org.avium.setupwizard.core.BaseSetupActivity
import org.avium.setupwizard.core.SetupFlowManager
import org.avium.setupwizard.core.SetupStep
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Step 1: Welcome screen matched 1:1 to the AviumUI 17.2 Glif Expressive design,
 * with pixel-aligned bootanimation final-frame handoff on initial cold boot.
 */
class WelcomeActivity : BaseSetupActivity() {

    override val currentStep: SetupStep = SetupStep.WELCOME
    override val layoutResId: Int = R.layout.activity_welcome

    private lateinit var contentRoot: View
    private lateinit var footerBar: View
    private lateinit var heroHalo: View
    private lateinit var heroImage: ImageView
    private lateinit var bottomBlock: View
    private lateinit var languageButton: View
    private lateinit var languageLabel: TextView
    private lateinit var visionSettingsButton: ImageButton

    private lateinit var bootHandoffOverlay: FrameLayout
    private lateinit var bootHandoffBackdrop: View
    private lateinit var bootHandoffOrb: FrameLayout
    private lateinit var bootHandoffOrbRaster: ImageView
    private lateinit var bootHandoffOrbCrystal: ImageView
    private lateinit var bootHandoffWordmark: ImageView

    private val mainHandler = Handler(Looper.getMainLooper())
    private var pendingHandoffRunnable: Runnable? = null
    private var pendingBarRestoreRunnable: Runnable? = null
    private var bootHandoffAnimator: AnimatorSet? = null
    private var orbFloatAnimator: ObjectAnimator? = null

    override fun showBackButton(): Boolean = false

    override fun allowSystemBack(): Boolean = false

    override fun baseThemeResId(): Int {
        return if (!sessionState.bootHandoffPlayed &&
            intent.getBooleanExtra(SetupFlowManager.EXTRA_BOOT_HANDOFF, false)
        ) {
            R.style.Theme_AviumSetup_WelcomeBoot
        } else {
            R.style.Theme_AviumSetup
        }
    }

    override fun onSetupViews(savedInstanceState: Bundle?) {
        runCatching { splashScreen.setOnExitAnimationListener { it.remove() } }

        contentRoot = findViewById(R.id.welcome_content_root)
        footerBar = findViewById(R.id.suw_footer_bar)
        heroHalo = findViewById(R.id.welcome_hero_halo)
        heroImage = findViewById(R.id.welcome_hero_image)
        bottomBlock = findViewById(R.id.welcome_bottom_block)
        languageButton = findViewById(R.id.btn_language_picker)
        languageLabel = findViewById(R.id.text_language_label)
        visionSettingsButton = findViewById(R.id.btn_vision_settings)

        bootHandoffOverlay = findViewById(R.id.boot_handoff_overlay)
        bootHandoffBackdrop = findViewById(R.id.boot_handoff_backdrop)
        bootHandoffOrb = findViewById(R.id.boot_handoff_orb)
        bootHandoffOrbRaster = findViewById(R.id.boot_handoff_orb_raster)
        bootHandoffOrbCrystal = findViewById(R.id.boot_handoff_orb_crystal)
        bootHandoffWordmark = findViewById(R.id.boot_handoff_wordmark)

        applyEdgeToEdgeInsets(contentRoot, footerBar)

        refreshLanguageLabel()
        languageButton.setOnClickListener {
            val pickerIntent = SetupFlowManager.createSubActivityIntent(
                context = this,
                activityClassName = SetupStep.LOCALE_PICKER_ACTIVITY_CLASS,
                source = intent,
            )
            startActivity(pickerIntent)
            SetupFlowManager.applyForwardTransition(this)
        }

        visionSettingsButton.setOnClickListener { launchVisionSettings() }

        val hasTelephony = packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)
        setupExpressiveFooter(
            primaryTextRes = R.string.action_start_short,
            onPrimaryClick = { onNavigateNext() },
            secondaryTextRes = if (hasTelephony) R.string.welcome_emergency_short else null,
            secondaryIconRes = if (hasTelephony) R.drawable.ic_emergency else null,
            onSecondaryClick = if (hasTelephony) ({ launchEmergencyDialer() }) else null,
        )

        val shouldPlayHandoff = savedInstanceState == null &&
            !sessionState.bootHandoffPlayed &&
            intent.getBooleanExtra(SetupFlowManager.EXTRA_BOOT_HANDOFF, false) &&
            areAnimationsEnabled()

        if (shouldPlayHandoff) {
            sessionState.bootHandoffPlayed = true
            prepareAndScheduleBootHandoff()
        } else {
            sessionState.bootHandoffPlayed = true
            finishBootHandoffImmediately()
        }
    }

    override fun onResume() {
        super.onResume()
        refreshLanguageLabel()
        if (bootHandoffOverlay.visibility != View.VISIBLE && areAnimationsEnabled()) {
            startOrbBreathing()
        }
    }

    override fun onPause() {
        if (::bootHandoffOverlay.isInitialized && bootHandoffOverlay.visibility == View.VISIBLE) {
            cancelPendingHandoff()
            finishBootHandoffImmediately()
        }
        stopOrbBreathing()
        super.onPause()
    }

    override fun onDestroy() {
        cancelPendingHandoff()
        stopOrbBreathing()
        super.onDestroy()
    }

    private fun cancelPendingHandoff() {
        pendingHandoffRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingHandoffRunnable = null
        pendingBarRestoreRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingBarRestoreRunnable = null
        bootHandoffAnimator?.cancel()
        bootHandoffAnimator = null
    }

    private fun startOrbBreathing() {
        if (orbFloatAnimator?.isRunning == true) return
        val delta = -6f * resources.displayMetrics.density
        orbFloatAnimator = ObjectAnimator.ofFloat(heroImage, View.TRANSLATION_Y, 0f, delta).apply {
            duration = 2300L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            interpolator = AccelerateDecelerateInterpolator()
            start()
        }
    }

    private fun stopOrbBreathing() {
        orbFloatAnimator?.cancel()
        orbFloatAnimator = null
        if (::heroImage.isInitialized) {
            heroImage.translationY = 0f
        }
    }

    private data class BootFrameGeometry(
        val orbSize: Int,
        val orbCx: Float,
        val orbCy: Float,
    )

    @SuppressLint("RtlHardcoded")
    private fun positionBootHandoffFrame(screenW: Float, screenH: Float): BootFrameGeometry {
        // Mirror vendor/avium/bootanimation/gen-bootanimation.sh exact frame geometry:
        // boxW = min(screenW, screenH), boxH = boxW * 10 / 16, centered in physical screen.
        val boxW = min(screenW, screenH)
        val boxH = boxW * 10f / 16f
        val boxLeft = (screenW - boxW) * 0.5f
        val boxTop = (screenH - boxH) * 0.5f

        val bootOrbSize = (boxW * BOOT_ORB_NORM_SIZE).roundToInt().coerceAtLeast(1)
        val bootOrbCx = boxLeft + boxW * BOOT_ORB_NORM_CX
        val bootOrbCy = boxTop + boxH * BOOT_ORB_NORM_CY

        bootHandoffOrb.layoutParams = FrameLayout.LayoutParams(
            bootOrbSize,
            bootOrbSize,
            Gravity.TOP or Gravity.LEFT,
        ).apply {
            leftMargin = (bootOrbCx - bootOrbSize * 0.5f).roundToInt()
            topMargin = (bootOrbCy - bootOrbSize * 0.5f).roundToInt()
        }
        bootHandoffOrb.translationX = 0f
        bootHandoffOrb.translationY = 0f
        bootHandoffOrb.scaleX = 1f
        bootHandoffOrb.scaleY = 1f
        bootHandoffOrb.pivotX = bootOrbSize * 0.5f
        bootHandoffOrb.pivotY = bootOrbSize * 0.5f

        val wmW = (boxW * BOOT_WORDMARK_NORM_W).roundToInt().coerceAtLeast(1)
        val wmH = (boxH * BOOT_WORDMARK_NORM_H).roundToInt().coerceAtLeast(1)
        val wmCx = boxLeft + boxW * BOOT_WORDMARK_NORM_CX
        val wmCy = boxTop + boxH * BOOT_WORDMARK_NORM_CY

        bootHandoffWordmark.layoutParams = FrameLayout.LayoutParams(
            wmW,
            wmH,
            Gravity.TOP or Gravity.LEFT,
        ).apply {
            leftMargin = (wmCx - wmW * 0.5f).roundToInt()
            topMargin = (wmCy - wmH * 0.5f).roundToInt()
        }
        bootHandoffWordmark.translationX = 0f
        bootHandoffWordmark.translationY = 0f

        return BootFrameGeometry(bootOrbSize, bootOrbCx, bootOrbCy)
    }

    private fun prepareAndScheduleBootHandoff() {
        updateSystemBarAppearance(forceDarkBackdrop = true)

        bootHandoffOverlay.visibility = View.VISIBLE
        bootHandoffBackdrop.alpha = 1f
        bootHandoffOrb.alpha = 1f
        bootHandoffOrbRaster.alpha = 1f
        bootHandoffOrbCrystal.alpha = 0f
        bootHandoffWordmark.alpha = 1f

        // Pre-position orb & wordmark BEFORE Frame 0 using physical window bounds so
        // there is zero first-frame jump or wrap_content flash at (0, 0).
        val bounds = windowManager.currentWindowMetrics.bounds
        var geom = positionBootHandoffFrame(bounds.width().toFloat(), bounds.height().toFloat())

        val density = resources.displayMetrics.density
        heroImage.alpha = 0f
        heroHalo.alpha = 0f
        bottomBlock.alpha = 0f
        bottomBlock.translationY = 26f * density
        footerBar.alpha = 0f
        footerBar.translationY = 18f * density

        heroImage.doOnPreDraw {
            val screenW = bootHandoffOverlay.width.toFloat()
            val screenH = bootHandoffOverlay.height.toFloat()
            if (screenW <= 0f || screenH <= 0f || heroImage.width <= 0 || heroImage.height <= 0) {
                finishBootHandoffImmediately()
                return@doOnPreDraw
            }

            if (screenW != bounds.width().toFloat() || screenH != bounds.height().toFloat()) {
                geom = positionBootHandoffFrame(screenW, screenH)
            }

            val overlayLoc = IntArray(2)
            val heroLoc = IntArray(2)
            bootHandoffOverlay.getLocationInWindow(overlayLoc)
            heroImage.getLocationInWindow(heroLoc)

            val targetSize = heroImage.width.toFloat()
            val targetCx = (heroLoc[0] - overlayLoc[0]) + targetSize * 0.5f
            val targetCy = (heroLoc[1] - overlayLoc[1]) + heroImage.height * 0.5f
            val targetScale = (targetSize / geom.orbSize.toFloat()).coerceIn(0.25f, 4f)

            val runnable = Runnable {
                pendingHandoffRunnable = null
                if (isFinishing || isDestroyed) return@Runnable
                startBootHandoffChoreography(
                    orbDeltaX = targetCx - geom.orbCx,
                    orbDeltaY = targetCy - geom.orbCy,
                    orbTargetScale = targetScale,
                )
            }
            pendingHandoffRunnable = runnable
            mainHandler.postDelayed(runnable, BOOT_HOLD_DELAY_MS)
        }
    }

    private fun startBootHandoffChoreography(
        orbDeltaX: Float,
        orbDeltaY: Float,
        orbTargetScale: Float,
    ) {
        val density = resources.displayMetrics.density
        val emphasized = PathInterpolator(0.05f, 0.7f, 0.1f, 1.0f)

        val wordmarkFade = ObjectAnimator.ofFloat(bootHandoffWordmark, View.ALPHA, 1f, 0f).apply {
            duration = 320L
            interpolator = emphasized
        }
        val wordmarkLift = ObjectAnimator.ofFloat(
            bootHandoffWordmark,
            View.TRANSLATION_Y,
            0f,
            -18f * density,
        ).apply {
            duration = 340L
            interpolator = emphasized
        }

        val orbMoveX = ObjectAnimator.ofFloat(bootHandoffOrb, View.TRANSLATION_X, 0f, orbDeltaX).apply {
            startDelay = 60L
            duration = 760L
            interpolator = emphasized
        }
        val orbMoveY = ObjectAnimator.ofFloat(bootHandoffOrb, View.TRANSLATION_Y, 0f, orbDeltaY).apply {
            startDelay = 60L
            duration = 760L
            interpolator = emphasized
        }
        val orbScaleX = ObjectAnimator.ofFloat(bootHandoffOrb, View.SCALE_X, 1f, orbTargetScale).apply {
            startDelay = 60L
            duration = 760L
            interpolator = emphasized
        }
        val orbScaleY = ObjectAnimator.ofFloat(bootHandoffOrb, View.SCALE_Y, 1f, orbTargetScale).apply {
            startDelay = 60L
            duration = 760L
            interpolator = emphasized
        }

        val rasterFade = ObjectAnimator.ofFloat(bootHandoffOrbRaster, View.ALPHA, 1f, 0f).apply {
            startDelay = 160L
            duration = 480L
            interpolator = emphasized
        }
        val crystalMorph = ObjectAnimator.ofFloat(bootHandoffOrbCrystal, View.ALPHA, 0f, 1f).apply {
            startDelay = 140L
            duration = 520L
            interpolator = emphasized
        }

        val backdropFade = ObjectAnimator.ofFloat(bootHandoffBackdrop, View.ALPHA, 1f, 0f).apply {
            startDelay = 120L
            duration = 560L
            interpolator = emphasized
        }

        val haloFade = ObjectAnimator.ofFloat(heroHalo, View.ALPHA, 0f, 1f).apply {
            startDelay = 360L
            duration = 460L
            interpolator = emphasized
        }
        val bottomFade = ObjectAnimator.ofFloat(bottomBlock, View.ALPHA, 0f, 1f).apply {
            startDelay = 260L
            duration = 500L
            interpolator = emphasized
        }
        val bottomRise = ObjectAnimator.ofFloat(bottomBlock, View.TRANSLATION_Y, 26f * density, 0f).apply {
            startDelay = 260L
            duration = 540L
            interpolator = emphasized
        }
        val footerFade = ObjectAnimator.ofFloat(footerBar, View.ALPHA, 0f, 1f).apply {
            startDelay = 340L
            duration = 460L
            interpolator = emphasized
        }
        val footerRise = ObjectAnimator.ofFloat(footerBar, View.TRANSLATION_Y, 18f * density, 0f).apply {
            startDelay = 340L
            duration = 500L
            interpolator = emphasized
        }

        val barRestore = Runnable {
            pendingBarRestoreRunnable = null
            if (!isFinishing && !isDestroyed) {
                updateSystemBarAppearance(forceDarkBackdrop = false)
            }
        }
        pendingBarRestoreRunnable = barRestore
        mainHandler.postDelayed(barRestore, 320L)

        bootHandoffAnimator = AnimatorSet().apply {
            playTogether(
                wordmarkFade,
                wordmarkLift,
                orbMoveX,
                orbMoveY,
                orbScaleX,
                orbScaleY,
                rasterFade,
                crystalMorph,
                backdropFade,
                haloFade,
                bottomFade,
                bottomRise,
                footerFade,
                footerRise,
            )
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    finishBootHandoffImmediately()
                    if (!isFinishing && !isDestroyed && areAnimationsEnabled()) {
                        startOrbBreathing()
                    }
                }

                override fun onAnimationCancel(animation: Animator) {
                    finishBootHandoffImmediately()
                }
            })
            start()
        }
    }

    private fun finishBootHandoffImmediately() {
        pendingHandoffRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingHandoffRunnable = null
        pendingBarRestoreRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingBarRestoreRunnable = null
        bootHandoffAnimator = null
        window.setBackgroundDrawable(ColorDrawable(resolveThemeColor(R.attr.suwBg)))
        updateSystemBarAppearance(forceDarkBackdrop = false)
        heroImage.alpha = 1f
        heroHalo.alpha = 1f
        bottomBlock.alpha = 1f
        bottomBlock.translationY = 0f
        footerBar.alpha = 1f
        footerBar.translationY = 0f
        bootHandoffOrbRaster.alpha = 1f
        bootHandoffOrbCrystal.alpha = 0f
        bootHandoffOverlay.visibility = View.GONE
    }

    private fun refreshLanguageLabel() {
        if (!::languageLabel.isInitialized) return
        val locale = Locale.getDefault()
        val displayName = locale.getDisplayName(locale).trim()
        languageLabel.text = if (displayName.isEmpty()) {
            getString(R.string.welcome_language_button)
        } else {
            displayName.replaceFirstChar { ch ->
                if (ch.isLowerCase()) ch.titlecase(locale) else ch.toString()
            }
        }
    }

    private fun launchVisionSettings() {
        val suwAccessibilityIntent = SetupFlowManager.copySuwExtras(
            Intent(ACTION_ACCESSIBILITY_SETTINGS_FOR_SUW),
            intent,
        )
        val launched = runCatching { startActivity(suwAccessibilityIntent) }.isSuccess
        if (!launched) {
            val fallbackIntent = SetupFlowManager.copySuwExtras(
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
                intent,
            )
            runCatching { startActivity(fallbackIntent) }
                .onFailure { err -> Log.w(TAG, "Unable to launch accessibility settings", err) }
        }
    }

    private fun launchEmergencyDialer() {
        val emergencyIntent = Intent(ACTION_EMERGENCY_DIAL).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launched = runCatching { startActivity(emergencyIntent) }.isSuccess
        if (!launched) {
            runCatching { startActivity(Intent(Intent.ACTION_DIAL)) }
                .onFailure { err -> Log.w(TAG, "Unable to launch emergency dialer", err) }
        }
    }

    companion object {
        private const val TAG = "WelcomeActivity"
        private const val ACTION_ACCESSIBILITY_SETTINGS_FOR_SUW =
            "android.settings.ACCESSIBILITY_SETTINGS_FOR_SUW"
        private const val ACTION_EMERGENCY_DIAL = "com.android.phone.EmergencyDialer.DIAL"

        private const val BOOT_ORB_NORM_CX = 0.4957f
        private const val BOOT_ORB_NORM_CY = 0.3206f
        private const val BOOT_ORB_NORM_SIZE = 0.2355f
        private const val BOOT_WORDMARK_NORM_CX = 0.4953f
        private const val BOOT_WORDMARK_NORM_CY = 0.6213f
        private const val BOOT_WORDMARK_NORM_W = 0.3676f
        private const val BOOT_WORDMARK_NORM_H = 0.1156f
        private const val BOOT_HOLD_DELAY_MS = 320L
    }
}
