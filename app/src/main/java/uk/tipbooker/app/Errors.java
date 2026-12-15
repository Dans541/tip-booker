package uk.tipbooker.app;

import android.content.Context;
import android.content.SharedPreferences;

// Anonymous crash and error reports, so problems can be fixed before anyone has to mention them.
// Sends only: where it happened, the error text with anything that looks personal removed (emails, numbers,
// postcodes, number plates), the app and screens versions, phone model and Android version, and the time.
// At most 10 reports a day from one phone.
public class Errors {
  // App crashes: kept on the phone as the app closes, then sent the next time it runs.
  static void install(Context app) {
    final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
    Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
      try {
        StringBuilder s = new StringBuilder(String.valueOf(e));
        StackTraceElement[] st = e.getStackTrace();
        for (int i = 0; i < Math.min(4, st.length); i++) s.append(" | ").append(st[i].getClassName().replace("uk.tipbooker.app.", "")).append('.').append(st[i].getMethodName()).append(':').append(st[i].getLineNumber());
        app.getSharedPreferences("tip", 0).edit().putString("crash", s.toString()).commit();
      } catch (Throwable x) { }
      if (prev != null) prev.uncaughtException(t, e);
    });
  }

  static void flush(Context c) {
    SharedPreferences sp = c.getSharedPreferences("tip", 0);
    String crash = sp.getString("crash", null);
    if (crash != null && send(c, "crash", crash)) sp.edit().remove("crash").apply();
  }

  static void report(Context c, String where, String msg) { new Thread(() -> send(c, where, msg)).start(); }

  static String clean(String s) {
    if (s == null) return "";
    s = s.replaceAll("[\\w.+-]+@[\\w-]+\\.[\\w.]+", "[email]")
         .replaceAll("(?i)\\b[A-Z]{1,2}\\d[A-Z\\d]?\\s*\\d[A-Z]{2}\\b", "[postcode]")
         .replaceAll("(?i)\\b[A-Z]{2}\\d{2}\\s?[A-Z]{3}\\b", "[plate]")
         .replaceAll("\\d{5,}", "[number]")
         .replaceAll("[\"\\\\\\p{Cntrl}]", " ");
    return s.length() > 400 ? s.substring(0, 400) : s;
  }

  static synchronized boolean send(Context c, String where, String msg) {
    try {
      if (BuildConfig.FB_API_KEY.isEmpty()) return false;
      SharedPreferences sp = c.getSharedPreferences("tip", 0);
      String day = new java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.UK).format(new java.util.Date());
      int n = day.equals(sp.getString("errDay", "")) ? sp.getInt("errN", 0) : 0;
      if (n >= 10) return true;
      sp.edit().putString("errDay", day).putInt("errN", n + 1).apply();
      byte[] b = new byte[16]; new java.security.SecureRandom().nextBytes(b);
      StringBuilder id = new StringBuilder(); for (byte x : b) id.append(String.format("%02x", x));
      String app = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
      String model = (android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL).replaceAll("[^A-Za-z0-9 ._()-]", "").trim();
      if (model.length() > 50) model = model.substring(0, 50);
      String os = String.valueOf(android.os.Build.VERSION.RELEASE).replaceAll("[^0-9.]", "");
      String w = clean(where); if (w.length() > 40) w = w.substring(0, 40);
      String doc = "projects/" + BuildConfig.FB_PROJECT + "/databases/(default)/documents/errors/" + id;
      String body = "{\"writes\":[{\"update\":{\"name\":\"" + doc + "\",\"fields\":{\"app\":{\"stringValue\":\"" + app + "\"},\"ui\":{\"integerValue\":\"" + Live.current(c) + "\"},"
        + "\"model\":{\"stringValue\":\"" + model + "\"},\"android\":{\"stringValue\":\"" + os + "\"},\"where\":{\"stringValue\":\"" + w + "\"},\"msg\":{\"stringValue\":\"" + clean(msg) + "\"}}},"
        + "\"currentDocument\":{\"exists\":false},\"updateTransforms\":[{\"fieldPath\":\"seen\",\"setToServerValue\":\"REQUEST_TIME\"}]}]}";
      java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL("https://firestore.googleapis.com/v1/projects/" + BuildConfig.FB_PROJECT + "/databases/(default)/documents:commit?key=" + BuildConfig.FB_API_KEY).openConnection();
      h.setRequestMethod("POST"); h.setDoOutput(true); h.setConnectTimeout(15000); h.setReadTimeout(15000);
      h.setRequestProperty("Content-Type", "application/json");
      h.setRequestProperty("X-Android-Package", c.getPackageName());
      h.setRequestProperty("X-Android-Cert", CheckIn.certSha1(c));
      try (java.io.OutputStream o = h.getOutputStream()) { o.write(body.getBytes("UTF-8")); }
      return h.getResponseCode() == 200;
    } catch (Exception e) { return false; }
  }
}
