package com.example.hokkeynapominanie

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import java.time.LocalDate
import java.time.ZoneId

/**
 * Compact 3x1 widget. Starts on the nearest match (live or next upcoming).
 * Small arrows in the bottom corners walk through past and future matches.
 */
class HockeyWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        appWidgetIds.forEach { update(context, appWidgetManager, it) }
        WidgetUpdater.requestRefresh(context)
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        // A freshly added widget starts from the nearest match.
        MatchStore.setWidgetMatchId(context, 0L)
        WidgetUpdater.requestRefresh(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        WidgetUpdater.cancel(context)
    }

    companion object {
        const val ACTION_PREV = "com.example.hokkeynapominanie.WIDGET_PREV"
        const val ACTION_NEXT = "com.example.hokkeynapominanie.WIDGET_NEXT"

        /** Past matches plus upcoming ones, in chronological order, without duplicates. */
        fun matchList(context: Context): List<Match> {
            val byId = LinkedHashMap<Long, Match>()
            MatchStore.loadHistory(context).forEach { byId[it.id] = it }
            MatchStore.loadMatches(context).forEach { byId[it.id] = it }
            return byId.values.sortedBy { it.startAt }
        }

        /** Index of the live match, otherwise the next upcoming match, otherwise the last one. */
        fun nearestIndex(list: List<Match>, now: Long = System.currentTimeMillis()): Int {
            if (list.isEmpty()) return -1
            val live = list.indexOfFirst { it.state == "in_progress" }
            if (live >= 0) return live
            val upcoming = list.indexOfFirst { it.startAt > now }
            if (upcoming >= 0) return upcoming
            return list.lastIndex
        }

        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, HockeyWidgetProvider::class.java))
            if (ids.isEmpty()) return
            val views = buildViews(context)
            ids.forEach { manager.updateAppWidget(it, views) }
        }

        private fun update(context: Context, manager: AppWidgetManager, widgetId: Int) {
            manager.updateAppWidget(widgetId, buildViews(context))
        }

        fun buildViews(context: Context): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_hockey)
            val team = MatchStore.loadTeam(context)
            val now = System.currentTimeMillis()
            val zone = ZoneId.systemDefault()

            bindClick(context, views)

            if (team == null) {
                views.setViewVisibility(R.id.widget_prev, View.GONE)
                views.setViewVisibility(R.id.widget_next, View.GONE)
                bindTeam(context, views, false, null)
                bindTeam(context, views, true, null)
                views.setTextViewText(R.id.widget_name_a, "")
                views.setTextViewText(R.id.widget_name_b, "")
                views.setTextViewText(R.id.widget_score, "—")
                views.setTextColor(R.id.widget_score, 0xFF1A1A1A.toInt())
                views.setTextColor(R.id.widget_subtitle, 0xFF8A8F98.toInt())
                views.setTextViewText(R.id.widget_subtitle, context.getString(R.string.widget_no_team))
                return views
            }

            val list = matchList(context)

            if (list.isEmpty()) {
                views.setViewVisibility(R.id.widget_prev, View.GONE)
                views.setViewVisibility(R.id.widget_next, View.GONE)
                views.setTextViewText(R.id.widget_name_a, team.name)
                views.setTextViewText(R.id.widget_name_b, "")
                views.setTextViewText(R.id.widget_score, "—")
                views.setTextColor(R.id.widget_score, 0xFF1A1A1A.toInt())
                views.setTextColor(R.id.widget_subtitle, 0xFF8A8F98.toInt())
                views.setTextViewText(R.id.widget_subtitle, context.getString(R.string.widget_no_matches))
                bindTeam(context, views, false, team)
                bindTeam(context, views, true, null)
                return views
            }

            // Selected match, or the nearest one by default (id 0 means "nearest").
            val selectedId = MatchStore.widgetMatchId(context)
            var index = if (selectedId != 0L) list.indexOfFirst { it.id == selectedId } else -1
            if (index < 0) index = nearestIndex(list, now)
            val match = list[index]
            val counter = if (list.size > 1) " · ${index + 1}/${list.size}" else ""

            val navVisibility = if (list.size > 1) View.VISIBLE else View.GONE
            views.setViewVisibility(R.id.widget_prev, navVisibility)
            views.setViewVisibility(R.id.widget_next, navVisibility)
            bindNav(context, views, index, list.size)

            views.setTextViewText(R.id.widget_name_a, match.teamA.name)
            views.setTextViewText(R.id.widget_name_b, match.teamB.name)
            bindTeam(context, views, false, match.teamA)
            bindTeam(context, views, true, match.teamB)

            val date = MatchFormat.startZoned(match, zone).toLocalDate()
            val today = LocalDate.now(zone)
            val dateText = when {
                date == today -> context.getString(R.string.widget_chip_today)
                date == today.plusDays(1) -> context.getString(R.string.widget_chip_tomorrow)
                else -> MatchFormat.dateShort(date)
            }

            when {
                match.state == "in_progress" -> {
                    views.setTextColor(R.id.widget_score, Palette.LIVE_TEXT)
                    views.setTextColor(R.id.widget_subtitle, Palette.LIVE_TEXT)
                    views.setTextViewText(R.id.widget_score, MatchFormat.scoreText(match))
                    views.setTextViewText(
                        R.id.widget_subtitle,
                        context.getString(R.string.widget_live_short) + counter
                    )
                }
                match.state == "finished" || match.startAt <= now -> {
                    views.setTextColor(R.id.widget_score, 0xFF1A1A1A.toInt())
                    views.setTextColor(R.id.widget_subtitle, 0xFF8A8F98.toInt())
                    views.setTextViewText(R.id.widget_score, MatchFormat.scoreText(match))
                    views.setTextViewText(R.id.widget_subtitle, dateText + counter)
                }
                else -> {
                    views.setTextColor(R.id.widget_score, 0xFF1A1A1A.toInt())
                    views.setTextColor(R.id.widget_subtitle, 0xFF8A8F98.toInt())
                    views.setTextViewText(R.id.widget_score, MatchFormat.time(match))
                    views.setTextViewText(R.id.widget_subtitle, dateText + counter)
                }
            }
            return views
        }

        private fun bindTeam(context: Context, views: RemoteViews, second: Boolean, team: Team?) {
            val logoId = if (second) R.id.widget_logo_b else R.id.widget_logo_a
            val letterId = if (second) R.id.widget_letter_b else R.id.widget_letter_a
            if (team == null) {
                views.setViewVisibility(logoId, View.GONE)
                views.setViewVisibility(letterId, View.GONE)
                return
            }
            val bitmap = TeamLogos.loadSync(context.applicationContext, team, allowNetwork = false)
            if (bitmap != null) {
                views.setImageViewBitmap(logoId, bitmap)
                views.setViewVisibility(logoId, View.VISIBLE)
                views.setViewVisibility(letterId, View.GONE)
            } else {
                views.setViewVisibility(logoId, View.GONE)
                views.setViewVisibility(letterId, View.VISIBLE)
                val letter = team.name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: ""
                views.setTextViewText(letterId, letter)
            }
        }

        private fun bindClick(context: Context, views: RemoteViews) {
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            }
            val pending = PendingIntent.getActivity(
                context,
                7100,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, pending)
        }

        private fun bindNav(context: Context, views: RemoteViews, index: Int, size: Int) {
            val prevIntent = Intent(context, WidgetNavReceiver::class.java).apply {
                action = ACTION_PREV
                putExtra(WidgetNavReceiver.EXTRA_INDEX, index)
                putExtra(WidgetNavReceiver.EXTRA_SIZE, size)
            }
            val nextIntent = Intent(context, WidgetNavReceiver::class.java).apply {
                action = ACTION_NEXT
                putExtra(WidgetNavReceiver.EXTRA_INDEX, index)
                putExtra(WidgetNavReceiver.EXTRA_SIZE, size)
            }
            views.setOnClickPendingIntent(
                R.id.widget_prev,
                PendingIntent.getBroadcast(
                    context, 7101, prevIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            views.setOnClickPendingIntent(
                R.id.widget_next,
                PendingIntent.getBroadcast(
                    context, 7102, nextIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
        }
    }
}

/** Handles the widget's corner arrows and remembers the selected match. */
class WidgetNavReceiver : BroadcastReceiver() {
    companion object {
        const val EXTRA_INDEX = "widget_index"
        const val EXTRA_SIZE = "widget_size"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val appContext = context.applicationContext
        val list = HockeyWidgetProvider.matchList(appContext)
        val size = list.size
        if (size <= 0) return
        val current = Math.floorMod(intent.getIntExtra(EXTRA_INDEX, 0), size)
        val next = when (intent.action) {
            HockeyWidgetProvider.ACTION_PREV -> (current - 1 + size) % size
            HockeyWidgetProvider.ACTION_NEXT -> (current + 1) % size
            else -> return
        }
        MatchStore.setWidgetMatchId(appContext, list[next].id)
        HockeyWidgetProvider.updateAll(appContext)
    }
}

/** Fetches fresh matches for the widget, saves them, and schedules the next refresh. */
class WidgetRefreshReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val appContext = context.applicationContext
        Thread {
            try {
                val team = MatchStore.loadTeam(appContext)
                if (team != null) {
                    val live = MatchStore.loadMatches(appContext).any { it.state == "in_progress" }
                    if (!live || MatchStore.loadHistory(appContext).isEmpty()) {
                        runCatching { KhlApi.fetchHistory(team.id) }.onSuccess { list ->
                            MatchStore.saveHistory(appContext, list)
                        }
                    }
                    runCatching { KhlApi.fetchMatches(team.id) }.onSuccess { list ->
                        MatchStore.saveMatches(appContext, list)
                        list.take(6).forEach { m ->
                            TeamLogos.loadSync(appContext, m.teamA, allowNetwork = true)
                            TeamLogos.loadSync(appContext, m.teamB, allowNetwork = true)
                        }
                    }
                }
                HockeyWidgetProvider.updateAll(appContext)
                WidgetUpdater.scheduleNext(appContext)
            } finally {
                pending.finish()
            }
        }.start()
    }
}

object WidgetUpdater {
    private const val REQUEST_CODE = 7201

    private fun pendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, WidgetRefreshReceiver::class.java)
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun requestRefresh(context: Context) {
        val appContext = context.applicationContext
        appContext.sendBroadcast(Intent(appContext, WidgetRefreshReceiver::class.java))
    }

    fun cancel(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.cancel(pendingIntent(context))
    }

    fun scheduleNext(context: Context) {
        val appContext = context.applicationContext
        val manager = AppWidgetManager.getInstance(appContext)
        val ids = manager.getAppWidgetIds(
            ComponentName(appContext, HockeyWidgetProvider::class.java)
        )
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = pendingIntent(appContext)
        alarmManager.cancel(pending)
        if (ids.isEmpty()) return
        if (MatchStore.loadTeam(appContext) == null) return

        val matches = MatchStore.loadMatches(appContext)
        val now = System.currentTimeMillis()
        val live = matches.any { it.state == "in_progress" }
        if (live) {
            // Live match: refresh the score, clock and period every minute.
            alarmManager.set(AlarmManager.RTC_WAKEUP, now + 60_000L, pending)
        } else {
            val next = matches
                .filter { it.startAt > now }
                .minByOrNull { it.startAt }
            if (next != null) {
                val at = next.startAt + 30_000L
                if (at > now) {
                    runCatching {
                        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
                    }
                }
            }
        }
    }
}
