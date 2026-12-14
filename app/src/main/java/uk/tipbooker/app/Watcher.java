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
import android.os.Handler;
import android.os.Looper;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.webkit.WebViewClient;

// Slot watcher: every ~15 minutes, runs the council form in a hidden WebView (same script as the app)
// to read the watched day's times. Notifies once when a slot appears, then stops.
public class Watcher extends JobService {
  static final int ID = 42;
  WebView w; JobParameters params; Handler h = new Handler(Looper.getMainLooper());

  static void schedule(Context c, String job) {
    JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
    c.getSharedPreferences("tip", 0).edit().putString("watch", job).apply();
    js.cancel(ID);
    if (job == null || job.isEmpty()) return;
    js.schedule(new JobInfo.Builder(ID, new ComponentName(c, Watcher.class))
      .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(15 * 60 * 1000L).setPersisted(false).build());
  }

  @Override public boolean onStartJob(JobParameters p) {
    params = p;
    final String job = getSharedPreferences("tip", 0).getString("watch", "");
    if (job.isEmpty()) return false;
    try {
      org.json.JSONObject o = new org.json.JSONObject(job);
      String today = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.UK).format(new java.util.Date());
      if (o.optString("watchDate").compareTo(today) < 0) { schedule(this, ""); return false; }
    } catch (Exception e) { return false; }
    final String autoJs;
    autoJs = Live.file(this, "auto.js"); if (autoJs.isEmpty()) return false;
    h.post(() -> {
      w = new WebView(getApplicationContext());
      w.getSettings().setJavaScriptEnabled(true); w.getSettings().setDomStorageEnabled(true);
      w.addJavascriptInterface(new Object() {
        @JavascriptInterface public String job() { return job; }
        @JavascriptInterface public void report(String json) { h.post(() -> onReport(job, json)); }
      }, "Bridge");
      w.setWebViewClient(new WebViewClient() { @Override public void onPageFinished(WebView v, String url) { v.evaluateJavascript(autoJs, null); } });
      CookieManager.getInstance().removeAllCookies(ok -> w.loadUrl(MainActivity.FORM));
    });
    h.postDelayed(this::finish, 90_000);   // give up on this round after 90s
    return true;
  }

  void onReport(String job, String json) {
    try {
      org.json.JSONObject r = new org.json.JSONObject(json), o = new org.json.JSONObject(job);
      String t = r.optString("type");
      if (t.equals("error")) { finish(); return; }
      if (!t.equals("avail")) return;
      org.json.JSONArray days = r.optJSONArray("days");
      for (int i = 0; days != null && i < days.length(); i++) {
        org.json.JSONObject d = days.getJSONObject(i);
        org.json.JSONArray s = d.optJSONArray("slots");
        if (d.optString("date").equals(o.optString("watchDate")) && s != null && s.length() > 0) {
          notify(o.optString("siteName"), d.optString("label", d.optString("date")), s.getString(0), s.length());
          schedule(this, "");
        }
      }
    } catch (Exception e) { }
    finish();
  }

  void notify(String site, String day, String first, int n) {
    NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
    if (android.os.Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(new NotificationChannel("slots", "Slot alerts", NotificationManager.IMPORTANCE_HIGH));
    PendingIntent pi = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    android.app.Notification.Builder b = android.os.Build.VERSION.SDK_INT >= 26 ? new android.app.Notification.Builder(this, "slots") : new android.app.Notification.Builder(this);
    nm.notify(7, b.setSmallIcon(R.drawable.ic_notify).setContentTitle("A slot opened at " + site)
      .setContentText(day + ": " + (n == 1 ? first.replace(" - ", "–") + " is free" : n + " times free, from " + first.substring(0, 5)) + ". Book it before it goes.")
      .setContentIntent(pi).setAutoCancel(true).build());
  }

  void finish() {
    h.removeCallbacksAndMessages(null);
    if (w != null) { w.destroy(); w = null; }
    if (params != null) { jobFinished(params, false); params = null; }
  }

  @Override public boolean onStopJob(JobParameters p) { h.post(this::finish); return true; }
}
