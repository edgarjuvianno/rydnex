package id.moto.nav.moto;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import java.util.concurrent.CopyOnWriteArrayList;

/// FOSS GPS location (replaces Organic Maps LocationHelper): plain LocationManager,
/// last-known fix plus live fix listeners. Zero Google Play Services.
public final class MotoGpsLocation implements LocationListener
{
  public interface Listener
  {
    void onLocation(@NonNull Location location);
  }

  private static volatile Location sLast;
  private static volatile boolean sActive;
  private static volatile boolean sSimActive;
  private static volatile long sLastGpsFixElapsedMs;
  private static MotoGpsLocation sInstance;
  @Nullable private static Context sAppContext;
  private static final Handler MAIN = new Handler(Looper.getMainLooper());
  private static final CopyOnWriteArrayList<Listener> LISTENERS = new CopyOnWriteArrayList<>();

  private MotoGpsLocation() {}

  public static void addListener(@NonNull Listener listener)
  {
    LISTENERS.addIfAbsent(listener);
    if (sAppContext != null && !sActive)
      resumeInForeground(sAppContext);
  }

  public static void removeListener(@NonNull Listener listener)
  {
    LISTENERS.remove(listener);
    if (LISTENERS.isEmpty() && sAppContext != null)
      stop(sAppContext);
  }

  public static void updateLast(@NonNull Location location)
  {
    sLast = location;
    if (Looper.myLooper() == Looper.getMainLooper())
    {
      for (Listener l : LISTENERS)
        l.onLocation(location);
    }
    else
    {
      MAIN.post(() -> {
        for (Listener l : LISTENERS)
          l.onLocation(location);
      });
    }
  }

  @Nullable
  public static Location get(@NonNull Context context)
  {
    sAppContext = context.getApplicationContext();
    Location last = sLast;
    if (last != null)
      return last;
    LocationManager lm = manager(context);
    if (lm == null)
      return null;
    last = newest(context, lm, LocationManager.GPS_PROVIDER);
    if (last == null)
      last = newest(context, lm, LocationManager.NETWORK_PROVIDER);
    if (last == null)
      last = newest(context, lm, LocationManager.PASSIVE_PROVIDER);
    sLast = last;
    return last;
  }

  public static boolean isActive(@NonNull Context context)
  {
    return sActive || get(context) != null;
  }

  public static boolean servicesOn(@NonNull Context context)
  {
    LocationManager lm = manager(context);
    return lm != null && lm.isProviderEnabled(LocationManager.GPS_PROVIDER);
  }

  public static void resumeInForeground(@NonNull Context context)
  {
    sAppContext = context.getApplicationContext();
    LocationManager lm = manager(context);
    if (lm == null || sActive)
      return;
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
        != PackageManager.PERMISSION_GRANTED
        && ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION)
        != PackageManager.PERMISSION_GRANTED)
      return;
    if (sInstance == null)
      sInstance = new MotoGpsLocation();
    try
    {
      lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 1.0f, sInstance, Looper.getMainLooper());
      lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 2000L, 5.0f, sInstance, Looper.getMainLooper());
      sActive = true;
    }
    catch (Exception ignored)
    {
    }
  }

  public static void stop(@NonNull Context context)
  {
    LocationManager lm = manager(context);
    if (lm != null && sInstance != null && sActive)
    {
      try
      {
        lm.removeUpdates(sInstance);
      }
      catch (Exception ignored)
      {
      }
    }
    sActive = false;
  }

  @Nullable
  private static Location newest(@NonNull Context context, @NonNull LocationManager lm, @NonNull String provider)
  {
    if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_FINE_LOCATION)
            != android.content.pm.PackageManager.PERMISSION_GRANTED
        && androidx.core.content.ContextCompat.checkSelfPermission(
               context, android.Manifest.permission.ACCESS_COARSE_LOCATION)
               != android.content.pm.PackageManager.PERMISSION_GRANTED)
    {
      return null;
    }
    try
    {
      return lm.getLastKnownLocation(provider);
    }
    catch (Exception e)
    {
      return null;
    }
  }

  @Nullable
  private static LocationManager manager(@NonNull Context context)
  {
    return context.getSystemService(LocationManager.class);
  }

  public static void setSimulationActive(boolean active)
  {
    sSimActive = active;
  }

  public static boolean isSimulationActive()
  {
    return sSimActive;
  }

  public static void recordGpsHardwareFix()
  {
    sLastGpsFixElapsedMs = SystemClock.elapsedRealtime();
  }

  @Override
  public void onLocationChanged(@NonNull Location location)
  {
    if (sSimActive)
      return;
    long now = SystemClock.elapsedRealtime();
    if (LocationManager.GPS_PROVIDER.equals(location.getProvider()))
    {
      sLastGpsFixElapsedMs = now;
    }
    else
    {
      // Prevent coarse cell/Wi-Fi NETWORK_PROVIDER fixes from pulling the puck 30-120m sideways while GPS is active.
      if (sLastGpsFixElapsedMs > 0 && now - sLastGpsFixElapsedMs < 15_000L)
        return;
      Location prev = sLast;
      if (prev != null && location.hasAccuracy() && location.getAccuracy() > 35f
          && (!prev.hasAccuracy() || location.getAccuracy() > prev.getAccuracy() * 1.5f))
        return;
    }
    updateLast(location);
  }

  @Override
  public void onProviderEnabled(@NonNull String provider) {}

  @Override
  public void onProviderDisabled(@NonNull String provider) {}

  @Override
  public void onStatusChanged(String provider, int status, Bundle extras) {}
}
