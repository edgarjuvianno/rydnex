package id.moto.nav.moto;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;

/// Process start: plugs the user-chosen data folders into the engine before anything reads the maps directory.
public final class MotoApp extends Application
{
  @Override
  public void onCreate()
  {
    super.onCreate();
    MotoI18n.init(this);
    MotoDataFolders.install(this);
    registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
      @Override public void onActivityCreated(Activity a, Bundle b) {}
      @Override public void onActivityStarted(Activity a) {}
      @Override public void onActivityPaused(Activity a) {}
      @Override public void onActivityStopped(Activity a) {}
      @Override public void onActivitySaveInstanceState(Activity a, Bundle b) {}
      @Override public void onActivityDestroyed(Activity a) {}

      @Override
      public void onActivityResumed(Activity a)
      {
        // A card put in or taken out while the app was away switches maps/voices between SD and internal.
        MotoDataFolders.syncRuntimeDirs(a);
      }
    });
  }
}
