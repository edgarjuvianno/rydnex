package id.moto.nav.engine.search;

import androidx.annotation.NonNull;

/// One offline (SQLite FTS5 / R-Tree) or online-relayed POI search result.
public final class PoiResult
{
  @NonNull public final String osmType;
  public final long osmId;
  public final double lat;
  public final double lon;
  @NonNull public final String name;
  @NonNull public final String category;
  @NonNull public final String extra;
  public final double distanceM;
  public final double bearingDeg;
  public final boolean online;
  public final double score;

  public PoiResult(@NonNull String osmType, long osmId, double lat, double lon,
                   @NonNull String name, @NonNull String category, @NonNull String extra,
                   double distanceM, double bearingDeg, boolean online, double score)
  {
    this.osmType = osmType;
    this.osmId = osmId;
    this.lat = lat;
    this.lon = lon;
    this.name = name;
    this.category = category;
    this.extra = extra;
    this.distanceM = distanceM;
    this.bearingDeg = bearingDeg;
    this.online = online;
    this.score = score;
  }

  /// Cross-region deduplication key for offline OSM features.
  @NonNull
  public String dedupKey()
  {
    if (!osmType.isEmpty() && osmId > 0)
      return osmType + ":" + osmId;
    return name + "@" + Math.round(lat * 1e5) + "," + Math.round(lon * 1e5);
  }
}
