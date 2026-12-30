package id.moto.nav.moto;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;
import id.moto.nav.R;

// Keeps GPS fixes and the phone's tilt flowing into MotoTrips while a trip records, also behind other apps.
public final class MotoTripService extends Service
{
  private static final String TAG = "MotoTripService";
  private static final String CHANNEL = "moto_trip";
  private static final int NOTIFICATION_ID = 7302;
  private static final long TICK_MS = 30_000L;

  private static boolean sRunning;

  private final Handler mHandler = new Handler(Looper.getMainLooper());
  @Nullable
  private LocationManager mLocationManager;
  @Nullable
  private SensorManager mSensorManager;

  // Gravity (pointing up) in device axes, to turn the gyroscope's rates into the turn about the vertical.
  private final float[] mGravity = new float[3];
  private boolean mHasGravity;

  // Feeds the lean chart: the rate about the vertical doesn't depend on how the phone is mounted.
  private final SensorEventListener mSensorListener = new SensorEventListener() {
    @Override
    public void onSensorChanged(SensorEvent event)
    {
      float[] v = event.values;
      if (event.sensor.getType() == Sensor.TYPE_GRAVITY)
      {
        System.arraycopy(v, 0, mGravity, 0, 3);
        mHasGravity = true;
        return;
      }
      if (!mHasGravity)
        return;
      double g = Math.sqrt(mGravity[0] * mGravity[0] + mGravity[1] * mGravity[1] + mGravity[2] * mGravity[2]);
      if (g < 1)
        return;
      // Counter-clockwise seen from above is positive: a left turn.
      float yaw = (float) ((v[0] * mGravity[0] + v[1] * mGravity[1] + v[2] * mGravity[2]) / g);
      MotoTrips.get(MotoTripService.this).onYawRate(yaw);
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {}
  };

  private final LocationListener mListener = location -> {
    MotoTrips.get(this).onLocation(location);
    stopIfFinished();
  };

  private final Runnable mTick = new Runnable() {
    @Override
    public void run()
    {
      // No fixes arrive without a GPS signal, so the trip has to be closed by time as well.
      MotoTrips.get(MotoTripService.this).tick();
      if (!stopIfFinished())
        mHandler.postDelayed(this, TICK_MS);
    }
  };

  static void ensureRunning(@NonNull Context context)
  {
    if (sRunning)
      return;
    try
    {
      ContextCompat.startForegroundService(context, new Intent(context, MotoTripService.class));
      sRunning = true;
    }
    catch (RuntimeException e)
    {
      Log.w(TAG, "Unable to start trip service", e);
    }
  }

  @Override
  @SuppressLint("MissingPermission")
  public void onCreate()
  {
    super.onCreate();
    sRunning = true;
    NotificationManager nm = getSystemService(NotificationManager.class);
    if (nm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
      nm.createNotificationChannel(new NotificationChannel(CHANNEL, MotoI18n.t("Trip recording"), NotificationManager.IMPORTANCE_MIN));
    Notification n = new NotificationCompat.Builder(this, CHANNEL)
                         .setSmallIcon(R.drawable.ic_moto_bolt)
                         .setContentTitle(id.moto.nav.BuildConfig.MOTO_CAR ? "RYDNEX CAR" : "RYDNEX")
                         .setContentText(MotoI18n.t("Recording trip"))
                         .setOngoing(true)
                         .setPriority(NotificationCompat.PRIORITY_MIN)
                         .build();
    mLocationManager = getSystemService(LocationManager.class);
    try
    {
      ServiceCompat.startForeground(this, NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
      if (mLocationManager == null
          || ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                 != PackageManager.PERMISSION_GRANTED)
        throw new SecurityException(MotoI18n.t("No location access"));
      mLocationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, mListener,
                                              Looper.getMainLooper());
      startGravity();
    }
    catch (RuntimeException e)
    {
      Log.w(TAG, "Unable to record trip in the background", e);
      stopSelf();
      return;
    }
    mHandler.postDelayed(mTick, TICK_MS);
  }

  @Override
  public int onStartCommand(Intent intent, int flags, int startId)
  {
    stopIfFinished();
    return START_NOT_STICKY;
  }

  @Override
  public void onDestroy()
  {
    mHandler.removeCallbacks(mTick);
    if (mLocationManager != null)
      mLocationManager.removeUpdates(mListener);
    if (mSensorManager != null)
      mSensorManager.unregisterListener(mSensorListener);
    sRunning = false;
    super.onDestroy();
  }

  private void startGravity()
  {
    mSensorManager = getSystemService(SensorManager.class);
    Sensor gravity = mSensorManager == null ? null : mSensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY);
    Sensor gyro = mSensorManager == null ? null : mSensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE);
    if (gravity == null || gyro == null)
      return;
    mSensorManager.registerListener(mSensorListener, gravity, SensorManager.SENSOR_DELAY_UI, mHandler);
    mSensorManager.registerListener(mSensorListener, gyro, SensorManager.SENSOR_DELAY_UI, mHandler);
  }

  private boolean stopIfFinished()
  {
    if (MotoTrips.get(this).isRecording())
      return false;
    stopSelf();
    return true;
  }

  @Nullable
  @Override
  public IBinder onBind(Intent intent)
  {
    return null;
  }
}
