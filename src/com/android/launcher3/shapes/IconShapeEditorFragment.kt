/*
 * Copyright (C) 2026 crDroid Android Project
 * Copyright (C) 2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.launcher3.shapes

import android.content.Context
import android.os.Bundle
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceScreen
import androidx.preference.SeekBarPreference
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.R
import com.android.launcher3.graphics.ThemeManager.Companion.PREF_CUSTOM_ICON_SHAPE
import com.android.launcher3.graphics.ThemeManager.Companion.PREF_ICON_SHAPE
import com.android.settingslib.widget.SettingsBasePreferenceFragment

/** Edits the style and size of each corner of the custom icon shape. */
class IconShapeEditorFragment : SettingsBasePreferenceFragment() {

    private lateinit var saved: CustomIconShape
    private lateinit var draft: CustomIconShape
    private lateinit var preview: Preference
    private lateinit var apply: Preference
    private val sizePreferences = mutableMapOf<String, SeekBarPreference>()
    private val stylePreferences = mutableMapOf<String, ListPreference>()

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        val context = preferenceManager.context
        saved = CustomIconShape.fromPrefs(LauncherPrefs.get(context)) ?: CustomIconShape.DEFAULT
        draft =
            CustomIconShape.parse(savedInstanceState?.getString(STATE_DRAFT)) ?: saved
        val screen = preferenceManager.createPreferenceScreen(context)

        preview =
            Preference(context).apply {
                key = KEY_PREVIEW
                isPersistent = false
                isSelectable = false
                setTitle(R.string.icon_shape_custom_title)
            }
        screen.addPreference(preview)
        CORNERS.forEach { addCorner(context, screen, it) }
        apply =
            Preference(context).apply {
                key = KEY_APPLY
                isPersistent = false
                setTitle(R.string.icon_shape_apply)
                setOnPreferenceClickListener {
                    LauncherPrefs.get(context)
                        .put(
                            PREF_CUSTOM_ICON_SHAPE to draft.serialize(),
                            PREF_ICON_SHAPE to CustomIconShape.KEY,
                        )
                    activity?.finish()
                    true
                }
            }
        screen.addPreference(apply)
        preferenceScreen = screen
        refresh()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_DRAFT, draft.serialize())
    }

    private fun addCorner(context: Context, screen: PreferenceScreen, corner: Corner) {
        val value = corner.get(draft)
        val title = context.getString(corner.titleId)
        val style =
            ListPreference(context).apply {
                key = corner.key + STYLE_SUFFIX
                this.title = title
                isPersistent = false
                entries =
                    CornerStyle.entries
                        .map { context.getString(styleLabel(it)) }
                        .toTypedArray()
                entryValues = CornerStyle.entries.map { it.key }.toTypedArray()
                this.value = value.style.key
                summary = "%s"
                setOnPreferenceChangeListener { _, newValue ->
                    CornerStyle.fromKey(newValue as String)?.let {
                        draft = corner.set(draft, corner.get(draft).copy(style = it))
                        refresh()
                    }
                    true
                }
            }
        val size =
            SeekBarPreference(context).apply {
                key = corner.key + SIZE_SUFFIX
                this.title = title
                isPersistent = false
                min = 0
                max = 100
                showSeekBarValue = true
                this.value = (value.size * 100).toInt()
                setOnPreferenceChangeListener { _, newValue ->
                    draft =
                        corner.set(
                            draft,
                            corner.get(draft).copy(size = (newValue as Int).coerceIn(0, 100) / 100f),
                        )
                    refresh()
                    true
                }
            }
        stylePreferences[corner.key] = style
        sizePreferences[corner.key] = size
        screen.addPreference(style)
        screen.addPreference(size)
    }

    private fun refresh() {
        preview.icon = IconShapePreviewDrawable(preferenceManager.context, draft.pathString)
        apply.isEnabled = draft != saved
    }

    private fun styleLabel(style: CornerStyle): Int =
        when (style) {
            CornerStyle.ROUND -> R.string.icon_shape_corner_round
            CornerStyle.SMOOTH -> R.string.icon_shape_corner_smooth
            CornerStyle.CUT -> R.string.icon_shape_corner_cut
        }

    private class Corner(
        val key: String,
        val titleId: Int,
        val get: (CustomIconShape) -> ShapeCorner,
        val set: (CustomIconShape, ShapeCorner) -> CustomIconShape,
    )

    private companion object {
        const val STATE_DRAFT = "icon_shape_draft"
        const val KEY_PREVIEW = "pref_icon_shape_preview"
        const val KEY_APPLY = "pref_icon_shape_apply"
        const val STYLE_SUFFIX = "_style"
        const val SIZE_SUFFIX = "_size"

        val CORNERS =
            listOf(
                Corner(
                    "top_left",
                    R.string.icon_shape_corner_top_left,
                    { it.topLeft },
                    { shape, corner -> shape.copy(topLeft = corner) },
                ),
                Corner(
                    "top_right",
                    R.string.icon_shape_corner_top_right,
                    { it.topRight },
                    { shape, corner -> shape.copy(topRight = corner) },
                ),
                Corner(
                    "bottom_left",
                    R.string.icon_shape_corner_bottom_left,
                    { it.bottomLeft },
                    { shape, corner -> shape.copy(bottomLeft = corner) },
                ),
                Corner(
                    "bottom_right",
                    R.string.icon_shape_corner_bottom_right,
                    { it.bottomRight },
                    { shape, corner -> shape.copy(bottomRight = corner) },
                ),
            )
    }
}
