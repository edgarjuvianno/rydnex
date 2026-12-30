package id.moto.nav.moto;

import android.content.Context;
import android.location.Location;
import android.os.Handler;
import android.os.Looper;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import id.moto.nav.BuildConfig;
import id.moto.nav.engine.search.PoiResult;
import id.moto.nav.engine.search.SearchMerger;
import id.moto.nav.engine.search.SpatialRTreeQuery;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

/// Search facade over the offline POI stack: category chips use SpatialRTreeQuery (< 10 ms) across all 10
/// motorcycle categories, and free text uses SearchMerger (offline FTS5 + optional MotoOnlineRelay).
public final class MotoSearchEngine
{
  static final MotoSearchEngine INSTANCE = new MotoSearchEngine();

  private static final int LIMIT = 40;
  private final ExecutorService mExec = Executors.newSingleThreadExecutor(r -> new Thread(r, "moto-search"));
  private final Handler mMain = new Handler(Looper.getMainLooper());
  private final CopyOnWriteArrayList<MotoSearchListener> mListeners = new CopyOnWriteArrayList<>();
  private volatile long mActiveStamp;
  private volatile String mQuery = "";
  @Nullable private static Context sContext;

  private MotoSearchEngine() {}

  public static void init(@NonNull Context c)
  {
    sContext = c.getApplicationContext();
  }

  void addListener(@NonNull MotoSearchListener l)
  {
    mListeners.addIfAbsent(l);
  }

  void removeListener(@NonNull MotoSearchListener l)
  {
    mListeners.remove(l);
  }

  void setQuery(@NonNull String q)
  {
    mQuery = q;
  }

  @NonNull
  String getQuery()
  {
    return mQuery;
  }

  void cancel()
  {
    mActiveStamp = -1;
  }

  /// @param category true when {@code query} is a category chip rather than free text
  boolean searchInteractive(@NonNull String query, boolean category, @NonNull String locale, long stamp,
                            boolean isMapAndTable, boolean hasPosition, double posLat, double posLon)
  {
    mActiveStamp = stamp;
    final Context ctx = sContext;
    final Location loc = ctx == null ? null : MotoGpsLocation.get(ctx);
    final double[] center = MotoFramework.cameraOrDefaultLatLon();
    final double lat = hasPosition ? posLat : (loc != null ? loc.getLatitude() : center[0]);
    final double lon = hasPosition ? posLon : (loc != null ? loc.getLongitude() : center[1]);
    mExec.execute(() -> {
      String mappedCat = category ? mapCategoryChip(query) : null;
      if (mappedCat != null)
      {
        if ("Cafe".equals(mappedCat))
        {
          List<PoiResult> foods = SpatialRTreeQuery.queryCategory("Food", lat, lon, LIMIT * 3);
          List<PoiResult> cafes = new ArrayList<>();
          List<PoiResult> rest = new ArrayList<>();
          for (PoiResult r : foods)
          {
            String hay = (r.name + " " + r.extra).toLowerCase(Locale.ROOT);
            if (hay.contains("cafe") || hay.contains("café") || hay.contains("kopi") || hay.contains("coffee")
                || hay.contains("warkop") || hay.contains("kedai"))
              cafes.add(r);
            else
              rest.add(r);
          }
          for (PoiResult r : rest)
          {
            if (cafes.size() >= LIMIT)
              break;
            cafes.add(r);
          }
          deliver(cafes.size() > LIMIT ? cafes.subList(0, LIMIT) : cafes, stamp, true);
          return;
        }
        if ("RestArea".equals(mappedCat) && BuildConfig.MOTO_CAR)
        {
          deliver(restAreas(SpatialRTreeQuery.queryCategory("Fuel", lat, lon, LIMIT * 4)), stamp, true);
          return;
        }
        if ("Repair".equals(mappedCat) && BuildConfig.MOTO_CAR)
        {
          deliver(carRepairs(SpatialRTreeQuery.queryCategory("Repair", lat, lon, LIMIT * 3)), stamp, true);
          return;
        }
        deliver(SpatialRTreeQuery.queryCategory(mappedCat, lat, lon, LIMIT), stamp, true);
        return;
      }
      SearchMerger.OnlineProvider relay = ctx == null ? null : MotoOnlineRelay.get(ctx).asSearchProvider();
      SearchMerger.search(query.trim(), lat, lon, LIMIT, relay,
                          (results, isFinal) -> deliver(results, stamp, isFinal));
    });
    return true;
  }

  @Nullable
  private static String mapCategoryChip(@NonNull String raw)
  {
    String t = raw.trim().toLowerCase(Locale.ROOT);
    if (BuildConfig.MOTO_CAR && (t.contains("rest area") || t.contains("istirahat")))
      return "RestArea";
    if (BuildConfig.MOTO_CAR && (t.contains("car repair") || t.contains("bengkel mobil")))
      return "Repair";
    if (t.contains("gas") || t.contains("fuel") || t.contains("spbu"))
      return "Fuel";
    if (t.contains("cafe") || t.contains("café") || t.contains("coffee") || t.contains("kopi"))
      return "Cafe";
    if (t.contains("restaurant") || t.contains("food") || t.contains("eat"))
      return "Food";
    if (t.contains("parking"))
      return "Parking";
    if (t.contains("atm") || t.contains("bank"))
      return "ATM";
    if (t.contains("repair") || t.contains("workshop") || t.contains("bengkel"))
      return "Repair";
    if (t.contains("mosque") || t.contains("masjid"))
      return "Mosque";
    if (t.contains("toilet") || t.contains("wc"))
      return "Toilet";
    if (t.contains("hospital"))
      return "Hospital";
    if (t.contains("pharmacy") || t.contains("apotek"))
      return "Pharmacy";
    return null;
  }

  @NonNull
  private static String hay(@NonNull PoiResult r)
  {
    return (r.name + " " + r.extra).toLowerCase(Locale.ROOT);
  }

  private static final Pattern REST_AREA_PATTERN = Pattern.compile(
      "(?:rest[ _]area|service area|travoy|tempat istirahat|\\btol\\b.*\\bkm\\s*\\d|\\bkm\\s*\\d.*\\btol\\b)");
  private static final Pattern CAR_REPAIR_PATTERN = Pattern.compile(
      "\\b(?:mobil|car|spooring|balancing|auto2000|bridgestone|dunlop|michelin|goodyear|radiator|derek|ban)\\b|ac mobil|ban mobil|bengkel mobil");
  private static final Pattern BIKE_REPAIR_PATTERN = Pattern.compile(
      "\\b(?:motor|ahass|yamaha|vespa|kawasaki|matic)\\b");

  /// Rest areas are mostly tagged as fuel stations along highways: explicit rest-area names first.
  @NonNull
  private static List<PoiResult> restAreas(@NonNull List<PoiResult> fuel)
  {
    List<PoiResult> first = new ArrayList<>();
    List<PoiResult> rest = new ArrayList<>();
    for (PoiResult r : fuel)
      (REST_AREA_PATTERN.matcher(hay(r)).find() ? first : rest).add(r);
    first.addAll(rest);
    return first.size() > LIMIT ? new ArrayList<>(first.subList(0, LIMIT)) : first;
  }

  /// Car workshops first, then general ones, motorbike-only shops last (stable order within each group).
  @NonNull
  private static List<PoiResult> carRepairs(@NonNull List<PoiResult> repairs)
  {
    List<PoiResult> car = new ArrayList<>();
    List<PoiResult> general = new ArrayList<>();
    List<PoiResult> bike = new ArrayList<>();
    for (PoiResult r : repairs)
    {
      String h = hay(r);
      if (CAR_REPAIR_PATTERN.matcher(h).find())
        car.add(r);
      else if (BIKE_REPAIR_PATTERN.matcher(h).find())
        bike.add(r);
      else
        general.add(r);
    }
    car.addAll(general);
    car.addAll(bike);
    return car.size() > LIMIT ? new ArrayList<>(car.subList(0, LIMIT)) : car;
  }

  private void deliver(@NonNull List<PoiResult> results, long stamp, boolean isFinal)
  {
    final List<MotoSearchResult> mapped = new ArrayList<>(results.size());
    for (PoiResult r : results)
      mapped.add(new MotoSearchResult(r));
    final MotoSearchResult[] arr = mapped.toArray(new MotoSearchResult[0]);
    mMain.post(() -> {
      if (stamp != mActiveStamp)
        return;
      for (MotoSearchListener l : mListeners)
      {
        l.onResultsUpdate(arr, stamp);
        if (isFinal)
          l.onResultsEnd(stamp);
      }
    });
  }

  void selectResult(int index) {}
}
