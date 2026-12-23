package tv.own.owntv.mobile.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import tv.own.owntv.mobile.R
import tv.own.owntv.player.TrackLabelKind
import tv.own.owntv.player.TrackOption
import java.util.Locale

/**
 * The final wording of a track row. The engine hands out raw labels, language codes and ordinals and
 * nothing else — a translated word stored in engine state would be the wrong word after a language
 * change — so a nameless track becomes "English" or "Subtitle 2" here and only here.
 */
@Composable
fun TrackOption.displayLabel(): String {
    val configuration = LocalResources.current.configuration
    val locale = if (configuration.locales.isEmpty) Locale.ENGLISH else configuration.locales[0]
    val raw = label.takeIf { it.isNotBlank() }
    val language = lang
        ?.takeIf { it.isNotBlank() && !it.equals("und", ignoreCase = true) }
        ?.let { code ->
            runCatching { Locale.forLanguageTag(code).getDisplayLanguage(locale) }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: code.uppercase(locale)
        }
    val fallback = when (labelKind) {
        TrackLabelKind.AUDIO -> stringResource(R.string.player_audio_track_number, displayNumber())
        TrackLabelKind.SUBTITLE -> stringResource(R.string.player_subtitle_track_number, displayNumber())
    }
    val base = raw ?: language ?: fallback
    if (labelKind != TrackLabelKind.SUBTITLE) return base
    // Custom 버전17: a forced / hearing-impaired (SDH) subtitle track carries the same bare language
    // name as the full track next to it — tag it right in the row so the rows can be told apart.
    val forcedHint = if (forced) stringResource(R.string.player_subtitle_track_forced_hint) else null
    val sdhHint = if (hearingImpaired) stringResource(R.string.player_subtitle_track_sdh_hint) else null
    val hints = listOfNotNull(forcedHint, sdhHint)
    return if (hints.isEmpty()) base else base + " " + hints.joinToString(" ")
}

private fun TrackOption.displayNumber(): Int = (typeIndex.takeIf { it >= 0 } ?: mpvId) + 1
