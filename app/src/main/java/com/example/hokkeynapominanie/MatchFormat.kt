package com.example.hokkeynapominanie

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Shared text formatting for match cards and the widget. */
object MatchFormat {
    fun startZoned(match: Match, zone: ZoneId = ZoneId.systemDefault()) =
        Instant.ofEpochMilli(match.startAt).atZone(zone)

    fun time(match: Match): String =
        startZoned(match).format(DateTimeFormatter.ofPattern("HH:mm"))

    fun dateShort(date: LocalDate): String =
        date.format(DateTimeFormatter.ofPattern("d MMM", Locale("ru", "RU"))).replace(".", "")

    fun dateLong(date: LocalDate): String =
        date.format(DateTimeFormatter.ofPattern("d MMMM, EEEE", Locale("ru", "RU")))

    fun periodLabel(period: Int?): String? = when (period) {
        1 -> "1-й период"
        2 -> "2-й период"
        3 -> "3-й период"
        4 -> "Овертайм"
        5 -> "Буллиты"
        else -> null
    }

    fun clock(seconds: Int?): String? =
        seconds?.let { String.format(Locale.US, "%d:%02d", it / 60, it % 60) }

    fun liveInfo(match: Match): String {
        val parts = mutableListOf<String>()
        periodLabel(match.period)?.let { parts.add(it) }
        clock(match.clockSeconds)?.let { parts.add(it) }
        return if (parts.isEmpty()) "Матч идёт" else parts.joinToString(" · ")
    }

    fun scoreText(match: Match): String {
        val a = match.scoreA
        val b = match.scoreB
        return if (a != null && b != null) "$a : $b" else "—"
    }

    /** "Дома" for team_a, otherwise "В гостях · <host city>" (team_a is the host). */
    fun venueText(match: Match, team: Team): String {
        if (match.teamA.id == team.id) return "Дома"
        val city = match.location.trim().ifEmpty { match.teamA.location.trim() }
        return if (city.isEmpty()) "В гостях" else "В гостях · $city"
    }

    fun dateWithYear(date: LocalDate): String =
        date.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale("ru", "RU"))).replace(".", "")

    fun newsDate(millis: Long): String {
        if (millis <= 0L) return ""
        return Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("d MMMM yyyy, HH:mm", Locale("ru", "RU")))
    }

    /** "Победа"/"Поражение" for a finished match from the tracked team's point of view. */
    fun resultText(match: Match, teamId: Int): String? {
        if (match.state != "finished") return null
        val a = match.scoreA ?: return null
        val b = match.scoreB ?: return null
        if (a == b) return null
        val win = if (match.teamA.id == teamId) a > b else b > a
        return if (win) "Победа" else "Поражение"
    }

    /** Countdown like "через 2 месяца 3 дня 4 часа" until the match starts. */
    fun countdown(startAt: Long, now: Long = System.currentTimeMillis()): String? {
        if (startAt <= now) return null
        val zone = ZoneId.systemDefault()
        val from = Instant.ofEpochMilli(now).atZone(zone)
        val to = Instant.ofEpochMilli(startAt).atZone(zone)
        var months = ChronoUnit.MONTHS.between(from, to).toInt()
        var cursor = from.plusMonths(months.toLong())
        if (cursor.isAfter(to)) {
            months--
            cursor = from.plusMonths(months.toLong())
        }
        val days = ChronoUnit.DAYS.between(cursor, to).toInt()
        cursor = cursor.plusDays(days.toLong())
        val hours = ChronoUnit.HOURS.between(cursor, to).toInt()
        cursor = cursor.plusHours(hours.toLong())
        val minutes = ChronoUnit.MINUTES.between(cursor, to).toInt()

        val parts = mutableListOf<String>()
        if (months > 0) {
            parts.add(plural(months, "месяц", "месяца", "месяцев"))
            if (days > 0) parts.add(plural(days, "день", "дня", "дней"))
            if (hours > 0) parts.add(plural(hours, "час", "часа", "часов"))
        } else if (days > 0) {
            parts.add(plural(days, "день", "дня", "дней"))
            if (hours > 0) parts.add(plural(hours, "час", "часа", "часов"))
            else if (minutes > 0) parts.add(plural(minutes, "минута", "минуты", "минут"))
        } else if (hours > 0) {
            parts.add(plural(hours, "час", "часа", "часов"))
            if (minutes > 0) parts.add(plural(minutes, "минута", "минуты", "минут"))
        } else {
            parts.add(plural(maxOf(minutes, 1), "минута", "минуты", "минут"))
        }
        return "через " + parts.joinToString(" ")
    }

    private fun plural(n: Int, one: String, few: String, many: String): String {
        val m10 = n % 10
        val m100 = n % 100
        val word = when {
            m10 == 1 && m100 != 11 -> one
            m10 in 2..4 && m100 !in 12..14 -> few
            else -> many
        }
        return "$n $word"
    }
}
