package id.moto.nav.moto;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.telephony.TelephonyManager;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;
import id.moto.nav.R;

public final class MotoIgnitionService extends Service
{
  private static final String TAG = "MotoIgnition";
  private static final String CHANNEL = "moto_ignition";
  private static final int NOTIFICATION_ID = 7301;
  private static final long OFF_DELAY_MS = 15_000L;
  // Bluetooth goes off this long after the ignition is off, or after the last device left while it is on.
  private static final long BLUETOOTH_OFF_DELAY_MS = 2L * 60 * 1000;
  private static final String PREFS = "moto";
  private static final String KEY_ENABLED = "ignition";
  private static final String KEY_AUTO_OFF = "ignition_auto_off";
  private static final String KEY_AUTO_OFF_HOURS = "ignition_auto_off_hours";
  static final int AUTO_OFF_STEP_HOURS = 12;
  static final int AUTO_OFF_MAX_HOURS = 96;

  private final Handler mHandler = new Handler(Looper.getMainLooper());
  @Nullable
  private PowerManager.WakeLock mWakeLock;

  private static final long LOCATION_RESTART_DELAY_MS = 2_000L;
  private static final int LOCATION_RESTART_MAX_TRIES = 15;

  private final Runnable mParkRunnable = this::park;
  private final Runnable mRestartLocationRunnable = this::restartLocationAfterIgnitionOn;
  // Set by park(), which switches the system location off; consumed on the next ignition on.
  private boolean mParkedLocationOff;
  private int mLocationRestartTries;

  private final BroadcastReceiver mPowerReceiver = new BroadcastReceiver() {
    @Override
    public void onReceive(Context context, Intent intent)
    {
      if (Intent.ACTION_POWER_CONNECTED.equals(intent.getAction()))
        onIgnitionOn();
      else if (Intent.ACTION_POWER_DISCONNECTED.equals(intent.getAction()))
        onIgnitionOff();
    }
  };

  private final BroadcastReceiver mBluetoothReceiver = new BroadcastReceiver() {
    @Override
    public void onReceive(Context context, Intent intent)
    {
      // While parked the ignition-off timer stands whatever connects.
      if (!isPlugged(context))
        return;
      String action = intent.getAction();
      if (BluetoothDevice.ACTION_ACL_CONNECTED.equals(action))
        cancelBluetoothOff(context);
      else if (BluetoothDevice.ACTION_ACL_DISCONNECTED.equals(action)
               || intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1) == BluetoothAdapter.STATE_ON)
        watchBluetoothIdle(context);
    }
  };

  public static boolean isEnabled(@NonNull Context context)
  {
    return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, true);
  }

  public static void setEnabled(@NonNull Context context, boolean enabled)
  {
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, enabled).apply();
    if (enabled)
    {
      start(context);
    }
    else
    {
      cancelShutdown(context);
      cancelBluetoothOff(context);
      context.stopService(new Intent(context, MotoIgnitionService.class));
    }
  }

  public static boolean isAutoOffEnabled(@NonNull Context context)
  {
    return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_AUTO_OFF, false);
  }

  public static int autoOffHours(@NonNull Context context)
  {
    return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_AUTO_OFF_HOURS, 48);
  }

  /// Applies to the next unplug; a shutdown already pending is moved to the new time from now.
  public static void setAutoOffHours(@NonNull Context context, int hours)
  {
    hours = Math.max(AUTO_OFF_STEP_HOURS, Math.min(AUTO_OFF_MAX_HOURS, hours));
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_AUTO_OFF_HOURS, hours).apply();
    if (isAutoOffEnabled(context) && isEnabled(context) && !isPlugged(context))
      scheduleShutdown(context);
  }

  public static void setAutoOffEnabled(@NonNull Context context, boolean enabled)
  {
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_AUTO_OFF, enabled).apply();
    if (enabled && isEnabled(context) && !isPlugged(context))
      scheduleShutdown(context);
    else if (!enabled)
      cancelShutdown(context);
  }

  public static void startFromBoot(@NonNull Context context)
  {
    if (!isEnabled(context))
      return;
    startService(context.getApplicationContext());
  }

  public static void start(@NonNull Context context)
  {
    if (!isEnabled(context))
      return;
    Context app = context.getApplicationContext();
    MotoRoot.check(granted -> {
      if (granted && isEnabled(app))
        startService(app);
    });
  }

  private static void startService(@NonNull Context context)
  {
    try
    {
      ContextCompat.startForegroundService(context, new Intent(context, MotoIgnitionService.class));
    }
    catch (RuntimeException e)
    {
      Log.w(TAG, "Unable to start ignition service", e);
    }
  }

  @Override
  public void onCreate()
  {
    super.onCreate();
    NotificationManager nm = getSystemService(NotificationManager.class);
    if (nm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
      nm.createNotificationChannel(new NotificationChannel(CHANNEL, MotoI18n.t("Ignition"), NotificationManager.IMPORTANCE_MIN));
    Notification n = new NotificationCompat.Builder(this, CHANNEL)
                         .setSmallIcon(R.drawable.ic_moto_bolt)
                         .setContentTitle("RYDNEX")
                         .setContentText(MotoI18n.t("Watching the ignition"))
                         .setOngoing(true)
                         .setPriority(NotificationCompat.PRIORITY_MIN)
                         .build();
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
      startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
    else
      startForeground(NOTIFICATION_ID, n);
    IntentFilter filter = new IntentFilter();
    filter.addAction(Intent.ACTION_POWER_CONNECTED);
    filter.addAction(Intent.ACTION_POWER_DISCONNECTED);
    ContextCompat.registerReceiver(this, mPowerReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED);
    IntentFilter bt = new IntentFilter();
    bt.addAction(BluetoothDevice.ACTION_ACL_CONNECTED);
    bt.addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED);
    bt.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
    ContextCompat.registerReceiver(this, mBluetoothReceiver, bt, ContextCompat.RECEIVER_NOT_EXPORTED);
    if (isPlugged(this))
      watchBluetoothIdle(this);
    Log.i(TAG, "Ignition service started");
    MotoRoot.check(granted -> {
      if (!granted)
      {
        Log.w(TAG, "Root unavailable; stopping ignition service");
        stopSelf();
      }
    });
  }

  @Override
  public int onStartCommand(Intent intent, int flags, int startId)
  {
    return START_STICKY;
  }

  // A broadcast, unlike a foreground service start, is always delivered from an inexact alarm on Android 12+.
  public static final class ShutdownReceiver extends BroadcastReceiver
  {
    @Override
    public void onReceive(Context context, Intent intent)
    {
      if (isPlugged(context) || !isEnabled(context) || !isAutoOffEnabled(context))
        return;
      Log.i(TAG, "Unplugged for " + autoOffHours(context) + " hours, powering off");
      MotoRoot.run("svc power shutdown");
    }
  }

  public static final class BluetoothOffReceiver extends BroadcastReceiver
  {
    @Override
    public void onReceive(Context context, Intent intent)
    {
      if (!isEnabled(context))
        return;
      boolean plugged = isPlugged(context);
      if (plugged && hasConnectedDevice(context))
        return;
      Log.i(TAG, plugged ? "No Bluetooth device for a while, Bluetooth off" : "Parked for a while, Bluetooth off");
      // The process may sleep again right after onReceive, so keep the broadcast open until su is done.
      PendingResult result = goAsync();
      new Thread(() -> {
        MotoRoot.runSync("cmd bluetooth_manager disable");
        result.finish();
      }).start();
    }
  }

  @Override
  public void onDestroy()
  {
    mHandler.removeCallbacks(mParkRunnable);
    mHandler.removeCallbacks(mRestartLocationRunnable);
    try
    {
      unregisterReceiver(mPowerReceiver);
      unregisterReceiver(mBluetoothReceiver);
    }
    catch (IllegalArgumentException ignored)
    {
    }
    releaseWakeLock();
    super.onDestroy();
  }

  @Nullable
  @Override
  public IBinder onBind(Intent intent)
  {
    return null;
  }

  private void pauseMusic()
  {
    android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
    long t = SystemClock.uptimeMillis();
    am.dispatchMediaKeyEvent(new android.view.KeyEvent(t, t, android.view.KeyEvent.ACTION_DOWN,
                                                       android.view.KeyEvent.KEYCODE_MEDIA_PAUSE, 0));
    am.dispatchMediaKeyEvent(new android.view.KeyEvent(t, t, android.view.KeyEvent.ACTION_UP,
                                                       android.view.KeyEvent.KEYCODE_MEDIA_PAUSE, 0));
  }

  private void onIgnitionOn()
  {
    Log.i(TAG, "Ignition on");
    mHandler.removeCallbacks(mParkRunnable);
    releaseWakeLock();
    cancelShutdown(this);
    watchBluetoothIdle(this);
    // Without a SIM the modem only hunts for emergency service, which costs power and heat, so stay in airplane mode.
    String airplane = hasSim(this) ? "cmd connectivity airplane-mode disable" : "true";
    MotoRoot.run("cmd location set-location-enabled true", airplane, "cmd bluetooth_manager enable", "sleep 1",
                 "input keyevent 224", "am start -a android.intent.action.MAIN -c android.intent.category.HOME");
    // The root commands above run async, so restart tracking with a delay (and retries while
    // the system location is still coming up).
    mHandler.removeCallbacks(mRestartLocationRunnable);
    mLocationRestartTries = 0;
    mHandler.postDelayed(mRestartLocationRunnable, LOCATION_RESTART_DELAY_MS);
  }

  private void restartLocationAfterIgnitionOn()
  {
    if (!isPlugged(this))
      return;
    // Root commands run async and the wake batch ends with HOME; retry until the
    // system location services are back on (~30 s cap).
    if (!MotoGpsLocation.servicesOn(this))
    {
      if (++mLocationRestartTries < LOCATION_RESTART_MAX_TRIES)
        mHandler.postDelayed(mRestartLocationRunnable, LOCATION_RESTART_DELAY_MS);
      return;
    }
    if (MotoGpsLocation.isActive(this))
    {
      mParkedLocationOff = false;
      return;
    }
    Log.i(TAG, "Restarting location tracking after ignition on");
    MotoGpsLocation.resumeInForeground(this);
    mParkedLocationOff = false;
  }

  private static boolean hasSim(@NonNull Context context)
  {
    TelephonyManager tm = context.getSystemService(TelephonyManager.class);
    if (tm == null)
      return false;
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O)
      return tm.getSimState() != TelephonyManager.SIM_STATE_ABSENT;
    int slots = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ? tm.getActiveModemCount() : tm.getPhoneCount();
    for (int i = 0; i < slots; i++)
      if (tm.getSimState(i) != TelephonyManager.SIM_STATE_ABSENT)
        return true;
    return false;
  }

  private void onIgnitionOff()
  {
    pauseMusic();
    Log.i(TAG, "Ignition off: screen off now, parking in " + OFF_DELAY_MS / 1000 + " s");
    MotoLinkServer.get(this).sendBikeParked();
    mHandler.removeCallbacks(mParkRunnable);
    mHandler.removeCallbacks(mRestartLocationRunnable);
    acquireWakeLock();
    MotoRoot.run("input keyevent 223");
    mHandler.postDelayed(mParkRunnable, OFF_DELAY_MS);
    if (isAutoOffEnabled(this))
      scheduleShutdown(this);
    scheduleBluetoothOff(this);
  }

  private void park()
  {
    if (isPlugged(this))
    {
      releaseWakeLock();
      return;
    }
    mParkedLocationOff = true;
    MotoTrips.get(this).finish();
    // Airplane mode may take Bluetooth down with it. With nothing connected there is nothing
    // to keep: turn Bluetooth off right away. A connected device gets the grace timer instead.
    BluetoothAdapter adapter = adapter(this);
    boolean keepBluetooth = adapter != null && adapter.isEnabled() && hasConnectedDevice(this);
    Log.i(TAG, "Parked: location off, airplane on, Bluetooth "
               + (keepBluetooth ? "off in " + BLUETOOTH_OFF_DELAY_MS / 60000 + " min" : "off now"));
    MotoRoot.run("cmd location set-location-enabled false", "cmd connectivity airplane-mode enable",
                 keepBluetooth ? "sleep 2; cmd bluetooth_manager enable" : "cmd bluetooth_manager disable");
    if (!keepBluetooth)
      cancelBluetoothOff(this);
    // Releasing now could let the CPU sleep before su runs the commands above.
    if (mWakeLock != null)
      mWakeLock.acquire(10_000L);
  }

  @Nullable
  private static BluetoothAdapter adapter(@NonNull Context context)
  {
    BluetoothManager bm = context.getSystemService(BluetoothManager.class);
    return bm != null ? bm.getAdapter() : null;
  }

  private static boolean hasConnectedDevice(@NonNull Context context)
  {
    BluetoothManager bm = context.getSystemService(BluetoothManager.class);
    BluetoothAdapter adapter = bm != null ? bm.getAdapter() : null;
    if (adapter == null || !adapter.isEnabled())
      return false;
    try
    {
      // The RYDNEX LINK phone is a GATT client of ours; helmet intercoms are headset or A2DP.
      if (!bm.getConnectedDevices(BluetoothProfile.GATT_SERVER).isEmpty())
        return true;
      return adapter.getProfileConnectionState(BluetoothProfile.HEADSET) == BluetoothProfile.STATE_CONNECTED
          || adapter.getProfileConnectionState(BluetoothProfile.A2DP) == BluetoothProfile.STATE_CONNECTED;
    }
    catch (SecurityException e)
    {
      Log.w(TAG, "No Bluetooth permission, treating as connected", e);
      return true;
    }
  }

  /// With the ignition on, Bluetooth goes off once no device has been connected for a while.
  private static void watchBluetoothIdle(@NonNull Context context)
  {
    if (hasConnectedDevice(context))
      cancelBluetoothOff(context);
    else
      scheduleBluetoothOff(context);
  }

  @NonNull
  private static PendingIntent bluetoothOffIntent(@NonNull Context context)
  {
    Context app = context.getApplicationContext();
    Intent i = new Intent(app, BluetoothOffReceiver.class);
    return PendingIntent.getBroadcast(app, 2, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
  }

  private static void scheduleBluetoothOff(@NonNull Context context)
  {
    AlarmManager am = context.getSystemService(AlarmManager.class);
    if (am == null)
      return;
    long at = SystemClock.elapsedRealtime() + BLUETOOTH_OFF_DELAY_MS;
    // An inexact alarm may come many minutes late on Android 12+.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms())
      am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, bluetoothOffIntent(context));
    else
      am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, bluetoothOffIntent(context));
  }

  private static void cancelBluetoothOff(@NonNull Context context)
  {
    AlarmManager am = context.getSystemService(AlarmManager.class);
    if (am != null)
      am.cancel(bluetoothOffIntent(context));
  }

  private static boolean isPlugged(@NonNull Context context)
  {
    Intent battery =
        context.getApplicationContext().registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
    return battery != null && battery.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
  }

  @NonNull
  private static PendingIntent shutdownIntent(@NonNull Context context)
  {
    Context app = context.getApplicationContext();
    Intent i = new Intent(app, ShutdownReceiver.class);
    return PendingIntent.getBroadcast(app, 1, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
  }

  private static void scheduleShutdown(@NonNull Context context)
  {
    AlarmManager am = context.getSystemService(AlarmManager.class);
    if (am != null)
      am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP,
                              SystemClock.elapsedRealtime() + autoOffHours(context) * 3_600_000L,
                              shutdownIntent(context));
  }

  private static void cancelShutdown(@NonNull Context context)
  {
    AlarmManager am = context.getSystemService(AlarmManager.class);
    if (am != null)
      am.cancel(shutdownIntent(context));
  }

  private void acquireWakeLock()
  {
    if (mWakeLock == null)
    {
      PowerManager pm = getSystemService(PowerManager.class);
      if (pm == null)
        return;
      mWakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MotoNav:ignition");
      mWakeLock.setReferenceCounted(false);
    }
    mWakeLock.acquire(OFF_DELAY_MS + 10_000L);
  }

  private void releaseWakeLock()
  {
    if (mWakeLock != null && mWakeLock.isHeld())
      mWakeLock.release();
  }
}
