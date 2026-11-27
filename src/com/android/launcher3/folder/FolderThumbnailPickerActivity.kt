/*
 * Copyright (C) 2024-2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.launcher3.folder

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Outline
import android.graphics.PorterDuff
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.util.Log
import android.view.Gravity
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.appcompat.app.AlertDialog
import androidx.core.graphics.ColorUtils
import androidx.core.widget.NestedScrollView
import com.android.launcher3.R
import com.android.launcher3.settings.preferences.PreviewWallpaper
import com.android.launcher3.util.Executors.MAIN_EXECUTOR
import com.android.launcher3.util.Executors.THREAD_POOL_EXECUTOR
import com.android.launcher3.util.Themes
import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity
import kotlin.math.roundToInt

/** Lets the user pick a symbol, an emoji or a photo as the cover of a folder. */
class FolderThumbnailPickerActivity : CollapsingToolbarBaseActivity() {

    private var folderId = -1
    private var folderName: String? = null
    private var hasCover = false

    private var glyph: String? = null
    private var photo: String? = null
    private var folderBackground: Boolean? = null
    private var showSymbols: Boolean? = null

    private var current: FolderCover? = null
    private var glyphCover: FolderCover? = null
    private var glyphCoverKey: String? = null
    private var photoCover: FolderCover? = null
    private var saving = false
    private var saved = false
    private var failed = false
    private var photoGeneration = 0
    private var coverColors: FolderCover.Colors? = null

    private lateinit var wallpaperView: ImageView
    private lateinit var previewView: FolderCoverPreviewView
    private lateinit var folderBackgroundRow: View
    private lateinit var folderBackgroundSwitch: Switch
    private lateinit var symbolsButton: Button
    private lateinit var emojiButton: Button
    private lateinit var errorText: TextView
    private lateinit var grid: GridLayout
    private lateinit var choosePhotoButton: Button
    private lateinit var applyButton: Button
    private var wallpaperLoaded = false
    private var updatingSwitch = false

    private val pickPhoto = registerForActivityResult(OpenDocument()) { uri ->
        if (uri != null) selectPhoto(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        folderId = intent.getIntExtra(FolderThumbnailManager.EXTRA_FOLDER_ID, -1)
        if (folderId < 0) {
            finish()
            return
        }
        folderName = intent.getStringExtra(FolderThumbnailManager.EXTRA_FOLDER_NAME)
        hasCover = intent.getBooleanExtra(FolderThumbnailManager.EXTRA_HAS_COVER, false)
        setTitle(R.string.folder_thumbnail_set)
        setContentView(R.layout.settings_activity)

        if (savedInstanceState != null) {
            glyph = savedInstanceState.getString(STATE_GLYPH)
            photo = savedInstanceState.getString(STATE_PHOTO)
            if (savedInstanceState.containsKey(STATE_BACKGROUND)) {
                folderBackground = savedInstanceState.getBoolean(STATE_BACKGROUND)
            }
            if (savedInstanceState.containsKey(STATE_SYMBOLS)) {
                showSymbols = savedInstanceState.getBoolean(STATE_SYMBOLS)
            }
        } else {
            glyph = if (hasCover) null else CoverSymbol.FAVORITES.key
        }

        val content = NestedScrollView(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            addView(buildContent())
        }
        findViewById<ViewGroup>(com.android.settingslib.collapsingtoolbar.R.id.content_frame)
            .addView(content)

        loadWallpaper()
        if (hasCover) {
            FolderThumbnailManager.loadAsync(this, folderId) {
                current = it
                refresh()
            }
        }
        photo?.let { decodePhoto(Uri.parse(it)) }
        refresh()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_GLYPH, glyph)
        outState.putString(STATE_PHOTO, photo)
        folderBackground?.let { outState.putBoolean(STATE_BACKGROUND, it) }
        showSymbols?.let { outState.putBoolean(STATE_SYMBOLS, it) }
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            onBackPressedDispatcher.onBackPressed()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    private fun buildContent(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(20))
        }

        val card = FrameLayout(this).apply {
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, dp(28).toFloat())
                }
            }
            setBackgroundColor(ColorUtils.setAlphaComponent(accentColor(), 40))
        }
        wallpaperView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        card.addView(wallpaperView, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        val cardContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(24), dp(20), dp(24))
        }
        previewView = FolderCoverPreviewView(this, folderId).apply {
            contentDescription = getString(R.string.folder_cover_preview)
        }
        cardContent.addView(previewView, LinearLayout.LayoutParams(dp(220), dp(132)))
        if (!folderName.isNullOrBlank()) {
            cardContent.addView(TextView(this).apply {
                text = folderName
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setTextColor(textColor())
                setPadding(dp(14), dp(4), dp(14), dp(4))
                background = GradientDrawable().apply {
                    cornerRadius = dp(20).toFloat()
                    setColor(surfaceColor())
                }
            }, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(8) })
        }
        card.addView(cardContent, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        root.addView(card, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        folderBackgroundSwitch = Switch(this).apply {
            setOnCheckedChangeListener { _, checked ->
                if (!updatingSwitch) {
                    folderBackground = checked
                    refresh()
                }
            }
        }
        folderBackgroundRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(20).toFloat()
                setColor(surfaceColor())
            }
            addView(TextView(context).apply {
                setText(R.string.folder_cover_use_folder_background)
                setTextColor(textColor())
                textSize = 16f
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(folderBackgroundSwitch)
            setOnClickListener { if (folderBackgroundSwitch.isEnabled) folderBackgroundSwitch.toggle() }
        }
        root.addView(folderBackgroundRow, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = dp(12) })

        symbolsButton = Button(this).apply {
            setText(R.string.folder_cover_symbols)
            setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_folder_style_3x3, 0, 0, 0)
            compoundDrawablePadding = dp(6)
            setOnClickListener { showSymbols = true; refresh() }
        }
        emojiButton = Button(this).apply {
            setText(R.string.folder_cover_emoji)
            setOnClickListener { showSymbols = false; refresh() }
        }
        root.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(symbolsButton, LinearLayout.LayoutParams(0, dp(52), 1f).apply { marginEnd = dp(4) })
            addView(emojiButton, LinearLayout.LayoutParams(0, dp(52), 1f).apply { marginStart = dp(4) })
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = dp(12); bottomMargin = dp(4) })

        errorText = TextView(this).apply {
            setText(R.string.folder_cover_save_failed)
            setTextColor(Color.RED)
            visibility = View.GONE
        }
        root.addView(errorText)

        grid = GridLayout(this).apply { columnCount = COLUMNS }
        root.addView(grid, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = dp(8) })

        choosePhotoButton = Button(this).apply {
            setText(R.string.folder_cover_choose_photo)
            setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_folder_thumbnail, 0, 0, 0)
            compoundDrawablePadding = dp(8)
            setOnClickListener {
                try {
                    pickPhoto.launch(arrayOf("image/*"))
                } catch (e: ActivityNotFoundException) {
                    Toast.makeText(context, R.string.folder_thumbnail_failed, Toast.LENGTH_SHORT).show()
                }
            }
        }
        applyButton = Button(this).apply {
            setText(R.string.icon_shape_apply)
            setOnClickListener { applyCover() }
        }
        root.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(choosePhotoButton,
                LinearLayout.LayoutParams(0, dp(52), 1f).apply { marginEnd = dp(5) })
            addView(applyButton,
                LinearLayout.LayoutParams(0, dp(52), 1f).apply { marginStart = dp(5) })
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = dp(16) })
        return root
    }

    private fun loadWallpaper() {
        val appContext = applicationContext
        THREAD_POOL_EXECUTOR.execute {
            val drawable = PreviewWallpaper.load(appContext)
            MAIN_EXECUTOR.execute {
                if (isDestroyed || drawable == null) return@execute
                wallpaperView.setImageDrawable(drawable)
                wallpaperLoaded = true
                refresh()
            }
        }
    }

    private fun selectGlyph(key: String) {
        glyph = key
        photo = null
        photoCover = null
        photoGeneration++
        refresh()
    }

    private fun selectPhoto(uri: Uri) {
        photo = uri.toString()
        photoCover = null
        decodePhoto(uri)
        refresh()
    }

    private fun decodePhoto(uri: Uri) {
        val generation = ++photoGeneration
        val appContext = applicationContext
        THREAD_POOL_EXECUTOR.execute {
            val cover = runCatching {
                FolderCover.photo(FolderThumbnailManager.decodeSquare(appContext, uri))
            }.onFailure { Log.w(TAG, "Unable to read the picked image", it) }.getOrNull()
            MAIN_EXECUTOR.execute {
                if (isDestroyed || generation != photoGeneration) return@execute
                if (cover == null) {
                    Toast.makeText(this, R.string.folder_thumbnail_failed, Toast.LENGTH_SHORT).show()
                    photo = null
                } else {
                    photoCover = cover
                }
                refresh()
            }
        }
    }

    private fun applyCover() {
        val cover = previewCover() ?: return
        if (saving || saved) return
        saving = true
        failed = false
        refresh()
        FolderThumbnailManager.apply(this, folderId, cover) { success ->
            saving = false
            saved = success
            failed = !success
            if (success) finish() else refresh()
        }
    }

    private fun selectedGlyph(): String? = glyph.takeIf { photo == null }

    private fun baseCover(): FolderCover? {
        val selectedGlyph = selectedGlyph()
        return when {
            selectedGlyph != null -> {
                if (glyphCoverKey != selectedGlyph) {
                    glyphCover = FolderCover.fromGlyph(this, selectedGlyph)
                    glyphCoverKey = selectedGlyph
                }
                glyphCover
            }
            photo != null -> photoCover
            else -> current
        }
    }

    private fun useFolderBackground(): Boolean =
        folderBackground ?: (current?.useFolderBackground == true)

    private fun previewCover(): FolderCover? = baseCover()?.withFolderBackground(useFolderBackground())

    private fun refresh() {
        if (folderId < 0 || !::grid.isInitialized) return
        val preview = previewCover()
        val activeGlyph = selectedGlyph() ?: preview?.glyph
        val symbols = showSymbols ?: CoverSymbol.entries.any { it.key == activeGlyph }
        val canEdit = !saving && !saved
        val backgroundChanged =
            current != null && preview?.useFolderBackground != current?.useFolderBackground

        val colors = coverColors ?: FolderCover.Colors.resolve(this).also { coverColors = it }
        previewView.bind(preview, colors, wallpaperView.takeIf { wallpaperLoaded })

        folderBackgroundRow.visibility = if (activeGlyph != null) View.VISIBLE else View.GONE
        updatingSwitch = true
        folderBackgroundSwitch.isChecked = useFolderBackground()
        updatingSwitch = false
        folderBackgroundSwitch.isEnabled = canEdit
        folderBackgroundRow.isEnabled = canEdit

        symbolsButton.isActivated = symbols
        emojiButton.isActivated = !symbols
        highlight(symbolsButton, symbols)
        highlight(emojiButton, !symbols)
        symbolsButton.isEnabled = canEdit
        emojiButton.isEnabled = canEdit

        errorText.visibility = if (failed) View.VISIBLE else View.GONE
        choosePhotoButton.isEnabled = canEdit
        applyButton.isEnabled = canEdit && preview != null &&
            (photo != null || selectedGlyph() != null || backgroundChanged)
        applyButton.setText(if (saving) R.string.folder_cover_saving else R.string.icon_shape_apply)

        grid.removeAllViews()
        if (symbols) {
            CoverSymbol.entries.forEach { symbol ->
                val label = getString(symbol.label)
                grid.addView(choiceView(symbol.key, label, activeGlyph == symbol.key, canEdit, label))
            }
        } else {
            grid.addView(Button(this).apply {
                setText(R.string.folder_cover_custom_emoji)
                isEnabled = canEdit
                setOnClickListener { askCustomEmoji() }
            }, GridLayout.LayoutParams(
                GridLayout.spec(0, COLUMNS), GridLayout.spec(0)).apply {
                width = GridLayout.LayoutParams.WRAP_CONTENT
                height = dp(52)
                setGravity(Gravity.START)
                setMargins(dp(4), dp(4), dp(4), dp(4))
            })
            EMOJI_PRESETS.forEach { emoji ->
                grid.addView(choiceView(emoji, emoji, emoji == activeGlyph, canEdit, null))
            }
        }
    }

    private fun highlight(button: Button, selected: Boolean) {
        button.backgroundTintList =
            ColorStateList.valueOf(if (selected) ColorUtils.setAlphaComponent(accentColor(), 90)
                else surfaceColor())
        button.setTextColor(textColor())
    }

    private fun choiceView(
        key: String, label: String, selected: Boolean, enabled: Boolean, caption: String?,
    ): View {
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(4), dp(10), dp(4), dp(10))
            isEnabled = enabled
            contentDescription = label
            background = GradientDrawable().apply {
                cornerRadius = dp(if (selected) 28 else 16).toFloat()
                setColor(if (selected) ColorUtils.setAlphaComponent(accentColor(), 80) else surfaceColor())
            }
            setOnClickListener { selectGlyph(key) }
        }
        FolderCover.fromGlyph(this, key, 160)?.bitmap?.let { bitmap ->
            tile.addView(ImageView(this).apply {
                setImageBitmap(bitmap)
                setColorFilter(textColor(), PorterDuff.Mode.SRC_IN)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(dp(48), dp(48)))
        }
        if (caption != null) {
            tile.addView(TextView(this).apply {
                text = caption
                gravity = Gravity.CENTER
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
                textSize = 12f
                setTextColor(textColor())
            }, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        val width = (resources.displayMetrics.widthPixels - dp(32)) / COLUMNS - dp(8)
        return tile.also {
            it.layoutParams = GridLayout.LayoutParams().apply {
                this.width = width.coerceAtMost(dp(110))
                height = GridLayout.LayoutParams.WRAP_CONTENT
                setMargins(dp(4), dp(4), dp(4), dp(4))
            }
        }
    }

    private fun askCustomEmoji() {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine()
            setHint(R.string.folder_cover_single_emoji)
        }
        val container = FrameLayout(this).apply {
            setPadding(dp(24), dp(8), dp(24), 0)
            addView(input)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.folder_cover_custom_emoji)
            .setView(container)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                FolderCover.emojiKey(input.text.toString())?.let { selectGlyph(it) }
            }
            .create()
        dialog.setOnShowListener {
            val ok = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            ok.isEnabled = false
            input.addTextChangedListener(object : android.text.TextWatcher {
                override fun afterTextChanged(s: android.text.Editable?) {
                    val value = FolderCover.emojiKey(s?.toString().orEmpty())
                    ok.isEnabled = value != null
                    input.error = if (!s.isNullOrBlank() && value == null) {
                        getString(R.string.folder_cover_single_emoji)
                    } else null
                }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            })
        }
        dialog.show()
    }

    private fun accentColor() = Themes.getAttrColor(this, android.R.attr.colorAccent)

    private fun textColor() = Themes.getAttrColor(this, android.R.attr.textColorPrimary)

    private fun surfaceColor() = ColorUtils.setAlphaComponent(textColor(), 24)

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

    private companion object {
        const val TAG = "FolderThumbnailPicker"
        const val COLUMNS = 4
        const val STATE_GLYPH = "glyph"
        const val STATE_PHOTO = "photo"
        const val STATE_BACKGROUND = "folder_background"
        const val STATE_SYMBOLS = "symbols"

        val EMOJI_PRESETS = listOf(
            "\u2B50", "\u2764\uFE0F", "\uD83C\uDFAE", "\uD83C\uDFB5", "\uD83D\uDCF7", "\uD83C\uDFAC",
            "\uD83D\uDCAC", "\uD83D\uDCDA", "\uD83D\uDCBC", "\uD83E\uDDF0", "\uD83D\uDCB3", "\uD83D\uDED2",
            "\u2708\uFE0F", "\uD83D\uDE80", "\uD83D\uDEB2", "\u26BD", "\uD83C\uDFA8", "\uD83C\uDFA7",
            "\uD83C\uDF31", "\uD83C\uDF19", "\u2600\uFE0F", "\uD83D\uDC31", "\uD83C\uDF52", "\uD83D\uDD25",
        )
    }
}
