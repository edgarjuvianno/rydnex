package id.moto.nav.moto;

import android.content.Context;
import android.content.SharedPreferences;
import android.location.Location;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import id.moto.nav.MotoMainActivity;
import id.moto.nav.engine.util.SolarCalculator;

/// Day/night switch bridge: MotoBar decides, MotoMainActivity applies it to the map style.
public final class MotoThemeSwitcher
{
  public static final MotoThemeSwitcher INSTANCE = new MotoThemeSwitcher();

  private static final String PREFS = "moto";
  private static final String KEY_FORCED_THEME = "forced_theme";
  private static final String KEY_LAST_GOOD_LAT = "last_good_lat";
  private static final String KEY_LAST_GOOD_LON = "last_good_lon";
  private static final double FALLBACK_LAT = -6.9175;
  private static final double FALLBACK_LON = 107.6191;

  private static volatile boolean sDark = true;
  private static volatile boolean sInitialized;

  private MotoThemeSwitcher() {}

  public static boolean isDark()
  {
    return sDark;
  }

  /// Static so both MotoThemeSwitcher.setMotoDark(...) and the legacy
  /// MotoThemeSwitcher.INSTANCE.setMotoDark(...) call sites keep working.
  public static void setMotoDark(boolean dark)
  {
    sDark = dark;
    sInitialized = true;
  }

  /// One-time lazy init from the persisted forced theme, instead of the static dark
  /// default above: light -> false, dark -> true, auto -> solar at the resolved location.
  public static void ensureInit(@Nullable Context context)
  {
    if (sInitialized || context == null)
      return;
    synchronized (MotoThemeSwitcher.class)
    {
      if (sInitialized)
        return;
      String forced = prefs(context).getString(KEY_FORCED_THEME, "auto");
      if ("light".equals(forced))
        sDark = false;
      else if ("dark".equals(forced))
        sDark = true;
      else
      {
        double[] latLon = resolveThemeLocation(context);
        sDark = !SolarCalculator.isDayTime(latLon[0], latLon[1], System.currentTimeMillis() / 1000L);
      }
      sInitialized = true;
    }
  }

  /// Single location arbiter for every solar decision. Never returns null:
  /// live MotoGpsLocation fix > persisted last-good fix > Bandung fallback.
  @NonNull
  public static double[] resolveThemeLocation(@Nullable Context context)
  {
    if (context != null)
    {
      Location live = MotoGpsLocation.get(context);
      if (live != null && isValidLatLon(live.getLatitude(), live.getLongitude()))
      {
        rememberGoodLocation(context, live.getLatitude(), live.getLongitude());
        return new double[] {live.getLatitude(), live.getLongitude()};
      }
      double[] persisted = readLastGood(context);
      if (persisted != null)
        return persisted;
    }
    return new double[] {FALLBACK_LAT, FALLBACK_LON};
  }

  /// Persists a validated fix as the last-good location for resolveThemeLocation().
  public static void rememberGoodLocation(@Nullable Context context, double lat, double lon)
  {
    if (context == null || !isValidLatLon(lat, lon))
      return;
    // Stored as strings so the double precision survives SharedPreferences (no getDouble there).
    prefs(context).edit()
        .putString(KEY_LAST_GOOD_LAT, Double.toString(lat))
        .putString(KEY_LAST_GOOD_LON, Double.toString(lon))
        .apply();
  }

  static boolean isValidLatLon(double lat, double lon)
  {
    return Double.isFinite(lat) && Double.isFinite(lon)
        && lat >= -90.0 && lat <= 90.0 && lon >= -180.0 && lon <= 180.0
        && !(lat == 0.0 && lon == 0.0);
  }

  @Nullable
  private static double[] readLastGood(@NonNull Context context)
  {
    SharedPreferences shared = prefs(context);
    if (!shared.contains(KEY_LAST_GOOD_LAT) || !shared.contains(KEY_LAST_GOOD_LON))
      return null;
    try
    {
      double lat = Double.parseDouble(shared.getString(KEY_LAST_GOOD_LAT, ""));
      double lon = Double.parseDouble(shared.getString(KEY_LAST_GOOD_LON, ""));
      return isValidLatLon(lat, lon) ? new double[] {lat, lon} : null;
    }
    catch (Exception ignored)
    {
      // A float-written value from another build: fall back to the float reading.
      try
      {
        double lat = shared.getFloat(KEY_LAST_GOOD_LAT, 0f);
        double lon = shared.getFloat(KEY_LAST_GOOD_LON, 0f);
        return isValidLatLon(lat, lon) ? new double[] {lat, lon} : null;
      }
      catch (Exception ignoredAgain)
      {
        return null;
      }
    }
  }

  private static SharedPreferences prefs(@NonNull Context context)
  {
    Context app = context.getApplicationContext();
    return (app != null ? app : context).getSharedPreferences(PREFS, Context.MODE_PRIVATE);
  }
}
