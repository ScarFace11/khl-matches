package com.example.hokkeynapominanie

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object MatchStore {
    private const val PREFS = "khl_prefs"
    private const val KEY_TEAM = "team_json"
    private const val KEY_MATCHES = "matches_json"
    private const val KEY_HISTORY = "history_json"
    private const val KEY_ENABLED = "reminders_enabled"
    private const val KEY_CODES = "scheduled_codes"
    private const val KEY_STAGE = "stage_json"
    private const val KEY_STANDINGS = "standings_json"
    private const val KEY_NEWS = "news_json"
    private const val KEY_WIDGET_INDEX = "widget_index"
    private const val KEY_WIDGET_MATCH_ID = "widget_match_id"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun loadTeam(context: Context): Team? {
        val json = prefs(context).getString(KEY_TEAM, null) ?: return null
        return try {
            val team = teamFromJson(JSONObject(json))
            if (team.id == 0) null else team
        } catch (_: Exception) {
            null
        }
    }

    fun saveTeam(context: Context, team: Team) {
        prefs(context).edit().putString(KEY_TEAM, teamToJson(team).toString()).apply()
    }

    fun loadMatches(context: Context): List<Match> =
        parseMatches(prefs(context).getString(KEY_MATCHES, null))

    fun loadHistory(context: Context): List<Match> =
        parseMatches(prefs(context).getString(KEY_HISTORY, null))

    fun saveHistory(context: Context, matches: List<Match>) {
        prefs(context).edit().putString(KEY_HISTORY, matchesToJson(matches)).apply()
    }

    private fun parseMatches(json: String?): List<Match> {
        if (json == null) return emptyList()
        return try {
            val arr = JSONArray(json)
            val result = mutableListOf<Match>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val a = o.optJSONObject("teamA")?.let { teamFromJson(it) } ?: continue
                val b = o.optJSONObject("teamB")?.let { teamFromJson(it) } ?: continue
                val id = o.optLong("id", 0L)
                val start = o.optLong("startAt", 0L)
                if (id == 0L || start == 0L) continue
                result.add(
                    Match(
                        id = id,
                        startAt = start,
                        teamA = a,
                        teamB = b,
                        state = o.optString("state"),
                        scoreA = if (o.isNull("scoreA")) null else o.optInt("scoreA"),
                        scoreB = if (o.isNull("scoreB")) null else o.optInt("scoreB"),
                        period = if (o.isNull("period")) null else o.optInt("period"),
                        clockSeconds = if (o.isNull("clockSeconds")) null else o.optInt("clockSeconds"),
                        location = o.optString("location"),
                        stageName = o.optString("stageName"),
                        hasVideo = o.optBoolean("hasVideo", false),
                        m3u8Url = o.optString("m3u8Url"),
                        iframeUrl = o.optString("iframeUrl")
                    )
                )
            }
            result.sortedBy { it.startAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveMatches(context: Context, matches: List<Match>) {
        prefs(context).edit().putString(KEY_MATCHES, matchesToJson(matches)).apply()
    }

    private fun matchesToJson(matches: List<Match>): String {
        val arr = JSONArray()
        matches.forEach { m ->
            val o = JSONObject()
                .put("id", m.id)
                .put("startAt", m.startAt)
                .put("state", m.state)
                .put("scoreA", m.scoreA ?: JSONObject.NULL)
                .put("scoreB", m.scoreB ?: JSONObject.NULL)
                .put("period", m.period ?: JSONObject.NULL)
                .put("clockSeconds", m.clockSeconds ?: JSONObject.NULL)
                .put("location", m.location)
                .put("stageName", m.stageName)
                .put("hasVideo", m.hasVideo)
                .put("m3u8Url", m.m3u8Url)
                .put("iframeUrl", m.iframeUrl)
                .put("teamA", teamToJson(m.teamA))
                .put("teamB", teamToJson(m.teamB))
            arr.put(o)
        }
        return arr.toString()
    }

    fun loadStage(context: Context): StageInfo? {
        val json = prefs(context).getString(KEY_STAGE, null) ?: return null
        return try {
            val o = JSONObject(json)
            val id = o.optInt("id")
            val title = o.optString("title")
            if (id == 0 || title.isBlank()) null
            else StageInfo(id, title, o.optString("season"))
        } catch (_: Exception) {
            null
        }
    }

    fun saveStage(context: Context, stage: StageInfo) {
        val o = JSONObject()
            .put("id", stage.id)
            .put("title", stage.title)
            .put("season", stage.season)
        prefs(context).edit().putString(KEY_STAGE, o.toString()).apply()
    }

    fun loadStandings(context: Context): List<StandingRow> {
        val json = prefs(context).getString(KEY_STANDINGS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(json)
            val result = mutableListOf<StandingRow>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                result.add(
                    StandingRow(
                        rank = o.optInt("rank", i + 1),
                        id = o.optInt("id"),
                        name = o.optString("name"),
                        location = o.optString("location"),
                        image = o.optString("image"),
                        gp = o.optInt("gp"),
                        w = o.optInt("w"),
                        otw = o.optInt("otw"),
                        sow = o.optInt("sow"),
                        sol = o.optInt("sol"),
                        otl = o.optInt("otl"),
                        l = o.optInt("l"),
                        pts = o.optInt("pts"),
                        gf = o.optInt("gf"),
                        ga = o.optInt("ga"),
                        conference = o.optString("conference")
                    )
                )
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveStandings(context: Context, rows: List<StandingRow>) {
        val arr = JSONArray()
        rows.forEach { r ->
            arr.put(
                JSONObject()
                    .put("rank", r.rank)
                    .put("id", r.id)
                    .put("name", r.name)
                    .put("location", r.location)
                    .put("image", r.image)
                    .put("gp", r.gp)
                    .put("w", r.w)
                    .put("otw", r.otw)
                    .put("sow", r.sow)
                    .put("sol", r.sol)
                    .put("otl", r.otl)
                    .put("l", r.l)
                    .put("pts", r.pts)
                    .put("gf", r.gf)
                    .put("ga", r.ga)
                    .put("conference", r.conference)
            )
        }
        prefs(context).edit().putString(KEY_STANDINGS, arr.toString()).apply()
    }

    fun loadNews(context: Context): List<NewsItem> {
        val json = prefs(context).getString(KEY_NEWS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(json)
            val result = mutableListOf<NewsItem>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val title = o.optString("title")
                if (title.isBlank()) continue
                result.add(
                    NewsItem(
                        id = o.optLong("id", 0L),
                        date = o.optLong("date", 0L),
                        title = title,
                        image = o.optString("image"),
                        bodyHtml = o.optString("bodyHtml"),
                        outerUrl = o.optString("outerUrl")
                    )
                )
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveNews(context: Context, news: List<NewsItem>) {
        val arr = JSONArray()
        news.forEach { n ->
            arr.put(
                JSONObject()
                    .put("id", n.id)
                    .put("date", n.date)
                    .put("title", n.title)
                    .put("image", n.image)
                    .put("bodyHtml", n.bodyHtml)
                    .put("outerUrl", n.outerUrl)
            )
        }
        prefs(context).edit().putString(KEY_NEWS, arr.toString()).apply()
    }

    fun widgetIndex(context: Context): Int =
        prefs(context).getInt(KEY_WIDGET_INDEX, 0)

    fun setWidgetIndex(context: Context, index: Int) {
        prefs(context).edit().putInt(KEY_WIDGET_INDEX, index).apply()
    }

    /** 0 means "nearest match" (live or next upcoming). */
    fun widgetMatchId(context: Context): Long =
        prefs(context).getLong(KEY_WIDGET_MATCH_ID, 0L)

    fun setWidgetMatchId(context: Context, matchId: Long) {
        prefs(context).edit().putLong(KEY_WIDGET_MATCH_ID, matchId).apply()
    }

    fun remindersEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ENABLED, true)

    fun setRemindersEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun loadScheduledCodes(context: Context): List<Int> {
        val raw = prefs(context).getString(KEY_CODES, "") ?: return emptyList()
        if (raw.isBlank()) return emptyList()
        return raw.split(",").mapNotNull { it.trim().toIntOrNull() }
    }

    fun saveScheduledCodes(context: Context, codes: List<Int>) {
        prefs(context).edit().putString(KEY_CODES, codes.joinToString(",")).apply()
    }

    private fun teamToJson(t: Team): JSONObject = JSONObject()
        .put("id", t.id)
        .put("name", t.name)
        .put("location", t.location)
        .put("image", t.image)

    private fun teamFromJson(o: JSONObject): Team = Team(
        id = o.optInt("id"),
        name = o.optString("name"),
        location = o.optString("location"),
        image = o.optString("image")
    )
}
