package id.moto.nav.moto;

import android.Manifest;
import android.app.role.RoleManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.Environment;
import androidx.annotation.NonNull;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import java.util.ArrayList;
import id.moto.nav.BuildConfig;
import java.util.List;

public final class MotoSetup
{
  public enum Item
  {
    HOME(MotoI18n.t("Home screen"), MotoI18n.t("Opens RYDNEX on wake"), false),
    LOCATION(MotoI18n.t("Location"), MotoI18n.t("Map, speed, navigation"), true),
    VOICE(MotoI18n.t("Guidance voice"), MotoI18n.t("63 MB · works offline"), true),
    NOTIFICATIONS(MotoI18n.t("Notifications"), MotoI18n.t("Map download progress"), false);

    public final String title;
    public final String description;
    public final boolean required;

    Item(@NonNull String title, @NonNull String description, boolean required)
    {
      this.title = title;
      this.description = description;
      this.required = required;
    }
  }

  /// Optional features: off until the rider turns them on, and each asks for its permissions only then.
  public enum Feature
  {
    VOICE_COMMANDS(MotoI18n.t("Voice commands"), MotoI18n.t("Microphone"), "microphone", "voice_commands",
                   MotoI18n.t("Say \"navigate to …\", \"next song\" or \"find a gas station\" after tapping the mic button."),
                   new String[] {MotoI18n.t("✓ Microphone: Android asks to let RYDNEX record audio"),
                                 MotoI18n.t("✓ Speech model: pick one under Voice, it works offline"),
                                 MotoI18n.t("✕ Audio stays on this head unit. Turn off any time.")}),
    MUSIC(MotoI18n.t("Music controls"), MotoI18n.t("Notification access"), "notification access", "music_controls",
          MotoI18n.t("Shows the song playing on the home screen and lets you pause or skip tracks."),
          new String[] {MotoI18n.t("✓ Notification access: Android will open its settings page"),
                        MotoI18n.t("✓ Reads only the song that is playing"),
                        MotoI18n.t("✕ Nothing leaves this head unit. Turn off any time.")}),
    PHONE_LINK(MotoI18n.t("Phone link"), MotoI18n.t("Nearby devices"), "nearby devices", "phone_link",
               MotoI18n.t("Connects RYDNEX LINK on your phone for notifications, calls and weather."),
               new String[] {MotoI18n.t("✓ Nearby devices: Android asks to let RYDNEX find your phone"),
                             MotoI18n.t("✓ Only the phone you pair connects"),
                             MotoI18n.t("✕ No internet needed, nothing is uploaded. Turn off any time.")}),
    INTERCOM(MotoI18n.t("Intercom button"), MotoI18n.t("Redial starts voice"), "call access", "intercom_redial",
             MotoI18n.t("Press redial on your intercom to start a voice command instead of calling."),
             new String[] {MotoI18n.t("✓ Android asks to let RYDNEX handle outgoing calls"),
                           MotoI18n.t("✓ Call history: removes the fake redial call it catches"),
                           MotoI18n.t("✕ Never uploads or shares your calls. Turn off any time.")}),
    PERSISTENT_DATA(MotoI18n.t("Persistent Data"), MotoI18n.t("All file access"), "all file access", "persistent_data",
             MotoI18n.t("Prevent auto-removal of your downloaded maps, trips, bookmarks, etc."),
             new String[] {MotoI18n.t("✓ All file access: Android asks to let RYDNEX access all files"),
                           MotoI18n.t("✕ Nothing leaves this head unit. Turn off any time.")});

    public final String title;
    /// What it needs, shown under the title while off.
    public final String needs;
    /// The permission in a sentence: "microphone was removed".
    public final String permission;
    final String key;
    public final String explain;
    public final String[] lines;

    Feature(@NonNull String title, @NonNull String needs, @NonNull String permission, @NonNull String key,
            @NonNull String explain, @NonNull String[] lines)
    {
      this.title = title;
      this.needs = needs;
      this.permission = permission;
      this.key = key;
      this.explain = explain;
      this.lines = lines;
    }
  }

  private static final String PREFS = "moto";

  private MotoSetup() {}

  /// The rider's choice. Installs from before the switches keep what they had already allowed.
  public static boolean wanted(@NonNull Context c, @NonNull Feature f)
  {
    if (BuildConfig.MOTO_CAR && f == Feature.INTERCOM)
      return false;
    SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    if (!p.contains(f.key))
      return granted(c, f);
    return p.getBoolean(f.key, false);
  }

  public static void setWanted(@NonNull Context c, @NonNull Feature f, boolean on)
  {
    c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(f.key, on).apply();
  }

  public static boolean isOn(@NonNull Context c, @NonNull Feature f)
  {
    if (BuildConfig.MOTO_CAR && f == Feature.INTERCOM)
      return false;
    return wanted(c, f) && granted(c, f);
  }

  /// Features offered in Settings; the car build has no call redirection, so no intercom button.
  @NonNull
  public static List<Feature> availableFeatures()
  {
    List<Feature> out = new ArrayList<>();
    for (Feature f : Feature.values())
      if (!(BuildConfig.MOTO_CAR && f == Feature.INTERCOM) && f != Feature.PERSISTENT_DATA)
        out.add(f);
    return out;
  }

  /// Turned on, but its permission was taken away in Android settings.
  public static boolean wasRemoved(@NonNull Context c, @NonNull Feature f)
  {
    if (BuildConfig.MOTO_CAR && f == Feature.INTERCOM)
      return false;
    return wanted(c, f) && !granted(c, f);
  }

  public static boolean granted(@NonNull Context c, @NonNull Feature f)
  {
    if (BuildConfig.MOTO_CAR && f == Feature.INTERCOM)
      return false;
    switch (f)
    {
    case VOICE_COMMANDS: return granted(c, Manifest.permission.RECORD_AUDIO);
    case MUSIC: return NotificationManagerCompat.getEnabledListenerPackages(c).contains(c.getPackageName());
    case PHONE_LINK: return granted(c, nearbyPermissions());
    case INTERCOM: return Build.VERSION.SDK_INT >= 29 && granted(c, callLogPermissions())
        && holdsRole(c, RoleManager.ROLE_CALL_REDIRECTION);
    case PERSISTENT_DATA: return Build.VERSION.SDK_INT < Build.VERSION_CODES.R
      || Environment.isExternalStorageManager();
    }
    return false;
  }

  @NonNull
  public static String[] permissionsFor(@NonNull Feature f)
  {
    switch (f)
    {
    case VOICE_COMMANDS: return new String[] {Manifest.permission.RECORD_AUDIO};
    // Scan is optional (it only brings Android's pairing prompt to the front), so it isn't checked by granted().
    case PHONE_LINK:
      return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        ? new String[] {Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE,
                        Manifest.permission.BLUETOOTH_SCAN}
        : new String[0];
    case INTERCOM: return callLogPermissions();
    default: return new String[0];
    }
  }

  @NonNull
  public static List<Item> items(@NonNull Context c)
  {
    List<Item> out = new ArrayList<>();
    for (Item i : Item.values())
    {
      if (i == Item.NOTIFICATIONS && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU)
        continue;
      out.add(i);
    }
    return out;
  }

  public static boolean isDone(@NonNull Context c, @NonNull Item item)
  {
    switch (item)
    {
    case HOME: return isDefaultHome(c);
    case LOCATION: return granted(c, Manifest.permission.ACCESS_FINE_LOCATION);
    case NOTIFICATIONS:
      return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || granted(c, Manifest.permission.POST_NOTIFICATIONS);
    case VOICE: return MotoVoices.selected(c) != null;
    }
    return true;
  }

  public static int missingRequired(@NonNull Context c)
  {
    int n = 0;
    for (Item i : items(c))
      if (i.required && !isDone(c, i))
        n++;
    return n;
  }

  @NonNull
  public static String[] permissionsFor(@NonNull Item item)
  {
    switch (item)
    {
    case LOCATION:
      return new String[] {Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION};
    case NOTIFICATIONS:
      return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        ? new String[] {Manifest.permission.POST_NOTIFICATIONS}
        : new String[0];
    default: return new String[0];
    }
  }

  @NonNull
  static String[] nearbyPermissions()
  {
    return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
      ? new String[] {Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE}
      : new String[0];
  }

  @NonNull
  static String[] callLogPermissions()
  {
    return new String[] {Manifest.permission.READ_CALL_LOG, Manifest.permission.WRITE_CALL_LOG};
  }

  public static boolean granted(@NonNull Context c, @NonNull String... permissions)
  {
    for (String p : permissions)
      if (ContextCompat.checkSelfPermission(c, p) != PackageManager.PERMISSION_GRANTED)
        return false;
    return true;
  }

  public static boolean holdsRole(@NonNull Context c, @NonNull String role)
  {
    return Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && Api29Role.holds(c, role);
  }

  @androidx.annotation.RequiresApi(29)
  private static final class Api29Role
  {
    static boolean holds(@NonNull Context c, @NonNull String role)
    {
      RoleManager rm = c.getSystemService(RoleManager.class);
      return rm != null && rm.isRoleAvailable(role) && rm.isRoleHeld(role);
    }
  }

  public static boolean isDefaultHome(@NonNull Context c)
  {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && holdsRole(c, RoleManager.ROLE_HOME))
      return true;
    Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
    ResolveInfo ri = c.getPackageManager().resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
    return ri != null && ri.activityInfo != null && c.getPackageName().equals(ri.activityInfo.packageName);
  }
}
