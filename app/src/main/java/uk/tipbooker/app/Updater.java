package uk.tipbooker.app;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;

// Silent updates: when an update push arrives, downloads the new version from this app's GitHub releases and
// installs it in the background. Android allows this without a prompt (Android 12+) when this app installed
// the current version itself. If Android still wants a tap, or anything fails, it falls back to the
// "update ready" notification.
public class Updater extends BroadcastReceiver {
  static final String RESULT = "uk.tipbooker.app.SILENT_RESULT";
  static final String REPO = "https://github.com/Dans541/tip-booker/releases/download/";

  static boolean canSilent(Context c) {
    return android.os.Build.VERSION.SDK_INT >= 31 && c.getPackageManager().canRequestPackageInstalls() && !MainActivity.visible;
  }

  static void install(Context c, String version) throws Exception {
    if (!version.matches("[0-9.]+")) throw new Exception("bad version");
    java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL(REPO + "v" + version + "/TipBooker.apk").openConnection();
    h.setInstanceFollowRedirects(true); h.setRequestProperty("User-Agent", "TipBooker"); h.setConnectTimeout(15000); h.setReadTimeout(30000);
    PackageInstaller pi = c.getPackageManager().getPackageInstaller();
    PackageInstaller.SessionParams sp = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
    sp.setAppPackageName(c.getPackageName());
    if (android.os.Build.VERSION.SDK_INT >= 31) sp.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
    int sid = pi.createSession(sp);
    try (PackageInstaller.Session s = pi.openSession(sid)) {
      try (java.io.InputStream in = h.getInputStream(); java.io.OutputStream out = s.openWrite("update.apk", 0, -1)) { in.transferTo(out); s.fsync(out); }
      c.getSharedPreferences("tip", 0).edit().putString("silentTo", version).apply();
      Intent cb = new Intent(c, Updater.class).setAction(RESULT).putExtra("version", version);
      s.commit(PendingIntent.getBroadcast(c, 11, cb, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE).getIntentSender());
    }
  }

  @Override public void onReceive(Context c, Intent i) {
    int st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, -999);
    if (st == PackageInstaller.STATUS_SUCCESS) return;
    c.getSharedPreferences("tip", 0).edit().remove("silentTo").apply();
    readyNote(c, i.getStringExtra("version"));   // needs a tap after all, or failed: offer the normal update
  }

  static void readyNote(Context c, String version) {
    note(c, 77, "updates", "App updates", "Tip Booker " + (version == null ? "" : version + " ") + "is ready", "Tap to install the update.",
      new Intent(c, MainActivity.class).putExtra("update", true).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP));
  }
  static void doneNote(Context c, String version) {
    note(c, 78, "updated", "Updated in the background", "Tip Booker updated to " + version, "Installed in the background. Nothing to do.",
      new Intent(c, MainActivity.class));
  }
  static void note(Context c, int id, String ch, String chName, String title, String body, Intent open) {
    NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
    if (android.os.Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(new NotificationChannel(ch, chName, id == 78 ? NotificationManager.IMPORTANCE_LOW : NotificationManager.IMPORTANCE_HIGH));
    android.app.Notification.Builder b = android.os.Build.VERSION.SDK_INT >= 26 ? new android.app.Notification.Builder(c, ch) : new android.app.Notification.Builder(c);
    nm.notify(id, b.setSmallIcon(R.drawable.ic_notify).setContentTitle(title).setContentText(body)
      .setContentIntent(PendingIntent.getActivity(c, id, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)).setAutoCancel(true).build());
  }
}
