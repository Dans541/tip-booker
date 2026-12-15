package uk.tipbooker.app;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

// Announcements: every ~30 minutes, reads notices.json from the public GitHub repo and shows any new notice
// as a notification. Read-only; nothing about the user is sent. Each notice is shown once (by id).
public class Notices extends JobService {
  static final int ID = 43;
  static final String URL = "https://raw.githubusercontent.com/Dans541/tip-booker/main/notices.json";

  static void schedule(Context c) {
    JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
    for (JobInfo j : js.getAllPendingJobs()) if (j.getId() == ID) return;
    js.schedule(new JobInfo.Builder(ID, new ComponentName(c, Notices.class))
      .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(30 * 60 * 1000L).setPersisted(true).build());
  }

  // After a screens push, GitHub's cache can still serve the old screens for a few minutes,
  // so check again at about 2, 5 and 10 minutes (a quick no-op once the new screens are in).
  static final int RETRY = 44;
  static final long[] RETRY_MIN = { 2, 5, 10 };
  static void retryLive(Context c) {
    JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
    for (int i = 0; i < RETRY_MIN.length; i++) {
      js.schedule(new JobInfo.Builder(RETRY + i, new ComponentName(c, Notices.class))
        .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setMinimumLatency(RETRY_MIN[i] * 60_000L)
        .setOverrideDeadline((RETRY_MIN[i] + 5) * 60_000L).build());
    }
  }

  @Override public boolean onStartJob(JobParameters p) {
    final int id = p.getJobId();
    new Thread(() -> { if (id >= RETRY && id < RETRY + RETRY_MIN.length) Live.fetch(this); else check(this); jobFinished(p, false); }).start();
    return true;
  }
  @Override public boolean onStopJob(JobParameters p) { return true; }

  static void check(Context c) {
    CheckIn.maybe(c);
    try {
      java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL(URL + "?t=" + (System.currentTimeMillis() / 300000)).openConnection();
      h.setRequestProperty("User-Agent", "TipBooker"); h.setConnectTimeout(15000); h.setReadTimeout(15000); h.setUseCaches(false);
      if (h.getResponseCode() != 200) return;
      String body; try (java.io.InputStream in = h.getInputStream()) { body = new String(in.readAllBytes(), "UTF-8"); }
      org.json.JSONArray list = new org.json.JSONArray(body);
      SharedPreferences sp = c.getSharedPreferences("tip", 0);
      java.util.Set<String> seen = new java.util.HashSet<>(sp.getStringSet("seenNotices", new java.util.HashSet<>()));
      boolean first = !sp.getBoolean("noticesInit", false);
      String today = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.UK).format(new java.util.Date());
      for (int i = 0; i < list.length(); i++) {
        org.json.JSONObject n = list.getJSONObject(i);
        String id = n.optString("id"); if (id.isEmpty() || seen.contains(id)) continue;
        seen.add(id);
        String until = n.optString("until", "");
        if (first || (!until.isEmpty() && until.compareTo(today) < 0)) continue;   // don't replay old notices on first install
        show(c, id.hashCode(), n.optString("title", "Tip Booker"), n.optString("body", ""));
      }
      sp.edit().putStringSet("seenNotices", seen).putBoolean("noticesInit", true).apply();
    } catch (Exception e) { }
  }

  static void show(Context c, int id, String title, String body) {
    NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
    if (android.os.Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(new NotificationChannel("news", "News from Tip Booker", NotificationManager.IMPORTANCE_DEFAULT));
    PendingIntent pi = PendingIntent.getActivity(c, 1, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    android.app.Notification.Builder b = android.os.Build.VERSION.SDK_INT >= 26 ? new android.app.Notification.Builder(c, "news") : new android.app.Notification.Builder(c);
    nm.notify(id, b.setSmallIcon(R.drawable.ic_notify).setContentTitle(title).setContentText(body)
      .setStyle(new android.app.Notification.BigTextStyle().bigText(body)).setContentIntent(pi).setAutoCancel(true).build());
  }
}
