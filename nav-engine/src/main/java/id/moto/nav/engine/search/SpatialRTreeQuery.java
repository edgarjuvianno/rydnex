package id.moto.nav.engine.search;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/// Spatial R*Tree queries against open {@code *.poi.db} packs for category chips and reverse-geocoding.
public final class SpatialRTreeQuery
{
  private static final double[] PROGRESSIVE_RADII_KM = {5.0, 25.0, 60.0};
  private static final int DEFAULT_LIMIT = 25;

  private SpatialRTreeQuery() {}

  @NonNull
  public static List<PoiResult> queryCategory(@NonNull String category, double originLat, double originLon)
  {
    return queryCategory(category, originLat, originLon, DEFAULT_LIMIT);
  }

  /// Queries {@code poi_rtree JOIN poi} with progressive bounding boxes (5 km -> 25 km -> 60 km),
  /// deduplicating cross-region OSM IDs and sorting nearest first.
  @NonNull
  public static List<PoiResult> queryCategory(@NonNull String category, double originLat, double originLon, int limit)
  {
    if (category.isEmpty() || limit <= 0)
      return Collections.emptyList();

    return SqlitePoiSearch.get().withHandles(handles -> {
      if (handles.isEmpty())
        return Collections.emptyList();

      Map<String, PoiResult> dedup = new HashMap<>();
      double cosLat = Math.max(0.1, Math.cos(Math.toRadians(originLat)));

      for (double radiusKm : PROGRESSIVE_RADII_KM)
      {
        double radiusM = radiusKm * 1000.0;
        double dLat = radiusKm / 111.0;
        double dLon = radiusKm / (111.0 * cosLat);
        double minLat = originLat - dLat;
        double maxLat = originLat + dLat;
        double minLon = originLon - dLon;
        double maxLon = originLon + dLon;

        for (SqlitePoiSearch.PackHandle h : handles)
        {
          PoiResult[] rows = nativeRTreeCategory(h.handle, minLat, maxLat, minLon, maxLon,
                                                 category, originLat, originLon);
          if (rows == null)
            continue;
          for (PoiResult r : rows)
          {
            if (r.distanceM > radiusM)
              continue;
            String key = r.dedupKey();
            PoiResult prev = dedup.get(key);
            if (prev == null || r.distanceM < prev.distanceM)
              dedup.put(key, r);
          }
        }

        if (dedup.size() >= limit)
          break;
      }

      List<PoiResult> out = new ArrayList<>(dedup.values());
      out.sort(Comparator.comparingDouble(r -> r.distanceM));
      if (out.size() > limit)
        return new ArrayList<>(out.subList(0, limit));
      return out;
    });
  }

  /// Returns the closest POI within {@code radiusM} meters, or {@code null} if none found.
  @Nullable
  public static PoiResult nearestAt(double lat, double lon, double radiusM)
  {
    if (radiusM <= 0)
      return null;

    return SqlitePoiSearch.get().withHandles(handles -> {
      if (handles.isEmpty())
        return null;

      double cosLat = Math.max(0.1, Math.cos(Math.toRadians(lat)));
      double dLat = radiusM / 111000.0;
      double dLon = radiusM / (111000.0 * cosLat);
      double minLat = lat - dLat;
      double maxLat = lat + dLat;
      double minLon = lon - dLon;
      double maxLon = lon + dLon;

      PoiResult best = null;
      for (SqlitePoiSearch.PackHandle h : handles)
      {
        PoiResult[] rows = nativeRTreeBox(h.handle, minLat, maxLat, minLon, maxLon, lat, lon);
        if (rows == null)
          continue;
        for (PoiResult r : rows)
        {
          if (r.distanceM <= radiusM && (best == null || r.distanceM < best.distanceM))
            best = r;
        }
      }
      return best;
    });
  }

  @Nullable
  private static native PoiResult[] nativeRTreeCategory(long handle, double minLat, double maxLat,
                                                        double minLon, double maxLon,
                                                        @NonNull String category,
                                                        double originLat, double originLon);

  @Nullable
  private static native PoiResult[] nativeRTreeBox(long handle, double minLat, double maxLat,
                                                   double minLon, double maxLon,
                                                   double originLat, double originLon);
}
