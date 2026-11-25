/*
 * Copyright (C) 2026 crDroid Android Project
 * Copyright (C) 2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.launcher3.shapes

import android.content.Context
import android.content.pm.LauncherApps
import android.graphics.drawable.Drawable
import android.os.Process
import android.util.Log
import android.widget.ImageView
import androidx.preference.PreferenceViewHolder
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.LauncherAppState
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.R
import com.android.launcher3.graphics.ShapeDelegate
import com.android.launcher3.graphics.ShapeDelegate.Companion.pickBestShape
import com.android.launcher3.graphics.ThemeManager
import com.android.launcher3.icons.BitmapInfo.Companion.FLAG_NO_BADGE
import com.android.launcher3.icons.BitmapInfo.Companion.FLAG_THEMED
import com.android.launcher3.icons.GraphicsUtils
import com.android.launcher3.icons.cache.CacheLookupFlag.Companion.DEFAULT_LOOKUP_FLAG
import com.android.launcher3.icons.pack.RadioHeaderPreference
import com.android.launcher3.model.data.AppInfo
import com.android.launcher3.util.Executors.MAIN_EXECUTOR
import com.android.launcher3.util.Executors.MODEL_EXECUTOR

/** Shows a few of the installed apps in the shape that is selected in the list below. */
class IconShapeHeaderPreference(context: Context, private val target: ShapeTarget) :
    RadioHeaderPreference(context) {

    private var icons: List<ImageView?> = emptyList()
    private var generation = 0
    private var shownKey: String? = null
    private var shownPath: String? = null

    init {
        layoutResource = R.layout.preference_widget_icons_preview
        isSelectable = false
    }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        bindWallpaperBackdrop(holder)
        icons = ICON_IDS.map { holder.findViewById(it) as? ImageView }
        showCurrent()
    }

    override fun onDetached() {
        icons = emptyList()
        super.onDetached()
    }

    override fun onRadioElementSelected(key: String?) {
        shownKey = key
        shownPath = null
        showCurrent()
    }

    /** Shows the apps in the shape drawn by [path], which is not one of the listed shapes. */
    fun showPath(path: String) {
        shownPath = path
        showCurrent()
    }

    private fun showCurrent() {
        if (icons.isEmpty()) return
        val current = ++generation
        val context = context.applicationContext
        val path = shownPath ?: pathOf(context, shownKey)
        // The icon cache expects its model executor, keep the bitmap work off the main thread.
        MODEL_EXECUTOR.execute {
            val drawables = runCatching { loadPreviewIcons(context, path) }
                .onFailure { Log.w(TAG, "Unable to load preview icons", it) }
                .getOrDefault(emptyList())
            MAIN_EXECUTOR.execute {
                if (current != generation) return@execute
                icons.forEachIndexed { index, view -> view?.setImageDrawable(drawables.getOrNull(index)) }
            }
        }
    }

    private fun pathOf(context: Context, key: String?): String {
        val shape =
            when (key) {
                null -> IconShapeSettingsActivity.currentShape(context, target)
                CustomIconShape.KEY -> target.customShape(LauncherPrefs.get(context))?.toModel()
                else -> ShapesProvider.iconShapes.firstOrNull { it.key == key }
            }
        return shape?.pathString ?: defaultPath(context, target)
    }

    private fun loadPreviewIcons(context: Context, path: String): List<Drawable> {
        val user = Process.myUserHandle()
        val launcherApps = context.getSystemService(LauncherApps::class.java) ?: return emptyList()
        val theme = ThemeManager.INSTANCE.get(context)
        val cache = LauncherAppState.getInstance(context).iconCache
        val flag = DEFAULT_LOOKUP_FLAG.withUseLowRes(false).withThemeIcon(theme.isIconThemeEnabled)
        val isFolder = target == ShapeTarget.FOLDER
        val apps =
            launcherApps
                .getActivityList(null, user)
                .distinctBy { it.componentName.packageName }
                .sortedBy { it.label.toString().lowercase() }
                .take(if (isFolder) PREVIEW_APPS + EXPANDED_APPS else PREVIEW_APPS)
                .map { activity ->
                    AppInfo(context, activity, user).also {
                        cache.getTitleAndIcon(it, activity, flag)
                    }
                }
        if (apps.isEmpty()) return emptyList()
        val size = InvariantDeviceProfile.INSTANCE.get(context).iconBitmapSize
        val shape =
            if (isFolder) {
                theme.iconShapeData.value
            } else {
                GraphicsUtils.generateIconShape(size, pickBestShape(path).getPath(size.toFloat()))
            }
        val icons = apps.map { app ->
            val flags =
                app.resolveIconCreationFlags(
                    context,
                    FLAG_NO_BADGE or if (theme.isIconThemeEnabled) FLAG_THEMED else 0,
                )
            app.bitmap.newIcon(context, flags, if (app.supportsCustomShapes(flags)) shape else null)
        }
        val folderShape =
            if (isFolder || IconShapeSettingsActivity.currentShape(context, ShapeTarget.FOLDER) == null) {
                pickBestShape(path)
            } else {
                theme.folderShape
            }
        val folderColor =
            context.getColor(
                if (context.resources.configuration.isNightModeActive) R.color.folder_preview_dark
                else R.color.folder_preview_light
            )
        val closedFolders = if (isFolder) FOLDER_COUNT / 2 else FOLDER_COUNT
        val folders =
            List(closedFolders) { index ->
                FolderPreviewDrawable(
                    folderShape,
                    icons.drop(FOLDER_COUNT + index * 4).take(4),
                    folderColor,
                    size,
                )
            }
        val expandedFolders =
            if (isFolder) {
                val circular =
                    LauncherPrefs.get(context).get(ThemeManager.PREF_CIRCULAR_EXPANDED_FOLDERS)
                val expandedShape =
                    if (circular) ShapeDelegate.Circle() else ShapeDelegate.RoundedSquare(0.3f)
                List(FOLDER_COUNT - closedFolders) { index ->
                    FolderPreviewDrawable(
                        expandedShape,
                        icons.drop(PREVIEW_APPS + index * 7).take(7),
                        folderColor,
                        size,
                        expanded = true,
                    )
                }
            } else {
                emptyList()
            }
        return icons.take(FOLDER_COUNT) + folders + expandedFolders
    }

    companion object {
        private const val TAG = "IconShapeHeader"
        private const val FOLDER_COUNT = 4
        private const val PREVIEW_APPS = FOLDER_COUNT * 5
        private const val EXPANDED_APPS = 14

        /** The outline of the shape used when [target] has no shape of its own selected. */
        @JvmStatic
        fun defaultPath(context: Context, target: ShapeTarget): String {
            if (target == ShapeTarget.ICON) return ""
            return ThemeManager.INSTANCE.get(context).iconState.iconMask
        }

        private val ICON_IDS =
            listOf(
                R.id.pref_icon_a,
                R.id.pref_icon_b,
                R.id.pref_icon_c,
                R.id.pref_icon_d,
                R.id.pref_icon_e,
                R.id.pref_icon_f,
                R.id.pref_icon_g,
                R.id.pref_icon_h,
            )
    }
}
