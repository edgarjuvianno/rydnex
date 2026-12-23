package id.moto.nav.engine.util;

/// Sunrise/sunset from NOAA solar equations (pure Java, no native code).
/// Replaces Organic Maps Framework.nativeIsDayTime().
public final class SolarCalculator
{
  private SolarCalculator() {}

  public static boolean isDayTime(double latDeg, double lonDeg, long utcSec)
  {
    double[] sun = sunriseSunsetUtcMinutes(latDeg, lonDeg, utcSec);
    long minuteOfDay = Math.floorMod(utcSec / 60L, 1440L);
    if (Double.isNaN(sun[0]) || Double.isNaN(sun[1]))
      return true; // polar day/night fallback: assume day
    if (sun[0] <= sun[1])
      return minuteOfDay >= sun[0] && minuteOfDay <= sun[1];
    // East longitudes: sunrise (UTC evening) > sunset (UTC midday) - day wraps UTC midnight.
    return minuteOfDay >= sun[0] || minuteOfDay <= sun[1];
  }

  /// Returns {sunriseUtcMinutes, sunsetUtcMinutes} for the UTC date of utcSec, or NaNs in polar day/night.
  public static double[] sunriseSunsetUtcMinutes(double latDeg, double lonDeg, long utcSec)
  {
    java.time.LocalDate date = java.time.Instant.ofEpochSecond(utcSec).atZone(java.time.ZoneOffset.UTC).toLocalDate();
    double jd = julianDayNumber(date) + 0.5;
    double t = (jd - 2451545.0) / 36525.0;
    double geomMeanLong = norm360(280.46646 + t * (36000.76983 + 0.0003032 * t));
    double eccent = 0.016708634 - t * (0.000042037 + 0.0000001267 * t);
    double sunTrueLong = geomMeanLong + 1.914602 - t * (0.004817 + 0.000014 * t);
    sunTrueLong -= Math.sin(Math.toRadians(geomMeanLong)) * (0.019993 - 0.000101 * t);
    sunTrueLong -= Math.sin(Math.toRadians(2 * sunTrueLong)) * 0.000289;
    double omega = 125.04 - 1934.136 * t;
    double lambda = sunTrueLong - 0.00569 - 0.00478 * Math.sin(Math.toRadians(omega));
    double decl = Math.toDegrees(Math.asin(Math.sin(Math.toRadians(23.4397 - 0.0000004 * t))
                                           * Math.sin(Math.toRadians(lambda))));
    double varY = Math.tan(Math.toRadians(decl / 2));
    varY *= varY;
    double eqTimeMin = 4 * Math.toDegrees(varY * Math.cos(Math.toRadians(omega))
                                          - 0.0053 * Math.sin(Math.toRadians(omega))
                                          - 0.0069 * Math.sin(Math.toRadians(2 * lambda)));
    double cosHa = (Math.cos(Math.toRadians(90.833))
                    - Math.sin(Math.toRadians(latDeg)) * Math.sin(Math.toRadians(decl)))
                   / (Math.cos(Math.toRadians(latDeg)) * Math.cos(Math.toRadians(decl)));
    if (cosHa > 1 || cosHa < -1)
      return new double[]{Double.NaN, Double.NaN};
    double haDeg = Math.toDegrees(Math.acos(cosHa));
    double sunriseMin = 720 - 4 * (lonDeg + haDeg) - eqTimeMin;
    double sunsetMin = 720 - 4 * (lonDeg - haDeg) - eqTimeMin;
    return new double[]{norm1440(sunriseMin), norm1440(sunsetMin)};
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
