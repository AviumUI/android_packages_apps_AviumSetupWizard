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
import android.widget.RadioButton
import androidx.appcompat.app.AppCompatDelegate
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import org.avium.setupwizard.R
import org.avium.setupwizard.core.BaseSetupActivity
import org.avium.setupwizard.core.SetupStep

/**
 * Step 8: Lets the user select Light, Dark, or Pure Black OLED appearance with live preview.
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
    private lateinit var radioLight: RadioButton
    private lateinit var cardDark: MaterialCardView
    private lateinit var radioDark: RadioButton
    private lateinit var cardPureBlack: MaterialCardView
    private lateinit var radioPureBlack: RadioButton

    private var uiModeManager: UiModeManager? = null
    private var currentChoice: ThemeChoice = ThemeChoice.LIGHT

    override fun onSetupViews(savedInstanceState: Bundle?) {
        uiModeManager = getSystemService(UiModeManager::class.java)

        cardLight = findViewById(R.id.card_theme_light)
        radioLight = findViewById(R.id.radio_theme_light)
        cardDark = findViewById(R.id.card_theme_dark)
        radioDark = findViewById(R.id.radio_theme_dark)
        cardPureBlack = findViewById(R.id.card_theme_pure_black)
        radioPureBlack = findViewById(R.id.radio_theme_pure_black)

        // RadioButton renders selection state, so suppress MaterialCardView's corner badge icon.
        cardLight.checkedIcon = null
        cardDark.checkedIcon = null
        cardPureBlack.checkedIcon = null

        currentChoice = resolveInitialThemeChoice()
        syncSessionState(currentChoice)
        updateSelectionUi(currentChoice)

        cardLight.setOnClickListener { applyThemeChoice(ThemeChoice.LIGHT) }
        cardDark.setOnClickListener { applyThemeChoice(ThemeChoice.DARK) }
        cardPureBlack.setOnClickListener { applyThemeChoice(ThemeChoice.PURE_BLACK) }

        setPrimaryButton(R.string.action_next) { onNavigateNext() }
        clearSecondaryButton()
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
        val isPureBlack = isNight && (sessionState.pureBlackEnabled || pureBlackFromSetting)

        return when {
            isPureBlack -> ThemeChoice.PURE_BLACK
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

        val wantNight = choice != ThemeChoice.LIGHT
        val wantPureBlack = choice == ThemeChoice.PURE_BLACK

        currentChoice = choice
        syncSessionState(choice)
        updateSelectionUi(choice)

        runCatching {
            Settings.Secure.putInt(
                contentResolver,
                SETTING_PURE_BLACK_THEME,
                if (wantPureBlack) 1 else 0,
            )
        }.onFailure { err ->
            Log.w(TAG, "Failed to persist $SETTING_PURE_BLACK_THEME=$wantPureBlack", err)
        }

        val nightToggleSucceeded = runCatching {
            uiModeManager?.setNightModeActivated(wantNight) ?: false
        }.onFailure { err ->
            Log.w(TAG, "Failed to set nightModeActivated=$wantNight", err)
        }.getOrDefault(false)

        // Switching between Dark and Pure Black keeps uiMode=NIGHT, so recreate explicitly
        // to apply Theme.AviumSetup vs Theme.AviumSetup.PureBlack immediately.
        if (wasNight == wantNight && wasPureBlack != wantPureBlack) {
            recreate()
        } else if (wasNight != wantNight && !nightToggleSucceeded) {
            recreate()
        }
    }

    private fun updateSelectionUi(selected: ThemeChoice) {
        styleSelectableCard(cardLight, radioLight, selected == ThemeChoice.LIGHT)
        styleSelectableCard(cardDark, radioDark, selected == ThemeChoice.DARK)
        styleSelectableCard(cardPureBlack, radioPureBlack, selected == ThemeChoice.PURE_BLACK)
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
        private const val TAG = "AppearanceStep"
        private const val SETTING_PURE_BLACK_THEME = "avium_pure_black_theme"
        private const val SELECTED_STROKE_WIDTH_DP = 2.5f
    }
}
