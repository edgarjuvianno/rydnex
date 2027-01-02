package id.moto.nav.moto;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.location.GnssStatus;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.speech.RecognizerIntent;
import android.text.TextUtils;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleOwner;
import id.moto.nav.BuildConfig;
import id.moto.nav.MotoMainActivity;
import id.moto.nav.R;
import id.moto.nav.engine.routing.RouteMarkData;
import id.moto.nav.engine.util.SolarCalculator;
import id.moto.nav.engine.routing.RouteMarkType;
import id.moto.link.protocol.Forecast;
import id.moto.link.protocol.Messages;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@SuppressLint("ViewConstructor")
public final class MotoBar extends LinearLayout
    implements DefaultLifecycleObserver, MotoMedia.Listener, MotoLinkServer.PhoneListener, MotoMediaListener.Listener
{
  // Dates follow the app language; the zone is always the rider's own.
  private static final Locale INDONESIA = MotoI18n.isIndonesian() ? new Locale("id", "ID") : Locale.ENGLISH;

  private final MotoMainActivity mActivity;
  private final MotoMedia mMedia;
  private final Handler mHandler = new Handler(Looper.getMainLooper());
  private final LocationManager mLocationManager;
  private final ActivityResultLauncher<Intent> mVoiceLauncher;
  private MotoColors mColors;

  private final TextView mClock;
  private final TextView mDate;
  private final ImageView mBatteryIcon;
  private final TextView mBatteryText;
  private final ImageView mPhoneIcon;
  private final TextView mPhoneText;
  private final MotoSignalDrawable mSignal = new MotoSignalDrawable();
  private final ImageView mSignalIcon;
  private final TextView mSignalText;
  private final ImageView mHomeOilIcon;
  private boolean mPhoneLowWarned;
  private String mRainWarnedKey = "";
  /// Segment ids already warned about as road closures this ride (cleared on nav start).
  private final Set<String> mClosureWarned = new HashSet<>();
  /// Weather slot while not navigating and there is no forecast.
  private final MotoSpeedCard mSpeedCard;
  private int mSatsUsed;
  private int mSatsSeen;
  private boolean mGnssRegistered;
  private final MotoGpsLocation.Listener mSharedGpsListener = this::onSharedGpsLocation;

  private final GnssStatus.Callback mGnssCallback = new GnssStatus.Callback() {
    @Override
    public void onSatelliteStatusChanged(@NonNull GnssStatus status)
    {
      int used = 0;
      for (int i = 0; i < status.getSatelliteCount(); i++)
        if (status.usedInFix(i))
          used++;
      mSatsUsed = used;
      mSatsSeen = status.getSatelliteCount();
    }

    @Override
    public void onStopped()
    {
      mSatsUsed = 0;
      mSatsSeen = 0;
    }
  };
  private final LinearLayout mMediaBox;
  // Music card: one row (art, title / artist, prev · play · next) and the progress line along its bottom edge.
  private final android.widget.FrameLayout mMediaCard;
  private final MotoNotifCard mNotifCard;
  private final View mProgressTrack;
  private final View mProgressFill;
  @Nullable
  private Bitmap mArtBitmap;
  private final Runnable mProgressTick = this::tickProgress;
  private final LinearLayout mSide;
  private final LinearLayout mStatus;
  @Nullable
  private RelativeLayout.LayoutParams mSearchLp;
  private View mSearchDivider;
  private LinearLayout mFuelBtn;
  private TextView mFuelLabel;
  private final MotoCornerMask mMapMask;
  @Nullable
  private View mRoot;
  private final LinearLayout mLoader;
  /// MotoI18n.t("No GPS") in the bottom-left map corner on the home screen.
  private final TextView mGpsPill;
  private boolean mGpsLost;
  private final android.widget.ProgressBar mLoaderSpinner;
  private final TextView mLoaderText;
  private final TextView mLoaderCancel;

  private final Runnable mLoaderPoll = new Runnable() {
    @Override
    public void run()
    {
      updateLoader();
      mHandler.postDelayed(this, 250L);
    }
  };
  private android.widget.FrameLayout mMapCard;
  private static MotoBar sBar;
  private boolean mFocus;
  private MotoPanels mPanels;
  private android.widget.LinearLayout mPlacesList;
  private int mInsetLeft;
  private int mInsetTop;
  private int mInsetRight;
  private int mInsetBottom;
  private final LinearLayout mDock;
  private final ImageView mArt;
  private final android.widget.FrameLayout mInfoCard;
  private final View mDivider;
  private View mVDivider;
  @Nullable
  private Boolean mBarsNavMode;
  private final TextView mNavSpeed;
  private final TextView mNavSpeedUnit;
  private final TextView mEtaTime;
  private final ImageView mMuteNav;
  private final TextView mEndNav;
  private static volatile boolean sNavVoiceMuted;
  private final LinearLayout mHeat;
  private final TextView mHeatText;
  private static boolean sSetupReminded;
  private boolean mHeatDismissed;
  private long mLastHeatCheck;
  @Nullable
  private View mWakeSplash;
  private final BroadcastReceiver mScreenReceiver = new BroadcastReceiver() {
    @Override
    public void onReceive(Context context, Intent intent)
    {
      String action = intent.getAction();
      if (Intent.ACTION_SCREEN_OFF.equals(action))
      {
        if (!mActivity.getLifecycle().getCurrentState().isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED))
        {
          if (BuildConfig.MOTO_ROOTED)
            MotoRoot.bringMainToFront(mActivity.getPackageName());
          else
            mActivity.startActivity(new Intent(mActivity, id.moto.nav.MotoMainActivity.class)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
        }
      }
      else if (Intent.ACTION_SCREEN_ON.equals(action))
      {
        KeyguardManager km = (KeyguardManager) mActivity.getSystemService(Context.KEYGUARD_SERVICE);
        if (km == null || !km.isKeyguardLocked())
          showWakeSplash();
      }
      else if (Intent.ACTION_USER_PRESENT.equals(action))
        showWakeSplash();
    }
  };
  private final LinearLayout mBanner;
  private final TextView mBannerApp;
  private final ImageView mBannerIcon;
  /// Icon hash the banner waits for, so a late icon can still show up.
  @NonNull
  private String mBannerIconHash = "";
  private final TextView mBannerTitle;
  private final TextView mBannerText;
  private final TextView mBannerAction;
  // A grey MotoI18n.t("Later") next to the action; only some banners show it.
  private final TextView mBannerLater;
  private final View mBannerCountdown;
  @Nullable
  private Runnable mBannerActionRun;
  private boolean mBannerCall;
  // Elapsed-realtime deadline of the currently shown banner; riding warnings
  // defer (and retry) while another banner occupies the single slot.
  private long mBannerUntilMs;
  // Highest oil-reminder rank already bannered this session (1 due soon,
  // 2 overdue); reset when the state clears, so a logged oil change re-arms it.
  private int mOilBannerRank;
  private final Runnable mHideBanner = this::hideBanner;
  @Nullable
  private Runnable mBannerDismissRun;
  private final Runnable mClearPhonePin = this::clearPhonePinIfIdle;

  private void clearPhonePinIfIdle()
  {
    if (mPanels == null || mPanels.mode() != MotoPanels.Mode.PLACE)
      mActivity.getMapScene().clearSelectedPlace();
  }

  private boolean isBannerBusy()
  {
    return mBannerCall || SystemClock.elapsedRealtime() < mBannerUntilMs;
  }

  private void hideBanner()
  {
    mBannerCall = false;
    mBannerUntilMs = 0;
    mBannerIconHash = "";
    mBannerActionRun = null;
    Runnable onDismiss = mBannerDismissRun;
    mBannerDismissRun = null;
    if (onDismiss != null)
      onDismiss.run();
    mBannerCountdown.animate().cancel();
    mBannerCountdown.setVisibility(GONE);
    mBanner.animate()
        .alpha(0f)
        .translationY(-dp(40))
        .setDuration(220L)
        .withEndAction(() -> mBanner.setVisibility(GONE))
        .start();
  }
  private final ImageView mFuel;
  private final TextView mSaveDest;
  private final LinearLayout mNavBox;
  private final ImageView mTurnIcon;
  private final TextView mTurnDist;
  private final TextView mNextStreet;
  // "Next stop: SPBU · 2.1 km" with the stop type icon, while a stop is ahead.
  private final LinearLayout mNextStop;
  private final ImageView mNextStopIcon;
  private final TextView mNextStopText;
  private final TextView mNavAlt;
  private final TextView mArrive;
  private final android.widget.FrameLayout mTurnTile;
  // While a panel covers the left column during navigation, the next turn floats on the map.
  private final LinearLayout mFloatNav;
  private final ImageView mFloatTurn;
  private final TextView mFloatDist;
  private final TextView mFloatStreet;
  private final ImageView mStatusMic;
  private final TextView mRecentre;
  private LinearLayout mEndBox;
  private int mPositionMode = -1;
  /// The forecast tile inside the speed card (navigation off).
  private final MotoWeatherCard mWxBox;
  /// The same tile at the bottom of the direction card (navigation on).
  private final MotoWeatherCard mWxNav;
  @Nullable
  private Messages.Weather mWeather;
  /// One row of the Notifications page; newest first.
  private static final class Notif
  {
    /// Phone notification key, or null for call rows.
    @Nullable
    final String id;
    final String app;
    final String title;
    final String text;
    final String time;
    /// Icon hash, {@link #LOCAL_ICON} + package for the head unit's own notifications, empty when there is none.
    final String icon;

    Notif(@Nullable String id, String app, String title, String text, String time, String icon)
    {
      this.id = id;
      this.app = app;
      this.title = title;
      this.text = text;
      this.time = time;
      this.icon = icon;
    }
  }

  private final List<Notif> mNotifs = new ArrayList<>();
  private static final String LOCAL_ICON = "pkg:";
  private Typeface mCondensed;
  private final TextView mTitle;
  private final TextView mArtist;
  private final ImageView mPlay;
  private final ImageView mNext;
  @Nullable
  private String mMediaTitle;
  @Nullable
  private String mMediaArtist;
  private final List<ImageView> mShortcutViews = new ArrayList<>();
  private final List<ImageView> mActionViews = new ArrayList<>();
  private List<String> mDockItems = new ArrayList<>();
  private final ImageView mApps;
  private final ImageView mMic;
  private TextView mPark;
  private boolean mParked;
  private final LinearLayout mSearchBox;
  private final ImageView mSearchIcon;
  private final TextView mSearchHint;

  private static final float DARK_LUX = 15f;
  private static final float LIGHT_LUX = 60f;
  private static final long THEME_DELAY_MS = 6000L;

  @Nullable
  private final SensorManager mSensorManager;
  @Nullable
  private final Sensor mLightSensor;
  @Nullable
  private Boolean mLightDark;
  @Nullable
  private Boolean mPendingDark;
  private float mLastLux = Float.NaN;
  private static final String KEY_LIGHT_SENSOR_OK = "light_sensor_ok";
  private static final long SUN_CHECK_MS = 60_000L;
  // Until the light sensor has seen daylight once, it may be broken or covered, so the theme and the
  // brightness follow sunrise and sunset instead.
  private boolean mLightSensorOk;
  private long mLastSunCheck;
  // Elapsed-realtime start of the current run of lux < DARK_LUX readings (0 = not dark right now).
  // A sensor latched "ok" while the sun says day for >30 min of continuous dark readings is
  // distrusted again, so the latch can never block solar decisions forever (see onLux/updateSunTheme).
  private long mLuxDarkSinceMs;
  // Last location a solar decision was computed at; a >5 km jump (or the first fix) resets mLastSunCheck.
  private double mLastSunLat = Double.NaN;
  private double mLastSunLon = Double.NaN;
  private static final long LUX_DARK_CROSSCHECK_MS = 30 * 60_000L;
  private static final long SUN_POLL_MS = 65_000L;
  private final Runnable mSunCheck = new Runnable() {
    @Override
    public void run()
    {
      // A wake-up left over from before onStop must not restyle a stopped activity:
      // onStart already resets mLastSunCheck, so the next start recomputes anyway.
      if (!mActivity.getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.STARTED))
        return;
      mLastSunCheck = 0;
      updateSunTheme();
    }
  };
  private long mLastDuskCheckMs;
  private long mDuskWarnedDay = Long.MIN_VALUE;
  private final Runnable mApplyPendingTheme = () ->
  {
    if (mPendingDark != null)
      applyLightTheme(mPendingDark);
  };

  private final SensorEventListener mLightListener = new SensorEventListener() {
    @Override
    public void onSensorChanged(SensorEvent event)
    {
      onLux(event.values[0]);
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy)
    {}
  };

  @Nullable
  private Location mLocation;
  private long mFixTime;
  private boolean mProviderEnabled = true;
  private boolean mLocationRunning;
  private int mBatteryPercent = -1;
  private long mLastMapTouch;
  private long mLastRecenter;
  private boolean mPlugged;
  private boolean mCharging;
  private boolean mMediaAccess;
  private boolean mPlaying;

  private final Runnable mTicker = new Runnable() {
    @Override
    public void run()
    {
      updateClock();
      updateSpeed();
      updateNav();
      enforceBars();
      autoRecenter();
      MotoTrips.get(mActivity).tick();
      checkMapUpdate();
      checkHeat();
      updateHomeOilIcon();
      checkOilBanner();
      applyKeepScreenOn();
      updateSunTheme();
      checkDuskWarning();
      MotoWeather.maybeUpdate(mActivity, mWeather, mLocation, MotoLinkServer.get(mActivity)::putWeather);
      // Framework::OnSize resets the visible rect to the whole surface; a no-op while it is unchanged.
      applyVisibleRect();
      mHandler.postDelayed(this, 1000L - System.currentTimeMillis() % 1000L);
    }
  };

  // The screen stays on while charging (on the bike). MotoMainActivity also sets the flag on start and when
  // navigation stops, ignoring the charger, so the 1 s ticker restores it.
  private void applyKeepScreenOn()
  {
    boolean on = mPlugged || MotoConfig.isKeepScreenOnEnabled() || MotoRoutingController.get().isNavigating();
    boolean isOn = (mActivity.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) != 0;
    if (on != isOn)
      MotoFramework.keepScreenOn(on, mActivity.getWindow());
  }

  private final BroadcastReceiver mBatteryReceiver = new BroadcastReceiver() {
    @Override
    public void onReceive(Context context, Intent intent)
    {
      int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
      int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
      int status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
      mPlugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
      mCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL;
      mBatteryPercent = level >= 0 && scale > 0 ? level * 100 / scale : -1;
      applyKeepScreenOn();
      updateBattery();
    }
  };

  private final LocationListener mLocationListener = new LocationListener() {
    @Override
    public void onLocationChanged(@NonNull Location location)
    {
      if (MotoGpsLocation.isSimulationActive())
        return;
      mLocation = location;
      mFixTime = SystemClock.elapsedRealtime();
      onThemeLocationFix(location);
      requestWeatherFromPhoneIfNeeded(false);
      mProviderEnabled = true;
      if (MotoLocationState.getMode() == MotoLocationState.PENDING_POSITION
          || MotoLocationState.getMode() == MotoLocationState.NOT_FOLLOW_NO_POSITION)
        MotoLocationState.setMode(MotoLocationState.FOLLOW);
      MotoGpsLocation.recordGpsHardwareFix();
      MotoGpsLocation.updateLast(location);
      MotoTrips trips = MotoTrips.get(mActivity);
      trips.onLocation(location);
      // A location service may only be started while the app is visible.
      if (trips.isRecording() && mActivity.getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.STARTED))
        MotoTripService.ensureRunning(mActivity);
      updateSpeed();
    }

    @Override
    public void onProviderEnabled(@NonNull String provider)
    {
      mProviderEnabled = true;
      updateSpeed();
    }

    @Override
    public void onProviderDisabled(@NonNull String provider)
    {
      mProviderEnabled = false;
      updateSpeed();
    }
  };

  public static void install(@NonNull MotoMainActivity activity)
  {
    disableOverlayLayers();
    setupVoiceGuidance(activity);
    MotoIgnitionService.start(activity);
    MotoUpdater.cleanup(activity);
    MotoUpdater.watchConnectivity(activity);
    ViewGroup content = activity.findViewById(android.R.id.content);
    View coordinator = activity.findViewById(R.id.coordinator);
    if (content == null || coordinator == null)
      return;
    content.removeView(coordinator);
    LinearLayout column = new LinearLayout(activity);
    column.setOrientation(VERTICAL);
    MotoBar bar = new MotoBar(activity);
    android.widget.FrameLayout row = new android.widget.FrameLayout(activity);
    android.widget.FrameLayout mapCard = new android.widget.FrameLayout(activity) {
      @Override
      public boolean dispatchTouchEvent(android.view.MotionEvent ev)
      {
        bar.mLastMapTouch = SystemClock.elapsedRealtime();
        return super.dispatchTouchEvent(ev);
      }
    };
    mapCard.setClipChildren(false);
    mapCard.setClipToPadding(false);
    mapCard.addView(coordinator, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                             ViewGroup.LayoutParams.MATCH_PARENT));
    bar.mPanels = new MotoPanels(activity, bar.panelHost());
    android.widget.FrameLayout.LayoutParams panelRootLp = new android.widget.FrameLayout.LayoutParams(
        bar.dp(280), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.START);
    panelRootLp.setMargins(bar.dp(10), bar.dp(10), 0, bar.dp(10));
    mapCard.addView(bar.mPanels.mRoot, panelRootLp);
    bar.mMapMask.setVisibility(GONE);
    mapCard.addView(bar.mMapMask, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                              ViewGroup.LayoutParams.MATCH_PARENT));
    android.widget.FrameLayout.LayoutParams popupLp = new android.widget.FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    mapCard.addView(bar.mPanels.mPopup, popupLp);
    // Active navigation map pills (+ Stop, Mute, Exit X) sit at bottom-left of the open right map corridor;
    // Re-centre / My-position sits at bottom-right.
    int edge = bar.dp(12);
    bar.mSaveDest.setMinWidth(bar.dp(88));
    bar.mSaveDest.setPadding(bar.dp(16), 0, bar.dp(16), 0);
    MotoColors.applyPillOutline(bar.mSaveDest);
    bar.mSaveDest.setElevation(bar.dp(6));
    MotoColors.applyOvalOutline(bar.mMuteNav);
    MotoColors.applyOvalOutline(bar.mEndNav);
    bar.mMuteNav.setElevation(bar.dp(6));
    bar.mEndNav.setElevation(bar.dp(6));
    bar.mEndBox = new LinearLayout(activity);
    bar.mEndBox.setOrientation(HORIZONTAL);
    bar.mEndBox.setGravity(Gravity.CENTER_VERTICAL);
    bar.mEndBox.setClipChildren(false);
    bar.mEndBox.setClipToPadding(false);
    LayoutParams stopLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, bar.dp(48));
    stopLp.rightMargin = bar.dp(8);
    bar.mEndBox.addView(bar.mSaveDest, stopLp);
    LayoutParams muteLp = new LayoutParams(bar.dp(48), bar.dp(48));
    muteLp.rightMargin = bar.dp(8);
    bar.mEndBox.addView(bar.mMuteNav, muteLp);
    bar.mEndBox.addView(bar.mEndNav, new LayoutParams(bar.dp(48), bar.dp(48)));
    android.widget.FrameLayout.LayoutParams navBoxLp = new android.widget.FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.START);
    navBoxLp.bottomMargin = edge;
    mapCard.addView(bar.mEndBox, navBoxLp);
    bar.mPills = bar.mEndBox;
    android.widget.FrameLayout.LayoutParams recentreLp = new android.widget.FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.WRAP_CONTENT, bar.dp(48), Gravity.BOTTOM | Gravity.END);
    recentreLp.rightMargin = edge;
    recentreLp.bottomMargin = edge;
    mapCard.addView(bar.mRecentre, recentreLp);
    android.widget.FrameLayout.LayoutParams floatLp = new android.widget.FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
    floatLp.topMargin = bar.dp(10);
    mapCard.addView(bar.mFloatNav, floatLp);
    MotoLocationState.setObserver(mode -> {
      bar.mPositionMode = mode;
      bar.mHandler.post(bar::updateRecentre);
    });
    android.widget.FrameLayout.LayoutParams loaderLp = new android.widget.FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        Gravity.TOP | Gravity.CENTER_HORIZONTAL);
    // Below the 48dp 1-Capsule search bar.
    loaderLp.topMargin = bar.dp(10 + 48 + 10);
    mapCard.addView(bar.mLoader, loaderLp);
    android.widget.FrameLayout.LayoutParams gpsLp = new android.widget.FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.WRAP_CONTENT, bar.dp(34), Gravity.BOTTOM | Gravity.START);
    gpsLp.leftMargin = bar.dp(12);
    gpsLp.bottomMargin = bar.dp(12);
    mapCard.addView(bar.mGpsPill, gpsLp);
    bar.mMapCard = mapCard;
    bar.mRoot = column;
    sBar = bar;
    MotoTrips.get(activity).setListener(bar::onTripFinished);
    MotoLinkServer.get(activity).setPhoneListener(bar);
    // Standalone MapLibre tap & search hooks replace stock OM SearchPageViewModel/PlacePageViewModel.
    coordinator.getViewTreeObserver().addOnGlobalLayoutListener(bar::stylePanels);
    row.setClipChildren(false);
    row.setClipToPadding(false);
    row.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
      if (r - l != or - ol || b - t != ob - ot)
        bar.mHandler.post(bar::applyStage);
    });
    column.setBackgroundColor(Color.TRANSPARENT);
    row.addView(mapCard, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                     ViewGroup.LayoutParams.MATCH_PARENT));
    android.widget.FrameLayout.LayoutParams sideLp = new android.widget.FrameLayout.LayoutParams(
        bar.dp(280), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.START);
    sideLp.setMargins(bar.dp(10), bar.dp(10), 0, bar.dp(10));
    row.addView(bar.mSide, sideLp);
    bar.mPanels.mHeader.setPadding(bar.dp(12), bar.dp(10), bar.dp(12), bar.dp(10));
    column.addView(bar.mPanels.mHeader,
                   new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    // Floating right dock capsule lies over the map's right side without resizing the map surface.
    android.widget.FrameLayout body = new android.widget.FrameLayout(activity);
    body.setClipChildren(false);
    body.setClipToPadding(false);
    body.addView(row, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                  ViewGroup.LayoutParams.MATCH_PARENT));
    android.widget.FrameLayout.LayoutParams barLp = new android.widget.FrameLayout.LayoutParams(
        bar.dp(56), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END);
    barLp.setMargins(0, bar.dp(10), bar.dp(10), bar.dp(10));
    body.addView(bar, barLp);
    bar.addOnLayoutChangeListener((v, l, t, rr, b, ol, ot, or, ob) -> {
      if (rr - l != or - ol)
        bar.mHandler.post(bar::applyStage);
    });
    column.addView(body, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
    content.addView(
        column, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    android.widget.FrameLayout.LayoutParams bannerLp = new android.widget.FrameLayout.LayoutParams(
        bar.dp(520), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
    bannerLp.topMargin = bar.dp(12);
    content.addView(bar.mBanner, bannerLp);
    android.widget.FrameLayout.LayoutParams heatLp = new android.widget.FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        Gravity.TOP | Gravity.CENTER_HORIZONTAL);
    heatLp.topMargin = bar.dp(12);
    content.addView(bar.mHeat, content.indexOfChild(bar.mBanner), heatLp);
    ViewCompat.setOnApplyWindowInsetsListener(column, (v, insets) -> {
      Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
      bar.mInsetLeft = bars.left;
      bar.mInsetTop = bars.top;
      bar.mInsetRight = bars.right;
      bar.mInsetBottom = bars.bottom;
      int m = bar.dp(10);
      for (View box : new View[] {bar.mSide, bar.mPanels.mRoot})
      {
        ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) box.getLayoutParams();
        mlp.leftMargin = m + bars.left;
        mlp.topMargin = m + bars.top;
        mlp.bottomMargin = m + bars.bottom;
        box.setLayoutParams(mlp);
      }
      ViewGroup.MarginLayoutParams dockMlp = (ViewGroup.MarginLayoutParams) bar.getLayoutParams();
      dockMlp.topMargin = m + bars.top;
      dockMlp.rightMargin = m + bars.right;
      dockMlp.bottomMargin = m + bars.bottom;
      bar.setLayoutParams(dockMlp);
      bannerLp.topMargin = bars.top + bar.dp(12);
      bar.mBanner.setLayoutParams(bannerLp);
      heatLp.topMargin = bars.top + bar.dp(12);
      bar.mHeat.setLayoutParams(heatLp);
      bar.applyStage();
      bar.mHandler.post(bar::applyStage);
      WindowInsetsCompat child = new WindowInsetsCompat.Builder(insets)
                                     .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.of(0, 0, 0, 0))
                                     .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 0))
                                     .build();
      ViewCompat.dispatchApplyWindowInsets(coordinator, child);
      return WindowInsetsCompat.CONSUMED;
    });
    activity.getLifecycle().addObserver(bar);
    IntentFilter screenFilter = new IntentFilter();
    screenFilter.addAction(Intent.ACTION_SCREEN_ON);
    screenFilter.addAction(Intent.ACTION_SCREEN_OFF);
    screenFilter.addAction(Intent.ACTION_USER_PRESENT);
    ContextCompat.registerReceiver(activity, bar.mScreenReceiver, screenFilter, ContextCompat.RECEIVER_NOT_EXPORTED);
    column.getViewTreeObserver().addOnWindowFocusChangeListener(hasFocus -> {
      if (hasFocus)
        bar.hideStatusBar();
    });
    bar.attachSearchBox(activity.findViewById(R.id.map_container));
  }

  // Unified 1-Capsule Search + SPBU bar spanning the top of the open right map corridor.
  private static final int SEARCH_WIDTH_DP = 440;

  private void attachSearchBox(@Nullable ViewGroup mapContainer)
  {
    if (!(mapContainer instanceof RelativeLayout))
      return;
    RelativeLayout.LayoutParams lp = new RelativeLayout.LayoutParams(dp(SEARCH_WIDTH_DP), dp(48));
    lp.addRule(RelativeLayout.ALIGN_PARENT_TOP);
    lp.addRule(RelativeLayout.ALIGN_PARENT_START);
    lp.topMargin = dp(10);
    mapContainer.addView(mSearchBox, lp);
    mSearchLp = lp;
    applyStage();
  }

  private static boolean sVoiceListener;

  private static void setupVoiceGuidance(@NonNull Context context)
  {
    // Follow the selected voice's language (MotoVoices.select keeps it in
    // sync); forcing "en" here would clobber an Indonesian voice on restart.
    MotoVoices.Voice voice = MotoVoices.selected(context);
    MotoConfig.TTS.setLanguage(voice != null ? voice.code() : "en");
    MotoConfig.TTS.setEnabled(isVoiceWanted());
    MotoTtsPlayer.State st = MotoTtsPlayer.getState();
    if (st == MotoTtsPlayer.State.READY_ON || st == MotoTtsPlayer.State.READY_OFF || st == MotoTtsPlayer.State.NEEDS_LANGUAGE)
      MotoTtsPlayer.INSTANCE.refreshLanguages();
    if (!sVoiceListener)
    {
      sVoiceListener = true;
      MotoTtsPlayer.addStateChangedListener(() -> {
        if (MotoTtsPlayer.getState() == MotoTtsPlayer.State.READY_OFF && isVoiceWanted())
          MotoTtsPlayer.setEnabled(true);
      });
    }
  }

  private static boolean isVoiceWanted()
  {
    return !sNavVoiceMuted;
  }

  private void setNavVoiceMuted(boolean muted)
  {
    sNavVoiceMuted = muted;
    MotoConfig.TTS.setEnabled(!muted);
    if (muted)
    {
      clearSpeechQueue();
      MotoTtsPlayer.setEnabled(false);
      MotoTtsPlayer.INSTANCE.stop();
    }
    else
    {
      MotoTtsPlayer.setEnabled(true);
      setupVoiceGuidance(mActivity);
    }
    styleMuteNav();
  }

  private void styleMuteNav()
  {
    if (mColors == null)
      return;
    if (sNavVoiceMuted)
    {
      mMuteNav.setImageResource(R.drawable.ic_moto_volume_off);
      mMuteNav.setBackground(MotoColors.oval(mColors.warn));
      mMuteNav.setColorFilter(Color.luminance(mColors.warn) < 0.4f ? 0xFFFFFFFF : 0xFF2B1D00);
      mMuteNav.setContentDescription(MotoI18n.t("Unmute voice guidance"));
    }
    else
    {
      mMuteNav.setImageResource(R.drawable.ic_moto_volume);
      mMuteNav.setBackground(MotoColors.hudSurface(getContext(), mColors, 24));
      mMuteNav.setColorFilter(mColors.text);
      mMuteNav.setContentDescription(MotoI18n.t("Mute voice guidance"));
    }
  }

  private long mLastUpdateCheck = SystemClock.elapsedRealtime() - 29 * 60_000L;

  private void checkMapUpdate()
  {
    long now = SystemClock.elapsedRealtime();
    if (now - mLastUpdateCheck < 30 * 60_000L)
      return;
    mLastUpdateCheck = now;
    if (!MotoSettingsActivity.isMapsAutoUpdate(getContext()) || MotoRoutingController.get().isNavigating() || mRiding
        || !isUnmeteredWifi())
      return;
    // RYDNEX updates are checked by MotoUpdater.watchConnectivity() whenever the head unit gets internet.
    MotoMapsUpdater.autoUpdate(getContext());
  }

  private boolean isUnmeteredWifi()
  {
    android.net.ConnectivityManager cm =
        (android.net.ConnectivityManager) getContext().getSystemService(Context.CONNECTIVITY_SERVICE);
    if (cm == null)
      return false;
    android.net.NetworkCapabilities caps = cm.getNetworkCapabilities(cm.getActiveNetwork());
    return caps != null && caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)
 && caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
 && caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED);
  }

  private static final float RIDING_ON_KMH = 15f;
  private static final float RIDING_OFF_KMH = 5f;
  private static final long RIDING_OFF_MS = 20_000L;
  private boolean mRiding;
  private static volatile boolean sRiding;

  public static boolean isRiding()
  {
    return sRiding;
  }

  /// True while a full menu screen (Bookmarks or Trip planner) is open.
  public static boolean isMenuScreenOpen()
  {
    return sBar != null && sBar.mPanels != null && sBar.mPanels.isScreen();
  }
  private long mSlowSince;

  // Rest reminder: accumulated moving time this navigation session.
  private static final long REST_WARN_AFTER_MS = 2 * 60 * 60_000L;
  private long mRideAccumMs;
  private long mRestWarnedAtAccumMs;
  private long mLastRideTickMs;
  private double mPrevRideLat = Double.NaN;
  private double mPrevRideLon = Double.NaN;

  // Riding warnings: overspeed edge + sharp bends precomputed per route.
  private static final long OVERSPEED_WARN_COOLDOWN_MS = 30_000L;
  private boolean mWasOverSpeed;
  private long mOverSpeedWarnedAtMs;
  private long mRouteSignature;
  private long mRouteBendsCheckedAtMs;
  private double[] mRouteCumulative = new double[0];
  private final java.util.List<Double> mSharpBends = new java.util.ArrayList<>();
  private final java.util.Set<Double> mWarnedBends = new java.util.HashSet<>();

  private void updateRiding(boolean fresh, float kmh, @Nullable android.location.Location loc)
  {
    long now = SystemClock.elapsedRealtime();
    accumulateRideTime(fresh, kmh, now, loc);
    if (!mRiding)
    {
      if (fresh && kmh >= RIDING_ON_KMH)
      {
        mRiding = true;
        mSlowSince = 0;
        applyRiding();
      }
      return;
    }
    if (fresh && kmh >= RIDING_OFF_KMH)
    {
      mSlowSince = 0;
      return;
    }
    if (mSlowSince == 0)
      mSlowSince = now;
    else if (now - mSlowSince > RIDING_OFF_MS)
    {
      mRiding = false;
      applyRiding();
    }
  }

  /// Accumulates time actually spent moving under vehicle navigation (stopped
  /// time at lights/rest areas does not count) and warns every REST_WARN_AFTER_MS.
  private void accumulateRideTime(boolean fresh, float kmh, long now, @Nullable android.location.Location loc)
  {
    MotoRoutingController routing = MotoRoutingController.get();
    boolean navActive = routing != null && routing.isNavigating() && routing.isVehicleRouterType();
    if (navActive && mLastRideTickMs > 0 && now - mLastRideTickMs > 60_000L
        && (loc == null || (mFixTime > 0 && mFixTime <= mLastRideTickMs)))
      return;

    long gap = mLastRideTickMs > 0 ? now - mLastRideTickMs : 0;
    mLastRideTickMs = now;

    long credit = 0;
    // A long gap (screen off / activity stopped) is credited from distance
    // travelled even if the bike is already stopped when the screen wakes.
    if (navActive && gap > 60_000L)
    {
      if (loc != null && !Double.isNaN(mPrevRideLat))
      {
        double travelled = approxMeters(mPrevRideLat, mPrevRideLon, loc.getLatitude(), loc.getLongitude());
        if (travelled >= 200.0)
          credit = Math.min(gap, (long) (travelled / Math.max(kmh / 3.6, 8.33) * 1000));
      }
    }
    else if (navActive && fresh && kmh >= RIDING_OFF_KMH)
    {
      credit = Math.min(gap, 60_000L);
    }

    if (loc != null)
    {
      if (navActive)
      {
        mPrevRideLat = loc.getLatitude();
        mPrevRideLon = loc.getLongitude();
      }
      else
      {
        mPrevRideLat = Double.NaN;
        mPrevRideLon = Double.NaN;
      }
    }

    if (!navActive)
      return;
    mRideAccumMs += credit;
    if (credit <= 0 && (!fresh || kmh < RIDING_OFF_KMH))
      return;
    if (isBannerBusy() || mRideAccumMs - mRestWarnedAtAccumMs < REST_WARN_AFTER_MS)
      return;
    mRestWarnedAtAccumMs = mRideAccumMs;
    String title = MotoI18n.t("Time for a rest");
    String msg = MotoI18n.t("You have been riding a while. Time for a rest break.");
    showBanner(MotoI18n.t("Rest reminder"), title, msg, false, 8000L);
    bannerGlyph(R.drawable.ic_moto_info, mColors.accent);
    speakWarning(title + ". " + msg);
  }

  /// Overspeed and sharp-curve warnings while navigating (banner + voice).
  /// Overspeed fires on the rising edge only, with a cooldown; sharp bends are
  /// precomputed from the route polyline and warned once each within 500 m.
  private void checkRidingWarnings(@NonNull android.location.Location loc, float kmh)
  {
    MotoRoutingController routing = MotoRoutingController.get();
    if (routing == null || !routing.isNavigating() || !routing.isVehicleRouterType())
    {
      mWasOverSpeed = false;
      return;
    }
    long now = SystemClock.elapsedRealtime();

    MotoRoutingInfo info = routing.getCachedRoutingInfo();
    // speedLimitMps == 0 means "no limit" (kNoneMaxSpeed), not a 0 km/h limit.
    if (info != null && info.speedLimitMps > 0)
    {
      double limitKmh = info.speedLimitMps * 3.6;
      boolean exceeded = kmh > limitKmh + Math.max(5.0, limitKmh * 0.1);
      boolean suppressed =
          exceeded && !mWasOverSpeed && (isBannerBusy() || now - mOverSpeedWarnedAtMs < OVERSPEED_WARN_COOLDOWN_MS);
      if (exceeded && !mWasOverSpeed && !suppressed)
      {
        mOverSpeedWarnedAtMs = now;
        String title = MotoI18n.t("Over the speed limit");
        String msg = String.format(java.util.Locale.US, MotoI18n.t("Limit %d km/h"), Math.round(limitKmh));
        showBanner(MotoI18n.t("Traffic data"), title, msg, false, 8000L);
        bannerGlyph(R.drawable.ic_moto_info, 0xFFD32F2F);
        speakWarning(title + ". " + msg);
        mWasOverSpeed = true;
      }
      else if (!exceeded)
        mWasOverSpeed = false;
      // Suppressed edge: mWasOverSpeed stays false so the warning retries
      // on the next tick once the banner/cooldown clears.
    }
    else
    {
      mWasOverSpeed = false;
    }

    if (kmh < 30f)
      return;
    ensureSharpBends(now);
    if (mSharpBends.isEmpty() || mRouteCumulative.length == 0)
      return;
    double[] line = mRouteLine;
    if (line == null)
      return;
    int riderIdx = nearestRouteIndex(line, loc.getLatitude(), loc.getLongitude());
    if (riderIdx < 0)
      return;
    double riderAt = mRouteCumulative[riderIdx];
    // Warn ~25 s ahead at speed (500 m floor in town): a fixed 500 m at
    // 100 km/h is only ~18 s of reaction time.
    double warnAheadMax = Math.max(500.0, kmh * 7.0);
    for (double bendAt : mSharpBends)
    {
      double ahead = bendAt - riderAt;
      if (ahead < 80.0 || ahead > warnAheadMax || mWarnedBends.contains(bendAt))
        continue;
      if (isBannerBusy())
        return;
      mWarnedBends.add(bendAt);
      String title = MotoI18n.t("Sharp curve ahead");
      String msg = formatAhead(ahead);
      showBanner(MotoI18n.t("Traffic data"), title, msg, false, 8000L);
      bannerGlyph(R.drawable.ic_moto_info, mColors.accent);
      speakWarning(title + (msg.isEmpty() ? "" : ". " + msg));
      return;
    }
  }

  private double[] mRouteLine;

  /// Recomputes sharp bends when the route changes (checked at most every 30 s:
  /// fetching the whole route line every tick would be wasteful).
  private void ensureSharpBends(long now)
  {
    if (now - mRouteBendsCheckedAtMs < 30_000L && mRouteLine != null)
      return;
    mRouteBendsCheckedAtMs = now;
    double[] line;
    try
    {
      line = MotoFramework.nativeGetRouteLine();
    }
    catch (UnsatisfiedLinkError e)
    {
      return;
    }
    if (line == null || line.length < 4)
      return;
    long signature = routeSignature(line);
    if (signature == mRouteSignature && mRouteLine != null)
      return;
    mRouteSignature = signature;
    mRouteLine = line;
    mWarnedBends.clear();
    computeSharpBends(line);
  }

  private static long routeSignature(double[] line)
  {
    int mid = line.length / 2 & ~1;
    long h = line.length;
    h = h * 31 + Double.doubleToLongBits(line[0]);
    h = h * 31 + Double.doubleToLongBits(line[1]);
    h = h * 31 + Double.doubleToLongBits(line[mid]);
    h = h * 31 + Double.doubleToLongBits(line[mid + 1]);
    h = h * 31 + Double.doubleToLongBits(line[line.length - 2]);
    h = h * 31 + Double.doubleToLongBits(line[line.length - 1]);
    return h;
  }

  private void computeSharpBends(double[] line)
  {
    int pairs = line.length / 2;
    double[] cumulative = new double[pairs];
    for (int i = 1; i < pairs; i++)
      cumulative[i] = cumulative[i - 1] + segmentMeters(line, i - 1, i);
    mRouteCumulative = cumulative;
    mSharpBends.clear();
    double kx = 111_320.0;
    for (int i = 1; i + 1 < pairs; i++)
    {
      int j = i;
      while (j > 0 && cumulative[i] - cumulative[j] < 40.0)
        j--;
      int k = i;
      while (k + 1 < pairs && cumulative[k] - cumulative[i] < 40.0)
        k++;
      if (j == i || k == i)
        continue;
      double lat0 = line[i * 2];
      double cosLat = Math.cos(Math.toRadians(lat0));
      double v1x = (line[i * 2 + 1] - line[j * 2 + 1]) * kx * cosLat;
      double v1y = (lat0 - line[j * 2]) * 110_540.0;
      double v2x = (line[k * 2 + 1] - line[i * 2 + 1]) * kx * cosLat;
      double v2y = (line[k * 2] - lat0) * 110_540.0;
      double cross = v1x * v2y - v1y * v2x;
      double dot = v1x * v2x + v1y * v2y;
      double angle = Math.abs(Math.toDegrees(Math.atan2(cross, dot)));
      if (angle < 50.0)
        continue;
      if (!mSharpBends.isEmpty() && cumulative[i] - mSharpBends.get(mSharpBends.size() - 1) < 80.0)
        continue;
      mSharpBends.add(cumulative[i]);
    }
  }

  private static double segmentMeters(double[] line, int a, int b)
  {
    double lat1 = line[a * 2];
    double lon1 = line[a * 2 + 1];
    double lat2 = line[b * 2];
    double lon2 = line[b * 2 + 1];
    double kx = 111_320.0 * Math.cos(Math.toRadians((lat1 + lat2) / 2));
    double dx = (lon2 - lon1) * kx;
    double dy = (lat2 - lat1) * 110_540.0;
    return Math.hypot(dx, dy);
  }

  private int nearestRouteIndex(double[] line, double lat, double lon)
  {
    int pairs = line.length / 2;
    int step = Math.max(1, pairs / 400);
    int bestIdx = -1;
    double best = Double.MAX_VALUE;
    for (int i = 0; i < pairs; i += step)
    {
      double d = segmentMetersPoint(line, i, lat, lon);
      if (d < best)
      {
        best = d;
        bestIdx = i;
      }
    }
    // Refine around the coarse winner so the rider's along-route position
    // is exact even on very long routes (strided sampling alone would
    // quantize it by kilometres and bend windows would be missed).
    if (bestIdx >= 0)
    {
      int lo = Math.max(0, bestIdx - step);
      int hi = Math.min(pairs - 1, bestIdx + step);
      for (int i = lo; i <= hi; i++)
      {
        double d = segmentMetersPoint(line, i, lat, lon);
        if (d < best)
        {
          best = d;
          bestIdx = i;
        }
      }
    }
    return bestIdx;
  }

  private static double segmentMetersPoint(double[] line, int idx, double lat, double lon)
  {
    double rl = line[idx * 2];
    double dx = (lon - line[idx * 2 + 1]) * 111_320.0 * Math.cos(Math.toRadians(rl));
    double dy = (lat - rl) * 110_540.0;
    return Math.hypot(dx, dy);
  }

  private static double approxMeters(double lat1, double lon1, double lat2, double lon2)
  {
    double dx = (lon2 - lon1) * 111_320.0 * Math.cos(Math.toRadians((lat1 + lat2) / 2));
    double dy = (lat2 - lat1) * 110_540.0;
    return Math.hypot(dx, dy);
  }

  private boolean searchLockedWhileRiding()
  {
    return mRiding && MotoSettingsActivity.isSearchDisabledWhileRiding(getContext());
  }

  public static void refreshSearchLock()
  {
    if (sBar != null)
      sBar.mHandler.post(sBar::updatePending);
  }

  private void applyRiding()
  {
    sRiding = mRiding;
    if (searchLockedWhileRiding() && mPanels != null && mPanels.mode() == MotoPanels.Mode.SAVED)
      mPanels.close();
    updateFocus();
    updatePending();
    mApps.setAlpha(mRiding ? 0.35f : 1f);
    View zoom = mActivity.findViewById(R.id.zoom_buttons_container);
    if (zoom != null)
      zoom.setVisibility(mRiding || MotoRoutingController.get().isNavigating() ? GONE : VISIBLE);
  }

  private void searchFuel()
  {
    runUnlocked(() -> mActivity.showSearch("Gas station ", "en", false));
  }

  private static void disableOverlayLayers()
  {
    if (MotoFramework.nativeIsTransitSchemeEnabled())
    {
      MotoFramework.nativeSaveSettingSchemeEnabled(false);
      MotoFramework.nativeSetTransitSchemeEnabled(false);
    }
    if (MotoFramework.nativeIsIsolinesLayerEnabled())
      MotoFramework.nativeSetIsolinesLayerEnabled(false);
    if (MotoFramework.nativeIsOutdoorsLayerEnabled())
      MotoFramework.nativeSetOutdoorsLayerEnabled(false);
  }

  private MotoBar(@NonNull MotoMainActivity activity)
  {
    super(activity);
    mActivity = activity;
    mMedia = new MotoMedia(activity);
    mLocationManager = activity.getSystemService(LocationManager.class);
    mSensorManager = activity.getSystemService(SensorManager.class);
    mLightSensor = mSensorManager == null ? null : mSensorManager.getDefaultSensor(Sensor.TYPE_LIGHT);
    mLightSensorOk = mLightSensor != null
                  && activity.getSharedPreferences("moto", Context.MODE_PRIVATE).getBoolean(KEY_LIGHT_SENSOR_OK, false);
    mVoiceLauncher =
        activity.registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
          ArrayList<String> heard = result.getData() == null
                                      ? null
                                      : result.getData().getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
          if (result.getResultCode() == Activity.RESULT_OK && heard != null && !heard.isEmpty())
            handleVoice(heard);
        });
    mColors = MotoColors.of(activity);
    String forced = activity.getSharedPreferences("moto", Context.MODE_PRIVATE).getString("forced_theme", "auto");
    sForcedDark = "dark".equals(forced) ? Boolean.TRUE : "light".equals(forced) ? Boolean.FALSE : null;

    // Floating right dock capsule: shortcuts on top, tonal mic and crimson 9-dots app drawer at the bottom.
    setOrientation(VERTICAL);
    setGravity(Gravity.CENTER_HORIZONTAL);
    setPadding(0, dp(6), 0, dp(6));
    MotoColors.applyRoundOutline(this, 22);
    setElevation(dp(6));
    mMapMask = new MotoCornerMask(activity, dp(24));
    // A compact pill on top of the map, so the route being built stays visible underneath.
    mLoader = new LinearLayout(activity);
    mLoader.setOrientation(HORIZONTAL);
    mLoader.setGravity(Gravity.CENTER_VERTICAL);
    mLoader.setPadding(dp(16), dp(8), dp(8), dp(8));
    mLoader.setElevation(dp(8));
    mLoader.setVisibility(GONE);
    mLoaderSpinner = new android.widget.ProgressBar(activity);
    mLoaderSpinner.setIndeterminate(true);
    mLoader.addView(mLoaderSpinner, new LayoutParams(dp(28), dp(28)));
    mLoaderText = text(17, true);
    mLoaderText.setSingleLine(true);
    mLoaderText.setEllipsize(TextUtils.TruncateAt.END);
    mLoaderText.setPadding(dp(12), 0, dp(16), 0);
    // Keeps Cancel inside the pill on a narrow map.
    mLoaderText.setMaxWidth(dp(240));
    mLoader.addView(mLoaderText,
                    new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    mLoaderCancel = text(15, true);
    mLoaderCancel.setText(MotoI18n.t("Cancel"));
    mLoaderCancel.setGravity(Gravity.CENTER);
    mLoaderCancel.setPadding(dp(16), 0, dp(16), 0);
    mLoaderCancel.setOnClickListener(v -> endNavigation());
    mLoader.addView(mLoaderCancel, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40)));

    mGpsPill = text(15, true);
    mGpsPill.setGravity(Gravity.CENTER_VERTICAL);
    mGpsPill.setCompoundDrawablePadding(dp(6));
    mGpsPill.setPadding(dp(12), 0, dp(14), 0);
    mGpsPill.setElevation(dp(6));
    mGpsPill.setVisibility(GONE);

    mMic = roundButton(R.drawable.ic_moto_mic, 44);
    mMic.setContentDescription(MotoI18n.t("Voice command"));
    mMic.setOnClickListener(v -> runUnlocked(this::startVoice));
    // Time left, date over the batteries right: wrapped in its own hudSurface(18) capsule (height dp(46)).
    mStatus = new LinearLayout(activity);
    mStatus.setOrientation(HORIZONTAL);
    mStatus.setGravity(Gravity.CENTER_VERTICAL);
    mStatus.setPadding(dp(12), 0, dp(12), 0);
    MotoColors.applyRoundOutline(mStatus, 18);
    mStatus.setElevation(dp(6));
    mStatusMic = roundButton(R.drawable.ic_moto_mic, 36);
    mStatusMic.setOnClickListener(v -> runUnlocked(this::startVoice));
    mStatusMic.setVisibility(GONE);
    LayoutParams statusMicLp = new LayoutParams(dp(36), dp(36));
    statusMicLp.rightMargin = dp(8);
    mStatus.addView(mStatusMic, statusMicLp);
    mClock = text(28f, true);
    mClock.setSingleLine(true);
    mStatus.addView(mClock, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    LinearLayout dateCol = new LinearLayout(activity);
    dateCol.setOrientation(VERTICAL);
    dateCol.setGravity(Gravity.END);
    mDate = text(12f, false);
    mDate.setSingleLine(true);
    dateCol.addView(mDate, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    LinearLayout battRow = new LinearLayout(activity);
    battRow.setOrientation(HORIZONTAL);
    battRow.setGravity(Gravity.CENTER_VERTICAL);
    battRow.setPadding(0, dp(2), 0, 0);
    mBatteryIcon = icon(R.drawable.ic_moto_battery);
    battRow.addView(mBatteryIcon, new LayoutParams(dp(17), dp(17)));
    mBatteryText = text(12.5f, true);
    mBatteryText.setSingleLine(true);
    battRow.addView(mBatteryText);
    mPhoneIcon = icon(R.drawable.ic_moto_phone);
    LayoutParams phoneLp = new LayoutParams(dp(17), dp(17));
    phoneLp.leftMargin = dp(7);
    battRow.addView(mPhoneIcon, phoneLp);
    mPhoneText = text(12.5f, true);
    mPhoneText.setSingleLine(true);
    battRow.addView(mPhoneText);
    mSignalIcon = new ImageView(activity);
    mSignalIcon.setImageDrawable(mSignal);
    LayoutParams signalLp = new LayoutParams(dp(17), dp(14));
    signalLp.leftMargin = dp(7);
    signalLp.rightMargin = dp(3);
    battRow.addView(mSignalIcon, signalLp);
    mSignalText = text(12.5f, true);
    mSignalText.setSingleLine(true);
    battRow.addView(mSignalText);
    mHomeOilIcon = icon(R.drawable.ic_moto_engine);
    mHomeOilIcon.setContentDescription(MotoI18n.t("Maintenance"));
    mHomeOilIcon.setVisibility(GONE);
    mHomeOilIcon.setOnClickListener(
        v -> runUnlocked(() -> mActivity.startActivity(new Intent(mActivity, MotoMaintenanceActivity.class))));
    LayoutParams oilLp = new LayoutParams(dp(17), dp(17));
    oilLp.leftMargin = dp(7);
    battRow.addView(mHomeOilIcon, oilLp);
    dateCol.addView(battRow,
                    new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    mStatus.addView(dateCol,
                    new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

    mSide = new LinearLayout(activity);
    mSide.setOrientation(VERTICAL);
    mSide.setClipChildren(false);
    mSide.setClipToPadding(false);
    mSide.setBackgroundColor(Color.TRANSPARENT);
    // Taps on the gaps and non-clickable cards must not fall through to the map (pin dialog).
    mSide.setClickable(true);

    mInfoCard = new android.widget.FrameLayout(activity);
    mInfoCard.setClipChildren(false);
    mInfoCard.setClipToPadding(false);

    mSpeedCard = new MotoSpeedCard(activity);
    mSpeedCard.setElevation(dp(6));
    mSpeedCard.setOnSpeedClickListener(() -> {
      if (!mRiding)
        runUnlocked(() -> mActivity.startActivity(new Intent(mActivity, MotoTripsActivity.class)));
    });
    mInfoCard.addView(mSpeedCard, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                              ViewGroup.LayoutParams.MATCH_PARENT));

    mWxBox = new MotoWeatherCard(activity);
    mSpeedCard.setTile(mWxBox);
    mWxBox.setOnClickListener(v -> {
      if (mWeather != null && mPanels != null)
        mPanels.openWeather(mWeather);
    });
    mWxNav = new MotoWeatherCard(activity);
    mWxNav.setOnClickListener(v -> {
      if (mWeather != null && mPanels != null)
        mPanels.openWeather(mWeather);
    });

    mNavBox = new LinearLayout(activity);
    mNavBox.setOrientation(VERTICAL);
    // Spec home-cards-merged.html: turn arrow | line | distance, street, a line, then the data two per row
    // (speed | altitude, time left | arrival); the weather tile along the bottom.
    LinearLayout turnRow = new LinearLayout(activity);
    turnRow.setOrientation(HORIZONTAL);
    turnRow.setGravity(Gravity.CENTER_VERTICAL);
    mTurnTile = new android.widget.FrameLayout(activity);
    mTurnTile.setBackground(MotoColors.rounded(kTurnTile, dp(18)));
    mTurnIcon = new ImageView(activity);
    mTurnIcon.setColorFilter(0xFFFFFFFF);
    mTurnTile.addView(mTurnIcon, new android.widget.FrameLayout.LayoutParams(dp(68), dp(68), Gravity.CENTER));
    turnRow.addView(mTurnTile, new LayoutParams(dp(92), dp(92)));
    mVDivider = new View(activity);
    LayoutParams vDivLp = new LayoutParams(Math.max(1, dp(1) / 2), ViewGroup.LayoutParams.MATCH_PARENT);
    vDivLp.leftMargin = dp(10);
    vDivLp.rightMargin = dp(10);
    turnRow.addView(mVDivider, vDivLp);
    LinearLayout turnText = new LinearLayout(activity);
    turnText.setOrientation(VERTICAL);
    mTurnDist = text(28f, true);
    mTurnDist.setSingleLine(true);
    mTurnDist.setIncludeFontPadding(false);
    turnText.addView(mTurnDist);
    mNextStreet = text(16f, true);
    mNextStreet.setSingleLine(true);
    mNextStreet.setEllipsize(TextUtils.TruncateAt.END);
    mNextStreet.setPadding(0, dp(2), 0, 0);
    turnText.addView(mNextStreet);
    mDivider = new View(activity);
    LayoutParams divLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1) / 2));
    divLp.topMargin = dp(6);
    divLp.bottomMargin = dp(6);
    turnText.addView(mDivider, divLp);
    mNavSpeed = text(16.5f, true);
    mNavSpeedUnit = text(12.5f, false);
    mNavSpeedUnit.setText(" km/h");
    mNavAlt = text(16.5f, true);
    TextView altUnit = text(12.5f, false);
    altUnit.setText(" m");
    mEtaTime = text(16.5f, true);
    TextView leftLabel = text(12.5f, false);
    leftLabel.setText(MotoI18n.t(" left"));
    mArrive = text(16.5f, true);
    TextView arriveLabel = text(12.5f, false);
    arriveLabel.setText(MotoI18n.t(" arrive"));
    mNavLabels = new TextView[] {mNavSpeedUnit, altUnit, leftLabel, arriveLabel};
    mNavIcons = new ImageView[4];
    mNavSeps = new View[2];
    turnText.addView(
        navRow(0, R.drawable.ic_moto_speedo, mNavSpeed, mNavSpeedUnit, R.drawable.ic_moto_mountain, mNavAlt, altUnit));
    LinearLayout row2 =
        navRow(1, R.drawable.ic_moto_clock, mEtaTime, leftLabel, R.drawable.ic_moto_flag, mArrive, arriveLabel);
    LayoutParams row2Lp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    row2Lp.topMargin = dp(5);
    turnText.addView(row2, row2Lp);
    turnRow.addView(turnText, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    // The turn row sits centred in the space above the tile, so a taller card doesn't leave a gap under it.
    mNavBox.addView(turnRow, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
    mNextStop = new LinearLayout(activity);
    mNextStop.setOrientation(HORIZONTAL);
    mNextStop.setGravity(Gravity.CENTER_VERTICAL);
    mNextStopIcon = new ImageView(activity);
    LayoutParams nsIconLp = new LayoutParams(dp(20), dp(20));
    nsIconLp.rightMargin = dp(8);
    mNextStop.addView(mNextStopIcon, nsIconLp);
    mNextStopText = text(14, false);
    mNextStopText.setSingleLine(true);
    mNextStopText.setEllipsize(TextUtils.TruncateAt.END);
    mNextStop.addView(mNextStopText, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    mNextStop.setVisibility(GONE);
    LayoutParams nsLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    nsLp.topMargin = dp(8);
    mNavBox.addView(mNextStop, nsLp);
    LayoutParams wxNavLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
    wxNavLp.topMargin = dp(6);
    mNavBox.addView(mWxNav, wxNavLp);
    mFloatNav = new LinearLayout(activity);
    mFloatNav.setOrientation(HORIZONTAL);
    mFloatNav.setGravity(Gravity.CENTER_VERTICAL);
    mFloatNav.setPadding(dp(8), dp(8), dp(14), dp(8));
    mFloatNav.setElevation(dp(10));
    mFloatNav.setVisibility(GONE);
    android.widget.FrameLayout floatTile = new android.widget.FrameLayout(activity);
    floatTile.setBackground(MotoColors.rounded(kTurnTile, dp(10)));
    mFloatTurn = new ImageView(activity);
    mFloatTurn.setColorFilter(0xFFFFFFFF);
    floatTile.addView(mFloatTurn, new android.widget.FrameLayout.LayoutParams(dp(30), dp(30), Gravity.CENTER));
    mFloatNav.addView(floatTile, new LayoutParams(dp(42), dp(42)));
    LinearLayout floatText = new LinearLayout(activity);
    floatText.setOrientation(VERTICAL);
    mFloatDist = text(22, true);
    mFloatDist.setSingleLine(true);
    floatText.addView(mFloatDist);
    mFloatStreet = text(13, true);
    mFloatStreet.setSingleLine(true);
    mFloatStreet.setEllipsize(TextUtils.TruncateAt.END);
    mFloatStreet.setMaxWidth(dp(220));
    floatText.addView(mFloatStreet);
    LayoutParams floatTextLp =
        new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    floatTextLp.leftMargin = dp(10);
    mFloatNav.addView(floatText, floatTextLp);

    mRecentre = new TextView(activity);
    mRecentre.setSingleLine(false);
    mRecentre.setMaxLines(1);
    mRecentre.setHorizontallyScrolling(false);
    mRecentre.setEllipsize(TextUtils.TruncateAt.END);
    mRecentre.setTextSize(TypedValue.COMPLEX_UNIT_SP, MotoUiScale.sp(getContext(), 15f));
    mRecentre.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
    mRecentre.setIncludeFontPadding(false);
    int recMinSp = Math.max(9, Math.round(MotoUiScale.minSp(getContext(), 11f)));
    int recMaxSp = Math.max(recMinSp + 1, Math.round(MotoUiScale.sp(getContext(), 15f)));
    androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
        mRecentre, recMinSp, recMaxSp, 1, TypedValue.COMPLEX_UNIT_SP);
    mRecentre.setGravity(Gravity.CENTER);
    mRecentre.setPadding(dp(16), 0, dp(16), 0);
    mRecentre.setBackground(MotoColors.hudSurface(getContext(), mColors, 24));
    MotoColors.applyPillOutline(mRecentre);
    mRecentre.setElevation(dp(6));
    mRecentre.setVisibility(GONE);
    mRecentre.setOnClickListener(v -> {
      MotoConfig.setLocationRequested();
      MotoLocationState.nativeSwitchToNextMode();
    });
    mMuteNav = roundButton(R.drawable.ic_moto_volume, 48);
    mMuteNav.setContentDescription(MotoI18n.t("Mute voice guidance"));
    mMuteNav.setOnClickListener(v -> setNavVoiceMuted(!sNavVoiceMuted));
    mMuteNav.setVisibility(GONE);
    mEndNav = new TextView(activity);
    mEndNav.setText("✕");
    mEndNav.setContentDescription(MotoI18n.t("End navigation"));
    mEndNav.setTextSize(TypedValue.COMPLEX_UNIT_SP, MotoUiScale.sp(getContext(), 18f));
    mEndNav.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
    mEndNav.setGravity(Gravity.CENTER);
    mEndNav.setTextColor(0xFFFFFFFF);
    mEndNav.setOnClickListener(v -> endNavigation());
    mEndNav.setVisibility(GONE);
    mHeat = new LinearLayout(activity);
    mHeat.setOrientation(HORIZONTAL);
    mHeat.setGravity(Gravity.CENTER_VERTICAL);
    mHeat.setPadding(dp(16), dp(8), dp(6), dp(8));
    mHeat.setElevation(dp(10));
    mHeat.setVisibility(GONE);
    mHeat.setBackground(MotoColors.rounded(0xFFFFB300, dp(22)));
    mHeatText = text(15, true);
    mHeatText.setTextColor(0xFF2B1D00);
    mHeat.addView(mHeatText);
    TextView heatClose = text(18, true);
    heatClose.setText("\u2715");
    heatClose.setTextColor(0xFF2B1D00);
    heatClose.setGravity(Gravity.CENTER);
    heatClose.setOnClickListener(v -> {
      mHeatDismissed = true;
      mHeat.setVisibility(GONE);
    });
    LayoutParams closeLp = new LayoutParams(dp(40), dp(40));
    closeLp.leftMargin = dp(8);
    mHeat.addView(heatClose, closeLp);
    mBanner = new LinearLayout(activity);
    mBanner.setOrientation(VERTICAL);
    mBanner.setClipToOutline(true);
    mBanner.setElevation(dp(14));
    mBanner.setVisibility(GONE);
    LinearLayout bannerRow = new LinearLayout(activity);
    bannerRow.setOrientation(HORIZONTAL);
    bannerRow.setGravity(Gravity.CENTER_VERTICAL);
    bannerRow.setPadding(dp(18), dp(12), dp(14), dp(12));
    mBannerIcon = new ImageView(activity);
    mBannerIcon.setVisibility(GONE);
    LayoutParams bannerIconLp = new LayoutParams(dp(40), dp(40));
    bannerIconLp.rightMargin = dp(14);
    bannerRow.addView(mBannerIcon, bannerIconLp);
    LinearLayout bannerText = new LinearLayout(activity);
    bannerText.setOrientation(VERTICAL);
    bannerRow.addView(bannerText, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    mBannerApp = text(13, true);
    mBannerApp.setSingleLine(true);
    bannerText.addView(mBannerApp);
    mBannerTitle = text(18, true);
    mBannerTitle.setSingleLine(true);
    mBannerTitle.setEllipsize(TextUtils.TruncateAt.END);
    bannerText.addView(mBannerTitle);
    mBannerText = text(15, false);
    mBannerText.setMaxLines(2);
    mBannerText.setEllipsize(TextUtils.TruncateAt.END);
    bannerText.addView(mBannerText);
    mBannerAction = new TextView(activity);
    mBannerAction.setTextSize(TypedValue.COMPLEX_UNIT_SP, MotoUiScale.sp(getContext(), 16));
    mBannerAction.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
    mBannerAction.setTextColor(0xFFFFFFFF);
    mBannerAction.setGravity(Gravity.CENTER);
    mBannerAction.setPadding(dp(22), 0, dp(22), 0);
    mBannerAction.setVisibility(GONE);
    mBannerAction.setOnClickListener(v -> runBannerAction());
    mBannerLater = new TextView(activity);
    mBannerLater.setTextSize(TypedValue.COMPLEX_UNIT_SP, MotoUiScale.sp(getContext(), 16));
    mBannerLater.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
    mBannerLater.setGravity(Gravity.CENTER);
    mBannerLater.setPadding(dp(22), 0, dp(22), 0);
    mBannerLater.setText(MotoI18n.t("Later"));
    mBannerLater.setVisibility(GONE);
    mBannerLater.setOnClickListener(v -> {
      mHandler.removeCallbacks(mHideBanner);
      hideBanner();
    });
    LayoutParams laterLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48));
    laterLp.leftMargin = dp(12);
    bannerRow.addView(mBannerLater, laterLp);
    LayoutParams actionLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48));
    actionLp.leftMargin = dp(12);
    bannerRow.addView(mBannerAction, actionLp);
    mBanner.addView(bannerRow,
                    new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    mBannerCountdown = new View(activity);
    mBannerCountdown.setPivotX(0f);
    mBannerCountdown.setVisibility(GONE);
    mBanner.addView(mBannerCountdown, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3)));
    mBanner.setOnClickListener(v -> {
      if (mBannerActionRun != null)
      {
        runBannerAction();
        return;
      }
      mHandler.removeCallbacks(mHideBanner);
      mHideBanner.run();
    });
    mFuel = new ImageView(activity);
    mFuel.setImageResource(R.drawable.ic_moto_fuel);
    mFuel.setScaleType(ImageView.ScaleType.FIT_CENTER);
    mSaveDest = new TextView(activity);
    mSaveDest.setText(MotoI18n.t("+ Stop"));
    mSaveDest.setSingleLine(false);
    mSaveDest.setMaxLines(1);
    mSaveDest.setHorizontallyScrolling(false);
    mSaveDest.setEllipsize(TextUtils.TruncateAt.END);
    mSaveDest.setTextSize(TypedValue.COMPLEX_UNIT_SP, MotoUiScale.sp(getContext(), 15f));
    mSaveDest.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
    mSaveDest.setIncludeFontPadding(false);
    int stopMinSp = Math.max(9, Math.round(MotoUiScale.minSp(getContext(), 11f)));
    int stopMaxSp = Math.max(stopMinSp + 1, Math.round(MotoUiScale.sp(getContext(), 15f)));
    androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
        mSaveDest, stopMinSp, stopMaxSp, 1, TypedValue.COMPLEX_UNIT_SP);
    mSaveDest.setGravity(Gravity.CENTER);
    mSaveDest.setTextColor(mColors.text);
    mSaveDest.setVisibility(GONE);
    mSaveDest.setOnClickListener(v -> mPanels.openAddStop());
    mNavBox.setVisibility(GONE);
    // Shrinks evenly when the next-stop line leaves too little room for the turn row.
    mInfoCard.addView(new MotoFit(activity, mNavBox),
                      new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                  ViewGroup.LayoutParams.MATCH_PARENT));
    LinearLayout.LayoutParams infoLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, kHomeInfoWeight);
    mSide.addView(mInfoCard, infoLp);

    Typeface condensed = Typeface.create("sans-serif-condensed", Typeface.BOLD);
    mCondensed = condensed;
    mMediaCard = new android.widget.FrameLayout(activity);
    MotoColors.applyRoundOutline(mMediaCard, 22);
    mMediaCard.setElevation(dp(6));
    LinearLayout musicCol = new LinearLayout(activity);
    musicCol.setOrientation(VERTICAL);
    mMediaBox = new LinearLayout(activity);
    mMediaBox.setOrientation(HORIZONTAL);
    mMediaBox.setGravity(Gravity.CENTER_VERTICAL);
    mArt = new ImageView(activity);
    mArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
    mArt.setClipToOutline(true);
    mMediaBox.addView(mArt, new LayoutParams(dp(39), dp(39)));
    LinearLayout texts = new LinearLayout(activity);
    texts.setOrientation(VERTICAL);
    mTitle = text(14.5f, true);
    mTitle.setSingleLine(true);
    mTitle.setEllipsize(TextUtils.TruncateAt.END);
    mArtist = text(12.5f, false);
    mArtist.setSingleLine(true);
    mArtist.setEllipsize(TextUtils.TruncateAt.END);
    // CJK and emoji fallback fonts would make a line taller and push the controls out of the card.
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
    {
      mTitle.setFallbackLineSpacing(false);
      mArtist.setFallbackLineSpacing(false);
    }
    texts.addView(mTitle);
    texts.addView(mArtist);
    mTitle.setOnClickListener(v -> {
      if (!mMediaAccess)
        runUnlocked(()
                        -> mActivity.startActivity(new Intent(mActivity, MotoSettingsActivity.class)
                                                       .putExtra(MotoSettingsActivity.EXTRA_SETUP, true)));
    });
    LayoutParams textsLp = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    textsLp.leftMargin = dp(9);
    textsLp.rightMargin = dp(6);
    mMediaBox.addView(texts, textsLp);
    mPlay = roundButton(R.drawable.ic_moto_play, 32);
    mPlay.setOnClickListener(v -> mMedia.playPause());
    mMediaBox.addView(mPlay, margins(new LayoutParams(dp(32), dp(32)), 5));
    mNext = roundButton(R.drawable.ic_moto_next, 32);
    mNext.setContentDescription(MotoI18n.t("Next track"));
    mNext.setOnClickListener(v -> mMedia.next());
    mNext.setVisibility(GONE);
    mMediaBox.addView(mNext, margins(new LayoutParams(dp(32), dp(32)), 6));
    // Tapping the card opens the last music app; the play button keeps its own tap.
    mMediaCard.setOnClickListener(v -> {
      String app = mMedia.lastApp();
      if (app != null)
        runUnlocked(() -> MotoApps.launchPackage(mActivity, app));
    });
    musicCol.addView(mMediaBox, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
    android.widget.FrameLayout track = new android.widget.FrameLayout(activity);
    mProgressTrack = track;
    mProgressFill = new View(activity);
    mProgressFill.setPivotX(0f);
    track.addView(mProgressFill, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                             ViewGroup.LayoutParams.MATCH_PARENT));
    musicCol.addView(track, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(4)));
    mMediaCard.addView(musicCol, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                             ViewGroup.LayoutParams.MATCH_PARENT));

    // Navigation: music and notifications are two equal cards under the direction card.
    LinearLayout.LayoutParams mediaLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
    mediaLp.topMargin = gap();
    mSide.addView(mMediaCard, mediaLp);
    mNotifCard = new MotoNotifCard(activity, new MotoNotifCard.Listener() {
      @Override
      public void onClearAll()
      {
        clearNotifs();
      }

      @Override
      public void onOpenPhoneLink()
      {
        runUnlocked(()
                        -> mActivity.startActivity(new Intent(mActivity, MotoSettingsActivity.class)
                                                       .putExtra(MotoSettingsActivity.EXTRA_PHONE_LINK, true)));
      }

      @Override
      public void onOpenList()
      {}

      @Override
      public void onItemClick(int index)
      {
        showNotifDialog(index);
      }
    });
    mNotifCard.setElevation(dp(6));
    LinearLayout.LayoutParams notifLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, kHomeNotifWeight);
    notifLp.topMargin = gap();
    mSide.addView(mNotifCard, notifLp);
    LinearLayout.LayoutParams statusLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
    statusLp.topMargin = gap();
    mSide.addView(mStatus, statusLp);
    mWeather = MotoLinkServer.get(activity).getWeather();
    renderNotifs();

    mDock = new LinearLayout(activity);
    mDock.setOrientation(VERTICAL);
    mDock.setGravity(Gravity.CENTER_HORIZONTAL);
    addView(mDock, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    addView(new View(activity), new LayoutParams(1, 0, 1f));
    addView(mMic, new LayoutParams(dp(44), dp(44)));

    // No-root build only: the user taps Park; rooted builds park from the ignition signal instead.
    mPark = text(20, true);
    mPark.setText("P");
    mPark.setGravity(Gravity.CENTER);
    mPark.setTextColor(Color.WHITE);
    mPark.setBackground(parkBackground(false));
    mPark.setContentDescription(MotoI18n.t("Park"));
    mPark.setOnClickListener(v -> togglePark());
    updateParkButton(MotoLinkServer.get(activity).isLinked());
    LayoutParams parkLp = new LayoutParams(dp(44), dp(44));
    parkLp.topMargin = dp(8);
    addView(mPark, parkLp);

    mApps = roundButton(R.drawable.ic_moto_apps, 44);
    mApps.setContentDescription(MotoI18n.t("Apps"));
    mApps.setOnClickListener(v -> {
      if (mRiding)
        toast(MotoI18n.t("Apps are locked while riding"));
      else
        runUnlocked(this::openDrawer);
    });

    LayoutParams appsLp = new LayoutParams(dp(44), dp(44));
    appsLp.topMargin = dp(8);
    addView(mApps, appsLp);
    buildDock();

    mSearchBox = new LinearLayout(activity);
    mSearchBox.setOrientation(HORIZONTAL);
    mSearchBox.setGravity(Gravity.CENTER_VERTICAL);
    mSearchBox.setPadding(0, 0, 0, 0);
    MotoColors.applyPillOutline(mSearchBox);
    mSearchBox.setElevation(dp(6));

    LinearLayout searchTap = new LinearLayout(activity);
    searchTap.setOrientation(HORIZONTAL);
    searchTap.setGravity(Gravity.CENTER_VERTICAL);
    searchTap.setPadding(dp(16), 0, dp(10), 0);
    mSearchIcon = icon(R.drawable.ic_search);
    searchTap.addView(mSearchIcon, new LayoutParams(dp(20), dp(20)));
    mSearchHint = text(15f, false);
    mSearchHint.setText(MotoI18n.t("Search places or addresses"));
    mSearchHint.setSingleLine(true);
    mSearchHint.setEllipsize(TextUtils.TruncateAt.END);
    mSearchHint.setPadding(dp(10), 0, dp(4), 0);
    searchTap.addView(mSearchHint, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    searchTap.setOnClickListener(v -> {
      if (mActivity.getMotoPendingEnd() != null)
        mActivity.cancelMotoPending();
      else if (searchLockedWhileRiding())
        runUnlocked(this::startVoice);
      else
        mActivity.showSearch("");
    });
    mSearchBox.addView(searchTap, new LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

    mSearchDivider = new View(activity);
    mSearchBox.addView(mSearchDivider, new LayoutParams(Math.max(1, dp(1)), dp(24)));

    mFuelBtn = new LinearLayout(activity);
    mFuelBtn.setOrientation(HORIZONTAL);
    mFuelBtn.setGravity(Gravity.CENTER);
    mFuelBtn.setMinimumWidth(dp(76));
    mFuelBtn.setPadding(dp(12), 0, dp(14), 0);
    mFuelBtn.setContentDescription(MotoI18n.t("Nearest gas station"));
    mFuelBtn.setOnClickListener(v -> searchFuel());
    mFuelBtn.addView(mFuel, new LayoutParams(dp(18), dp(18)));
    mFuelLabel = text(13.5f, true);
    mFuelLabel.setSingleLine(true);
    mFuelLabel.setText(MotoI18n.isIndonesian() ? "SPBU" : MotoI18n.t("Fuel"));
    LayoutParams fuelLabelLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    fuelLabelLp.leftMargin = dp(6);
    mFuelBtn.addView(mFuelLabel, fuelLabelLp);
    mSearchBox.addView(mFuelBtn, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));

    mActivity.setMotoPendingListener(this::updatePending);

    applyColors();
    updateClock();
    updateSpeed();
    updateBattery();
  }

  public static void onRoutePlanChanged()
  {
    if (sBar != null)
      sBar.mHandler.post(() -> {
        sBar.mPanels.refresh();
        sBar.updateFocus();
        sBar.updateNav();
        sBar.updateLoader();
      });
  }

  private void onSharedGpsLocation(@NonNull Location location)
  {
    if (mLocation == location)
      return;
    mLocation = location;
    mFixTime = SystemClock.elapsedRealtime();
    onThemeLocationFix(location);
    requestWeatherFromPhoneIfNeeded(false);
    mProviderEnabled = true;
    if (MotoLocationState.getMode() == MotoLocationState.PENDING_POSITION
        || MotoLocationState.getMode() == MotoLocationState.NOT_FOLLOW_NO_POSITION)
      MotoLocationState.setMode(MotoLocationState.FOLLOW);
    updateSpeed();
  }

  public static void onNavigationTick()
  {
    if (sBar != null)
      sBar.mHandler.post(() -> {
        sBar.updateNav();
        sBar.updateNextStop();
        sBar.updateRecentre();
      });
  }

  public static boolean isVoiceMuted()
  {
    return sNavVoiceMuted;
  }

  public static void onMapPlaceSelected(@Nullable MotoMapObject obj)
  {
    if (sBar != null)
      sBar.mHandler.post(() -> sBar.mPanels.setPlace(obj != null && !obj.isTrackRecording() ? obj : null));
  }

  public static boolean openSearch(@Nullable String query)
  {
    if (sBar == null)
      return false;
    sBar.mPanels.openSearch(query);
    return true;
  }

  public static void closePanels()
  {
    if (sBar != null && sBar.mPanels != null)
      sBar.mPanels.close();
  }

  public static void onCompassHeading(float azimuthDeg)
  {
    if (sBar != null && sBar.mSpeedCard != null)
      sBar.mSpeedCard.setCompassHeading(azimuthDeg);
  }

  public static void refreshPositionButton()
  {
    if (sBar != null)
      sBar.updatePositionButton();
  }

  public static void syncTheme()
  {
    if (sBar != null)
      sBar.syncForcedTheme();
  }

  @NonNull
  private MotoPanels.Host panelHost()
  {
    return new MotoPanels.Host() {
      @NonNull
      @Override
      public MotoColors colors()
      {
        return mColors;
      }

      @Override
      public void onPanelModeChanged()
      {
        boolean screen = mPanels.isScreen();
        MotoTrafficOverlay.setMenuScreenOpen(screen);
        mActivity.onMenuScreenChanged(screen);
        setVisibility(screen || MotoRoutingController.get().isNavigating() ? GONE : VISIBLE);
        mHandler.post(MotoBar.this::applyStage);
        mPanels.mHeader.setVisibility(screen ? VISIBLE : GONE);
        updateFocus();
      }

      @Override
      public void navigateToSaved(@NonNull MotoPlaces.Place place)
      {
        navigateToPlace(place);
      }

      @Override
      public void openMenu()
      {
        openDrawer();
        mActivity.overridePendingTransition(R.anim.moto_pop_in, R.anim.moto_pop_out);
      }

      @Override
      public void savePlace(@NonNull String title, double lat, double lon)
      {
        askNickname(MotoI18n.t("Save place"), title, lat, lon);
      }
    };
  }

  private float mStage;
  @Nullable
  private View mPills;
  @Nullable
  private android.animation.ValueAnimator mStageAnim;

  int gap()
  {
    return dp(8);
  }

  private static final int kTurnTile = 0xFF2FA36B;
  /// Card heights from spec home-cards-merged.html: off 150 / 120 / 202; navigating with weather 224 / 124 / 124,
  /// without 154 / 159 / 159 (the direction card loses its weather tile).
  private static final float kHomeInfoWeight = 150f / 120f;
  private static final float kHomeNotifWeight = 202f / 120f;
  private static final float kNavInfoWeight = 2.15f;
  private static final float kNavInfoWeightNoWx = 1.70f;
  private TextView[] mNavLabels;
  private ImageView[] mNavIcons;
  private View[] mNavSeps;

  /// Two direction-card data cells side by side with a short line between: icon, value, dim unit.
  @NonNull
  private LinearLayout navRow(int row, int icon1, @NonNull TextView v1, @NonNull TextView u1, int icon2,
                              @NonNull TextView v2, @NonNull TextView u2)
  {
    LinearLayout r = new LinearLayout(getContext());
    r.setOrientation(HORIZONTAL);
    r.setGravity(Gravity.CENTER_VERTICAL);
    r.addView(navCell(row * 2, icon1, v1, u1), new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    View sep = new View(getContext());
    mNavSeps[row] = sep;
    LayoutParams sepLp = new LayoutParams(Math.max(1, dp(1) / 2), dp(14));
    sepLp.leftMargin = dp(6);
    sepLp.rightMargin = dp(8);
    r.addView(sep, sepLp);
    r.addView(navCell(row * 2 + 1, icon2, v2, u2), new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    return r;
  }

  @NonNull
  private LinearLayout navCell(int index, int icon, @NonNull TextView value, @NonNull TextView unit)
  {
    LinearLayout c = new LinearLayout(getContext());
    c.setOrientation(HORIZONTAL);
    c.setGravity(Gravity.CENTER_VERTICAL);
    ImageView i = new ImageView(getContext());
    i.setImageResource(icon);
    mNavIcons[index] = i;
    LayoutParams iLp = new LayoutParams(dp(17), dp(17));
    iLp.rightMargin = dp(5);
    c.addView(i, iLp);
    value.setSingleLine(true);
    c.addView(value);
    unit.setSingleLine(true);
    unit.setEllipsize(TextUtils.TruncateAt.END);
    c.addView(unit, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    return c;
  }

  private int infoBackground()
  {
    if (!MotoRoutingController.get().isNavigating())
      return mColors.card;
    return Color.luminance(mColors.card) < 0.5f ? 0xFF1F3B2C : 0xFFE6F4EC;
  }

  // Fixed 280dp floating left HUD deck width on the reference 823x387dp cockpit.
  private int sideWidth()
  {
    return dp(280);
  }

  // Search gets a wider floating panel for result rows; kept while the panel slides out.
  private int mPanelWidth;

  private int openLeft()
  {
    return mInsetLeft + dp(10) + (mFocus ? mPanelWidth : sideWidth()) + dp(8);
  }

  private int rightPad()
  {
    if (getVisibility() != VISIBLE)
      return mInsetRight + dp(10);
    int railW = getWidth() > 0 ? getWidth() : dp(56);
    return mInsetRight + dp(10) + railW + dp(8);
  }

  private void applyStage()
  {
    if (mMapCard == null || mMapCard.getWidth() == 0)
      return;
    int side = sideWidth();
    if (mFocus || mPanelWidth == 0)
    {
      int maxSearchW = Math.max(side, mMapCard.getWidth() - dp(120));
      mPanelWidth = mFocus && mPanels.mode() == MotoPanels.Mode.SEARCH ? Math.min(dp(340), maxSearchW) : side;
    }
    for (View v : new View[] {mSide, mPanels.mRoot})
    {
      int w = v == mSide ? side : mPanelWidth;
      ViewGroup.LayoutParams lp = v.getLayoutParams();
      if (lp != null && lp.width != w)
      {
        lp.width = w;
        v.setLayoutParams(lp);
      }
    }
    int left = openLeft();
    int rPad = rightPad();
    setMargins(mLoader, left / 2, rPad / 2);
    if (mLoader.getLayoutParams() instanceof ViewGroup.MarginLayoutParams loaderMlp)
    {
      int loaderTop = mInsetTop + dp(10 + 48 + 10);
      if (loaderMlp.topMargin != loaderTop)
      {
        loaderMlp.topMargin = loaderTop;
        mLoader.setLayoutParams(loaderMlp);
      }
    }
    setMargins(mPanels.mPopup, left, rPad);
    setMargins(mActivity.findViewById(R.id.navigation_frame), left, rPad);
    View mapButtons = mActivity.findViewById(R.id.map_buttons);
    if (mapButtons != null && mapButtons.getLayoutParams() instanceof ViewGroup.MarginLayoutParams btnMlp)
    {
      int wantR = rPad + dp(4);
      int wantB = mInsetBottom + dp(12);
      if (btnMlp.rightMargin != wantR || btnMlp.bottomMargin != wantB)
      {
        btnMlp.rightMargin = wantR;
        btnMlp.bottomMargin = wantB;
        mapButtons.setLayoutParams(btnMlp);
      }
    }
    if (mRecentre.getLayoutParams() instanceof ViewGroup.MarginLayoutParams recMlp)
    {
      int wantR = rPad + dp(4);
      int wantB = mInsetBottom + dp(12);
      if (recMlp.rightMargin != wantR || recMlp.bottomMargin != wantB)
      {
        recMlp.rightMargin = wantR;
        recMlp.bottomMargin = wantB;
        mRecentre.setLayoutParams(recMlp);
      }
    }
    if (mEndBox != null && mEndBox.getLayoutParams() instanceof ViewGroup.MarginLayoutParams endMlp)
    {
      int wantL = left + dp(4);
      int wantB = mInsetBottom + dp(12);
      if (endMlp.leftMargin != wantL || endMlp.bottomMargin != wantB)
      {
        endMlp.leftMargin = wantL;
        endMlp.bottomMargin = wantB;
        mEndBox.setLayoutParams(endMlp);
      }
    }
    if (mGpsPill.getLayoutParams() instanceof ViewGroup.MarginLayoutParams gpsMlp)
    {
      int wantL = left + dp(4);
      int wantB = mInsetBottom + dp(12);
      if (gpsMlp.leftMargin != wantL || gpsMlp.bottomMargin != wantB)
      {
        gpsMlp.leftMargin = wantL;
        gpsMlp.bottomMargin = wantB;
        mGpsPill.setLayoutParams(gpsMlp);
      }
    }
    if (mFloatNav.getLayoutParams() instanceof ViewGroup.MarginLayoutParams fltMlp)
    {
      int wantL = left + dp(4);
      int wantT = mInsetTop + dp(10);
      if (fltMlp.leftMargin != wantL || fltMlp.topMargin != wantT)
      {
        fltMlp.leftMargin = wantL;
        fltMlp.topMargin = wantT;
        mFloatNav.setLayoutParams(fltMlp);
      }
    }
    mActivity.updateCompassOffset(-1, rPad);
    View downloader = mActivity.findViewById(R.id.onmap_downloader);
    if (downloader != null)
      downloader.setTranslationX((left - rPad) / 2f);
    if (mSearchLp != null)
    {
      int wantL = left + dp(4);
      int wantT = mInsetTop + dp(10);
      int width = Math.max(dp(180), mMapCard.getWidth() - wantL - (rPad + dp(4)));
      if (mSearchLp.leftMargin != wantL || mSearchLp.topMargin != wantT || mSearchLp.width != width)
      {
        mSearchLp.leftMargin = wantL;
        mSearchLp.topMargin = wantT;
        mSearchLp.width = width;
        mSearchBox.setLayoutParams(mSearchLp);
      }
    }
    drawStage(mStage);
    applyVisibleRect();
  }

  private void setMargins(@Nullable View v, int left, int right)
  {
    if (v == null || !(v.getLayoutParams() instanceof ViewGroup.MarginLayoutParams lp))
      return;
    if (lp.leftMargin != left || lp.rightMargin != right)
    {
      lp.leftMargin = left;
      lp.rightMargin = right;
      v.setLayoutParams(lp);
    }
  }

  // f = 0: floating HUD deck on the left; f = 1: floating panel in its place. Full-bleed map stays untouched.
  private void drawStage(float f)
  {
    mStage = f;
    int side = sideWidth();
    float slideOut = side + mInsetLeft + dp(20);
    float panelSlide = (mPanelWidth > 0 ? mPanelWidth : side) + mInsetLeft + dp(20);
    mPanels.mRoot.setTranslationX(-panelSlide * (1f - f));
    mPanels.mRoot.setAlpha(f);
    mPanels.mRoot.setClipBounds(null);
    mSide.setTranslationX(-slideOut * f);
    mSide.setAlpha(1f - f);
    if (mEndBox != null)
    {
      boolean navigating = MotoRoutingController.get().isNavigating();
      mEndBox.setAlpha(1f - f);
      mEndBox.setVisibility(!navigating ? GONE : f > 0.02f ? INVISIBLE : VISIBLE);
    }
    mFloatNav.setAlpha(f);
    mFloatNav.setVisibility(f > 0.02f && MotoRoutingController.get().isNavigating() ? VISIBLE : GONE);
  }

  private void applyVisibleRect()
  {
    applyVisibleRect(mFocus);
  }

  public static boolean applyVisibleRectIfShown()
  {
    MotoBar bar = sBar;
    if (bar == null || bar.mMapCard == null || bar.mMapCard.getHeight() == 0)
      return false;
    bar.applyVisibleRect();
    return true;
  }

  private void applyVisibleRect(boolean focus)
  {
    int h = mMapCard == null ? 0 : mMapCard.getHeight();
    if (h == 0)
      return;
    boolean navigating = MotoRoutingController.get().isNavigating();
    int padLeft = openLeft();
    int padRight = rightPad();
    int padTop = (!focus && !navigating && mSearchBox.getVisibility() == VISIBLE)
        ? (mInsetTop + dp(10 + 48 + 8))
        : (mInsetTop + dp(12));
    int padBottom = navigating ? (mInsetBottom + dp(12 + 48 + 6)) : (mInsetBottom + dp(14));
    mActivity.getMapScene().setViewportPadding(padLeft, padTop, padRight, padBottom);
  }

  // Jumps to the end of the panel slide-in instead of animating it.
  private void snapStage()
  {
    if (!mFocus || mMapCard == null)
      return;
    if (mStageAnim != null)
      mStageAnim.cancel();
    drawStage(1f);
    mSide.setVisibility(INVISIBLE);
  }

  private void updateFocus()
  {
    MotoRoutingController rc = MotoRoutingController.get();
    boolean want = mPanels.isOpen();
    if (want == mFocus || mMapCard == null)
      return;
    mFocus = want;
    applyStage();
    boolean bar = !want && !rc.isNavigating();
    mSearchBox.setVisibility(bar ? VISIBLE : GONE);
    // Zoom and location buttons hide while a panel is open, as in the spec; navigation keeps them hidden.
    View zoom = mActivity.findViewById(R.id.zoom_buttons_container);
    if (zoom != null)
      zoom.setVisibility(bar && !mRiding ? VISIBLE : GONE);
    updateRecentre();
    updateGpsPill();
    if (mStageAnim != null)
      mStageAnim.cancel();
    mSide.setVisibility(VISIBLE);
    applyVisibleRect(want);
    mStageAnim = android.animation.ValueAnimator.ofFloat(mStage, want ? 1f : 0f);
    mStageAnim.setDuration(260L);
    mStageAnim.setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f));
    mStageAnim.addUpdateListener(a -> drawStage((float) a.getAnimatedValue()));
    mStageAnim.addListener(new android.animation.AnimatorListenerAdapter() {
      @Override
      public void onAnimationEnd(android.animation.Animator animation)
      {
        if (mStage >= 1f)
          mSide.setVisibility(INVISIBLE);
      }
    });
    mStageAnim.start();
  }

  private void stylePanels()
  {
    for (int id :
         new int[] {R.id.search_container_fragment, R.id.routing_container, R.id.place_page_container_fragment})
    {
      View v = mActivity.findViewById(id);
      if (v != null && v.getVisibility() != GONE)
        v.setVisibility(GONE);
    }
  }

  void setInsets(int top, int right, int bottom)
  {
    setPadding(dp(4), gap() + top, gap() + right, gap() + bottom);
  }

  private void runUnlocked(@NonNull Runnable action)
  {
    KeyguardManager km = mActivity.getSystemService(KeyguardManager.class);
    if (km == null || !km.isKeyguardLocked() || Build.VERSION.SDK_INT < Build.VERSION_CODES.O)
    {
      action.run();
      return;
    }
    Api26Keyguard.dismiss(km, mActivity, action);
  }

  @androidx.annotation.RequiresApi(Build.VERSION_CODES.O)
  private static final class Api26Keyguard
  {
    static void dismiss(@NonNull KeyguardManager km, @NonNull Activity activity, @NonNull Runnable action)
    {
      km.requestDismissKeyguard(activity, new KeyguardManager.KeyguardDismissCallback() {
        @Override
        public void onDismissSucceeded()
        {
          action.run();
        }
      });
    }
  }

  int dp(int value)
  {
    return MotoUiScale.dp(getContext(), value);
  }

  @NonNull
  private LayoutParams margins(@NonNull LayoutParams lp, int left)
  {
    lp.leftMargin = dp(left);
    return lp;
  }

  @NonNull
  /// The mic takes the clock's room while navigating: a smaller clock and status row keep "11:34" from clipping.
  private void sizeStatus(boolean nav)
  {
    mClock.setTextSize(TypedValue.COMPLEX_UNIT_SP, MotoUiScale.sp(getContext(), nav ? 25f : 28f));
    float sp = nav ? 11.5f : 12.5f;
    for (TextView t : new TextView[] {mBatteryText, mPhoneText, mSignalText})
      t.setTextSize(TypedValue.COMPLEX_UNIT_SP, MotoUiScale.sp(getContext(), sp));
    int icon = dp(nav ? 15 : 17);
    int gap = dp(nav ? 5 : 7);
    for (View v : new View[] {mBatteryIcon, mPhoneIcon, mSignalIcon, mHomeOilIcon})
    {
      LayoutParams lp = (LayoutParams) v.getLayoutParams();
      lp.width = icon;
      lp.height = v == mSignalIcon ? dp(nav ? 12 : 14) : icon;
      if (v != mBatteryIcon)
        lp.leftMargin = gap;
      v.setLayoutParams(lp);
    }
  }

  private TextView text(float sp, boolean bold)
  {
    TextView t = new TextView(getContext());
    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, MotoUiScale.sp(getContext(), sp));
    t.setTypeface(Typeface.create(Typeface.DEFAULT, bold ? Typeface.BOLD : Typeface.NORMAL));
    t.setFontFeatureSettings("tnum");
    t.setIncludeFontPadding(false);
    return t;
  }

  @NonNull
  private ImageView icon(int res)
  {
    ImageView v = new ImageView(getContext());
    v.setImageResource(res);
    return v;
  }

  @NonNull
  private ImageView roundButton(int res, int size)
  {
    ImageView v = icon(res);
    int pad = Math.round(dp(size) * 0.22f);
    v.setPadding(pad, pad, pad, pad);
    v.setScaleType(ImageView.ScaleType.FIT_CENTER);
    return v;
  }

  /// Blue parking-sign plate; accent red while parked.
  private android.graphics.drawable.GradientDrawable parkBackground(boolean parked)
  {
    android.graphics.drawable.GradientDrawable bg = MotoColors.rounded(parked ? mColors.accent : 0xFF1565C0, dp(14));
    bg.setStroke(Math.max(1, dp(1)), mColors.hudStroke);
    return bg;
  }

  private void updateParkButton(boolean connected)
  {
    if (mPark == null)
      return;
    if (BuildConfig.MOTO_ROOTED)
    {
      mPark.setVisibility(GONE);
      return;
    }
    if (!connected && mParked)
    {
      mParked = false;
      mPark.setBackground(parkBackground(false));
      mPark.setContentDescription(MotoI18n.t("Park"));
    }
    mPark.setVisibility(connected ? VISIBLE : GONE);
  }

  private void togglePark()
  {
    if (BuildConfig.MOTO_ROOTED || !MotoLinkServer.get(mActivity).isLinked())
      return;
    mParked = !mParked;
    MotoLinkServer.get(mActivity).setBikeParkedManually(mParked);
    mPark.setBackground(parkBackground(mParked));
    mPark.setContentDescription(MotoI18n.t(mParked ? "Parked" : "Park"));
  }

  private void styleRecentreText()
  {
    if (mColors == null)
      return;
    String arrow = "➤  ";
    String label = MotoI18n.t("Re-centre");
    android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder(arrow + label);
    sb.setSpan(new android.text.style.ForegroundColorSpan(0xFF1A73E8), 0, arrow.length(),
               android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    sb.setSpan(new android.text.style.ForegroundColorSpan(mColors.text), arrow.length(), sb.length(),
               android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    mRecentre.setText(sb);
  }

  private void styleInfoCardSurface(boolean navigating)
  {
    if (navigating)
    {
      mInfoCard.setBackground(MotoColors.hudSurface(getContext(), mColors, 22));
      MotoColors.applyRoundOutline(mInfoCard, 22);
      mInfoCard.setElevation(dp(6));
    }
    else
    {
      mInfoCard.setBackground(null);
      mInfoCard.setClipToOutline(false);
      mInfoCard.setElevation(0f);
    }
  }

  private void applyColors()
  {
    MotoColors c = mColors;
    setBackground(MotoColors.hudSurface(getContext(), c, 22));
    mLoader.setBackground(MotoColors.hudSurface(getContext(), c, 24));
    mLoaderSpinner.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(c.accent));
    mLoaderText.setTextColor(c.text);
    mGpsPill.setBackground(MotoColors.hudSurface(getContext(), c, 17));
    mLoaderCancel.setTextColor(c.text);
    mLoaderCancel.setBackground(MotoColors.rounded(c.hudSubtle, dp(20)));
    mSpeedCard.setColors(c);
    mWxBox.setColors(c);
    mWxNav.setColors(c);
    renderWeather();
    renderNotifs();
    mNotifCard.setColors(c);
    mStatus.setBackground(MotoColors.hudSurface(getContext(), c, 18));
    mClock.setTextColor(c.text);
    mDate.setTextColor(c.textDim);
    mSide.setBackgroundColor(Color.TRANSPARENT);
    boolean navigating = MotoRoutingController.get().isNavigating();
    styleInfoCardSurface(navigating);
    updateArt();
    mDivider.setBackgroundColor(c.hudStroke);
    if (mVDivider != null)
      mVDivider.setBackgroundColor(c.hudStroke);
    mNavSpeedUnit.setTextColor(c.textDim);
    mEtaTime.setTextColor(c.text);
    mArrive.setTextColor(c.text);
    mNavAlt.setTextColor(c.text);
    mNextStopText.setTextColor(c.text);
    if (mNavLabels != null)
      for (TextView t : mNavLabels)
        t.setTextColor(c.textDim);
    if (mNavIcons != null)
      for (ImageView i : mNavIcons)
        if (i != null)
          i.setColorFilter(c.textDim);
    if (mNavSeps != null)
      for (View v : mNavSeps)
        if (v != null)
          v.setBackgroundColor(c.hudStroke);
    styleMuteNav();
    mEndNav.setBackground(MotoColors.oval(c.accent));
    mEndNav.setTextColor(c.onAccent);
    if (mRoot != null)
      mRoot.setBackgroundColor(Color.TRANSPARENT);
    mTurnDist.setTextColor(c.text);
    mNextStreet.setTextColor(c.text);
    mPlay.setBackground(MotoColors.oval(c.accent));
    mPlay.setColorFilter(c.onAccent);
    styleDock();
    mApps.setBackground(MotoColors.rounded(c.accent, dp(14)));
    mApps.setColorFilter(c.onAccent);
    mMic.setBackground(MotoColors.rounded(c.hudSubtle, dp(14)));
    mMic.setColorFilter(c.text);
    if (mPark != null)
      mPark.setBackground(parkBackground(mParked));
    mStatusMic.setBackground(MotoColors.oval(c.hudSubtle));
    mStatusMic.setColorFilter(c.text);
    mSaveDest.setBackground(MotoColors.hudSurface(getContext(), c, 24));
    mSaveDest.setTextColor(c.text);
    mRecentre.setBackground(MotoColors.hudSurface(getContext(), c, 24));
    styleRecentreText();
    mFloatNav.setBackground(MotoColors.hudSurface(getContext(), c, 16));
    mFloatDist.setTextColor(c.text);
    mFloatStreet.setTextColor(c.textDim);
    mSearchBox.setBackground(MotoColors.hudSurface(getContext(), c, 24));
    mSearchDivider.setBackgroundColor(c.hudStroke);
    mFuel.setColorFilter(c.accent);
    mFuelLabel.setTextColor(c.text);
    styleBanner();
    updateRecentre();
    updatePending();
    updateBattery();
    updateHomeOilIcon();
    updateSpeed();
    updateMedia(mMediaTitle, mMediaArtist);
    updateArt();
  }

  @Override
  protected void onConfigurationChanged(Configuration newConfig)
  {
    super.onConfigurationChanged(newConfig);
    mColors = MotoColors.of(getContext());
    applyColors();
  }

  private void updateClock()
  {
    Date now = new Date();
    String clock = new SimpleDateFormat("HH:mm", INDONESIA).format(now);
    if (clock.equals(mClock.getText().toString()))
      return;
    mClock.setText(clock);
    // Once a minute: the forecast age, day or night, and the 3 hour expiry of the weather card.
    renderWeather();
    mDate.setText(new SimpleDateFormat("EEE d MMM", INDONESIA).format(now));
  }

  private void updateBattery()
  {
    boolean low = mBatteryPercent >= 0 && mBatteryPercent <= 20 && !mPlugged;
    mBatteryIcon.setImageResource(mPlugged ? R.drawable.ic_moto_bolt : R.drawable.ic_moto_battery);
    mBatteryIcon.setColorFilter(mPlugged ? mColors.ok : low ? mColors.bad : mColors.textDim);
    mBatteryText.setTextColor(low ? mColors.bad : mColors.textDim);
    mBatteryText.setText(mBatteryPercent >= 0 ? mBatteryPercent + "%" : "--");
    updatePhoneStatus();
  }

  private void updatePhoneStatus()
  {
    MotoLinkServer link = MotoLinkServer.get(mActivity);
    boolean connected = link.isLinked();
    int level = link.getPhoneBattery();
    boolean low = connected && level >= 0 && level <= 20 && !link.isPhoneCharging();
    int dim = (mColors.textDim & 0x00FFFFFF) | 0x55000000;
    mPhoneIcon.setColorFilter(!connected ? dim : link.isFinding() ? mColors.accent : low ? mColors.bad : mColors.ok);
    mPhoneText.setTextColor(low ? mColors.bad : mColors.textDim);
    mPhoneText.setText(connected && level >= 0 ? level + "%" : "");
    mPhoneText.setVisibility(connected && level >= 0 ? VISIBLE : GONE);
    mPhoneIcon.setVisibility(connected ? VISIBLE : GONE);
    int signal = connected ? link.getPhoneSignal() : -1;
    mSignal.set(signal, MotoSignalDrawable.colorFor(mColors, signal));
    mSignalIcon.setVisibility(signal >= 0 ? VISIBLE : GONE);
    mSignalText.setTextColor(mColors.textDim);
    mSignalText.setText(link.getPhoneNet());
    mSignalText.setVisibility(signal >= 0 && !link.getPhoneNet().isEmpty() ? VISIBLE : GONE);
    updateParkButton(connected);
    styleDock();
  }

  @Nullable
  private android.widget.FrameLayout mFindModal;

  private void showFindBanner()
  {
    if (mFindModal != null)
      return;
    ViewGroup content = mActivity.findViewById(android.R.id.content);
    if (content == null)
      return;
    android.widget.FrameLayout scrim = new android.widget.FrameLayout(mActivity);
    scrim.setBackgroundColor(0x99000000);
    scrim.setClickable(true);
    LinearLayout card = new LinearLayout(mActivity);
    card.setOrientation(VERTICAL);
    card.setGravity(Gravity.CENTER_HORIZONTAL);
    card.setPadding(dp(32), dp(28), dp(32), dp(24));
    card.setBackground(MotoColors.rounded(mColors.card, dp(28)));
    ImageView icon = new ImageView(mActivity);
    icon.setImageResource(R.drawable.ic_moto_phone);
    icon.setColorFilter(mColors.accent);
    card.addView(icon, new LayoutParams(dp(56), dp(56)));
    TextView title = text(30, true);
    title.setTypeface(mCondensed);
    title.setTextColor(mColors.text);
    title.setText(MotoI18n.t("Ringing your phone"));
    title.setPadding(0, dp(12), 0, dp(4));
    card.addView(title);
    TextView body = text(16, false);
    body.setTextColor(mColors.textDim);
    body.setText(MotoI18n.t("It keeps ringing until you find it"));
    card.addView(body);
    TextView found = text(20, true);
    found.setText(MotoI18n.t("Found it"));
    found.setTextColor(0xFFFFFFFF);
    found.setGravity(Gravity.CENTER);
    found.setBackground(MotoColors.rounded(mColors.accent, dp(30)));
    found.setOnClickListener(v -> stopFindPhone());
    LayoutParams foundLp = new LayoutParams(dp(260), dp(60));
    foundLp.topMargin = dp(22);
    card.addView(found, foundLp);
    android.widget.FrameLayout.LayoutParams cardLp = new android.widget.FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
    scrim.addView(card, cardLp);
    scrim.setAlpha(0f);
    content.addView(
        scrim, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    scrim.animate().alpha(1f).setDuration(180L).start();
    mFindModal = scrim;
    updatePhoneStatus();
  }

  private void stopFindPhone()
  {
    MotoLinkServer.get(mActivity).setFindPhone(false);
    onPhoneFindStopped();
  }

  private void warnPhoneBattery(int level, boolean charging)
  {
    if (level < 0)
      return;
    if (level > 25 || charging)
      mPhoneLowWarned = false;
    else if (level <= 20 && !mPhoneLowWarned && !isBannerBusy())
    {
      mPhoneLowWarned = true;
      showBanner(MotoI18n.t("Phone battery"), MotoI18n.t("Your phone is at ") + level + "%",
                 MotoI18n.t("Consider charging it"), false, 5000L);
    }
  }

  private void updateNav()
  {
    MotoRoutingController rc = MotoRoutingController.get();
    boolean navigating = rc.isNavigating();
    if (mBarsNavMode == null || mBarsNavMode != navigating)
    {
      boolean wasNavigating = Boolean.TRUE.equals(mBarsNavMode);
      boolean wasNotNavigating = Boolean.FALSE.equals(mBarsNavMode);
      mBarsNavMode = navigating;
      if (navigating)
      {
        if (wasNotNavigating && sNavVoiceMuted)
          setNavVoiceMuted(false);
        else
          styleMuteNav();
        mClosureWarned.clear();
        mRideAccumMs = 0;
        mRestWarnedAtAccumMs = 0;
        mLastRideTickMs = 0;
        mPrevRideLat = Double.NaN;
        mPrevRideLon = Double.NaN;
      }
      else if (wasNavigating)
      {
        if (sNavVoiceMuted)
          setNavVoiceMuted(false);
        clearSpeechQueue();
        MotoTrips.get(mActivity).finishNow();
      }
      hideStatusBar();
    }
    MotoRoutingInfo info = navigating ? rc.getCachedRoutingInfo() : null;
    mSearchBox.setVisibility(navigating || mFocus ? GONE : VISIBLE);
    updateGpsPill();
    mSaveDest.setVisibility(navigating ? VISIBLE : GONE);
    mNavBox.setVisibility(navigating ? VISIBLE : GONE);
    mMuteNav.setVisibility(navigating ? VISIBLE : GONE);
    mEndNav.setVisibility(navigating ? VISIBLE : GONE);
    applyNavLayout(navigating);
    View zoom = mActivity.findViewById(R.id.zoom_buttons_container);
    if (zoom != null && (navigating || mRiding))
      zoom.setVisibility(GONE);
    updateIdleCard(navigating);
    syncPhoneWatchNav(navigating, info);
    if (info == null)
      return;
    if (info.carDirection != null)
    {
      mTurnIcon.setImageResource(info.carDirection.getTurnRes(info.exitNum));
      mFloatTurn.setImageResource(info.carDirection.getTurnRes(info.exitNum));
    }
    mTurnDist.setText(info.distToTurn == null ? "" : info.distToTurn.toString(getContext()));
    mNextStreet.setText(info.nextStreet == null ? "" : info.nextStreet);
    mFloatDist.setText(mTurnDist.getText());
    mFloatStreet.setText(mNextStreet.getText());
    updateNextStop();
    int min = Math.max(0, Math.round(info.totalTimeInSeconds / 60f));
    mEtaTime.setText(min >= 60 ? (min / 60) + " h " + (min % 60) + " min" : min + " min");
    String arrive = new SimpleDateFormat("HH:mm", INDONESIA)
                        .format(new Date(System.currentTimeMillis() + info.totalTimeInSeconds * 1000L));
    mArrive.setText(arrive);
  }

  // The first stop ahead that isn't a via point, before the destination.
  private void updateNextStop()
  {
    RouteMarkData[] points = MotoFramework.nativeGetRoutePoints();
    RouteMarkData next = null;
    if (points != null)
      for (RouteMarkData p : points)
        if (p.mPointType == RouteMarkType.Intermediate && !p.mIsPassed && !MotoGpxImport.VIA_TITLE.equals(p.mTitle)
            && (next == null || p.mIntermediateIndex < next.mIntermediateIndex))
          next = p;
    double meters = next == null ? -1 : MotoFramework.nativeGetDistanceToStop(next.mLat, next.mLon);
    if (meters < 0)
    {
      mNextStop.setVisibility(GONE);
      return;
    }
    int icon = MotoStopTypes.icon(MotoStopTypes.fromSymbol(next.mSymbol));
    mNextStopIcon.setImageResource(icon != 0 ? icon : R.drawable.ic_moto_stop_plain);
    String name = next.mTitle == null || next.mTitle.isEmpty() ? MotoI18n.t("Stop") : next.mTitle;
    String dist = meters < 1000 ? Math.round(meters / 10) * 10 + " m"
                                : String.format(Locale.ROOT, meters < 10_000 ? "%.1f km" : "%.0f km", meters / 1000);
    android.text.SpannableString line =
        new android.text.SpannableString(MotoI18n.t("Next stop: ") + name + " · " + dist);
    line.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), 0, 10, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    mNextStopText.setText(line);
    mNextStop.setVisibility(VISIBLE);
  }

  private void updateLoader()
  {
    MotoRoutingController rc = MotoRoutingController.get();
    boolean waitingGps = mActivity.getMotoPendingEnd() != null;
    boolean building = rc.isMotoAutoStartPending() && !rc.isNavigating();
    // The route panel already says it is finding the route; a second indicator would just repeat it.
    boolean panelShowsIt = mPanels != null && mPanels.mode() == MotoPanels.Mode.ROUTE;
    if ((!waitingGps && !building) || panelShowsIt)
    {
      mLoader.setVisibility(GONE);
      return;
    }
    mLoaderText.setText(waitingGps ? MotoI18n.t("Waiting for GPS…") : MotoI18n.t("Calculating route…"));
    mLoader.setVisibility(VISIBLE);
  }

  private Boolean mNavLayout;

  /// Music card sizes from spec home-cards.html; navigation keeps text crisp & readable.
  private void sizeMusic(boolean nav)
  {
    mTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, MotoUiScale.sp(getContext(), 14.5f));
    mTitle.setTypeface(Typeface.DEFAULT_BOLD);
    mArtist.setTextSize(TypedValue.COMPLEX_UNIT_SP, MotoUiScale.sp(getContext(), 12.5f));
    int art = dp(nav ? 38 : 42);
    LayoutParams artLp = (LayoutParams) mArt.getLayoutParams();
    artLp.width = artLp.height = art;
    mArt.setLayoutParams(artLp);
    mArt.setOutlineProvider(new android.view.ViewOutlineProvider() {
      @Override
      public void getOutline(View view, android.graphics.Outline outline)
      {
        outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(nav ? 9 : 11));
      }
    });
    mMediaBox.setPadding(dp(nav ? 10 : 12), 0, dp(nav ? 10 : 12), 0);
    sizeButton(mPlay, nav ? 34 : 36, 5);
    sizeButton(mNext, nav ? 34 : 36, nav ? 5 : 6);
  }

  private void sizeButton(@NonNull ImageView b, int size, int left)
  {
    int pad = Math.round(dp(size) * 0.24f);
    b.setPadding(pad, pad, pad, pad);
    LayoutParams lp = (LayoutParams) b.getLayoutParams();
    lp.width = lp.height = dp(size);
    lp.leftMargin = dp(left);
    b.setLayoutParams(lp);
  }

  /// Navigation hides the rail (mic moves to the status line), turns the info card green and gives it ~56% of the
  /// column; the music card keeps a minimum height so it never gets squeezed.
  private void applyNavLayout(boolean navigating)
  {
    updateRecentre();
    if (mNavLayout != null && mNavLayout == navigating)
      return;
    mNavLayout = navigating;
    setVisibility(navigating || (mPanels != null && mPanels.isScreen()) ? GONE : VISIBLE);
    applyStage();
    mHandler.post(this::applyStage);
    mStatusMic.setVisibility(navigating ? VISIBLE : GONE);
    sizeStatus(navigating);
    LayoutParams notifLp = (LayoutParams) mNotifCard.getLayoutParams();
    notifLp.weight = navigating ? 1f : kHomeNotifWeight;
    mNotifCard.setLayoutParams(notifLp);
    mNotifCard.setNavMode(navigating);
    sizeMusic(navigating);
    updateIdleCard(navigating);
    styleInfoCardSurface(navigating);
    mTurnDist.setTextColor(mColors.text);
    mNextStreet.setTextColor(mColors.text);
    mNextStopText.setTextColor(mColors.text);
    mEtaTime.setTextColor(mColors.text);
    mArrive.setTextColor(mColors.text);
    mNavAlt.setTextColor(mColors.text);
    for (TextView t : mNavLabels)
      t.setTextColor(mColors.textDim);
    for (ImageView i : mNavIcons)
      i.setColorFilter(mColors.textDim);
    for (View v : mNavSeps)
      v.setBackgroundColor(mColors.hudStroke);
    mDivider.setBackgroundColor(mColors.hudStroke);
    mVDivider.setBackgroundColor(mColors.hudStroke);
  }

  private void updateRecentre()
  {
    boolean away = mPositionMode == MotoLocationState.NOT_FOLLOW;
    boolean showRecentre = away && !mFocus;
    mRecentre.setVisibility(showRecentre ? VISIBLE : GONE);
    updatePositionButton();
  }

  /// Seamless 48x48dp map puck control: hidden while navigating, while a panel is open, while NOT_FOLLOW
  /// (where the Re-centre pill replaces it), or without a GPS fix.
  private void updatePositionButton()
  {
    View view = mActivity.findViewById(R.id.my_position);
    if (view == null)
      return;
    boolean noFix = mPositionMode == MotoLocationState.PENDING_POSITION
                 || mPositionMode == MotoLocationState.NOT_FOLLOW_NO_POSITION;
    boolean away = mPositionMode == MotoLocationState.NOT_FOLLOW;
    boolean show = !MotoRoutingController.get().isNavigating() && !mFocus && !noFix && !away;
    view.setVisibility(show ? VISIBLE : GONE);
    view.setBackground(MotoColors.hudSurface(mActivity, mColors, 24));
    if (view instanceof ImageView myPos)
    {
      if (mPositionMode == MotoLocationState.FOLLOW_AND_ROTATE)
      {
        myPos.setImageResource(R.drawable.ic_follow_and_rotate);
        myPos.setColorFilter(0xFF1A73E8);
      }
      else
      {
        myPos.setImageResource(R.drawable.ic_follow);
        myPos.setColorFilter(mColors.text);
      }
    }
  }

  private void endNavigation()
  {
    if (sNavVoiceMuted)
      setNavVoiceMuted(false);
    clearSpeechQueue();
    MotoRoutingController.get().cancel();
    mActivity.cancelMotoPending();
    updateNav();
  }

  private void updateSpeed()
  {
    boolean permission = hasLocationPermission();
    boolean fresh = mLocation != null && mFixTime > 0 && SystemClock.elapsedRealtime() - mFixTime < 4000L;
    Location loc = mLocation;
    updateRiding(fresh && loc != null && loc.hasSpeed(), loc != null && loc.hasSpeed() ? loc.getSpeed() * 3.6f : 0f,
                 loc);
    if (fresh && loc != null && loc.hasSpeed())
      checkRidingWarnings(loc, loc.getSpeed() * 3.6f);
    if (fresh && loc != null)
    {
      // A fix without speed is standing still: 0, and "–" only without a fix.
      mNavSpeed.setText(String.valueOf(loc.hasSpeed() ? Math.round(loc.getSpeed() * 3.6f) : 0));
      mNavSpeed.setTextColor(mColors.text);
      mNavAlt.setText(loc.hasAltitude() ? String.valueOf(Math.round(loc.getAltitude())) : "–");
      mNavLabels[1].setVisibility(loc.hasAltitude() ? VISIBLE : GONE);
    }
    else
    {
      mNavSpeed.setText("–");
      mNavSpeed.setTextColor(mColors.textDim);
      mNavAlt.setText("–");
      mNavLabels[1].setVisibility(GONE);
    }
    int tint = !permission || !mProviderEnabled ? mColors.bad : fresh ? mColors.ok : mColors.warn;
    String gps = !permission || !mProviderEnabled ? MotoI18n.t("No GPS")
               : fresh && loc != null
                   ? MotoI18n.t("GPS · ") + mSatsUsed + MotoI18n.t(" sats · ±") + Math.round(loc.getAccuracy()) + " m"
                   : MotoI18n.t("GPS searching ") + mSatsUsed + "/" + mSatsSeen;
    mGpsLost = !fresh;
    mGpsPill.setText(gps);
    mGpsPill.setTextColor(tint);
    android.graphics.drawable.Drawable gpsIcon = ContextCompat.getDrawable(mActivity, R.drawable.ic_moto_gps);
    if (gpsIcon != null)
    {
      gpsIcon = gpsIcon.mutate();
      gpsIcon.setTint(tint);
      gpsIcon.setBounds(0, 0, dp(16), dp(16));
    }
    mGpsPill.setCompoundDrawablesRelative(gpsIcon, null, null, null);
    updateGpsPill();
    updateIdleCard(MotoRoutingController.get().isNavigating());
    String chip = !permission          ? MotoI18n.t("GPS · no permission")
                : !mProviderEnabled    ? MotoI18n.t("GPS · location off")
                : fresh && loc != null ? MotoI18n.t("GPS · ") + mSatsUsed + MotoI18n.t(" satellites · ±")
                                             + Math.round(loc.getAccuracy()) + " m"
                                       : MotoI18n.t("Searching GPS…");
    mSpeedCard.update(fresh ? loc : null, chip, tint);
    mSpeedCard.setRecording(MotoTrips.get(mActivity).isRecording());
  }

  /// Home screen only: navigation has its own GPS wait indicator and a side panel covers that corner.
  private void updateGpsPill()
  {
    // Home only, and only without a fix: MotoI18n.t("No GPS") or searching with satellite counts. Navigation has its
    // own wait.
    boolean show = !mFocus && !MotoRoutingController.get().isNavigating() && mGpsLost;
    mGpsPill.setVisibility(show ? VISIBLE : GONE);
  }

  private void updateMedia(@Nullable String title, @Nullable String artist)
  {
    boolean hasTrack = title != null && !title.isEmpty();
    if (!mMediaAccess)
    {
      mTitle.setCompoundDrawablesRelative(null, null, null, null);
      mTitle.setText(MotoI18n.t("Music controls off"));
      mArtist.setText(MotoI18n.t("Turn on in Settings"));
    }
    else if (hasTrack)
    {
      mTitle.setCompoundDrawablesRelative(null, null, null, null);
      mTitle.setText(title);
      mArtist.setText(artist == null ? "" : artist);
    }
    else
      showIdleMusic();
    mPlay.setImageResource(mPlaying ? R.drawable.ic_moto_pause : R.drawable.ic_moto_play);
    mNext.setVisibility(mMediaAccess && (mPlaying || hasTrack) ? VISIBLE : GONE);
  }

  /// Nothing playing: the last music app and how to resume it, or how to pick one.
  private void showIdleMusic()
  {
    String app = mMedia.lastAppLabel();
    mTitle.setText(app == null ? MotoI18n.t("Music") : app);
    mTitle.setCompoundDrawablesRelative(null, null, null, null);
    mArtist.setText(app == null ? MotoI18n.t("Tap ▶ to pick a music app") : MotoI18n.t("Tap ▶ to resume"));
  }

  @Override
  public void onMediaChanged(boolean access, @Nullable String title, @Nullable String artist, boolean playing)
  {
    mMediaAccess = access;
    mPlaying = playing;
    mMediaTitle = title;
    mMediaArtist = artist;
    updateMedia(title, artist);
    updateArt();
    tickProgress();
  }

  /// Album art as a thumbnail on a unified Option C hudSurface(22) media card.
  private void updateArt()
  {
    if (mColors == null)
      return;
    MotoColors c = mColors;
    Bitmap art = mMediaAccess ? mMedia.art() : null;
    boolean changed = art != mArtBitmap;
    mArtBitmap = art;
    if (art != null)
    {
      if (changed)
        mArt.setImageBitmap(art);
      mArt.setBackground(null);
      mArt.setPadding(0, 0, 0, 0);
      mArt.clearColorFilter();
    }
    else
    {
      mArt.setImageResource(R.drawable.ic_moto_music);
      int pad = dp(8);
      mArt.setPadding(pad, pad, pad, pad);
      mArt.setBackground(MotoColors.rounded(c.hudSubtle, dp(10)));
      mArt.setColorFilter(c.textDim);
    }
    mMediaCard.setBackground(MotoColors.hudSurface(getContext(), c, 22));
    mTitle.setTextColor(c.text);
    mArtist.setTextColor(c.textDim);
    mProgressTrack.setBackgroundColor(c.hudStroke);
    mProgressFill.setBackgroundColor(c.accent);
    mPlay.setBackground(MotoColors.oval(c.accent));
    mPlay.setColorFilter(c.onAccent);
    mNext.setBackground(MotoColors.oval(c.hudSubtle));
    mNext.setColorFilter(c.text);
  }

  private void tickProgress()
  {
    mHandler.removeCallbacks(mProgressTick);
    float p = mMediaAccess ? mMedia.progress() : -1f;
    mProgressTrack.setVisibility(p < 0 ? INVISIBLE : VISIBLE);
    if (p >= 0)
      mProgressFill.setScaleX(p);
    if (mPlaying && p >= 0 && isAttachedToWindow())
      mHandler.postDelayed(mProgressTick, 1000);
  }

  @Nullable
  private static Boolean sForcedDark;
  private boolean mInitialThemeSynced;

  private void syncForcedTheme()
  {
    String forced = mActivity.getSharedPreferences("moto", Context.MODE_PRIVATE).getString("forced_theme", "auto");
    Boolean want = "dark".equals(forced) ? Boolean.TRUE : "light".equals(forced) ? Boolean.FALSE : null;
    boolean changed = want == null ? sForcedDark != null : !want.equals(sForcedDark);
    boolean first = !mInitialThemeSynced;
    mInitialThemeSynced = true;
    if (!changed && !first)
      return;
    sForcedDark = want;
    if (want != null)
    {
      if (!want.equals(mLightDark) || mColors.dark != want)
        applyLightTheme(want);
      else
        mLightDark = want;
    }
    else
    {
      cancelPendingTheme();
      if (changed)
        mLightDark = null;
      mHandler.removeCallbacks(mSunCheck);
      mLastSunCheck = 0;
      // The lux cross-check window restarts at the forced -> auto switch: only dark readings
      // seen while auto governs count towards the 30 min latch distrust in onLux/updateSunTheme.
      mLuxDarkSinceMs = 0;
      if (!Float.isNaN(mLastLux) && mLightSensorOk)
        onLux(mLastLux);
      else
        updateSunTheme();
    }
  }

  private void onLux(float lux)
  {
    mLastLux = lux;
    long now = SystemClock.elapsedRealtime();
    if (!mLightSensorOk && lux > LIGHT_LUX)
      markLightSensorOk();
    if (sForcedDark != null)
    {
      if (!sForcedDark.equals(mLightDark))
        applyLightTheme(sForcedDark);
      return;
    }
    // Track continuous darkness for the latch cross-check, including the band below.
    if (mLightSensorOk && lux < DARK_LUX)
    {
      if (mLuxDarkSinceMs == 0)
        mLuxDarkSinceMs = now;
      if (luxSensorContradictsSolar(now))
      {
        // Covered/broken sensor: forget the latch (persisted) and let solar decide from here.
        clearLightSensorLatch();
        updateSunTheme();
        return;
      }
    }
    else if (lux >= DARK_LUX)
    {
      mLuxDarkSinceMs = 0;
    }
    if (!mLightSensorOk)
    {
      // Never proven in daylight: fall through to solar instead of returning forever.
      updateSunTheme();
      return;
    }
    Boolean want = lux < DARK_LUX ? Boolean.TRUE : lux > LIGHT_LUX ? Boolean.FALSE : null;
    if (want == null)
    {
      // Ambiguous band (DARK_LUX..LIGHT_LUX): fall through to solar rather than freezing the theme.
      cancelPendingTheme();
      updateSunTheme(true);
      return;
    }
    if (want.equals(mLightDark))
    {
      cancelPendingTheme();
      return;
    }
    if (mLightDark == null)
    {
      applyLightTheme(want);
      return;
    }
    // A light sensor reports only changes, so a steady new level must switch the theme without another event.
    if (!want.equals(mPendingDark))
    {
      cancelPendingTheme();
      mPendingDark = want;
      mHandler.postDelayed(mApplyPendingTheme, THEME_DELAY_MS);
    }
  }

  private void markLightSensorOk()
  {
    mLightSensorOk = true;
    mLuxDarkSinceMs = 0;
    mActivity.getSharedPreferences("moto", Context.MODE_PRIVATE).edit().putBoolean(KEY_LIGHT_SENSOR_OK, true).apply();
    applyFullBrightness(false);
  }

  private void clearLightSensorLatch()
  {
    mLightSensorOk = false;
    mLuxDarkSinceMs = 0;
    mLastSunCheck = 0;
    mActivity.getSharedPreferences("moto", Context.MODE_PRIVATE).edit().putBoolean(KEY_LIGHT_SENSOR_OK, false).apply();
  }

  /// True when lux has stayed below DARK_LUX for >30 min while solar says day: the "sensor ok"
  /// latch is then wrong (covered or broken sensor) and must not block solar any longer.
  /// Slides the window when solar agrees it is night, so this re-checks at most every 30 min.
  private boolean luxSensorContradictsSolar(long nowElapsedMs)
  {
    if (!mLightSensorOk || mLuxDarkSinceMs == 0 || nowElapsedMs - mLuxDarkSinceMs <= LUX_DARK_CROSSCHECK_MS)
      return false;
    double[] latLon = MotoThemeSwitcher.resolveThemeLocation(mActivity);
    boolean solarDay = SolarCalculator.isDayTime(latLon[0], latLon[1], System.currentTimeMillis() / 1000L);
    if (!solarDay)
    {
      mLuxDarkSinceMs = nowElapsedMs;
      return false;
    }
    return true;
  }

  /// A valid GPS fix persists the last-good theme location; the first fix or a >5 km jump
  /// from the location the last solar decision used resets the sun throttle so it recomputes now.
  private void onThemeLocationFix(@NonNull Location location)
  {
    if (!MotoThemeSwitcher.isValidLatLon(location.getLatitude(), location.getLongitude()))
      return;
    MotoThemeSwitcher.rememberGoodLocation(mActivity, location.getLatitude(), location.getLongitude());
    if (Double.isNaN(mLastSunLat) || themeLocationDistanceM(location.getLatitude(), location.getLongitude(),
                                                         mLastSunLat, mLastSunLon) > 5000.0)
    {
      mLastSunCheck = 0;
      mHandler.removeCallbacks(mSunCheck);
    }
  }

  private static double themeLocationDistanceM(double lat1, double lon1, double lat2, double lon2)
  {
    float[] result = new float[1];
    Location.distanceBetween(lat1, lon1, lat2, lon2, result);
    return result[0];
  }

  private void updateSunTheme()
  {
    updateSunTheme(false);
  }

  /// Solar decision via the single MotoThemeSwitcher location arbiter. While the light sensor
  /// is trusted this only runs the 30 min lux cross-check (ticker calls it every second, and a
  /// covered sensor may never report again, so the check cannot live in onLux alone); with
  /// forceSolar (lux band) it decides even with a trusted sensor. The plain 60 s throttle
  /// applies otherwise, and a scheduled wake-up at the next sunrise/sunset bypasses it.
  private void updateSunTheme(boolean forceSolar)
  {
    long now = SystemClock.elapsedRealtime();
    if (mLightSensorOk && !forceSolar)
    {
      if (luxSensorContradictsSolar(now))
      {
        clearLightSensorLatch();
      }
      else
      {
        return;
      }
    }
    double[] latLon = MotoThemeSwitcher.resolveThemeLocation(mActivity);
    double lat = latLon[0];
    double lon = latLon[1];
    boolean locationJump = !Double.isNaN(mLastSunLat)
        && themeLocationDistanceM(lat, lon, mLastSunLat, mLastSunLon) > 5000.0;
    if (!forceSolar && !locationJump && mLastSunCheck != 0 && now - mLastSunCheck < SUN_CHECK_MS)
      return;
    mLastSunCheck = now;
    mLastSunLat = lat;
    mLastSunLon = lon;
    long nowSec = System.currentTimeMillis() / 1000L;
    boolean day = SolarCalculator.isDayTime(lat, lon, nowSec);
    applyFullBrightness(day);
    if (sForcedDark == null)
    {
      boolean wantDark = !day;
      if (!Boolean.valueOf(wantDark).equals(mLightDark) || mColors.dark != wantDark)
        applyLightTheme(wantDark);
    }
    scheduleNextSunCheck(lat, lon, nowSec);
  }

  /// Wake at the exact next sunrise/sunset (seconds-based, no minute truncation) so the flip is
  /// not up to a throttle period late. The delay is capped at a 65 s poll: if the transition is
  /// further away this just re-polls (the ticker throttle keeps the solar maths at ~60 s), and
  /// once it falls inside the cap the final wake-up lands exactly on it. Unknown transitions
  /// (polar day/night) poll on the cap alone.
  private void scheduleNextSunCheck(double lat, double lon, long nowSec)
  {
    mHandler.removeCallbacks(mSunCheck);
    long nextSec = SolarCalculator.nextTransitionUtcSec(lat, lon, nowSec);
    long delayMs = SUN_POLL_MS;
    if (nextSec > nowSec)
      delayMs = Math.min(SUN_POLL_MS, Math.max(1000L, (nextSec - nowSec) * 1000L));
    mHandler.postDelayed(mSunCheck, delayMs);
  }

  /// Offline sunset reminder ~30 minutes before dark while riding or navigating (once per day, independent of
  /// light-sensor availability).
  private void checkDuskWarning()
  {
    long now = SystemClock.elapsedRealtime();
    if (mLastDuskCheckMs != 0 && now - mLastDuskCheckMs < 60_000L)
      return;
    mLastDuskCheckMs = now;
    if (!mRiding && !MotoRoutingController.get().isNavigating())
      return;
    Location loc =
        mLocation != null ? mLocation : MotoLocationHelper.get(mActivity).getSavedLocation();
    // No live/saved fix must not silence the warning: the theme resolver always has a location
    // (live > last-good > Bandung) for the solar maths below.
    double[] latLon = loc != null && MotoThemeSwitcher.isValidLatLon(loc.getLatitude(), loc.getLongitude())
        ? new double[] {loc.getLatitude(), loc.getLongitude()}
        : MotoThemeSwitcher.resolveThemeLocation(mActivity);
    int hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
    if (hour < 15 || hour > 19)
      return;
    long today = java.time.LocalDate.now().toEpochDay();
    if (today == mDuskWarnedDay)
      return;
    long nowSec = System.currentTimeMillis() / 1000L;
    double lat = latLon[0];
    double lon = latLon[1];
    if (!SolarCalculator.isDayTime(lat, lon, nowSec) || SolarCalculator.isDayTime(lat, lon, nowSec + 1800L))
      return;
    if (isBannerBusy())
      return;
    mDuskWarnedDay = today;
    String title = MotoI18n.t("Sunset in ~30 minutes");
    String msg = MotoI18n.t("Prepare clear visor or plan a rest stop");
    showBanner(MotoI18n.t("Dusk reminder"), title, msg, false, 10_000L);
    bannerGlyph(R.drawable.ic_moto_sunset, mColors.warn);
    speakWarning(title + ". " + msg);
  }

  private void applyFullBrightness(boolean full)
  {
    WindowManager.LayoutParams lp = mActivity.getWindow().getAttributes();
    float want = full ? WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL
                      : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
    if (lp.screenBrightness == want)
      return;
    lp.screenBrightness = want;
    mActivity.getWindow().setAttributes(lp);
  }

  private void cancelPendingTheme()
  {
    mPendingDark = null;
    mHandler.removeCallbacks(mApplyPendingTheme);
  }

  private void applyLightTheme(boolean dark)
  {
    cancelPendingTheme();
    mLightDark = dark;
    MotoThemeSwitcher.INSTANCE.setMotoDark(dark);
    mColors = MotoColors.of(mActivity);
    applyColors();
    if (mPanels != null)
      mPanels.restyle();
    mActivity.syncMotoTheme();
  }

  private void updatePending()
  {
    MotoMapObject end = mActivity.getMotoPendingEnd();
    if (end == null && searchLockedWhileRiding())
    {
      mSearchHint.setText(MotoI18n.t("Riding · tap to say a destination"));
      mSearchHint.setTextColor(mColors.text);
      mSearchIcon.setImageResource(R.drawable.ic_moto_mic);
      mSearchIcon.setColorFilter(mColors.accent);
    }
    else if (end == null)
    {
      mSearchHint.setText(MotoI18n.t("Search places or addresses"));
      mSearchHint.setTextColor(mColors.textDim);
      mSearchIcon.setImageResource(R.drawable.ic_search);
      mSearchIcon.setColorFilter(mColors.textDim);
    }
    else
    {
      mSearchHint.setText(MotoI18n.t("Waiting for GPS → ") + end.getName());
      mSearchHint.setTextColor(mColors.text);
      mSearchIcon.setImageResource(R.drawable.ic_moto_gps);
      mSearchIcon.setColorFilter(mColors.warn);
    }
  }

  private boolean hasLocationPermission()
  {
    return ContextCompat.checkSelfPermission(getContext(), Manifest.permission.ACCESS_FINE_LOCATION)
 == PackageManager.PERMISSION_GRANTED;
  }

  @SuppressLint("MissingPermission")
  private void startLocation()
  {
    if (mLocationRunning || !hasLocationPermission() || mLocationManager == null)
      return;
    mProviderEnabled = mLocationManager.isProviderEnabled(LocationManager.GPS_PROVIDER);
    mLocationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 500L, 0f, mLocationListener,
                                            Looper.getMainLooper());
    mGnssRegistered = mLocationManager.registerGnssStatusCallback(mGnssCallback, mHandler);
    mLocationRunning = true;
  }

  private void stopLocation()
  {
    if (!mLocationRunning || mLocationManager == null)
      return;
    mLocationManager.removeUpdates(mLocationListener);
    if (mGnssRegistered)
      mLocationManager.unregisterGnssStatusCallback(mGnssCallback);
    mGnssRegistered = false;
    mLocationRunning = false;
  }

  private void pruneStaleLocalNotifs()
  {
    java.util.Set<String> active = MotoMediaListener.activeKeys();
    mNotifs.removeIf(n -> n.icon.startsWith(LOCAL_ICON) && (n.id == null || !active.contains(n.id)));
  }

  private void resyncPhoneLink()
  {
    MotoLinkServer link = MotoLinkServer.get(mActivity);
    boolean linked = link.isLinked();
    if (!linked)
      mNotifs.removeIf(n -> !n.icon.startsWith(LOCAL_ICON));
    pruneStaleLocalNotifs();
    mWasLinked = linked;
    if (linked && !isWeatherFresh() && mLinkedAt == 0)
      mLinkedAt = SystemClock.elapsedRealtime();
    if (linked && !isWeatherFresh())
      requestWeatherFromPhoneIfNeeded(false);
    updatePhoneStatus();
    updateIdleCard(MotoRoutingController.get().isNavigating());
    mWeather = link.getWeather();
    renderWeather();
    renderNotifs();
  }

  @Override
  public void onStart(@NonNull LifecycleOwner owner)
  {
    ContextCompat.registerReceiver(getContext(), mBatteryReceiver, new IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                                   ContextCompat.RECEIVER_NOT_EXPORTED);
    MotoGpsLocation.addListener(mSharedGpsListener);
    startLocation();
    if (mSensorManager != null && mLightSensor != null)
      mSensorManager.registerListener(mLightListener, mLightSensor, SensorManager.SENSOR_DELAY_NORMAL);
    mMedia.setListener(this);
    mMedia.start();
    if (MotoSetup.isOn(mActivity, MotoSetup.Feature.PHONE_LINK))
      MotoLinkServer.get(mActivity).start();
    MotoLinkServer.get(mActivity).setPhoneListener(this);
    MotoMediaListener.setListener(this);
    resyncPhoneLink();
    mHandler.removeCallbacks(mSunCheck);
    mLastSunCheck = 0;
    mHandler.post(mTicker);
    mHandler.post(mLoaderPoll);
  }

  @Override
  public void onPause(@NonNull LifecycleOwner owner)
  {
    MotoIntercomRedial.setTrigger(null);
  }

  @Override
  public void onResume(@NonNull LifecycleOwner owner)
  {
    hideStatusBar();
    syncForcedTheme();
    resyncPhoneLink();
    updateHomeOilIcon();
    mMic.setVisibility(
        MotoSetup.isOn(mActivity, MotoSetup.Feature.VOICE_COMMANDS) && MotoVoice.available(mActivity) ? VISIBLE : GONE);
    MotoIntercomRedial.install(mActivity);
    if (MotoLinkServer.get(mActivity).isFinding())
      showFindBanner();
    MotoIntercomRedial.setTrigger(() -> runUnlocked(this::startVoice));
    if (MotoIntercomRedial.consumePendingVoice())
      mHandler.postDelayed(() -> runUnlocked(this::startVoice), 400L);
    if (!MotoApps.dock(mActivity).equals(mDockItems))
      buildDock();
    // Menu screens are set up before the first frame, so the home screen never shows on the way in.
    if (MENU_PLACES.equals(sMenuAction) || MENU_TRIPS.equals(sMenuAction))
      runMenuAction();
    else if (sMenuAction != null)
      mHandler.post(this::runMenuAction);
    if (!sSetupReminded)
    {
      sSetupReminded = true;
      mHandler.postDelayed(this::remindSetup, 4000L);
    }
  }

  private void remindSetup()
  {
    if (mRiding || MotoRoutingController.get().isNavigating() || mActivity.isFinishing())
      return;
    int left = MotoSetup.missingRequired(mActivity);
    if (left <= 0)
      return;
    showBanner(id.moto.nav.BuildConfig.MOTO_CAR ? "RYDNEX CAR" : "RYDNEX", MotoI18n.t("Finish setting up"),
               left + (left == 1 ? MotoI18n.t(" step") : MotoI18n.t(" steps")) + MotoI18n.t(" left in Settings"), false,
               10_000L, MotoI18n.t("Open"),
               () -> mActivity.startActivity(new Intent(mActivity, MotoSettingsActivity.class)));
  }

  private void autoRecenter()
  {
    long now = SystemClock.elapsedRealtime();
    if (now - mLastRecenter < 10_000L || now - mLastMapTouch < 10_000L)
      return;
    mLastRecenter = now;
    MotoRoutingController rc = MotoRoutingController.get();
    if (rc.isNavigating() || rc.isPlanning() || !mActivity.hasWindowFocus())
      return;
    if (mSearchBox.getVisibility() != VISIBLE || mActivity.getMotoPendingEnd() != null)
      return;
    // Heading up, like in navigation: not-follow -> follow -> follow-and-rotate.
    int mode = MotoLocationState.getMode();
    if (mode == MotoLocationState.NOT_FOLLOW)
      MotoLocationState.nativeSwitchToNextMode();
    if (mode == MotoLocationState.NOT_FOLLOW
        || mode == MotoLocationState.FOLLOW)
      MotoLocationState.nativeSwitchToNextMode();
  }

  private void enforceBars()
  {
    if (!mActivity.hasWindowFocus())
      return;
    WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(mActivity.getWindow().getDecorView());
    if (insets == null)
      return;
    if (insets.isVisible(WindowInsetsCompat.Type.statusBars())
        || insets.isVisible(WindowInsetsCompat.Type.navigationBars()))
      hideStatusBar();
  }

  private void hideStatusBar()
  {
    WindowInsetsControllerCompat c =
        WindowCompat.getInsetsController(mActivity.getWindow(), mActivity.getWindow().getDecorView());
    c.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
    c.hide(WindowInsetsCompat.Type.systemBars());
  }

  @Override
  public void onDestroy(@NonNull LifecycleOwner owner)
  {
    try
    {
      mActivity.unregisterReceiver(mScreenReceiver);
    }
    catch (IllegalArgumentException ignored)
    {}
    // onStop keeps GPS running while plugged in, so a recreated activity must release it here.
    MotoGpsLocation.removeListener(mSharedGpsListener);
    stopLocation();
    clearSpeechQueue();
    mHandler.removeCallbacksAndMessages(null);
    if (sBar == this)
    {
      MotoTrips.get(mActivity).setListener(null);
      MotoLinkServer.get(mActivity).setPhoneListener(null);
      sBar = null;
    }
  }

  @Override
  public void onStop(@NonNull LifecycleOwner owner)
  {
    mHandler.removeCallbacks(mProgressTick);
    mHandler.removeCallbacks(mTicker);
    mHandler.removeCallbacks(mLoaderPoll);
    getContext().unregisterReceiver(mBatteryReceiver);
    if (!mPlugged)
    {
      stopLocation();
      MotoTrips.get(mActivity).tick();
    }
    if (mSensorManager != null)
      mSensorManager.unregisterListener(mLightListener);
    cancelPendingTheme();
    mMedia.stop();
    MotoMediaListener.setListener(null);
  }

  private void buildDock()
  {
    mDock.removeAllViews();
    mShortcutViews.clear();
    mActionViews.clear();
    List<String> items = MotoApps.dock(mActivity);
    mDockItems = items;
    for (int i = 0; i < items.size(); i++)
    {
      String item = items.get(i);
      int slot = i;
      ImageView v = new ImageView(mActivity);
      v.setTag(item);
      if (MotoApps.isAction(item))
      {
        v.setImageResource(R.drawable.ic_moto_bluetooth);
        v.setPadding(dp(11), dp(11), dp(11), dp(11));
        v.setOnClickListener(x -> runUnlocked(() -> MotoApps.start(mActivity, new Intent(item))));
        mActionViews.add(v);
      }
      else
      {
        Drawable d = MotoApps.icon(mActivity, item);
        if (d != null)
          v.setImageDrawable(d);
        v.setPadding(dp(5), dp(5), dp(5), dp(5));
        v.setOnClickListener(x -> runUnlocked(() -> MotoApps.launchPackage(mActivity, item)));
        mShortcutViews.add(v);
      }
      v.setContentDescription(MotoApps.label(mActivity, item));
      v.setOnLongClickListener(x -> {
        showDockMenu(x, slot);
        return true;
      });
      LayoutParams itemLp = new LayoutParams(dp(44), dp(44));
      itemLp.topMargin = mDock.getChildCount() == 0 ? 0 : dp(6);
      mDock.addView(v, itemLp);
    }
    if (items.isEmpty())
    {
      ImageView add = new ImageView(mActivity);
      add.setTag("+");
      add.setImageResource(R.drawable.ic_moto_apps);
      add.setPadding(dp(11), dp(11), dp(11), dp(11));
      add.setContentDescription(MotoI18n.t("Add shortcut"));
      add.setOnClickListener(x -> openPicker(0));
      mActionViews.add(add);
      mDock.addView(add, new LayoutParams(dp(44), dp(44)));
    }
    mDock.setOnLongClickListener(x -> {
      showDockMenu(x, -1);
      return true;
    });
    if (mColors != null)
      styleDock();
  }

  private void styleDock()
  {
    if (mColors == null)
      return;
    for (ImageView v : mShortcutViews)
      v.setBackground(MotoColors.rounded(mColors.hudSubtle, dp(14)));
    boolean btActive = MotoLinkServer.get(mActivity).isBluetoothEnabled();
    for (ImageView v : mActionViews)
    {
      boolean isBt = MotoApps.BLUETOOTH.equals(v.getTag());
      if (isBt && btActive)
      {
        v.setBackground(MotoColors.rounded(0x241A73E8, dp(14)));
        v.setColorFilter(0xFF1A73E8);
      }
      else
      {
        v.setBackground(MotoColors.rounded(mColors.hudSubtle, dp(14)));
        v.setColorFilter(mColors.textDim);
      }
    }
  }

  private void showDockMenu(@NonNull View anchor, int slot)
  {
    android.widget.PopupMenu menu = new android.widget.PopupMenu(mActivity, anchor, Gravity.TOP);
    int size = mDockItems.size();
    if (slot >= 0)
    {
      menu.getMenu().add(0, 1, 0, MotoI18n.t("Replace"));
      if (slot > 0)
        menu.getMenu().add(0, 2, 1, MotoI18n.t("Move left"));
      if (slot < size - 1)
        menu.getMenu().add(0, 3, 2, MotoI18n.t("Move right"));
      menu.getMenu().add(0, 4, 3, MotoI18n.t("Remove"));
    }
    if (size < MotoApps.DOCK_MAX)
      menu.getMenu().add(0, 5, 4, MotoI18n.t("Add shortcut"));
    menu.getMenu().add(0, 6, 5, MotoI18n.t("Reset to default"));
    menu.setOnMenuItemClickListener(item -> {
      List<String> items = new ArrayList<>(mDockItems);
      switch (item.getItemId())
      {
      case 1 -> openPicker(slot);
      case 2 ->
      {
        java.util.Collections.swap(items, slot, slot - 1);
        MotoApps.saveDock(mActivity, items);
      }
      case 3 ->
      {
        java.util.Collections.swap(items, slot, slot + 1);
        MotoApps.saveDock(mActivity, items);
      }
      case 4 ->
      {
        items.remove(slot);
        MotoApps.saveDock(mActivity, items);
      }
      case 5 -> openPicker(size);
      case 6 -> MotoApps.resetDock(mActivity);
      default ->
      {
      }
      }
      buildDock();
      return true;
    });
    menu.show();
  }

  private void checkHeat()
  {
    long now = SystemClock.elapsedRealtime();
    if (now - mLastHeatCheck < 10_000L)
      return;
    mLastHeatCheck = now;
    float battery = MotoThermal.batteryTemp(mActivity);
    float cpu = MotoThermal.cpuTemp();
    boolean hot = battery >= MotoThermal.BATTERY_HOT || cpu >= MotoThermal.CPU_HOT;
    boolean cool = battery < MotoThermal.BATTERY_HOT - MotoThermal.COOL_MARGIN
                && cpu < MotoThermal.CPU_HOT - MotoThermal.COOL_MARGIN;
    if (cool)
    {
      mHeatDismissed = false;
      mHeat.setVisibility(GONE);
      return;
    }
    if (!hot || mHeatDismissed)
      return;
    StringBuilder sb = new StringBuilder(MotoI18n.t("Phone is hot \u00B7 Battery "));
    sb.append(String.format(Locale.ENGLISH, "%.0f\u00B0C", battery));
    if (cpu > 0)
      sb.append(String.format(Locale.ENGLISH, " \u00B7 CPU %.0f\u00B0C", cpu));
    mHeatText.setText(sb);
    if (mHeat.getVisibility() != VISIBLE)
      Log.i("MotoHeat", sb.toString());
    mHeat.setVisibility(VISIBLE);
  }

  private void navigateToPlace(@NonNull MotoPlaces.Place p)
  {
    toast(MotoI18n.t("Navigating to ") + p.nickname);
    mActivity.startLocationToPoint(MotoMapObject.createMapObject(
        MotoMapObject.SEARCH, p.title.isEmpty() ? p.nickname : p.title, p.nickname,
        p.lat, p.lon));
  }

  // Set by the menu, run once the map is back in front.
  @Nullable
  private static String sMenuAction;
  @Nullable
  private static String sMenuArg;

  static final String MENU_TRIPS = "trips";
  static final String MENU_PLACES = "places";
  static final String MENU_START_TRIP = "start_trip";
  static final String MENU_NAVIGATE = "navigate";
  // MENU_TRIPS argument: open the planner on a new trip.
  static final String MENU_NEW_TRIP = "new";

  static void postMenuAction(@NonNull String action, @Nullable String arg)
  {
    sMenuAction = action;
    sMenuArg = arg;
  }

  public static void clearPendingMenuAction()
  {
    sMenuAction = null;
    sMenuArg = null;
  }

  private void runMenuAction()
  {
    String action = sMenuAction;
    String arg = sMenuArg;
    sMenuAction = null;
    sMenuArg = null;
    if (action == null || mPanels == null)
      return;
    switch (action)
    {
    case MENU_TRIPS ->
    {
      mPanels.openSaved(true);
      if (MENU_NEW_TRIP.equals(arg))
        mPanels.openNewTrip();
      snapStage();
    }
    case MENU_PLACES ->
    {
      mPanels.openSaved(false);
      snapStage();
    }
    case MENU_START_TRIP -> mPanels.startPlanNamed(arg == null ? "" : arg);
    case MENU_NAVIGATE ->
    {
      for (MotoPlaces.Place p : MotoPlaces.load(mActivity))
        if (p.nickname.equals(arg))
        {
          navigateToPlace(p);
          break;
        }
    }
    default ->
    {
    }
    }
  }

  public static boolean handleBack()
  {
    return sBar != null && sBar.mPanels.back();
  }

  private void askNickname(@NonNull String dialogTitle, @NonNull String placeTitle, double lat, double lon)
  {
    LinearLayout box = new LinearLayout(mActivity);
    box.setOrientation(VERTICAL);
    box.setPadding(dp(24), dp(8), dp(24), 0);
    android.widget.EditText input = new android.widget.EditText(mActivity);
    input.setSingleLine(true);
    input.setHint(MotoI18n.t("Name you will say, e.g. office"));
    input.setText(placeTitle);
    input.setSelectAllOnFocus(true);
    box.addView(input);
    LinearLayout presets = new LinearLayout(mActivity);
    presets.setOrientation(HORIZONTAL);
    presets.setPadding(0, dp(8), 0, 0);
    for (String preset : new String[] {"home", "office", "gym", "school"})
    {
      TextView chip = text(14, true);
      chip.setText(preset);
      chip.setTextColor(mColors.text);
      chip.setPadding(dp(14), dp(8), dp(14), dp(8));
      chip.setBackground(MotoColors.rounded(mColors.surfaceHigh, dp(16)));
      chip.setOnClickListener(v -> input.setText(preset));
      LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
      lp.rightMargin = dp(8);
      presets.addView(chip, lp);
    }
    box.addView(presets);
    new android.app.AlertDialog.Builder(mActivity)
        .setTitle(dialogTitle)
        .setMessage(MotoI18n.t("Say \"navigate to <name>\" to go there later."))
        .setView(box)
        .setPositiveButton(MotoI18n.t("Save"),
                           (d, w) -> {
                             String nick = input.getText().toString().trim();
                             if (nick.isEmpty())
                               return;
                             MotoPlaces.add(mActivity, new MotoPlaces.Place(nick, placeTitle, lat, lon));
                             toast(MotoI18n.t("Saved \"") + nick + "\"");
                           })
        .setNegativeButton(MotoI18n.t("Cancel"), null)
        .show();
  }

  private void showWakeSplash()
  {
    ViewGroup content = mActivity.findViewById(android.R.id.content);
    if (content == null || mActivity.isFinishing())
      return;
    if (mWakeSplash != null)
      return;
    MotoSplashView splash = new MotoSplashView(mActivity);
    splash.setClickable(true);
    splash.setElevation(dp(40));
    content.addView(
        splash, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    mWakeSplash = splash;
    splash.post(() -> android.view.Choreographer.getInstance().postFrameCallback(frameTimeNanos -> {
      if (mActivity.isFinishing() || mActivity.isDestroyed())
        return;
      splash.start(2300L);
      mHandler.postDelayed(() -> splash.animate()
          .alpha(0f)
          .setDuration(400L)
          .withEndAction(() -> {
            content.removeView(splash);
            if (mWakeSplash == splash)
              mWakeSplash = null;
          })
          .start(), 2950L);
    }));
  }

  private void addNotif(@Nullable String id, @NonNull String app, @NonNull String title, @NonNull String message,
                        @NonNull String icon)
  {
    if (id != null)
      removeNotif(id);
    String time = new SimpleDateFormat("HH:mm", INDONESIA).format(new Date());
    mNotifs.add(0, new Notif(id, app, title, message, time, icon));
    while (mNotifs.size() > 30)
      mNotifs.remove(mNotifs.size() - 1);
    renderNotifs();
  }

  private boolean removeNotif(@NonNull String id)
  {
    for (Iterator<Notif> it = mNotifs.iterator(); it.hasNext();)
      if (id.equals(it.next().id))
      {
        it.remove();
        return true;
      }
    return false;
  }

  private void renderNotifs()
  {
    if (mColors == null)
      return;
    if (mNotifs.isEmpty())
    {
      mNotifCard.show(MotoLinkServer.get(mActivity).isLinked() ? MotoNotifCard.kEmpty : MotoNotifCard.kNotLinked,
                      java.util.Collections.emptyList());
      return;
    }
    List<MotoNotifCard.Item> items = new ArrayList<>();
    for (Notif n : mNotifs)
      items.add(new MotoNotifCard.Item(notifIcon(n.icon), n.title, n.text, n.time));
    mNotifCard.show(MotoNotifCard.kItems, items);
  }

  /// Clear all: dismisses the phone's notifications on the phone too (RYDNEX LINK) and empties the list.
  private void clearNotifs()
  {
    List<String> ids = new ArrayList<>();
    List<String> local = new ArrayList<>();
    for (Notif n : mNotifs)
      if (n.id != null)
        (n.icon.startsWith(LOCAL_ICON) ? local : ids).add(n.id);
    MotoLinkServer.get(mActivity).clearPhoneNotifs(ids);
    MotoMediaListener.cancel(local);
    mNotifs.clear();
    renderNotifs();
  }

  private void showNotifDialog(int index)
  {
    if (index < 0 || index >= mNotifs.size() || mActivity.isFinishing() || mActivity.isDestroyed())
      return;
    Notif n = mNotifs.get(index);

    LinearLayout card = new LinearLayout(mActivity);
    card.setOrientation(VERTICAL);
    card.setBackground(MotoColors.rounded(mColors.card, dp(20)));
    card.setPadding(dp(20), dp(16), dp(20), dp(16));

    LinearLayout head = new LinearLayout(mActivity);
    head.setOrientation(HORIZONTAL);
    head.setGravity(Gravity.CENTER_VERTICAL);
    Drawable d = notifIcon(n.icon);
    if (d != null)
    {
      ImageView iconView = new ImageView(mActivity);
      iconView.setImageDrawable(d);
      LayoutParams iconLp = new LayoutParams(dp(28), dp(28));
      iconLp.rightMargin = dp(10);
      head.addView(iconView, iconLp);
    }
    TextView appText = text(13, true);
    appText.setTextColor(mColors.textDim);
    appText.setSingleLine(true);
    appText.setEllipsize(TextUtils.TruncateAt.END);
    appText.setText(n.app + (n.time.isEmpty() ? "" : " · " + n.time));
    head.addView(appText, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    TextView closeX = text(18, true);
    closeX.setText("✕");
    closeX.setTextColor(mColors.textDim);
    closeX.setPadding(dp(10), dp(4), dp(4), dp(4));
    head.addView(closeX);
    card.addView(head);

    TextView titleView = text(17, true);
    titleView.setTextColor(mColors.text);
    titleView.setText(n.title);
    titleView.setMaxLines(2);
    titleView.setEllipsize(TextUtils.TruncateAt.END);
    titleView.setPadding(0, dp(8), 0, dp(6));
    card.addView(titleView);

    int maxBodyH = Math.min(dp(180), Math.max(dp(96), getResources().getDisplayMetrics().heightPixels - dp(210)));
    android.widget.ScrollView bodyScroll = new android.widget.ScrollView(mActivity) {
      @Override
      protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec)
      {
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(maxBodyH, MeasureSpec.AT_MOST));
      }
    };
    TextView bodyView = text(15, false);
    bodyView.setTextColor(mColors.text);
    bodyView.setLineSpacing(0f, 1.18f);
    bodyView.setText(n.text);
    if (n.text.isEmpty())
      bodyScroll.setVisibility(GONE);
    bodyScroll.addView(
        bodyView, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    card.addView(bodyScroll,
                 new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

    LinearLayout actions = new LinearLayout(mActivity);
    actions.setOrientation(HORIZONTAL);
    actions.setPadding(0, dp(14), 0, 0);
    TextView dismissBtn = text(15, true);
    dismissBtn.setText(MotoI18n.t("Dismiss"));
    dismissBtn.setGravity(Gravity.CENTER);
    dismissBtn.setTextColor(mColors.accent);
    dismissBtn.setBackground(MotoColors.rounded(mColors.surfaceHigh, dp(22)));
    actions.addView(dismissBtn, new LayoutParams(0, dp(44), 1f));
    TextView closeBtn = text(15, true);
    closeBtn.setText(MotoI18n.t("Close"));
    closeBtn.setGravity(Gravity.CENTER);
    closeBtn.setTextColor(mColors.onAccent);
    closeBtn.setBackground(MotoColors.rounded(mColors.accent, dp(22)));
    LayoutParams closeBtnLp = new LayoutParams(0, dp(44), 1f);
    closeBtnLp.leftMargin = dp(10);
    actions.addView(closeBtn, closeBtnLp);
    card.addView(actions);

    androidx.appcompat.app.AlertDialog dialog =
        new androidx.appcompat.app.AlertDialog.Builder(mActivity).setView(card).create();
    closeX.setOnClickListener(v -> dialog.dismiss());
    closeBtn.setOnClickListener(v -> dialog.dismiss());
    dismissBtn.setOnClickListener(v -> {
      if (n.id != null)
      {
        removeNotif(n.id);
        List<String> one = java.util.Collections.singletonList(n.id);
        if (n.icon.startsWith(LOCAL_ICON))
          MotoMediaListener.cancel(one);
        else
          MotoLinkServer.get(mActivity).clearPhoneNotifs(one);
      }
      else
      {
        mNotifs.remove(n);
      }
      renderNotifs();
      dialog.dismiss();
    });
    dialog.setOnShowListener(dlg -> {
      android.view.Window w = dialog.getWindow();
      if (w != null)
      {
        w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        int width = Math.min(dp(480), getResources().getDisplayMetrics().widthPixels - dp(32));
        w.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
      }
      hideStatusBar();
    });
    dialog.setOnDismissListener(dlg -> hideStatusBar());
    dialog.show();
  }

  private void onTripFinished(@NonNull MotoTrips.Trip trip)
  {
    MotoMaintenanceLog.invalidateCache();
    mSpeedCard.setRecording(MotoTrips.get(mActivity).isRecording());
    updateHomeOilIcon();
    if (isBannerBusy() || mColors == null)
      return;
    long durMs = trip.movingMs > 0 ? trip.movingMs : Math.max(0L, trip.end - trip.start);
    int avgKmh = durMs > 0 ? (int) Math.round(trip.meters / (durMs / 1000.0) * 3.6) : 0;
    String title = String.format(Locale.US, "%.1f km", trip.meters / 1000.0) + " · " + formatTripDuration(durMs);
    String msg = String.format(Locale.US, MotoI18n.t("Avg %d km/h · Saved to Trip History"), avgKmh);
    showBanner(MotoI18n.t("Trip finished"), title, msg, false, 10_000L, MotoI18n.t("Details"),
               ()
                   -> runUnlocked(
                       ()
                           -> mActivity.startActivity(new Intent(mActivity, MotoTripDetailActivity.class)
                                                          .putExtra(MotoTripDetailActivity.EXTRA_START, trip.start))));
    mBannerLater.setVisibility(VISIBLE);
    bannerGlyph(R.drawable.ic_moto_flag, mColors.accent);
  }

  @NonNull
  private static String formatTripDuration(long durationMs)
  {
    long totalMin = Math.max(1L, Math.round(durationMs / 60_000.0));
    if (totalMin < 60)
      return totalMin + " min";
    long hours = totalMin / 60;
    long mins = totalMin % 60;
    return mins == 0 ? hours + "h" : hours + "h " + mins + "m";
  }

  /// Forecasts older than this count as no weather (spec: 1–6 h shows "updated N h ago").
  private static final long WEATHER_FRESH_MS = 6 * 3600_000L;
  /// After the phone links, the weather card waits this long for a forecast with MotoI18n.t("Getting weather…").
  private static final long WEATHER_LOADING_MS = 30_000L;
  private long mLinkedAt;
  private long mLastWeatherReqMs;
  private boolean mSentWatchNavActive;
  private String mLastWatchStepKey = "";
  private int mLastWatchDistBand = -1;
  private long mLastWatchSendMs;

  @NonNull
  private static String navDirectionName(@NonNull MotoCarDirection dir)
  {
    switch (dir)
    {
    case TurnLeft: return "LEFT";
    case TurnSharpLeft: return "SHARP_LEFT";
    case TurnSlightLeft: return "SLIGHT_LEFT";
    case TurnRight: return "RIGHT";
    case TurnSharpRight: return "SHARP_RIGHT";
    case TurnSlightRight: return "SLIGHT_RIGHT";
    case UTurnLeft: return "UTURN_LEFT";
    case UTurnRight: return "UTURN_RIGHT";
    case EnterRoundAbout:
    case LeaveRoundAbout:
    case StayOnRoundAbout: return "ROUNDABOUT";
    case ReachedYourDestination: return "ARRIVE";
    case GoStraight:
    case NoTurn:
    default: return "STRAIGHT";
    }
  }

  private void syncPhoneWatchNav(boolean navigating, @Nullable MotoRoutingInfo info)
  {
    MotoLinkServer link = MotoLinkServer.get(mActivity);
    if (!navigating || info == null || info.carDirection == null)
    {
      if (mSentWatchNavActive)
      {
        mSentWatchNavActive = false;
        mLastWatchStepKey = "";
        mLastWatchDistBand = -1;
        mLastWatchSendMs = 0L;
        link.sendNavTurn(id.moto.link.protocol.Messages.navTurnClear());
      }
      return;
    }
    if (!link.isLinked())
      return;
    int dist = (int) Math.round(info.distToTurn == null ? 0 : info.distToTurn.meters);
    int remM = (int) Math.round(info.distToTarget == null ? 0 : info.distToTarget.meters);
    String dir = navDirectionName(info.carDirection);
    String street = info.nextStreet == null ? "" : info.nextStreet;
    String stepKey = dir + "|" + info.exitNum + "|" + street;
    int band = dist > 420 ? 5 : dist > 260 ? 4 : dist > 85 ? 3 : dist > 60 ? 2 : dist > 25 ? 1 : 0;
    long now = SystemClock.elapsedRealtime();
    if (!mSentWatchNavActive || !stepKey.equals(mLastWatchStepKey) || band != mLastWatchDistBand
        || (dist <= 450 && now - mLastWatchSendMs >= 2000L))
    {
      mSentWatchNavActive = true;
      mLastWatchStepKey = stepKey;
      mLastWatchDistBand = band;
      mLastWatchSendMs = now;
      link.sendNavTurn(id.moto.link.protocol.Messages.navTurn(
          new id.moto.link.protocol.Messages.NavTurn(true, dir, info.exitNum, dist, street, remM,
                                                     info.totalTimeInSeconds)));
    }
  }

  private void requestWeatherFromPhoneIfNeeded(boolean force)
  {
    MotoLinkServer link = MotoLinkServer.get(mActivity);
    if (!link.isLinked())
      return;
    long now = SystemClock.elapsedRealtime();
    if (!force && (isWeatherFresh() || now - mLastWeatherReqMs < 30_000L))
      return;
    Location loc = mLocation != null ? mLocation : MotoGpsLocation.get(mActivity);
    if (loc == null)
      loc = MotoLocationHelper.get(mActivity).getSavedLocation();
    double[] latLon = loc != null ? new double[] {loc.getLatitude(), loc.getLongitude()}
                                  : MotoThemeSwitcher.resolveThemeLocation(mActivity);
    if (latLon == null || latLon.length < 2)
      return;
    mLastWeatherReqMs = now;
    link.requestPhoneWeather(latLon[0], latLon[1]);
  }

  private static final long WEATHER_STALE_MIN = 60;

  private static boolean isDayHour()
  {
    int hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
    return hour >= 6 && hour < 18;
  }

  private boolean isWeatherFresh()
  {
    Messages.Weather w = mWeather;
    return w != null && System.currentTimeMillis() - w.time * 1000 < WEATHER_FRESH_MS;
  }

  /// The weather tile sits in the speed card (navigation off) or at the bottom of the direction card (on); without a
  /// forecast it is simply left out and the speed card shows its labelled stats.
  private void updateIdleCard(boolean navigating)
  {
    boolean fresh = isWeatherFresh();
    MotoLinkServer link = MotoLinkServer.get(mActivity);
    long sinceLink = SystemClock.elapsedRealtime() - mLinkedAt;
    boolean loading = !fresh && link.isLinked() && mLinkedAt > 0 && sinceLink < WEATHER_LOADING_MS;
    if (loading)
      mHandler.postDelayed(
          () -> updateIdleCard(MotoRoutingController.get().isNavigating()), WEATHER_LOADING_MS - sinceLink + 50);
    boolean weather = fresh || loading;
    mSpeedCard.setVisibility(navigating ? GONE : VISIBLE);
    mSpeedCard.showWeather(weather);
    mWxNav.setVisibility(navigating && weather ? VISIBLE : GONE);
    if (navigating)
      mInfoCard.setPadding(dp(14), dp(12), dp(12), dp(12));
    else
      mInfoCard.setPadding(0, 0, 0, 0);
    if (loading)
    {
      mWxBox.renderLoading();
      mWxNav.renderLoading();
    }
    LayoutParams infoLp = (LayoutParams) mInfoCard.getLayoutParams();
    float w = !navigating ? kHomeInfoWeight : weather ? kNavInfoWeight : kNavInfoWeightNoWx;
    if (infoLp != null && infoLp.weight != w)
    {
      infoLp.weight = w;
      mInfoCard.setLayoutParams(infoLp);
    }
  }

  private int rainColor()
  {
    return MotoWeatherCard.rainColor(mColors);
  }

  private void renderWeather()
  {
    Messages.Weather w = mWeather;
    if (w == null || mColors == null)
      return;
    Location loc =
        mLocation != null ? mLocation : MotoLocationHelper.get(mActivity).getSavedLocation();
    long now = System.currentTimeMillis();
    boolean day = loc != null
                    ? MotoFramework.nativeIsDayTime(now / 1000, loc.getLatitude(), loc.getLongitude())
                    : isDayHour();
    // A forecast is refreshed every 15 minutes; its age only matters once it is over an hour old.
    long ageMin = (now - w.time * 1000) / 60_000L;
    String age = ageMin < WEATHER_STALE_MIN ? null : (ageMin / 60) + MotoI18n.t("h");
    mWxBox.render(w, day, age);
    mWxNav.render(w, day, age);
    updateIdleCard(MotoRoutingController.get().isNavigating());
  }

  @Override
  public void onPhoneWeather(@NonNull Messages.Weather weather)
  {
    mWeather = weather;
    renderWeather();
    checkRainWarning(weather);
  }

  /// Entry point for MotoTrafficOverlay closure reports (main thread).
  public static void notifyRoadClosed(String segmentId, double lat, double lon)
  {
    if (sBar != null)
      sBar.onRoadClosed(segmentId, lat, lon);
  }

  /// Entry point for MotoIncidents reports (main thread). Categories mirror TomTom:
  /// 1 accident, 6 jam, 7 lane closed, 8 road closed, 9 road works.
  /// @return true when shown (or already shown this ride); false when
  /// suppressed, so the caller keeps the incident pending for a later retry.
  public static boolean notifyIncident(String id, int category, String description, double lat, double lon,
                                       double aheadMeters, int delaySec)
  {
    return sBar != null && sBar.onIncident(id, category, description, lat, lon, aheadMeters, delaySec);
  }

  private boolean onIncident(String id, int category, String description, double lat, double lon, double aheadMeters,
                             int delaySec)
  {
    if (isBannerBusy() || id == null)
      return false;
    String key = "inc:" + id;
    if (!mClosureWarned.add(key))
      return true;
    String title = switch (category)
    {
      case 1 -> MotoI18n.t("Accident ahead");
      case 8 -> MotoI18n.t("Road closed ahead");
      case 7 -> MotoI18n.t("Lane closed ahead");
      case 9 -> MotoI18n.t("Road works ahead");
      case 6 -> MotoI18n.t("Heavy traffic ahead");
      default -> MotoI18n.t("Traffic ahead");
    };
    boolean hasDesc = description != null && !description.isEmpty();
    String msg = hasDesc ? description : MotoI18n.t("Traffic data");
    String detail = formatAhead(aheadMeters);
    if (delaySec >= 60)
      detail += " · +" + Math.round(delaySec / 60.0) + " " + MotoI18n.t("min delay");
    if (!detail.isEmpty())
      msg = msg + " · " + detail;
    showBanner(MotoI18n.t("Traffic data"), title, msg, false, 8000L);
    int tile = category == 8 ? 0xFFD32F2F : mColors.accent;
    bannerGlyph(category == 8 ? R.drawable.ic_moto_road_closed : R.drawable.ic_moto_info, tile);
    String spokenBody = hasDesc ? (detail.isEmpty() ? description : description + " · " + detail) : detail;
    speakWarning(spokenBody.isEmpty() ? title : title + ". " + spokenBody);
    return true;
  }

  private static String formatAhead(double aheadMeters)
  {
    if (!(aheadMeters >= 0))
      return "";
    if (aheadMeters < 1000)
      return Math.round(aheadMeters) + " " + MotoI18n.t("m ahead");
    double km = aheadMeters / 1000.0;
    String number = MotoI18n.isIndonesian() ? String.format(java.util.Locale.forLanguageTag("id-ID"), "%.1f", km)
                                            : String.format(java.util.Locale.US, "%.1f", km);
    return number + " " + MotoI18n.t("km ahead");
  }

  // Warning speech queue: MotoTtsPlayer.speak flushes (QUEUE_FLUSH), so two
  // warnings spoken back-to-back would cut the first one off mid-sentence.
  // Queue them and space utterances by their estimated duration instead.
  private static final Handler SPEECH_HANDLER = new Handler(Looper.getMainLooper());
  private static final java.util.ArrayDeque<String> SPEECH_QUEUE = new java.util.ArrayDeque<>();
  private static boolean sSpeechScheduled;

  /// Speaks a warning banner aloud when a guidance voice is ready. Riding
  /// warnings must not require reading the screen.
  private static void speakWarning(@NonNull String text)
  {
    if (!isVoiceWanted() || MotoTtsPlayer.getState() != MotoTtsPlayer.State.READY_ON)
      return;
    String formatted = MotoNavSpeech.format(MotoTtsPlayer.appContext(), text);
    if (formatted.isEmpty())
      return;
    boolean start;
    synchronized (SPEECH_QUEUE)
    {
      while (SPEECH_QUEUE.size() >= 3)
        SPEECH_QUEUE.pollFirst(); // Drop the oldest queued warning, keep the newest.
      SPEECH_QUEUE.addLast(formatted);
      start = !sSpeechScheduled;
      sSpeechScheduled = true;
    }
    if (start)
      drainSpeechQueue();
  }

  private static void drainSpeechQueue()
  {
    if (!isVoiceWanted() || MotoTtsPlayer.getState() != MotoTtsPlayer.State.READY_ON)
    {
      synchronized (SPEECH_QUEUE)
      {
        SPEECH_QUEUE.clear();
        sSpeechScheduled = false;
      }
      return;
    }
    String next;
    synchronized (SPEECH_QUEUE)
    {
      next = SPEECH_QUEUE.pollFirst();
      if (next == null)
      {
        sSpeechScheduled = false;
        return;
      }
    }
    MotoTtsPlayer.INSTANCE.speak(next);
    long delayMs = Math.min(12_000L, 700L + next.length() * 65L);
    SPEECH_HANDLER.postDelayed(MotoBar::drainSpeechQueue, delayMs);
  }

  static void clearSpeechQueue()
  {
    synchronized (SPEECH_QUEUE)
    {
      SPEECH_QUEUE.clear();
      sSpeechScheduled = false;
    }
    SPEECH_HANDLER.removeCallbacksAndMessages(null);
  }

  /// Warns once per closed segment while navigating (traffic sampling finds it ahead).
  /// Called on the main thread from MotoTrafficOverlay; deduped by segment id, and the
  /// set clears when navigation starts so the same closure warns again on the next ride.
  private void onRoadClosed(String segmentId, double lat, double lon)
  {
    if (isBannerBusy() || segmentId == null)
      return;
    String key = segmentId + "@" + Math.round(lat * 1000) + "," + Math.round(lon * 1000);
    if (!mClosureWarned.add(key))
      return;
    showBanner(MotoI18n.t("Traffic data"), MotoI18n.t("Road closed ahead"),
               MotoI18n.t("TomTom reports this road is closed ahead — slow down and watch for barriers"), false, 8000L);
    bannerGlyph(R.drawable.ic_moto_road_closed, 0xFFD32F2F);
    speakWarning(MotoI18n.t("Road closed ahead") + ". "
                 + MotoI18n.t("TomTom reports this road is closed ahead — slow down and watch for barriers"));
  }

  /// Persistent Home check-engine indicator: stays lit from DUE_SOON through
  /// OVERDUE regardless of banner snooze, clearing only after a fresh oil log.
  private void updateHomeOilIcon()
  {
    if (mColors == null)
      return;
    MotoMaintenanceLog.OilInfo oil = MotoMaintenanceLog.cachedOilInfo(mActivity);
    if (oil.kind == MotoMaintenanceLog.OilKind.OVERDUE)
    {
      mHomeOilIcon.setColorFilter(mColors.bad);
      mHomeOilIcon.setVisibility(VISIBLE);
    }
    else if (oil.kind == MotoMaintenanceLog.OilKind.DUE_SOON)
    {
      mHomeOilIcon.setColorFilter(mColors.warn);
      mHomeOilIcon.setVisibility(VISIBLE);
    }
    else
    {
      mHomeOilIcon.setVisibility(GONE);
    }
  }

  /// Dismissible oil-reminder banner: shown once per session when the change
  /// becomes due soon, and again if it escalates to overdue. No snooze timer;
  /// Later hides it until the rank rises or the app is reopened.
  private void checkOilBanner()
  {
    MotoMaintenanceLog.OilInfo oil = MotoMaintenanceLog.cachedOilInfo(mActivity);
    int rank = switch (oil.kind)
    {
      case OVERDUE -> 2;
      case DUE_SOON -> 1;
      default -> 0;
    };
    if (rank == 0)
    {
      mOilBannerRank = 0;
      return;
    }
    if (rank <= mOilBannerRank || isBannerBusy())
      return;
    mOilBannerRank = rank;
    String title = rank == 2 ? MotoI18n.t("Oil overdue") : MotoI18n.t("Oil change due soon");
    showBanner(MotoI18n.t("Maintenance"), title, MotoMaintenanceLog.oilLine(oil), false, 15000L, MotoI18n.t("Open"),
               () -> mActivity.startActivity(new android.content.Intent(mActivity, MotoMaintenanceActivity.class)));
    mBannerLater.setVisibility(VISIBLE);
    bannerGlyph(R.drawable.ic_moto_drop, rank == 2 ? mColors.bad : mColors.warn);
  }

  /// Warns once per hour when the coming hour looks wet, also while navigating.
  private void checkRainWarning(@NonNull Messages.Weather w)
  {
    if (w.hours.size() < 2 || Forecast.isWet(w.hours.get(0)))
      return;
    Messages.Weather.Hour next = w.hours.get(1);
    if (!Forecast.isWet(next))
      return;
    String key = java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_YEAR) + ":" + next.hour;
    if (key.equals(mRainWarnedKey) || isBannerBusy())
      return;
    mRainWarnedKey = key;
    showBanner(MotoI18n.t("Weather"),
               String.format(Locale.ENGLISH, MotoI18n.t("Rain expected around %02d:00"), next.hour),
               next.pop + MotoI18n.t("% · get your rain gear ready"), false, 8000L);
    bannerGlyph(R.drawable.ic_moto_rain, rainColor());
  }

  private void runBannerAction()
  {
    Runnable run = mBannerActionRun;
    mBannerActionRun = null;
    mHandler.removeCallbacks(mHideBanner);
    mHideBanner.run();
    if (run != null)
      run.run();
  }

  private void showBanner(@NonNull String app, @NonNull String title, @NonNull String message, boolean call,
                          long durationMs)
  {
    showBanner(app, title, message, call, durationMs, null, null);
  }

  private void showBanner(@NonNull String app, @NonNull String title, @NonNull String message, boolean call,
                          long durationMs, @Nullable String action, @Nullable Runnable onAction)
  {
    showBanner(app, title, message, call, durationMs, action, onAction, "");
  }

  private void showBanner(@NonNull String app, @NonNull String title, @NonNull String message, boolean call,
                          long durationMs, @Nullable String action, @Nullable Runnable onAction, @NonNull String icon)
  {
    Runnable prevDismiss = mBannerDismissRun;
    mBannerDismissRun = null;
    if (prevDismiss != null)
      prevDismiss.run();
    mBannerIconHash = icon;
    Drawable drawable = notifIcon(icon);
    mBannerIcon.setImageDrawable(drawable);
    mBannerIcon.setBackground(null);
    mBannerIcon.setPadding(0, 0, 0, 0);
    mBannerIcon.clearColorFilter();
    mBannerIcon.setVisibility(drawable == null ? GONE : VISIBLE);
    mBannerActionRun = onAction;
    mBannerAction.setText(action == null ? "" : action);
    mBannerAction.setVisibility(action == null ? GONE : VISIBLE);
    mBannerLater.setVisibility(GONE);
    mBannerCall = call;
    mBannerUntilMs = SystemClock.elapsedRealtime() + durationMs;
    mBannerApp.setText(app.toUpperCase(Locale.ENGLISH));
    mBannerTitle.setText(title);
    mBannerText.setText(message);
    mBannerText.setVisibility(message.isEmpty() ? GONE : VISIBLE);
    styleBanner();
    mHandler.removeCallbacks(mHideBanner);
    mBanner.animate().cancel();
    mBannerCountdown.animate().cancel();
    if (!call && durationMs > 0)
    {
      mBannerCountdown.setScaleX(1f);
      mBannerCountdown.setVisibility(VISIBLE);
      mBannerCountdown.animate()
          .scaleX(0f)
          .setDuration(durationMs)
          .setInterpolator(new android.view.animation.LinearInterpolator())
          .start();
    }
    else
    {
      mBannerCountdown.setVisibility(GONE);
    }
    if (mBanner.getVisibility() != VISIBLE)
    {
      mBanner.setAlpha(0f);
      mBanner.setTranslationY(-dp(40));
      mBanner.setVisibility(VISIBLE);
    }
    mBanner.animate().alpha(1f).translationY(0f).setDuration(220L).start();
    mHandler.postDelayed(mHideBanner, durationMs);
  }

  /// A white glyph on a coloured tile in place of an app icon, as in the design (call, rain, place).
  private void bannerGlyph(int drawable, int tile)
  {
    mBannerIconHash = "";
    mBannerIcon.setImageResource(drawable);
    mBannerIcon.setColorFilter(0xFFFFFFFF);
    mBannerIcon.setBackground(MotoColors.rounded(tile, dp(12)));
    mBannerIcon.setPadding(dp(9), dp(9), dp(9), dp(9));
    mBannerIcon.setVisibility(VISIBLE);
  }

  private void styleBanner()
  {
    if (mColors == null)
      return;
    int bg = mBannerCall ? 0xFF0F9D58 : mColors.card;
    int fg = mBannerCall ? 0xFFFFFFFF : mColors.text;
    mBanner.setBackground(MotoColors.rounded(bg, dp(20)));
    mBannerApp.setTextColor(mBannerCall ? 0xFFFFFFFF : mColors.accent);
    mBannerTitle.setTextColor(fg);
    mBannerText.setTextColor(mBannerCall ? 0xE6FFFFFF : mColors.textDim);
    mBannerAction.setBackground(MotoColors.rounded(mColors.accent, dp(24)));
    mBannerLater.setBackground(MotoColors.rounded(mColors.pill, dp(24)));
    mBannerLater.setTextColor(mColors.text);
    mBannerCountdown.setBackgroundColor(mColors.accent);
  }

  // ---- Moto Link ----

  @Nullable
  private Boolean mWasLinked;

  @Override
  public void onPhoneFindStopped()
  {
    android.widget.FrameLayout modal = mFindModal;
    mFindModal = null;
    if (modal != null && modal.getParent() instanceof ViewGroup)
      ((ViewGroup) modal.getParent()).removeView(modal);
    if (MotoLinkServer.get(getContext()).wasFindRefused())
      toast(MotoI18n.t("Find phone is off in RYDNEX LINK on your phone"));
    updatePhoneStatus();
  }

  @Override
  public void onPhoneLinkChanged()
  {
    updatePhoneStatus();
    MotoLinkServer link = MotoLinkServer.get(mActivity);
    boolean linked = link.isLinked();
    if (mWasLinked != null && mWasLinked != linked)
      toast(linked ? MotoI18n.t("Phone connected") : MotoI18n.t("Phone disconnected"));
    if (linked && !Boolean.TRUE.equals(mWasLinked))
      mLinkedAt = SystemClock.elapsedRealtime();
    mWasLinked = linked;
    updateIdleCard(MotoRoutingController.get().isNavigating());
    if (linked)
    {
      if (!Boolean.TRUE.equals(mWasLinked))
        mSentWatchNavActive = false;
      warnPhoneBattery(link.getPhoneBattery(), link.isPhoneCharging());
      requestWeatherFromPhoneIfNeeded(true);
    }
    else
    {
      // The head unit's own notifications stay.
      mNotifs.removeIf(n -> !n.icon.startsWith(LOCAL_ICON));
      if (mBannerCall)
      {
        mHandler.removeCallbacks(mHideBanner);
        mHideBanner.run();
      }
    }
    renderNotifs();
  }

  @Override
  public void onPhoneNotification(@NonNull Messages.Notif n)
  {
    addNotif(n.id, n.app, n.title, n.text, n.icon);
    if (!isBannerBusy())
      showBanner(n.app + " · " + new SimpleDateFormat("HH:mm", INDONESIA).format(new Date()), n.title, n.text, false,
                 5000L, null, null, n.icon);
  }

  @Override
  public void onLocalNotification(@NonNull String key, @NonNull String pkg, @NonNull String title, @NonNull String text,
                                  boolean alert)
  {
    String app = MotoApps.label(mActivity, pkg);
    if (title.isEmpty())
      title = app;
    // Silent updates of a row already shown keep their place instead of jumping to the top.
    for (int i = 0; i < mNotifs.size(); i++)
    {
      Notif old = mNotifs.get(i);
      if (key.equals(old.id))
      {
        if (old.title.equals(title) && old.text.equals(text))
          return;
        if (!alert)
        {
          mNotifs.set(i, new Notif(key, app, title, text, old.time, LOCAL_ICON + pkg));
          renderNotifs();
          return;
        }
        break;
      }
    }
    addNotif(key, app, title, text, LOCAL_ICON + pkg);
    if (alert && !isBannerBusy())
      showBanner(app + " · " + new SimpleDateFormat("HH:mm", INDONESIA).format(new Date()), title, text, false, 5000L,
                 null, null, LOCAL_ICON + pkg);
  }

  @Override
  public void onLocalNotificationRemoved(@NonNull String key)
  {
    if (removeNotif(key))
      renderNotifs();
  }

  @Nullable
  private Drawable notifIcon(@NonNull String icon)
  {
    if (icon.startsWith(LOCAL_ICON))
      return MotoApps.icon(mActivity, icon.substring(LOCAL_ICON.length()));
    Bitmap b = MotoLinkServer.get(mActivity).getIcon(icon);
    return b != null ? new android.graphics.drawable.BitmapDrawable(getResources(), b) : null;
  }

  @Override
  public void onPhoneNotificationRemoved(@NonNull String id)
  {
    if (removeNotif(id))
      renderNotifs();
  }

  @Override
  public void onPhoneCall(@NonNull Messages.Call call)
  {
    if (!call.isRinging())
    {
      if (mBannerCall)
      {
        mHandler.removeCallbacks(mHideBanner);
        mHideBanner.run();
      }
      return;
    }
    String caller = call.name.isEmpty() ? MotoI18n.t("Unknown caller") : call.name;
    addNotif(null, MotoI18n.t("Call"), caller,
             call.app.isEmpty() ? MotoI18n.t("Incoming call") : call.app + MotoI18n.t(" call"), "");
    showBanner(call.app.isEmpty() ? MotoI18n.t("Incoming call") : call.app + MotoI18n.t(" call"), caller,
               call.app.isEmpty() ? "" : MotoI18n.t("Incoming call"), true, 30000L);
    bannerGlyph(R.drawable.ic_moto_call, 0x33FFFFFF);
  }

  @Override
  public void onPhonePlace(@NonNull Messages.Place p, @NonNull MotoLinkServer.AckCallback ack)
  {
    MotoPlaces.Place target = new MotoPlaces.Place(p.name, p.name, p.lat, p.lon);
    StringBuilder msg = new StringBuilder(p.addr);
    Location loc =
        mLocation != null ? mLocation : MotoLocationHelper.get(mActivity).getSavedLocation();
    if (loc != null)
    {
      float[] meters = new float[1];
      Location.distanceBetween(loc.getLatitude(), loc.getLongitude(), p.lat, p.lon, meters);
      if (msg.length() > 0)
        msg.append(" · ");
      msg.append(meters[0] < 1000 ? Math.round(meters[0] / 10) * 10 + " m"
                                  : String.format(Locale.ENGLISH, "%.1f km", meters[0] / 1000));
    }
    if (!p.exact)
      msg.append(msg.length() > 0 ? " · " : "").append("approximate");
    mHandler.removeCallbacks(mClearPhonePin);
    MotoRoutingController rc = MotoRoutingController.get();
    boolean routing = rc.isNavigating() || rc.isPlanning();
    String label = MotoI18n.t("Place from phone");
    boolean pinnedOnMap = false;
    boolean waitMapRender = false;
    switch (p.action)
    {
    case Messages.Place.NAVIGATE:
      // Starting right away is fine when idle; a route in progress is only replaced on Go.
      if (!routing)
      {
        rc.awaitNextBuildResult(ok -> ack.done(ok, ok ? "" : "no_route"));
        navigateToPlace(target);
        if (mActivity.getMotoPendingEnd() != null)
        {
          mHandler.postDelayed(() -> {
            if (mActivity.getMotoPendingEnd() != null)
              ack.done(false, "no_gps");
          }, 10_000L);
        }
        return;
      }
      break;
    case Messages.Place.SAVE:
      if (!MotoLinkServer.get(mActivity).consumeAlreadySavedPlace(p.id))
        MotoPlaces.add(mActivity, target);
      label = MotoI18n.t("Saved from phone");
      break;
    default:
      showPin(p, !routing);
      pinnedOnMap = !routing;
      waitMapRender = true;
      break;
    }
    if (mBannerCall)
    {
      toast(label + ": " + p.name);
      if (pinnedOnMap)
        mHandler.postDelayed(mClearPhonePin, 30000L);
      ackPhonePlaceShown(waitMapRender, ack);
      return;
    }
    showBanner(label, p.name, msg.toString(), false, 30000L, "Go", () -> navigateToPlace(target));
    if (pinnedOnMap)
      mBannerDismissRun = mClearPhonePin;
    bannerGlyph(R.drawable.ic_moto_pin, mColors.accent);
    ackPhonePlaceShown(waitMapRender, ack);
  }

  private void ackPhonePlaceShown(boolean waitMapRender, @NonNull MotoLinkServer.AckCallback ack)
  {
    if (waitMapRender)
    {
      mActivity.getMapScene().getMapView().getMapAsync(map -> mHandler.post(() -> ack.done(true, "")));
      mHandler.postDelayed(() -> ack.done(true, ""), 1200L);
    }
    else
    {
      mHandler.post(() -> ack.done(true, ""));
    }
  }

  /// Already saved with a New label by the link server, so nothing is lost when the banner goes; Open reviews it.
  @Override
  public void onPhoneTrip(@NonNull id.moto.link.protocol.Gpx.Trip trip, @NonNull MotoTripPlans.Plan plan,
                          @NonNull MotoLinkServer.AckCallback ack)
  {
    int stops = plan.stopCount();
    String phone = MotoLinkServer.get(mActivity).getPhoneName();
    String msg = (stops == 1 ? MotoI18n.t("1 stop") : stops + MotoI18n.t(" stops"))
               + (phone == null || phone.isEmpty() ? "" : MotoI18n.t(" · from ") + phone);
    if (mBannerCall)
    {
      toast(MotoI18n.t("Trip received: ") + plan.name);
      mHandler.post(() -> ack.done(true, ""));
      return;
    }
    showBanner(MotoI18n.t("Trip received"), plan.name, msg, false, 30000L, MotoI18n.t("Open"), () -> {
      mPanels.openSaved(true);
      mPanels.reviewTrip(trip, plan.name);
    });
    // The trip is already saved, so Later just closes the banner; it stays New in the trip list.
    mBannerLater.setVisibility(VISIBLE);
    bannerGlyph(R.drawable.ic_moto_route, mColors.accent);
    mHandler.post(() -> ack.done(true, ""));
  }

  /// Drops a named pin on the map through Organic Maps' map API (the same as an om://map link), and moves the map
  /// to it unless a route is on screen.
  private void showPin(@NonNull Messages.Place p, boolean move)
  {
    String url = String.format(Locale.ROOT, "om://map?v=1&ll=%.6f,%.6f&n=%s", p.lat, p.lon,
                               android.net.Uri.encode(p.name.isEmpty() ? MotoI18n.t("Place from phone") : p.name));
    if (MotoFramework.nativeParseAndSetApiUrl(url) != MotoFramework.RequestType.MAP)
      return;
    if (move)
    {
      MotoFramework.nativeStopLocationFollow();
      MotoFramework.executeMapApiRequest();
    }
  }

  @Override
  public void onPhoneIcon(@NonNull String hash)
  {
    if (hash.equals(mBannerIconHash) && mBanner.getVisibility() == VISIBLE)
    {
      mBannerIcon.setImageBitmap(MotoLinkServer.get(mActivity).getIcon(hash));
      mBannerIcon.setVisibility(VISIBLE);
    }
    for (Notif n : mNotifs)
      if (hash.equals(n.icon))
      {
        renderNotifs();
        break;
      }
  }

  private void openPicker(int slot)
  {
    runUnlocked(
        ()
            -> mActivity.startActivity(
                new Intent(mActivity, MotoAppsActivity.class).putExtra(MotoAppsActivity.EXTRA_PICK_SLOT, slot)));
  }

  private void openDrawer()
  {
    mActivity.startActivity(new Intent(mActivity, MotoAppsActivity.class));
  }

  private void startVoice()
  {
    if (!MotoSetup.isOn(mActivity, MotoSetup.Feature.VOICE_COMMANDS))
    {
      toast(MotoI18n.t("Turn on Voice commands in Settings › Setup"));
      return;
    }
    if (!MotoVoice.available(mActivity))
    {
      toast(MotoI18n.t("No voice input on this device"));
      return;
    }
    // The device's own voice input hears the user; the text still goes through RYDNEX's command mapping.
    Intent intent = MotoVoice.recognizerIntent(mActivity);
    MotoNameMatcher.cancelActive();
    mVoiceLauncher.launch(intent);
  }

  private void handleVoice(@NonNull List<String> heard)
  {
    MotoVoice.Command cmd = MotoVoice.parse(heard);
    if (cmd == null)
    {
      toast("\"" + heard.get(0) + MotoI18n.t("\" not recognized"));
      return;
    }
    switch (cmd.kind)
    {
    case SEARCH ->
    {
      MotoPlaces.Place saved = MotoPlaces.match(mActivity, cmd.argument);
      if (saved != null)
        navigateToPlace(saved);
      else if (MotoVoice.isFuel(cmd.argument))
      {
        mActivity.showSearch("Gas station ", "en", false);
        toast(MotoI18n.t("Searching gas stations"));
      }
      else
      {
        String q = MotoVoice.cleanQuery(cmd.argument);
        toast(MotoI18n.t("Looking for \"") + q + "\"");
        MotoNameMatcher.match(mActivity, q, name -> {
          String target = name != null ? name : q;
          mActivity.showSearch(target);
          if (name != null && !MotoNameMatcher.clean(name).equals(MotoNameMatcher.clean(q)))
            toast(MotoI18n.t("Found \"") + name + "\"");
        });
      }
    }
    case OPEN_APP ->
    {
      MotoApps.Entry e = MotoVoice.matchApp(MotoApps.load(mActivity), cmd.argument);
      if (e != null && MotoApps.launch(mActivity, e.component))
        toast(MotoI18n.t("Opening ") + e.label);
      else
        toast(MotoI18n.t("App \"") + cmd.argument + MotoI18n.t("\" not found"));
    }
    case PLAY ->
    {
      mMedia.play();
      toast(MotoI18n.t("Play"));
    }
    case PAUSE ->
    {
      mMedia.pause();
      toast(MotoI18n.t("Pause"));
    }
    case NEXT ->
    {
      mMedia.next();
      toast(MotoI18n.t("Next track"));
    }
    case PREVIOUS ->
    {
      mMedia.previous();
      toast(MotoI18n.t("Previous track"));
    }
    case DRAWER -> openDrawer();
    }
  }

  private void toast(@NonNull String message)
  {
    Toast.makeText(mActivity, message, Toast.LENGTH_SHORT).show();
  }
}
