/*
 * Copyright (C) 2026 crDroid Android Project
 * Copyright (C) 2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.launcher3.shapes

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.MenuItem
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.R
import com.android.launcher3.graphics.ThemeManager.Companion.PREF_ICON_SHAPE
import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity

/** Hosts the icon shape picker and the custom shape editor. */
class IconShapeSettingsActivity : CollapsingToolbarBaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val isEditor = intent.getBooleanExtra(EXTRA_EDITOR, false)
        if (isEditor) setTitle(R.string.icon_shape_custom_title)
        setContentView(R.layout.settings_activity)
        if (savedInstanceState == null) {
            supportFragmentManager
                .beginTransaction()
                .replace(
                    com.android.settingslib.collapsingtoolbar.R.id.content_frame,
                    if (isEditor) IconShapeEditorFragment() else IconShapeSettingsFragment(),
                )
                .commit()
        }
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            onBackPressedDispatcher.onBackPressed()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    companion object {
        private const val EXTRA_EDITOR = "icon_shape_editor"

        fun createEditorIntent(context: Context): Intent =
            Intent(context, IconShapeSettingsActivity::class.java).putExtra(EXTRA_EDITOR, true)

        internal fun currentShape(context: Context): IconShapeModel? =
            when (val key = PREF_ICON_SHAPE.get(context)) {
                CustomIconShape.KEY ->
                    CustomIconShape.fromPrefs(LauncherPrefs.get(context))?.toModel()
                else -> ShapesProvider.iconShapes.firstOrNull { it.key == key }
            }

        @JvmStatic
        fun getCurrentShapeLabel(context: Context): String =
            context.getString(currentShape(context)?.titleId ?: R.string.icon_shape_default_label)
    }
}
