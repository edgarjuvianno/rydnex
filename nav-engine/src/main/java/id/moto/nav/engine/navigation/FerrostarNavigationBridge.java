package id.moto.nav.engine.navigation;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import id.moto.nav.engine.routing.MotoCostingProfile;
import id.moto.nav.engine.routing.RouteOption;
import id.moto.nav.engine.routing.ValhallaOfflineRouter;
import id.moto.nav.engine.util.GeoMath;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/// Turn-by-turn controller. Ferrostar (Rust core via {@link FerrostarEngine}) owns snapping, step progression
/// and deviation detection; this class adds the offline reroute policy (> 35 m off-route, heading-aware Valhalla
/// request), speed limit, sharp-bend scan, intermediate stop distance and publishes thread-safe {@link NavSnapshot}s.
/// Listener callbacks arrive on internal worker threads - post to the UI thread yourself.
public final class FerrostarNavigationBridge
{
  public static final double OFF_ROUTE_THRESHOLD_M = 35.0;
  private static final long REROUTE_COOLDOWN_MS = 5000;
  private static final double STOP_REACHED_M = 60.0;

  public interface Listener
  {
    void onSnapshot(@NonNull NavSnapshot snapshot);

    /// New active route after an offline reroute (index 0 is the active one).
    void onRouteChanged(@NonNull List<RouteOption> options);

    /// Text for TTS (Ferrostar spoken instruction, sharp-bend warning, reroute notice).
    void onSpeak(@NonNull String text);

    void onArrived(@NonNull NavSnapshot snapshot);
  }

  private final ExecutorService mNav = Executors.newSingleThreadExecutor(r -> new Thread(r, "ferrostar-nav"));
  private final ExecutorService mReroute = Executors.newSingleThreadExecutor(r -> new Thread(r, "ferrostar-reroute"));
  private final Object mLock = new Object();

  @Nullable private Listener mListener;
  @Nullable private FerrostarEngine mEngine;
  @Nullable private SharpBendScanner mScanner;
  private boolean mEngineStarted;
  private MotoCostingProfile mProfile = MotoCostingProfile.FASTEST;
  private List<double[]> mStops = new ArrayList<>();
  private int mNextStop = 1;
  private boolean mRerouting;
  private boolean mPendingRerouteAnnouncement;
  private boolean mHasLastFix;
  private double mLastLat;
  private double mLastLon;
  private double mLastSpeedMps;
  private double mLastCourseDeg;
  private double mLastAccuracyM;
  private double mLockedCourseDeg = -1.0;
  private boolean mHasCourseAnchor;
  private double mCourseAnchorLat;
  private double mCourseAnchorLon;
  private long mLastRerouteMs;
  private int mRerouteCount;
  private int mOffRouteStreak;
  private int mConsecutiveReroutes;
  private boolean mFinished;
  private volatile boolean mStopped;
  private volatile NavSnapshot mLatest = NavSnapshot.idle();

  public void setListener(@Nullable Listener listener)
  {
    mListener = listener;
  }

  @NonNull
  public NavSnapshot latest()
  {
    return mLatest;
  }

  /// Starts navigation on alternate {@code index} of {@code options} (all from one Valhalla response).
  public void start(@NonNull List<RouteOption> options, int index, @NonNull MotoCostingProfile profile)
  {
    synchronized (mLock)
    {
      closeEngineLocked();
      mProfile = profile;
      mRerouteCount = 0;
      mOffRouteStreak = 0;
      mConsecutiveReroutes = 0;
      mRerouting = false;
      mPendingRerouteAnnouncement = false;
      mHasLastFix = false;
      mLockedCourseDeg = -1.0;
      mHasCourseAnchor = false;
      mFinished = false;
      mStopped = false;
      mEngine = ValhallaRouteAdapter.createEngine(options, index, OFF_ROUTE_THRESHOLD_M);
      bindRouteLocked();
    }
  }

  private void bindRouteLocked()
  {
    FerrostarEngine e = mEngine;
    if (e == null)
      return;
    mScanner = new SharpBendScanner(e.geometry(), e.maneuverPoints());
    mStops = new ArrayList<>(e.waypoints());
    mNextStop = Math.min(1, mStops.size());
    mEngineStarted = false;
    mLockedCourseDeg = -1.0;
    mHasCourseAnchor = false;
  }

  /// Feed every GPS / simulated fix (any thread).
  public void onLocation(double lat, double lon, double speedMps, double courseDeg, double accuracyM, long timeMs)
  {
    if (mStopped)
      return;
    try
    {
      mNav.execute(() -> process(lat, lon, speedMps, courseDeg, accuracyM, timeMs));
    }
    catch (java.util.concurrent.RejectedExecutionException ignored)
    {
    }
  }

  private void process(double lat, double lon, double speedMps, double courseDeg, double accuracyM, long timeMs)
  {
    NavSnapshot snap;
    Listener listener = mListener;
    boolean arrived = false;
    boolean triggerReroute = false;
    String speak = null;
    synchronized (mLock)
    {
      FerrostarEngine engine = mEngine;
      if (engine == null || mFinished)
        return;
      mLastLat = lat;
      mLastLon = lon;
      mLastSpeedMps = speedMps;
      mLastCourseDeg = courseDeg;
      mLastAccuracyM = accuracyM;
      mHasLastFix = true;
      try
      {
        NavSnapshot raw = mEngineStarted ? engine.update(lat, lon, speedMps, courseDeg, accuracyM, timeMs)
                                         : engine.start(lat, lon, speedMps, courseDeg, accuracyM, timeMs);
        mEngineStarted = true;
        boolean pendingRerouteAck = mPendingRerouteAnnouncement;
        mPendingRerouteAnnouncement = false;
        NavSnapshot.Builder b = raw.toBuilder();
        b.rerouteCount = mRerouteCount;
        double posLat = raw.snappedLat != 0 ? raw.snappedLat : lat;
        double posLon = raw.snappedLon != 0 ? raw.snappedLon : lon;
        if (mLockedCourseDeg < 0.0 && raw.courseDeg >= 0.0)
        {
          mLockedCourseDeg = raw.courseDeg;
          mCourseAnchorLat = posLat;
          mCourseAnchorLon = posLon;
          mHasCourseAnchor = true;
        }
        else if (speedMps >= 2.0 && raw.courseDeg >= 0.0)
        {
          double movedM = mHasCourseAnchor
              ? GeoMath.haversineMeters(mCourseAnchorLat, mCourseAnchorLon, posLat, posLon)
              : Double.MAX_VALUE;
          double jumpDeg = angularDiffDeg(raw.courseDeg, mLockedCourseDeg);
          boolean allowCourseUpdate;
          if (jumpDeg > 35.0)
          {
            boolean vehicleAligned = courseDeg >= 0.0 && angularDiffDeg(courseDeg, raw.courseDeg) <= 45.0;
            allowCourseUpdate = vehicleAligned || movedM >= 16.0;
          }
          else
          {
            allowCourseUpdate = movedM >= 4.5;
          }
          if (allowCourseUpdate)
          {
            mLockedCourseDeg = raw.courseDeg;
            mCourseAnchorLat = posLat;
            mCourseAnchorLon = posLon;
            mHasCourseAnchor = true;
          }
        }
        if (mLockedCourseDeg >= 0.0)
          b.courseDeg = mLockedCourseDeg;
        if (raw.state == NavSnapshot.State.NAVIGATING || raw.state == NavSnapshot.State.OFF_ROUTE)
        {
          b.speedLimitKmh = SpeedLimitLookup.fromAnnotation(raw.annotationJson);
          if (raw.state == NavSnapshot.State.NAVIGATING && mScanner != null)
          {
            SharpBendScanner.Warning w = mScanner.scan(raw.snappedLat, raw.snappedLon, speedMps, timeMs);
            if (w != null)
            {
              b.sharpBend = w.text;
              speak = w.text;
            }
          }
          updateNextStop(raw.snappedLat, raw.snappedLon);
          b.distanceToNextStopM = distanceToNextStop(raw.snappedLat, raw.snappedLon);
        }
        if (raw.state == NavSnapshot.State.NAVIGATING)
        {
          mOffRouteStreak = 0;
          mConsecutiveReroutes = 0;
        }
        if (raw.state == NavSnapshot.State.OFF_ROUTE)
        {
          mOffRouteStreak++;
          long now = System.currentTimeMillis();
          long cooldown = Math.min(60_000L, REROUTE_COOLDOWN_MS << Math.min(4, mConsecutiveReroutes));
          if (!mRerouting && mOffRouteStreak >= 2 && now - mLastRerouteMs >= cooldown)
          {
            mRerouting = true;
            mLastRerouteMs = now;
            mConsecutiveReroutes++;
            triggerReroute = true;
          }
          if (mRerouting)
            b.state = NavSnapshot.State.REROUTING;
        }
        if (raw.state == NavSnapshot.State.ARRIVED)
        {
          mFinished = true;
          arrived = true;
        }
        if (raw.spokenText != null && speak == null)
          speak = raw.spokenText;
        if (pendingRerouteAck && raw.spokenText == null && speak == null)
          speak = "Route recalculated";
        snap = b.build();
        mLatest = snap;
      }
      catch (Exception e)
      {
        android.util.Log.e("FerrostarBridge", "navigation update failed", e);
        return;
      }
    }
    if (listener != null)
    {
      listener.onSnapshot(snap);
      if (speak != null)
        listener.onSpeak(speak);
      if (arrived)
        listener.onArrived(snap);
    }
    if (triggerReroute)
      startReroute(lat, lon, courseDeg);
  }

  private void updateNextStop(double lat, double lon)
  {
    while (mNextStop < mStops.size() - 1
           && GeoMath.haversineMeters(lat, lon, mStops.get(mNextStop)[0], mStops.get(mNextStop)[1]) < STOP_REACHED_M)
      mNextStop++;
  }

  private double distanceToNextStop(double lat, double lon)
  {
    if (mNextStop >= mStops.size())
      return -1;
    double[] s = mStops.get(mNextStop);
    return GeoMath.haversineMeters(lat, lon, s[0], s[1]);
  }

  /// T3.2: offline Valhalla request from the current fix with the rider's heading (+/-60 deg tolerance so the
  /// engine never demands a sudden U-turn), through the remaining stops to the destination.
  private void startReroute(double lat, double lon, double courseDeg)
  {
    final List<ValhallaOfflineRouter.LatLon> pts = new ArrayList<>();
    final MotoCostingProfile profile;
    synchronized (mLock)
    {
      profile = mProfile;
      pts.add(new ValhallaOfflineRouter.LatLon(lat, lon));
      for (int i = mNextStop; i < mStops.size(); i++)
        pts.add(new ValhallaOfflineRouter.LatLon(mStops.get(i)[0], mStops.get(i)[1]));
    }
    if (pts.size() < 2 || mStopped)
    {
      synchronized (mLock) { mRerouting = false; }
      return;
    }
    try
    {
      mReroute.execute(() -> {
      long t0 = System.currentTimeMillis();
      List<RouteOption> options = ValhallaOfflineRouter.route(pts, profile, courseDeg);
      android.util.Log.i("FerrostarBridge", "offline reroute: routes=" + options.size() + " ms="
                                                 + (System.currentTimeMillis() - t0) + " heading=" + courseDeg);
      Listener listener = mListener;
      boolean failedNoRoute = false;
      boolean hasSeed = false;
      double seedLat = 0;
      double seedLon = 0;
      double seedSpeed = 0;
      double seedCourse = -1;
      double seedAcc = 10;
      synchronized (mLock)
      {
        if (mFinished || mEngine == null)
          return;
        if (options.isEmpty() || options.get(0).responseJson == null)
        {
          mRerouting = false;  // retry after the cooldown
          failedNoRoute = true;
        }
        else
        {
          try
          {
            FerrostarEngine nextEngine = ValhallaRouteAdapter.createEngine(options, 0, OFF_ROUTE_THRESHOLD_M);
            hasSeed = mHasLastFix;
            seedLat = mLastLat;
            seedLon = mLastLon;
            seedSpeed = mLastSpeedMps;
            seedCourse = mLastCourseDeg;
            seedAcc = mLastAccuracyM;
            closeEngineLocked();
            mEngine = nextEngine;
            bindRouteLocked();
            mPendingRerouteAnnouncement = true;
            mRerouteCount++;
            mRerouting = false;
          }
          catch (Exception e)
          {
            android.util.Log.e("FerrostarBridge", "reroute adopt failed", e);
            mRerouting = false;
            failedNoRoute = true;
          }
        }
      }
      if (failedNoRoute)
      {
        if (listener != null)
          listener.onSpeak("Rerouting");
        return;
      }
      if (listener != null)
        listener.onRouteChanged(options);
      if (hasSeed)
        onLocation(seedLat, seedLon, seedSpeed, seedCourse, seedAcc, System.currentTimeMillis());
      });
    }
    catch (java.util.concurrent.RejectedExecutionException e)
    {
      synchronized (mLock) { mRerouting = false; }
    }
  }

  public void advanceToNextStep()
  {
    if (mStopped)
      return;
    try
    {
      mNav.execute(() -> {
        synchronized (mLock)
        {
          if (mEngine != null && mEngineStarted)
            mLatest = mEngine.advanceToNextStep();
        }
      });
    }
    catch (java.util.concurrent.RejectedExecutionException ignored)
    {
    }
  }

  public void stop()
  {
    mStopped = true;
    synchronized (mLock)
    {
      mFinished = true;
      closeEngineLocked();
      mLatest = NavSnapshot.idle();
    }
    mListener = null;
    mNav.shutdownNow();
    mReroute.shutdownNow();
  }

  private void closeEngineLocked()
  {
    if (mEngine != null)
    {
      try
      {
        mEngine.close();
      }
      catch (Exception ignored)
      {
      }
      mEngine = null;
    }
    mScanner = null;
    mPendingRerouteAnnouncement = false;
    mHasLastFix = false;
    mLockedCourseDeg = -1.0;
    mHasCourseAnchor = false;
  }

  private static double angularDiffDeg(double a, double b)
  {
    double d = Math.abs(a - b) % 360.0;
    return d > 180.0 ? 360.0 - d : d;
  }
}
