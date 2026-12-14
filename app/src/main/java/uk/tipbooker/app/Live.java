package uk.tipbooker.app;

import android.content.Context;
import java.io.File;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;

// Live screens: the app's screens (index.html) and form filler (auto.js) can be updated without installing
// a new APK. New versions are downloaded from the public repo's live/ folder and used only if they carry a
// valid signature from the Tip Booker signing key, whose private half never leaves the publisher's computer.
// If a live version fails to start twice in a row, it's thrown away and the built-in screens are used.
public class Live {
  static final String BASE = "https://raw.githubusercontent.com/Dans541/tip-booker/main/live/";
  static final String PUB = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE0nes5m5sYQT5Ye4gTV67bIvFgCo9gg474rMc0tj7Mh/E2gAoQ5ubuoOZWsc2VYRBV+tl3MAoG8bIsk2FGytZhw==";

  static File dir(Context c) { return new File(c.getFilesDir(), "live"); }

  static int builtIn(Context c) {
    try (java.io.InputStream in = c.getAssets().open("ui.json")) { return new org.json.JSONObject(new String(in.readAllBytes(), "UTF-8")).getInt("version"); }
    catch (Exception e) { return 0; }
  }
  static int liveVersion(Context c) {
    try { return new org.json.JSONObject(read(new File(dir(c), "manifest.json"))).getInt("version"); } catch (Exception e) { return 0; }
  }
  // version of the screens in use
  static int current(Context c) { return active(c) ? liveVersion(c) : builtIn(c); }
  static boolean active(Context c) { return liveVersion(c) > builtIn(c) && new File(dir(c), "index.html").exists() && new File(dir(c), "auto.js").exists(); }

  static String file(Context c, String name) {
    try { if (active(c)) return read(new File(dir(c), name)); } catch (Exception e) { }
    try (java.io.InputStream in = c.getAssets().open(name)) { return new String(in.readAllBytes(), "UTF-8"); } catch (Exception e) { return ""; }
  }
  static void discard(Context c) { File d = dir(c); File[] fs = d.listFiles(); if (fs != null) for (File f : fs) f.delete(); d.delete(); }

  // Downloads and verifies a newer live version, if there is one. Returns true if one was installed.
  static synchronized boolean fetch(Context c) {
    try {
      org.json.JSONObject m = new org.json.JSONObject(get(BASE + "manifest.json"));
      int v = m.getInt("version"), minApp = m.optInt("minApp", 0);
      int mine = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionCode;
      if (v <= current(c) || minApp > mine) return false;
      String html = get(BASE + "index.html"), auto = get(BASE + "auto.js");
      String hi = sha(html), ha = sha(auto);
      if (!hi.equals(m.getString("index")) || !ha.equals(m.getString("auto"))) return false;
      Signature s = Signature.getInstance("SHA256withECDSA");
      s.initVerify(pub());
      s.update(("tipbooker-ui|" + v + "|" + minApp + "|" + hi + "|" + ha).getBytes("UTF-8"));
      if (!s.verify(android.util.Base64.decode(m.getString("sig"), android.util.Base64.DEFAULT))) return false;
      File tmp = new File(c.getFilesDir(), "live.tmp"); discardDir(tmp); tmp.mkdirs();
      write(new File(tmp, "index.html"), html); write(new File(tmp, "auto.js"), auto); write(new File(tmp, "manifest.json"), m.toString());
      discard(c);
      if (!tmp.renameTo(dir(c))) return false;
      c.getSharedPreferences("tip", 0).edit().putInt("uiFails", 0).apply();
      return true;
    } catch (Exception e) { return false; }
  }

  static PublicKey pub() throws Exception { return KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(android.util.Base64.decode(PUB, android.util.Base64.DEFAULT))); }
  static String get(String url) throws Exception {
    java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL(url + "?t=" + System.currentTimeMillis()).openConnection();
    h.setUseCaches(false); h.setRequestProperty("User-Agent", "TipBooker"); h.setConnectTimeout(15000); h.setReadTimeout(30000);
    if (h.getResponseCode() != 200) throw new Exception("HTTP " + h.getResponseCode());
    try (java.io.InputStream in = h.getInputStream()) { return new String(in.readAllBytes(), "UTF-8"); }
  }
  static String sha(String s) throws Exception {
    byte[] d = MessageDigest.getInstance("SHA-256").digest(s.getBytes("UTF-8")); StringBuilder b = new StringBuilder();
    for (byte x : d) b.append(String.format("%02x", x)); return b.toString();
  }
  static String read(File f) throws Exception { return new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8"); }
  static void write(File f, String s) throws Exception { java.nio.file.Files.write(f.toPath(), s.getBytes("UTF-8")); }
  static void discardDir(File d) { File[] fs = d.listFiles(); if (fs != null) for (File f : fs) f.delete(); d.delete(); }
}
