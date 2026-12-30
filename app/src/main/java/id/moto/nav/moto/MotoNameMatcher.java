package id.moto.nav.moto;

import android.content.Context;
import android.location.Location;
import android.location.LocationManager;
import android.os.Handler;
import android.os.Looper;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import id.moto.nav.engine.search.PoiResult;
import id.moto.nav.engine.packs.IslandPackManager;
import id.moto.nav.engine.search.SqlitePoiSearch;
import java.io.File;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/// Voice-input name matching backed by offline {@link SqlitePoiSearch} FTS5 + fuzzy scoring.
public final class MotoNameMatcher
{
  public interface Callback
  {
    void onMatched(@Nullable String name);
  }

  private static final String TAG = "MotoNameMatch";
  private static final double MIN_MATCH_SCORE = 0.62;
  private static final Handler MAIN = new Handler(Looper.getMainLooper());
  private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
  @Nullable private static AtomicBoolean sActiveCancel;
  private static final String[] COMMON = {"gedung", "jalan", "masjid", "pasar", "taman", "rumah sakit", "universitas",
                                          "stasiun", "terminal", "alun alun", "mall", "hotel", "kantor", "sekolah",
                                          "gereja", "museum", "bandara", "pantai", "gunung", "danau", "kampus"};

  private MotoNameMatcher() {}

  public static synchronized void cancelActive()
  {
    if (sActiveCancel != null)
    {
      sActiveCancel.set(true);
      sActiveCancel = null;
    }
  }

  public static void match(@NonNull Context context, @NonNull String query, @NonNull Callback callback)
  {
    final AtomicBoolean cancelled = new AtomicBoolean(false);
    synchronized (MotoNameMatcher.class)
    {
      if (sActiveCancel != null)
        sActiveCancel.set(true);
      sActiveCancel = cancelled;
    }

    final Context app = context.getApplicationContext();
    final String cleanedQuery = clean(query);
    if (cleanedQuery.isEmpty())
    {
      MAIN.post(() -> callback.onMatched(null));
      return;
    }

    EXECUTOR.execute(() -> {
      if (cancelled.get())
        return;
      File mapsDir = IslandPackManager.mapsDir(app);
      if (mapsDir.isDirectory())
        SqlitePoiSearch.get().ensureLoaded(mapsDir);

      double lat = -6.9175;
      double lon = 107.6191;
      LocationManager lm = app.getSystemService(LocationManager.class);
      if (lm != null)
      {
        try
        {
          Location loc = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER);
          if (loc == null)
            loc = lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);
          if (loc != null)
          {
            lat = loc.getLatitude();
            lon = loc.getLongitude();
          }
        }
        catch (SecurityException ignored)
        {
        }
      }

      List<PoiResult> hits = SqlitePoiSearch.get().search(query, lat, lon, 12);
      if (cancelled.get())
        return;

      String bestName = null;
      double bestScore = 0;
      for (PoiResult r : hits)
      {
        if (r.name.isEmpty())
          continue;
        double sc = score(cleanedQuery, clean(r.name));
        if (sc > bestScore)
        {
          bestScore = sc;
          bestName = r.name;
        }
      }
      final String matched = bestScore >= MIN_MATCH_SCORE ? bestName : null;
      MAIN.post(() -> {
        if (!cancelled.get())
          callback.onMatched(matched);
      });
    });
  }

  @NonNull
  static String clean(@NonNull String s)
  {
    return MotoVoice.normalize(s).replaceAll("([a-z])\\1+", "$1").trim();
  }

  @NonNull
  private static String skeleton(@NonNull String s)
  {
    return s.replaceAll("[aeiou ]", "").replace('k', 'g').replace('p', 'b').replace('t', 'd').replace('f', 'v');
  }

  static double score(@NonNull String query, @NonNull String name)
  {
    if (query.isEmpty() || name.isEmpty())
      return 0;
    String[] qw = query.split(" ");
    String[] nw = name.split(" ");
    String head = nw.length > qw.length ? String.join(" ", java.util.Arrays.copyOfRange(nw, 0, qw.length)) : name;
    double full = Math.max(sim(query, name), sim(query, head) - 0.05);
    double sk = Math.max(sim(skeleton(query), skeleton(name)), sim(skeleton(query), skeleton(head)) - 0.05);
    return Math.max(full, sk * 0.95);
  }

  private static double sim(@NonNull String a, @NonNull String b)
  {
    String x = a.replace(" ", "");
    String y = b.replace(" ", "");
    if (x.isEmpty() || y.isEmpty())
      return 0;
    int[] prev = new int[y.length() + 1];
    int[] cur = new int[y.length() + 1];
    for (int j = 0; j <= y.length(); j++)
      prev[j] = j;
    for (int i = 1; i <= x.length(); i++)
    {
      cur[0] = i;
      for (int j = 1; j <= y.length(); j++)
      {
        int cost = x.charAt(i - 1) == y.charAt(j - 1) ? 0 : 1;
        cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
      }
      int[] t = prev;
      prev = cur;
      cur = t;
    }
    return 1.0 - (double) prev[y.length()] / Math.max(x.length(), y.length());
  }
}
