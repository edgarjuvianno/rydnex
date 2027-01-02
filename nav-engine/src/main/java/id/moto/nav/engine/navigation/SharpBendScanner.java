package id.moto.nav.engine.navigation;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import id.moto.nav.engine.util.GeoMath;
import java.util.List;
import java.util.Locale;

/// Scans the route polyline ahead of the rider for true fold-back hairpin bends (>= 115 deg within 85 m,
/// excluding real junctions) and emits a "Hairpin turn ahead" warning with anti-spam cooldowns.
public final class SharpBendScanner
{
  private static final double HAIRPIN_THRESHOLD_DEG = 115.0;
  private static final double WINDOW_M = 85.0;        // the hairpin must fold back within this arc window
  private static final double MIN_SEGMENT_M = 6.0;    // ignore GPS-polyline micro-segments
  private static final double MIN_ARC_M = 18.0;       // minimum arc length for fold-back verification
  private static final double LEG_SAMPLE_CAP_M = 25.0;
  private static final double JUNCTION_EXCLUSION_M = 40.0;
  private static final long COOLDOWN_MS = 15_000L;
  private static final double REARM_M = 220.0;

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
      this.text = String.format(Locale.US, "Hairpin turn ahead to the %s in %d meters",
                                right ? "right" : "left",
                                Math.max(10, (int) (Math.round(distanceM / 10.0) * 10)));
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
    return Math.max(130.0, Math.min(280.0, speedMps * 11.0));
  }

  /// @param nowMs monotonic-ish millis; the warning is suppressed during the cooldown.
  @Nullable
  public Warning scan(double lat, double lon, double speedMps, long nowMs)
  {
    if (mGeometry.length < 3)
      return null;
    int here = nearestIndex(lat, lon);
    mSearchFrom = Math.max(0, here - 2);
    double entryMaxM = lookaheadMeters(speedMps);
    double scanEndM = mCumulative[here] + entryMaxM + WINDOW_M;

    // Walk forward collapsing tiny segments into >= MIN_SEGMENT_M legs and tracking cumulative heading fold-back.
    int i = here;
    int prevLegStart = here;
    double prevBearing = Double.NaN;
    double accum = 0;
    double accumStartM = 0;
    int accumStartIdx = -1;
    int accumEntryIdx = -1;
    while (i < mGeometry.length - 1 && mCumulative[i] <= scanEndM)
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
          accumEntryIdx = -1;
        }
        if (accumStartIdx < 0 && Math.abs(d) > 6.0)
        {
          accumStartIdx = i;
          accumEntryIdx = prevLegStart;
          accumStartM = mCumulative[i];
          accum = 0;
        }
        if (accumStartIdx >= 0)
        {
          if (accum != 0 && Math.signum(d) != Math.signum(accum) && Math.abs(d) > 12.0)
          {
            // S-bend reversal: restart accumulation on the new bend direction.
            accumStartIdx = i;
            accumEntryIdx = prevLegStart;
            accumStartM = mCumulative[i];
            accum = d;
          }
          else
          {
            accum += d;
          }

          if (Math.abs(accum) >= HAIRPIN_THRESHOLD_DEG)
          {
            if (isFoldBackHairpin(accumEntryIdx, accumStartIdx, i, j)
                && !nearManeuverRange(accumStartIdx, i))
            {
              double distToBend = Math.max(0, mCumulative[accumStartIdx] - mCumulative[here]);
              if (distToBend >= 35.0 && distToBend <= entryMaxM
                  && accumStartIdx != mLastWarnedBend
                  && (mLastWarnMs == 0 || nowMs - mLastWarnMs >= COOLDOWN_MS)
                  && (mLastWarnedBend < 0
                      || Math.abs(mCumulative[accumStartIdx] - mCumulative[mLastWarnedBend]) > REARM_M))
              {
                mLastWarnedBend = accumStartIdx;
                mLastWarnMs = nowMs;
                return new Warning(accum > 0, distToBend, Math.abs(accum));
              }
            }
            accum = 0;
            accumStartIdx = -1;
            accumEntryIdx = -1;
          }
        }
      }
      prevBearing = b;
      prevLegStart = i;
      i = j;
    }
    return null;
  }

  private boolean isFoldBackHairpin(int entryIdx, int startIdx, int lastApexIdx, int exitIdx)
  {
    int inIdx = Math.max(0, entryIdx);
    double entryLegM = Math.max(0.0, mCumulative[startIdx] - mCumulative[inIdx]);
    double entryUseM = Math.min(LEG_SAMPLE_CAP_M, entryLegM);
    double[] pIn = entryLegM > 1e-3
        ? lerpPoint(mGeometry[startIdx], mGeometry[inIdx], entryUseM / entryLegM)
        : mGeometry[startIdx];

    double exitLegM = Math.max(0.0, mCumulative[exitIdx] - mCumulative[lastApexIdx]);
    double exitUseM = Math.min(LEG_SAMPLE_CAP_M, exitLegM);
    double[] pOut = exitLegM > 1e-3
        ? lerpPoint(mGeometry[lastApexIdx], mGeometry[exitIdx], exitUseM / exitLegM)
        : mGeometry[exitIdx];

    double bodyArcM = Math.max(0.0, mCumulative[lastApexIdx] - mCumulative[startIdx]);
    double arcM = entryUseM + bodyArcM + exitUseM;
    if (arcM < MIN_ARC_M)
      return false;
    double chordM = GeoMath.haversineMeters(pIn[0], pIn[1], pOut[0], pOut[1]);
    return chordM <= Math.max(55.0, arcM * 0.85);
  }

  @NonNull
  private static double[] lerpPoint(@NonNull double[] from, @NonNull double[] to, double t)
  {
    double c = Math.max(0.0, Math.min(1.0, t));
    return new double[]{
        from[0] + (to[0] - from[0]) * c,
        from[1] + (to[1] - from[1]) * c
    };
  }

  private boolean nearManeuverRange(int startIdx, int endIdx)
  {
    int lo = Math.max(0, startIdx);
    int hi = Math.min(mGeometry.length - 1, Math.max(startIdx, endIdx));
    for (int k = lo; k <= hi; k++)
      if (nearManeuver(mGeometry[k]))
        return true;
    return false;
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
