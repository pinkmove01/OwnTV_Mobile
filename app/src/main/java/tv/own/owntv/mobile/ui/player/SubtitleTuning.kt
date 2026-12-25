package tv.own.owntv.mobile.ui.player

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/**
 * Custom 버전04: the fine-grained subtitle tuning the pinned core 1.0.73 has no keys for —
 * a vertical position offset (0–40 % of the picture's height) and a user-picked `.ttf` / `.otf`
 * font copied into the app's files dir.
 *
 * The fine subtitle SIZE slider needs no store here: it writes core's own per-engine scale
 * (`subtitleScaleExo` / `subtitleScaleMpv`, 0.5–2.0), which mpv's `sub-scale`, the app's Compose
 * subtitle layer and Media3's `SubtitleView` already all read.
 *
 * One process-wide instance per app: the settings page writes it and the player's subtitle layers
 * collect its flows, so a change shows up on the next cue without a restart.
 */
class SubtitleTuningStore private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _bottomPercent = MutableStateFlow(
        prefs.getInt(KEY_BOTTOM_PERCENT, DEFAULT_BOTTOM_PERCENT).coerceIn(MIN_BOTTOM_PERCENT, MAX_BOTTOM_PERCENT),
    )

    /** How far, as a percentage of the picture's height, subtitles move away from their edge. */
    val bottomPercent: StateFlow<Int> = _bottomPercent.asStateFlow()

    private val _fontName = MutableStateFlow(
        prefs.getString(KEY_FONT_NAME, null)?.takeIf { customFontFile.isFile },
    )

    /** The picked font's display name, or null when the built-in / default font is in use. */
    val fontName: StateFlow<String?> = _fontName.asStateFlow()

    private val _fontRevision = MutableStateFlow(0)

    /** Bumped whenever the custom font is replaced or cleared, so typeface caches refresh. */
    val fontRevision: StateFlow<Int> = _fontRevision.asStateFlow()

    @Volatile
    private var cachedTypeface: Typeface? = null

    /** The copied custom font file (`filesDir/custom_subtitle_font.ttf`). */
    val customFontFile: File get() = File(appContext.filesDir, CUSTOM_FONT_FILE)

    fun setBottomPercent(percent: Int) {
        val value = percent.coerceIn(MIN_BOTTOM_PERCENT, MAX_BOTTOM_PERCENT)
        if (_bottomPercent.value == value) return
        _bottomPercent.value = value
        prefs.edit().putInt(KEY_BOTTOM_PERCENT, value).apply()
    }

    /**
     * Copies the picked `.ttf` / `.otf` document into [customFontFile] and remembers its display
     * name. Returns false (and leaves the previous font alone) if the file cannot be read or is not
     * a font Android can load.
     */
    fun importFont(uri: Uri): Boolean {
        val resolver = appContext.contentResolver
        val displayName = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: CUSTOM_FONT_FILE

        val target = customFontFile
        val copied = runCatching {
            resolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
                true
            } ?: false
        }.getOrDefault(false)
        if (!copied) return false

        // Load it once before remembering it: an image or a broken download must not replace the font.
        val typeface = runCatching { Typeface.createFromFile(target) }.getOrNull()
        if (typeface == null) {
            runCatching { target.delete() }
            return false
        }
        cachedTypeface = typeface
        _fontName.value = displayName
        _fontRevision.value = _fontRevision.value + 1
        prefs.edit().putString(KEY_FONT_NAME, displayName).apply()
        return true
    }

    /** Drops the picked font file and goes back to the default / built-in font. */
    fun clearCustomFont() {
        cachedTypeface = null
        _fontName.value = null
        _fontRevision.value = _fontRevision.value + 1
        prefs.edit().remove(KEY_FONT_NAME).apply()
        runCatching { customFontFile.delete() }
    }

    /** The custom typeface, loaded once from [customFontFile]; null when none is picked. */
    fun typeface(): Typeface? {
        if (_fontName.value == null) return null
        cachedTypeface?.let { return it }
        val loaded = runCatching { Typeface.createFromFile(customFontFile) }.getOrNull()
        cachedTypeface = loaded
        return loaded
    }

    companion object {
        private const val PREFS_NAME = "owntv_subtitle_tuning"
        private const val KEY_BOTTOM_PERCENT = "subtitle_bottom_percent"
        private const val KEY_FONT_NAME = "subtitle_custom_font_name"
        const val CUSTOM_FONT_FILE = "custom_subtitle_font.ttf"

        /** Size slider range, in percent of the renderer's own text size (core stores the scale). */
        const val MIN_SIZE_PERCENT = 50
        const val MAX_SIZE_PERCENT = 200
        const val DEFAULT_SIZE_PERCENT = 100

        /**
         * Vertical offset slider range, in percent of the picture's height.
         *
         * Custom 버전24: raised from 40 % to 50 % — from the bottom edge up to just above the
         * picture's middle — so the player sheet's slider can lift a subtitle clear of bottom
         * overlays. Values already saved (0–40) stay valid.
         */
        const val MIN_BOTTOM_PERCENT = 0
        const val MAX_BOTTOM_PERCENT = 50
        const val DEFAULT_BOTTOM_PERCENT = 0

        @Volatile
        private var instance: SubtitleTuningStore? = null

        fun get(context: Context): SubtitleTuningStore =
            instance ?: synchronized(this) {
                instance ?: SubtitleTuningStore(context).also { instance = it }
            }
    }
}
