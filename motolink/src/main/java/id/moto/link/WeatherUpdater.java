package id.moto.link;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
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
/// Main thread only.
final class WeatherUpdater
{
  private static final String TAG = "MotoLink";
  static final long INTERVAL_MS = 15 * 60_000L;
  /// After a failed attempt, wait this long before trying again on our own.
  private static final long RETRY_MS = 2 * 60_000L;
  private static final long LAST_KNOWN_MAX_AGE_MS = 60 * 60_000L;

  private static final ExecutorService sExecutor = Executors.newSingleThreadExecutor();
  private static final Handler sMain = new Handler(Looper.getMainLooper());
  private static boolean sBusy;
  private static long sLastAttempt;

  private WeatherUpdater() {}

  static boolean isBusy()
  {
    return sBusy;
  }

  static boolean hasPermission(Context context)
  {
    return context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
  }

  /// The stored forecast as a weather message, or null.
  static Message stored(Context context)
  {
    String json = LinkState.get(context).weather();
    return json == null ? null : Message.json(Protocol.WEATHER, json);
  }

  /// Fetches a new forecast unless the stored one is younger than {@link #INTERVAL_MS}.
  static void update(Context context)
  {
    Context app = context.getApplicationContext();
    long now = System.currentTimeMillis();
    if (sBusy || !Features.isOn(app, Features.WEATHER) || now - sLastAttempt < RETRY_MS
        || now - storedTime(app) < INTERVAL_MS)
      return;
    sBusy = true;
    sLastAttempt = now;
    LinkState.get(app).notifyChanged();
    LocationManager lm = app.getSystemService(LocationManager.class);
    // A recent fix is good enough for a forecast and avoids waiting: Android throttles approximate-location
    // requests, so a fresh fix can take the whole 30 s timeout.
    Location recent = lastKnown(lm);
    if (recent != null && now - recent.getTime() < LAST_KNOWN_MAX_AGE_MS)
    {
      onLocation(app, lm, recent);
      return;
    }
    String provider = lm.hasProvider(LocationManager.FUSED_PROVIDER) ? LocationManager.FUSED_PROVIDER
                                                                      : LocationManager.NETWORK_PROVIDER;
    try
    {
      lm.getCurrentLocation(provider, null, app.getMainExecutor(), loc -> onLocation(app, lm, loc));
    }
    catch (SecurityException | IllegalArgumentException e)
    {
      Log.w(TAG, "No location for the weather: " + e.getMessage());
      onLocation(app, lm, null);
    }
  }

  private static void onLocation(Context app, LocationManager lm, Location loc)
  {
    if (loc == null)
      loc = lastKnown(lm);
    if (loc == null)
    {
      Log.w(TAG, "No location for the weather");
      sBusy = false;
      LinkState.get(app).notifyChanged();
      return;
    }
    double lat = loc.getLatitude();
    double lon = loc.getLongitude();
    sExecutor.execute(() -> {
      Messages.Weather w = null;
      try
      {
        String city = Forecast.parseCity(Http.get(Forecast.nominatimUrl(lat, lon)));
        w = Forecast.parse(Http.get(Forecast.url(lat, lon)), city, System.currentTimeMillis() / 1000);
      }
      catch (IOException | ProtocolException | RuntimeException e)
      {
        Log.w(TAG, "Weather fetch failed: " + e.getMessage());
      }
      Messages.Weather found = w;
      sMain.post(() -> {
        sBusy = false;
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
}
