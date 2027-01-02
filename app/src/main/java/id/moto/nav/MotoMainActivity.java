package id.moto.nav;

import android.content.Intent;
import android.location.Location;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import id.moto.nav.engine.map.MapSceneController;
import id.moto.nav.engine.navigation.GpxRouteSimulator;
import id.moto.nav.engine.packs.IslandPackManager;
import id.moto.nav.engine.routing.MotoCostingProfile;
import id.moto.nav.engine.routing.PolylineCodec;
import id.moto.nav.engine.routing.RouteOption;
import id.moto.nav.engine.routing.ValhallaOfflineRouter;
import id.moto.nav.engine.search.PoiResult;
import id.moto.nav.engine.search.SpatialRTreeQuery;
import id.moto.nav.engine.search.SqlitePoiSearch;
import id.moto.nav.engine.util.SolarCalculator;
import id.moto.nav.moto.MotoBar;
import id.moto.nav.moto.MotoColors;
import id.moto.nav.moto.MotoCompassSensor;
import id.moto.nav.moto.MotoConfig;
import id.moto.nav.moto.MotoFramework;
import id.moto.nav.moto.MotoGpsLocation;
import id.moto.nav.moto.MotoI18n;
import id.moto.nav.moto.MotoIncidents;
import id.moto.nav.moto.MotoLocationState;
import id.moto.nav.moto.MotoMapObject;
import id.moto.nav.moto.MotoNameMatcher;
import id.moto.nav.moto.MotoPlaces;
import id.moto.nav.moto.MotoRoutingController;
import id.moto.nav.moto.MotoSearchEngine;
import id.moto.nav.moto.MotoSettingsActivity;
import id.moto.nav.moto.MotoSplashView;
import id.moto.nav.moto.MotoThemeSwitcher;
import id.moto.nav.moto.MotoTrafficOverlay;
import id.moto.nav.moto.MotoTtsPlayer;
import id.moto.nav.moto.MotoUiScale;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/// HOME launcher cockpit host: MapLibre MapSceneController + MotoBar + MotoPanels + Ferrostar/Valhalla coordinator.
/// Zero Organic Maps / Zero Google Play Services.
public final class MotoMainActivity extends AppCompatActivity
{
  private static final String TAG = "MotoMain";

  private final Handler mMain = new Handler(Looper.getMainLooper());
  private final ExecutorService mBgExec = Executors.newSingleThreadExecutor(r -> new Thread(r, "moto-map-tap"));
  private final MotoGpsLocation.Listener mGpsListener = this::onMotoLocation;

  private MapSceneController mMapScene;
  private MotoCompassSensor mCompass;
  private boolean mCompassLogged;
  private MotoTrafficOverlay mTrafficOverlay;
  private MotoIncidents mIncidents;
  private ActivityResultLauncher<String[]> mGpxPicker;
  @Nullable private Consumer<Uri> mGpxCallback;
  @Nullable private Runnable mSplashDismissRunnable;

  @Nullable private MotoMapObject mMotoPendingEnd;
  @Nullable private List<MotoMapObject> mMotoPlanStops;
  @Nullable private List<String> mMotoPlanSymbols;
  @Nullable private Runnable mMotoPendingListener;
  @Nullable private GpxRouteSimulator mSim;

  @Override
  protected void onCreate(Bundle savedInstanceState)
  {
    if (Build.VERSION.SDK_INT > Build.VERSION_CODES.S_V2)
      getSplashScreen().setOnExitAnimationListener(android.window.SplashScreenView::remove);
    super.onCreate(savedInstanceState);
    MotoConfig.init(this);
    MotoSearchEngine.init(this);
    MotoTtsPlayer.init(this);
    MotoFramework.bind(this);

    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    getWindow().getDecorView().setSystemUiVisibility(
        View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN
        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);

    mGpxPicker = registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
      Consumer<Uri> cb = mGpxCallback;
      mGpxCallback = null;
      if (uri != null && cb != null)
        cb.accept(uri);
    });

    getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
      @Override
      public void handleOnBackPressed()
      {
        // Cockpit launcher root: consume Back when no panel/dialog handled it so we never finish().
        MotoBar.handleBack();
      }
    });

    mMapScene = new MapSceneController(this);
    mMapScene.onCreate(savedInstanceState);
    MotoRoutingController.get().attach(this, mMapScene);
    MotoRoutingController.get().setOnNavigationStopped(this::stopSim);

    // Canonical maps dir (internal filesDir/maps): pmtiles + poi.db + valhalla_tiles.
    IslandPackManager packs = IslandPackManager.get(this);
    File packsDir = packs.mapsDir();
    packsDir.mkdirs();
    ensureWorldBaseExtracted(packsDir);
    mMapScene.setPacksDir(packsDir);
    SqlitePoiSearch.get().ensureLoaded(packsDir);
    mMapScene.setPmtilesFile(findPackFile());
    mMapScene.setLightMap(getSharedPreferences("moto", MODE_PRIVATE).getBoolean("light_map", false));
    packs.setRidingSupplier(MotoBar::isRiding);
    packs.setMapReload(() -> {
      mMapScene.setPacksDir(packs.mapsDir());
      mMapScene.setPmtilesFile(findPackFile());
      mMapScene.setLightMap(getSharedPreferences("moto", MODE_PRIVATE).getBoolean("light_map", false));
      mMapScene.loadStyle();
    });
    packs.cleanup();
    new Thread(packs::reloadNative, "packs-init").start();

    mCompass = new MotoCompassSensor(this, azimuthDeg -> {
      if (!mCompassLogged)
      {
        mCompassLogged = true;
        Log.i(TAG, String.format(Locale.US, "Landscape compass ready: azimuth=%.1f deg", azimuthDeg));
      }
      MotoBar.onCompassHeading(azimuthDeg);
      MotoRoutingController rc = MotoRoutingController.get();
      boolean rotateMap = MotoLocationState.getMode() == MotoLocationState.FOLLOW_AND_ROTATE
                       && !rc.isNavigating() && !rc.isPlanning();
      mMapScene.onCompassHeading(azimuthDeg, rotateMap);
    });

    mMapScene.setOnUserPanListener(() -> MotoLocationState.setMode(MotoLocationState.NOT_FOLLOW));
    mMapScene.setOnMapTapListener(this::handleMapTap);
    MotoLocationState.setSwitcher(() -> {
      Location loc = MotoGpsLocation.get(this);
      if (loc == null)
        return;
      if (MotoRoutingController.get().isNavigating())
      {
        mMapScene.setNavigationCamera(true);
      }
      else
      {
        int mode = MotoLocationState.getMode();
        if (mode == MotoLocationState.FOLLOW_AND_ROTATE)
        {
          float heading = mCompass != null && mCompass.hasHeading() ? mCompass.getHeadingDeg() : 0f;
          mMapScene.updateRiderLocation(loc.getLatitude(), loc.getLongitude(), true, heading);
        }
        else if (mode == MotoLocationState.FOLLOW)
        {
          mMapScene.updateRiderLocation(loc.getLatitude(), loc.getLongitude(), true, 0f);
        }
      }
    });

    Location loc = MotoGpsLocation.get(this);
    double centerLat = -6.9175;
    double centerLon = 107.6191;
    if (getIntent().hasExtra("lat") && getIntent().hasExtra("lon"))
    {
      centerLat = getIntent().getDoubleExtra("lat", centerLat);
      centerLon = getIntent().getDoubleExtra("lon", centerLon);
    }
    else if (loc != null)
    {
      centerLat = loc.getLatitude();
      centerLon = loc.getLongitude();
    }
    String forced = getSharedPreferences("moto", MODE_PRIVATE).getString("forced_theme", "auto");
    boolean night = "dark".equals(forced) ? true
                  : "light".equals(forced) ? false
                  : !SolarCalculator.isDayTime(centerLat, centerLon, System.currentTimeMillis() / 1000L);
    MotoThemeSwitcher.INSTANCE.setMotoDark(night);

    // Build coordinator + RelativeLayout map_container expected by MotoBar.install(this).
    FrameLayout coordinator = new FrameLayout(this);
    coordinator.setId(R.id.coordinator);
    RelativeLayout mapContainer = new RelativeLayout(this);
    mapContainer.setId(R.id.map_container);
    mapContainer.setClipChildren(false);
    mapContainer.setClipToPadding(false);
    mapContainer.addView(mMapScene.getMapView(), new RelativeLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    attachMapButtons(mapContainer);
    coordinator.addView(mapContainer, new FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    setContentView(coordinator);

    MotoBar.install(this);

    if (savedInstanceState == null)
    {
      ViewGroup rootContent = findViewById(android.R.id.content);
      ViewGroup splashHost = rootContent != null ? rootContent : coordinator;
      MotoSplashView splash = new MotoSplashView(this);
      splash.setClickable(true);
      splash.setFocusable(true);
      splash.setElevation(dp(40));
      splashHost.addView(splash, new FrameLayout.LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
      mSplashDismissRunnable = () -> splash.animate()
          .alpha(0f)
          .setDuration(400L)
          .withEndAction(() -> splashHost.removeView(splash))
          .start();
      splash.post(() -> android.view.Choreographer.getInstance().postFrameCallback(frameTimeNanos -> {
        if (isFinishing() || isDestroyed())
          return;
        splash.start(2300L);
        if (mSplashDismissRunnable != null)
          mMain.postDelayed(mSplashDismissRunnable, 2950L);
      }));
    }

    mTrafficOverlay = new MotoTrafficOverlay(this, mMapScene);
    mTrafficOverlay.setClosureListener(MotoBar::notifyRoadClosed);
    mIncidents = new MotoIncidents(this, mMapScene);
    mIncidents.setListener(MotoBar::notifyIncident);

    mMapScene.followLastKnown(centerLat, centerLon);
    if (loc != null)
    {
      MotoLocationState.setMode(MotoLocationState.FOLLOW);
      mMapScene.updateRiderLocation(loc.getLatitude(), loc.getLongitude(), false);
    }

    mMapScene.setNightMode(night);
    mMapScene.loadStyle();
    Log.i(TAG, "MotoMainActivity cockpit ready, night=" + night);

    handleCockpitIntent(getIntent());
  }

  @Override
  protected void onNewIntent(Intent intent)
  {
    super.onNewIntent(intent);
    setIntent(intent);
    if (intent != null && Intent.ACTION_MAIN.equals(intent.getAction())
        && intent.hasCategory(Intent.CATEGORY_HOME))
    {
      MotoBar.clearPendingMenuAction();
      closePlacePage();
      MotoBar.closePanels();
    }
    handleCockpitIntent(intent);
  }

  private void attachMapButtons(@NonNull RelativeLayout mapContainer)
  {
    MotoColors c = MotoColors.of(this);
    int size = MotoUiScale.dp(this, 48);
    int pad = MotoUiScale.dp(this, 12);

    LinearLayout buttons = new LinearLayout(this);
    buttons.setId(R.id.map_buttons);
    buttons.setOrientation(LinearLayout.VERTICAL);
    buttons.setGravity(Gravity.CENTER_HORIZONTAL);
    buttons.setClipChildren(false);
    buttons.setClipToPadding(false);

    ImageView myPos = new ImageView(this);
    myPos.setId(R.id.my_position);
    myPos.setImageResource(R.drawable.ic_follow);
    myPos.setColorFilter(c.text);
    myPos.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
    int iconPad = MotoUiScale.dp(this, 12);
    myPos.setPadding(iconPad, iconPad, iconPad, iconPad);
    myPos.setBackground(MotoColors.hudSurface(this, c, 24));
    MotoColors.applyOvalOutline(myPos);
    myPos.setElevation(dp(6));
    myPos.setContentDescription(MotoI18n.t("My position"));
    myPos.setOnClickListener(v -> MotoLocationState.nativeSwitchToNextMode());
    buttons.addView(myPos, new LinearLayout.LayoutParams(size, size));

    RelativeLayout.LayoutParams blp = new RelativeLayout.LayoutParams(
        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    blp.addRule(RelativeLayout.ALIGN_PARENT_END);
    blp.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
    blp.rightMargin = pad;
    blp.bottomMargin = pad;
    mapContainer.addView(buttons, blp);
  }

  private int dp(int v)
  {
    return id.moto.nav.moto.MotoUiScale.dp(this, v);
  }

  private void handleMapTap(double lat, double lon)
  {
    if (MotoRoutingController.get().isNavigating())
      return;
    mBgExec.execute(() -> {
      PoiResult nearest = SpatialRTreeQuery.nearestAt(lat, lon, 60.0);
      final double pLat = nearest != null ? nearest.lat : lat;
      final double pLon = nearest != null ? nearest.lon : lon;
      String title = nearest != null && !nearest.name.isEmpty() ? nearest.name : MotoPlaces.spotName(pLat, pLon);
      if (title.isEmpty())
        title = String.format(Locale.US, "%.5f, %.5f", pLat, pLon);
      final String finalTitle = title;
      final String subtitle = nearest != null && !nearest.category.isEmpty() ? nearest.category : "";
      mMain.post(() -> {
        if (isDestroyed())
          return;
        mMapScene.setSelectedPlace(pLat, pLon, finalTitle);
        MotoBar.onMapPlaceSelected(
            MotoMapObject.createMapObject(MotoMapObject.POI, finalTitle, subtitle, pLat, pLon));
      });
    });
  }

  // ---- Cockpit API expected by MotoBar & MotoPanels ---------------------------------------------------

  @NonNull
  public MapSceneController getMapScene()
  {
    return mMapScene;
  }

  public void showSearch(@NonNull String query)
  {
    MotoBar.openSearch(query);
  }

  public void showSearch(@NonNull String query, @NonNull String locale, boolean isCategory)
  {
    MotoBar.openSearch(query);
  }

  public void closePlacePage()
  {
    mMapScene.clearSelectedPlace();
    MotoBar.onMapPlaceSelected(null);
  }

  public void forceCloseSearchFragment() {}

  public void updateCompassOffset(int x, int y)
  {
    mMapScene.getMapView().getMapAsync(map -> map.getUiSettings().setCompassEnabled(false));
  }

  public void syncMotoTheme()
  {
    boolean dark = MotoThemeSwitcher.isDark();
    mMapScene.setLightMap(getSharedPreferences("moto", MODE_PRIVATE).getBoolean("light_map", false));
    mMapScene.setNightMode(dark);
    View myPosView = findViewById(R.id.my_position);
    if (myPosView instanceof ImageView myPos)
    {
      MotoColors c = MotoColors.of(this);
      int mode = MotoLocationState.getMode();
      myPos.setBackground(MotoColors.hudSurface(this, c, 24));
      myPos.setColorFilter(mode == MotoLocationState.FOLLOW_AND_ROTATE ? 0xFF1A73E8
          : (mode == MotoLocationState.FOLLOW ? c.text : c.textDim));
    }
    MotoBar.refreshPositionButton();
  }

  public void onMenuScreenChanged(boolean open)
  {
    if (mIncidents != null)
      mIncidents.setVisible(!open);
  }

  public void pickGpx(@NonNull Consumer<Uri> callback)
  {
    mGpxCallback = callback;
    mGpxPicker.launch(new String[]{"application/gpx+xml", "application/octet-stream", "text/xml", "*/*"});
  }

  public void startLocationToPoint(@NonNull MotoMapObject endPoint)
  {
    stopSim();
    MotoBar.closePanels();
    mMapScene.clearSelectedPlace();
    mMotoPlanStops = null;
    mMotoPlanSymbols = null;
    Location loc = MotoGpsLocation.get(this);
    if (loc == null)
    {
      mMotoPendingEnd = endPoint;
      if (mMotoPendingListener != null)
        mMotoPendingListener.run();
      MotoGpsLocation.resumeInForeground(this);
      return;
    }
    mMotoPendingEnd = null;
    if (mMotoPendingListener != null)
      mMotoPendingListener.run();
    if (MotoBar.isRiding())
      MotoRoutingController.get().requestMotoAutoStart();
    MotoMapObject start = MotoMapObject.createMapObject(
        MotoMapObject.MY_POSITION, MotoI18n.t("My position"), "", loc.getLatitude(), loc.getLongitude());
    MotoRoutingController.get().prepareToRoute(start, endPoint);
  }

  public void startMotoPlan(@Nullable MotoMapObject start, @NonNull List<MotoMapObject> stops,
                            @NonNull List<String> symbols, @NonNull MotoMapObject destination,
                            @Nullable double[] savedLine)
  {
    stopSim();
    mMapScene.clearSelectedPlace();
    cancelMotoPending();
    if (start == null && MotoGpsLocation.get(this) == null)
    {
      mMotoPlanStops = new ArrayList<>(stops);
      mMotoPlanSymbols = new ArrayList<>(symbols);
      mMotoPendingEnd = destination;
      if (mMotoPendingListener != null)
        mMotoPendingListener.run();
      MotoGpsLocation.resumeInForeground(this);
      return;
    }
    MotoRoutingController.get().preparePlan(start, stops, symbols, destination, savedLine);
  }

  @Nullable
  public MotoMapObject getMotoPendingEnd()
  {
    return mMotoPendingEnd;
  }

  public void setMotoPendingListener(@Nullable Runnable listener)
  {
    mMotoPendingListener = listener;
  }

  public void cancelMotoPending()
  {
    mMotoPendingEnd = null;
    mMotoPlanStops = null;
    mMotoPlanSymbols = null;
    if (mMotoPendingListener != null)
      mMotoPendingListener.run();
  }

  public void onMotoLocation()
  {
    Location loc = MotoGpsLocation.get(this);
    if (loc != null)
      onMotoLocation(loc);
  }

  public void onMotoLocation(@NonNull Location loc)
  {
    if (mIncidents != null)
      mIncidents.onLocation(loc);
    MotoRoutingController rc = MotoRoutingController.get();
    if (rc.isNavigating())
    {
      rc.onLocation(loc);
    }
    else
    {
      int mode = MotoLocationState.getMode();
      boolean follow = mode == MotoLocationState.FOLLOW || mode == MotoLocationState.FOLLOW_AND_ROTATE;
      float targetBearing = mode == MotoLocationState.FOLLOW_AND_ROTATE && mCompass != null && mCompass.hasHeading()
          ? mCompass.getHeadingDeg()
          : (mode == MotoLocationState.FOLLOW ? 0f : Float.NaN);
      mMapScene.updateRiderLocation(loc.getLatitude(), loc.getLongitude(), follow && !rc.isPlanning(), targetBearing);
    }

    MotoMapObject pendingEnd = mMotoPendingEnd;
    if (pendingEnd != null)
    {
      List<MotoMapObject> stops = mMotoPlanStops;
      List<String> symbols = mMotoPlanSymbols;
      mMotoPendingEnd = null;
      mMotoPlanStops = null;
      mMotoPlanSymbols = null;
      if (mMotoPendingListener != null)
        mMotoPendingListener.run();
      MotoMapObject me = MotoMapObject.createMapObject(
          MotoMapObject.MY_POSITION, MotoI18n.t("My position"), "", loc.getLatitude(), loc.getLongitude());
      if (stops != null && !stops.isEmpty())
        rc.preparePlan(me, stops, symbols == null ? Collections.emptyList() : symbols, pendingEnd, null);
      else
        rc.prepareToRoute(me, pendingEnd);
    }
  }

  // ---- Intent & Instrumentation Hooks -----------------------------------------------------------------

  private void handleCockpitIntent(@Nullable Intent intent)
  {
    if (intent == null || !BuildConfig.DEBUG)
      return;
    stopSim();
    if (intent.hasExtra("open_settings"))
      startActivity(new Intent(this, MotoSettingsActivity.class)
                        .putExtra("settings_page", intent.getIntExtra("open_settings", 5)));
    if (intent.hasExtra("set_theme"))
    {
      String theme = intent.getStringExtra("set_theme");
      if (theme != null)
      {
        getSharedPreferences("moto", MODE_PRIVATE).edit().putString("forced_theme", theme).apply();
        MotoBar.syncTheme();
        mMapScene.setNightMode("dark".equals(theme)
            || (!"light".equals(theme) && MotoThemeSwitcher.isDark()));
        MotoBar.refreshPositionButton();
      }
    }
    if (intent.hasExtra("set_light_map"))
    {
      boolean lm = intent.getBooleanExtra("set_light_map", false);
      getSharedPreferences("moto", MODE_PRIVATE).edit().putBoolean("light_map", lm).apply();
      mMapScene.setLightMap(lm);
    }

    if (intent.hasExtra("inject_gps"))
    {
      double[] ll = parseLatLon(intent.getStringExtra("inject_gps"));
      if (ll != null)
      {
        injectLocation(ll[0], ll[1], 0f, 0f);
        mMapScene.moveToPoint(ll[0], ll[1], 15.0, false);
      }
    }

    if (intent.hasExtra("inject_traffic_json"))
    {
      final String jsonPath = intent.getStringExtra("inject_traffic_json");
      if (jsonPath != null && !jsonPath.isEmpty())
      {
        mBgExec.execute(() -> {
          try (InputStream in = new java.io.FileInputStream(new File(jsonPath)))
          {
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0)
              bos.write(buf, 0, n);
            org.json.JSONObject obj =
                new org.json.JSONObject(new String(bos.toByteArray(), java.nio.charset.StandardCharsets.UTF_8));
            mMain.post(() -> {
              if (!isDestroyed() && mTrafficOverlay != null)
                mTrafficOverlay.injectDebugTrafficJson(obj);
            });
          }
          catch (Exception e)
          {
            Log.e(TAG, "Failed to read inject_traffic_json from " + jsonPath, e);
          }
        });
      }
    }

    if (intent.hasExtra("cockpit_search"))
    {
      String q = intent.getStringExtra("cockpit_search");
      mMain.postDelayed(() -> MotoBar.openSearch(q == null ? "" : q), 600L);
    }

    if (intent.hasExtra("cockpit_route"))
    {
      // Format: "startLat,startLon;endLat,endLon" (+ optional route_profile, active_alt, auto_start, sim_ride)
      String spec = intent.getStringExtra("cockpit_route");
      String[] parts = spec == null ? new String[0] : spec.split(";");
      if (parts.length >= 2)
      {
        double[] from = parseLatLon(parts[0]);
        double[] to = parseLatLon(parts[1]);
        if (from != null && to != null)
        {
          String prof = intent.getStringExtra("route_profile");
          if (prof != null)
          {
            try
            {
              MotoRoutingController.get().setProfile(MotoCostingProfile.valueOf(prof.toUpperCase(Locale.US)));
            }
            catch (IllegalArgumentException ignored)
            {
            }
          }
          boolean autoStart = intent.getBooleanExtra("auto_start", false);
          boolean simRide = intent.getBooleanExtra("sim_ride", false);
          int activeAlt = intent.getIntExtra("active_alt", 0);
          String toName = intent.getStringExtra("dest_name");
          if (toName == null || toName.isEmpty())
            toName = MotoPlaces.spotName(to[0], to[1]);
          if (toName.isEmpty())
            toName = "Destination";
          final String destTitle = toName;
          mMain.postDelayed(() -> {
            injectLocation(from[0], from[1], 0f, 0f);
            if (autoStart)
              MotoRoutingController.get().requestMotoAutoStart();
            startLocationToPoint(
                MotoMapObject.createMapObject(MotoMapObject.SEARCH, destTitle, "", to[0], to[1]));
            if (!autoStart && activeAlt > 0)
              mMain.postDelayed(() -> MotoRoutingController.get().setActiveRouteIndex(activeAlt), 1500L);
            if (autoStart && simRide)
              mMain.postDelayed(this::startActiveRouteSimulation, 1800L);
          }, 700L);
        }
      }
    }
  }

  private void startActiveRouteSimulation()
  {
    List<RouteOption> opts = MotoRoutingController.get().getRouteOptions();
    if (opts.isEmpty())
    {
      mMain.postDelayed(this::startActiveRouteSimulation, 500L);
      return;
    }
    int idx = Math.max(0, Math.min(MotoRoutingController.get().getActiveRouteIndex(), opts.size() - 1));
    List<ValhallaOfflineRouter.LatLon> track = PolylineCodec.decode(opts.get(idx).geometryEncoded, 6);
    if (track.size() < 2)
      return;
    stopSim();
    MotoGpsLocation.setSimulationActive(true);
    GpxRouteSimulator sim = new GpxRouteSimulator(track, 14.0, 0.0, 0.0, 0.0);
    mSim = sim;
    sim.start(new GpxRouteSimulator.Sink() {
      @Override
      public void onFix(double lat, double lon, double speedMps, double courseDeg, double accuracyM, long timeMs)
      {
        mMain.post(() -> {
          if (!isDestroyed())
            injectLocation(lat, lon, (float) speedMps, (float) courseDeg);
        });
      }

      @Override
      public void onFinished()
      {
        MotoGpsLocation.setSimulationActive(false);
        Log.i(TAG, "Cockpit active route simulation finished");
      }
    }, 1000L);
  }

  private void stopSim()
  {
    MotoGpsLocation.setSimulationActive(false);
    if (mSim != null)
    {
      mSim.stop();
      mSim = null;
    }
  }

  private void injectLocation(double lat, double lon, float speedMps, float bearingDeg)
  {
    Location loc = new Location("gps");
    loc.setLatitude(lat);
    loc.setLongitude(lon);
    loc.setAccuracy(5.0f);
    loc.setSpeed(speedMps);
    if (bearingDeg >= 0f)
      loc.setBearing(bearingDeg);
    loc.setTime(System.currentTimeMillis());
    loc.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
    MotoGpsLocation.updateLast(loc);
  }

  @Nullable
  private static double[] parseLatLon(@Nullable String s)
  {
    if (s == null)
      return null;
    String[] p = s.trim().split(",");
    if (p.length != 2)
      return null;
    try
    {
      return new double[]{Double.parseDouble(p[0].trim()), Double.parseDouble(p[1].trim())};
    }
    catch (NumberFormatException e)
    {
      return null;
    }
  }

  private void ensureWorldBaseExtracted(@NonNull File packsDir)
  {
    id.moto.nav.engine.packs.IslandPackManager.ensureWorldBase(this);
  }

  @Nullable
  private File findPackFile()
  {
    File dir = IslandPackManager.mapsDir(this);
    File[] files = dir.listFiles((d, name) -> name.endsWith(".pmtiles") && !name.startsWith("world-base"));
    return files != null && files.length > 0 ? files[0] : null;
  }

  @Override
  protected void onStart()
  {
    super.onStart();
    mMapScene.onStart();
    MotoGpsLocation.addListener(mGpsListener);
    MotoGpsLocation.resumeInForeground(this);
    if (mCompass != null)
      mCompass.start();
    if (mTrafficOverlay != null)
      mTrafficOverlay.attach();
    if (mIncidents != null)
      mIncidents.attach();
  }

  @Override
  protected void onResume()
  {
    super.onResume();
    mMapScene.onResume();
    mMapScene.setLightMap(getSharedPreferences("moto", MODE_PRIVATE).getBoolean("light_map", false));
  }

  @Override
  protected void onPause()
  {
    super.onPause();
    mMapScene.onPause();
  }

  @Override
  protected void onStop()
  {
    super.onStop();
    MotoGpsLocation.removeListener(mGpsListener);
    if (mCompass != null)
      mCompass.stop();
    if (mTrafficOverlay != null)
      mTrafficOverlay.detach();
    if (mIncidents != null)
      mIncidents.detach();
    mMapScene.onStop();
  }

  @Override
  public void onLowMemory()
  {
    super.onLowMemory();
    mMapScene.onLowMemory();
  }

  @Override
  protected void onDestroy()
  {
    super.onDestroy();
    if (mSplashDismissRunnable != null)
    {
      mMain.removeCallbacks(mSplashDismissRunnable);
      mSplashDismissRunnable = null;
    }
    stopSim();
    mBgExec.shutdownNow();
    IslandPackManager.get(this).setMapReload(null);
    MotoLocationState.setSwitcher(null);
    MotoRoutingController.get().setOnNavigationStopped(null);
    if (mTrafficOverlay != null)
      mTrafficOverlay.shutdown();
    MotoNameMatcher.cancelActive();
    MotoFramework.bind(null);
    SqlitePoiSearch.get().closeAll();
    mMapScene.onDestroy();
  }

  @Override
  protected void onSaveInstanceState(@NonNull Bundle outState)
  {
    super.onSaveInstanceState(outState);
    mMapScene.onSaveInstanceState(outState);
  }
}
