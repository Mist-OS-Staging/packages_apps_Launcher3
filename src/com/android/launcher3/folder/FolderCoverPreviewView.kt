/*
 * Copyright (C) 2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.launcher3.folder

import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Path
import android.graphics.RectF
import android.view.ContextThemeWrapper
import android.view.View
import android.view.WindowManager
import com.android.axion.blur.AxBlurColors
import com.android.axion.blur.ui.view.AxViewBackdropBlur
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.R
import com.android.launcher3.graphics.ThemeManager
import com.android.launcher3.util.Themes

/** Draws [FolderCover] in the outline of the folder it is going to be applied to. */
internal class FolderCoverPreviewView(context: Context, folderId: Int) : View(context) {
    private val icon = Launcher.ACTIVITY_TRACKER.getCreatedContext<Launcher>()?.findFolderIcon(folderId)
    private val outline = Path().also { path ->
        icon?.getPreviewBackgroundPath(path)
        if (path.isEmpty) path.set(ThemeManager.INSTANCE[context].folderShape.getPath())
    }
    private val outlineBounds = RectF().also { outline.computeBounds(it, true) }
    private val bounds = RectF()
    private val clip = Path()
    private val windowManager = context.getSystemService(WindowManager::class.java)
    private val baseBlurRadius = resources.getDimension(R.dimen.folder_blur_radius)
    private var cornerRadius = 0f
    private val folderColor = icon?.folderBackground?.bgColor ?: Themes.getAttrColor(
        ContextThemeWrapper(context, Themes.getActivityThemeRes(context)), R.attr.folderPreviewColor,
    )
    private val blur = AxViewBackdropBlur(this, false).apply {
        setBlurRadiusPx(baseBlurRadius)
        setOverlayColor(AxBlurColors.surfaceBrightTint(context))
        setPreferSourceBlur(true)
    }
    private var cover: FolderCover? = null
    private var colors: FolderCover.Colors = FolderCover.Colors.resolve(context)
    private var wallpaper: View? = null

    fun bind(cover: FolderCover?, colors: FolderCover.Colors, wallpaper: View?) {
        this.cover = cover
        this.colors = colors
        this.wallpaper = wallpaper
        blur.setSourceView(wallpaper)
        blur.setEnabled(
            cover?.useFolderBackground == true && wallpaper != null &&
                LauncherPrefs.FOLDER_PREVIEW_BLUR.get(context)
        )
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        blur.onAttachedToWindow()
        blur.setSourceView(wallpaper)
    }

    override fun onDetachedFromWindow() {
        blur.onDetachedFromWindow()
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        bounds.set(0f, 0f, w.toFloat(), h.toFloat())
        val fit = Matrix().apply { setRectToRect(outlineBounds, bounds, Matrix.ScaleToFit.CENTER) }
        outline.transform(fit, clip)
        fit.mapRect(bounds, outlineBounds)
        cornerRadius = fit.mapRadius(icon?.previewBackgroundCornerRadius ?: 0f)
    }

    override fun onDraw(canvas: Canvas) {
        val cover = cover ?: return
        val save = canvas.save()
        canvas.clipPath(clip)
        val blurred =
            cover.useFolderBackground && blur.isEnabled() && windowManager?.isCrossWindowBlurEnabled == true &&
                (blur.resolveBlurRadiusPx(baseBlurRadius) > 0f || blur.isTintOverrideEnabled()) &&
                blur.draw(canvas, bounds, clip, cornerRadius)
        if (cover.useFolderBackground && !blurred) canvas.drawColor(folderColor)
        cover.draw(canvas, bounds, colors, if (blurred) FolderIcon.getFolderBlurTint(context) else folderColor)
        canvas.restoreToCount(save)
    }
}
