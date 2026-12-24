package com.example.hokkeynapominanie

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Schedules "day of match at 09:00" and "1 hour before" reminders for upcoming matches. */
object ReminderScheduler {
    private const val CHANNEL_ID = "match_reminders"
    const val ACTION_REMIND = "com.example.hokkeynapominanie.REMIND"
    const val EXTRA_TITLE = "extra_title"
    const val EXTRA_TEXT = "extra_text"

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.notif_channel_description)
            }
            manager.createNotificationChannel(channel)
        }
    }

    fun reschedule(context: Context, matches: List<Match>) {
        ensureChannel(context)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        // Cancel alerts scheduled for the previous list.
        MatchStore.loadScheduledCodes(context).forEach { code ->
            alarmManager.cancel(pendingIntent(context, code, "", ""))
        }

        if (!MatchStore.remindersEnabled(context)) {
            MatchStore.saveScheduledCodes(context, emptyList())
            return
        }

        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        val timeFormat = DateTimeFormatter.ofPattern("HH:mm")
        val codes = mutableListOf<Int>()

        matches.forEach { match ->
            if (match.startAt <= now) return@forEach
            val start = Instant.ofEpochMilli(match.startAt).atZone(zone)
            val timeText = start.format(timeFormat)

            val dayTrigger = start.toLocalDate()
                .atTime(LocalTime.of(9, 0))
                .atZone(zone)
                .toInstant()
                .toEpochMilli()
            if (dayTrigger > now) {
                val code = codeFor(match.id, 1)
                val title = context.getString(R.string.notif_today_title)
                val text = context.getString(
                    R.string.notif_today_text, match.teamA.name, match.teamB.name, timeText
                )
                if (schedule(alarmManager, code, dayTrigger, context, title, text)) codes.add(code)
            }

            val hourTrigger = match.startAt - 60 * 60 * 1000L
            if (hourTrigger > now) {
                val code = codeFor(match.id, 2)
                val title = context.getString(R.string.notif_hour_title)
                val text = context.getString(
                    R.string.notif_hour_text, match.teamA.name, match.teamB.name, timeText
                )
                if (schedule(alarmManager, code, hourTrigger, context, title, text)) codes.add(code)
            }
        }
        MatchStore.saveScheduledCodes(context, codes)
    }

    private fun codeFor(matchId: Long, type: Int): Int =
        ((matchId % 100_000_000L) * 10L + type).toInt() and 0x7FFFFFFF

    private fun schedule(
        alarmManager: AlarmManager,
        code: Int,
        triggerAt: Long,
        context: Context,
        title: String,
        text: String
    ): Boolean = runCatching {
        val pending = pendingIntent(context, code, title, text)
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
    }.isSuccess

    private fun pendingIntent(
        context: Context,
        code: Int,
        title: String,
        text: String
    ): PendingIntent {
        val intent = Intent(context, MatchReminderReceiver::class.java).apply {
            action = ACTION_REMIND
            putExtra(EXTRA_TITLE, title)
            putExtra(EXTRA_TEXT, text)
        }
        return PendingIntent.getBroadcast(
            context,
            code,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}

class MatchReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val title = intent.getStringExtra(ReminderScheduler.EXTRA_TITLE) ?: return
        val text = intent.getStringExtra(ReminderScheduler.EXTRA_TEXT) ?: ""

        ReminderScheduler.ensureChannel(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val openPending = PendingIntent.getActivity(
            context,
            5001,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, "match_reminders")
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(context)
        }
        val notification = builder
            .setSmallIcon(R.drawable.ic_stat_hockey)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(openPending)
            .setAutoCancel(true)
            .build()

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching { manager.notify((System.currentTimeMillis() % 100000).toInt(), notification) }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            ReminderScheduler.reschedule(context, MatchStore.loadMatches(context))
        }
    }
}
