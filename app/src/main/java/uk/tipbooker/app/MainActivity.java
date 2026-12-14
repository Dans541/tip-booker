package uk.tipbooker.app;

import android.app.Activity;
import android.os.Bundle;
import android.webkit.*;
import android.widget.FrameLayout;
import java.io.InputStream;

public class MainActivity extends Activity {
  // Updates: latest GitHub release of the public repo. Only the version tag and APK link are read; nothing is sent.
  static final String RELEASES = "https://api.github.com/repos/Dans541/tip-booker/releases/latest";
  static final String FORM = "https://www.cornwall.gov.uk/rubbish-recycling-and-waste/household-waste-and-recycling-centres/household-waste-and-recycling-centre-booking-form/";
  WebView ui, worker;
  String job = "{}";
  String autoJs;

  boolean wantPass, wantUpdate;
  volatile String liveHtml; int loadedUi;
  // The home screen widget opens the arrival pass for the next booking.
  @Override protected void onNewIntent(android.content.Intent i) {
    super.onNewIntent(i);
    if (i.getBooleanExtra("update", false) && ui != null) ui.evaluateJavascript("localStorage.upAt=0;upCheck()", null);
    if (i.getBooleanExtra("pass", false) && ui != null) ui.evaluateJavascript("closePass();tab('book');openNextPass()", null);
  }
  @Override protected void onCreate(Bundle b) {
    wantPass = getIntent().getBooleanExtra("pass", false);
    wantUpdate = getIntent().getBooleanExtra("update", false);
    super.onCreate(b);
    // live screens: if the downloaded screens failed to start twice in a row, fall back to the built-in ones
    android.content.SharedPreferences tp = getSharedPreferences("tip", 0);
    if (Live.active(this) && tp.getInt("uiFails", 0) >= 2) { Live.discard(this); tp.edit().putInt("uiFails", 0).apply(); }
    tp.edit().putInt("uiFails", tp.getInt("uiFails", 0) + 1).apply();
    autoJs = Live.file(this, "auto.js");
    liveHtml = Live.active(this) ? Live.file(this, "index.html") : null;
    loadedUi = Live.current(this);
    new Thread(() -> Live.fetch(this)).start();
    try { Notices.schedule(this); } catch (Exception e) { }   // never let background setup stop the app opening
    new Thread(() -> Notices.check(this)).start();
    // ask once for notification permission (Android 13+), for announcements and slot alerts
    android.content.SharedPreferences sp = getSharedPreferences("tip", 0);
    if (android.os.Build.VERSION.SDK_INT >= 33 && !sp.getBoolean("askedNotif", false)
        && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
      sp.edit().putBoolean("askedNotif", true).apply();
      requestPermissions(new String[]{ android.Manifest.permission.POST_NOTIFICATIONS }, 2);
    }
    FrameLayout root = new FrameLayout(this);
    worker = new WebView(this);           // hidden: drives the council site
    ui = new WebView(this);               // visible: our screens
    root.addView(worker, new FrameLayout.LayoutParams(1, 1));
    root.addView(ui);
    setContentView(root);
    boolean night = (getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    int bg = night ? 0xFF0B0D0C : 0xFFF6F7F5;
    root.setBackgroundColor(bg); ui.setBackgroundColor(bg);
    android.view.Window win = getWindow();
    if (android.os.Build.VERSION.SDK_INT >= 30) {
      win.setDecorFitsSystemWindows(false);
      int light = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
      win.getInsetsController().setSystemBarsAppearance(night ? 0 : light, light);
    } else {
      int f = android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE | android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
      if (!night) f |= android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | (android.os.Build.VERSION.SDK_INT >= 26 ? android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0);
      win.getDecorView().setSystemUiVisibility(f);
    }
    // keep content clear of the status bar, nav bar and keyboard
    root.setOnApplyWindowInsetsListener((v, ins) -> {
      int top = ins.getSystemWindowInsetTop(), bottom = ins.getSystemWindowInsetBottom();
      v.setPadding(ins.getSystemWindowInsetLeft(), top, ins.getSystemWindowInsetRight(), bottom);
      return ins.consumeSystemWindowInsets();
    });

    for (WebView w : new WebView[]{ui, worker}) {
      w.getSettings().setJavaScriptEnabled(true);
      w.getSettings().setDomStorageEnabled(true);
    }
    ui.getSettings().setTextZoom(100); // ignore the phone's font-size setting so layouts never overflow
    worker.addJavascriptInterface(new Object() {
      @JavascriptInterface public String job() { return job; }
      @JavascriptInterface public void report(String json) { toUi(json); }
    }, "Bridge");
    worker.setWebViewClient(new WebViewClient() {
      @Override public void onPageFinished(WebView v, String url) { v.evaluateJavascript(autoJs, null); }
    });
    ui.addJavascriptInterface(new Object() {
      // Cancel a booking: load its council cancellation page in the hidden worker; auto.js presses "Yes, cancel booking" once.
      @JavascriptInterface public void cancel(String j, String url) { runOnUiThread(() -> {
        if (!url.startsWith("https://www.cornwall.gov.uk/") || !url.contains("cancellation")) return;
        job = j; worker.loadUrl(url);
      }); }
      @JavascriptInterface public void start(String j) { runOnUiThread(() -> {
        job = j;
        CookieManager.getInstance().removeAllCookies(ok -> worker.loadUrl(FORM));
      }); }
      @JavascriptInterface public void open(String url) { runOnUiThread(() -> {
        try { startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))); } catch (Exception e) { }
      }); }
      // Read-only check of a council cancellation link: loads the page, never submits it.
      // "open" = the page still offers "Yes, cancel booking"; "cancelled" = it shows an error/no form; "unknown" = couldn't tell.
      @JavascriptInterface public void lastBooked(String t) { try { getSharedPreferences("tip", 0).edit().putLong("lastBooked", Long.parseLong(t)).apply(); } catch (Exception e) { } }
      @JavascriptInterface public void checkLive() {
        new Thread(() -> {
          boolean got = Live.fetch(MainActivity.this);
          runOnUiThread(() -> { ui.evaluateJavascript("onLiveChecked(" + got + ")", null); if (got) ui.postDelayed(MainActivity.this::applyLive, 900); });
        }).start();
      }
      @JavascriptInterface public void uiOk() { getSharedPreferences("tip", 0).edit().putInt("uiFails", 0).apply(); }
      @JavascriptInterface public int uiVersion() { return loadedUi; }
      @JavascriptInterface public String appVersion() { try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception e) { return ""; } }
      @JavascriptInterface public boolean launchUpdate() { boolean v = wantUpdate; wantUpdate = false; return v; }
      @JavascriptInterface public boolean launchPass() { boolean v = wantPass; wantPass = false; return v; }
      @JavascriptInterface public void bright(boolean on) { runOnUiThread(() -> {
        android.view.WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = on ? 1f : android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        getWindow().setAttributes(lp);
        if (on) getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); else getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
      }); }
      @JavascriptInterface public void reminders(String json) { Reminders.set(MainActivity.this, json); }
      @JavascriptInterface public void widget(String json) {
        getSharedPreferences("tip", 0).edit().putString("next", json == null ? "" : json).apply();
        Widget.refresh(MainActivity.this);
      }
      @JavascriptInterface public boolean watching() { return !getSharedPreferences("tip", 0).getString("watch", "").isEmpty(); }
      @JavascriptInterface public void watch(String job) {
        try { Watcher.schedule(MainActivity.this, job); } catch (Exception e) { }
        if (job != null && !job.isEmpty() && android.os.Build.VERSION.SDK_INT >= 33
            && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
          runOnUiThread(() -> requestPermissions(new String[]{ android.Manifest.permission.POST_NOTIFICATIONS }, 1));
      }
      @JavascriptInterface public void checkUpdate() {
        new Thread(() -> {
          try {
            java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(RELEASES).openConnection();
            c.setRequestProperty("Accept", "application/vnd.github+json"); c.setRequestProperty("User-Agent", "TipBooker");
            c.setConnectTimeout(15000); c.setReadTimeout(15000);
            if (c.getResponseCode() != 200) return;
            String body; try (InputStream in = c.getInputStream()) { body = new String(in.readAllBytes(), "UTF-8"); }
            org.json.JSONObject r = new org.json.JSONObject(body);
            String tag = r.optString("tag_name").replaceFirst("^v", ""), mine = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            org.json.JSONArray as = r.optJSONArray("assets"); String url = "";
            for (int i = 0; as != null && i < as.length(); i++) { String u = as.getJSONObject(i).optString("browser_download_url"); if (u.endsWith(".apk")) url = u; }
            if (url.isEmpty() || !newer(tag, mine)) return;
            String js = "onUpdate(" + new org.json.JSONObject().put("version", tag).put("url", url).put("notes", r.optString("body")).toString() + ")";
            runOnUiThread(() -> ui.evaluateJavascript(js, null));
          } catch (Exception e) { }
        }).start();
      }
      @JavascriptInterface public void installUpdate(String url) {
        if (!url.startsWith("https://github.com/Dans541/tip-booker/releases/")) return;
        if (android.os.Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
          runOnUiThread(() -> {
            startActivity(new android.content.Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, android.net.Uri.parse("package:" + getPackageName())));
            ui.evaluateJavascript("onUpdateStatus('allow')", null);
          });
          return;
        }
        new Thread(() -> {
          try {
            java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
            c.setInstanceFollowRedirects(true); c.setRequestProperty("User-Agent", "TipBooker"); c.setConnectTimeout(20000); c.setReadTimeout(60000);
            android.content.pm.PackageInstaller pi = getPackageManager().getPackageInstaller();
            android.content.pm.PackageInstaller.SessionParams sp = new android.content.pm.PackageInstaller.SessionParams(android.content.pm.PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            sp.setAppPackageName(getPackageName());
            if (android.os.Build.VERSION.SDK_INT >= 31) sp.setRequireUserAction(android.content.pm.PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
            int sid = pi.createSession(sp);
            try (android.content.pm.PackageInstaller.Session s = pi.openSession(sid)) {
              try (InputStream in = c.getInputStream(); java.io.OutputStream out = s.openWrite("update.apk", 0, -1)) { in.transferTo(out); s.fsync(out); }
              android.content.Intent cb = new android.content.Intent("uk.tipbooker.app.INSTALL").setPackage(getPackageName());
              int fl = android.app.PendingIntent.FLAG_UPDATE_CURRENT | (android.os.Build.VERSION.SDK_INT >= 31 ? android.app.PendingIntent.FLAG_MUTABLE : 0);
              s.commit(android.app.PendingIntent.getBroadcast(MainActivity.this, 9, cb, fl).getIntentSender());
            }
          } catch (Exception e) { runOnUiThread(() -> ui.evaluateJavascript("onUpdateStatus('failed')", null)); }
        }).start();
      }
      @JavascriptInterface public void checkCancel(String id, String url) {
        new Thread(() -> {
          String st = "unknown";
          try {
            if (url.startsWith("https://www.cornwall.gov.uk/")) {
              java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
              c.setRequestProperty("User-Agent", "Mozilla/5.0"); c.setConnectTimeout(15000); c.setReadTimeout(15000); c.setInstanceFollowRedirects(true);
              int code = c.getResponseCode();
              if (code >= 400 && code < 500) st = "cancelled";
              else if (code == 200) {
                String html; try (InputStream in = c.getInputStream()) { html = new String(in.readAllBytes(), "UTF-8"); }
                st = html.contains("Yes, cancel booking") ? "open" : "cancelled";
              }
            }
          } catch (Exception e) { }
          final String js = "onCancelCheck(" + org.json.JSONObject.quote(id) + "," + org.json.JSONObject.quote(st) + ")";
          runOnUiThread(() -> ui.evaluateJavascript(js, null));
        }).start();
      }
      @JavascriptInterface public void lookup(String postcode) {
        new Thread(() -> {
          String out;
          try {
            java.net.URL u = new java.net.URL("https://www.cornwall.gov.uk/umbraco/surface/geo/MyAreaAddressList?postcode=" + java.net.URLEncoder.encode(postcode.trim(), "UTF-8"));
            java.net.HttpURLConnection c = (java.net.HttpURLConnection) u.openConnection();
            c.setRequestProperty("User-Agent", "Mozilla/5.0"); c.setConnectTimeout(15000); c.setReadTimeout(15000);
            String html; try (InputStream in = c.getInputStream()) { html = new String(in.readAllBytes(), "UTF-8"); }
            org.json.JSONArray arr = new org.json.JSONArray();
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("<option value=\"(\\d+)\">([^<]*)</option>").matcher(html);
            while (m.find()) {
              String t = m.group(2).replace("&#xD;&#xA;", ", ").replace("&amp;", "&").replaceAll(",\\s*$", "").trim();
              arr.put(new org.json.JSONObject().put("uprn", m.group(1)).put("text", t));
            }
            out = new org.json.JSONObject().put("ok", true).put("addresses", arr).toString();
          } catch (Exception e) {
            try { out = new org.json.JSONObject().put("ok", false).put("error", String.valueOf(e.getMessage())).toString(); } catch (Exception x) { out = "{\"ok\":false}"; }
          }
          final String js = "onLookup(" + out + ")";
          runOnUiThread(() -> ui.evaluateJavascript(js, null));
        }).start();
      }
      @JavascriptInterface public void confirm() { runOnUiThread(() -> {
        job = job.replace("\"mode\":\"prepare\"", "\"mode\":\"confirm\"");
        worker.evaluateJavascript("window.__confirm && window.__confirm()", null);
      }); }
      @JavascriptInterface public void haptic(String kind) { runOnUiThread(() -> ui.performHapticFeedback(
        "confirm".equals(kind) && android.os.Build.VERSION.SDK_INT >= 30 ? android.view.HapticFeedbackConstants.CONFIRM : android.view.HapticFeedbackConstants.CLOCK_TICK)); }
      @JavascriptInterface public void copy(String text) { runOnUiThread(() -> {
        android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        cm.setPrimaryClip(android.content.ClipData.newPlainText("Booking reference", text));
      }); }
      @JavascriptInterface public void calendar(String title, String start, String end, String where, String notes) { runOnUiThread(() -> {
        try {
          android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_INSERT).setData(android.provider.CalendarContract.Events.CONTENT_URI)
            .putExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, Long.parseLong(start))
            .putExtra(android.provider.CalendarContract.EXTRA_EVENT_END_TIME, Long.parseLong(end))
            .putExtra(android.provider.CalendarContract.Events.TITLE, title)
            .putExtra(android.provider.CalendarContract.Events.EVENT_LOCATION, where)
            .putExtra(android.provider.CalendarContract.Events.DESCRIPTION, notes);
          startActivity(i);
        } catch (Exception e) { }
      }); }
    }, "App");
    ui.setWebChromeClient(new WebChromeClient());
    // hold the system splash until the page has drawn (max 2s)
    final boolean[] ready = {false};
    ui.setWebViewClient(new WebViewClient() {
      @Override public void onPageFinished(WebView v, String u) { v.postDelayed(() -> ready[0] = true, 150); }
      @Override public android.webkit.WebResourceResponse shouldInterceptRequest(WebView v, android.webkit.WebResourceRequest r) {
        String html = liveHtml;
        if (html != null && "file:///android_asset/index.html".equals(r.getUrl().toString().split("\\?")[0]))
          return new android.webkit.WebResourceResponse("text/html", "utf-8", new java.io.ByteArrayInputStream(html.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        return null;
      }
    });
    root.postDelayed(() -> ready[0] = true, 2000);
    root.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
      @Override public boolean onPreDraw() { if (!ready[0]) return false; root.getViewTreeObserver().removeOnPreDrawListener(this); return true; }
    });
    loadScreens();
  }

  void toUi(String json) {
    runOnUiThread(() -> ui.evaluateJavascript("onReport(" + json + ")", null));
  }

  String asset(String n) {
    try (InputStream in = getAssets().open(n)) { return new String(in.readAllBytes(), "UTF-8"); }
    catch (Exception e) { throw new RuntimeException(e); }
  }

  @Override public void onBackPressed() { ui.evaluateJavascript("goBack()", r -> { if (!"true".equals(r)) super.onBackPressed(); }); }

  static boolean newer(String a, String b) {
    String[] x = a.split("\\."), y = b.split("\\.");
    for (int i = 0; i < Math.max(x.length, y.length); i++) {
      int p = i < x.length ? parse(x[i]) : 0, q = i < y.length ? parse(y[i]) : 0;
      if (p != q) return p > q;
    }
    return false;
  }
  static int parse(String s) { try { return Integer.parseInt(s.replaceAll("\\D", "")); } catch (Exception e) { return 0; } }

  // Android asks the user to confirm an app update; this opens that prompt when the installer requests it.
  final android.content.BroadcastReceiver installRx = new android.content.BroadcastReceiver() {
    @Override public void onReceive(android.content.Context c, android.content.Intent i) {
      int st = i.getIntExtra(android.content.pm.PackageInstaller.EXTRA_STATUS, -999);
      if (st == android.content.pm.PackageInstaller.STATUS_PENDING_USER_ACTION) {
        android.content.Intent confirm = i.getParcelableExtra(android.content.Intent.EXTRA_INTENT);
        if (confirm != null) { confirm.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(confirm); }
      } else if (st != android.content.pm.PackageInstaller.STATUS_SUCCESS) ui.evaluateJavascript("onUpdateStatus('failed')", null);
    }
  };
  static volatile boolean visible;
  // Shows the newest screens. Downloaded (live) screens are handed to the WebView directly, with the same base
  // address as the built-in ones so fonts, images and saved data (localStorage) stay exactly where they were.
  void loadScreens() {
    String html = liveHtml;
    if (html != null) ui.loadDataWithBaseURL("file:///android_asset/index.html", html, "text/html", "utf-8", null);
    else ui.loadUrl("file:///android_asset/index.html");
  }
  // switch to the newest screens: load them fresh, never from the WebView's cache of the old page
  void applyLive() {
    autoJs = Live.file(this, "auto.js"); liveHtml = Live.active(this) ? Live.file(this, "index.html") : null; loadedUi = Live.current(this);
    ui.clearCache(false);
    loadScreens();
  }
  @Override protected void onStart() {
    super.onStart(); visible = true;
    // a newer live version arrived while the app was in the background: switch to it now
    if (ui != null && loadedUi > 0 && Live.current(this) > loadedUi) applyLive();
    android.content.IntentFilter f = new android.content.IntentFilter("uk.tipbooker.app.INSTALL");
    if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(installRx, f, android.content.Context.RECEIVER_NOT_EXPORTED); else registerReceiver(installRx, f);
  }
  @Override protected void onStop() { visible = false; new Thread(() -> Live.fetch(getApplicationContext())).start(); try { unregisterReceiver(installRx); } catch (Exception e) { } super.onStop(); }
}
