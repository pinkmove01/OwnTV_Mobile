package tv.own.owntv.mobile.ui.screens.live

import tv.own.owntv.core.database.entity.ChannelEntity

/**
 * Custom 버전06: the Radio tab's classifier.
 *
 * The catalogue carries no radio flag of its own, so the Radio tab reads what the provider named
 * the channel and its folder. A Korean name simply contains "라디오"; the Latin words are matched
 * only as words of their own — "radio", "fm" and "am" — so DRAMA, FAMILY, STREAM or TEAM never
 * count as AM. (Digit neighbours still match: "FM100" and "KBS 1FM" are radio.)
 */
private val RADIO_LATIN = Regex("(?i)(?<![a-z])(radio|fm|am)(?![a-z])")

internal fun isRadioName(name: String): Boolean {
    if (name.isBlank()) return false
    if (name.contains("라디오")) return true
    return RADIO_LATIN.containsMatchIn(name)
}

/** A radio channel: its folder is one, or the provider named the channel as one. */
internal fun isRadioChannel(channel: ChannelEntity, radioCategoryIds: Set<Long>): Boolean =
    channel.categoryId?.let { it in radioCategoryIds } == true ||
        isRadioName(channel.name) ||
        isRadioName(channel.providerName.orEmpty())
