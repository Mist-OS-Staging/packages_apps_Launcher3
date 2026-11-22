/*
 * Copyright (C) 2026 crDroid Android Project
 * Copyright (C) 2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.launcher3.shapes

import android.content.Context
import android.os.Bundle
import androidx.preference.Preference
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.R
import com.android.launcher3.graphics.ThemeManager.Companion.PREF_ICON_SHAPE
import com.android.launcher3.icons.pack.RadioHeaderPreference
import com.android.launcher3.icons.pack.RadioSettingsFragment
import com.android.settingslib.widget.SelectorWithWidgetPreference

/** Lets the user pick the shape of the app icons, with an outline preview of every shape. */
class IconShapeSettingsFragment : RadioSettingsFragment() {

    private var editPreference: Preference? = null

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        super.onCreatePreferences(savedInstanceState, rootKey)
        val screen = preferenceScreen
        val edit =
            Preference(screen.context).apply {
                key = KEY_EDIT_CUSTOM
                isPersistent = false
                order = Int.MAX_VALUE
                setOnPreferenceClickListener {
                    startActivity(IconShapeSettingsActivity.createEditorIntent(it.context))
                    true
                }
            }
        editPreference = edit
        screen.addPreference(edit)
        updateEditPreference()
    }

    override fun onResume() {
        super.onResume()
        reloadPreferences()
        updateEditPreference()
    }

    private fun updateEditPreference() {
        val hasCustom = CustomIconShape.fromPrefs(LauncherPrefs.get(requireContext())) != null
        editPreference?.setTitle(
            if (hasCustom) R.string.icon_shape_custom_edit else R.string.icon_shape_custom_create
        )
    }

    override fun getHeader(context: Context): RadioHeaderPreference =
        IconShapeHeaderPreference(context)

    override fun getPreferences(context: Context): List<SelectorWithWidgetPreference> {
        val current = IconShapeSettingsActivity.currentShape(context)?.key.orEmpty()
        val custom = CustomIconShape.fromPrefs(LauncherPrefs.get(context))?.toModel()
        val options =
            listOfNotNull(custom) + listOf<IconShapeModel?>(null) + ShapesProvider.iconShapes
        return options.map { shape ->
            val key = shape?.key.orEmpty()
            SelectorWithWidgetPreference(context).apply {
                this.key = key
                setTitle(shape?.titleId ?: R.string.icon_shape_default_label)
                isPersistent = false
                icon = IconShapePreviewDrawable(context, shape?.pathString.orEmpty())
                isChecked = key == current
                if (isChecked) setSelectedPreference(this)
            }
        }
    }

    override fun onSelected(key: String) {
        LauncherPrefs.get(requireContext()).put(PREF_ICON_SHAPE, key)
        super.onSelected(key)
    }

    private companion object {
        const val KEY_EDIT_CUSTOM = "pref_icon_shape_edit_custom"
    }
}
