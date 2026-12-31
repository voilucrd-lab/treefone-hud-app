package dev.treefone.hud

import android.content.Context

class AppPrefs(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var keepScreenOn: Boolean
        get() = prefs.getBoolean(KEY_KEEP_SCREEN, true)
        set(value) = prefs.edit().putBoolean(KEY_KEEP_SCREEN, value).apply()

    var bgNotify: Boolean
        get() = prefs.getBoolean(KEY_BG_NOTIFY, true)
        set(value) = prefs.edit().putBoolean(KEY_BG_NOTIFY, value).apply()

    var overlayEnabled: Boolean
        get() = prefs.getBoolean(KEY_OVERLAY, false)
        set(value) = prefs.edit().putBoolean(KEY_OVERLAY, value).apply()

    var lastNoticeId: Long
        get() = prefs.getLong(KEY_LAST_NOTICE_ID, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_NOTICE_ID, value).apply()

    var lastNoticeBody: String
        get() = prefs.getString(KEY_LAST_NOTICE_BODY, "") ?: ""
        set(value) = prefs.edit().putString(KEY_LAST_NOTICE_BODY, value).apply()

    var bubbleX: Int
        get() = prefs.getInt(KEY_BUBBLE_X, -1)
        set(value) = prefs.edit().putInt(KEY_BUBBLE_X, value).apply()

    var bubbleY: Int
        get() = prefs.getInt(KEY_BUBBLE_Y, 260)
        set(value) = prefs.edit().putInt(KEY_BUBBLE_Y, value).apply()

    companion object {
        private const val PREFS_NAME = "treefone_hud_prefs"
        private const val KEY_KEEP_SCREEN = "keep_screen_on"
        private const val KEY_BG_NOTIFY = "bg_notify"
        private const val KEY_OVERLAY = "overlay_enabled"
        private const val KEY_LAST_NOTICE_ID = "last_notice_id"
        private const val KEY_LAST_NOTICE_BODY = "last_notice_body"
        private const val KEY_BUBBLE_X = "bubble_x"
        private const val KEY_BUBBLE_Y = "bubble_y"
    }
}
