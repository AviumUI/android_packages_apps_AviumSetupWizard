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

import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.View
import android.widget.TextView
import com.google.android.material.materialswitch.MaterialSwitch
import org.avium.setupwizard.R
import org.avium.setupwizard.core.BaseSetupActivity
import org.avium.setupwizard.core.SetupStep
import kotlin.math.roundToInt

/**
 * Step 10: Clean MD3E segmented AviumUI experience & display onboarding.
 */
class AviumFeaturesActivity : BaseSetupActivity() {

    override val currentStep: SetupStep = SetupStep.AVIUM_FEATURES
    override val layoutResId: Int = R.layout.activity_avium_features

    private var maxRefreshRateHz: Float = DEFAULT_REFRESH_RATE_HZ
    private var lockHighRefresh: Boolean = false

    override fun onSetupViews(savedInstanceState: Bundle?) {
        val root = findViewById<View>(R.id.features_root)
        val footer = findViewById<View>(R.id.suw_footer_bar)
        applyEdgeToEdgeInsets(root, footer)

        setupExpressiveHeader(
            eyebrowRes = R.string.eyebrow_features,
            titleRes = R.string.title_features_short,
            stepNumber = 3,
            totalSteps = 4,
        )

        setupRefreshRateCard()

        bindSecureToggle(
            rowId = R.id.row_dynamic_island,
            switchId = R.id.switch_dynamic_island,
            key = KEY_DYNAMIC_ISLAND_ENABLED,
            defaultValue = 1,
        )
        bindSecureToggle(
            rowId = R.id.row_status_lyric,
            switchId = R.id.switch_status_lyric,
            key = KEY_STATUS_BAR_LYRIC,
            defaultValue = 0,
        )
        bindSystemToggle(
            rowId = R.id.row_adaptive_brightness,
            switchId = R.id.switch_adaptive_brightness,
            key = Settings.System.SCREEN_BRIGHTNESS_MODE,
            defaultValue = Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC,
            checkedValue = Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC,
            uncheckedValue = Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
        )
        bindSecureToggle(
            rowId = R.id.row_mistouch_prevention,
            switchId = R.id.switch_mistouch_prevention,
            key = KEY_MISTOUCH_PREVENTION,
            defaultValue = 1,
        )
        setupPrivacyGuardToggle()

        setupExpressiveFooter(
            primaryTextRes = R.string.action_next,
            onPrimaryClick = { onNavigateNext() },
            secondaryTextRes = R.string.action_keep_defaults,
            onSecondaryClick = { onNavigateNext() },
        )
    }

    private fun setupRefreshRateCard() {
        val card = findViewById<View>(R.id.card_refresh_rate)
        val badge = findViewById<TextView>(R.id.text_refresh_rate_badge)
        val btnAuto = findViewById<TextView>(R.id.btn_rr_auto)
        val btnHigh = findViewById<TextView>(R.id.btn_rr_high)

        maxRefreshRateHz = resolveMaxRefreshRate()
        sessionState.maxRefreshRateHz = maxRefreshRateHz.roundToInt()

        if (maxRefreshRateHz < HIGH_REFRESH_THRESHOLD_HZ) {
            card.visibility = View.GONE
            return
        }

        val currentMin = Settings.System.getFloat(contentResolver, KEY_MIN_REFRESH_RATE, 0f)
        lockHighRefresh = currentMin >= HIGH_REFRESH_THRESHOLD_HZ
        sessionState.lockRefreshRate = lockHighRefresh

        fun refreshPillUi() {
            val hz = maxRefreshRateHz.roundToInt()
            badge.text = if (lockHighRefresh) {
                getString(R.string.features_rr_badge_high, hz)
            } else {
                getString(R.string.features_rr_badge_auto, hz)
            }
            stylePillButton(btnAuto, !lockHighRefresh)
            stylePillButton(btnHigh, lockHighRefresh)
        }

        refreshPillUi()

        btnAuto.setOnClickListener {
            if (lockHighRefresh) {
                lockHighRefresh = false
                sessionState.lockRefreshRate = false
                applyRefreshRate(lockHigh = false)
                refreshPillUi()
            }
        }
        btnHigh.setOnClickListener {
            if (!lockHighRefresh) {
                lockHighRefresh = true
                sessionState.lockRefreshRate = true
                applyRefreshRate(lockHigh = true)
                refreshPillUi()
            }
        }
    }

    private fun stylePillButton(btn: TextView, active: Boolean) {
        val pillRadius = 999f * resources.displayMetrics.density
        val content = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = pillRadius
            setColor(
                resolveThemeColor(if (active) R.attr.suwPrimaryContainer else R.attr.suwContainer),
            )
        }
        val rippleColor = ColorStateList.valueOf(
            resolveThemeColor(android.R.attr.colorControlHighlight),
        )
        btn.background = RippleDrawable(rippleColor, content, content)
        btn.setTextColor(
            resolveThemeColor(if (active) R.attr.suwOnPrimaryContainer else R.attr.suwOnVariant),
        )
    }

    private fun applyRefreshRate(lockHigh: Boolean) {
        runCatching {
            Settings.System.putFloat(contentResolver, KEY_PEAK_REFRESH_RATE, maxRefreshRateHz)
            Settings.System.putFloat(
                contentResolver,
                KEY_MIN_REFRESH_RATE,
                if (lockHigh) maxRefreshRateHz else 0f,
            )
        }.onFailure { err ->
            Log.w(TAG, "Failed to update refresh rate lockHigh=$lockHigh", err)
        }
    }

    private fun resolveMaxRefreshRate(): Float {
        return runCatching {
            display?.supportedModes?.maxOfOrNull { it.refreshRate } ?: DEFAULT_REFRESH_RATE_HZ
        }.getOrDefault(DEFAULT_REFRESH_RATE_HZ)
    }

    private fun setupPrivacyGuardToggle() {
        val row = findViewById<View>(R.id.row_privacy_guard)
        val toggle = findViewById<MaterialSwitch>(R.id.switch_privacy_guard)

        val launchLevel = Settings.Secure.getInt(
            contentResolver,
            KEY_LAUNCH_PROMPT_LEVEL,
            PROMPT_LEVEL_STANDARD,
        )
        val clipboardLevel = Settings.Secure.getInt(
            contentResolver,
            KEY_CLIPBOARD_PROMPT_LEVEL,
            PROMPT_LEVEL_STANDARD,
        )
        toggle.isChecked = launchLevel >= PROMPT_LEVEL_STANDARD ||
            clipboardLevel >= PROMPT_LEVEL_STANDARD

        row.setOnClickListener { toggle.toggle() }
        toggle.setOnCheckedChangeListener { _, isChecked ->
            val targetLevel = if (isChecked) PROMPT_LEVEL_STANDARD else PROMPT_LEVEL_MINIMAL
            runCatching {
                Settings.Secure.putInt(contentResolver, KEY_LAUNCH_PROMPT_LEVEL, targetLevel)
                Settings.Secure.putInt(contentResolver, KEY_CLIPBOARD_PROMPT_LEVEL, targetLevel)
            }.onFailure { err ->
                Log.w(TAG, "Failed to update Avium privacy prompt levels", err)
            }
        }
    }

    private fun bindSecureToggle(
        rowId: Int,
        switchId: Int,
        key: String,
        defaultValue: Int,
    ) {
        val row = findViewById<View>(rowId)
        val toggle = findViewById<MaterialSwitch>(switchId)
        toggle.isChecked = Settings.Secure.getInt(contentResolver, key, defaultValue) == 1
        row.setOnClickListener { toggle.toggle() }
        toggle.setOnCheckedChangeListener { _, isChecked ->
            runCatching {
                Settings.Secure.putInt(contentResolver, key, if (isChecked) 1 else 0)
            }.onFailure { err ->
                Log.w(TAG, "Failed to update Settings.Secure.$key", err)
            }
        }
    }

    private fun bindSystemToggle(
        rowId: Int,
        switchId: Int,
        key: String,
        defaultValue: Int,
        checkedValue: Int = 1,
        uncheckedValue: Int = 0,
    ) {
        val row = findViewById<View>(rowId)
        val toggle = findViewById<MaterialSwitch>(switchId)
        toggle.isChecked = Settings.System.getInt(contentResolver, key, defaultValue) == checkedValue
        row.setOnClickListener { toggle.toggle() }
        toggle.setOnCheckedChangeListener { _, isChecked ->
            runCatching {
                Settings.System.putInt(
                    contentResolver,
                    key,
                    if (isChecked) checkedValue else uncheckedValue,
                )
            }.onFailure { err ->
                Log.w(TAG, "Failed to update Settings.System.$key", err)
            }
        }
    }

    companion object {
        private const val TAG = "AviumFeaturesStep"
        private const val KEY_DYNAMIC_ISLAND_ENABLED = "avium_dynamic_island_enabled"
        private const val KEY_STATUS_BAR_LYRIC = "status_bar_show_lyric"
        private const val KEY_MISTOUCH_PREVENTION = "nt_mistouch_prevention_enable"
        private const val KEY_LAUNCH_PROMPT_LEVEL = "avium_permission_launch_prompt_level"
        private const val KEY_CLIPBOARD_PROMPT_LEVEL = "avium_permission_clipboard_prompt_level"
        private const val KEY_PEAK_REFRESH_RATE = "peak_refresh_rate"
        private const val KEY_MIN_REFRESH_RATE = "min_refresh_rate"

        private const val PROMPT_LEVEL_MINIMAL = 0
        private const val PROMPT_LEVEL_STANDARD = 1
        private const val DEFAULT_REFRESH_RATE_HZ = 60f
        private const val HIGH_REFRESH_THRESHOLD_HZ = 75f
    }
}
