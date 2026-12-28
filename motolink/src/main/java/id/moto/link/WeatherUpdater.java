package id.moto.link;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;
import id.moto.link.protocol.Forecast;
import id.moto.link.protocol.Message;
import id.moto.link.protocol.Messages;
import id.moto.link.protocol.Protocol;
import id.moto.link.protocol.ProtocolException;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/// Keeps a forecast for the phone's approximate position: Open-Meteo for the weather, OpenStreetMap's Nominatim
/// for the city name. Each new forecast is stored for the home screen and forwarded to RYDNEX when linked.
/// Main thread only (public entry points marshal onto {@link #sMain}).
final class WeatherUpdater
{
  private static final String TAG = "MotoLink";
  static final long INTERVAL_MS = 15 * 60_000L;
  /// After a failed attempt, wait this long before trying again on our own.
  private static final long RETRY_MS = 2 * 60_000L;
  private static final long LAST_KNOWN_MAX_AGE_MS = 60 * 60_000L;
  private static final long PEER_COORD_MAX_AGE_MS = 2 * 60 * 60_000L;
  private static final long LOC_TIMEOUT_MS = 12_000L;

  private static final ExecutorService sExecutor = Executors.newSingleThreadExecutor();
  private static final Handler sMain = new Handler(Looper.getMainLooper());
  private static boolean sWaitingLocation;
  private static boolean sFetchingHttp;
  private static boolean sFailedWithoutCoord;
  private static long sLastAttempt;
  private static int sSeq;
  private static double sPeerLat;
  private static double sPeerLon;
  private static long sPeerAtMs;

  private WeatherUpdater() {}

  static boolean isBusy()
  {
    return sWaitingLocation || sFetchingHttp;
  }

  static boolean hasPermission(Context context)
  {
    return context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
  }

  /// Records a valid coordinate relayed from RYDNEX (BIKE_POS / TRAFFIC_REQ) so weather can refresh
  /// even when the app is in the background without ACCESS_BACKGROUND_LOCATION.
  static void onPeerCoord(Context ctx, double lat, double lon)
  {
    if (!Double.isFinite(lat) || !Double.isFinite(lon) || (Math.abs(lat) < 1e-4 && Math.abs(lon) < 1e-4))
      return;
    Context app = ctx.getApplicationContext();
    if (Looper.myLooper() != Looper.getMainLooper())
    {
      sMain.post(() -> onPeerCoord(app, lat, lon));
      return;
    }
    long now = System.currentTimeMillis();
    sPeerLat = lat;
    sPeerLon = lon;
    sPeerAtMs = now;
    if (sWaitingLocation)
    {
      final int seq = ++sSeq;
      sWaitingLocation = false;
      sFailedWithoutCoord = false;
      fetchWeather(app, seq, lat, lon);
      return;
    }
    if (!sFetchingHttp && Features.isOn(app, Features.WEATHER) && now - storedTime(app) >= INTERVAL_MS)
    {
      if (sFailedWithoutCoord)
        sLastAttempt = 0;
      update(app);
    }
  }

  /// The stored forecast as a weather message, or null.
  static Message stored(Context context)
  {
    String json = LinkState.get(context).weather();
    return json == null ? null : Message.json(Protocol.WEATHER, json);
  }

  static boolean isStoredFresh(Context ctx)
  {
    return stored(ctx) != null && System.currentTimeMillis() - storedTime(ctx.getApplicationContext()) < INTERVAL_MS;
  }

  /// Fetches a new forecast unless the stored one is younger than {@link #INTERVAL_MS}.
  static void update(Context context)
  {
    Context app = context.getApplicationContext();
    if (Looper.myLooper() != Looper.getMainLooper())
    {
      sMain.post(() -> update(app));
      return;
    }
    long now = System.currentTimeMillis();
    if (isBusy() || !Features.isOn(app, Features.WEATHER) || now - sLastAttempt < RETRY_MS
        || now - storedTime(app) < INTERVAL_MS)
      return;
    sWaitingLocation = true;
    sFailedWithoutCoord = false;
    sLastAttempt = now;
    final int seq = ++sSeq;
    LinkState.get(app).notifyChanged();

    if (sPeerAtMs > 0 && now - sPeerAtMs < PEER_COORD_MAX_AGE_MS
        && (Math.abs(sPeerLat) > 1e-4 || Math.abs(sPeerLon) > 1e-4))
    {
      sWaitingLocation = false;
      fetchWeather(app, seq, sPeerLat, sPeerLon);
      return;
    }

    LocationManager lm = app.getSystemService(LocationManager.class);
    Location recent = lm != null ? lastKnown(lm) : null;
    if (recent != null && now - recent.getTime() < LAST_KNOWN_MAX_AGE_MS)
    {
      sWaitingLocation = false;
      fetchWeather(app, seq, recent.getLatitude(), recent.getLongitude());
      return;
    }

    if (lm == null)
    {
      fallbackOrFinish(app, seq, null);
      return;
    }

    Runnable timeout = () -> {
      if (seq != sSeq || !sWaitingLocation)
        return;
      Log.w(TAG, "Location request timed out for weather, falling back");
      fallbackOrFinish(app, seq, lm);
    };
    sMain.postDelayed(timeout, LOC_TIMEOUT_MS);

    try
    {
      if (Build.VERSION.SDK_INT >= 30)
      {
        Api30.request(app, lm, loc -> {
          sMain.removeCallbacks(timeout);
          if (seq != sSeq || !sWaitingLocation)
            return;
          if (loc != null)
          {
            sWaitingLocation = false;
            fetchWeather(app, seq, loc.getLatitude(), loc.getLongitude());
          }
          else
            fallbackOrFinish(app, seq, lm);
        });
      }
      else
      {
        requestSingleLegacy(lm, loc -> {
          sMain.removeCallbacks(timeout);
          if (seq != sSeq || !sWaitingLocation)
            return;
          if (loc != null)
          {
            sWaitingLocation = false;
            fetchWeather(app, seq, loc.getLatitude(), loc.getLongitude());
          }
          else
            fallbackOrFinish(app, seq, lm);
        });
      }
    }
    catch (SecurityException | IllegalArgumentException e)
    {
      sMain.removeCallbacks(timeout);
      Log.w(TAG, "No location for the weather: " + e.getMessage());
      fallbackOrFinish(app, seq, lm);
    }
  }

  @SuppressLint("MissingPermission")
  @SuppressWarnings("deprecation")
  private static void requestSingleLegacy(LocationManager lm, java.util.function.Consumer<Location> cb)
  {
    String provider = lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) ? LocationManager.NETWORK_PROVIDER
                                                                              : LocationManager.PASSIVE_PROVIDER;
    lm.requestSingleUpdate(provider, new LocationListener() {
      @Override
      public void onLocationChanged(@NonNull Location location)
      {
        cb.accept(location);
      }

      @Override
      public void onStatusChanged(String p, int status, Bundle extras) {}

      @Override
      public void onProviderEnabled(@NonNull String p) {}

      @Override
      public void onProviderDisabled(@NonNull String p) {}
    }, Looper.getMainLooper());
  }

  private static void fallbackOrFinish(Context app, int seq, LocationManager lm)
  {
    sWaitingLocation = false;
    long now = System.currentTimeMillis();
    if (sPeerAtMs > 0 && now - sPeerAtMs < PEER_COORD_MAX_AGE_MS
        && (Math.abs(sPeerLat) > 1e-4 || Math.abs(sPeerLon) > 1e-4))
    {
      fetchWeather(app, seq, sPeerLat, sPeerLon);
      return;
    }
    Location loc = lm != null ? lastKnown(lm) : null;
    if (loc != null)
    {
      fetchWeather(app, seq, loc.getLatitude(), loc.getLongitude());
      return;
    }
    BikeStore.Pos pos = BikeStore.get(app).pos();
    if (pos != null && (Math.abs(pos.lat) > 1e-4 || Math.abs(pos.lon) > 1e-4))
    {
      fetchWeather(app, seq, pos.lat, pos.lon);
      return;
    }
    Log.w(TAG, "No location for the weather");
    sFailedWithoutCoord = true;
    LinkState.get(app).notifyChanged();
  }

  private static void fetchWeather(Context app, int seq, double lat, double lon)
  {
    sFetchingHttp = true;
    sExecutor.execute(() -> {
      Messages.Weather w = null;
      try
      {
        String city = "";
        try
        {
          city = Forecast.parseCity(Http.get(Forecast.nominatimUrl(lat, lon)));
        }
        catch (Exception ignored)
        {
        }
        w = Forecast.parse(Http.get(Forecast.url(lat, lon)), city, System.currentTimeMillis() / 1000);
      }
      catch (IOException | ProtocolException | RuntimeException e)
      {
        Log.w(TAG, "Weather fetch failed: " + e.getMessage());
      }
      Messages.Weather found = w;
      sMain.post(() -> {
        if (seq != sSeq)
          return;
        sFetchingHttp = false;
        if (found == null)
        {
          LinkState.get(app).notifyChanged();
          return;
        }
        Message m = Messages.weather(found);
        LinkState.get(app).onWeather(m.text());
        LinkService.forward(m);
      });
    });
  }

  private static Location lastKnown(LocationManager lm)
  {
    Location best = null;
    for (String p : lm.getProviders(true))
    {
      try
      {
        Location l = lm.getLastKnownLocation(p);
        if (l != null && (best == null || l.getTime() > best.getTime()))
          best = l;
      }
      catch (SecurityException e)
      {
        return best;
      }
    }
    return best;
  }

  private static long storedTime(Context app)
  {
    String json = LinkState.get(app).weather();
    try
    {
      return json == null ? 0 : Messages.parseWeather(json).time * 1000;
    }
    catch (ProtocolException e)
    {
      return 0;
    }
  }

  @RequiresApi(30)
  @SuppressLint("MissingPermission")
  private static final class Api30
  {
    static void request(Context app, LocationManager lm, java.util.function.Consumer<Location> cb)
    {
      String provider = Build.VERSION.SDK_INT >= 31 && lm.hasProvider(LocationManager.FUSED_PROVIDER)
                            ? LocationManager.FUSED_PROVIDER
                            : LocationManager.NETWORK_PROVIDER;
      lm.getCurrentLocation(provider, null, app.getMainExecutor(), cb);
    }
  }
}
