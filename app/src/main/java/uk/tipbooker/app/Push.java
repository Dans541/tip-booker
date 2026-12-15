package uk.tipbooker.app;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;
import java.util.Map;

// Receives pushes. type=update: "new version" notification that opens the app's Update button.
// type=notice (or anything else): a news notification.
public class Push extends FirebaseMessagingService {
  @Override public void onMessageReceived(RemoteMessage m) {
    Map<String, String> d = m.getData();
    boolean update = "update".equals(d.get("type"));
    String title = d.containsKey("title") ? d.get("title") : (update ? "Tip Booker update ready" : "Tip Booker");
    String body = d.containsKey("body") ? d.get("body") : (update ? "Tap to install the new version." : "");
    if (update) {
      try { if (!MainActivity.newer(d.get("version") == null ? "" : d.get("version"), getPackageManager().getPackageInfo(getPackageName(), 0).versionName)) return; } catch (Exception e) { }
    }
    if ("ui".equals(d.get("type"))) { Live.fetch(this); try { Notices.retryLive(this); } catch (Exception e) { } return; }
    if (update) {
      String v = d.get("version") == null ? "" : d.get("version");
      if (Updater.canSilent(this)) { try { Updater.install(this, v); return; } catch (Exception e) { } }
      Updater.readyNote(this, v); return;
    }
    NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
    String ch = update ? "updates" : "news";
    if (android.os.Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(new NotificationChannel(ch, update ? "App updates" : "News from Tip Booker", NotificationManager.IMPORTANCE_HIGH));
    Intent i = new Intent(this, MainActivity.class).putExtra("update", update).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
    PendingIntent pi = PendingIntent.getActivity(this, update ? 7 : 8, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    android.app.Notification.Builder b = android.os.Build.VERSION.SDK_INT >= 26 ? new android.app.Notification.Builder(this, ch) : new android.app.Notification.Builder(this);
    nm.notify(update ? 77 : (title + body).hashCode(), b.setSmallIcon(R.drawable.ic_notify).setContentTitle(title).setContentText(body)
      .setStyle(new android.app.Notification.BigTextStyle().bigText(body)).setContentIntent(pi).setAutoCancel(true).build());
  }
  @Override public void onNewToken(String t) { }
}
