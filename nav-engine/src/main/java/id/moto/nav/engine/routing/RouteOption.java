package id.moto.nav.engine.routing;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/// One route option from Valhalla (primary or an alternate), parsed from the
/// OSRM-format response so Ferrostar (Phase 3) can consume it directly.
public final class RouteOption
{
  public final int index;
  public final double lengthKm;
  public final double timeSec;
  @NonNull public final String geometryEncoded;
  public final int maneuverCount;
  @Nullable public final String rawJson;
  /// Full Valhalla OSRM response (all routes + waypoints) this option came from; consumed by Ferrostar.
  @Nullable public final String responseJson;
  /// True when the route uses toll road (OSRM intersection class "toll" or a toll-named step).
  public final boolean hasToll;
  /// Main toll road name when {@link #hasToll}, else the first leg's road summary; empty when unknown.
  @NonNull public final String viaSummary;
  /// Middle of the toll stretch (NaN when unavailable).
  public final double tollMidLat;
  public final double tollMidLon;

  public RouteOption(int index, double lengthKm, double timeSec, @NonNull String geometryEncoded,
                     int maneuverCount, @Nullable String rawJson)
  {
    this(index, lengthKm, timeSec, geometryEncoded, maneuverCount, rawJson, null);
  }

  public RouteOption(int index, double lengthKm, double timeSec, @NonNull String geometryEncoded,
                     int maneuverCount, @Nullable String rawJson, @Nullable String responseJson)
  {
    this(index, lengthKm, timeSec, geometryEncoded, maneuverCount, rawJson, responseJson, false, "", Double.NaN,
         Double.NaN);
  }

  public RouteOption(int index, double lengthKm, double timeSec, @NonNull String geometryEncoded,
                     int maneuverCount, @Nullable String rawJson, @Nullable String responseJson, boolean hasToll,
                     @NonNull String viaSummary, double tollMidLat, double tollMidLon)
  {
    this.responseJson = responseJson;
    this.index = index;
    this.lengthKm = lengthKm;
    this.timeSec = timeSec;
    this.geometryEncoded = geometryEncoded;
    this.maneuverCount = maneuverCount;
    this.rawJson = rawJson;
    this.hasToll = hasToll;
    this.viaSummary = viaSummary;
    this.tollMidLat = tollMidLat;
    this.tollMidLon = tollMidLon;
  }

  public boolean isPrimary()
  {
    return index == 0;
  }
}
