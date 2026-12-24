package com.example.hokkeynapominanie

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Checks GitHub Releases for a newer APK; network failures are silent. */
object UpdateChecker {
    // Change here if the GitHub repository is named differently.
    const val REPO = "ScarFace11/khl-matches"

    private const val API_URL = "https://api.github.com/repos/$REPO/releases/latest"
    private const val PREFS = "khl_update"
    private const val KEY_VERSION = "version"
    private const val KEY_URL = "url"
    private const val KEY_CHECKED_AT = "checked_at"
    private const val KEY_DISMISSED = "dismissed"
    private const val CHECK_INTERVAL_MS = 60 * 60 * 1000L

    data class UpdateInfo(val version: String, val url: String)

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun currentVersion(context: Context): String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0"
    } catch (_: Exception) {
        "0"
    }

    fun isCheckDue(context: Context): Boolean =
        System.currentTimeMillis() - prefs(context).getLong(KEY_CHECKED_AT, 0L) >= CHECK_INTERVAL_MS

    fun cachedUpdate(context: Context): UpdateInfo? {
        val p = prefs(context)
        val version = p.getString(KEY_VERSION, null)?.takeIf { it.isNotBlank() } ?: return null
        if (version == p.getString(KEY_DISMISSED, null)) return null
        if (!isNewer(version, currentVersion(context))) return null
        val url = p.getString(KEY_URL, null)?.takeIf { it.isNotBlank() } ?: return null
        return UpdateInfo(version, url)
    }

    fun dismiss(context: Context, version: String) {
        prefs(context).edit().putString(KEY_DISMISSED, version).apply()
    }

    /** Blocking request; call from a background thread. Result is stored for cachedUpdate. */
    fun fetchLatest(context: Context) {
        val app = context.applicationContext
        prefs(app).edit().putLong(KEY_CHECKED_AT, System.currentTimeMillis()).apply()
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(API_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("User-Agent", "HokkeyNapominanie/" + currentVersion(app))
                setRequestProperty("Accept", "application/vnd.github+json")
            }
            if (conn.responseCode !in 200..299) return
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val o = JSONObject(body)
            val tag = o.optString("tag_name").trim()
            if (tag.isBlank()) return
            val version = tag.removePrefix("v").removePrefix("V").substringBefore('-')
            val assets = o.optJSONArray("assets")
            var apkUrl = ""
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    if (asset.optString("name").endsWith(".apk", ignoreCase = true)) {
                        apkUrl = asset.optString("browser_download_url")
                        break
                    }
                }
            }
            val url = apkUrl.ifBlank { o.optString("html_url") }
            if (version.isBlank() || url.isBlank()) return
            prefs(app).edit()
                .putString(KEY_VERSION, version)
                .putString(KEY_URL, url)
                .apply()
        } catch (_: Exception) {
            // Offline or API unavailable: keep the previous cached state.
        } finally {
            conn?.disconnect()
        }
    }

    internal fun isNewer(remote: String, current: String): Boolean {
        val a = parseVersion(remote)
        val b = parseVersion(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    private fun parseVersion(v: String): List<Int> =
        v.trim().removePrefix("v").removePrefix("V")
            .split('.').map { part -> part.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }
}
