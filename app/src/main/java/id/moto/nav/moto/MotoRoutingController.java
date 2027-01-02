package id.moto.nav.moto;

import android.content.Context;
import android.location.Location;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import id.moto.nav.engine.map.MapSceneController;
import id.moto.nav.engine.map.NavSessionState;
import id.moto.nav.engine.navigation.FerrostarNavigationBridge;
import id.moto.nav.engine.navigation.NavSnapshot;
import id.moto.nav.engine.packs.IslandPackManager;
import id.moto.nav.engine.routing.MotoCostingProfile;
import id.moto.nav.engine.routing.RouteMarkData;
import id.moto.nav.engine.routing.RouteMarkType;
import id.moto.nav.engine.routing.RouteOption;
import id.moto.nav.engine.routing.ValhallaEngine;
import id.moto.nav.engine.routing.ValhallaOfflineRouter;
import id.moto.nav.engine.util.GeoMath;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/// Cockpit routing & turn-by-turn coordinator over ValhallaOfflineRouter, RouteLayerRenderer,
/// FerrostarNavigationBridge, and NavSessionState.
public final class MotoRoutingController
{
  private static final String TAG = "MotoRouting";
  private static final int MAX_ROUTE_POINTS = 25;
  private static final double STOP_PASSED_M = 60.0;
  private static final Pattern EXIT_NUM_PATTERN = Pattern.compile("(\\d+)(?:st|nd|rd|th)\\s+exit");

  public enum BuildState { NONE, BUILDING, BUILT, ERROR }

  private static final class StopMark
  {
    @NonNull String title;
    @NonNull String subtitle;
    double lat;
    double lon;
    @NonNull String symbol;
    boolean passed;

    StopMark(@NonNull String title, @NonNull String subtitle, double lat, double lon, @NonNull String symbol)
    {
      this.title = title;
      this.subtitle = subtitle;
      this.lat = lat;
      this.lon = lon;
      this.symbol = symbol;
    }
  }

  private static final class BuildWaiter
  {
    final Consumer<Boolean> callback;
    int attachedGen;

    BuildWaiter(@NonNull Consumer<Boolean> callback)
    {
      this.callback = callback;
    }
  }

  private static final MotoRoutingController INSTANCE = new MotoRoutingController();

  private final Handler mMain = new Handler(Looper.getMainLooper());
  private final ExecutorService mExec = Executors.newSingleThreadExecutor(r -> new Thread(r, "moto-routing"));
  private final AtomicInteger mBuildGen = new AtomicInteger();
  private final List<BuildWaiter> mBuildWaiters = new ArrayList<>();

  @Nullable private Context mContext;
  @Nullable private MapSceneController mMapScene;
  @Nullable private MotoMapObject mStartPoint;
  private final List<StopMark> mStops = new ArrayList<>();
  @Nullable private MotoMapObject mEndPoint;
  @NonNull private MotoCostingProfile mProfile =
      id.moto.nav.BuildConfig.MOTO_CAR ? MotoCostingProfile.CAR_TOLL : MotoCostingProfile.FASTEST;
  @NonNull private List<RouteOption> mRouteOptions = Collections.emptyList();
  private int mActiveRouteIndex;
  @NonNull private BuildState mBuildState = BuildState.NONE;
  private boolean mPlanning;
  private volatile boolean mNavigating;
  private boolean mMotoAutoStart;
  @Nullable private MotoRoutingInfo mCachedInfo;
  @Nullable private FerrostarNavigationBridge mBridge;
  @Nullable private Runnable mOnNavStopped;
  private double mRiderLat = Double.NaN;
  private double mRiderLon = Double.NaN;
  private boolean mHasSeededNavFix;
  private double mLastNavLat = Double.NaN;
  private double mLastNavLon = Double.NaN;
  private boolean mHasPrevRawFix;
  private double mPrevRawLat = Double.NaN;
  private double mPrevRawLon = Double.NaN;
  private long mPrevRawTimeMs;
  private int mMovingStreak;
  private double mStreakStartLat = Double.NaN;
  private double mStreakStartLon = Double.NaN;
  private double mPrevMoveBearing = -1.0;

  private MotoRoutingController() {}

  @NonNull
  public static MotoRoutingController get()
  {
    return INSTANCE;
  }

  public void setOnNavigationStopped(@Nullable Runnable listener)
  {
    mOnNavStopped = listener;
  }

  public void attach(@NonNull Context context, @NonNull MapSceneController mapScene)
  {
    mContext = context.getApplicationContext();
    mMapScene = mapScene;
    mapScene.setRouteSelectListener((index, route) -> mMain.post(() -> onMapRouteSelected(index)));
  }

  @NonNull
  public MotoCostingProfile getProfile()
  {
    return mProfile;
  }

  /// Switches motorcycle costing profile ([Fast | Touring | ADV], all No-Toll) and rebuilds offline route.
  public void setProfile(@NonNull MotoCostingProfile profile)
  {
    if (mProfile == profile && mBuildState == BuildState.BUILT)
      return;
    mProfile = profile;
    if (mEndPoint != null && !mNavigating)
      checkAndBuildRoute();
  }

  @NonNull
  public List<RouteOption> getRouteOptions()
  {
    return mRouteOptions;
  }

  public int getActiveRouteIndex()
  {
    return mActiveRouteIndex;
  }

  /// Instantly swaps active alternate route in panel & RouteLayerRenderer without recomputing.
  public void setActiveRouteIndex(int index)
  {
    if (index < 0 || index >= mRouteOptions.size() || index == mActiveRouteIndex)
      return;
    mActiveRouteIndex = index;
    RouteOption opt = mRouteOptions.get(index);
    mCachedInfo = infoFromOption(opt);
    NavSessionState.get().setActiveRoute(opt);
    if (mMapScene != null)
      mMapScene.setActiveRouteIndex(index, false);
    MotoBar.onRoutePlanChanged();
  }

  private void onMapRouteSelected(int index)
  {
    if (index < 0 || index >= mRouteOptions.size() || index == mActiveRouteIndex)
      return;
    mActiveRouteIndex = index;
    RouteOption opt = mRouteOptions.get(index);
    mCachedInfo = infoFromOption(opt);
    NavSessionState.get().setActiveRoute(opt);
    MotoBar.onRoutePlanChanged();
  }

  public boolean isNavigating()
  {
    return mNavigating;
  }

  public boolean isPlanning()
  {
    return mPlanning && !mNavigating;
  }

  public boolean isVehicleRouterType()
  {
    return true;
  }

  @NonNull
  public BuildState getBuildState()
  {
    return mBuildState;
  }

  public boolean isBuilding()
  {
    return mBuildState == BuildState.BUILDING;
  }

  public boolean isBuilt()
  {
    return mBuildState == BuildState.BUILT && !mRouteOptions.isEmpty();
  }

  public void awaitNextBuildResult(@NonNull Consumer<Boolean> cb)
  {
    if (Looper.myLooper() == Looper.getMainLooper())
      mBuildWaiters.add(new BuildWaiter(cb));
    else
      mMain.post(() -> mBuildWaiters.add(new BuildWaiter(cb)));
  }

  private void bindOrSupersedeWaiters(int newGen)
  {
    if (mBuildWaiters.isEmpty())
      return;
    List<BuildWaiter> superseded = null;
    for (int i = mBuildWaiters.size() - 1; i >= 0; i--)
    {
      BuildWaiter w = mBuildWaiters.get(i);
      if (w.attachedGen > 0)
      {
        mBuildWaiters.remove(i);
        if (superseded == null)
          superseded = new ArrayList<>();
        superseded.add(w);
      }
      else
      {
        w.attachedGen = newGen;
      }
    }
    if (superseded != null)
      for (int i = superseded.size() - 1; i >= 0; i--)
        superseded.get(i).callback.accept(false);
  }

  private void notifyWaitersForGen(int gen, boolean ok)
  {
    if (mBuildWaiters.isEmpty())
      return;
    List<BuildWaiter> matched = null;
    for (int i = mBuildWaiters.size() - 1; i >= 0; i--)
    {
      BuildWaiter w = mBuildWaiters.get(i);
      if (w.attachedGen == gen)
      {
        mBuildWaiters.remove(i);
        if (matched == null)
          matched = new ArrayList<>();
        matched.add(w);
      }
    }
    if (matched != null)
      for (int i = matched.size() - 1; i >= 0; i--)
        matched.get(i).callback.accept(ok);
  }

  private void drainAllWaiters(boolean ok)
  {
    if (mBuildWaiters.isEmpty())
      return;
    List<BuildWaiter> all = new ArrayList<>(mBuildWaiters);
    mBuildWaiters.clear();
    for (BuildWaiter w : all)
      w.callback.accept(ok);
  }

  public void requestMotoAutoStart()
  {
    mMotoAutoStart = true;
  }

  public boolean isMotoAutoStartPending()
  {
    return mMotoAutoStart;
  }

  @Nullable
  public MotoRoutingInfo getCachedRoutingInfo()
  {
    return mCachedInfo;
  }

  @Nullable
  public MotoMapObject getStartPoint()
  {
    return mStartPoint;
  }

  @Nullable
  public MotoMapObject getEndPoint()
  {
    return mEndPoint;
  }

  public static void setStartPoint(@Nullable MotoMapObject start)
  {
    INSTANCE.mStartPoint = start;
    INSTANCE.mStops.clear();
  }

  public void prepareToRoute(@NonNull MotoMapObject start, @NonNull MotoMapObject destination)
  {
    stopBridge();
    mNavigating = false;
    NavSessionState.get().setNavigating(false);
    mStartPoint = start;
    mStops.clear();
    mEndPoint = destination;
    mPlanning = true;
    checkAndBuildRoute();
  }

  public void preparePlan(@Nullable MotoMapObject start, @NonNull List<MotoMapObject> stops,
                          @NonNull List<String> symbols, @NonNull MotoMapObject destination,
                          @Nullable double[] savedLine)
  {
    stopBridge();
    mNavigating = false;
    NavSessionState.get().setNavigating(false);
    if (start != null)
      mStartPoint = start;
    else if (mContext != null)
      mStartPoint = MotoLocationHelper.get(mContext).getMyPosition();
    else
      mStartPoint = null;
    mStops.clear();
    for (int i = 0; i < stops.size(); i++)
    {
      MotoMapObject s = stops.get(i);
      String sym = i < symbols.size() && symbols.get(i) != null ? symbols.get(i) : "";
      mStops.add(new StopMark(s.getTitle(), s.getSubtitle(), s.getLat(), s.getLon(), sym));
    }
    mEndPoint = destination;
    mPlanning = true;
    mRouteOptions = Collections.emptyList();
    mActiveRouteIndex = 0;
    mCachedInfo = null;
    if (savedLine != null && savedLine.length >= 4 && start != null && !mMotoAutoStart)
    {
      final int gen = mBuildGen.incrementAndGet();
      bindOrSupersedeWaiters(gen);
      mBuildState = BuildState.NONE;
      if (mMapScene != null)
        mMapScene.showPreviewLine(savedLine, true);
      MotoBar.onRoutePlanChanged();
      notifyWaitersForGen(gen, true);
      return;
    }
    checkAndBuildRoute();
  }

  public void addStop(@NonNull MotoMapObject stop)
  {
    if (isPointsLimitReached())
      return;
    if (mNavigating)
    {
      stopBridge();
      mNavigating = false;
      NavSessionState.get().setNavigating(false);
      if (mMapScene != null)
        mMapScene.setNavigationCamera(false);
      if (mContext != null)
      {
        MotoMapObject me = MotoLocationHelper.get(mContext).getMyPosition();
        if (me != null)
          mStartPoint = me;
      }
      // Keep only unpassed stops ahead of the new stop.
      mStops.removeIf(s -> s.passed);
    }
    String sym = mContext == null ? "" : MotoStopTypes.symbol(MotoStopTypes.near(stop.getLat(), stop.getLon()), false);
    mStops.add(new StopMark(stop.getTitle(), stop.getSubtitle(), stop.getLat(), stop.getLon(), sym));
    mPlanning = true;
    checkAndBuildRoute();
  }

  public void checkAndBuildRoute()
  {
    if (mStartPoint == null && mContext != null)
      mStartPoint = MotoLocationHelper.get(mContext).getMyPosition();
    final MotoMapObject start = mStartPoint;
    final MotoMapObject end = mEndPoint;
    if (start == null || end == null)
    {
      mBuildState = BuildState.NONE;
      mRouteOptions = Collections.emptyList();
      mCachedInfo = null;
      MotoBar.onRoutePlanChanged();
      drainAllWaiters(false);
      return;
    }
    mPlanning = true;
    mBuildState = BuildState.BUILDING;
    mRouteOptions = Collections.emptyList();
    mActiveRouteIndex = 0;
    mCachedInfo = null;
    final int gen = mBuildGen.incrementAndGet();
    bindOrSupersedeWaiters(gen);
    final MotoCostingProfile profile = mProfile;
    final List<ValhallaOfflineRouter.LatLon> pts = new ArrayList<>(2 + mStops.size());
    pts.add(new ValhallaOfflineRouter.LatLon(start.getLat(), start.getLon()));
    for (StopMark s : mStops)
      pts.add(new ValhallaOfflineRouter.LatLon(s.lat, s.lon));
    pts.add(new ValhallaOfflineRouter.LatLon(end.getLat(), end.getLon()));
    final Context ctx = mContext;
    MotoBar.onRoutePlanChanged();

    mExec.execute(() -> {
      if (ctx != null)
      {
        File dir = IslandPackManager.mapsDir(ctx);
        String cfg = ValhallaOfflineRouter.configForPacksDir(dir);
        if (cfg != null)
          ValhallaEngine.init("", cfg);
      }
      long t0 = System.currentTimeMillis();
      List<RouteOption> built;
      try
      {
        built = ValhallaOfflineRouter.route(pts, profile);
      }
      catch (Exception e)
      {
        Log.e(TAG, "Valhalla route build failed", e);
        built = Collections.emptyList();
      }
      long elapsed = System.currentTimeMillis() - t0;
      final List<RouteOption> options = built;
      Log.i(TAG, "Valhalla route built profile=" + profile + " count=" + options.size() + " ms=" + elapsed);
      mMain.post(() -> {
        if (gen != mBuildGen.get())
        {
          notifyWaitersForGen(gen, false);
          return;
        }
        if (options.isEmpty())
        {
          mBuildState = BuildState.ERROR;
          mRouteOptions = Collections.emptyList();
          mActiveRouteIndex = 0;
          mCachedInfo = null;
          if (mMapScene != null)
            mMapScene.clearRoutes();
          mMotoAutoStart = false;
          MotoBar.onRoutePlanChanged();
          notifyWaitersForGen(gen, false);
          return;
        }
        mRouteOptions = options;
        mActiveRouteIndex = 0;
        mBuildState = BuildState.BUILT;
        mCachedInfo = infoFromOption(options.get(0));
        if (mMapScene != null)
          mMapScene.showRoutes(options, 0, true);
        MotoBar.onRoutePlanChanged();
        notifyWaitersForGen(gen, true);
        if (mMotoAutoStart)
        {
          mMotoAutoStart = false;
          start();
        }
      });
    });
  }

  /// Starts active Ferrostar turn-by-turn navigation on the selected route option.
  public void start()
  {
    if (mRouteOptions.isEmpty())
      return;
    int idx = Math.max(0, Math.min(mActiveRouteIndex, mRouteOptions.size() - 1));
    RouteOption chosen = mRouteOptions.get(idx);
    stopBridge();
    for (StopMark s : mStops)
      s.passed = false;

    final double totalMeters = Math.max(1.0, chosen.lengthKm * 1000.0);
    FerrostarNavigationBridge bridge = new FerrostarNavigationBridge();
    bridge.setListener(new FerrostarNavigationBridge.Listener() {
      @Override
      public void onSnapshot(@NonNull NavSnapshot snap)
      {
        final MotoRoutingInfo info = infoFromSnapshot(snap, totalMeters);
        final String hairpinWarning = snap.sharpBend;
        mMain.post(() -> {
          if (mBridge != bridge || !mNavigating)
            return;
          mRiderLat = snap.snappedLat != 0 ? snap.snappedLat : snap.lat;
          mRiderLon = snap.snappedLon != 0 ? snap.snappedLon : snap.lon;
          markStopsPassed(mRiderLat, mRiderLon);
          mCachedInfo = info;
          if (mMapScene != null)
            mMapScene.onNavSnapshot(snap);
          if (hairpinWarning != null && !hairpinWarning.isEmpty())
            MotoBar.notifyHairpin(hairpinWarning);
          MotoBar.onNavigationTick();
        });
      }

      @Override
      public void onRouteChanged(@NonNull List<RouteOption> options)
      {
        mMain.post(() -> {
          if (mBridge != bridge || !mNavigating || options.isEmpty())
            return;
          mRouteOptions = options;
          mActiveRouteIndex = 0;
          if (mMapScene != null)
            mMapScene.showRoutes(Collections.singletonList(options.get(0)), 0, false);
          MotoBar.onRoutePlanChanged();
        });
      }

      @Override
      public void onSpeak(@NonNull String text)
      {
        mMain.post(() -> {
          if (mBridge == bridge && mNavigating && !MotoBar.isVoiceMuted())
          {
            String formatted = MotoNavSpeech.format(mContext, text);
            if (!formatted.isEmpty())
              MotoTtsPlayer.INSTANCE.speak(formatted);
          }
        });
      }

      @Override
      public void onArrived(@NonNull NavSnapshot snap)
      {
        mMain.post(() -> {
          if (mBridge != bridge || !mNavigating)
            return;
          if (mOnNavStopped != null)
            mOnNavStopped.run();
          if (mContext != null)
            android.widget.Toast.makeText(mContext, MotoI18n.t("You have arrived"), android.widget.Toast.LENGTH_LONG)
                .show();
          mMain.postDelayed(() -> {
            if (mBridge == bridge && mNavigating)
              cancel();
          }, 2500L);
        });
      }
    });

    try
    {
      bridge.start(mRouteOptions, idx, mProfile);
    }
    catch (Exception e)
    {
      Log.e(TAG, "Failed to start Ferrostar bridge", e);
      return;
    }

    mBridge = bridge;
    mMotoAutoStart = false;
    mPlanning = false;
    mNavigating = true;
    mHasSeededNavFix = false;
    mLastNavLat = Double.NaN;
    mLastNavLon = Double.NaN;
    mHasPrevRawFix = false;
    mPrevRawLat = Double.NaN;
    mPrevRawLon = Double.NaN;
    mPrevRawTimeMs = 0L;
    mMovingStreak = 0;
    mStreakStartLat = Double.NaN;
    mStreakStartLon = Double.NaN;
    mPrevMoveBearing = -1.0;
    mCachedInfo = infoFromOption(chosen);
    MotoLocationState.setMode(MotoLocationState.FOLLOW_AND_ROTATE);
    if (mMapScene != null)
    {
      mMapScene.showRoutes(Collections.singletonList(chosen), 0, false);
      mMapScene.setNavigationCamera(true);
    }
    NavSessionState.get().setActiveRoute(chosen);
    NavSessionState.get().setNavigating(true);
    MotoBar.onRoutePlanChanged();
    MotoBar.onNavigationTick();

    // Seed Ferrostar immediately with the last known fix (or route start) so the HUD populates right away.
    Location seed = mContext == null ? null : MotoGpsLocation.get(mContext);
    if (seed != null)
      onLocation(seed);
    else if (mStartPoint != null)
      bridge.onLocation(mStartPoint.getLat(), mStartPoint.getLon(), 0.0, -1.0, 10.0, System.currentTimeMillis());
  }

  public void onLocation(@NonNull Location loc)
  {
    mRiderLat = loc.getLatitude();
    mRiderLon = loc.getLongitude();
    FerrostarNavigationBridge b = mBridge;
    if (mNavigating && b != null)
    {
      long fixTimeMs = loc.getTime() > 0 ? loc.getTime() : System.currentTimeMillis();
      double stepM = 0.0;
      double derivedSpeedMps = 0.0;
      double derivedBearingDeg = -1.0;
      if (mHasPrevRawFix && !Double.isNaN(mPrevRawLat))
      {
        stepM = GeoMath.haversineMeters(mPrevRawLat, mPrevRawLon, loc.getLatitude(), loc.getLongitude());
        long dtMs = fixTimeMs - mPrevRawTimeMs;
        if (dtMs > 0 && dtMs <= 15_000L)
          derivedSpeedMps = stepM / (dtMs / 1000.0);
        if (stepM >= 2.5)
          derivedBearingDeg = GeoMath.bearingDeg(mPrevRawLat, mPrevRawLon, loc.getLatitude(), loc.getLongitude());
      }
      mHasPrevRawFix = true;
      mPrevRawLat = loc.getLatitude();
      mPrevRawLon = loc.getLongitude();
      mPrevRawTimeMs = fixTimeMs;

      double effSpeedMps = loc.hasSpeed() ? loc.getSpeed() : derivedSpeedMps;
      double rawBearing = loc.hasBearing() ? loc.getBearing() : derivedBearingDeg;
      boolean candidateMoving = effSpeedMps >= 2.0;
      if (!candidateMoving)
      {
        mMovingStreak = 0;
        mStreakStartLat = Double.NaN;
        mStreakStartLon = Double.NaN;
        mPrevMoveBearing = -1.0;
      }
      else
      {
        if (mMovingStreak == 0 || Double.isNaN(mStreakStartLat))
        {
          mMovingStreak = 1;
          mStreakStartLat = loc.getLatitude();
          mStreakStartLon = loc.getLongitude();
        }
        else if (rawBearing >= 0.0 && mPrevMoveBearing >= 0.0 && angularDiffDeg(rawBearing, mPrevMoveBearing) > 65.0)
        {
          mMovingStreak = 1;
          mStreakStartLat = loc.getLatitude();
          mStreakStartLon = loc.getLongitude();
        }
        else
        {
          mMovingStreak++;
        }
        if (rawBearing >= 0.0)
          mPrevMoveBearing = rawBearing;
      }
      boolean confirmedMoving = loc.hasSpeed()
          ? (effSpeedMps >= 2.2 && (mMovingStreak >= 2 || stepM >= 5.0))
          : (mMovingStreak >= 2 && !Double.isNaN(mStreakStartLat)
             && GeoMath.haversineMeters(mStreakStartLat, mStreakStartLon, loc.getLatitude(), loc.getLongitude()) >= 8.0);
      boolean moving = confirmedMoving;
      double acc = loc.hasAccuracy() ? loc.getAccuracy() : 10.0;
      // Hold snapped fix behind intersection stop lines while stopped at red lights.
      if (!moving && mHasSeededNavFix && !Double.isNaN(mLastNavLat))
      {
        double driftM = GeoMath.haversineMeters(mLastNavLat, mLastNavLon, loc.getLatitude(), loc.getLongitude());
        if (driftM < Math.max(14.0, acc * 1.0))
          return;
      }
      double course = (moving && rawBearing >= 0.0) ? rawBearing : -1.0;
      mHasSeededNavFix = true;
      mLastNavLat = loc.getLatitude();
      mLastNavLon = loc.getLongitude();
      b.onLocation(loc.getLatitude(), loc.getLongitude(),
                   moving ? effSpeedMps : 0.0,
                   course,
                   acc,
                   fixTimeMs);
    }
  }

  private static double angularDiffDeg(double a, double b)
  {
    double d = Math.abs(a - b) % 360.0;
    return d > 180.0 ? 360.0 - d : d;
  }

  public void cancel()
  {
    mBuildGen.incrementAndGet();
    stopBridge();
    boolean wasNav = mNavigating;
    if (wasNav)
    {
      MotoBar.clearSpeechQueue();
      MotoTtsPlayer.INSTANCE.stop();
    }
    mNavigating = false;
    mPlanning = false;
    mMotoAutoStart = false;
    mHasSeededNavFix = false;
    mLastNavLat = Double.NaN;
    mLastNavLon = Double.NaN;
    mHasPrevRawFix = false;
    mPrevRawLat = Double.NaN;
    mPrevRawLon = Double.NaN;
    mPrevRawTimeMs = 0L;
    mMovingStreak = 0;
    mStreakStartLat = Double.NaN;
    mStreakStartLon = Double.NaN;
    mPrevMoveBearing = -1.0;
    if (mOnNavStopped != null)
      mOnNavStopped.run();
    mBuildState = BuildState.NONE;
    mRouteOptions = Collections.emptyList();
    mActiveRouteIndex = 0;
    mCachedInfo = null;
    mStartPoint = null;
    mStops.clear();
    mEndPoint = null;
    NavSessionState.get().setNavigating(false);
    NavSessionState.get().setActiveRoute(null);
    if (wasNav)
      MotoLocationState.setMode(MotoLocationState.FOLLOW);
    if (mMapScene != null)
    {
      if (wasNav)
        mMapScene.setNavigationCamera(false);
      mMapScene.clearRoutes();
    }
    MotoBar.onRoutePlanChanged();
    MotoBar.onNavigationTick();
    drainAllWaiters(false);
  }

  private void stopBridge()
  {
    FerrostarNavigationBridge b = mBridge;
    mBridge = null;
    if (b != null)
      b.stop();
  }

  private void markStopsPassed(double lat, double lon)
  {
    if (Double.isNaN(lat) || Double.isNaN(lon))
      return;
    for (StopMark s : mStops)
      if (!s.passed && GeoMath.haversineMeters(lat, lon, s.lat, s.lon) <= STOP_PASSED_M)
        s.passed = true;
  }

  public double getDistanceToStop(double lat, double lon)
  {
    double rLat = mRiderLat;
    double rLon = mRiderLon;
    if (Double.isNaN(rLat) && mContext != null)
    {
      Location loc = MotoGpsLocation.get(mContext);
      if (loc != null)
      {
        rLat = loc.getLatitude();
        rLon = loc.getLongitude();
      }
    }
    if (Double.isNaN(rLat))
      return -1;
    return GeoMath.haversineMeters(rLat, rLon, lat, lon);
  }

  @Nullable
  public double[] getRouteLine()
  {
    return NavSessionState.get().getActiveRouteLine();
  }

  public boolean isPointsLimitReached()
  {
    int n = (mStartPoint != null ? 1 : 0) + mStops.size() + (mEndPoint != null ? 1 : 0);
    return n >= MAX_ROUTE_POINTS;
  }

  @Nullable
  public RouteMarkData[] getRoutePoints()
  {
    if (mStartPoint == null && mEndPoint == null)
      return null;
    List<RouteMarkData> out = new ArrayList<>();
    if (mStartPoint != null)
      out.add(new RouteMarkData(RouteMarkType.Start, mStartPoint.isMyPosition(),
                                mStartPoint.getLat(), mStartPoint.getLon(), mStartPoint.getTitle(), 0, "", false));
    for (int i = 0; i < mStops.size(); i++)
    {
      StopMark s = mStops.get(i);
      out.add(new RouteMarkData(RouteMarkType.Intermediate, false, s.lat, s.lon, s.title, i, s.symbol, s.passed));
    }
    if (mEndPoint != null)
      out.add(new RouteMarkData(RouteMarkType.Finish, false, mEndPoint.getLat(), mEndPoint.getLon(),
                                mEndPoint.getTitle(), 0, "", false));
    return out.toArray(new RouteMarkData[0]);
  }

  public void removePoint(@NonNull RouteMarkType type, int intermediateIndex)
  {
    if (type == RouteMarkType.Intermediate && intermediateIndex >= 0 && intermediateIndex < mStops.size())
      mStops.remove(intermediateIndex);
    else if (type == RouteMarkType.Start)
      mStartPoint = null;
    else if (type == RouteMarkType.Finish)
      mEndPoint = null;
  }

  public void movePoint(int from, int to)
  {
    if (mStartPoint == null || mEndPoint == null)
      return;
    // Build mutable list of [Stop0, Stop1, ..., Finish] corresponding to route index 1..count-1.
    List<StopMark> tail = new ArrayList<>(mStops);
    tail.add(new StopMark(mEndPoint.getTitle(), mEndPoint.getSubtitle(), mEndPoint.getLat(), mEndPoint.getLon(), ""));
    int a = from - 1;
    int b = to - 1;
    if (a < 0 || a >= tail.size() || b < 0 || b >= tail.size() || a == b)
      return;
    StopMark moved = tail.remove(a);
    tail.add(b, moved);
    StopMark newEnd = tail.remove(tail.size() - 1);
    mStops.clear();
    mStops.addAll(tail);
    mEndPoint = MotoMapObject.createMapObject(MotoMapObject.SEARCH, newEnd.title, newEnd.subtitle, newEnd.lat, newEnd.lon);
  }

  public void replacePoint(@NonNull String title, @NonNull String sub, @NonNull RouteMarkType type, int idx,
                           boolean isMyPos, double lat, double lon)
  {
    int objType = isMyPos ? MotoMapObject.MY_POSITION : MotoMapObject.SEARCH;
    if (type == RouteMarkType.Start)
      mStartPoint = MotoMapObject.createMapObject(objType, title, sub, lat, lon);
    else if (type == RouteMarkType.Finish)
      mEndPoint = MotoMapObject.createMapObject(objType, title, sub, lat, lon);
    else if (idx >= 0 && idx < mStops.size())
      mStops.set(idx, new StopMark(title, sub, lat, lon, mStops.get(idx).symbol));
  }

  @NonNull
  private static MotoRoutingInfo infoFromOption(@NonNull RouteOption opt)
  {
    MotoRoutingInfo info = new MotoRoutingInfo();
    info.totalTimeInSeconds = (int) Math.round(opt.timeSec);
    info.distToTarget = new MotoDistance(opt.lengthKm * 1000.0);
    info.distToTurn = new MotoDistance(0);
    info.carDirection = MotoCarDirection.GoStraight;
    info.nextStreet = "";
    return info;
  }

  @NonNull
  private static MotoRoutingInfo infoFromSnapshot(@NonNull NavSnapshot snap, double totalMeters)
  {
    MotoRoutingInfo info = new MotoRoutingInfo();
    info.totalTimeInSeconds = (int) Math.round(snap.durationRemainingS);
    info.distToTurn = new MotoDistance(snap.distanceToManeuverM);
    info.distToTarget = new MotoDistance(snap.distanceRemainingM);
    info.completionPercent = Math.max(0.0, Math.min(100.0, 100.0 * (1.0 - snap.distanceRemainingM / totalMeters)));
    info.carDirection = MotoCarDirection.from(snap.maneuverType, snap.maneuverModifier);
    info.exitNum = parseExitNum(snap.spokenText, snap.primaryText);
    info.nextStreet = !snap.primaryText.isEmpty() ? snap.primaryText : snap.roadName;
    info.speedLimitMps = snap.speedLimitKmh > 0 ? snap.speedLimitKmh / 3.6 : 0.0;
    return info;
  }

  private static int parseExitNum(@Nullable String spoken, @NonNull String primary)
  {
    for (String s : new String[]{spoken, primary})
    {
      if (s == null || s.isEmpty())
        continue;
      Matcher m = EXIT_NUM_PATTERN.matcher(s);
      if (m.find())
      {
        try
        {
          return Integer.parseInt(m.group(1));
        }
        catch (NumberFormatException ignored)
        {
        }
      }
    }
    return 0;
  }
}
