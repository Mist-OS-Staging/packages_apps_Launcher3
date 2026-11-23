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
import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity

/** Hosts the icon and folder shape pickers and the custom shape editor. */
class IconShapeSettingsActivity : CollapsingToolbarBaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val isEditor = intent.getBooleanExtra(EXTRA_EDITOR, false)
        val target = targetOf(intent)
        setTitle(if (isEditor) target.customTitle else target.title)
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

        const val EXTRA_TARGET = "shape_target"

        @JvmStatic
        fun createIntent(context: Context, target: ShapeTarget): Intent =
            Intent(context, IconShapeSettingsActivity::class.java)
                .putExtra(EXTRA_TARGET, target.name)

        fun createEditorIntent(context: Context, target: ShapeTarget = ShapeTarget.ICON): Intent =
            createIntent(context, target).putExtra(EXTRA_EDITOR, true)

        internal fun targetOf(intent: Intent?): ShapeTarget =
            ShapeTarget.fromName(intent?.getStringExtra(EXTRA_TARGET))

        internal fun currentShape(
            context: Context,
            target: ShapeTarget = ShapeTarget.ICON,
        ): IconShapeModel? =
            when (val key = target.shapePref.get(context)) {
                CustomIconShape.KEY -> target.customShape(LauncherPrefs.get(context))?.toModel()
                else -> ShapesProvider.iconShapes.firstOrNull { it.key == key }
            }

        @JvmStatic
        @JvmOverloads
        fun getCurrentShapeLabel(context: Context, target: ShapeTarget = ShapeTarget.ICON): String =
            context.getString(currentShape(context, target)?.titleId ?: target.defaultLabel)
    }
}
