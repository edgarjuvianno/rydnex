package id.moto.nav.moto;

import android.content.Context;
import android.location.Location;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import id.moto.nav.BuildConfig;
import id.moto.link.protocol.Forecast;
import id.moto.link.protocol.Messages;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/// Fetches the forecast on the head unit itself when it is online, so weather works without RYDNEX LINK.
/// Main thread only.
final class MotoWeather
{
  private static final String TAG = "MotoWeather";
  /// Same cadence as RYDNEX LINK; a fresh forecast from either side skips the fetch.
  private static final long INTERVAL_MS = 15 * 60_000L;
  private static final long RETRY_MS = 2 * 60_000L;
  private static final int TIMEOUT_MS = 10_000;
  private static final int MAX_BODY = 256 * 1024;

  private static final ExecutorService sExecutor = Executors.newSingleThreadExecutor();
  private static final Handler sMain = new Handler(Looper.getMainLooper());
  private static boolean sBusy;
  private static long sLastAttempt = -RETRY_MS;

  private MotoWeather() {}

  /// Call it often; it fetches only when the newest forecast is old and the head unit is online.
  static void maybeUpdate(@NonNull Context context, @Nullable Messages.Weather current, @Nullable Location location,
                          @NonNull Consumer<Messages.Weather> onWeather)
  {
    if (sBusy || location == null || SystemClock.elapsedRealtime() - sLastAttempt < RETRY_MS)
      return;
    if (current != null && System.currentTimeMillis() - current.time * 1000 < INTERVAL_MS)
      return;
    if (!isOnline(context))
      return;
    sBusy = true;
    sLastAttempt = SystemClock.elapsedRealtime();
    double lat = location.getLatitude();
    double lon = location.getLongitude();
    sExecutor.execute(() -> {
      Messages.Weather w = null;
      try
      {
        String city = "";
        try
        {
          city = Forecast.parseCity(get(Forecast.nominatimUrl(lat, lon)));
        }
        catch (Exception ignored)
        {
        }
        w = Forecast.parse(get(Forecast.url(lat, lon)), city, System.currentTimeMillis() / 1000);
      }
      catch (Exception e)
      {
        Log.w(TAG, "Weather fetch failed: " + e.getMessage());
      }
      Messages.Weather found = w;
      sMain.post(() -> {
        sBusy = false;
        if (found != null)
          onWeather.accept(found);
      });
    });
  }

  private static boolean isOnline(@NonNull Context context)
  {
    ConnectivityManager cm = context.getSystemService(ConnectivityManager.class);
    Network network = cm != null ? cm.getActiveNetwork() : null;
    NetworkCapabilities caps = network != null ? cm.getNetworkCapabilities(network) : null;
    return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
  }

  @NonNull
  private static String get(@NonNull String url) throws IOException
  {
    HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
    c.setConnectTimeout(TIMEOUT_MS);
    c.setReadTimeout(TIMEOUT_MS);
    // OpenStreetMap's Nominatim policy asks for an identifying user agent.
    c.setRequestProperty("User-Agent", (BuildConfig.MOTO_CAR ? "RYDNEX-CAR/" : "RYDNEX/") + BuildConfig.MOTO_VERSION + " (Android)");
    try
    {
      if (c.getResponseCode() != HttpURLConnection.HTTP_OK)
        throw new IOException("HTTP " + c.getResponseCode() + " from " + c.getURL().getHost());
      try (InputStream in = c.getInputStream())
      {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0 && out.size() < MAX_BODY)
          out.write(buf, 0, n);
        return out.toString(StandardCharsets.UTF_8.name());
      }
    }
    finally
    {
      c.disconnect();
    }
  }
}
