/*
 * Copyright (C) 2026 crDroid Android Project
 * Copyright (C) 2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.launcher3.shapes

import android.content.Context
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.R
import com.android.launcher3.graphics.ThemeManager.Companion.PREF_ICON_SHAPE
import com.android.launcher3.icons.pack.RadioSettingsFragment
import com.android.settingslib.widget.SelectorWithWidgetPreference

/** Lets the user pick the shape of the app icons, with an outline preview of every shape. */
class IconShapeSettingsFragment : RadioSettingsFragment() {

    override fun getPreferences(context: Context): List<SelectorWithWidgetPreference> {
        val current = IconShapeSettingsActivity.currentShape(context)?.key.orEmpty()
        val options =
            listOf<IconShapeModel?>(null) + ShapesProvider.iconShapes.toList()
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
}
