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

import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.annotation.DrawableRes
import androidx.annotation.LayoutRes
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import com.google.android.setupcompat.template.FooterBarMixin
import com.google.android.setupcompat.template.FooterButton
import com.google.android.setupcompat.util.SystemBarHelper
import com.google.android.setupdesign.GlifLayout
import com.google.android.setupdesign.template.FloatingBackButtonMixin
import org.avium.setupwizard.R
import java.util.Locale

/**
 * Base class for every AviumSetupWizard step screen.
 *
 * Supports both native full-bleed Expressive layouts and standard [GlifLayout] step layouts
 * with safe display-cutout / system-bar insets and responsive max-width centering across
 * phones, compact displays, landscape, foldables, and tablets.
 */
abstract class BaseSetupActivity : AppCompatActivity() {

    abstract val currentStep: SetupStep

    @get:LayoutRes
    abstract val layoutResId: Int

    protected var glifLayoutOrNull: GlifLayout? = null
        private set

    protected val glifLayout: GlifLayout
        get() = checkNotNull(glifLayoutOrNull) {
            "Layout does not contain @+id/setup_wizard_layout GlifLayout"
        }

    protected val setupApp: AviumSetupApp
        get() = AviumSetupApp.get(this)

    protected val sessionState: SetupSessionState
        get() = setupApp.sessionState

    protected val footerBarMixin: FooterBarMixin?
        get() = glifLayoutOrNull?.getMixin(FooterBarMixin::class.java)

    protected val floatingBackButtonMixin: FloatingBackButtonMixin?
        get() = glifLayoutOrNull?.getMixin(FloatingBackButtonMixin::class.java)

    private var appliedPureBlackTheme: Boolean = false
    private var darkSystemBarBackdrop: Boolean = false

    open fun showBackButton(): Boolean =
        currentStep != SetupStep.WELCOME && currentStep != SetupStep.FINISH

    open fun allowSystemBack(): Boolean = showBackButton()

    protected open fun baseThemeResId(): Int = R.style.Theme_AviumSetup

    override fun onCreate(savedInstanceState: Bundle?) {
        applyAviumTheme()
        super.onCreate(savedInstanceState)

        configureSystemBars()
        setContentView(layoutResId)

        glifLayoutOrNull = findViewById(R.id.setup_wizard_layout)
        glifLayoutOrNull?.let { applyGlifCutoutInsets(it) }
        configureFloatingBackButton()
        configureBackDispatcher()

        onSetupViews(savedInstanceState)
    }

    override fun onResume() {
        super.onResume()
        val wantPureBlack = sessionState.pureBlackEnabled && isNightMode()
        if (wantPureBlack != appliedPureBlackTheme) {
            recreate()
            return
        }
        SystemBarHelper.setBackButtonVisible(window, showBackButton())
        updateSystemBarAppearance(forceDarkBackdrop = darkSystemBarBackdrop)
    }

    protected open fun onSetupViews(savedInstanceState: Bundle?) = Unit

    protected open fun onNavigateNext() {
        SetupFlowManager.goNext(this, currentStep)
    }

    protected open fun onNavigateBack() {
        SetupFlowManager.goBack(this)
    }

    protected fun isNightMode(): Boolean =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    protected fun areAnimationsEnabled(): Boolean {
        val scale = runCatching {
            Settings.Global.getFloat(
                contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            )
        }.getOrDefault(1f)
        return scale > 0f
    }

    /**
     * Applies edge-to-edge status bar, navigation bar, display cutout, and optional IME insets
     * cleanly without accumulating padding across repeated inset dispatches, and centers content
     * within a responsive max-width rail on wide screens, landscape phones, foldables, and tablets.
     */
    protected fun applyEdgeToEdgeInsets(
        topTarget: View,
        bottomTarget: View = topTarget,
        includeIme: Boolean = false,
        constrainMaxWidth: Boolean = true,
    ) {
        val initialTopLeft = topTarget.paddingLeft
        val initialTopTop = topTarget.paddingTop
        val initialTopRight = topTarget.paddingRight
        val initialTopBottom = topTarget.paddingBottom
        val initialBottomLeft = bottomTarget.paddingLeft
        val initialBottomTop = bottomTarget.paddingTop
        val initialBottomRight = bottomTarget.paddingRight
        val initialBottomBottom = bottomTarget.paddingBottom
        val maxContentWidth = resources.getDimensionPixelSize(R.dimen.avium_max_content_width)

        val insetMask = WindowInsetsCompat.Type.systemBars() or
            WindowInsetsCompat.Type.displayCutout() or
            (if (includeIme) WindowInsetsCompat.Type.ime() else 0)

        fun applyWithInsets(insets: WindowInsetsCompat) {
            val safe = insets.getInsets(insetMask)
            val extraRail = if (constrainMaxWidth && maxContentWidth > 0) {
                val width = topTarget.width.takeIf { it > 0 }
                    ?: windowManager.currentWindowMetrics.bounds.width()
                val available = (width - safe.left - safe.right).coerceAtLeast(0)
                ((available - maxContentWidth) / 2).coerceAtLeast(0)
            } else {
                0
            }

            val resolvedLeft = initialTopLeft + safe.left + extraRail
            val resolvedTop = initialTopTop + safe.top
            val resolvedRight = initialTopRight + safe.right + extraRail
            val resolvedBottom = if (topTarget === bottomTarget) {
                initialTopBottom + safe.bottom
            } else {
                initialTopBottom
            }

            if (topTarget.paddingLeft != resolvedLeft ||
                topTarget.paddingTop != resolvedTop ||
                topTarget.paddingRight != resolvedRight ||
                topTarget.paddingBottom != resolvedBottom
            ) {
                topTarget.setPadding(resolvedLeft, resolvedTop, resolvedRight, resolvedBottom)
            }

            if (bottomTarget !== topTarget) {
                val footerBottom = initialBottomBottom + safe.bottom
                if (bottomTarget.paddingLeft != initialBottomLeft ||
                    bottomTarget.paddingTop != initialBottomTop ||
                    bottomTarget.paddingRight != initialBottomRight ||
                    bottomTarget.paddingBottom != footerBottom
                ) {
                    bottomTarget.setPadding(
                        initialBottomLeft,
                        initialBottomTop,
                        initialBottomRight,
                        footerBottom,
                    )
                }
            }
        }

        ViewCompat.setOnApplyWindowInsetsListener(topTarget) { _, insets ->
            applyWithInsets(insets)
            insets
        }

        if (constrainMaxWidth) {
            topTarget.addOnLayoutChangeListener { view, left, _, right, _, oldLeft, _, oldRight, _ ->
                if ((right - left) != (oldRight - oldLeft)) {
                    view.post {
                        ViewCompat.getRootWindowInsets(view)?.let { applyWithInsets(it) }
                    }
                }
            }
        }

        ViewCompat.requestApplyInsets(topTarget)
    }

    /**
     * Protects [GlifLayout] screens against horizontal/vertical display cutouts that extend
     * beyond system bars (e.g., landscape punch-hole cameras) without double-padding or
     * disrupting GlifLayout's built-in system-bar & IME inset handling.
     */
    private fun applyGlifCutoutInsets(glif: GlifLayout) {
        val initialLeft = glif.paddingLeft
        val initialTop = glif.paddingTop
        val initialRight = glif.paddingRight
        val initialBottom = glif.paddingBottom
        glif.setOnApplyWindowInsetsListener { view, windowInsets ->
            val compat = WindowInsetsCompat.toWindowInsetsCompat(windowInsets, view)
            val bars = compat.getInsets(WindowInsetsCompat.Type.systemBars())
            val cutout = compat.getInsets(WindowInsetsCompat.Type.displayCutout())
            val newLeft = initialLeft + (cutout.left - bars.left).coerceAtLeast(0)
            val newTop = initialTop + (cutout.top - bars.top).coerceAtLeast(0)
            val newRight = initialRight + (cutout.right - bars.right).coerceAtLeast(0)
            val newBottom = initialBottom + (cutout.bottom - bars.bottom).coerceAtLeast(0)
            if (view.paddingLeft != newLeft ||
                view.paddingTop != newTop ||
                view.paddingRight != newRight ||
                view.paddingBottom != newBottom
            ) {
                view.setPadding(newLeft, newTop, newRight, newBottom)
            }
            view.onApplyWindowInsets(windowInsets)
        }
        glif.requestApplyInsets()
    }

    /**
     * Configures the unified Expressive step header (`include_suw_header.xml`).
     */
    protected fun setupExpressiveHeader(
        @StringRes eyebrowRes: Int,
        @StringRes titleRes: Int,
        stepNumber: Int,
        totalSteps: Int = 4,
    ) {
        val backBtn = findViewById<ImageButton?>(R.id.btn_suw_back)
        if (backBtn != null) {
            backBtn.visibility = if (showBackButton()) View.VISIBLE else View.INVISIBLE
            backBtn.setOnClickListener { onNavigateBack() }
        }

        val eyebrowView = findViewById<TextView?>(R.id.suw_step_eyebrow)
        if (eyebrowView != null) {
            val idxText = String.format(
                Locale.getDefault(),
                "%02d / %02d  ·  %s",
                stepNumber,
                totalSteps,
                getString(eyebrowRes),
            )
            eyebrowView.text = idxText
        }

        findViewById<TextView?>(R.id.suw_step_title)?.setText(titleRes)

        // Crisp Neo-Swiss segmented hairline progress bars
        val barContainer = findViewById<LinearLayout?>(R.id.suw_progress_dots)
        if (barContainer != null) {
            barContainer.removeAllViews()
            val density = resources.displayMetrics.density
            val activeColor = resolveThemeColor(R.attr.suwPrimary)
            val inactiveColor = resolveThemeColor(R.attr.suwContainerHigh)
            val barH = (4f * density).toInt().coerceAtLeast(3)
            for (i in 1..totalSteps) {
                val bar = View(this)
                val isCurrent = i == stepNumber
                val isDone = i <= stepNumber
                val barW = ((if (isCurrent) 28f else 14f) * density).toInt()
                bar.layoutParams = LinearLayout.LayoutParams(barW, barH).apply {
                    if (i > 1) marginStart = (5f * density).toInt()
                }
                bar.background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = barH * 0.5f
                    setColor(if (isDone) activeColor else inactiveColor)
                }
                barContainer.addView(bar)
            }
        }
    }

    /**
     * Configures the unified Expressive footer bar (`include_suw_footer.xml`).
     */
    protected fun setupExpressiveFooter(
        @StringRes primaryTextRes: Int,
        onPrimaryClick: () -> Unit,
        @StringRes secondaryTextRes: Int? = null,
        @DrawableRes secondaryIconRes: Int? = null,
        onSecondaryClick: (() -> Unit)? = null,
    ) {
        val primaryBtn = findViewById<MaterialButton?>(R.id.btn_suw_primary)
        primaryBtn?.apply {
            setText(primaryTextRes)
            setOnClickListener { onPrimaryClick() }
        }

        val secondaryBtn = findViewById<MaterialButton?>(R.id.btn_suw_secondary)
        if (secondaryBtn != null) {
            if (secondaryTextRes != null && onSecondaryClick != null) {
                secondaryBtn.visibility = View.VISIBLE
                secondaryBtn.setText(secondaryTextRes)
                if (secondaryIconRes != null) {
                    secondaryBtn.setIconResource(secondaryIconRes)
                } else {
                    secondaryBtn.icon = null
                }
                secondaryBtn.setOnClickListener { onSecondaryClick() }
            } else {
                secondaryBtn.visibility = View.GONE
            }
        }
    }

    protected fun resolveThemeColor(attrRes: Int): Int =
        MaterialColors.getColor(this, attrRes, Color.TRANSPARENT)

    protected fun setHeaderText(@StringRes textRes: Int) {
        glifLayoutOrNull?.setHeaderText(textRes)
    }

    protected fun setHeaderText(text: CharSequence) {
        glifLayoutOrNull?.setHeaderText(text)
    }

    protected fun setDescriptionText(@StringRes textRes: Int) {
        glifLayoutOrNull?.setDescriptionText(textRes)
    }

    protected fun setDescriptionText(text: CharSequence) {
        glifLayoutOrNull?.setDescriptionText(text)
    }

    protected fun setHeaderIcon(@DrawableRes iconRes: Int) {
        glifLayoutOrNull?.icon = ContextCompat.getDrawable(this, iconRes)
    }

    protected fun setPrimaryButton(
        @StringRes textRes: Int,
        @FooterButton.ButtonType buttonType: Int = FooterButton.ButtonType.NEXT,
        enabled: Boolean = true,
        onClick: () -> Unit,
    ): FooterButton? = setPrimaryButton(getString(textRes), buttonType, enabled, onClick)

    protected fun setPrimaryButton(
        text: CharSequence,
        @FooterButton.ButtonType buttonType: Int = FooterButton.ButtonType.NEXT,
        enabled: Boolean = true,
        onClick: () -> Unit,
    ): FooterButton? {
        val mixin = footerBarMixin ?: return null
        val button = FooterButton.Builder(this)
            .setText(text.toString())
            .setButtonType(buttonType)
            .setTheme(com.google.android.setupdesign.R.style.SudGlifButton_Primary)
            .setListener { onClick() }
            .build()
        button.isEnabled = enabled
        mixin.primaryButton = button
        return button
    }

    protected fun setSecondaryButton(
        @StringRes textRes: Int,
        @FooterButton.ButtonType buttonType: Int = FooterButton.ButtonType.SKIP,
        enabled: Boolean = true,
        onClick: () -> Unit,
    ): FooterButton? = setSecondaryButton(getString(textRes), buttonType, enabled, onClick)

    protected fun setSecondaryButton(
        text: CharSequence,
        @FooterButton.ButtonType buttonType: Int = FooterButton.ButtonType.SKIP,
        enabled: Boolean = true,
        onClick: () -> Unit,
    ): FooterButton? {
        val mixin = footerBarMixin ?: return null
        val button = FooterButton.Builder(this)
            .setText(text.toString())
            .setButtonType(buttonType)
            .setTheme(com.google.android.setupdesign.R.style.SudGlifButton_Secondary)
            .setListener { onClick() }
            .build()
        button.isEnabled = enabled
        mixin.secondaryButton = button
        return button
    }

    protected fun clearSecondaryButton() {
        footerBarMixin?.secondaryButton?.visibility = View.GONE
    }

    protected fun setPrimaryButtonEnabled(enabled: Boolean) {
        footerBarMixin?.primaryButton?.isEnabled = enabled
        findViewById<MaterialButton?>(R.id.btn_suw_primary)?.isEnabled = enabled
    }

    protected fun setSecondaryButtonEnabled(enabled: Boolean) {
        footerBarMixin?.secondaryButton?.isEnabled = enabled
        findViewById<MaterialButton?>(R.id.btn_suw_secondary)?.isEnabled = enabled
    }

    protected fun updateSystemBarAppearance(forceDarkBackdrop: Boolean = false) {
        darkSystemBarBackdrop = forceDarkBackdrop
        val isNight = forceDarkBackdrop || isNightMode()
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.isAppearanceLightStatusBars = !isNight
        insetsController.isAppearanceLightNavigationBars = !isNight
    }

    private fun applyAviumTheme() {
        val usePureBlack = sessionState.pureBlackEnabled && isNightMode()
        appliedPureBlackTheme = usePureBlack
        if (usePureBlack) {
            setTheme(R.style.Theme_AviumSetup_PureBlack)
        } else {
            setTheme(baseThemeResId())
        }
    }

    private fun configureSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        SystemBarHelper.setBackButtonVisible(window, showBackButton())
        updateSystemBarAppearance(forceDarkBackdrop = false)
    }

    private fun configureFloatingBackButton() {
        val backMixin = floatingBackButtonMixin ?: return
        if (showBackButton()) {
            backMixin.setVisibility(View.VISIBLE)
            backMixin.setOnClickListener { onNavigateBack() }
        } else {
            backMixin.setVisibility(View.GONE)
        }
    }

    private fun configureBackDispatcher() {
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (allowSystemBack()) {
                        onNavigateBack()
                    }
                }
            },
        )
    }
}
