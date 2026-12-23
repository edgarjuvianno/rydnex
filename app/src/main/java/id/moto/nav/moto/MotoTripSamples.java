package id.moto.nav.moto;

import androidx.annotation.NonNull;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

// One sample per second of a ride behind the trip charts: GPS speed and altitude, and the turning (yaw) rate.
// Kept free of Android types so the encoding and the maths can be unit tested.
final class MotoTripSamples
{
  // 1 stored the gravity tilt, which a leaning bike in a steady turn hardly changes; 2 stores the yaw rate instead.
  private static final int VERSION = 2;
  private static final int YAW_SCALE = 1000;
  private static final short MISSING = Short.MIN_VALUE;
  private static final float G = 9.81f;
  private static final float LEAN_MIN_KMH = 10f;
  private static final float LEAN_MAX_DEG = 60f;

  private MotoTripSamples() {}

  // Raw per-second values; NaN where nothing was measured in that second.
  static final class Raw
  {
    final float[] speedKmh;
    final float[] altitudeM;
    // Turning rate about the vertical in rad/s, positive when turning left.
    final float[] yawRate;

    Raw(@NonNull float[] speedKmh, @NonNull float[] altitudeM, @NonNull float[] yawRate)
    {
      this.speedKmh = speedKmh;
      this.altitudeM = altitudeM;
      this.yawRate = yawRate;
    }

    int size()
    {
      return speedKmh.length;
    }
  }

  // What the charts show.
  static final class Series
  {
    final float[] speedKmh;
    final float[] altitudeM;
    // Positive leans left, negative right; NaN when the phone was not upright enough to tell.
    final float[] leanDeg;
    // Along the road in m/s², positive when speeding up, negative when braking.
    final float[] accel;

    Series(float[] speedKmh, float[] altitudeM, float[] leanDeg, float[] accel)
    {
      this.speedKmh = speedKmh;
      this.altitudeM = altitudeM;
      this.leanDeg = leanDeg;
      this.accel = accel;
    }
  }

  static final class Recorder
  {
    private final long mStart;
    private float[] mSpeed = new float[0];
    private float[] mAltitude = new float[0];
    private float[] mYaw = new float[0];
    private int mSize;
    private int mYawSecond = -1;
    private double mYawSum;
    private int mYawCount;

    Recorder(long start)
    {
      mStart = start;
    }

    // Continues a ride whose samples were saved before the process was restarted.
    Recorder(long start, @NonNull Raw saved)
    {
      this(start);
      int n = saved.size();
      grow(n);
      System.arraycopy(saved.speedKmh, 0, mSpeed, 0, n);
      System.arraycopy(saved.altitudeM, 0, mAltitude, 0, n);
      System.arraycopy(saved.yawRate, 0, mYaw, 0, n);
    }

    long start()
    {
      return mStart;
    }

    void onFix(long timeMs, float speedMps, float altitudeM)
    {
      int i = second(timeMs);
      if (i < 0)
        return;
      grow(i + 1);
      mSpeed[i] = speedMps * 3.6f;
      mAltitude[i] = altitudeM;
    }

    // The gyroscope's rate about the vertical, positive when turning left; averaged per second.
    void onYawRate(long timeMs, float radPerSec)
    {
      int i = second(timeMs);
      if (i < 0)
        return;
      if (i != mYawSecond)
        flushYaw();
      mYawSecond = i;
      mYawSum += radPerSec;
      mYawCount++;
    }

    @NonNull
    Raw raw()
    {
      flushYaw();
      return new Raw(Arrays.copyOf(mSpeed, mSize), Arrays.copyOf(mAltitude, mSize), Arrays.copyOf(mYaw, mSize));
    }

    private void flushYaw()
    {
      if (mYawSecond >= 0 && mYawCount > 0)
      {
        grow(mYawSecond + 1);
        mYaw[mYawSecond] = (float) (mYawSum / mYawCount);
      }
      mYawSum = 0;
      mYawCount = 0;
    }

    private int second(long timeMs)
    {
      return (int) ((timeMs - mStart) / 1000L);
    }

    private void grow(int size)
    {
      if (size <= mSize)
        return;
      if (size > mSpeed.length)
      {
        int capacity = Math.max(size, mSpeed.length * 2 + 60);
        mSpeed = grown(mSpeed, capacity);
        mAltitude = grown(mAltitude, capacity);
        mYaw = grown(mYaw, capacity);
      }
      mSize = size;
    }

    @NonNull
    private static float[] grown(@NonNull float[] values, int capacity)
    {
      float[] out = Arrays.copyOf(values, capacity);
      Arrays.fill(out, values.length, capacity, Float.NaN);
      return out;
    }
  }

  @NonNull
  static Series analyze(@NonNull Raw raw)
  {
    int n = raw.size();
    float[] lean = new float[n];
    float[] slope = new float[n];
    for (int i = 0; i < n; i++)
    {
      // In a steady turn the lean balances the turn: tan(lean) = speed × yaw rate / g. Gravity alone can't show
      // it, since the bike leans into the very force that would tilt it. Only while riding, and never over 60°.
      float l = (float) Math.toDegrees(Math.atan(raw.speedKmh[i] / 3.6f * raw.yawRate[i] / G));
      lean[i] = !(raw.speedKmh[i] >= LEAN_MIN_KMH) || !(Math.abs(l) <= LEAN_MAX_DEG) ? Float.NaN : l;
      // Central difference over two seconds smooths the GPS speed jitter.
      boolean edge = i == 0 || i == n - 1;
      slope[i] = edge ? Float.NaN : (raw.speedKmh[i + 1] - raw.speedKmh[i - 1]) / 3.6f / 2f;
    }
    // Averaged over three seconds, so engine vibration and GPS noise don't show as spikes.
    float[] accel = new float[n];
    for (int i = 0; i < n; i++)
    {
      accel[i] = Float.NaN;
      if (Float.isNaN(slope[i]))
        continue;
      float sum = 0;
      int count = 0;
      for (int j = Math.max(0, i - 1); j <= Math.min(n - 1, i + 1); j++)
        if (!Float.isNaN(slope[j]))
        {
          sum += slope[j];
          count++;
        }
      accel[i] = sum / count;
    }
    return new Series(raw.speedKmh, raw.altitudeM, lean, accel);
  }

  @NonNull
  static byte[] encode(@NonNull Raw raw) throws IOException
  {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(bytes)))
    {
      out.writeByte(VERSION);
      out.writeInt(raw.size());
      write(out, raw.speedKmh, 10);
      write(out, raw.altitudeM, 1);
      write(out, raw.yawRate, YAW_SCALE);
    }
    return bytes.toByteArray();
  }

  @NonNull
  static Raw decode(@NonNull byte[] data) throws IOException
  {
    try (DataInputStream in = new DataInputStream(new GZIPInputStream(new ByteArrayInputStream(data))))
    {
      int version = in.readUnsignedByte();
      if (version != 1 && version != VERSION)
        throw new IOException("Unknown trip samples version " + version);
      int n = in.readInt();
      float[] speed = read(in, n, 10);
      float[] altitude = read(in, n, 1);
      float[] yaw = read(in, n, version == 1 ? 10 : YAW_SCALE);
      // Version 1 kept a tilt that doesn't show lean; those trips have no lean.
      if (version == 1)
        Arrays.fill(yaw, Float.NaN);
      return new Raw(speed, altitude, yaw);
    }
  }

  private static void write(@NonNull DataOutputStream out, @NonNull float[] values, int scale) throws IOException
  {
    for (float v : values)
    {
      if (Float.isNaN(v))
        out.writeShort(MISSING);
      else
        out.writeShort((int) Math.max(MISSING + 1, Math.min(Short.MAX_VALUE, Math.round(v * scale))));
    }
  }

  @NonNull
  private static float[] read(@NonNull DataInputStream in, int n, int scale) throws IOException
  {
    float[] values = new float[n];
    for (int i = 0; i < n; i++)
    {
      short s = in.readShort();
      values[i] = s == MISSING ? Float.NaN : (float) s / scale;
    }
    return values;
  }

  // Total metres gone up, ignoring wiggles under 3 m so GPS altitude noise doesn't add up.
  static float climb(@NonNull float[] altitude)
  {
    float total = 0;
    float ref = Float.NaN;
    for (float a : altitude)
    {
      if (Float.isNaN(a))
        continue;
      if (Float.isNaN(ref) || a < ref)
        ref = a;
      else if (a - ref >= 3)
      {
        total += a - ref;
        ref = a;
      }
    }
    return total;
  }
}
