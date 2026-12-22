package com.r7winterarc.app

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import java.util.Calendar

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) { try { receive(context, intent) } catch (e: Throwable) { } }
    private fun receive(context: Context, intent: Intent) {
        val kind = intent.getStringExtra("kind") ?: "morning"
        val store = Store(context)
        if (!store.pBool("onboarded") || !store.pBool("remindersOn", true)) return
        val lang = store.lang
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel("r7", "R7 Winter Arc", NotificationManager.IMPORTANCE_DEFAULT))
        }
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val text = I18n.t(lang, if (kind == "evening") "notifEvening" else "notifMorning")
        val notif = android.app.Notification.Builder(context, "r7")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("R7 Winter Arc")
            .setContentText(text)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try { nm.notify(if (kind == "evening") 2 else 1, notif) } catch (e: SecurityException) { }
        Scheduler.scheduleAll(context)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) { try { Scheduler.scheduleAll(context) } catch (e: Throwable) { } }
}

object Scheduler {
    fun scheduleAll(context: Context) { try { scheduleAllInternal(context) } catch (e: Throwable) { } }
    private fun scheduleAllInternal(context: Context) {
        val store = Store(context)
        if (!store.pBool("onboarded")) return
        schedule(context, "morning", store.pStr("morningReminder", "06:05"), 11)
        schedule(context, "evening", store.pStr("eveningReminder", "21:15"), 12)
    }
    private fun schedule(context: Context, kind: String, hhmm: String, code: Int) {
        val store = Store(context)
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ReminderReceiver::class.java).putExtra("kind", kind)
        val pi = PendingIntent.getBroadcast(context, code, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        if (!store.pBool("remindersOn", true)) { am.cancel(pi); return }
        val parts = hhmm.split(":")
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, parts.getOrNull(0)?.toIntOrNull() ?: 6)
            set(Calendar.MINUTE, parts.getOrNull(1)?.toIntOrNull() ?: 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        if (cal.timeInMillis <= System.currentTimeMillis()) cal.add(Calendar.DAY_OF_YEAR, 1)
        try {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
        } catch (e: Exception) {
            try { am.set(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi) } catch (e2: Exception) { }
        }
    }
}
