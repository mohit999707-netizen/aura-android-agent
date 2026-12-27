package com.aura.agent

import android.content.Context

object AuraPrefs {
    private const val PREF_NAME = "aura_agent_prefs"
    private const val KEY_LANG = "preferred_lang"
    private const val KEY_SERVICE_ENABLED = "wake_service_enabled"
    private const val KEY_DIRECT_ACTIONS = "direct_call_sms"
    private const val KEY_AUTO_BOOT = "auto_start_boot"
    private const val KEY_WEB_URL = "web_dashboard_url"

    const val DEFAULT_WEB_URL = "https://aura-agent-689521692088.asia-south1.run.app"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun getLanguage(ctx: Context): String = prefs(ctx).getString(KEY_LANG, "auto") ?: "auto"
    fun setLanguage(ctx: Context, lang: String) = prefs(ctx).edit().putString(KEY_LANG, lang).apply()

    fun isServiceEnabled(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_SERVICE_ENABLED, false)
    fun setServiceEnabled(ctx: Context, enabled: Boolean) =
        prefs(ctx).edit().putBoolean(KEY_SERVICE_ENABLED, enabled).apply()

    fun isDirectActionsEnabled(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_DIRECT_ACTIONS, true)
    fun setDirectActionsEnabled(ctx: Context, enabled: Boolean) =
        prefs(ctx).edit().putBoolean(KEY_DIRECT_ACTIONS, enabled).apply()

    fun isAutoBootEnabled(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_AUTO_BOOT, true)
    fun setAutoBootEnabled(ctx: Context, enabled: Boolean) =
        prefs(ctx).edit().putBoolean(KEY_AUTO_BOOT, enabled).apply()

    fun getWebUrl(ctx: Context): String = prefs(ctx).getString(KEY_WEB_URL, DEFAULT_WEB_URL) ?: DEFAULT_WEB_URL
}
