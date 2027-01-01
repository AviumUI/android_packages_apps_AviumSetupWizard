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

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.android.internal.app.LocalePicker
import com.google.android.material.card.MaterialCardView
import com.google.android.material.textfield.TextInputEditText
import com.google.android.setupcompat.template.FooterButton
import com.google.android.setupdesign.GlifRecyclerLayout
import com.google.android.setupdesign.template.RecyclerMixin
import org.avium.setupwizard.R
import org.avium.setupwizard.core.BaseSetupActivity
import org.avium.setupwizard.core.SetupFlowManager
import org.avium.setupwizard.core.SetupStep
import java.util.Locale

/**
 * Searchable system language picker launched from [WelcomeActivity].
 * Uses AOSP's [LocalePicker.getAllAssetLocales] and [LocalePicker.updateLocale].
 */
class LocalePickerActivity : BaseSetupActivity() {

    override val currentStep: SetupStep = SetupStep.WELCOME
    override val layoutResId: Int = R.layout.activity_locale_picker

    private lateinit var recyclerLayout: GlifRecyclerLayout
    private lateinit var adapter: LocaleAdapter
    private var currentSearchQuery: String = ""

    override fun showBackButton(): Boolean = true

    override fun allowSystemBack(): Boolean = true

    override fun onSetupViews(savedInstanceState: Bundle?) {
        recyclerLayout = glifLayout as GlifRecyclerLayout
        recyclerLayout.getMixin(RecyclerMixin::class.java)?.removeDividerInset()

        val activeLocale = Locale.getDefault()
        val entries = loadSupportedLocales(activeLocale)

        adapter = LocaleAdapter(
            allEntries = entries,
            activeLocale = activeLocale,
            onLocaleSelected = ::applyLocaleAndFinish,
        )
        recyclerLayout.setAdapter(adapter)

        currentSearchQuery = savedInstanceState?.getString(KEY_SEARCH_QUERY).orEmpty()

        val searchInput: TextInputEditText? =
            recyclerLayout.findManagedViewById<TextInputEditText>(R.id.locale_search_input)
                ?: glifLayout.findViewById(R.id.locale_search_input)

        if (currentSearchQuery.isNotEmpty()) {
            searchInput?.setText(currentSearchQuery)
            searchInput?.setSelection(currentSearchQuery.length)
            adapter.filter(currentSearchQuery)
        }

        searchInput?.addTextChangedListener(
            object : TextWatcher {
                override fun beforeTextChanged(
                    s: CharSequence?,
                    start: Int,
                    count: Int,
                    after: Int,
                ) = Unit

                override fun onTextChanged(
                    s: CharSequence?,
                    start: Int,
                    before: Int,
                    count: Int,
                ) = Unit

                override fun afterTextChanged(s: Editable?) {
                    currentSearchQuery = s?.toString().orEmpty()
                    adapter.filter(currentSearchQuery)
                    recyclerLayout.updateFooterBarBackground()
                }
            },
        )

        setSecondaryButton(
            textRes = R.string.action_back,
            buttonType = FooterButton.ButtonType.OTHER,
        ) {
            onNavigateBack()
        }
    }

    private fun loadSupportedLocales(uiLocale: Locale): List<LocaleEntry> {
        val rawInfos = runCatching {
            LocalePicker.getAllAssetLocales(this, false)
        }.onFailure { err ->
            Log.e(TAG, "Failed to load system asset locales", err)
        }.getOrDefault(emptyList())

        return if (rawInfos.isNotEmpty()) {
            rawInfos.map { info ->
                val locale = info.locale
                val nativeName = info.label?.takeIf { it.isNotBlank() }
                    ?: capitalize(locale.getDisplayName(locale), locale)
                LocaleEntry(
                    locale = locale,
                    nativeName = nativeName,
                    displayName = capitalize(locale.getDisplayName(uiLocale), uiLocale),
                    englishName = capitalize(locale.getDisplayName(Locale.ENGLISH), Locale.ENGLISH),
                    languageTag = locale.toLanguageTag(),
                )
            }
        } else {
            val fallback = Locale.getDefault()
            listOf(
                LocaleEntry(
                    locale = fallback,
                    nativeName = capitalize(fallback.getDisplayName(fallback), fallback),
                    displayName = capitalize(fallback.getDisplayName(uiLocale), uiLocale),
                    englishName = capitalize(
                        fallback.getDisplayName(Locale.ENGLISH),
                        Locale.ENGLISH,
                    ),
                    languageTag = fallback.toLanguageTag(),
                ),
            )
        }
    }

    private fun applyLocaleAndFinish(selectedLocale: Locale) {
        if (selectedLocale != Locale.getDefault()) {
            runCatching {
                LocalePicker.updateLocale(selectedLocale)
            }.onFailure { err ->
                Log.e(
                    TAG,
                    "Failed to update system locale to ${selectedLocale.toLanguageTag()}",
                    err,
                )
            }
        }
        finish()
        SetupFlowManager.applyBackwardTransition(this)
    }

    private fun capitalize(value: String, locale: Locale): String {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) return trimmed
        return trimmed.replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.titlecase(locale) else ch.toString()
        }
    }

    private data class LocaleEntry(
        val locale: Locale,
        val nativeName: String,
        val displayName: String,
        val englishName: String,
        val languageTag: String,
    )

    private class LocaleAdapter(
        private val allEntries: List<LocaleEntry>,
        activeLocale: Locale,
        private val onLocaleSelected: (Locale) -> Unit,
    ) : RecyclerView.Adapter<LocaleAdapter.LocaleViewHolder>() {

        private val filteredEntries = mutableListOf<LocaleEntry>().apply {
            addAll(allEntries)
        }

        private val activeTag: String = activeLocale.toLanguageTag()
        private val activeLanguage: String = activeLocale.language
        private val activeCountry: String = activeLocale.country
        private val hasExactTagMatch: Boolean =
            allEntries.any { it.languageTag.equals(activeTag, ignoreCase = true) }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): LocaleViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_locale_row, parent, false)
            return LocaleViewHolder(view)
        }

        override fun onBindViewHolder(holder: LocaleViewHolder, position: Int) {
            val entry = filteredEntries[position]
            holder.bind(
                entry = entry,
                isSelected = isActiveLocale(entry),
                onClick = { onLocaleSelected(entry.locale) },
            )
        }

        override fun getItemCount(): Int = filteredEntries.size

        fun filter(rawQuery: String) {
            val query = rawQuery.trim()
            filteredEntries.clear()
            if (query.isEmpty()) {
                filteredEntries.addAll(allEntries)
            } else {
                val lowerQuery = query.lowercase(Locale.ROOT)
                for (entry in allEntries) {
                    if (entry.nativeName.lowercase(Locale.ROOT).contains(lowerQuery) ||
                        entry.displayName.lowercase(Locale.ROOT).contains(lowerQuery) ||
                        entry.englishName.lowercase(Locale.ROOT).contains(lowerQuery) ||
                        entry.languageTag.lowercase(Locale.ROOT).contains(lowerQuery)
                    ) {
                        filteredEntries.add(entry)
                    }
                }
            }
            notifyDataSetChanged()
        }

        private fun isActiveLocale(entry: LocaleEntry): Boolean {
            if (entry.languageTag.equals(activeTag, ignoreCase = true)) {
                return true
            }
            if (!hasExactTagMatch &&
                entry.locale.language.equals(activeLanguage, ignoreCase = true) &&
                entry.locale.country.equals(activeCountry, ignoreCase = true)
            ) {
                return true
            }
            return false
        }

        class LocaleViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val rootCard: MaterialCardView = itemView.findViewById(R.id.locale_row_root)
            private val nativeNameText: TextView = itemView.findViewById(R.id.locale_native_name)
            private val displayNameText: TextView = itemView.findViewById(R.id.locale_name)
            private val checkIcon: ImageView = itemView.findViewById(R.id.locale_check)

            fun bind(entry: LocaleEntry, isSelected: Boolean, onClick: () -> Unit) {
                nativeNameText.text = entry.nativeName
                nativeNameText.textLocale = entry.locale

                if (entry.displayName.isNotEmpty() &&
                    !entry.displayName.equals(entry.nativeName, ignoreCase = true)
                ) {
                    displayNameText.text = entry.displayName
                    displayNameText.visibility = View.VISIBLE
                } else {
                    displayNameText.visibility = View.GONE
                }

                checkIcon.visibility = if (isSelected) View.VISIBLE else View.GONE
                rootCard.setOnClickListener { onClick() }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_SEARCH_QUERY, currentSearchQuery)
    }

    companion object {
        private const val TAG = "LocalePickerActivity"
        private const val KEY_SEARCH_QUERY = "search_query"
    }
}
