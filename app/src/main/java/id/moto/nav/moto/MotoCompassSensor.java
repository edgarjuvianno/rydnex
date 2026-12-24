package id.moto.nav.moto;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.hardware.display.DisplayManager;
import android.os.SystemClock;
import android.view.Display;
import android.view.Surface;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/// Landscape-aware phone compass (TYPE_ROTATION_VECTOR with TYPE_GEOMAGNETIC_ROTATION_VECTOR fallback).
/// Applies exact Display.getRotation() correction (ROTATION_0/90/180/270, matching LocationUtils.correctCompassAngle)
/// and circular sin/cos low-pass smoothing so wrap-around across 359 <-> 0 deg never jumps.
public final class MotoCompassSensor implements SensorEventListener
{
  public interface Listener
  {
    void onHeadingChanged(float azimuthDeg);
  }

  private static final double ALPHA = 0.20;
  private static final long MIN_EMIT_INTERVAL_MS = 45L;
  private static final float MIN_EMIT_DELTA_DEG = 0.8f;

  private final Context mAppContext;
  @Nullable private final SensorManager mSensorManager;
  @Nullable private final DisplayManager mDisplayManager;
  private final Listener mListener;
  private final float[] mRotationMatrix = new float[9];
  private final float[] mOrientation = new float[3];

  private boolean mRegistered;
  private boolean mHasHeading;
  private double mSin;
  private double mCos;
  private float mHeadingDeg = Float.NaN;
  private float mLastEmittedDeg = Float.NaN;
  private long mLastEmitMs;
  private int mLastRotation = -1;

  public MotoCompassSensor(@NonNull Context context, @NonNull Listener listener)
  {
    mAppContext = context.getApplicationContext();
    mSensorManager = mAppContext.getSystemService(SensorManager.class);
    mDisplayManager = mAppContext.getSystemService(DisplayManager.class);
    mListener = listener;
  }

  public void start()
  {
    if (mRegistered || mSensorManager == null)
      return;
    Sensor sensor = mSensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
    if (sensor == null)
      sensor = mSensorManager.getDefaultSensor(Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR);
    if (sensor == null)
      return;
    mRegistered = mSensorManager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI);
  }

  public void stop()
  {
    if (!mRegistered || mSensorManager == null)
      return;
    try
    {
      mSensorManager.unregisterListener(this);
    }
    catch (Exception ignored)
    {
    }
    mRegistered = false;
  }

  public boolean hasHeading()
  {
    return mHasHeading && !Float.isNaN(mHeadingDeg);
  }

  public float getHeadingDeg()
  {
    return Float.isNaN(mHeadingDeg) ? 0f : mHeadingDeg;
  }

  @Override
  public void onSensorChanged(@NonNull SensorEvent event)
  {
    if (event.sensor.getType() != Sensor.TYPE_ROTATION_VECTOR
        && event.sensor.getType() != Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR)
      return;
    try
    {
      SensorManager.getRotationMatrixFromVector(mRotationMatrix, event.values);
    }
    catch (IllegalArgumentException e)
    {
      if (event.values.length >= 3)
      {
        float[] trimmed = new float[]{event.values[0], event.values[1], event.values[2]};
        SensorManager.getRotationMatrixFromVector(mRotationMatrix, trimmed);
      }
      else
      {
        return;
      }
    }
    SensorManager.getOrientation(mRotationMatrix, mOrientation);
    double rawRad = mOrientation[0];
    int rotation = getDisplayRotation();
    if (mLastRotation != -1 && rotation != mLastRotation)
      mHasHeading = false;
    mLastRotation = rotation;
    double correctedRad = correctCompassAngle(rotation, rawRad);

    double s = Math.sin(correctedRad);
    double c = Math.cos(correctedRad);
    if (!mHasHeading)
    {
      mSin = s;
      mCos = c;
      mHasHeading = true;
    }
    else
    {
      mSin += ALPHA * (s - mSin);
      mCos += ALPHA * (c - mCos);
    }
    double deg = Math.toDegrees(Math.atan2(mSin, mCos));
    if (deg < 0.0)
      deg += 360.0;
    mHeadingDeg = (float) deg;

    long now = SystemClock.elapsedRealtime();
    if (Float.isNaN(mLastEmittedDeg)
        || (now - mLastEmitMs >= MIN_EMIT_INTERVAL_MS && angularDiff(mHeadingDeg, mLastEmittedDeg) >= MIN_EMIT_DELTA_DEG))
    {
      mLastEmittedDeg = mHeadingDeg;
      mLastEmitMs = now;
      mListener.onHeadingChanged(mHeadingDeg);
    }
  }

  @Override
  public void onAccuracyChanged(Sensor sensor, int accuracy) {}

  private int getDisplayRotation()
  {
    if (mDisplayManager != null)
    {
      Display d = mDisplayManager.getDisplay(Display.DEFAULT_DISPLAY);
      if (d != null)
        return d.getRotation();
    }
    return Surface.ROTATION_0;
  }

  /// Exact display orientation compensation matching LocationUtils.correctCompassAngle in moto-nav.
  public static double correctCompassAngle(int displayOrientation, double angleRad)
  {
    double correction = 0.0;
    switch (displayOrientation)
    {
      case Surface.ROTATION_0:
        break;
      case Surface.ROTATION_90:
        correction = Math.PI / 2.0;
        break;
      case Surface.ROTATION_180:
        correction = Math.PI;
        break;
      case Surface.ROTATION_270:
        correction = 3.0 * Math.PI / 2.0;
        break;
      default:
        break;
    }
    double twoPi = 2.0 * Math.PI;
    double res = (angleRad + correction) % twoPi;
    if (res < 0.0)
      res += twoPi;
    return res;
  }

  private static float angularDiff(float a, float b)
  {
    float d = Math.abs(a - b) % 360f;
    return d > 180f ? 360f - d : d;
  }
}
