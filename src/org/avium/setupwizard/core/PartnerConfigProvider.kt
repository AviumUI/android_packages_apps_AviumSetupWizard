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

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import com.google.android.setupcompat.partnerconfig.PartnerConfigHelper
import com.google.android.setupdesign.util.ThemeHelper

/**
 * Exposes Glif Expressive + Material You + Day/Night partner configuration flags over
 * {@code content://com.google.android.setupwizard.partner} so both AviumSetupWizard and
 * delegated Settings activities (Wi-Fi, Biometrics, Screen Lock) render with unified
 * Android 17 Glif Expressive styling.
 */
class PartnerConfigProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        return when (method) {
            PartnerConfigHelper.IS_GLIF_EXPRESSIVE_ENABLED ->
                booleanBundle(PartnerConfigHelper.IS_GLIF_EXPRESSIVE_ENABLED, true)

            PartnerConfigHelper.IS_SUW_DAY_NIGHT_ENABLED_METHOD ->
                booleanBundle(PartnerConfigHelper.IS_SUW_DAY_NIGHT_ENABLED_METHOD, true)

            PartnerConfigHelper.IS_DYNAMIC_COLOR_ENABLED_METHOD ->
                booleanBundle(PartnerConfigHelper.IS_DYNAMIC_COLOR_ENABLED_METHOD, true)

            PartnerConfigHelper.IS_FULL_DYNAMIC_COLOR_ENABLED_METHOD ->
                booleanBundle(PartnerConfigHelper.IS_FULL_DYNAMIC_COLOR_ENABLED_METHOD, true)

            PartnerConfigHelper.IS_EXTENDED_PARTNER_CONFIG_ENABLED_METHOD ->
                booleanBundle(PartnerConfigHelper.IS_EXTENDED_PARTNER_CONFIG_ENABLED_METHOD, true)

            PartnerConfigHelper.IS_MATERIAL_YOU_STYLE_ENABLED_METHOD ->
                booleanBundle(PartnerConfigHelper.IS_MATERIAL_YOU_STYLE_ENABLED_METHOD, true)

            PartnerConfigHelper.IS_DELIGHTFUL_SETUP_ENABLED ->
                booleanBundle(PartnerConfigHelper.IS_DELIGHTFUL_SETUP_ENABLED, true)

            PartnerConfigHelper.IS_FONT_WEIGHT_ENABLED_METHOD ->
                booleanBundle(PartnerConfigHelper.IS_FONT_WEIGHT_ENABLED_METHOD, true)

            PartnerConfigHelper.APPLY_GLIF_THEME_CONTROLLED_TRANSITION_METHOD ->
                booleanBundle(PartnerConfigHelper.APPLY_GLIF_THEME_CONTROLLED_TRANSITION_METHOD, true)

            PartnerConfigHelper.GET_SUW_DEFAULT_THEME_STRING_METHOD ->
                Bundle().apply {
                    putString(
                        PartnerConfigHelper.GET_SUW_DEFAULT_THEME_STRING_METHOD,
                        ThemeHelper.THEME_GLIF_EXPRESSIVE,
                    )
                }

            PartnerConfigHelper.SUW_GET_PARTNER_CONFIG_METHOD -> Bundle()

            else -> null
        }
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    private fun booleanBundle(key: String, value: Boolean): Bundle =
        Bundle().apply { putBoolean(key, value) }
}
