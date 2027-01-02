package id.moto.nav.moto;

import android.content.Context;
import android.location.Location;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import id.moto.nav.engine.map.MapSceneController;
import id.moto.nav.engine.map.NavSessionState;
import id.moto.nav.engine.map.TrafficLayerRenderer;
import id.moto.nav.engine.util.GeoMath;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

/// Traffic flow tiles from TomTom over the BLE relay, drawn via {@link TrafficLayerRenderer}.
/// Preserves the 15-min stale guard, zoom-12 debounce (3 s stable / 15 s min interval / 30 s outside-tile),
/// and 200 m route corridor filter while navigating.
public final class MotoTrafficOverlay
{
  private static final String TAG = "MotoTrafficOverlay";

  public static final int LEVEL_FREE = 0;
  public static final int LEVEL_SLOW = 1;
  public static final int LEVEL_JAM = 2;
  public static final int LEVEL_CLOSED = 3;

  private static final boolean DRAW_WHEN_IDLE = true;
  private static final long VIEWPORT_POLL_MS = 1_000L;
  private static final long TILE_STABLE_MS = 3_000L;
  private static final long REFRESH_INTERVAL_MS = 5 * 60_000L;
  private static final long TRAFFIC_STALE_MS = 10 * 60_000L;
  private static final long UNLINKED_STALE_MS = 5 * 60_000L;
  private static final long MIN_REQUEST_INTERVAL_MS = 15_000L;
  private static final long OUTSIDE_TILE_MAX_MS = 30_000L;
  private static final double MAX_VIEWPORT_SPAN_DEG = 4.0 * 360.0 / 4096.0;
  private static final double ROUTE_MATCH_MAX_M = 26.0;
  private static final double ROUTE_MATCH_MAX_ANGLE_DEG = 55.0;
  private static final double ROUTE_STEP_SUBDIVIDE_M = 30.0;
  private static final double ROUTE_AMBIENT_MASK_M = 22.0;
  private static final double AMBIENT_NAV_CORRIDOR_M = 350.0;
  private static final double GRID_CELL_DEG = 0.002;
  private static final double GRID_MARGIN_DEG = 0.00035;
  private static final long BACKOFF_INTERVAL_MS = 60_000L;
  private static final long NO_TILE = Long.MIN_VALUE;
  private static final int FLOW_ZOOM = 12;

  private static volatile boolean sMenuScreenOpen;

  public interface ClosureListener
  {
    void onRoadClosed(@NonNull String segmentId, double lat, double lon);
  }

  private final Context mContext;
  @Nullable private MapSceneController mMapScene;
  private final Handler mMainHandler = new Handler(Looper.getMainLooper());
  private ExecutorService mParseExecutor = Executors.newSingleThreadExecutor();

  private final Runnable mTick = new Runnable() {
    @Override
    public void run()
    {
      if (!mSampling)
        return;
      long now = SystemClock.elapsedRealtime();
      expireIfStale(now);
      boolean linked = MotoLinkServer.get(mContext).isLinked();
      if (linked && !mWasLinked)
      {
        mNextRetryMs = 0;
        mLastRequestMs = 0;
      }
      mWasLinked = linked;
      checkViewport();
      mMainHandler.postDelayed(this, VIEWPORT_POLL_MS);
    }
  };

  @Nullable private ClosureListener mClosureListener;
  private final NavSessionState.NavigationStateListener mNavListener =
      navigating -> mMainHandler.post(this::renderCachedSegments);
  // While sampling is off nothing ticks, so this keeps ageing out the drawn flow.
  private final Runnable mOffTick = new Runnable() {
    @Override
    public void run()
    {
      if (mSampling)
        return;
      expireIfStale(SystemClock.elapsedRealtime());
      if (!mStaleCleared)
        mMainHandler.postDelayed(this, 30_000L);
    }
  };
  private boolean mSampling;
  private boolean mWasLinked;
  private volatile boolean mFetchInFlight;
  private volatile long mFetchedTile = NO_TILE;
  private long mPendingTile = NO_TILE;
  private long mPendingSinceMs;
  private long mOutsideTileSinceMs;
  private volatile long mLastSuccessMs;
  private volatile boolean mStaleCleared;
  private long mLastRequestMs;
  private volatile long mNextRetryMs;
  private boolean mZoomCleared;
  private boolean mScreenCleared;
  private volatile boolean mDebugInjected;
  @NonNull private volatile List<ParsedSegment> mLastSegments = Collections.emptyList();
  private boolean mLayerDrawn;

  public MotoTrafficOverlay(@NonNull Context context)
  {
    this(context, null);
  }

  public MotoTrafficOverlay(@NonNull Context context, @Nullable MapSceneController mapScene)
  {
    mContext = context.getApplicationContext();
    mMapScene = mapScene;
  }

  public void setMapScene(@Nullable MapSceneController mapScene)
  {
    if (mMapScene != mapScene)
    {
      // A new scene starts empty: whatever was cached for the old one is gone.
      mFetchedTile = NO_TILE;
      mLastSuccessMs = 0;
      mLastSegments = Collections.emptyList();
      mLayerDrawn = false;
    }
    mMapScene = mapScene;
  }

  public static void setMenuScreenOpen(boolean open)
  {
    sMenuScreenOpen = open;
  }

  public void setClosureListener(@Nullable ClosureListener listener)
  {
    mClosureListener = listener;
  }

  public void setSampling(boolean sampling)
  {
    if (mSampling == sampling)
      return;
    mSampling = sampling;
    if (mSampling)
    {
      if (mParseExecutor.isShutdown() || mParseExecutor.isTerminated())
        mParseExecutor = Executors.newSingleThreadExecutor();
      mPendingTile = NO_TILE;
      mOutsideTileSinceMs = 0;
      mZoomCleared = false;
      mScreenCleared = false;
      mLastRequestMs = 0;
      mNextRetryMs = 0;
      mMainHandler.removeCallbacks(mOffTick);
      mMainHandler.post(mTick);
    }
    else
    {
      // Keep cached segments and mLastSuccessMs: a brief onStop/onStart must not wipe fresh data,
      // and expireIfStale() ages out whatever stays drawn (also when sampling resumes).
      mMainHandler.removeCallbacks(mTick);
      mMainHandler.removeCallbacks(mOffTick);
      mMainHandler.postDelayed(mOffTick, 30_000L);
    }
  }

  public boolean isSampling()
  {
    return mSampling;
  }

  public void attach()
  {
    NavSessionState.get().addNavigationStateListener(mNavListener);
    setSampling(true);
  }

  public void detach()
  {
    NavSessionState.get().removeNavigationStateListener(mNavListener);
    setSampling(false);
  }

  /// Drops the drawn flow when it is too old: at once if the phone link is switched off, after 5 min once the
  /// link is gone, or after 10 min without a fresh TomTom answer.
  private void expireIfStale(long now)
  {
    if (mStaleCleared)
      return;
    if (id.moto.nav.BuildConfig.DEBUG && mDebugInjected)
      return;
    boolean linkOff = !MotoSetup.isOn(mContext, MotoSetup.Feature.PHONE_LINK);
    long limit = MotoLinkServer.get(mContext).isLinked() ? TRAFFIC_STALE_MS : UNLINKED_STALE_MS;
    boolean old = mLastSuccessMs > 0 && now - mLastSuccessMs > limit;
    if (!linkOff && !old)
      return;
    mStaleCleared = true;
    mLastSuccessMs = 0;
    mFetchedTile = NO_TILE;
    mLastSegments = Collections.emptyList();
    mLayerDrawn = false;
    Log.i(TAG, "Traffic data expired (linkOff=" + linkOff + "), clearing overlay");
    clear();
  }

  private void checkViewport()
  {
    if (!mSampling || mFetchInFlight)
      return;

    if (sMenuScreenOpen)
    {
      mPendingTile = NO_TILE;
      mOutsideTileSinceMs = 0;
      if (!mScreenCleared)
      {
        mScreenCleared = true;
        clear();
      }
      return;
    }
    mScreenCleared = false;

    double[] center = viewportCenter();
    if (center == null)
    {
      Location loc = MotoGpsLocation.get(mContext);
      if (loc == null)
        return;
      center = new double[]{loc.getLatitude(), loc.getLongitude()};
    }

    if (isZoomedFarOut())
    {
      mPendingTile = NO_TILE;
      mOutsideTileSinceMs = 0;
      if (!mZoomCleared)
      {
        mZoomCleared = true;
        clear();
      }
      return;
    }
    mZoomCleared = false;
    if (id.moto.nav.BuildConfig.DEBUG && mDebugInjected)
    {
      if (!mLayerDrawn && !mLastSegments.isEmpty())
        renderCachedSegments();
      return;
    }

    long now = SystemClock.elapsedRealtime();
    long tile = tileKey(center[0], center[1]);
    if (tile == mFetchedTile)
    {
      mPendingTile = NO_TILE;
      mOutsideTileSinceMs = 0;
      if (!mLayerDrawn)
      {
        if (!mLastSegments.isEmpty() && now - mLastSuccessMs < REFRESH_INTERVAL_MS)
        {
          renderCachedSegments();
          return;
        }
        mFetchedTile = NO_TILE;
      }
      else
      {
        if (now - mLastSuccessMs >= REFRESH_INTERVAL_MS && now >= mNextRetryMs
            && now - mLastRequestMs >= MIN_REQUEST_INTERVAL_MS)
          fetchTile(center, tile);
        return;
      }
    }

    if (now < mNextRetryMs || now - mLastRequestMs < MIN_REQUEST_INTERVAL_MS)
      return;

    if (mOutsideTileSinceMs == 0)
      mOutsideTileSinceMs = now;
    else if (now - mOutsideTileSinceMs >= OUTSIDE_TILE_MAX_MS)
    {
      fetchTile(center, tile);
      return;
    }

    if (tile != mPendingTile)
    {
      mPendingTile = tile;
      mPendingSinceMs = now;
      return;
    }
    if (now - mPendingSinceMs >= TILE_STABLE_MS)
      fetchTile(center, tile);
  }

  public void injectDebugTrafficJson(@NonNull JSONObject root)
  {
    if (!id.moto.nav.BuildConfig.DEBUG)
      return;
    List<ParsedSegment> parsed = parseTomTomFlowSegments(root);
    double[] center = viewportCenter();
    if (center == null)
    {
      Location loc = MotoGpsLocation.get(mContext);
      if (loc != null)
        center = new double[]{loc.getLatitude(), loc.getLongitude()};
    }
    mDebugInjected = true;
    mFetchedTile = center != null ? tileKey(center[0], center[1]) : NO_TILE;
    mLastSuccessMs = SystemClock.elapsedRealtime();
    mStaleCleared = false;
    mNextRetryMs = 0;
    mLastSegments = parsed.isEmpty() ? Collections.emptyList() : new ArrayList<>(parsed);
    mMainHandler.post(this::renderCachedSegments);
  }

  private void fetchTile(double[] center, long tile)
  {
    mDebugInjected = false;
    mFetchInFlight = true;
    mPendingTile = NO_TILE;
    mOutsideTileSinceMs = 0;
    mLastRequestMs = SystemClock.elapsedRealtime();
    final long fetchStartedAt = mLastRequestMs;
    final List<ParsedSegment> collected = Collections.synchronizedList(new ArrayList<>());
    final int[] done = {0};
    MotoOnlineRelay.get(mContext).traffic(center[0], center[1], FLOW_ZOOM, (status, data) -> {
      boolean ok = MotoOnlineRelay.STATUS_OK.equalsIgnoreCase(status) && data != null;
      if (ok)
      {
        final JSONObject root = data;
        try
        {
          mParseExecutor.execute(() -> {
            collected.addAll(parseTomTomFlowSegments(root));
            finishTick(collected, done, 1, fetchStartedAt, tile, true);
          });
        }
        catch (java.util.concurrent.RejectedExecutionException e)
        {
          finishTick(collected, done, 1, fetchStartedAt, tile, false);
        }
      }
      else
      {
        finishTick(collected, done, 1, fetchStartedAt, tile, false);
      }
    });
  }

  private static long tileKey(double lat, double lon)
  {
    int n = 1 << FLOW_ZOOM;
    long x = (long) Math.floor((lon + 180.0) / 360.0 * n);
    double latR = Math.toRadians(Math.max(-85.0, Math.min(85.0, lat)));
    double y = (1.0 - Math.log(Math.tan(latR) + 1.0 / Math.cos(latR)) / Math.PI) / 2.0 * n;
    long yi = (long) Math.floor(y);
    x = Math.max(0, Math.min(n - 1, x));
    yi = Math.max(0, Math.min(n - 1, yi));
    return (x << 32) | (yi & 0xFFFFFFFFL);
  }

  private boolean isZoomedFarOut()
  {
    MapSceneController scene = mMapScene;
    if (scene == null)
      return false;
    double[] rect = scene.getViewportRect();
    if (rect == null || rect.length < 4)
      return false;
    return rect[3] - rect[1] > MAX_VIEWPORT_SPAN_DEG || rect[2] - rect[0] > MAX_VIEWPORT_SPAN_DEG;
  }

  @Nullable
  private double[] viewportCenter()
  {
    MapSceneController scene = mMapScene;
    if (scene == null)
      return null;
    double[] rect = scene.getViewportRect();
    if (rect != null && rect.length >= 4)
      return new double[]{(rect[0] + rect[2]) / 2.0, (rect[1] + rect[3]) / 2.0};
    double[] c = scene.getCameraCenter();
    return c != null && c.length >= 2 ? c : null;
  }

  private void finishTick(List<ParsedSegment> collected, int[] done, int total, long fetchStartedAt, long tile,
                          boolean okStatus)
  {
    synchronized (done)
    {
      if (++done[0] < total)
        return;
    }
    mFetchInFlight = false;
    if (!okStatus)
    {
      mNextRetryMs = SystemClock.elapsedRealtime() + BACKOFF_INTERVAL_MS;
      return;
    }
    mFetchedTile = tile;
    mLastSuccessMs = fetchStartedAt;
    mStaleCleared = false;
    mNextRetryMs = 0;
    mLastSegments = collected.isEmpty() ? Collections.emptyList() : new ArrayList<>(collected);
    mMainHandler.post(this::renderCachedSegments);
  }

  private void renderCachedSegments()
  {
    if (!mSampling)
      return;
    if (sMenuScreenOpen)
    {
      mScreenCleared = true;
      clear();
      return;
    }
    if (isZoomedFarOut())
    {
      mZoomCleared = true;
      clear();
      return;
    }
    List<ParsedSegment> segs = mLastSegments;
    if (segs.isEmpty())
    {
      clear();
      return;
    }

    MapSceneController scene = mMapScene;
    boolean navigating = NavSessionState.get().isNavigating();
    double[] route = NavSessionState.get().getActiveRouteLine();
    boolean hasRoute = route != null && route.length >= 4;

    if (!hasRoute)
    {
      if (scene != null)
        scene.clearRouteTraffic();
      if (navigating || !DRAW_WHEN_IDLE)
      {
        clear();
        return;
      }
      List<TrafficLayerRenderer.FlowSegment> idleFlow = new ArrayList<>(segs.size());
      for (ParsedSegment seg : segs)
      {
        if (seg.latLons.length >= 4)
          idleFlow.add(new TrafficLayerRenderer.FlowSegment(seg.level, seg.latLons));
      }
      if (idleFlow.isEmpty())
      {
        clear();
        return;
      }
      if (scene != null)
      {
        scene.getTrafficRenderer().setTrafficSegments(idleFlow);
        mLayerDrawn = true;
        mZoomCleared = false;
        mScreenCleared = false;
      }
      return;
    }

    // 1. Inline Google-Maps route traffic ahead of the rider, matched by <= 26 m AND same-direction bearing <= 55 deg.
    int startIdx = 0;
    if (navigating)
    {
      Location loc = MotoGpsLocation.get(mContext);
      if (loc != null)
      {
        int riderIdx = nearestRouteIndex(route, loc.getLatitude(), loc.getLongitude());
        if (riderIdx >= 0)
          startIdx = riderIdx;
      }
    }

    Map<Long, List<TomTomEdge>> edgeGrid = buildTomTomEdgeGrid(segs);
    List<TrafficLayerRenderer.FlowSegment> routeTrafficSpans = new ArrayList<>();
    ClosureListener listener = navigating ? mClosureListener : null;
    Set<String> closedNotified = listener != null ? new HashSet<>() : null;

    int runLevel = -1;
    List<Double> runCoords = new ArrayList<>();
    int routePairs = route.length / 2;
    for (int i = startIdx; i < routePairs - 1; i++)
    {
      double latA = route[i * 2];
      double lonA = route[i * 2 + 1];
      double latB = route[(i + 1) * 2];
      double lonB = route[(i + 1) * 2 + 1];
      double segLen = distanceMeters(latA, lonA, latB, lonB);
      if (segLen < 0.5)
        continue;
      double routeBearing = GeoMath.bearingDeg(latA, lonA, latB, lonB);
      int parts = Math.max(1, (int) Math.ceil(segLen / ROUTE_STEP_SUBDIVIDE_M));
      for (int p = 0; p < parts; p++)
      {
        double t0 = (double) p / parts;
        double t1 = (double) (p + 1) / parts;
        double sLat0 = latA + (latB - latA) * t0;
        double sLon0 = lonA + (lonB - lonA) * t0;
        double sLat1 = latA + (latB - latA) * t1;
        double sLon1 = lonA + (lonB - lonA) * t1;
        double mLat = (sLat0 + sLat1) * 0.5;
        double mLon = (sLon0 + sLon1) * 0.5;

        TomTomEdge match = findMatchingEdge(edgeGrid, mLat, mLon, routeBearing);
        int stepLevel = match != null ? match.level : LEVEL_FREE;
        if (match != null && match.level == LEVEL_CLOSED && listener != null && closedNotified != null
            && closedNotified.add(match.segId))
        {
          listener.onRoadClosed(match.segId, mLat, mLon);
        }

        if (stepLevel >= LEVEL_SLOW)
        {
          if (stepLevel == runLevel && !runCoords.isEmpty())
          {
            runCoords.add(sLat1);
            runCoords.add(sLon1);
          }
          else
          {
            flushTrafficSpan(routeTrafficSpans, runLevel, runCoords);
            runLevel = stepLevel;
            runCoords.clear();
            runCoords.add(sLat0);
            runCoords.add(sLon0);
            runCoords.add(sLat1);
            runCoords.add(sLon1);
          }
        }
        else if (runLevel >= LEVEL_SLOW)
        {
          flushTrafficSpan(routeTrafficSpans, runLevel, runCoords);
          runLevel = -1;
          runCoords.clear();
        }
      }
    }
    flushTrafficSpan(routeTrafficSpans, runLevel, runCoords);

    // 2. Ambient surrounding traffic (> 22 m outside the active route polyline so opposite lanes never bleed under the
    //    blue route casing; within 350 m corridor while navigating, all viewport roads while planning).
    List<TrafficLayerRenderer.FlowSegment> ambientFlow = buildAmbientSegmentsOutsideRoute(segs, route, navigating);

    if (scene != null)
    {
      scene.setRouteTrafficSegments(routeTrafficSpans);
      scene.getTrafficRenderer().setTrafficSegments(ambientFlow);
      mLayerDrawn = true;
      mZoomCleared = false;
      mScreenCleared = false;
    }
  }

  private static void flushTrafficSpan(@NonNull List<TrafficLayerRenderer.FlowSegment> out, int level,
                                       @NonNull List<Double> coords)
  {
    if (level < LEVEL_SLOW || coords.size() < 4)
      return;
    double[] flat = new double[coords.size()];
    for (int i = 0; i < coords.size(); i++)
      flat[i] = coords.get(i);
    out.add(new TrafficLayerRenderer.FlowSegment(level, flat));
  }

  private static final class TomTomEdge
  {
    @NonNull final String segId;
    final int level;
    final double aLat;
    final double aLon;
    final double bLat;
    final double bLon;
    final double bearingDeg;

    TomTomEdge(@NonNull String segId, int level, double aLat, double aLon, double bLat, double bLon, double bearingDeg)
    {
      this.segId = segId;
      this.level = level;
      this.aLat = aLat;
      this.aLon = aLon;
      this.bLat = bLat;
      this.bLon = bLon;
      this.bearingDeg = bearingDeg;
    }
  }

  @NonNull
  private static Map<Long, List<TomTomEdge>> buildTomTomEdgeGrid(@NonNull List<ParsedSegment> segments)
  {
    Map<Long, List<TomTomEdge>> grid = new HashMap<>();
    for (ParsedSegment seg : segments)
    {
      double[] ll = seg.latLons;
      for (int i = 0; i + 3 < ll.length; i += 2)
      {
        double aLat = ll[i];
        double aLon = ll[i + 1];
        double bLat = ll[i + 2];
        double bLon = ll[i + 3];
        if (distanceMeters(aLat, aLon, bLat, bLon) < 0.5)
          continue;
        TomTomEdge edge = new TomTomEdge(seg.id, seg.level, aLat, aLon, bLat, bLon,
                                         GeoMath.bearingDeg(aLat, aLon, bLat, bLon));
        long minCx = (long) Math.floor((Math.min(aLat, bLat) - GRID_MARGIN_DEG) / GRID_CELL_DEG);
        long maxCx = (long) Math.floor((Math.max(aLat, bLat) + GRID_MARGIN_DEG) / GRID_CELL_DEG);
        long minCy = (long) Math.floor((Math.min(aLon, bLon) - GRID_MARGIN_DEG) / GRID_CELL_DEG);
        long maxCy = (long) Math.floor((Math.max(aLon, bLon) + GRID_MARGIN_DEG) / GRID_CELL_DEG);
        for (long cx = minCx; cx <= maxCx; cx++)
          for (long cy = minCy; cy <= maxCy; cy++)
            grid.computeIfAbsent(cellKey(cx, cy), k -> new ArrayList<>()).add(edge);
      }
    }
    return grid;
  }

  @Nullable
  private static TomTomEdge findMatchingEdge(@NonNull Map<Long, List<TomTomEdge>> grid,
                                             double lat, double lon, double routeBearing)
  {
    List<TomTomEdge> candidates = grid.get(cellKey(lat, lon));
    if (candidates == null || candidates.isEmpty())
      return null;
    TomTomEdge best = null;
    double bestScore = Double.MAX_VALUE;
    for (TomTomEdge e : candidates)
    {
      if (angularDiffDeg(routeBearing, e.bearingDeg) > ROUTE_MATCH_MAX_ANGLE_DEG)
        continue;
      double dist = pointToSegmentMeters(lat, lon, e.aLat, e.aLon, e.bLat, e.bLon);
      if (dist > ROUTE_MATCH_MAX_M)
        continue;
      // Prefer closer sub-edge; slight tie-break toward higher congestion when two adjacent sub-edges meet within 2.5m.
      double score = dist - e.level * 0.6;
      if (score < bestScore)
      {
        bestScore = score;
        best = e;
      }
    }
    return best;
  }

  @NonNull
  private static List<TrafficLayerRenderer.FlowSegment> buildAmbientSegmentsOutsideRoute(
      @NonNull List<ParsedSegment> segments, @NonNull double[] route, boolean navigating)
  {
    // Index dense (~15 m) samples of the active route into ~220 m cells (3x3 cell lookup covers up to ~440 m >= 350 m).
    Map<Long, List<double[]>> routeGrid = new HashMap<>();
    int pairs = route.length / 2;
    for (int i = 0; i < pairs - 1; i++)
    {
      double latA = route[i * 2];
      double lonA = route[i * 2 + 1];
      double latB = route[(i + 1) * 2];
      double lonB = route[(i + 1) * 2 + 1];
      double len = distanceMeters(latA, lonA, latB, lonB);
      int steps = Math.max(1, (int) Math.ceil(len / 15.0));
      for (int s = 0; s < steps; s++)
      {
        double t = (double) s / steps;
        double lat = latA + (latB - latA) * t;
        double lon = lonA + (lonB - lonA) * t;
        routeGrid.computeIfAbsent(cellKey(lat, lon), k -> new ArrayList<>()).add(new double[]{lat, lon});
      }
    }
    if (pairs > 0)
    {
      double endLat = route[(pairs - 1) * 2];
      double endLon = route[(pairs - 1) * 2 + 1];
      routeGrid.computeIfAbsent(cellKey(endLat, endLon), k -> new ArrayList<>()).add(new double[]{endLat, endLon});
    }

    List<TrafficLayerRenderer.FlowSegment> out = new ArrayList<>();
    List<Double> run = new ArrayList<>();
    for (ParsedSegment seg : segments)
    {
      double[] ll = seg.latLons;
      if (ll.length < 4)
        continue;
      run.clear();
      for (int i = 0; i + 3 < ll.length; i += 2)
      {
        double aLat = ll[i];
        double aLon = ll[i + 1];
        double bLat = ll[i + 2];
        double bLon = ll[i + 3];
        double mLat = (aLat + bLat) * 0.5;
        double mLon = (aLon + bLon) * 0.5;
        double dMid = minRouteSampleDistance(routeGrid, mLat, mLon);
        double dA = minRouteSampleDistance(routeGrid, aLat, aLon);
        double dB = minRouteSampleDistance(routeGrid, bLat, bLon);
        double minD = Math.min(dMid, Math.min(dA, dB));
        boolean outsideRoute = minD > ROUTE_AMBIENT_MASK_M;
        boolean insideCorridor = !navigating || minD <= AMBIENT_NAV_CORRIDOR_M;
        if (outsideRoute && insideCorridor)
        {
          if (run.isEmpty())
          {
            run.add(aLat);
            run.add(aLon);
          }
          run.add(bLat);
          run.add(bLon);
        }
        else if (run.size() >= 4)
        {
          out.add(new TrafficLayerRenderer.FlowSegment(seg.level, toArray(run)));
          run.clear();
        }
        else
        {
          run.clear();
        }
      }
      if (run.size() >= 4)
        out.add(new TrafficLayerRenderer.FlowSegment(seg.level, toArray(run)));
    }
    return out;
  }

  @NonNull
  private static double[] toArray(@NonNull List<Double> list)
  {
    double[] arr = new double[list.size()];
    for (int i = 0; i < list.size(); i++)
      arr[i] = list.get(i);
    return arr;
  }

  private static double minRouteSampleDistance(@NonNull Map<Long, List<double[]>> routeGrid, double lat, double lon)
  {
    long cx = (long) Math.floor(lat / GRID_CELL_DEG);
    long cy = (long) Math.floor(lon / GRID_CELL_DEG);
    double best = Double.MAX_VALUE;
    for (long dx = -2; dx <= 2; dx++)
    {
      for (long dy = -2; dy <= 2; dy++)
      {
        List<double[]> pts = routeGrid.get(cellKey(cx + dx, cy + dy));
        if (pts == null)
          continue;
        for (double[] pt : pts)
        {
          double d = distanceMeters(lat, lon, pt[0], pt[1]);
          if (d < best)
            best = d;
        }
      }
    }
    return best;
  }

  private static double angularDiffDeg(double a, double b)
  {
    double d = Math.abs(a - b) % 360.0;
    return d > 180.0 ? 360.0 - d : d;
  }

  private static double pointToSegmentMeters(double pLat, double pLon,
                                             double aLat, double aLon, double bLat, double bLon)
  {
    double cosLat = Math.cos(Math.toRadians((aLat + bLat) * 0.5));
    double kx = 111_320.0 * cosLat;
    double ky = 110_540.0;
    double px = (pLon - aLon) * kx;
    double py = (pLat - aLat) * ky;
    double dx = (bLon - aLon) * kx;
    double dy = (bLat - aLat) * ky;
    double len2 = dx * dx + dy * dy;
    double t = len2 <= 1e-9 ? 0.0 : Math.max(0.0, Math.min(1.0, (px * dx + py * dy) / len2));
    return Math.hypot(px - t * dx, py - t * dy);
  }

  private static int nearestRouteIndex(double[] route, double lat, double lon)
  {
    int pairs = route.length / 2;
    int step = Math.max(1, pairs / 400);
    int bestIdx = -1;
    double best = Double.MAX_VALUE;
    for (int i = 0; i < pairs; i += step)
    {
      double d = distanceMeters(lat, lon, route[i * 2], route[i * 2 + 1]);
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
        double d = distanceMeters(lat, lon, route[i * 2], route[i * 2 + 1]);
        if (d < best)
        {
          best = d;
          bestIdx = i;
        }
      }
    }
    return bestIdx;
  }

  private static long cellKey(double lat, double lon)
  {
    return cellKey((long) Math.floor(lat / GRID_CELL_DEG), (long) Math.floor(lon / GRID_CELL_DEG));
  }

  private static long cellKey(long cellLat, long cellLon)
  {
    return (cellLat << 32) | (cellLon & 0xFFFFFFFFL);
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

  public void clear()
  {
    Runnable r = () -> {
      mLayerDrawn = false;
      MapSceneController scene = mMapScene;
      if (scene != null)
      {
        scene.getTrafficRenderer().clearTraffic();
        scene.clearRouteTraffic();
      }
    };
    if (Looper.myLooper() == Looper.getMainLooper())
      r.run();
    else
      mMainHandler.post(r);
  }

  public void shutdown()
  {
    detach();
    mDebugInjected = false;
    mLastSegments = Collections.emptyList();
    mLayerDrawn = false;
    mMainHandler.removeCallbacksAndMessages(null);
    clear();
    mParseExecutor.shutdownNow();
  }

  private static List<ParsedSegment> parseTomTomFlowSegments(@NonNull JSONObject root)
  {
    List<ParsedSegment> out = new ArrayList<>();
    try
    {
      JSONArray segs = root.optJSONArray("segments");
      if (segs != null)
      {
        for (int i = 0; i < segs.length(); i++)
        {
          JSONObject s = segs.optJSONObject(i);
          if (s == null)
            continue;
          boolean closure = s.optBoolean("roadClosure", false);
          int level = s.has("level")
                        ? clampLevel(s.optInt("level", 0), closure)
                        : computeLevel(s.optDouble("currentSpeed", -1), s.optDouble("freeFlowSpeed", -1), closure);
          if (level < 0)
            continue;
          double[] flat = parseLatLons(s.opt("latLons"));
          if (flat == null || flat.length < 4)
            continue;
          out.add(new ParsedSegment("tile_" + flat[0] + "_" + flat[1], flat, level));
        }
        return out;
      }

      JSONObject data = root.optJSONObject("flowSegmentData");
      if (data == null)
        return out;
      boolean roadClosure = data.optBoolean("roadClosure", false);
      int level = computeLevel(data.optDouble("currentSpeed", -1), data.optDouble("freeFlowSpeed", -1), roadClosure);
      if (level < 0)
        return out;
      JSONObject coordsObj = data.optJSONObject("coordinates");
      if (coordsObj == null)
        return out;
      JSONArray coords = coordsObj.optJSONArray("coordinate");
      if (coords == null || coords.length() < 2)
        return out;
      double[] flatLatLons = new double[coords.length() * 2];
      for (int i = 0; i < coords.length(); i++)
      {
        JSONObject p = coords.optJSONObject(i);
        if (p == null)
          return out;
        flatLatLons[i * 2] = p.getDouble("latitude");
        flatLatLons[i * 2 + 1] = p.getDouble("longitude");
      }
      String frc = data.optString("frc", "seg");
      out.add(new ParsedSegment(frc + "_" + flatLatLons[0] + "_" + flatLatLons[1], flatLatLons, level));
    }
    catch (Exception e)
    {
      Log.e(TAG, "Gagal parse JSON TomTom flowSegmentData", e);
    }
    return out;
  }

  @Nullable
  private static double[] parseLatLons(@Nullable Object raw)
  {
    if (raw instanceof JSONArray)
    {
      JSONArray arr = (JSONArray) raw;
      if (arr.length() < 4)
        return null;
      double[] flat = new double[arr.length()];
      for (int i = 0; i < arr.length(); i++)
      {
        double v = arr.optDouble(i, Double.NaN);
        if (Double.isNaN(v))
          return null;
        flat[i] = v;
      }
      return flat;
    }
    if (raw instanceof String)
    {
      String latLonsStr = ((String) raw).trim();
      if (latLonsStr.isEmpty())
        return null;
      String[] parts = latLonsStr.split(",");
      if (parts.length < 4)
        return null;
      double[] flat = new double[parts.length];
      for (int i = 0; i < parts.length; i++)
      {
        try
        {
          flat[i] = Double.parseDouble(parts[i].trim());
        }
        catch (NumberFormatException nfe)
        {
          return null;
        }
      }
      return flat;
    }
    return null;
  }

  private static int clampLevel(int level, boolean roadClosure)
  {
    if (roadClosure)
      return LEVEL_CLOSED;
    return Math.max(LEVEL_FREE, Math.min(LEVEL_CLOSED, level));
  }

  private static int computeLevel(double currentSpeed, double freeFlowSpeed, boolean roadClosure)
  {
    if (roadClosure)
      return LEVEL_CLOSED;
    if (currentSpeed < 0 || freeFlowSpeed <= 0)
      return -1;
    double ratio = currentSpeed / freeFlowSpeed;
    if (ratio < 0.35)
      return LEVEL_JAM;
    if (ratio < 0.70)
      return LEVEL_SLOW;
    return LEVEL_FREE;
  }

  private static final class ParsedSegment
  {
    final String id;
    final double[] latLons;
    final int level;

    ParsedSegment(String id, double[] latLons, int level)
    {
      this.id = id;
      this.latLons = latLons;
      this.level = level;
    }
  }
}
