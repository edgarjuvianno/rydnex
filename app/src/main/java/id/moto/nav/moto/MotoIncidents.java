package id.moto.nav.moto;

import android.content.Context;
import android.location.Location;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import id.moto.nav.engine.map.MapSceneController;
import id.moto.nav.engine.map.NavSessionState;
import id.moto.nav.engine.map.TrafficLayerRenderer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/// Traffic incidents (accidents, closures, jams, roadworks) from TomTom over the BLE relay,
/// shown and polled only while navigating, with pins rendered via {@link TrafficLayerRenderer}.
public final class MotoIncidents
{
  private static final int CAT_ACCIDENT = 1;
  private static final int CAT_JAM = 6;
  private static final int CAT_LANE_CLOSED = 7;
  private static final int CAT_ROAD_CLOSED = 8;
  private static final int CAT_ROAD_WORKS = 9;

  private static final long POLL_INTERVAL_MS = 120_000L;
  private static final long BACKOFF_INTERVAL_MS = 30_000L;
  private static final long SUPPRESSED_RETRY_MS = 10_000L;
  private static final double BBOX_HALF_DEG = 0.045;
  private static final double CORRIDOR_TOLERANCE_M = 150.0;
  private static final double MOVE_REPOLL_M = 2_000.0;
  private static final double WARN_AHEAD_MAX_M = 5_000.0;

  public interface IncidentListener
  {
    boolean onIncident(@NonNull String id, int category, @NonNull String description, double lat, double lon,
                       double aheadMeters, int delaySec);
  }

  private final Context mContext;
  @Nullable private MapSceneController mMapScene;
  private final Handler mMainHandler = new Handler(Looper.getMainLooper());
  private final NavSessionState.NavigationStateListener mNavListener = this::setSampling;

  private final Runnable mTick = new Runnable() {
    @Override
    public void run()
    {
      if (!mSampling)
        return;
      fetchAhead();
      mMainHandler.postDelayed(this, mNextIntervalMs);
    }
  };

  @Nullable private IncidentListener mListener;
  private boolean mSampling;
  private volatile long mLastSuccessMs;
  private boolean mFetchInFlight;
  private boolean mVisible = true;
  private long mNextIntervalMs = POLL_INTERVAL_MS;
  private double mLastPollLat = Double.NaN;
  private double mLastPollLon = Double.NaN;
  private final Set<String> mSeen = new HashSet<>();
  @Nullable private JSONObject mPendingData;
  @Nullable private double[] mPendingLine;
  private final Runnable mRetryPending = this::retryPendingIncidents;

  public MotoIncidents(@NonNull Context context)
  {
    this(context, null);
  }

  public MotoIncidents(@NonNull Context context, @Nullable MapSceneController mapScene)
  {
    mContext = context.getApplicationContext();
    mMapScene = mapScene;
  }

  public void setMapScene(@Nullable MapSceneController mapScene)
  {
    mMapScene = mapScene;
  }

  public void setListener(@Nullable IncidentListener listener)
  {
    mListener = listener;
  }

  public void setSampling(boolean sampling)
  {
    if (mSampling == sampling)
      return;
    mSampling = sampling;
    clearPending();
    if (mSampling)
    {
      mSeen.clear();
      mNextIntervalMs = POLL_INTERVAL_MS;
      mMainHandler.post(mTick);
    }
    else
    {
      mMainHandler.removeCallbacks(mTick);
      clearPins();
    }
  }

  public boolean isSampling()
  {
    return mSampling;
  }

  public void setVisible(boolean visible)
  {
    mVisible = visible;
    if (!visible)
    {
      mMainHandler.removeCallbacks(mRetryPending);
      return;
    }
    if (mSampling)
    {
      if (mPendingData != null)
      {
        mMainHandler.removeCallbacks(mRetryPending);
        mMainHandler.post(mRetryPending);
      }
      else if (!mFetchInFlight)
      {
        mMainHandler.removeCallbacks(mTick);
        mMainHandler.post(mTick);
      }
    }
  }

  public void attach()
  {
    NavSessionState.get().addNavigationStateListener(mNavListener);
    setSampling(NavSessionState.get().isNavigating());
  }

  public void detach()
  {
    NavSessionState.get().removeNavigationStateListener(mNavListener);
    setSampling(false);
    mMainHandler.removeCallbacksAndMessages(null);
    clearPins();
  }

  public void onLocation(@NonNull Location loc)
  {
    if (!mSampling || mFetchInFlight || Double.isNaN(mLastPollLat))
      return;
    double moved = distanceMeters(mLastPollLat, mLastPollLon, loc.getLatitude(), loc.getLongitude());
    if (moved >= MOVE_REPOLL_M)
    {
      mMainHandler.removeCallbacks(mTick);
      mMainHandler.post(mTick);
    }
  }

  private void fetchAhead()
  {
    if (!mSampling)
      return;
    expireIfStale(SystemClock.elapsedRealtime());
    if (mFetchInFlight)
      return;
    if (!NavSessionState.get().isNavigating())
      return;

    Location loc = MotoGpsLocation.get(mContext);
    if (loc == null)
      return;

    double[] line = NavSessionState.get().getActiveRouteLine();
    if (line == null || line.length < 4)
      return;

    double[] center = pointAheadOnRoute(line, loc, 3_000.0);
    if (center == null)
      center = new double[]{loc.getLatitude(), loc.getLongitude()};

    mFetchInFlight = true;
    final double[] bboxCenter = center;
    MotoOnlineRelay relay = MotoOnlineRelay.get(mContext);
    if (!relay.isIncidentsAvailable())
    {
      mFetchInFlight = false;
      mNextIntervalMs = BACKOFF_INTERVAL_MS;
      return;
    }
    double minLon = bboxCenter[1] - BBOX_HALF_DEG;
    double maxLon = bboxCenter[1] + BBOX_HALF_DEG;
    double minLat = bboxCenter[0] - BBOX_HALF_DEG;
    double maxLat = bboxCenter[0] + BBOX_HALF_DEG;
    String language = MotoI18n.isIndonesian() ? "id-ID" : "en-US";
    relay.incidents(minLon, minLat, maxLon, maxLat, language, (status, data) -> {
      mFetchInFlight = false;
      mLastPollLat = bboxCenter[0];
      mLastPollLon = bboxCenter[1];
      if (!MotoOnlineRelay.STATUS_OK.equalsIgnoreCase(status) || data == null)
      {
        mNextIntervalMs = BACKOFF_INTERVAL_MS;
      }
      else
      {
        mNextIntervalMs = POLL_INTERVAL_MS;
        mLastSuccessMs = SystemClock.elapsedRealtime();
        double[] current = NavSessionState.get().getActiveRouteLine();
        if (mSampling && isSameRoute(current, line))
          handleIncidents(data, line, loc);
      }
      mMainHandler.removeCallbacks(mTick);
      if (mSampling)
        mMainHandler.postDelayed(mTick, mNextIntervalMs);
    });
  }

  private void handleIncidents(@NonNull JSONObject root, @NonNull double[] line, @NonNull Location loc)
  {
    mMainHandler.removeCallbacks(mRetryPending);
    JSONArray arr = root.optJSONArray("incidents");
    if (arr == null)
    {
      clearPending();
      clearPins();
      return;
    }

    double[] cumulative = cumulativeMeters(line);
    int riderIdx = (int) nearestOnRoute(line, new double[]{loc.getLatitude(), loc.getLongitude()})[0];
    double riderAt = riderIdx >= 0 ? cumulative[riderIdx] : 0;

    List<ParsedIncident> fresh = new ArrayList<>();
    for (int i = 0; i < arr.length(); i++)
    {
      JSONObject item = arr.optJSONObject(i);
      if (item == null)
        continue;
      JSONObject props = item.optJSONObject("properties");
      JSONObject geom = item.optJSONObject("geometry");
      if (props == null || geom == null)
        continue;
      String id = props.optString("id", "");
      if (id.isEmpty())
        continue;
      int category = props.optInt("iconCategory", 0);
      if (!isAlertCategory(category))
        continue;
      double[] flat = parseGeometry(geom);
      if (flat == null || flat.length < 2)
        continue;
      double[] near = nearestOnRoute(line, flat);
      int incIdx = (int) near[0];
      if (incIdx < 0 || near[1] > CORRIDOR_TOLERANCE_M)
        continue;
      double ahead = cumulative[incIdx] - riderAt;
      if (ahead < -25.0)
        continue;
      String description = firstDescription(props);
      fresh.add(new ParsedIncident(id, category, description, flat[0], flat[1], Math.max(0.0, ahead),
                                   props.optInt("delay", 0)));
    }

    if (fresh.isEmpty())
    {
      clearPending();
      clearPins();
      return;
    }

    MapSceneController scene = mMapScene;
    if (scene != null)
    {
      List<TrafficLayerRenderer.IncidentPin> pins = new ArrayList<>(fresh.size());
      for (ParsedIncident inc : fresh)
        pins.add(new TrafficLayerRenderer.IncidentPin(inc.id, inc.category, inc.lat, inc.lon, inc.description));
      scene.getTrafficRenderer().setIncidents(pins);
    }

    boolean anySuppressed = false;
    for (ParsedIncident inc : fresh)
    {
      if (inc.aheadMeters > WARN_AHEAD_MAX_M)
        continue;
      if (mSeen.contains(inc.id))
        continue;
      if (!mVisible)
      {
        anySuppressed = true;
        continue;
      }
      IncidentListener listener = mListener;
      if (listener != null
          && listener.onIncident(inc.id, inc.category, inc.description, inc.lat, inc.lon, inc.aheadMeters,
                                 inc.delaySec))
        mSeen.add(inc.id);
      else
        anySuppressed = true;
    }

    if (anySuppressed)
    {
      mPendingData = root;
      mPendingLine = line;
      if (mVisible && mSampling)
        mMainHandler.postDelayed(mRetryPending, SUPPRESSED_RETRY_MS);
    }
    else
    {
      clearPending();
    }
  }

  private void retryPendingIncidents()
  {
    if (!mSampling || mPendingData == null || mPendingLine == null)
    {
      clearPending();
      return;
    }
    if (!mVisible || !NavSessionState.get().isNavigating())
    {
      clearPending();
      return;
    }
    double[] current = NavSessionState.get().getActiveRouteLine();
    if (!isSameRoute(current, mPendingLine))
    {
      clearPending();
      return;
    }
    Location loc = MotoGpsLocation.get(mContext);
    if (loc == null)
    {
      mMainHandler.postDelayed(mRetryPending, SUPPRESSED_RETRY_MS);
      return;
    }
    handleIncidents(mPendingData, mPendingLine, loc);
  }

  private void clearPending()
  {
    mPendingData = null;
    mPendingLine = null;
    mMainHandler.removeCallbacks(mRetryPending);
  }

  private void clearPins()
  {
    Runnable r = () -> {
      MapSceneController scene = mMapScene;
      if (scene != null)
        scene.getTrafficRenderer().clearIncidents();
    };
    if (Looper.myLooper() == Looper.getMainLooper())
      r.run();
    else
      mMainHandler.post(r);
  }

  /// Pins expire at once without the phone link, after 5 min once the link is gone, or 10 min without fresh data.
  private void expireIfStale(long now)
  {
    boolean linkOff = !MotoSetup.isOn(mContext, MotoSetup.Feature.PHONE_LINK);
    long limit = MotoLinkServer.get(mContext).isLinked() ? 10 * 60_000L : 5 * 60_000L;
    boolean old = mLastSuccessMs > 0 && now - mLastSuccessMs > limit;
    if (!linkOff && !old)
      return;
    mLastSuccessMs = 0;
    clearPending();
    clearPins();
  }

  private static boolean isSameRoute(@Nullable double[] a, @Nullable double[] b)
  {
    return a != null && b != null && a.length == b.length && a[0] == b[0] && a[1] == b[1]
        && a[a.length - 2] == b[b.length - 2] && a[a.length - 1] == b[b.length - 1];
  }

  private static boolean isAlertCategory(int category)
  {
    return category == CAT_ACCIDENT || category == CAT_LANE_CLOSED || category == CAT_ROAD_CLOSED
        || category == CAT_ROAD_WORKS || category == CAT_JAM;
  }

  @Nullable
  private static double[] parseGeometry(@NonNull JSONObject geom)
  {
    String type = geom.optString("type", "");
    JSONArray coords = geom.optJSONArray("coordinates");
    if (coords == null)
      return null;
    List<Double> out = new ArrayList<>();
    if ("Point".equals(type))
    {
      if (coords.length() < 2)
        return null;
      out.add(coords.optDouble(1, Double.NaN));
      out.add(coords.optDouble(0, Double.NaN));
      return checkedLatLons(out, 2);
    }
    else if ("LineString".equals(type))
    {
      for (int i = 0; i < coords.length(); i++)
      {
        JSONArray pt = coords.optJSONArray(i);
        if (pt == null || pt.length() < 2)
          continue;
        out.add(pt.optDouble(1, Double.NaN));
        out.add(pt.optDouble(0, Double.NaN));
      }
      return checkedLatLons(out, 4);
    }
    return null;
  }

  private static double[] checkedLatLons(List<Double> values, int minValues)
  {
    if (values.size() < minValues)
      return null;
    double[] flat = new double[values.size()];
    for (int i = 0; i < values.size(); i++)
    {
      double v = values.get(i);
      if (Double.isNaN(v))
        return null;
      flat[i] = v;
    }
    return flat;
  }

  private static String firstDescription(@NonNull JSONObject props)
  {
    JSONArray events = props.optJSONArray("events");
    if (events != null)
    {
      for (int i = 0; i < events.length(); i++)
      {
        JSONObject e = events.optJSONObject(i);
        if (e != null)
        {
          String d = e.optString("description", "");
          if (!d.isEmpty())
            return d;
        }
      }
    }
    return "";
  }

  private static double[] cumulativeMeters(double[] line)
  {
    int pairs = line.length / 2;
    double[] cumulative = new double[pairs];
    for (int i = 1; i < pairs; i++)
      cumulative[i] = cumulative[i - 1]
          + distanceMeters(line[(i - 1) * 2], line[(i - 1) * 2 + 1], line[i * 2], line[i * 2 + 1]);
    return cumulative;
  }

  private static double[] nearestOnRoute(double[] line, double[] latLons)
  {
    int bestIdx = -1;
    double best = Double.MAX_VALUE;
    for (int v = 0; v + 1 < latLons.length; v += 2)
    {
      double[] near = nearestVertex(line, latLons[v], latLons[v + 1]);
      if (near[1] < best)
      {
        best = near[1];
        bestIdx = (int) near[0];
      }
    }
    return new double[]{bestIdx, best};
  }

  private static double[] nearestVertex(double[] line, double lat, double lon)
  {
    int pairs = line.length / 2;
    int step = Math.max(1, pairs / 400);
    int bestIdx = -1;
    double best = Double.MAX_VALUE;
    for (int i = 0; i < pairs; i += step)
    {
      double d = distanceMeters(lat, lon, line[i * 2], line[i * 2 + 1]);
      if (d < best)
      {
        best = d;
        bestIdx = i;
      }
    }
    if (bestIdx >= 0)
    {
      int lo = Math.max(0, bestIdx - step);
      int hi = Math.min(pairs - 1, bestIdx + step);
      for (int i = lo; i <= hi; i++)
      {
        double d = distanceMeters(lat, lon, line[i * 2], line[i * 2 + 1]);
        if (d < best)
        {
          best = d;
          bestIdx = i;
        }
      }
    }
    return new double[]{bestIdx, best};
  }

  @Nullable
  private static double[] pointAheadOnRoute(double[] line, Location loc, double aheadMeters)
  {
    int nearest = 0;
    double best = Double.MAX_VALUE;
    for (int i = 0; i + 1 < line.length; i += 2)
    {
      double dLat = line[i] - loc.getLatitude();
      double dLon = line[i + 1] - loc.getLongitude();
      double d = dLat * dLat + dLon * dLon;
      if (d < best)
      {
        best = d;
        nearest = i;
      }
    }
    double walked = 0;
    for (int i = nearest; i + 3 < line.length; i += 2)
    {
      walked += distanceMeters(line[i], line[i + 1], line[i + 2], line[i + 3]);
      if (walked >= aheadMeters)
        return new double[]{line[i + 2], line[i + 3]};
    }
    int last = line.length - 2;
    return new double[]{line[last], line[last + 1]};
  }

  private static double distanceMeters(double lat1, double lon1, double lat2, double lon2)
  {
    double dLat = Math.toRadians(lat2 - lat1);
    double dLon = Math.toRadians(lon2 - lon1);
    double a =
        Math.sin(dLat / 2) * Math.sin(dLat / 2)
        + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
    return 6_371_000.0 * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(Math.max(0.0, 1 - a)));
  }

  private static final class ParsedIncident
  {
    final String id;
    final int category;
    final String description;
    final double lat;
    final double lon;
    final double aheadMeters;
    final int delaySec;

    ParsedIncident(String id, int category, String description, double lat, double lon,
                   double aheadMeters, int delaySec)
    {
      this.id = id;
      this.category = category;
      this.description = description;
      this.lat = lat;
      this.lon = lon;
      this.aheadMeters = aheadMeters;
      this.delaySec = delaySec;
    }
  }
}
