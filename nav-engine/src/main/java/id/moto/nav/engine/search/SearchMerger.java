package id.moto.nav.engine.search;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import id.moto.nav.engine.util.GeoMath;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/// Merges instant offline SQLite POI results with optional online-relayed results,
/// deduplicating online entries within 40 m + similar name of an offline result.
public final class SearchMerger
{
  public static final double DEDUP_RADIUS_M = 40.0;

  public interface ResultCallback
  {
    void onResults(@NonNull List<PoiResult> results, boolean isFinal);
  }

  public interface OnlineProvider
  {
    boolean isAvailable();

    void search(@NonNull String query, double lat, double lon, @NonNull OnlineJsonCallback callback);
  }

  public interface OnlineJsonCallback
  {
    void onResult(@Nullable JSONObject data);
  }

  private SearchMerger() {}

  /// Returns instant offline SQLite results synchronously ({@code isFinal = false} when online relay is active),
  /// then delivers merged results if the online relay responds.
  public static void search(@NonNull String query, double originLat, double originLon, int limit,
                            @Nullable OnlineProvider onlineProvider, @NonNull ResultCallback callback)
  {
    List<PoiResult> local = SqlitePoiSearch.get().search(query, originLat, originLon, limit);
    boolean canRelay = onlineProvider != null && onlineProvider.isAvailable() && !query.trim().isEmpty();
    callback.onResults(local, !canRelay);
    if (!canRelay)
      return;

    onlineProvider.search(query, originLat, originLon, data -> {
      if (data == null)
      {
        callback.onResults(local, true);
        return;
      }
      List<PoiResult> online = parseOnlineJson(data, originLat, originLon);
      callback.onResults(merge(local, online, limit), true);
    });
  }

  /// Merges {@code online} results into {@code local}, dropping online duplicates within 40 m & similar name.
  @NonNull
  public static List<PoiResult> merge(@NonNull List<PoiResult> local, @NonNull List<PoiResult> online, int limit)
  {
    List<PoiResult> merged = new ArrayList<>(local);
    for (PoiResult o : online)
    {
      if (isDuplicate(merged, o))
        continue;
      merged.add(o);
      if (merged.size() >= limit)
        break;
    }
    if (merged.size() > limit)
      return new ArrayList<>(merged.subList(0, limit));
    return merged;
  }

  private static boolean isDuplicate(@NonNull List<PoiResult> existing, @NonNull PoiResult candidate)
  {
    for (PoiResult k : existing)
    {
      double distM = GeoMath.haversineMeters(k.lat, k.lon, candidate.lat, candidate.lon);
      if (distM < DEDUP_RADIUS_M && isSimilarName(k.name, candidate.name))
        return true;
    }
    return false;
  }

  static boolean isSimilarName(@NonNull String a, @NonNull String b)
  {
    String na = normalizeName(a);
    String nb = normalizeName(b);
    if (na.isEmpty() || nb.isEmpty())
      return false;
    if (na.equals(nb) || na.contains(nb) || nb.contains(na))
      return true;
    Set<String> ta = new HashSet<>(Arrays.asList(na.split(" ")));
    Set<String> tb = new HashSet<>(Arrays.asList(nb.split(" ")));
    ta.remove("");
    tb.remove("");
    if (ta.isEmpty() || tb.isEmpty())
      return false;
    int shared = 0;
    for (String t : ta)
    {
      if (tb.contains(t))
        shared++;
    }
    int minSize = Math.min(ta.size(), tb.size());
    return shared > 0 && (double) shared / minSize >= 0.5;
  }

  @NonNull
  private static String normalizeName(@NonNull String s)
  {
    return s.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{Nd}]+", " ").trim();
  }

  /// Parses TomTom, Photon/GeoJSON, or generic JSON search payloads into {@link PoiResult} items.
  @NonNull
  public static List<PoiResult> parseOnlineJson(@NonNull JSONObject root, double originLat, double originLon)
  {
    List<PoiResult> out = new ArrayList<>();
    JSONArray results = root.optJSONArray("results");
    if (results != null)
    {
      for (int i = 0; i < results.length(); i++)
      {
        JSONObject item = results.optJSONObject(i);
        if (item == null)
          continue;
        PoiResult r = parseTomTomOrGeneric(item, originLat, originLon);
        if (r != null)
          out.add(r);
      }
      return out;
    }

    JSONArray features = root.optJSONArray("features");
    if (features != null)
    {
      for (int i = 0; i < features.length(); i++)
      {
        JSONObject f = features.optJSONObject(i);
        if (f == null)
          continue;
        PoiResult r = parseGeoJsonFeature(f, originLat, originLon);
        if (r != null)
          out.add(r);
      }
    }
    return out;
  }

  @Nullable
  private static PoiResult parseTomTomOrGeneric(@NonNull JSONObject item, double originLat, double originLon)
  {
    JSONObject pos = item.optJSONObject("position");
    double lat = pos != null ? pos.optDouble("lat", Double.NaN) : item.optDouble("lat", Double.NaN);
    double lon = pos != null ? pos.optDouble("lon", Double.NaN) : item.optDouble("lon", Double.NaN);
    if (Double.isNaN(lat) || Double.isNaN(lon))
      return null;

    JSONObject poi = item.optJSONObject("poi");
    JSONObject addr = item.optJSONObject("address");
    String name = poi != null ? poi.optString("name", "") : item.optString("name", "");
    String extra = addr != null ? addr.optString("freeformAddress", "") : item.optString("extra", "");
    if (name.isEmpty())
      name = extra;
    if (name.isEmpty())
      return null;

    String category = item.optString("category", "");
    if (category.isEmpty() && poi != null)
    {
      JSONArray cats = poi.optJSONArray("categories");
      if (cats != null && cats.length() > 0)
        category = cats.optString(0, "");
    }
    double distM = GeoMath.haversineMeters(originLat, originLon, lat, lon);
    double bearing = GeoMath.bearingDeg(originLat, originLon, lat, lon);
    return new PoiResult("", 0, lat, lon, name, category, extra, distM, bearing, true, distM);
  }

  @Nullable
  private static PoiResult parseGeoJsonFeature(@NonNull JSONObject f, double originLat, double originLon)
  {
    JSONObject geom = f.optJSONObject("geometry");
    JSONArray coords = geom != null ? geom.optJSONArray("coordinates") : null;
    if (coords == null || coords.length() < 2)
      return null;
    double lon = coords.optDouble(0, Double.NaN);
    double lat = coords.optDouble(1, Double.NaN);
    if (Double.isNaN(lat) || Double.isNaN(lon))
      return null;

    JSONObject props = f.optJSONObject("properties");
    if (props == null)
      return null;
    String name = props.optString("name", "");
    String extra = props.optString("street", props.optString("city", ""));
    if (name.isEmpty())
      name = extra;
    if (name.isEmpty())
      return null;
    String category = props.optString("osm_value", props.optString("category", ""));
    double distM = GeoMath.haversineMeters(originLat, originLon, lat, lon);
    double bearing = GeoMath.bearingDeg(originLat, originLon, lat, lon);
    return new PoiResult("", 0, lat, lon, name, category, extra, distM, bearing, true, distM);
  }
}
