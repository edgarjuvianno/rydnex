package id.moto.link;

import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/// Checks GitHub releases for a newer RYDNEX-LINK APK matching the device ABI
/// (arm64-v8a / armeabi-v7a), with fallback to universal/legacy RYDNEX-LINK-vX.Y.Z.apk.
/// The app never downloads or installs APKs itself; the UI opens the release asset in
/// the browser and the system installer takes it from there.
final class LinkUpdater
{
  static final class Release
  {
    final String version;
    final String abi; // e.g. "arm64-v8a", "armeabi-v7a", or "universal"
    final String apkUrl;
    final long size;

    Release(String version, String abi, String apkUrl, long size)
    {
      this.version = version;
      this.abi = abi;
      this.apkUrl = apkUrl;
      this.size = size;
    }

    boolean isNewer()
    {
      return compare(version, BuildConfig.VERSION_NAME) > 0;
    }
  }

  interface CheckCallback
  {
    /// @param release null with an error, or when no release carries the app.
    void onResult(Release release, String error);
  }

  private static final String TAG = "MotoLink";
  private static final String API = "https://api.github.com/repos/edgarjuvianno/rydnex/releases?per_page=10";

  // Matches:
  //   RYDNEX-LINK-v1.11.0-arm64-v8a.apk
  //   RYDNEX-LINK-v1.11.0-armeabi-v7a.apk
  //   RYDNEX-LINK-v1.11.0.apk (legacy / universal fallback)
  private static final Pattern ASSET = Pattern.compile(
      "(?i)^rydnex-link-v?(\\d+(?:\\.\\d+)*)(?:-(arm64-v8a|armeabi-v7a))?\\.apk$");

  private static final Set<String> SUPPORTED_ABIS =
      new HashSet<>(Arrays.asList("arm64-v8a", "armeabi-v7a"));

  private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
  private static final Handler MAIN = new Handler(Looper.getMainLooper());

  private LinkUpdater() {}

  static void check(CheckCallback callback)
  {
    EXECUTOR.execute(() -> {
      try
      {
        Release r = fetchLatest();
        MAIN.post(() -> callback.onResult(r, null));
      }
      catch (Exception e)
      {
        Log.w(TAG, "Update check failed", e);
        MAIN.post(() -> callback.onResult(null, I18n.t("Couldn't check. Are you online?")));
      }
    });
  }

  private static Release fetchLatest() throws Exception
  {
    HttpURLConnection c = (HttpURLConnection) new URL(API).openConnection();
    c.setConnectTimeout(10_000);
    c.setReadTimeout(15_000);
    c.setRequestProperty("Accept", "application/vnd.github+json");
    c.setRequestProperty("User-Agent", "RYDNEX-LINK/" + BuildConfig.VERSION_NAME);
    String body;
    try (InputStream in = c.getInputStream())
    {
      body = new String(readAll(in), StandardCharsets.UTF_8);
    }
    finally
    {
      c.disconnect();
    }

    String[] deviceAbis = Build.SUPPORTED_ABIS != null ? Build.SUPPORTED_ABIS : new String[0];

    // Newest first; drafts and pre-releases are skipped.
    JSONArray releases = new JSONArray(body);
    for (int r = 0; r < releases.length(); r++)
    {
      JSONObject json = releases.getJSONObject(r);
      if (json.optBoolean("draft") || json.optBoolean("prerelease"))
        continue;

      JSONArray assets = json.optJSONArray("assets");
      if (assets == null)
        continue;

      Map<String, Release> byAbi = new HashMap<>();
      for (int i = 0; i < assets.length(); i++)
      {
        JSONObject a = assets.getJSONObject(i);
        Matcher m = ASSET.matcher(a.optString("name", ""));
        if (!m.matches())
          continue;

        String version = m.group(1);
        String rawAbi = m.group(2);
        String abi = rawAbi == null ? "universal" : rawAbi.toLowerCase(Locale.ROOT);
        if (!"universal".equals(abi) && !SUPPORTED_ABIS.contains(abi))
          continue;

        String url = a.getString("browser_download_url");
        long size = a.optLong("size", 0);
        if (!byAbi.containsKey(abi))
          byAbi.put(abi, new Release(version, abi, url, size));
      }

      for (String abi : deviceAbis)
      {
        Release match = byAbi.get(abi.toLowerCase(Locale.ROOT));
        if (match != null)
          return match;
      }
      Release universal = byAbi.get("universal");
      if (universal != null)
        return universal;
      if (!byAbi.isEmpty())
        return byAbi.values().iterator().next();
    }
    return null;
  }

  private static byte[] readAll(InputStream in) throws Exception
  {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    byte[] buf = new byte[16 * 1024];
    int n;
    while ((n = in.read(buf)) > 0)
      out.write(buf, 0, n);
    return out.toByteArray();
  }

  static int compare(String a, String b)
  {
    String[] x = a.split("\\.");
    String[] y = b.split("\\.");
    for (int i = 0; i < Math.max(x.length, y.length); i++)
    {
      int p = i < x.length ? parse(x[i]) : 0;
      int q = i < y.length ? parse(y[i]) : 0;
      if (p != q)
        return Integer.compare(p, q);
    }
    return 0;
  }

  private static int parse(String s)
  {
    try
    {
      return Integer.parseInt(s.replaceAll("\\D", ""));
    }
    catch (NumberFormatException e)
    {
      return 0;
    }
  }
}