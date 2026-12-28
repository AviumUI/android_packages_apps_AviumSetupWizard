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

import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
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

/**
 * Base class for every AviumSetupWizard step screen.
 *
 * Supports both native full-bleed Expressive layouts (matched 1:1 to AviumUI 17.2 design)
 * and standard [GlifLayout] step layouts.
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
        configureFloatingBackButton()
        configureBackDispatcher()

        onSetupViews(savedInstanceState)
    }

    override fun onResume() {
        super.onResume()
        SystemBarHelper.setBackButtonVisible(window, showBackButton())
    }

    protected open fun onSetupViews(savedInstanceState: Bundle?) = Unit

    protected open fun onNavigateNext() {
        SetupFlowManager.goNext(this, currentStep)
    }

    protected open fun onNavigateBack() {
        SetupFlowManager.goBack(this)
    }

    /**
     * Applies edge-to-edge status bar & navigation bar insets cleanly to a custom root container.
     */
    protected fun applyEdgeToEdgeInsets(topTarget: View, bottomTarget: View = topTarget) {
        val initialTop = topTarget.paddingTop
        val initialBottom = bottomTarget.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(topTarget) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            topTarget.setPadding(
                topTarget.paddingLeft,
                initialTop + bars.top,
                topTarget.paddingRight,
                if (topTarget === bottomTarget) initialBottom + bars.bottom else topTarget.paddingBottom,
            )
            if (bottomTarget !== topTarget) {
                bottomTarget.setPadding(
                    bottomTarget.paddingLeft,
                    bottomTarget.paddingTop,
                    bottomTarget.paddingRight,
                    initialBottom + bars.bottom,
                )
            }
            insets
        }
        ViewCompat.requestApplyInsets(topTarget)
    }

    /**
     * Configures the unified Expressive step header (`include_suw_header.xml`).
     */
    protected fun setupExpressiveHeader(
        @DrawableRes iconRes: Int,
        @StringRes titleRes: Int,
        activeDotIndex: Int,
        totalDots: Int = 5,
    ) {
        val backBtn = findViewById<ImageButton?>(R.id.btn_suw_back)
        if (backBtn != null) {
            backBtn.visibility = if (showBackButton()) View.VISIBLE else View.INVISIBLE
            backBtn.setOnClickListener { onNavigateBack() }
        }

        val iconView = findViewById<ImageView?>(R.id.suw_step_icon)
        if (iconView != null) {
            iconView.setImageResource(iconRes)
            val tintColor = resolveThemeColor(R.attr.suwOnPrimaryContainer)
            iconView.imageTintList = ColorStateList.valueOf(tintColor)
        }

        findViewById<TextView?>(R.id.suw_step_title)?.setText(titleRes)

        val dotsContainer = findViewById<LinearLayout?>(R.id.suw_progress_dots)
        if (dotsContainer != null) {
            dotsContainer.removeAllViews()
            val density = resources.displayMetrics.density
            val activeColor = resolveThemeColor(R.attr.suwPrimary)
            val inactiveColor = resolveThemeColor(R.attr.suwContainerHigh)
            for (i in 0 until totalDots) {
                val dot = View(this)
                val isCurrent = i == activeDotIndex
                val isDone = i <= activeDotIndex
                val wPx = ((if (isCurrent) 22f else 7f) * density).toInt()
                val hPx = (7f * density).toInt()
                val lp = LinearLayout.LayoutParams(wPx, hPx).apply {
                    if (i > 0) marginStart = (6f * density).toInt()
                }
                dot.layoutParams = lp
                dot.background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = hPx * 0.5f
                    setColor(if (isDone) activeColor else inactiveColor)
                }
                dotsContainer.addView(dot)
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
                secondaryBtn.visibility = View.INVISIBLE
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
        val isNight = forceDarkBackdrop ||
            (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.isAppearanceLightStatusBars = !isNight
        insetsController.isAppearanceLightNavigationBars = !isNight
    }

    private fun applyAviumTheme() {
        val isNight = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        if (sessionState.pureBlackEnabled && isNight) {
            setTheme(R.style.Theme_AviumSetup_PureBlack)
        } else {
            setTheme(baseThemeResId())
        }
    }

    private fun configureSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        updateSystemBarAppearance(forceDarkBackdrop = false)
        SystemBarHelper.setBackButtonVisible(window, showBackButton())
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
