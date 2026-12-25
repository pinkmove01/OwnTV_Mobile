package tv.own.owntv.mobile.ui.screens.library

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Custom 버전22: the series page's `에피소드 순서` sheet — seasons oldest/newest first, episodes
 * oldest/newest first and `시청한 에피소드 숨기기` — is ONE setting for every series now, instead of a
 * value remembered per series in the database. One process-wide store backed by SharedPreferences,
 * so every show, every reopen and every screen reads the same choice; the sheet's hint now reads
 * "모든 시리즈에 공통 적용됩니다".
 *
 * Any per-series row an earlier build wrote to the database (`SeriesSortOrderDao`) is simply not
 * read any more — the global choice wins.
 */
class EpisodeOrderStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _seasonsDescending = MutableStateFlow(prefs.getBoolean(KEY_SEASONS_DESCENDING, false))

    /** Seasons newest first (`최신 항목부터`); false = oldest first. */
    val seasonsDescending: StateFlow<Boolean> = _seasonsDescending.asStateFlow()

    private val _episodesDescending = MutableStateFlow(prefs.getBoolean(KEY_EPISODES_DESCENDING, false))

    /** Episodes newest first (`최신 항목부터`); false = oldest first. */
    val episodesDescending: StateFlow<Boolean> = _episodesDescending.asStateFlow()

    private val _hideWatched = MutableStateFlow(prefs.getBoolean(KEY_HIDE_WATCHED, false))

    /** Hide finished episodes in the episode list, for every series. */
    val hideWatched: StateFlow<Boolean> = _hideWatched.asStateFlow()

    fun setOrder(seasonsDescending: Boolean, episodesDescending: Boolean) {
        _seasonsDescending.value = seasonsDescending
        _episodesDescending.value = episodesDescending
        prefs.edit()
            .putBoolean(KEY_SEASONS_DESCENDING, seasonsDescending)
            .putBoolean(KEY_EPISODES_DESCENDING, episodesDescending)
            .apply()
    }

    fun setHideWatched(value: Boolean) {
        if (_hideWatched.value == value) return
        _hideWatched.value = value
        prefs.edit().putBoolean(KEY_HIDE_WATCHED, value).apply()
    }

    private companion object {
        const val PREFS_NAME = "owntv_episode_order"
        const val KEY_SEASONS_DESCENDING = "seasons_descending"
        const val KEY_EPISODES_DESCENDING = "episodes_descending"
        const val KEY_HIDE_WATCHED = "hide_watched"
    }
}
