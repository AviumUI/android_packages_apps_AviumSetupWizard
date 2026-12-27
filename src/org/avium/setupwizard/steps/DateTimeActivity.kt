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

import android.app.AlarmManager
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.provider.Settings
import android.text.format.DateFormat
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.android.settingslib.datetime.ZoneGetter
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.setupcompat.template.FooterButton
import org.avium.setupwizard.R
import org.avium.setupwizard.core.BaseSetupActivity
import org.avium.setupwizard.core.SetupStep
import java.util.Calendar
import java.util.Date
import java.util.TimeZone

/**
 * Step 4: Date, time, and time zone configuration.
 * Supports automatic network time/timezone toggles as well as manual timezone, date, and clock
 * pickers backed by [AlarmManager] and SettingsLib's [ZoneGetter].
 */
class DateTimeActivity : BaseSetupActivity() {

    override val currentStep: SetupStep = SetupStep.DATE_TIME
    override val layoutResId: Int = R.layout.activity_date_time

    private lateinit var cardAutoTime: MaterialCardView
    private lateinit var switchAutoTime: MaterialSwitch
    private lateinit var cardAutoTimezone: MaterialCardView
    private lateinit var switchAutoTimezone: MaterialSwitch

    private lateinit var rowTimezone: LinearLayout
    private lateinit var textTimezoneValue: TextView
    private lateinit var rowDate: LinearLayout
    private lateinit var textDateValue: TextView
    private lateinit var rowTime: LinearLayout
    private lateinit var textTimeValue: TextView

    private var timeReceiverRegistered = false
    private var timezoneDialog: AlertDialog? = null
    private var datePickerDialog: DatePickerDialog? = null
    private var timePickerDialog: TimePickerDialog? = null

    private val timeBroadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            updateDateTimeDisplay()
        }
    }

    override fun onSetupViews(savedInstanceState: Bundle?) {
        cardAutoTime = findViewById(R.id.card_auto_time)
        switchAutoTime = findViewById(R.id.switch_auto_time)
        cardAutoTimezone = findViewById(R.id.card_auto_timezone)
        switchAutoTimezone = findViewById(R.id.switch_auto_timezone)

        rowTimezone = findViewById(R.id.row_timezone)
        textTimezoneValue = findViewById(R.id.text_timezone_value)
        rowDate = findViewById(R.id.row_date)
        textDateValue = findViewById(R.id.text_date_value)
        rowTime = findViewById(R.id.row_time)
        textTimeValue = findViewById(R.id.text_time_value)

        val autoTimeEnabled = readGlobalInt(Settings.Global.AUTO_TIME, defaultValue = 1) != 0
        val autoTimezoneEnabled =
            readGlobalInt(Settings.Global.AUTO_TIME_ZONE, defaultValue = 1) != 0

        switchAutoTime.isChecked = autoTimeEnabled
        switchAutoTimezone.isChecked = autoTimezoneEnabled
        updateManualRowStates()

        cardAutoTime.setOnClickListener {
            switchAutoTime.toggle()
        }
        switchAutoTime.setOnCheckedChangeListener { _, isChecked ->
            writeGlobalInt(Settings.Global.AUTO_TIME, if (isChecked) 1 else 0)
            updateManualRowStates()
            updateDateTimeDisplay()
        }

        cardAutoTimezone.setOnClickListener {
            switchAutoTimezone.toggle()
        }
        switchAutoTimezone.setOnCheckedChangeListener { _, isChecked ->
            writeGlobalInt(Settings.Global.AUTO_TIME_ZONE, if (isChecked) 1 else 0)
            updateManualRowStates()
            updateDateTimeDisplay()
        }

        rowTimezone.setOnClickListener {
            if (rowTimezone.isEnabled) {
                showTimezonePickerDialog()
            }
        }

        rowDate.setOnClickListener {
            if (rowDate.isEnabled) {
                showDatePickerDialog()
            }
        }

        rowTime.setOnClickListener {
            if (rowTime.isEnabled) {
                showTimePickerDialog()
            }
        }

        setPrimaryButton(
            textRes = R.string.action_next,
            buttonType = FooterButton.ButtonType.NEXT,
        ) {
            onNavigateNext()
        }

        updateDateTimeDisplay()
    }

    override fun onStart() {
        super.onStart()
        registerTimeReceiver()
        updateDateTimeDisplay()
    }

    override fun onStop() {
        unregisterTimeReceiver()
        super.onStop()
    }

    override fun onDestroy() {
        timezoneDialog?.dismiss()
        timezoneDialog = null
        datePickerDialog?.dismiss()
        datePickerDialog = null
        timePickerDialog?.dismiss()
        timePickerDialog = null
        super.onDestroy()
    }

    private fun registerTimeReceiver() {
        if (timeReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        runCatching {
            registerReceiver(timeBroadcastReceiver, filter, Context.RECEIVER_EXPORTED)
            timeReceiverRegistered = true
        }.onFailure { err ->
            Log.w(TAG, "Failed to register time broadcast receiver", err)
        }
    }

    private fun unregisterTimeReceiver() {
        if (!timeReceiverRegistered) return
        runCatching {
            unregisterReceiver(timeBroadcastReceiver)
        }.onFailure { err ->
            Log.w(TAG, "Failed to unregister time broadcast receiver", err)
        }
        timeReceiverRegistered = false
    }

    private fun readGlobalInt(key: String, defaultValue: Int): Int {
        return runCatching {
            Settings.Global.getInt(contentResolver, key, defaultValue)
        }.getOrDefault(defaultValue)
    }

    private fun writeGlobalInt(key: String, value: Int) {
        runCatching {
            Settings.Global.putInt(contentResolver, key, value)
        }.onFailure { err ->
            Log.w(TAG, "Failed to persist Settings.Global.$key=$value", err)
        }
    }

    private fun updateManualRowStates() {
        val manualTimeEnabled = !switchAutoTime.isChecked
        setRowEnabled(rowDate, manualTimeEnabled)
        setRowEnabled(rowTime, manualTimeEnabled)

        val manualTimezoneEnabled = !switchAutoTimezone.isChecked
        setRowEnabled(rowTimezone, manualTimezoneEnabled)
    }

    private fun setRowEnabled(row: View, enabled: Boolean) {
        row.isEnabled = enabled
        row.isClickable = enabled
        row.alpha = if (enabled) ALPHA_ENABLED else ALPHA_DISABLED
    }

    private fun updateDateTimeDisplay() {
        if (isFinishing || isDestroyed || !::textDateValue.isInitialized) return
        val now = Date()
        val timeZone = TimeZone.getDefault()

        textTimezoneValue.text = runCatching {
            ZoneGetter.getTimeZoneOffsetAndName(this, timeZone, now)
        }.getOrElse {
            timeZone.displayName
        }
        textDateValue.text = DateFormat.getLongDateFormat(this).format(now)
        textTimeValue.text = DateFormat.getTimeFormat(this).format(now)
    }

    private fun showTimezonePickerDialog() {
        if (isFinishing || isDestroyed) return
        timezoneDialog?.dismiss()

        val zones = loadTimeZoneItems()
        val currentTzId = TimeZone.getDefault().id
        val selectedIndex = zones.indexOfFirst { it.id == currentTzId }

        val recyclerView = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@DateTimeActivity)
            val verticalPadding = resources.getDimensionPixelSize(R.dimen.avium_space_sm)
            setPadding(0, verticalPadding, 0, verticalPadding)
            clipToPadding = false
        }

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.date_time_pick_timezone_title)
            .setView(recyclerView)
            .setNegativeButton(R.string.action_cancel, null)
            .create()

        recyclerView.adapter = TimeZoneAdapter(
            items = zones,
            selectedId = currentTzId,
            onSelect = { chosen ->
                applyTimeZone(chosen.id)
                dialog.dismiss()
            },
        )
        if (selectedIndex >= 0) {
            recyclerView.scrollToPosition(selectedIndex)
        }

        timezoneDialog = dialog
        dialog.show()
    }

    private fun loadTimeZoneItems(): List<TimeZoneItem> {
        val rawZones = runCatching {
            ZoneGetter.getZonesList(this)
        }.onFailure { err ->
            Log.e(TAG, "Failed to query ZoneGetter.getZonesList", err)
        }.getOrDefault(emptyList())

        return rawZones.mapNotNull { entry ->
            val id = entry[ZoneGetter.KEY_ID] as? String ?: return@mapNotNull null
            val displayLabel = (entry[ZoneGetter.KEY_DISPLAY_LABEL] as? CharSequence) ?: id
            val offsetLabel = (entry[ZoneGetter.KEY_OFFSET_LABEL] as? CharSequence) ?: ""
            val offsetMillis = (entry[ZoneGetter.KEY_OFFSET] as? Int) ?: 0
            TimeZoneItem(
                id = id,
                displayLabel = displayLabel,
                offsetLabel = offsetLabel,
                offsetMillis = offsetMillis,
            )
        }.sortedWith(
            compareBy<TimeZoneItem> { it.offsetMillis }
                .thenBy { it.displayLabel.toString() },
        )
    }

    private fun applyTimeZone(tzId: String) {
        val alarmManager = getSystemService(AlarmManager::class.java)
        if (alarmManager == null) {
            Log.w(TAG, "AlarmManager unavailable; cannot set time zone to $tzId")
            return
        }
        runCatching {
            alarmManager.setTimeZone(tzId)
        }.onFailure { err ->
            Log.e(TAG, "Failed to set system time zone to $tzId", err)
        }
        updateDateTimeDisplay()
    }

    private fun showDatePickerDialog() {
        if (isFinishing || isDestroyed) return
        datePickerDialog?.dismiss()

        val now = Calendar.getInstance()
        datePickerDialog = DatePickerDialog(
            this,
            { _, year, month, dayOfMonth ->
                val cal = Calendar.getInstance().apply {
                    set(Calendar.YEAR, year)
                    set(Calendar.MONTH, month)
                    set(Calendar.DAY_OF_MONTH, dayOfMonth)
                }
                applySystemTime(cal.timeInMillis)
            },
            now.get(Calendar.YEAR),
            now.get(Calendar.MONTH),
            now.get(Calendar.DAY_OF_MONTH),
        ).also { it.show() }
    }

    private fun showTimePickerDialog() {
        if (isFinishing || isDestroyed) return
        timePickerDialog?.dismiss()

        val now = Calendar.getInstance()
        timePickerDialog = TimePickerDialog(
            this,
            { _, hourOfDay, minute ->
                val cal = Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, hourOfDay)
                    set(Calendar.MINUTE, minute)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                applySystemTime(cal.timeInMillis)
            },
            now.get(Calendar.HOUR_OF_DAY),
            now.get(Calendar.MINUTE),
            DateFormat.is24HourFormat(this),
        ).also { it.show() }
    }

    private fun applySystemTime(epochMillis: Long) {
        if (epochMillis < MIN_VALID_EPOCH_MS) {
            Log.w(TAG, "Ignoring out-of-range timestamp: $epochMillis")
            return
        }
        val alarmManager = getSystemService(AlarmManager::class.java)
        if (alarmManager == null) {
            Log.w(TAG, "AlarmManager unavailable; cannot set system time")
            return
        }
        runCatching {
            alarmManager.setTime(epochMillis)
        }.onFailure { err ->
            Log.e(TAG, "Failed to set system time to $epochMillis", err)
        }
        updateDateTimeDisplay()
    }

    private data class TimeZoneItem(
        val id: String,
        val displayLabel: CharSequence,
        val offsetLabel: CharSequence,
        val offsetMillis: Int,
    )

    private class TimeZoneAdapter(
        private val items: List<TimeZoneItem>,
        private val selectedId: String,
        private val onSelect: (TimeZoneItem) -> Unit,
    ) : RecyclerView.Adapter<TimeZoneAdapter.TimeZoneViewHolder>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TimeZoneViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_timezone_row, parent, false)
            return TimeZoneViewHolder(view)
        }

        override fun onBindViewHolder(holder: TimeZoneViewHolder, position: Int) {
            val item = items[position]
            holder.bind(
                item = item,
                isSelected = item.id == selectedId,
                onClick = { onSelect(item) },
            )
        }

        override fun getItemCount(): Int = items.size

        class TimeZoneViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val rootRow: View = itemView.findViewById(R.id.timezone_row_root)
            private val nameText: TextView = itemView.findViewById(R.id.timezone_name)
            private val offsetText: TextView = itemView.findViewById(R.id.timezone_offset)
            private val checkIcon: ImageView = itemView.findViewById(R.id.timezone_check)

            fun bind(item: TimeZoneItem, isSelected: Boolean, onClick: () -> Unit) {
                nameText.text = item.displayLabel
                offsetText.text = item.offsetLabel
                checkIcon.visibility = if (isSelected) View.VISIBLE else View.GONE
                rootRow.setOnClickListener { onClick() }
            }
        }
    }

    companion object {
        private const val TAG = "DateTimeActivity"
        private const val MIN_VALID_EPOCH_MS = 1_000_000_000_000L
        private const val ALPHA_ENABLED = 1.0f
        private const val ALPHA_DISABLED = 0.45f
    }
}
