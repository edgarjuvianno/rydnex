package id.moto.nav.engine.util;

/// Sunrise/sunset from NOAA solar equations (pure Java, no native code).
/// Replaces Organic Maps Framework.nativeIsDayTime().
public final class SolarCalculator
{
  private SolarCalculator() {}

  public static boolean isDayTime(double latDeg, double lonDeg, long utcSec)
  {
    if (!Double.isFinite(latDeg) || !Double.isFinite(lonDeg))
      return true;
    double[] sun = computeSunriseSunset(latDeg, lonDeg, utcSec);
    long minuteOfDaySec = Math.floorMod(utcSec, 86_400L);
    // Seconds-based minute of day: the old whole-minute truncation could flip up to 59 s late.
    double minuteOfDay = minuteOfDaySec / 60.0;
    if (Double.isNaN(sun[0]) || Double.isNaN(sun[1]))
    {
      // Polar day/night (also the exact-pole guard): cos(hour angle) out of range decides it.
      if (Math.abs(Math.cos(Math.toRadians(latDeg))) < 1e-9 && !Double.isNaN(sun[3]))
        return latDeg >= 0 ? sun[3] >= 0 : sun[3] <= 0;
      if (sun[2] > 1)
        return false;
      if (sun[2] < -1)
        return true;
      return true; // unreachable fallback: assume day
    }
    if (sun[0] <= sun[1])
      return minuteOfDay >= sun[0] && minuteOfDay <= sun[1];
    // East longitudes: sunrise (UTC evening) > sunset (UTC midday) - day wraps UTC midnight.
    return minuteOfDay >= sun[0] || minuteOfDay <= sun[1];
  }

  /// Next sunrise/sunset instant strictly after utcSec, or -1 when none can be computed
  /// (polar day/night, invalid input). Callers may schedule a wake-up at this second.
  public static long nextTransitionUtcSec(double latDeg, double lonDeg, long utcSec)
  {
    if (!Double.isFinite(latDeg) || !Double.isFinite(lonDeg))
      return -1;
    long dayStart = Math.floorDiv(utcSec, 86_400L) * 86_400L;
    long best = -1;
    for (long offset = -1; offset <= 2; offset++)
    {
      long base = dayStart + offset * 86_400L;
      double[] sun = sunriseSunsetUtcMinutes(latDeg, lonDeg, base);
      if (Double.isNaN(sun[0]) || Double.isNaN(sun[1]))
        continue;
      long[] candidates = {base + Math.round(sun[0] * 60.0), base + Math.round(sun[1] * 60.0)};
      for (long candidate : candidates)
        if (candidate > utcSec && (best < 0 || candidate < best))
          best = candidate;
    }
    return best;
  }

  /// Returns {sunriseUtcMinutes, sunsetUtcMinutes} for the UTC date of utcSec, or NaNs in polar day/night.
  public static double[] sunriseSunsetUtcMinutes(double latDeg, double lonDeg, long utcSec)
  {
    double[] sun = computeSunriseSunset(latDeg, lonDeg, utcSec);
    return new double[] {sun[0], sun[1]};
  }

  /// {sunrise, sunset, cosHourAngle, declinationDeg}; NaNs for the times in polar day/night.
  private static double[] computeSunriseSunset(double latDeg, double lonDeg, long utcSec)
  {
    java.time.LocalDate date = java.time.Instant.ofEpochSecond(utcSec).atZone(java.time.ZoneOffset.UTC).toLocalDate();
    double jd = julianDayNumber(date) + 0.5;
    double t = (jd - 2451545.0) / 36525.0;
    double geomMeanLong = norm360(280.46646 + t * (36000.76983 + 0.0003032 * t));
    double geomMeanAnom = 357.52911 + t * (35999.05029 - 0.0001537 * t);
    double eccent = 0.016708634 - t * (0.000042037 + 0.0000001267 * t);
    double L0 = Math.toRadians(geomMeanLong);
    double M = Math.toRadians(geomMeanAnom);
    double sunEqOfCtr = Math.sin(M) * (1.914602 - t * (0.004817 + 0.000014 * t))
                      + Math.sin(2.0 * M) * (0.019993 - 0.000101 * t)
                      + Math.sin(3.0 * M) * 0.000289;
    double sunTrueLong = geomMeanLong + sunEqOfCtr;
    double omega = 125.04 - 1934.136 * t;
    double lambda = sunTrueLong - 0.00569 - 0.00478 * Math.sin(Math.toRadians(omega));
    double obliq = 23.4397 - 0.0000004 * t;
    double obliqCorr = obliq + 0.00256 * Math.cos(Math.toRadians(omega));
    double decl = Math.toDegrees(Math.asin(Math.sin(Math.toRadians(obliqCorr))
                                           * Math.sin(Math.toRadians(lambda))));
    double varY = Math.pow(Math.tan(Math.toRadians(obliq / 2.0)), 2);
    double eqTimeMin = 4.0 * Math.toDegrees(
        varY * Math.sin(2.0 * L0)
        - 2.0 * eccent * Math.sin(M)
        + 4.0 * eccent * varY * Math.sin(M) * Math.cos(2.0 * L0)
        - 0.5 * varY * varY * Math.sin(4.0 * L0)
        - 1.25 * eccent * eccent * Math.sin(2.0 * M));
    double cosLat = Math.cos(Math.toRadians(latDeg));
    double cosDecl = Math.cos(Math.toRadians(decl));
    double denom = cosLat * cosDecl;
    if (Math.abs(denom) < 1e-12)
      return new double[] {Double.NaN, Double.NaN, Double.NaN, decl};
    double cosHa = (Math.cos(Math.toRadians(90.833))
                    - Math.sin(Math.toRadians(latDeg)) * Math.sin(Math.toRadians(decl)))
                   / denom;
    if (cosHa > 1 || cosHa < -1)
      return new double[] {Double.NaN, Double.NaN, cosHa, decl};
    double haDeg = Math.toDegrees(Math.acos(cosHa));
    double sunriseMin = 720 - 4 * (lonDeg + haDeg) - eqTimeMin;
    double sunsetMin = 720 - 4 * (lonDeg - haDeg) - eqTimeMin;
    return new double[] {norm1440(sunriseMin), norm1440(sunsetMin), cosHa, decl};
  }

  private static double julianDayNumber(java.time.LocalDate date)
  {
    int y = date.getYear();
    int m = date.getMonthValue();
    int d = date.getDayOfMonth();
    if (m <= 2)
    {
      y--;
      m += 12;
    }
    int a = Math.floorDiv(y, 100);
    int b = 2 - a + Math.floorDiv(a, 4);
    return Math.floor(365.25 * (y + 4716)) + Math.floor(30.6001 * (m + 1)) + d + b - 1524.5;
  }

  private static double norm360(double v)
  {
    return ((v % 360) + 360) % 360;
  }

  private static double norm1440(double v)
  {
    return ((v % 1440) + 1440) % 1440;
  }
}
