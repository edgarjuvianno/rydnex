package id.moto.link;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.provider.Settings;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/// Persistence for Smartwatch Turn Alerts (Wear OS, Huawei Health, Zepp, Mi Fitness, Garmin).
final class WatchTurnPrefs
{
  private static final String PREFS = "watch_turns";
  private static final String KEY_ENABLED = "enabled";
  private static final String KEY_PRESET = "preset";
  private static final String KEY_PLAIN_TEXT = "plain_text";
  private static final String KEY_ARROW_MODE = "arrow_mode";

  static final String PRESET_250_50 = "250_50";
  static final String PRESET_400_70 = "400_70";
  static final String PRESET_70_ONLY = "70_only";

  static final String ARROW_ICON_ONLY = "icon";
  static final String ARROW_EMOJI = "emoji";
  static final String ARROW_TEXT = "text";

  private WatchTurnPrefs() {}

  private static SharedPreferences prefs(@NonNull Context ctx)
  {
    return ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
  }

  static boolean isEnabled(@NonNull Context ctx)
  {
    return prefs(ctx).getBoolean(KEY_ENABLED, false);
  }

  static void setEnabled(@NonNull Context ctx, boolean enabled)
  {
    prefs(ctx).edit().putBoolean(KEY_ENABLED, enabled).apply();
  }

  static boolean isActive(@NonNull Context ctx)
  {
    return isEnabled(ctx) && Features.canPost(ctx);
  }

  @NonNull
  static String preset(@NonNull Context ctx)
  {
    String p = prefs(ctx).getString(KEY_PRESET, PRESET_250_50);
    if (PRESET_400_70.equals(p) || PRESET_70_ONLY.equals(p))
      return p;
    return PRESET_250_50;
  }

  static void setPreset(@NonNull Context ctx, @NonNull String preset)
  {
    String val = PRESET_400_70.equals(preset) || PRESET_70_ONLY.equals(preset) ? preset : PRESET_250_50;
    prefs(ctx).edit().putString(KEY_PRESET, val).apply();
  }

  @NonNull
  static String arrowMode(@NonNull Context ctx)
  {
    SharedPreferences p = prefs(ctx);
    String saved = p.getString(KEY_ARROW_MODE, null);
    if (ARROW_ICON_ONLY.equals(saved) || ARROW_EMOJI.equals(saved) || ARROW_TEXT.equals(saved))
      return saved;
    if (p.contains(KEY_PLAIN_TEXT) && p.getBoolean(KEY_PLAIN_TEXT, false))
      return ARROW_TEXT;
    return detectDefaultArrowMode(ctx);
  }

  static void setArrowMode(@NonNull Context ctx, @NonNull String mode)
  {
    String val = ARROW_ICON_ONLY.equals(mode) || ARROW_TEXT.equals(mode) ? mode : ARROW_EMOJI;
    prefs(ctx).edit().putString(KEY_ARROW_MODE, val).apply();
  }

  @NonNull
  private static String detectDefaultArrowMode(@NonNull Context ctx)
  {
    String listeners = null;
    try
    {
      listeners = Settings.Secure.getString(ctx.getContentResolver(), "enabled_notification_listeners");
    }
    catch (Exception ignored)
    {
    }
    PackageManager pm = ctx.getPackageManager();
    if (hasAnyWatchApp(pm, listeners,
                       "com.huawei.health",
                       "com.huami.watch.hmwatchmanager",
                       "com.xiaomi.wearable",
                       "com.garmin.android.apps.connectmobile"))
      return ARROW_EMOJI;
    if (hasAnyWatchApp(pm, listeners,
                       "com.google.android.apps.wear.companion",
                       "com.google.android.wearable.app"))
      return ARROW_ICON_ONLY;
    return ARROW_EMOJI;
  }

  private static boolean hasAnyWatchApp(@Nullable PackageManager pm, @Nullable String listeners,
                                        @NonNull String... pkgs)
  {
    for (String pkg : pkgs)
    {
      if (listeners != null && listeners.contains(pkg))
        return true;
      if (pm != null)
      {
        try
        {
          pm.getPackageInfo(pkg, 0);
          return true;
        }
        catch (Exception ignored)
        {
        }
      }
    }
    return false;
  }

  static int headsUpMeters(@NonNull String preset)
  {
    if (PRESET_400_70.equals(preset))
      return 400;
    if (PRESET_70_ONLY.equals(preset))
      return 0;
    return 250;
  }

  static int actionMeters(@NonNull String preset)
  {
    if (PRESET_400_70.equals(preset) || PRESET_70_ONLY.equals(preset))
      return 70;
    return 50;
  }
}
