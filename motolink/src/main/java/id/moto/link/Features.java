package id.moto.link;

import android.Manifest;
import android.app.NotificationManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;

/// Everything beyond the link itself is opt-in. A feature is on when the rider wants it and Android still allows
/// what it needs; without a stored choice it counts as wanted when already allowed, so upgrades keep working.
enum Features
{
  FORWARD("Forward notifications & calls", "Needs notification access", "notification access",
          "Shows messages and incoming calls from apps you pick on RYDNEX.",
          new String[] {"✓Notification access: Android will open its settings page",
                        "✓Only apps you switch on are sent, and only to your RYDNEX",
                        "✕Nothing leaves the phone except to your head unit"}),
  WEATHER("Weather on RYDNEX", "Approximate location", "location",
          "Shows the forecast and rain alerts for where you are on RYDNEX.",
          new String[] {"✓Approximate location: Android asks once",
                        "✓The forecast is fetched for your rough area, not your exact spot",
                        "✕Your location is never stored or sent to RYDNEX"}),
  STATUS("Link status", "Notification while connected", "notifications",
         "Keeps a quiet notification while RYDNEX is connected, so you see the link at a glance.",
         new String[] {"✓Notifications: Android asks once", "✕No sound and no pop-ups"}),
  FIND("Find phone", "Full-screen alarm over lock screen", "full-screen alarm",
       "Lets RYDNEX ring this phone at full volume, even on silent, until you find it.",
       new String[] {"✓Notifications: Android asks once", "✓Full-screen alarm: shows over the lock screen",
                     "✕Only your paired RYDNEX can ring it"}),
  BIKE("Remember where I parked", "No permission needed", "",
       "Keeps the spot where RYDNEX last saw your bike, so you can walk back to it.",
       new String[] {"✓Only the last parking spot is kept, on this phone",
                     "✓A note and photo are optional and stay here",
                     "✕Nothing is sent anywhere"});

  private static final String PREFS = "features";

  final String title;
  final String needs;
  final String permission;
  final String explain;
  final String[] lines;

  Features(String title, String needs, String permission, String explain, String[] lines)
  {
    this.title = title;
    this.needs = needs;
    this.permission = permission;
    this.explain = explain;
    this.lines = lines;
  }

  private static SharedPreferences prefs(Context c)
  {
    return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
  }

  static boolean granted(Context c, Features f)
  {
    switch (f)
    {
    case FORWARD: return NotifListener.isEnabled(c);
    case WEATHER: return WeatherUpdater.hasPermission(c);
    case STATUS: return canPost(c);
    case BIKE: return true;
    default:
      return canPost(c)
   && (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE
       || c.getSystemService(NotificationManager.class).canUseFullScreenIntent());
    }
  }

  static boolean canPost(Context c)
  {
    return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
 || c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
  }

  static boolean wanted(Context c, Features f)
  {
    SharedPreferences p = prefs(c);
    if (p.contains(f.name()))
      return p.getBoolean(f.name(), false);
    // The old "Send notifications" switch, if it was turned off.
    return granted(c, f) && (f != FORWARD || new NotifPrefs(c).enabled());
  }

  static void setWanted(Context c, Features f, boolean on)
  {
    prefs(c).edit().putBoolean(f.name(), on).apply();
  }

  static boolean isOn(Context c, Features f)
  {
    return wanted(c, f) && granted(c, f);
  }

  /// Turned on by the rider, then Android took what it needs away.
  static boolean wasRemoved(Context c, Features f)
  {
    return prefs(c).getBoolean(f.name(), false) && !granted(c, f);
  }
}
