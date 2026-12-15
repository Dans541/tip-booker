package uk.tipbooker.app;

import android.app.Application;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.FirebaseMessaging;

// Starts Firebase push (settings come from the build, not this repo) and joins the "all" channel
// that update and news pushes are sent to. Nothing personal is sent; Firebase only knows an anonymous device token.
public class TipApp extends Application {
  @Override public void onCreate() {
    super.onCreate();
    Errors.install(this);
    if (BuildConfig.FB_APP_ID.isEmpty()) return;
    try {
      if (FirebaseApp.getApps(this).isEmpty()) FirebaseApp.initializeApp(this, new FirebaseOptions.Builder()
        .setApplicationId(BuildConfig.FB_APP_ID).setApiKey(BuildConfig.FB_API_KEY)
        .setProjectId(BuildConfig.FB_PROJECT).setGcmSenderId(BuildConfig.FB_SENDER).build());
      FirebaseMessaging.getInstance().subscribeToTopic("all");
    } catch (Exception e) { }
  }
}
