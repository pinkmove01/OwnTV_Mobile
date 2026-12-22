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

/**
 * Custom 버전08: channels that are NOT radio, however they are named — the user spotted
 * `Arirang Radio` (TV network channel 64) and `MBC 라디오스타` (a talk show, channel 566) in the
 * Radio list. Matched case-insensitively on the name as written and with all whitespace removed
 * (so `라디오 스타` and `Arirang  Radio` also match); only the Radio filter excludes them —
 * 모든 채널 still shows them.
 */
private val RADIO_EXCLUDE = Regex("(?i)(라디오스타|radiostar|아리랑|arirang)")

internal fun isRadioExcludedName(name: String): Boolean =
    RADIO_EXCLUDE.containsMatchIn(name) || RADIO_EXCLUDE.containsMatchIn(name.filterNot { it.isWhitespace() })

internal fun isRadioName(name: String): Boolean {
    if (name.isBlank()) return false
    if (isRadioExcludedName(name)) return false
    if (name.contains("라디오")) return true
    return RADIO_LATIN.containsMatchIn(name)
}

/** A radio channel: its folder is one, or the provider named the channel as one — unless excluded. */
internal fun isRadioChannel(channel: ChannelEntity, radioCategoryIds: Set<Long>): Boolean {
    // The channel's own name always wins: an excluded title stays out even inside a 라디오 folder.
    if (isRadioExcludedName(channel.name)) return false
    return channel.categoryId?.let { it in radioCategoryIds } == true ||
        isRadioName(channel.name) ||
        isRadioName(channel.providerName.orEmpty())
}
