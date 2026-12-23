package id.moto.nav.moto;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import id.moto.link.protocol.Messages;
import id.moto.nav.engine.search.SearchMerger;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.zip.GZIPInputStream;
import org.json.JSONException;
import org.json.JSONObject;

/// Caller/coordinator for minor-3 online traffic relayed over BLE via MotoLinkServer.
public final class MotoOnlineRelay
{
  public static final String STATUS_OK = "ok";
  public static final String STATUS_NO_LINK = "no_link";
  public static final String STATUS_TIMEOUT = "timeout";

  private static final String TAG = "MotoLink";
  private static final String GZIP_PREFIX = "gz:";
  private static final long TIMEOUT_MS = 20_000L;

  public interface SearchCallback
  {
    void onResult(@NonNull String status, @Nullable JSONObject data);
  }

  public interface TrafficCallback
  {
    void onResult(@NonNull String status, @Nullable JSONObject data);
  }

  public interface IncidentsCallback
  {
    void onResult(@NonNull String status, @Nullable JSONObject data);
  }

  private static final class PendingSearch
  {
    final SearchCallback callback;
    final Runnable timeoutTask;

    PendingSearch(@NonNull SearchCallback callback, @NonNull Runnable timeoutTask)
    {
      this.callback = callback;
      this.timeoutTask = timeoutTask;
    }
  }

  private static final class PendingTraffic
  {
    final TrafficCallback callback;
    final Runnable timeoutTask;

    PendingTraffic(@NonNull TrafficCallback callback, @NonNull Runnable timeoutTask)
    {
      this.callback = callback;
      this.timeoutTask = timeoutTask;
    }
  }

  private static final class PendingIncidents
  {
    final IncidentsCallback callback;
    final Runnable timeoutTask;

    PendingIncidents(@NonNull IncidentsCallback callback, @NonNull Runnable timeoutTask)
    {
      this.callback = callback;
      this.timeoutTask = timeoutTask;
    }
  }

  private static MotoOnlineRelay sInstance;

  private final MotoLinkServer mServer;
  private final Handler mMain = new Handler(Looper.getMainLooper());
  private final ExecutorService mParserExecutor = Executors.newSingleThreadExecutor();
  private final Map<String, PendingSearch> mPendingSearch = new ConcurrentHashMap<>();
  private final Map<String, PendingTraffic> mPendingTraffic = new ConcurrentHashMap<>();
  private final Map<String, PendingIncidents> mPendingIncidents = new ConcurrentHashMap<>();

  private MotoOnlineRelay(@NonNull Context context)
  {
    mServer = MotoLinkServer.get(context.getApplicationContext());
    mServer.setOnlineDataListener(new MotoLinkServer.OnlineDataListener() {
      @Override
      public void onTrafficResult(@NonNull Messages.TrafficRes result)
      {
        handleTrafficResult(result);
      }

      @Override
      public void onIncidentsResult(@NonNull Messages.IncidentsRes result)
      {
        handleIncidentsResult(result);
      }

      @Override
      public void onSearchResult(@NonNull String id, @NonNull String status, @Nullable String data)
      {
        handleSearchResult(id, status, data);
      }
    });
  }

  @NonNull
  public static synchronized MotoOnlineRelay get(@NonNull Context context)
  {
    if (sInstance == null)
      sInstance = new MotoOnlineRelay(context);
    return sInstance;
  }

  public boolean isAvailable()
  {
    return mServer.supportsPhoneOnlineData();
  }

  public boolean isIncidentsAvailable()
  {
    return mServer.supportsPhoneIncidents();
  }

  public void search(@NonNull String query, double lat, double lon, @NonNull SearchCallback callback)
  {
    if (!mServer.supportsPhoneOnlineData())
    {
      callback.onResult(STATUS_NO_LINK, null);
      return;
    }

    String id = UUID.randomUUID().toString();
    Runnable timeoutTask = () ->
    {
      PendingSearch pending = mPendingSearch.remove(id);
      if (pending != null)
        pending.callback.onResult(STATUS_TIMEOUT, null);
    };
    mPendingSearch.put(id, new PendingSearch(callback, timeoutTask));

    if (!mServer.requestSearch(id, query, lat, lon))
    {
      mMain.removeCallbacks(timeoutTask);
      mPendingSearch.remove(id);
      callback.onResult(STATUS_NO_LINK, null);
      return;
    }
    mMain.postDelayed(timeoutTask, TIMEOUT_MS);
  }

  @NonNull
  public SearchMerger.OnlineProvider asSearchProvider()
  {
    return new SearchMerger.OnlineProvider() {
      @Override
      public boolean isAvailable()
      {
        return MotoOnlineRelay.this.isAvailable();
      }

      @Override
      public void search(@NonNull String query, double lat, double lon,
                         @NonNull SearchMerger.OnlineJsonCallback callback)
      {
        MotoOnlineRelay.this.search(query, lat, lon, (status, data) ->
            callback.onResult(STATUS_OK.equals(status) ? data : null));
      }
    };
  }

  public void traffic(double lat, double lon, int zoom, @NonNull TrafficCallback callback)
  {
    if (!mServer.supportsPhoneOnlineData())
    {
      callback.onResult(STATUS_NO_LINK, null);
      return;
    }

    String id = UUID.randomUUID().toString();
    Runnable timeoutTask = () ->
    {
      PendingTraffic pending = mPendingTraffic.remove(id);
      if (pending != null)
      {
        pending.callback.onResult(STATUS_TIMEOUT, null);
      }
    };
    mPendingTraffic.put(id, new PendingTraffic(callback, timeoutTask));

    if (!mServer.requestTraffic(id, lat, lon, zoom))
    {
      mMain.removeCallbacks(timeoutTask);
      mPendingTraffic.remove(id);
      callback.onResult(STATUS_NO_LINK, null);
      return;
    }
    mMain.postDelayed(timeoutTask, TIMEOUT_MS);
  }

  public void incidents(double minLon, double minLat, double maxLon, double maxLat, @Nullable String language,
                        @NonNull IncidentsCallback callback)
  {
    if (!mServer.supportsPhoneIncidents())
    {
      callback.onResult(STATUS_NO_LINK, null);
      return;
    }

    String id = UUID.randomUUID().toString();
    Runnable timeoutTask = () ->
    {
      PendingIncidents pending = mPendingIncidents.remove(id);
      if (pending != null)
      {
        pending.callback.onResult(STATUS_TIMEOUT, null);
      }
    };
    mPendingIncidents.put(id, new PendingIncidents(callback, timeoutTask));

    if (!mServer.requestIncidents(id, minLon, minLat, maxLon, maxLat, language))
    {
      mMain.removeCallbacks(timeoutTask);
      mPendingIncidents.remove(id);
      callback.onResult(STATUS_NO_LINK, null);
      return;
    }
    mMain.postDelayed(timeoutTask, TIMEOUT_MS);
  }

  private void handleSearchResult(@NonNull String id, @NonNull String status, @Nullable String data)
  {
    PendingSearch pending = mPendingSearch.remove(id);
    if (pending == null)
      return;
    mMain.removeCallbacks(pending.timeoutTask);

    if (!STATUS_OK.equals(status) || data == null || data.isEmpty())
    {
      pending.callback.onResult(status, null);
      return;
    }
    parseJsonAsync(data, json -> pending.callback.onResult(json != null ? STATUS_OK : "parse_error", json));
  }

  private void handleTrafficResult(@NonNull Messages.TrafficRes res)
  {
    String id = res.id;
    PendingTraffic pending = (id != null) ? mPendingTraffic.remove(id) : null;
    if (pending == null)
    {
      return;
    }
    mMain.removeCallbacks(pending.timeoutTask);

    if (!STATUS_OK.equals(res.status) || res.data == null || res.data.isEmpty())
    {
      pending.callback.onResult(res.status, null);
      return;
    }
    parseJsonAsync(res.data, json -> pending.callback.onResult(json != null ? STATUS_OK : "parse_error", json));
  }

  private void handleIncidentsResult(@NonNull Messages.IncidentsRes res)
  {
    String id = res.id;
    PendingIncidents pending = (id != null) ? mPendingIncidents.remove(id) : null;
    if (pending == null)
    {
      return;
    }
    mMain.removeCallbacks(pending.timeoutTask);

    if (!STATUS_OK.equals(res.status) || res.data == null || res.data.isEmpty())
    {
      pending.callback.onResult(res.status, null);
      return;
    }
    parseJsonAsync(res.data, json -> pending.callback.onResult(json != null ? STATUS_OK : "parse_error", json));
  }

  private void parseJsonAsync(@NonNull String rawPayload, @NonNull Consumer<JSONObject> onMain)
  {
    mParserExecutor.execute(() -> {
      JSONObject parsed = null;
      try
      {
        String plainJson = decodeMaybeGzip(rawPayload);
        parsed = new JSONObject(plainJson);
        java.util.List<String> keys = new java.util.ArrayList<>();
        parsed.keys().forEachRemaining(keys::add);
      }
      catch (IOException | JSONException e)
      {}
      JSONObject result = parsed;
      mMain.post(() -> onMain.accept(result));
    });
  }

  @NonNull
  private static String decodeMaybeGzip(@NonNull String raw) throws IOException
  {
    if (!raw.startsWith(GZIP_PREFIX))
      return raw;

    byte[] compressed = Base64.decode(raw.substring(GZIP_PREFIX.length()), Base64.DEFAULT);
    byte[] buffer = new byte[4096];
    try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(compressed));
         ByteArrayOutputStream out = new ByteArrayOutputStream())
    {
      int len;
      while ((len = in.read(buffer)) != -1)
      {
        out.write(buffer, 0, len);
      }
      return out.toString(StandardCharsets.UTF_8.name());
    }
  }
}
