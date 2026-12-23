package id.moto.nav.engine.navigation;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import id.moto.nav.engine.routing.ValhallaOfflineRouter.LatLon;
import id.moto.nav.engine.util.GeoMath;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/// Plays a GPX/route polyline back as GPS fixes (1 simulated second per tick, compressed by tickMs) with an
/// optional lateral off-route injection, to exercise the whole navigation stack without moving.
public final class GpxRouteSimulator
{
  public interface Sink
  {
    void onFix(double lat, double lon, double speedMps, double courseDeg, double accuracyM, long timeMs);

    void onFinished();
  }

  private final double[][] mPts;
  private final double[] mCum;
  private final double mSpeedMps;
  private final double mOffsetM;
  private final double mOffsetFromFrac;
  private final double mOffsetToFrac;
  private final ScheduledExecutorService mExec = Executors.newSingleThreadScheduledExecutor(r -> new Thread(r, "gpx-sim"));
  @Nullable private ScheduledFuture<?> mTask;
  private double mDist;
  private double mCurSpeed = 3.0;
  private long mTickMs = 1000;
  private long mSimTimeMs = System.currentTimeMillis();

  /// @param offsetM        lateral injection (> 45 m to trip the 35 m policy); 0 disables
  /// @param offsetFromFrac route fraction where the injection starts (0..1)
  /// @param offsetToFrac   route fraction where the rider returns to the track
  public GpxRouteSimulator(@NonNull List<LatLon> track, double speedMps, double offsetM, double offsetFromFrac,
                           double offsetToFrac)
  {
    mPts = new double[track.size()][];
    mCum = new double[track.size()];
    for (int i = 0; i < track.size(); i++)
    {
      mPts[i] = new double[]{track.get(i).lat, track.get(i).lon};
      if (i > 0)
        mCum[i] = mCum[i - 1] + GeoMath.haversineMeters(mPts[i - 1][0], mPts[i - 1][1], mPts[i][0], mPts[i][1]);
    }
    mSpeedMps = speedMps;
    mOffsetM = offsetM;
    mOffsetFromFrac = offsetFromFrac;
    mOffsetToFrac = offsetToFrac;
  }

  public double totalMeters()
  {
    return mCum.length == 0 ? 0 : mCum[mCum.length - 1];
  }

  /// @param tickMs real-time pacing; each tick covers tickMs of simulated time (1x), so 1000 = 1 Hz GPS.
  public void start(@NonNull Sink sink, long tickMs)
  {
    mTickMs = tickMs;
    mTask = mExec.scheduleAtFixedRate(() -> {
      try
      {
        tick(sink);
      }
      catch (Exception e)
      {
        android.util.Log.e("GpxRouteSimulator", "tick failed", e);
        stop();
      }
    }, 0, tickMs, TimeUnit.MILLISECONDS);
  }

  private void tick(Sink sink)
  {
    double total = totalMeters();
    if (mDist >= total)
    {
      // Hold on the last point for a few ticks so the arrival condition can settle, then finish.
      double[] last = mPts[mPts.length - 1];
      mSimTimeMs += mTickMs;
      sink.onFix(last[0], last[1], 0, -1, 5, mSimTimeMs);
      mDist += 1;
      if (mDist > total + 4)
      {
        stop();
        sink.onFinished();
      }
      return;
    }
    // Realistic kinematics: gentle acceleration from rest, slow down for the final approach.
    double dt = mTickMs / 1000.0;
    double target = (total - mDist) < 60 ? 3.0 : mSpeedMps;
    mCurSpeed += Math.max(-4.0 * dt, Math.min(2.0 * dt, target - mCurSpeed));
    mDist = Math.min(total, mDist + mCurSpeed * dt);
    mSimTimeMs += mTickMs;
    double[] p = pointAt(mDist);
    double[] ahead = pointAt(Math.min(total, mDist + 5));
    double course = GeoMath.bearingDeg(p[0], p[1], ahead[0], ahead[1]);
    double lat = p[0];
    double lon = p[1];
    double frac = total <= 0 ? 0 : mDist / total;
    if (mOffsetM > 0 && frac >= mOffsetFromFrac && frac < mOffsetToFrac)
    {
      double side = Math.toRadians(course + 90.0);
      lat += Math.cos(side) * mOffsetM / 111320.0;
      lon += Math.sin(side) * mOffsetM / (111320.0 * Math.cos(Math.toRadians(lat)));
    }
    sink.onFix(lat, lon, mCurSpeed, course, 5, mSimTimeMs);
  }

  private double[] pointAt(double d)
  {
    int i = 1;
    while (i < mCum.length - 1 && mCum[i] < d)
      i++;
    double seg = mCum[i] - mCum[i - 1];
    double t = seg <= 0 ? 0 : (d - mCum[i - 1]) / seg;
    return new double[]{mPts[i - 1][0] + (mPts[i][0] - mPts[i - 1][0]) * t,
                        mPts[i - 1][1] + (mPts[i][1] - mPts[i - 1][1]) * t};
  }

  public void stop()
  {
    if (mTask != null)
      mTask.cancel(false);
    mExec.shutdown();
  }
}
