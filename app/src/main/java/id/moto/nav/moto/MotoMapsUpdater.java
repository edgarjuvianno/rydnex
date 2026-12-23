package id.moto.nav.moto;

import android.content.Context;
import android.net.ConnectivityManager;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import androidx.annotation.NonNull;
import id.moto.nav.BuildConfig;
import id.moto.nav.engine.packs.IslandPackManager;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

/// Maps-only releases (tools/moto/maps/moto_maps.py release --maps-only): maps/latest.json names the newest
/// one; its countries.json, once applied, makes the rebuilt Indonesia mwms show as updates and points their
/// downloads at that release. The mwms themselves are downloaded by the user as before.
final class MotoMapsUpdater
{
  private static final String TAG = "MotoMapsUpdater";
  private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();

  private MotoMapsUpdater() {}

  /// Refreshes the pack manifest and, with auto-update on, installs newer regions over an unmetered network
  /// while the rider is not riding (IslandPackManager: HTTP Range resume + SHA-256 + atomic swap).
  static void check(@NonNull Context context)
  {
    IslandPackManager packs = IslandPackManager.get(context);
    packs.setRidingSupplier(MotoBar::isRiding);
    packs.refreshManifest(BuildConfig.MOTO_MAPS_LATEST);
    new Handler(Looper.getMainLooper()).postDelayed(() -> autoUpdate(context), 4000);
  }

  static void autoUpdate(@NonNull Context context)
  {
    if (MotoBar.isRiding() || !MotoSettingsActivity.isMapsAutoUpdate(context))
      return;
    ConnectivityManager cm = context.getSystemService(ConnectivityManager.class);
    if (cm == null || cm.isActiveNetworkMetered() || cm.getActiveNetwork() == null)
      return;
    Log.i(TAG, "Wi-Fi auto-update: checking installed regions");
    IslandPackManager.get(context).updateAll();
  }

  static boolean isUsable(long version, @NonNull String minApp, long current, @NonNull String appVersion)
  {
    return version > current && MotoUpdater.Release.compare(appVersion, minApp) >= 0;
  }

  @NonNull
  private static String fetch(@NonNull String url) throws Exception
  {
    HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
    c.setConnectTimeout(10_000);
    c.setReadTimeout(15_000);
    c.setRequestProperty("User-Agent", "MotoNav/" + MotoUpdater.currentVersion());
    try (InputStream in = c.getInputStream())
    {
      return new String(MotoUpdater.readAll(in), StandardCharsets.UTF_8);
    }
    finally
    {
      c.disconnect();
    }
  }

  @NonNull
  private static String sha256(@NonNull String text) throws Exception
  {
    StringBuilder sb = new StringBuilder();
    for (byte b : MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)))
      sb.append(String.format(Locale.ROOT, "%02x", b));
    return sb.toString();
  }
}
