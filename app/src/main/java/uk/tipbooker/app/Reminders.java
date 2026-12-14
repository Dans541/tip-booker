package uk.tipbooker.app;

import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

// Booking reminders: 6pm the evening before, and 1 hour before the slot.
// The app hands over its upcoming bookings whenever they change; alarms are rebuilt after a phone restart.
public class Reminders extends BroadcastReceiver {
  static final String FIRE = "uk.tipbooker.app.REMIND";

  static void set(Context c, String json) {
    SharedPreferences sp = c.getSharedPreferences("tip", 0);
    AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
    for (String k : sp.getStringSet("alarmKeys", new java.util.HashSet<>())) am.cancel(pi(c, Integer.parseInt(k), null));
    java.util.Set<String> keys = new java.util.HashSet<>();
    try {
      org.json.JSONArray a = new org.json.JSONArray(json == null || json.isEmpty() ? "[]" : json);
      java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.UK);
      long now = System.currentTimeMillis();
      for (int i = 0; i < a.length(); i++) {
        org.json.JSONObject b = a.getJSONObject(i);
        long start = f.parse(b.getString("date") + " " + b.getString("slot").substring(0, 5)).getTime();
        java.util.Calendar eve = java.util.Calendar.getInstance(); eve.setTimeInMillis(start);
        eve.add(java.util.Calendar.DATE, -1); eve.set(java.util.Calendar.HOUR_OF_DAY, 18); eve.set(java.util.Calendar.MINUTE, 0); eve.set(java.util.Calendar.SECOND, 0);
        String where = b.optString("site") + " recycling centre", time = b.getString("slot").substring(0, 5), reg = b.optString("reg");
        long[] at = { eve.getTimeInMillis(), start - 3600_000L };
        String[] title = { "Tip run tomorrow at " + time, "Tip run in 1 hour" };
        String[] text = { where + (reg.isEmpty() ? "" : " · take " + reg), where + " at " + time + (reg.isEmpty() ? "" : " · " + reg) };
        for (int k = 0; k < 2; k++) {
          if (at[k] <= now) continue;
          int code = (b.optString("id") + k).hashCode() & 0x7fffffff;
          Intent in = new Intent(c, Reminders.class).setAction(FIRE).putExtra("title", title[k]).putExtra("text", text[k]).putExtra("code", code);
          am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at[k], pi(c, code, in));
          keys.add(String.valueOf(code));
        }
      }
    } catch (Exception e) { }
    sp.edit().putStringSet("alarmKeys", keys).putString("reminders", json == null ? "" : json).apply();
  }

  static PendingIntent pi(Context c, int code, Intent in) {
    if (in == null) in = new Intent(c, Reminders.class).setAction(FIRE);
    return PendingIntent.getBroadcast(c, code, in, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
  }

  @Override public void onReceive(Context c, Intent i) {
    String a = i.getAction();
    if ("android.intent.action.MY_PACKAGE_REPLACED".equals(a)) {
      SharedPreferences sp = c.getSharedPreferences("tip", 0); String v = sp.getString("silentTo", null);
      if (v != null) { sp.edit().remove("silentTo").apply(); Updater.doneNote(c, v); }
    }
    if (Intent.ACTION_BOOT_COMPLETED.equals(a) || "android.intent.action.MY_PACKAGE_REPLACED".equals(a)) {
      set(c, c.getSharedPreferences("tip", 0).getString("reminders", ""));
      try { Notices.schedule(c); } catch (Exception e) { }
      return;
    }
    if (!FIRE.equals(a)) return;
    NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
    if (android.os.Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(new NotificationChannel("remind", "Booking reminders", NotificationManager.IMPORTANCE_HIGH));
    PendingIntent open = PendingIntent.getActivity(c, 3, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    android.app.Notification.Builder b = android.os.Build.VERSION.SDK_INT >= 26 ? new android.app.Notification.Builder(c, "remind") : new android.app.Notification.Builder(c);
    nm.notify(i.getIntExtra("code", 5), b.setSmallIcon(R.drawable.ic_notify).setContentTitle(i.getStringExtra("title"))
      .setContentText(i.getStringExtra("text")).setContentIntent(open).setAutoCancel(true).build());
  }
}
