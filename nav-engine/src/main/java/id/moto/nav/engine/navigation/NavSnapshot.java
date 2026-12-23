package id.moto.nav.engine.navigation;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.util.Locale;

/// Immutable, thread-safe view of the navigation state published to UI / TTS / camera.
public final class NavSnapshot
{
  public enum State { IDLE, NAVIGATING, OFF_ROUTE, REROUTING, ARRIVED }

  public final State state;
  public final double lat;
  public final double lon;
  public final double snappedLat;
  public final double snappedLon;
  public final double courseDeg;
  public final double speedMps;
  public final double distanceToManeuverM;
  public final double distanceRemainingM;
  public final double durationRemainingS;
  @NonNull public final String primaryText;
  @Nullable public final String secondaryText;
  @NonNull public final String maneuverType;
  @NonNull public final String maneuverModifier;
  @NonNull public final String roadName;
  /// Speed limit of the current road segment in km/h, -1 when unknown, 0 when explicitly unlimited.
  public final int speedLimitKmh;
  @Nullable public final String sharpBend;
  @Nullable public final String spokenText;
  public final int stepsRemaining;
  public final int routeIndex;
  public final double distanceToNextStopM;
  public final int rerouteCount;
  /// Raw Valhalla per-segment annotation JSON (speed / maxspeed) of the current route segment.
  @Nullable public final String annotationJson;

  private NavSnapshot(Builder b)
  {
    state = b.state;
    lat = b.lat;
    lon = b.lon;
    snappedLat = b.snappedLat;
    snappedLon = b.snappedLon;
    courseDeg = b.courseDeg;
    speedMps = b.speedMps;
    distanceToManeuverM = b.distanceToManeuverM;
    distanceRemainingM = b.distanceRemainingM;
    durationRemainingS = b.durationRemainingS;
    primaryText = b.primaryText;
    secondaryText = b.secondaryText;
    maneuverType = b.maneuverType;
    maneuverModifier = b.maneuverModifier;
    roadName = b.roadName;
    speedLimitKmh = b.speedLimitKmh;
    sharpBend = b.sharpBend;
    spokenText = b.spokenText;
    stepsRemaining = b.stepsRemaining;
    routeIndex = b.routeIndex;
    distanceToNextStopM = b.distanceToNextStopM;
    rerouteCount = b.rerouteCount;
    annotationJson = b.annotationJson;
  }

  @NonNull
  public static NavSnapshot idle()
  {
    return new Builder().build();
  }

  @NonNull
  public Builder toBuilder()
  {
    Builder b = new Builder();
    b.state = state;
    b.lat = lat;
    b.lon = lon;
    b.snappedLat = snappedLat;
    b.snappedLon = snappedLon;
    b.courseDeg = courseDeg;
    b.speedMps = speedMps;
    b.distanceToManeuverM = distanceToManeuverM;
    b.distanceRemainingM = distanceRemainingM;
    b.durationRemainingS = durationRemainingS;
    b.primaryText = primaryText;
    b.secondaryText = secondaryText;
    b.maneuverType = maneuverType;
    b.maneuverModifier = maneuverModifier;
    b.roadName = roadName;
    b.speedLimitKmh = speedLimitKmh;
    b.sharpBend = sharpBend;
    b.spokenText = spokenText;
    b.stepsRemaining = stepsRemaining;
    b.routeIndex = routeIndex;
    b.distanceToNextStopM = distanceToNextStopM;
    b.rerouteCount = rerouteCount;
    b.annotationJson = annotationJson;
    return b;
  }

  @NonNull
  @Override
  public String toString()
  {
    return String.format(Locale.US,
        "NavSnapshot{%s snapped=%.5f,%.5f course=%.0f toManeuver=%.0fm remaining=%.0fm/%.0fs "
        + "'%s' [%s/%s] road='%s' limit=%d bend=%s spoken=%s steps=%d route=%d stop=%.0fm reroutes=%d}",
        state, snappedLat, snappedLon, courseDeg, distanceToManeuverM, distanceRemainingM,
        durationRemainingS, primaryText, maneuverType, maneuverModifier, roadName, speedLimitKmh,
        sharpBend, spokenText, stepsRemaining, routeIndex, distanceToNextStopM, rerouteCount);
  }

  public static final class Builder
  {
    public State state = State.IDLE;
    public double lat;
    public double lon;
    public double snappedLat;
    public double snappedLon;
    public double courseDeg;
    public double speedMps;
    public double distanceToManeuverM;
    public double distanceRemainingM;
    public double durationRemainingS;
    @NonNull public String primaryText = "";
    @Nullable public String secondaryText;
    @NonNull public String maneuverType = "";
    @NonNull public String maneuverModifier = "";
    @NonNull public String roadName = "";
    public int speedLimitKmh = -1;
    @Nullable public String sharpBend;
    @Nullable public String spokenText;
    public int stepsRemaining;
    public int routeIndex;
    public double distanceToNextStopM = -1;
    public int rerouteCount;
    @Nullable public String annotationJson;

    @NonNull
    public NavSnapshot build()
    {
      return new NavSnapshot(this);
    }
  }
}
