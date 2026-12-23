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

/// The full GPS track of a ride, behind the Rides on RYDNEX LINK. Unlike the thumbnail line kept in the trip list,
/// it has a point every few seconds. Kept free of Android types so the encoding can be unit tested.
final class MotoTripTrack
{
  private static final int VERSION = 1;
  static final double MIN_STEP_M = 5;
  static final int MIN_STEP_SEC = 2;
  /// Altitude is stored in decimetres; this marks a fix without one.
  static final int NO_ALTITUDE = Integer.MIN_VALUE;

  final double[] lat;
  final double[] lon;
  final int[] sec;
  /// Metres, NaN where the fix had no altitude.
  final float[] altitude;

  MotoTripTrack(@NonNull double[] lat, @NonNull double[] lon, @NonNull int[] sec, @NonNull float[] altitude)
  {
    this.lat = lat;
    this.lon = lon;
    this.sec = sec;
    this.altitude = altitude;
  }

  int size()
  {
    return lat.length;
  }

  static final class Recorder
  {
    private final long mStart;
    private double[] mLat = new double[256];
    private double[] mLon = new double[256];
    private int[] mSec = new int[256];
    private float[] mAlt = new float[256];
    private int mSize;

    Recorder(long start)
    {
      mStart = start;
    }

    Recorder(long start, @NonNull MotoTripTrack saved)
    {
      this(start);
      for (int i = 0; i < saved.size(); i++)
        add(saved.lat[i], saved.lon[i], saved.sec[i], saved.altitude[i]);
    }

    long start()
    {
      return mStart;
    }

    int size()
    {
      return mSize;
    }

    /// Keeps the fix when it is far enough, in time and in distance, from the last kept one.
    void onFix(long nowMs, double lat, double lon, float altitude, float metersFromLast)
    {
      int s = (int) ((nowMs - mStart) / 1000);
      if (mSize > 0 && (s - mSec[mSize - 1] < MIN_STEP_SEC || metersFromLast < MIN_STEP_M))
        return;
      add(lat, lon, s, altitude);
    }

    double lastLat()
    {
      return mLat[mSize - 1];
    }

    double lastLon()
    {
      return mLon[mSize - 1];
    }

    private void add(double lat, double lon, int sec, float altitude)
    {
      if (mSize == mLat.length)
      {
        int n = mSize * 2;
        mLat = Arrays.copyOf(mLat, n);
        mLon = Arrays.copyOf(mLon, n);
        mSec = Arrays.copyOf(mSec, n);
        mAlt = Arrays.copyOf(mAlt, n);
      }
      mLat[mSize] = lat;
      mLon[mSize] = lon;
      mSec[mSize] = sec;
      mAlt[mSize] = altitude;
      ++mSize;
    }

    @NonNull
    MotoTripTrack track()
    {
      return new MotoTripTrack(Arrays.copyOf(mLat, mSize), Arrays.copyOf(mLon, mSize), Arrays.copyOf(mSec, mSize),
                               Arrays.copyOf(mAlt, mSize));
    }
  }

  @NonNull
  static byte[] encode(@NonNull MotoTripTrack t) throws IOException
  {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(bytes)))
    {
      out.writeByte(VERSION);
      out.writeInt(t.size());
      long pLat = 0;
      long pLon = 0;
      int pSec = 0;
      long pAlt = 0;
      for (int i = 0; i < t.size(); i++)
      {
        long la = Math.round(t.lat[i] * 1e6);
        long lo = Math.round(t.lon[i] * 1e6);
        long alt = Float.isNaN(t.altitude[i]) ? NO_ALTITUDE : Math.round(t.altitude[i] * 10);
        out.writeInt((int) (la - pLat));
        out.writeInt((int) (lo - pLon));
        out.writeInt(t.sec[i] - pSec);
        out.writeLong(alt == NO_ALTITUDE ? NO_ALTITUDE : alt);
        pLat = la;
        pLon = lo;
        pSec = t.sec[i];
        pAlt = alt;
      }
    }
    return bytes.toByteArray();
  }

  @NonNull
  static MotoTripTrack decode(@NonNull byte[] data) throws IOException
  {
    try (DataInputStream in = new DataInputStream(new GZIPInputStream(new ByteArrayInputStream(data))))
    {
      int version = in.readByte();
      if (version != VERSION)
        throw new IOException("unknown track version " + version);
      int n = in.readInt();
      double[] lat = new double[n];
      double[] lon = new double[n];
      int[] sec = new int[n];
      float[] alt = new float[n];
      long la = 0;
      long lo = 0;
      int s = 0;
      for (int i = 0; i < n; i++)
      {
        la += in.readInt();
        lo += in.readInt();
        s += in.readInt();
        long a = in.readLong();
        lat[i] = la / 1e6;
        lon[i] = lo / 1e6;
        sec[i] = s;
        alt[i] = a == NO_ALTITUDE ? Float.NaN : a / 10f;
      }
      return new MotoTripTrack(lat, lon, sec, alt);
    }
  }
}
