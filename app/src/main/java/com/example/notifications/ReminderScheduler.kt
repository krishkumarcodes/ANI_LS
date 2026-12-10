package com.example.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object ReminderScheduler {
    fun scheduleLocalNotification(
        context: Context,
        title: String,
        episode: Int,
        airingAtSeconds: Long
    ) {
        EpisodeReminderReceiver.ensureChannel(context)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, EpisodeReminderReceiver::class.java).apply {
            putExtra("title", title)
            putExtra("episode", episode)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            (title.hashCode() * 31) + episode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val triggerMs = (airingAtSeconds * 1000L).coerceAtLeast(System.currentTimeMillis() + 5_000L)
        alarmManager.set(AlarmManager.RTC_WAKEUP, triggerMs, pi)
    }

    fun generateIcsContent(title: String, episode: Int, airingAtSeconds: Long): String {
        val fmt = SimpleDateFormat("yyyyMMdd'T'HHmmss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val start = fmt.format(Date(airingAtSeconds * 1000L))
        val end = fmt.format(Date((airingAtSeconds + 1800L) * 1000L))
        val uid = "${title.hashCode()}-$episode@anils.app"
        return """
            BEGIN:VCALENDAR
            VERSION:2.0
            PRODID:-//ANI_LS//Episode Reminder//EN
            BEGIN:VEVENT
            UID:$uid
            DTSTAMP:$start
            DTSTART:$start
            DTEND:$end
            SUMMARY:ANI_LS // EP ${episode.toString().padStart(2, '0')} - $title
            DESCRIPTION:Airing reminder scheduled via ANI_LS
            END:VEVENT
            END:VCALENDAR
        """.trimIndent()
    }
}
