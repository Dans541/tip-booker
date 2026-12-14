package uk.tipbooker.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

// Home screen widget: shows the next upcoming booking. The app pushes it via MainActivity.App.widget().
public class Widget extends AppWidgetProvider {
  @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) { refresh(c); }

  static void refresh(Context c) {
    android.content.SharedPreferences p = c.getSharedPreferences("tip", Context.MODE_PRIVATE);
    String title = "", sub = "";
    try {
      String j = p.getString("next", "");
      if (!j.isEmpty()) { org.json.JSONObject o = new org.json.JSONObject(j); title = o.optString("title"); sub = o.optString("sub"); }
    } catch (Exception e) { }
    RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
    v.setTextViewText(R.id.w_label, title.isEmpty() ? "Tip Booker" : "Next tip run");
    v.setTextViewText(R.id.w_title, title.isEmpty() ? "No upcoming bookings" : title);
    v.setTextViewText(R.id.w_sub, title.isEmpty() ? "Tap to book a slot" : sub + " · tap for pass");
    Intent i = new Intent(c, MainActivity.class).putExtra("pass", !title.isEmpty()).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
    v.setOnClickPendingIntent(R.id.w_root, PendingIntent.getActivity(c, 0, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
    AppWidgetManager m = AppWidgetManager.getInstance(c);
    m.updateAppWidget(new ComponentName(c, Widget.class), v);
  }
}
