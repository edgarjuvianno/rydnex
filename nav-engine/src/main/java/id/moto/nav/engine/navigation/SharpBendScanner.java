package id.moto.nav.engine.navigation;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import id.moto.nav.engine.util.GeoMath;
import java.util.List;
import java.util.Locale;

/// Scans the route polyline ahead of the rider for sharp non-junction bends and returns a
/// "Sharp turn ahead" warning (direction + distance) with anti-spam cooldowns.
public final class SharpBendScanner
{
  private static final double BEND_THRESHOLD_DEG = 55.0;
  private static final double WINDOW_M = 90.0;        // the curve must accumulate within this length
  private static final double MIN_SEGMENT_M = 6.0;    // ignore GPS-polyline micro-segments
  private static final double JUNCTION_EXCLUSION_M = 30.0;
  private static final long COOLDOWN_MS = 8000;
  private static final double REARM_M = 200.0;

  private final double[][] mGeometry;       // [lat, lon]
  private final double[] mCumulative;       // metres from route start
  private final double[][] mManeuvers;
  private int mSearchFrom;
  private int mLastWarnedBend = -1;
  private long mLastWarnMs;

  public static final class Warning
  {
    public final boolean right;
    public final double distanceM;
    public final double angleDeg;
    @NonNull public final String text;

    Warning(boolean right, double distanceM, double angleDeg)
    {
      this.right = right;
      this.distanceM = distanceM;
      this.angleDeg = angleDeg;
      this.text = String.format(Locale.US, "Sharp turn ahead to the %s in %d meters",
                                right ? "right" : "left", (int) (Math.round(distanceM / 10.0) * 10));
    }
  }

  public SharpBendScanner(@NonNull List<double[]> geometry, @NonNull List<double[]> maneuverPoints)
  {
    mGeometry = geometry.toArray(new double[0][]);
    mManeuvers = maneuverPoints.toArray(new double[0][]);
    mCumulative = new double[mGeometry.length];
    for (int i = 1; i < mGeometry.length; i++)
      mCumulative[i] = mCumulative[i - 1] + GeoMath.haversineMeters(mGeometry[i - 1][0], mGeometry[i - 1][1],
                                                                    mGeometry[i][0], mGeometry[i][1]);
  }

  public static double lookaheadMeters(double speedMps)
  {
    return Math.max(100.0, Math.min(320.0, speedMps * 10.0));
  }

  /// @param nowMs monotonic-ish millis; the warning is suppressed during the cooldown.
  @Nullable
  public Warning scan(double lat, double lon, double speedMps, long nowMs)
  {
    if (mGeometry.length < 3)
      return null;
    int here = nearestIndex(lat, lon);
    mSearchFrom = Math.max(0, here - 2);
    double lookahead = lookaheadMeters(speedMps);
    double endM = mCumulative[here] + lookahead;

    // Walk forward collapsing tiny segments into >= MIN_SEGMENT_M legs and tracking the heading change.
    int i = here;
    double prevBearing = Double.NaN;
    double accum = 0;
    double accumStartM = 0;
    int accumStartIdx = -1;
    int lastIdx = here;
    while (i < mGeometry.length - 1 && mCumulative[i] <= endM)
    {
      int j = i + 1;
      while (j < mGeometry.length - 1
             && GeoMath.haversineMeters(mGeometry[i][0], mGeometry[i][1], mGeometry[j][0], mGeometry[j][1]) < MIN_SEGMENT_M)
        j++;
      double b = GeoMath.bearingDeg(mGeometry[i][0], mGeometry[i][1], mGeometry[j][0], mGeometry[j][1]);
      if (!Double.isNaN(prevBearing))
      {
        double d = normalize(b - prevBearing);
        if (accumStartIdx >= 0 && mCumulative[i] - accumStartM > WINDOW_M)
        {
          accum = 0;
          accumStartIdx = -1;
        }
        if (accumStartIdx < 0 && Math.abs(d) > 4)
        {
          accumStartIdx = i;
          accumStartM = mCumulative[i];
          accum = 0;
        }
        if (accumStartIdx >= 0)
        {
          accum = Math.signum(d) == Math.signum(accum) || accum == 0 ? accum + d : d;
          if (Math.abs(accum) > BEND_THRESHOLD_DEG)
          {
            double distToBend = Math.max(0, mCumulative[accumStartIdx] - mCumulative[here]);
            if (!nearManeuver(mGeometry[accumStartIdx]) && accumStartIdx != mLastWarnedBend
                && nowMs - mLastWarnMs >= COOLDOWN_MS
                && (mLastWarnedBend < 0
                    || Math.abs(mCumulative[accumStartIdx] - mCumulative[mLastWarnedBend]) > REARM_M))
            {
              mLastWarnedBend = accumStartIdx;
              mLastWarnMs = nowMs;
              return new Warning(accum > 0, distToBend, Math.abs(accum));
            }
            accum = 0;
            accumStartIdx = -1;
          }
        }
      }
      prevBearing = b;
      lastIdx = j;
      i = j;
    }
    return null;
  }

  private boolean nearManeuver(double[] p)
  {
    for (double[] m : mManeuvers)
      if (GeoMath.haversineMeters(p[0], p[1], m[0], m[1]) < JUNCTION_EXCLUSION_M)
        return true;
    return false;
  }

  private int nearestIndex(double lat, double lon)
  {
    int best = mSearchFrom;
    double bestD = Double.MAX_VALUE;
    int limit = Math.min(mGeometry.length, mSearchFrom + 400);
    for (int i = mSearchFrom; i < limit; i++)
    {
      double d = GeoMath.haversineMeters(lat, lon, mGeometry[i][0], mGeometry[i][1]);
      if (d < bestD)
      {
        bestD = d;
        best = i;
      }
    }
    return best;
  }

  private static double normalize(double deg)
  {
    double d = deg % 360.0;
    if (d > 180)
      d -= 360;
    if (d < -180)
      d += 360;
    return d;
  }
}
