package com.emsi.decomind;

import android.Manifest;
import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.os.Build;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import com.emsi.decomind.data.DatabaseHelper;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Locale;

/** Reçoit l'alarme et restaure les rappels après un redémarrage du téléphone. */
public class ReminderReceiver extends BroadcastReceiver {
    private static final String CHANNEL = "decoration_reminders";
    private static final String ACTION = "com.emsi.decomind.REMINDER";

    private static PendingIntent alarmIntent(Context context, int id, String date) {
        Intent intent = new Intent(context, ReminderReceiver.class).setAction(ACTION);
        intent.putExtra("project_id", id);
        intent.putExtra("reminder_date", date);
        return PendingIntent.getBroadcast(context, id, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    public static boolean canNotify(Context context) {
        return (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context,
                Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
                && NotificationManagerCompat.from(context).areNotificationsEnabled();
    }

    public static void schedule(Context context, int id, String date) {
        long when = parse(date);
        if (when <= System.currentTimeMillis()) return;
        AlarmManager alarm = context.getSystemService(AlarmManager.class);
        alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, alarmIntent(context, id, date));
    }

    public static void cancel(Context context, int id) {
        PendingIntent operation = alarmIntent(context, id, "");
        context.getSystemService(AlarmManager.class).cancel(operation);
        operation.cancel();
        context.getSystemService(NotificationManager.class).cancel(id);
    }

    private static long parse(String date) {
        SimpleDateFormat format = new SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRANCE);
        format.setLenient(false);
        try {
            java.util.Date parsed = format.parse(date);
            return parsed == null ? 0 : parsed.getTime();
        } catch (ParseException e) {
            return 0;
        }
    }

    public static void createChannel(Context context) {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(CHANNEL,
                    context.getString(R.string.reminder_channel), NotificationManager.IMPORTANCE_DEFAULT);
            context.getSystemService(NotificationManager.class).createNotificationChannel(channel);
        }
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            PendingResult result = goAsync();
            new Thread(() -> {
                try (DatabaseHelper db = new DatabaseHelper(context);
                     Cursor reminders = db.afficherRappels()) {
                    while (reminders.moveToNext()) {
                        schedule(context, reminders.getInt(0), reminders.getString(2));
                    }
                } finally {
                    result.finish();
                }
            }, "DecoMind-Reminders").start();
            return;
        }
        if (!ACTION.equals(intent.getAction()) || !canNotify(context)) return;

        int id = intent.getIntExtra("project_id", -1);
        String date = intent.getStringExtra("reminder_date");
        if (date == null) return;
        String name;
        try (DatabaseHelper db = new DatabaseHelper(context);
             Cursor reminder = db.lireRappel(id)) {
            if (!reminder.moveToFirst() || !date.equals(reminder.getString(1))) return;
            name = reminder.getString(0);
        }

        createChannel(context);
        Intent open = new Intent(context, ProjectDetailActivity.class);
        open.putExtra("project_id", id);
        open.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent tap = PendingIntent.getActivity(context, id, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder notification = new NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_reminder_notification)
                .setContentTitle(context.getString(R.string.reminder_notification_title))
                .setContentText(context.getString(R.string.reminder_notification_text, name))
                .setContentIntent(tap)
                .setAutoCancel(true);
        context.getSystemService(NotificationManager.class).notify(id, notification.build());
    }
}
