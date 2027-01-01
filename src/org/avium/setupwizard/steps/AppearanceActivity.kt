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

import android.app.UiModeManager
import android.content.res.Configuration
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatDelegate
import com.google.android.material.card.MaterialCardView
import org.avium.setupwizard.R
import org.avium.setupwizard.core.BaseSetupActivity
import org.avium.setupwizard.core.SetupStep

/**
 * Step 8: 3-column mini-phone Appearance selector (Light / Dark / Pure Black OLED)
 * matched 1:1 to the AviumUI 17.2 preview.
 */
class AppearanceActivity : BaseSetupActivity() {

    private enum class ThemeChoice {
        LIGHT,
        DARK,
        PURE_BLACK,
    }

    override val currentStep: SetupStep = SetupStep.APPEARANCE
    override val layoutResId: Int = R.layout.activity_appearance

    private lateinit var cardLight: MaterialCardView
    private lateinit var labelLight: TextView
    private lateinit var cardDark: MaterialCardView
    private lateinit var labelDark: TextView
    private lateinit var cardPureBlack: MaterialCardView
    private lateinit var labelPureBlack: TextView

    private var uiModeManager: UiModeManager? = null
    private var currentChoice: ThemeChoice = ThemeChoice.LIGHT

    override fun onSetupViews(savedInstanceState: Bundle?) {
        val root = findViewById<View>(R.id.appearance_root)
        val footer = findViewById<View>(R.id.suw_footer_bar)
        applyEdgeToEdgeInsets(root, footer)

        setupExpressiveHeader(
            eyebrowRes = R.string.eyebrow_appearance,
            titleRes = R.string.title_appearance_short,
            stepNumber = 1,
            totalSteps = 4,
        )

        uiModeManager = getSystemService(UiModeManager::class.java)

        cardLight = findViewById(R.id.card_theme_light)
        labelLight = findViewById(R.id.label_theme_light)
        cardDark = findViewById(R.id.card_theme_dark)
        labelDark = findViewById(R.id.label_theme_dark)
        cardPureBlack = findViewById(R.id.card_theme_pure_black)
        labelPureBlack = findViewById(R.id.label_theme_pure_black)

        cardLight.checkedIcon = null
        cardDark.checkedIcon = null
        cardPureBlack.checkedIcon = null

        currentChoice = resolveInitialThemeChoice()
        syncSessionState(currentChoice)
        updateSelectionUi(currentChoice)

        cardLight.setOnClickListener { applyThemeChoice(ThemeChoice.LIGHT) }
        cardDark.setOnClickListener { applyThemeChoice(ThemeChoice.DARK) }
        cardPureBlack.setOnClickListener { applyThemeChoice(ThemeChoice.PURE_BLACK) }

        setupExpressiveFooter(
            primaryTextRes = R.string.action_next,
            onPrimaryClick = { onNavigateNext() },
            secondaryTextRes = R.string.action_skip,
            onSecondaryClick = { onNavigateNext() },
        )
    }

    private fun resolveInitialThemeChoice(): ThemeChoice {
        val configIsNight =
            (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
        val isNight = when (sessionState.selectedThemeMode) {
            AppCompatDelegate.MODE_NIGHT_YES -> true
            AppCompatDelegate.MODE_NIGHT_NO -> false
            else -> when (uiModeManager?.nightMode) {
                UiModeManager.MODE_NIGHT_YES -> true
                UiModeManager.MODE_NIGHT_NO -> false
                else -> configIsNight
            }
        }
        val pureBlackFromSetting = Settings.Secure.getInt(
            contentResolver,
            SETTING_PURE_BLACK_THEME,
            if (sessionState.pureBlackEnabled) 1 else 0,
        ) == 1
        return when {
            isNight && (sessionState.pureBlackEnabled || pureBlackFromSetting) -> ThemeChoice.PURE_BLACK
            isNight -> ThemeChoice.DARK
            else -> ThemeChoice.LIGHT
        }
    }

    private fun syncSessionState(choice: ThemeChoice) {
        sessionState.selectedThemeMode = when (choice) {
            ThemeChoice.LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
            ThemeChoice.DARK, ThemeChoice.PURE_BLACK -> AppCompatDelegate.MODE_NIGHT_YES
        }
        sessionState.pureBlackEnabled = choice == ThemeChoice.PURE_BLACK
    }

    private fun applyThemeChoice(choice: ThemeChoice) {
        if (choice == currentChoice) return
        val wasNight =
            (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
        val wasPureBlack = sessionState.pureBlackEnabled

        currentChoice = choice
        syncSessionState(choice)
        updateSelectionUi(choice)

        val wantNight = choice != ThemeChoice.LIGHT
        val wantPureBlack = choice == ThemeChoice.PURE_BLACK

        runCatching {
            Settings.Secure.putInt(
                contentResolver,
                SETTING_PURE_BLACK_THEME,
                if (wantPureBlack) 1 else 0,
            )
        }.onFailure { err ->
            Log.w(TAG, "Unable to persist pure black setting", err)
        }

        val targetUiMode = if (wantNight) {
            UiModeManager.MODE_NIGHT_YES
        } else {
            UiModeManager.MODE_NIGHT_NO
        }
        runCatching {
            uiModeManager?.nightMode = targetUiMode
        }.onFailure { err ->
            Log.w(TAG, "Unable to set system night mode=$targetUiMode", err)
        }

        val delegateMode = if (wantNight) {
            AppCompatDelegate.MODE_NIGHT_YES
        } else {
            AppCompatDelegate.MODE_NIGHT_NO
        }
        val previousDelegateMode = AppCompatDelegate.getDefaultNightMode()
        AppCompatDelegate.setDefaultNightMode(delegateMode)

        if (previousDelegateMode == delegateMode &&
            (wasNight != wantNight || wasPureBlack != wantPureBlack)
        ) {
            recreate()
        }
    }

    private fun updateSelectionUi(selected: ThemeChoice) {
        styleCard(cardLight, labelLight, selected == ThemeChoice.LIGHT)
        styleCard(cardDark, labelDark, selected == ThemeChoice.DARK)
        styleCard(cardPureBlack, labelPureBlack, selected == ThemeChoice.PURE_BLACK)
    }

    private fun styleCard(card: MaterialCardView, label: TextView, selected: Boolean) {
        card.isChecked = selected
        val density = resources.displayMetrics.density
        card.setCardBackgroundColor(
            resolveThemeColor(if (selected) R.attr.suwPrimaryContainer else R.attr.suwSurface),
        )
        card.strokeColor = resolveThemeColor(if (selected) R.attr.suwPrimary else R.attr.suwOutline)
        card.strokeWidth = ((if (selected) 2.5f else 1f) * density).toInt()
        label.setTextColor(
            resolveThemeColor(if (selected) R.attr.suwOnPrimaryContainer else R.attr.suwOnSurface),
        )
    }

    companion object {
        private const val TAG = "AppearanceStep"
        private const val SETTING_PURE_BLACK_THEME = "avium_pure_black_theme"
    }
}
