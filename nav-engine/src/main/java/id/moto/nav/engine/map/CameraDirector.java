package id.moto.nav.engine.map;

import androidx.annotation.NonNull;
import id.moto.nav.engine.navigation.NavSnapshot;
import org.maplibre.android.camera.CameraPosition;
import org.maplibre.android.geometry.LatLng;

/// Camera policy: while navigating tilt 45 deg, bearing follows the GPS course and zoom eases from
/// cruising 15.5 to 17.5 as the next maneuver nears; overview is flat (0 deg tilt, north up).
public final class CameraDirector
{
  public static final double TILT_NAV = 45.0;
  public static final double ZOOM_CRUISE = 15.5;
  public static final double ZOOM_TURN = 17.5;
  private static final double TURN_ZOOM_START_M = 450.0;
  private static final double TURN_ZOOM_FULL_M = 120.0;
  private static final double ZOOM_SMOOTHING = 0.35;

  private double mZoom = ZOOM_CRUISE;
  private double mBearing;
  private boolean mNavigating;

  public void setNavigating(boolean navigating)
  {
    mNavigating = navigating;
  }

  public boolean isNavigating()
  {
    return mNavigating;
  }

  /// Target zoom for a given distance to the next maneuver (m).
  public static double targetZoom(double distanceToManeuverM)
  {
    if (distanceToManeuverM <= TURN_ZOOM_FULL_M)
      return ZOOM_TURN;
    if (distanceToManeuverM >= TURN_ZOOM_START_M)
      return ZOOM_CRUISE;
    double t = (TURN_ZOOM_START_M - distanceToManeuverM) / (TURN_ZOOM_START_M - TURN_ZOOM_FULL_M);
    return ZOOM_CRUISE + t * (ZOOM_TURN - ZOOM_CRUISE);
  }

  /// Camera for a nav snapshot (follow mode); eased zoom, last known bearing kept when course is unknown.
  @NonNull
  public CameraPosition follow(@NonNull NavSnapshot s)
  {
    return follow(s, 0, 0, 0, 0);
  }

  @NonNull
  public CameraPosition follow(@NonNull NavSnapshot s, double padLeft, double padTop, double padRight, double padBottom)
  {
    boolean offRoute = s.state == NavSnapshot.State.OFF_ROUTE || s.state == NavSnapshot.State.REROUTING;
    double lat = offRoute ? s.lat : s.snappedLat;
    double lon = offRoute ? s.lon : s.snappedLon;
    if (s.courseDeg >= 0)
      mBearing = s.courseDeg;
    mZoom += (targetZoom(s.distanceToManeuverM) - mZoom) * ZOOM_SMOOTHING;
    return new CameraPosition.Builder()
        .target(new LatLng(lat, lon))
        .zoom(mZoom)
        .tilt(TILT_NAV)
        .bearing(mBearing)
        .padding(padLeft, padTop, padRight, padBottom)
        .build();
  }

  @NonNull
  public CameraPosition overview(double lat, double lon, double zoom)
  {
    return overview(lat, lon, zoom, 0, 0, 0, 0);
  }

  @NonNull
  public CameraPosition overview(double lat, double lon, double zoom,
                                 double padLeft, double padTop, double padRight, double padBottom)
  {
    return new CameraPosition.Builder()
        .target(new LatLng(lat, lon))
        .zoom(zoom)
        .tilt(0)
        .bearing(0)
        .padding(padLeft, padTop, padRight, padBottom)
        .build();
  }

  public double currentZoom()
  {
    return mZoom;
  }
}
