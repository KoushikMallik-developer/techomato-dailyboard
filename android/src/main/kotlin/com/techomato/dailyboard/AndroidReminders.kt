package com.techomato.dailyboard

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.util.Log
import com.techomato.dailyboard.app.Reminders
import com.techomato.dailyboard.app.storedPlan
import com.techomato.dailyboard.data.Planned
import java.lang.ref.WeakReference
import kotlin.concurrent.thread

// Two channels, because a channel cannot be changed once created and each has its own tone. The ids match the Expo app's.
private const val ALARM = "dailyboard-alarm-v1"
private const val REMIND = "dailyboard-reminder-v1"
private const val FIRE = "com.techomato.dailyboard.FIRE"

private val Planned.key get() = "$at|${(title + "\n" + body).hashCode()}|$loud"
private fun Context.notifications() = getSystemService(NotificationManager::class.java)
private fun Context.alarms() = getSystemService(AlarmManager::class.java)
private fun Context.tone(loud: Boolean) = Uri.parse("android.resource://$packageName/raw/${if (loud) "alarm" else "reminder"}")
private fun audio(loud: Boolean) = AudioAttributes.Builder()
    .setUsage(if (loud) AudioAttributes.USAGE_ALARM else AudioAttributes.USAGE_NOTIFICATION)
    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()

/** One intent per reminder: the data address is what tells them apart, so each can be cancelled on its own. */
private fun Context.firing(key: String) = Intent(this, ReminderReceiver::class.java).setAction(FIRE).setData(Uri.parse("dailyboard://reminder/" + Uri.encode(key)))
private fun Context.pending(i: Intent) = PendingIntent.getBroadcast(this, 0, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
private fun Context.openApp() = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)

private fun Context.channels() {
    if (Build.VERSION.SDK_INT < 26) return
    notifications().createNotificationChannels(listOf(
        // alarm audio usage: sounds on the alarm volume, also when the ringer is silent
        NotificationChannel(ALARM, "Alarms", NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(tone(true), audio(true)); enableVibration(true); vibrationPattern = longArrayOf(0, 500, 300, 500)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC; setBypassDnd(true); enableLights(true)
        },
        NotificationChannel(REMIND, "Reminders", NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(tone(false), audio(false)); enableVibration(true); vibrationPattern = longArrayOf(0, 250, 250, 250)
        },
    ))
}

private val lock = Any()

/** Replaces the scheduled alarms with [list]. */
fun Context.scheduleReminders(list: List<Planned>) = synchronized(lock) {
    channels()
    val prefs = getSharedPreferences("reminders", Context.MODE_PRIVATE)
    val am = alarms()
    val now = System.currentTimeMillis()
    val old = prefs.getStringSet("keys", emptySet()).orEmpty()
    val next = list.associateBy { it.key }
    // A reminder whose time has passed may still be on its way (inexact delivery), so it is left alone unless everything goes.
    val late = if (list.isEmpty()) emptySet() else old.filter { (it.substringBefore('|').toLongOrNull() ?: 0) in (now - 86_400_000)..now }.toSet()
    (old - next.keys - late).forEach { am.cancel(pending(firing(it))) }
    val exactOk = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
    next.forEach { (key, p) ->
        val op = pending(firing(key).putExtra("title", p.title).putExtra("body", p.body).putExtra("loud", p.loud))
        try {
            if ((p.ring || p.exact) && exactOk) am.setAlarmClock(AlarmManager.AlarmClockInfo(p.at, openApp()), op)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, p.at, op)
        } catch (e: Exception) { Log.w("DailyBoard", "Could not schedule a reminder", e) } // one bad one must not drop the rest
    }
    prefs.edit().putStringSet("keys", next.keys + late).apply()
}

/** Shows a reminder when its time comes, and plans again: after that, after a restart, or when the clock or permission changes. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == FIRE) show(context, intent)
        val app = context.applicationContext as DailyBoardApp
        val done = goAsync()
        thread {
            try { storedPlan(app.platform)?.let { app.scheduleReminders(it) } }
            finally { done.finish() }
        }
    }

    private fun show(context: Context, intent: Intent) {
        context.channels()
        val loud = intent.getBooleanExtra("loud", false)
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(context, if (loud) ALARM else REMIND)
        else @Suppress("DEPRECATION") Notification.Builder(context).setPriority(Notification.PRIORITY_MAX).setSound(context.tone(loud), audio(loud)).setVibrate(longArrayOf(0, 500, 300, 500))
        builder.setSmallIcon(R.drawable.ic_notify).setContentTitle(intent.getStringExtra("title")).setContentText(intent.getStringExtra("body"))
            .setCategory(if (loud) Notification.CATEGORY_ALARM else Notification.CATEGORY_REMINDER)
            .setContentIntent(context.openApp()).setAutoCancel(true)
        context.notifications().notify(intent.dataString.hashCode(), builder.build())
    }
}

class AndroidReminders(private val context: Context, private val activity: () -> WeakReference<Activity>) : Reminders {
    private val prefs = context.getSharedPreferences("reminders", Context.MODE_PRIVATE)
    override fun schedule(list: List<Planned>) = context.scheduleReminders(list)
    override fun allowed() = context.notifications().areNotificationsEnabled()

    override fun allow(again: Boolean) {
        val screen = activity().get() ?: return
        val asked = prefs.getBoolean("asked", false)
        if (allowed() || (asked && !again)) return
        prefs.edit().putBoolean("asked", true).apply()
        val canPrompt = Build.VERSION.SDK_INT >= 33 && screen.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            (!asked || screen.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))
        if (canPrompt) screen.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        else if (again && Build.VERSION.SDK_INT >= 26) screen.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
    }

    override fun exactAllowed() = Build.VERSION.SDK_INT < 31 || context.alarms().canScheduleExactAlarms()
    override fun askExact() {
        if (Build.VERSION.SDK_INT >= 31) activity().get()?.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")))
    }

    override fun silence() = context.notifications().cancelAll()

    @Suppress("DEPRECATION")
    override fun vibrate(on: Boolean) {
        val v = context.getSystemService(Vibrator::class.java)
        if (!on) return v.cancel()
        val pattern = longArrayOf(0, 500, 400, 500)
        if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createWaveform(pattern, 0)) else v.vibrate(pattern, 0)
    }
}
