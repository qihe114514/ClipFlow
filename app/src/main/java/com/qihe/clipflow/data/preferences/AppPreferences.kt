package com.qihe.clipflow.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.qihe.clipflow.data.music.encodePlaylistAliases
import com.qihe.clipflow.data.music.encodePlaylistOrder
import com.qihe.clipflow.data.music.encodeSavedPlaylists
import com.qihe.clipflow.data.music.parsePlaylistAliases
import com.qihe.clipflow.data.music.parsePlaylistOrder
import com.qihe.clipflow.data.music.parseSavedPlaylists
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "clipflow_settings")
private val defaultBottomBarOrder = listOf("home", "video", "music")

/**
 * 旧版本按平台分页时持久化的路由键。
 * 视频解析合并成一个入口后，三个平台键都要映射到 video，
 * 否则老用户升级后底栏会缺项（他们存的是 douyin/xiaohongshu/bilibili）。
 */
private val legacyRouteAliases = mapOf(
    "douyin" to "video",
    "xiaohongshu" to "video",
    "bilibili" to "video",
)

internal fun normalizeLegacyRoute(route: String): String = legacyRouteAliases[route] ?: route

/**
 * 解析底栏顺序配置。任何非法输入（null/空/非 JSON/空数组）都回退到全部默认页，
 * 保证老版本或损坏的配置不会导致底栏缺项。
 */
internal fun parseBottomBarOrder(raw: String?): List<String> {
    if (raw.isNullOrBlank()) return defaultBottomBarOrder
    val parsed = runCatching {
        com.google.gson.Gson().fromJson(raw, Array<String>::class.java)
    }.getOrNull()
    val cleaned = parsed.orEmpty()
        .mapNotNull { it?.trim() }
        .filter { it.isNotBlank() }
        .map(::normalizeLegacyRoute)
        .distinct()
    return cleaned.ifEmpty { defaultBottomBarOrder }
}

class AppPreferences(private val context: Context) {

    companion object {
        // 保存路径
        val KEY_SAVE_PATH = stringPreferencesKey("save_path")
        val KEY_VIDEO_SAVE_PATH = stringPreferencesKey("video_save_path")
        val KEY_IMAGE_SAVE_PATH = stringPreferencesKey("image_save_path")
        val KEY_AUDIO_SAVE_PATH = stringPreferencesKey("audio_save_path")

        // 默认打开页面: home / douyin / xiaohongshu
        val KEY_DEFAULT_PAGE = stringPreferencesKey("default_page")

        // 底栏按钮排序: JSON 数组如 ["home","douyin","xiaohongshu"]
        val KEY_BOTTOM_BAR_ORDER = stringPreferencesKey("bottom_bar_order")

        // 背景壁纸 URI（空 = 使用内置默认壁纸）
        val KEY_WALLPAPER_URI = stringPreferencesKey("wallpaper_uri")

        // 外观模式: system / light / dark；动态配色默认开启
        val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        val KEY_DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")

        // 壁纸档位预设: off / low / medium / high；对比度: low / default / high
        val KEY_WALLPAPER_OPACITY_PRESET = stringPreferencesKey("wallpaper_opacity_preset")
        val KEY_WALLPAPER_CONTRAST_PRESET = stringPreferencesKey("wallpaper_contrast_preset")

        // 卡片/按钮玻璃效果档位预设: off / low / medium / high
        val KEY_GLASS_CARD_PRESET = stringPreferencesKey("glass_card_preset")
        val KEY_GLASS_BUTTON_PRESET = stringPreferencesKey("glass_button_preset")

        // 卡片/按钮额外模糊度档位预设: off / low / medium / high
        val KEY_GLASS_CARD_BLUR_PRESET = stringPreferencesKey("glass_card_blur_preset")
        val KEY_GLASS_BUTTON_BLUR_PRESET = stringPreferencesKey("glass_button_blur_preset")

        // 用户是否已同意隐私政策
        val KEY_PRIVACY_AGREED = booleanPreferencesKey("privacy_agreed")

        // 新手教程是否已展示
        val KEY_TUTORIAL_SHOWN = booleanPreferencesKey("tutorial_shown")

        // 歌词渲染方式: auto / amll / plain
        val KEY_LYRIC_RENDER_MODE = stringPreferencesKey("lyric_render_mode")
        val KEY_LYRIC_BLUR = booleanPreferencesKey("lyric_blur")
        val KEY_LYRIC_FONT_SIZE = intPreferencesKey("lyric_font_size")
        val KEY_LYRIC_FONT_WEIGHT = intPreferencesKey("lyric_font_weight")
        val KEY_LYRIC_SPRING = booleanPreferencesKey("lyric_spring")
        val KEY_LYRIC_SCALE = booleanPreferencesKey("lyric_scale")
        val KEY_LYRIC_WORD_FADE = floatPreferencesKey("lyric_word_fade")
        val KEY_PLAYER_BACKGROUND = stringPreferencesKey("player_background")

        // 音乐页手动添加的歌单（JSON 数组）
        val KEY_MUSIC_PLAYLISTS = stringPreferencesKey("music_playlists")

        // 歌单本地备注名（JSON 对象：playlistId -> 备注名）
        val KEY_MUSIC_PLAYLIST_ALIASES = stringPreferencesKey("music_playlist_aliases")

        // 歌单显示顺序（JSON 数组：playlistId 列表）
        val KEY_MUSIC_PLAYLIST_ORDER = stringPreferencesKey("music_playlist_order")
    }

    val videoSavePath: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[KEY_VIDEO_SAVE_PATH] ?: ""
    }
    val savePath: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[KEY_SAVE_PATH] ?: ""
    }

    val imageSavePath: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[KEY_IMAGE_SAVE_PATH] ?: ""
    }

    val audioSavePath: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[KEY_AUDIO_SAVE_PATH] ?: ""
    }

    val defaultPage: Flow<String> = context.dataStore.data.map { prefs ->
        // 老版本可能把默认页存成 douyin / xiaohongshu / bilibili，统一映射到合并入口。
        normalizeLegacyRoute(prefs[KEY_DEFAULT_PAGE] ?: "home")
    }

    val bottomBarOrder: Flow<List<String>> = context.dataStore.data.map { prefs ->
        parseBottomBarOrder(prefs[KEY_BOTTOM_BAR_ORDER])
    }

    val wallpaperUri: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[KEY_WALLPAPER_URI] ?: ""
    }

    val themeMode: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[KEY_THEME_MODE] ?: "system"
    }

    val dynamicColor: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_DYNAMIC_COLOR] ?: true
    }

    val wallpaperOpacityPreset: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[KEY_WALLPAPER_OPACITY_PRESET] ?: "medium"
    }

    val wallpaperContrastPreset: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[KEY_WALLPAPER_CONTRAST_PRESET] ?: "default"
    }

    val glassCardPreset: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[KEY_GLASS_CARD_PRESET] ?: "medium"
    }

    val glassButtonPreset: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[KEY_GLASS_BUTTON_PRESET] ?: "medium"
    }

    val glassCardBlurPreset: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[KEY_GLASS_CARD_BLUR_PRESET] ?: "medium"
    }

    val glassButtonBlurPreset: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[KEY_GLASS_BUTTON_BLUR_PRESET] ?: "low"
    }

    val privacyAgreed: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_PRIVACY_AGREED] ?: false
    }

    val tutorialShown: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_TUTORIAL_SHOWN] ?: false
    }

    val lyricRenderMode: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[KEY_LYRIC_RENDER_MODE] ?: "auto"
    }

    val lyricSettings: Flow<LyricSettings> = context.dataStore.data.map { prefs ->
        LyricSettings(
            blur = prefs[KEY_LYRIC_BLUR] ?: LyricSettings.DEFAULT.blur,
            fontSizeSp = prefs[KEY_LYRIC_FONT_SIZE] ?: LyricSettings.DEFAULT.fontSizeSp,
            fontWeight = prefs[KEY_LYRIC_FONT_WEIGHT] ?: 700,
            spring = prefs[KEY_LYRIC_SPRING] ?: true,
            scale = prefs[KEY_LYRIC_SCALE] ?: true,
            wordFadeWidth = prefs[KEY_LYRIC_WORD_FADE] ?: 0.5f,
        ).sanitized()
    }

    val playerBackground: Flow<PlayerBackgroundMode> = context.dataStore.data.map { prefs ->
        PlayerBackgroundMode.fromPersisted(prefs[KEY_PLAYER_BACKGROUND])
    }

    suspend fun setPlayerBackground(mode: PlayerBackgroundMode) {
        context.dataStore.edit { prefs -> prefs[KEY_PLAYER_BACKGROUND] = mode.persistedValue }
    }

    suspend fun setLyricSettings(settings: LyricSettings) {
        val sanitized = settings.sanitized()
        context.dataStore.edit { prefs ->
            prefs[KEY_LYRIC_BLUR] = sanitized.blur
            prefs[KEY_LYRIC_FONT_SIZE] = sanitized.fontSizeSp
            prefs[KEY_LYRIC_FONT_WEIGHT] = sanitized.fontWeight
            prefs[KEY_LYRIC_SPRING] = sanitized.spring
            prefs[KEY_LYRIC_SCALE] = sanitized.scale
            prefs[KEY_LYRIC_WORD_FADE] = sanitized.wordFadeWidth
        }
    }

    // ========== Setters ==========

    suspend fun setSavePath(path: String) {
        context.dataStore.edit { prefs ->
            prefs[KEY_SAVE_PATH] = path
        }
    }

    suspend fun setVideoSavePath(path: String) {
        context.dataStore.edit { prefs ->
            prefs[KEY_VIDEO_SAVE_PATH] = path
        }
    }

    suspend fun setImageSavePath(path: String) {
        context.dataStore.edit { prefs ->
            prefs[KEY_IMAGE_SAVE_PATH] = path
        }
    }

    suspend fun setAudioSavePath(path: String) {
        context.dataStore.edit { prefs ->
            prefs[KEY_AUDIO_SAVE_PATH] = path
        }
    }

    suspend fun setDefaultPage(page: String) {
        context.dataStore.edit { prefs ->
            prefs[KEY_DEFAULT_PAGE] = page
        }
    }

    suspend fun setBottomBarOrder(order: List<String>) {
        val json = order.joinToString(",") { "\"$it\"" }.let { "[$it]" }
        context.dataStore.edit { prefs ->
            prefs[KEY_BOTTOM_BAR_ORDER] = json
        }
    }

    suspend fun setWallpaperUri(uri: String) {
        context.dataStore.edit { prefs ->
            prefs[KEY_WALLPAPER_URI] = uri
        }
    }

    suspend fun setThemeMode(mode: String) {
        context.dataStore.edit { prefs ->
            prefs[KEY_THEME_MODE] = mode
        }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_DYNAMIC_COLOR] = enabled
        }
    }

    suspend fun setWallpaperOpacityPreset(preset: String) {
        context.dataStore.edit { prefs ->
            prefs[KEY_WALLPAPER_OPACITY_PRESET] = preset
        }
    }

    suspend fun setWallpaperContrastPreset(preset: String) {
        context.dataStore.edit { prefs ->
            prefs[KEY_WALLPAPER_CONTRAST_PRESET] = preset
        }
    }

    suspend fun setGlassCardPreset(preset: String) {
        context.dataStore.edit { prefs ->
            prefs[KEY_GLASS_CARD_PRESET] = preset
        }
    }

    suspend fun setGlassButtonPreset(preset: String) {
        context.dataStore.edit { prefs ->
            prefs[KEY_GLASS_BUTTON_PRESET] = preset
        }
    }

    suspend fun setGlassCardBlurPreset(preset: String) {
        context.dataStore.edit { prefs ->
            prefs[KEY_GLASS_CARD_BLUR_PRESET] = preset
        }
    }

    suspend fun setGlassButtonBlurPreset(preset: String) {
        context.dataStore.edit { prefs ->
            prefs[KEY_GLASS_BUTTON_BLUR_PRESET] = preset
        }
    }

    suspend fun setPrivacyAgreed(agreed: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_PRIVACY_AGREED] = agreed
        }
    }

    suspend fun setLyricRenderMode(mode: String) {
        context.dataStore.edit { prefs ->
            prefs[KEY_LYRIC_RENDER_MODE] = mode
        }
    }

    suspend fun setTutorialShown(shown: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_TUTORIAL_SHOWN] = shown
        }
    }

    /**
     * 手动添加的歌单列表。
     *
     * 只存 id 与展示用的元数据，曲目在打开时现拉——把整张歌单的曲目写进
     * DataStore 会让配置体积膨胀到 MB 级，每次读设置都要反序列化。
     */
    val musicPlaylists: Flow<List<com.qihe.clipflow.data.music.SavedPlaylist>> =
        context.dataStore.data.map { prefs ->
            parseSavedPlaylists(prefs[KEY_MUSIC_PLAYLISTS])
        }

    /** 歌单的本地备注名；不改动账号上的原始名称。 */
    val musicPlaylistAliases: Flow<Map<String, String>> = context.dataStore.data.map { prefs ->
        parsePlaylistAliases(prefs[KEY_MUSIC_PLAYLIST_ALIASES])
    }

    suspend fun setMusicPlaylists(playlists: List<com.qihe.clipflow.data.music.SavedPlaylist>) {
        context.dataStore.edit { prefs ->
            prefs[KEY_MUSIC_PLAYLISTS] = encodeSavedPlaylists(playlists)
        }
    }

    suspend fun setMusicPlaylistAliases(aliases: Map<String, String>) {
        context.dataStore.edit { prefs ->
            prefs[KEY_MUSIC_PLAYLIST_ALIASES] = encodePlaylistAliases(aliases)
        }
    }

    /** 歌单显示顺序；空列表表示用默认顺序（账号在前、自己添加的在后）。 */
    val musicPlaylistOrder: Flow<List<Long>> = context.dataStore.data.map { prefs ->
        parsePlaylistOrder(prefs[KEY_MUSIC_PLAYLIST_ORDER])
    }

    suspend fun setMusicPlaylistOrder(order: List<Long>) {
        context.dataStore.edit { prefs ->
            prefs[KEY_MUSIC_PLAYLIST_ORDER] = encodePlaylistOrder(order)
        }
    }
}
