/*
 * Copyright (C) 2026 crDroid Android Project
 * Copyright (C) 2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.launcher3.shapes

import android.content.Context
import android.os.Bundle
import androidx.preference.Preference
import androidx.preference.SwitchPreferenceCompat
import com.android.launcher3.graphics.ThemeManager.Companion.PREF_CIRCULAR_EXPANDED_FOLDERS
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.R
import com.android.launcher3.icons.pack.RadioHeaderPreference
import com.android.launcher3.icons.pack.RadioSettingsFragment
import com.android.settingslib.widget.SelectorWithWidgetPreference

/** Lets the user pick the shape of the app icons or folders, with a preview of every shape. */
class IconShapeSettingsFragment : RadioSettingsFragment() {

    private val target: ShapeTarget
        get() = IconShapeSettingsActivity.targetOf(requireActivity().intent)

    private var editPreference: Preference? = null

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        super.onCreatePreferences(savedInstanceState, rootKey)
        val screen = preferenceScreen
        if (target == ShapeTarget.FOLDER) {
            screen.addPreference(
                SwitchPreferenceCompat(screen.context).apply {
                    key = KEY_CIRCULAR_EXPANDED
                    isPersistent = false
                    order = Int.MAX_VALUE - 2
                    setTitle(R.string.folder_shape_circular_expanded_title)
                    setSummary(R.string.folder_shape_circular_expanded_summary)
                    isChecked = LauncherPrefs.get(screen.context).get(PREF_CIRCULAR_EXPANDED_FOLDERS)
                    setOnPreferenceChangeListener { _, value ->
                        LauncherPrefs.get(screen.context)
                            .put(PREF_CIRCULAR_EXPANDED_FOLDERS, value as Boolean)
                        reloadPreferences()
                        true
                    }
                }
            )
            screen.addPreference(
                Preference(screen.context).apply {
                    key = KEY_SCOPE
                    isPersistent = false
                    isSelectable = false
                    order = Int.MAX_VALUE - 1
                    setSummary(R.string.folder_shape_normal_only)
                }
            )
        }
        val edit =
            Preference(screen.context).apply {
                key = KEY_EDIT_CUSTOM
                isPersistent = false
                order = Int.MAX_VALUE
                setOnPreferenceClickListener {
                    startActivity(IconShapeSettingsActivity.createEditorIntent(it.context, target))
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
        val hasCustom = target.customShape(LauncherPrefs.get(requireContext())) != null
        editPreference?.setTitle(if (hasCustom) target.customEdit else target.customCreate)
    }

    override fun getHeader(context: Context): RadioHeaderPreference =
        IconShapeHeaderPreference(context, target)

    override fun getPreferences(context: Context): List<SelectorWithWidgetPreference> {
        val current = IconShapeSettingsActivity.currentShape(context, target)?.key.orEmpty()
        val custom = target.customShape(LauncherPrefs.get(context))?.toModel()
        val options =
            listOfNotNull(custom) + listOf<IconShapeModel?>(null) + ShapesProvider.iconShapes
        return options.map { shape ->
            val key = shape?.key.orEmpty()
            SelectorWithWidgetPreference(context).apply {
                this.key = key
                setTitle(shape?.titleId ?: target.defaultLabel)
                isPersistent = false
                icon =
                    IconShapePreviewDrawable(
                        context,
                        shape?.pathString ?: IconShapeHeaderPreference.defaultPath(context, target),
                    )
                isChecked = key == current
                if (isChecked) setSelectedPreference(this)
            }
        }
    }

    override fun onSelected(key: String) {
        LauncherPrefs.get(requireContext()).put(target.shapePref, key)
        super.onSelected(key)
    }

    private companion object {
        const val KEY_EDIT_CUSTOM = "pref_icon_shape_edit_custom"
        const val KEY_CIRCULAR_EXPANDED = "pref_folder_shape_circular_expanded"
        const val KEY_SCOPE = "pref_icon_shape_scope"
    }
}
