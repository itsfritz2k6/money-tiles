package com.fritzink.isavemoney;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;

/** The cycle tile's reminders: a daily "take your pill" note (skipped once she's ticked it) and a heads-up
 *  two days before her period is due. One inexact alarm a day at her chosen time; nothing leaves the phone.
 *  The page sets everything through Native.setCycleReminders; "Took it" on the note is handed back to the
 *  page through Native.pillQueue the next time the app opens. */
public class CycleReminder extends BroadcastReceiver {
    static final String PREFS = "cycle";
    static final String CHANNEL = "reminders";
    static final String TOOK = "com.fritzink.isavemoney.TOOK_PILL";
    static final int PILL_NOTE = 21, HEADS_NOTE = 22;

    static String day(Calendar c) { return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(c.getTime()); }

    @Override
    public void onReceive(Context c, Intent in) {
        SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String today = day(Calendar.getInstance());
        if (TOOK.equals(in.getAction())) {
            sp.edit().putString("last", today).putString("queue", (sp.getString("queue", "") + "," + today).replaceFirst("^,", "")).apply();
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            if (nm != null) nm.cancel(PILL_NOTE);
            return;
        }
        if (Intent.ACTION_BOOT_COMPLETED.equals(in.getAction()) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(in.getAction())) { schedule(c); return; }

        if (sp.getBoolean("pillOn", false) && !today.equals(sp.getString("last", ""))) {
            Intent took = new Intent(c, CycleReminder.class).setAction(TOOK);
            PendingIntent tp = PendingIntent.getBroadcast(c, 31, took, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            note(c, PILL_NOTE, "Time for your pill", "Tap Took it once you've taken today's pill.",
                    new Notification.Action.Builder(null, "Took it", tp).build());
        }
        Calendar soon = Calendar.getInstance(); soon.add(Calendar.DAY_OF_MONTH, 2);
        String next = sp.getString("next", "");
        if (sp.getBoolean("headsOn", false) && day(soon).equals(next) && !next.equals(sp.getString("headsSent", ""))) {
            note(c, HEADS_NOTE, "Your period may start in 2 days", "Around " + next.substring(5).replace('-', '/') + ". Supplies on your shopping list?", null);
            sp.edit().putString("headsSent", next).apply();
        }
        schedule(c);
    }

    private static void note(Context c, int id, String title, String text, Notification.Action action) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null) return;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Cycle reminders", NotificationManager.IMPORTANCE_DEFAULT);
            ch.setDescription("Pill reminder and period heads-up you turn on in your cycle tile");
            nm.createNotificationChannel(ch);
        }
        Intent open = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, 30 + id, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder nb = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, CHANNEL) : new Notification.Builder(c);
        nb.setSmallIcon(R.drawable.ic_stat).setContentTitle(title).setContentText(text).setContentIntent(pi).setAutoCancel(true);
        if (action != null) nb.addAction(action);
        nm.notify(id, nb.build());
    }

    /** Next alarm at her time (today if it's still ahead, else tomorrow); cancelled when both reminders are off. */
    static void schedule(Context c) {
        SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        AlarmManager am = c.getSystemService(AlarmManager.class);
        if (am == null) return;
        PendingIntent pi = PendingIntent.getBroadcast(c, 32, new Intent(c, CycleReminder.class), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        am.cancel(pi);
        if (!sp.getBoolean("pillOn", false) && !sp.getBoolean("headsOn", false)) return;
        Calendar t = Calendar.getInstance();
        t.set(Calendar.HOUR_OF_DAY, sp.getInt("hh", 21)); t.set(Calendar.MINUTE, sp.getInt("mm", 0)); t.set(Calendar.SECOND, 0); t.set(Calendar.MILLISECOND, 0);
        if (t.getTimeInMillis() <= System.currentTimeMillis() + 30_000) t.add(Calendar.DAY_OF_MONTH, 1);
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.getTimeInMillis(), pi);   // inexact: no special permission needed
    }
}
