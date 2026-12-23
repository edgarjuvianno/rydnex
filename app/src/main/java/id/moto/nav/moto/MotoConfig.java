package id.moto.nav.moto;

import android.content.Context;
import android.content.SharedPreferences;

/// Tiny replacement for the Organic Maps Config facade (SharedPreferences "moto").
public final class MotoConfig
{
  private static Context sContext;

  private MotoConfig() {}

  public static void init(Context c)
  {
    sContext = c.getApplicationContext();
  }

  private static SharedPreferences prefs()
  {
    return sContext.getSharedPreferences("moto", Context.MODE_PRIVATE);
  }

  static boolean isKeepScreenOnEnabled()
  {
    return sContext != null && prefs().getBoolean("keep_screen_on", false);
  }

  static void setLocationRequested()
  {
    if (sContext != null)
      prefs().edit().putBoolean("location_requested", true).apply();
  }

  static final class TTS
  {
    private TTS() {}

    static void setLanguage(String code)
    {
      if (sContext != null)
        prefs().edit().putString("tts_language", code).apply();
    }

    static void setEnabled(boolean on)
    {
      if (sContext != null)
        prefs().edit().putBoolean("tts_enabled", on).apply();
    }

    static boolean getAnnounceStreets()
    {
      return sContext == null || prefs().getBoolean("tts_announce_streets", true);
    }

    static void setAnnounceStreets(boolean on)
    {
      if (sContext != null)
        prefs().edit().putBoolean("tts_announce_streets", on).apply();
    }
  }
}
