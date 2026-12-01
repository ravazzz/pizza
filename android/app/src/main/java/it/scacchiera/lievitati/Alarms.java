package it.scacchiera.lievitati;

import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

/** Avvisi programmati: la pagina manda l'elenco completo, qui si cancellano i vecchi e si mettono i nuovi. */
public class Alarms {
    static final String CH = "timer";

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("alarms", Context.MODE_PRIVATE); }

    static void channel(Context c) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm.getNotificationChannel(CH) != null) return;
        NotificationChannel ch = new NotificationChannel(CH, "Timer delle lavorazioni", NotificationManager.IMPORTANCE_HIGH);
        ch.setDescription("Fine dei timer e passaggi da fare");
        ch.enableVibration(true);
        ch.setVibrationPattern(new long[]{0, 400, 200, 400, 200, 400});
        ch.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
        nm.createNotificationChannel(ch);
    }

    static PendingIntent pi(Context c, int i, String title, String body, int flags) {
        Intent it = new Intent(c, AlarmReceiver.class).setAction("it.scacchiera.lievitati.ALARM");
        if (title != null) { it.putExtra("title", title); it.putExtra("body", body); }
        return PendingIntent.getBroadcast(c, 100 + i, it, flags | PendingIntent.FLAG_IMMUTABLE);
    }

    static synchronized void set(Context c, String json) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        SharedPreferences p = prefs(c);
        int old = p.getInt("n", 0);
        for (int i = 0; i < Math.max(old, 40); i++) {
            PendingIntent x = pi(c, i, null, null, PendingIntent.FLAG_NO_CREATE);
            if (x != null) { am.cancel(x); x.cancel(); }
        }
        int n = 0;
        try {
            JSONArray a = new JSONArray(json);
            long now = System.currentTimeMillis();
            for (int i = 0; i < a.length() && n < 40; i++) {
                JSONObject o = a.getJSONObject(i);
                long t = o.getLong("t");
                if (t <= now) continue;
                PendingIntent x = pi(c, n, o.optString("title", "Lievitati"), o.optString("body", ""), PendingIntent.FLAG_UPDATE_CURRENT);
                try {
                    if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, x);
                    else am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, x);
                } catch (SecurityException e) {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, x);
                }
                n++;
            }
        } catch (Exception e) { json = "[]"; }
        p.edit().putInt("n", n).putString("json", json).apply();
    }

    static void restore(Context c) { set(c, prefs(c).getString("json", "[]")); }

    static void clearShown(Context c) {
        try { c.getSystemService(NotificationManager.class).cancelAll(); } catch (Exception e) { }
    }
}
