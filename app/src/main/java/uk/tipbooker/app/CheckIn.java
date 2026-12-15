package uk.tipbooker.app;

import android.content.Context;
import android.content.SharedPreferences;

// Anonymous daily check-in, so the publisher can see how many phones use the app and which versions they run.
// Sends only: a random id made on this phone (not linked to the person or device), the app version, the
// screens version, the time, the phone model and Android version, and yes/no for "made a booking in the last
// 30 days". No name, email, vehicle, address, booking details or location.
public class CheckIn {
  static void maybe(Context c) {
    Errors.flush(c);
    try {
      SharedPreferences sp = c.getSharedPreferences("tip", 0);
      String ver = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName + "/" + Live.current(c);
      if (ver.equals(sp.getString("checkInVer", "")) && System.currentTimeMillis() - sp.getLong("checkInAt", 0) < 20 * 3600_000L) return;
      String id = sp.getString("installId", null);
      if (id == null) {
        byte[] b = new byte[16]; new java.security.SecureRandom().nextBytes(b);
        StringBuilder s = new StringBuilder(); for (byte x : b) s.append(String.format("%02x", x));
        id = s.toString(); sp.edit().putString("installId", id).apply();
      }
      String app = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
      String doc = "projects/" + BuildConfig.FB_PROJECT + "/databases/(default)/documents/installs/" + id;
      String model = (android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL).replaceAll("[^A-Za-z0-9 ._()-]", "").trim();
      if (model.length() > 50) model = model.substring(0, 50);
      String os = String.valueOf(android.os.Build.VERSION.RELEASE).replaceAll("[^0-9.]", "");
      boolean active = System.currentTimeMillis() - sp.getLong("lastBooked", 0) < 30L * 86400_000L;
      String body = "{\"writes\":[{\"update\":{\"name\":\"" + doc + "\",\"fields\":{\"app\":{\"stringValue\":\"" + app + "\"},\"ui\":{\"integerValue\":\"" + Live.current(c) + "\"},"
        + "\"model\":{\"stringValue\":\"" + model + "\"},\"android\":{\"stringValue\":\"" + os + "\"},\"active\":{\"booleanValue\":" + active + "}}},"
        + "\"updateTransforms\":[{\"fieldPath\":\"seen\",\"setToServerValue\":\"REQUEST_TIME\"}]}]}";
      java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL("https://firestore.googleapis.com/v1/projects/" + BuildConfig.FB_PROJECT + "/databases/(default)/documents:commit?key=" + BuildConfig.FB_API_KEY).openConnection();
      h.setRequestMethod("POST"); h.setDoOutput(true); h.setConnectTimeout(15000); h.setReadTimeout(15000);
      h.setRequestProperty("Content-Type", "application/json");
      h.setRequestProperty("X-Android-Package", c.getPackageName());
      h.setRequestProperty("X-Android-Cert", certSha1(c));
      try (java.io.OutputStream o = h.getOutputStream()) { o.write(body.getBytes("UTF-8")); }
      if (h.getResponseCode() == 200) sp.edit().putLong("checkInAt", System.currentTimeMillis()).putString("checkInVer", ver).apply();
    } catch (Exception e) { }
  }

  static String certSha1(Context c) throws Exception {
    android.content.pm.Signature[] sigs;
    if (android.os.Build.VERSION.SDK_INT >= 28) sigs = c.getPackageManager().getPackageInfo(c.getPackageName(), android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES).signingInfo.getApkContentsSigners();
    else sigs = c.getPackageManager().getPackageInfo(c.getPackageName(), android.content.pm.PackageManager.GET_SIGNATURES).signatures;
    byte[] d = java.security.MessageDigest.getInstance("SHA-1").digest(sigs[0].toByteArray());
    StringBuilder s = new StringBuilder(); for (byte x : d) s.append(String.format("%02X", x)); return s.toString();
  }
}
