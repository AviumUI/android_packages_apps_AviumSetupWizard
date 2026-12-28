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
import android.os.Bundle
import android.view.View
import androidx.activity.OnBackPressedCallback
import androidx.annotation.DrawableRes
import androidx.annotation.LayoutRes
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.google.android.setupcompat.template.FooterBarMixin
import com.google.android.setupcompat.template.FooterButton
import com.google.android.setupcompat.util.SystemBarHelper
import com.google.android.setupdesign.GlifLayout
import com.google.android.setupdesign.template.FloatingBackButtonMixin
import org.avium.setupwizard.R

/**
 * Base class for every AviumSetupWizard step screen.
 *
 * Automatically applies:
 * - Glif Expressive DayNight theme (plus optional Pure Black OLED variant when enabled in dark mode)
 * - Edge-to-edge transparent system bars and SystemBarHelper back-button visibility
 * - FloatingBackButtonMixin and FooterBarMixin convenience helpers
 * - Predictable back navigation (disabled on [SetupStep.WELCOME] and [SetupStep.FINISH])
 */
abstract class BaseSetupActivity : AppCompatActivity() {

    /** The ordered step represented by this Activity. */
    abstract val currentStep: SetupStep

    /** Layout resource whose root view is a [GlifLayout] with id `@+id/setup_wizard_layout`. */
    @get:LayoutRes
    abstract val layoutResId: Int

    protected lateinit var glifLayout: GlifLayout
        private set

    protected val setupApp: AviumSetupApp
        get() = AviumSetupApp.get(this)

    protected val sessionState: SetupSessionState
        get() = setupApp.sessionState

    protected val footerBarMixin: FooterBarMixin?
        get() = if (::glifLayout.isInitialized) {
            glifLayout.getMixin(FooterBarMixin::class.java)
        } else {
            null
        }

    protected val floatingBackButtonMixin: FloatingBackButtonMixin?
        get() = if (::glifLayout.isInitialized) {
            glifLayout.getMixin(FloatingBackButtonMixin::class.java)
        } else {
            null
        }

    /**
     * Whether the system & floating back button should be visible on this screen.
     * Defaults to false on WELCOME and FINISH, true on all intermediate steps.
     */
    open fun showBackButton(): Boolean =
        currentStep != SetupStep.WELCOME && currentStep != SetupStep.FINISH

    /**
     * Whether pressing hardware/gesture Back navigates to the previous step.
     */
    open fun allowSystemBack(): Boolean = showBackButton()

    override fun onCreate(savedInstanceState: Bundle?) {
        applyAviumTheme()
        super.onCreate(savedInstanceState)

        configureSystemBars()
        setContentView(layoutResId)

        glifLayout = findViewById(R.id.setup_wizard_layout)
        configureFloatingBackButton()
        configureBackDispatcher()

        onSetupViews(savedInstanceState)
    }

    override fun onResume() {
        super.onResume()
        SystemBarHelper.setBackButtonVisible(window, showBackButton())
    }

    /**
     * Hook invoked at the end of [onCreate] after [glifLayout], system bars, and back navigation
     * have been configured. Subclasses should bind views and footer buttons here.
     */
    protected open fun onSetupViews(savedInstanceState: Bundle?) = Unit

    /**
     * Advances to the next step in the setup flow. Subclasses may override to validate or persist
     * state before calling `super.onNavigateNext()`.
     */
    protected open fun onNavigateNext() {
        SetupFlowManager.goNext(this, currentStep)
    }

    /**
     * Navigates back to the previous step.
     */
    protected open fun onNavigateBack() {
        SetupFlowManager.goBack(this)
    }

    protected fun setHeaderText(@StringRes textRes: Int) {
        glifLayout.setHeaderText(textRes)
    }

    protected fun setHeaderText(text: CharSequence) {
        glifLayout.setHeaderText(text)
    }

    protected fun setDescriptionText(@StringRes textRes: Int) {
        glifLayout.setDescriptionText(textRes)
    }

    protected fun setDescriptionText(text: CharSequence) {
        glifLayout.setDescriptionText(text)
    }

    protected fun setHeaderIcon(@DrawableRes iconRes: Int) {
        glifLayout.icon = ContextCompat.getDrawable(this, iconRes)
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
    }

    protected fun setSecondaryButtonEnabled(enabled: Boolean) {
        footerBarMixin?.secondaryButton?.isEnabled = enabled
    }

    protected open fun baseThemeResId(): Int = R.style.Theme_AviumSetup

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
