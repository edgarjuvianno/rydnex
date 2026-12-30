package id.moto.nav.moto;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/// Oil changes, refuels and service notes, plus the values derived from them
/// against the recorded Trip History. Derived numbers are always recomputed
/// from the stored entries and the trips, never stored themselves, so edits,
/// deletes and backdated entries can never leave a stale summary behind.
/// Stored in the "moto_maintenance" preferences (backed up like trips).
public final class MotoMaintenanceLog
{
  public enum Type
  {
    OIL,
    FUEL,
    SERVICE
  }

  public enum OilKind
  {
    NONE,
    OK,
    DUE_SOON,
    OVERDUE
  }

  public static final class Entry
  {
    public final String id;
    public final Type type;
    public long dateDay;
    public final long seq;
    /// Creation timestamp (epoch ms) when logged on {@code dateDay}; 0 for
    /// legacy or backdated entries whose time of day is unknown.
    public long timeMs;
    public String brand = "";
    public double volumeL;
    public String title = "";
    public String note = "";
    /// Fuel only: user-entered distance since the previous refuel, overriding
    /// the Trip History distance when set. Null = use Trip History.
    @Nullable
    public Double manualKm;

    Entry(@NonNull String id, @NonNull Type type, long dateDay, long seq)
    {
      this.id = id;
      this.type = type;
      this.dateDay = dateDay;
      this.seq = seq;
    }

    @NonNull
    static Entry create(@NonNull Type type, long dateDay)
    {
      Entry e = new Entry(UUID.randomUUID().toString(), type, dateDay, System.nanoTime());
      if (dateDay == LocalDate.now().toEpochDay())
        e.timeMs = System.currentTimeMillis();
      return e;
    }

    @NonNull
    JSONObject toJson() throws JSONException
    {
      JSONObject o = new JSONObject()
                         .put("id", id)
                         .put("t", type.name())
                         .put("d", dateDay)
                         .put("q", seq)
                         .put("b", brand)
                         .put("v", volumeL)
                         .put("ti", title)
                         .put("n", note);
      if (timeMs > 0)
        o.put("ts", timeMs);
      if (manualKm != null)
        o.put("mk", manualKm);
      return o;
    }

    @NonNull
    static Entry fromJson(@NonNull JSONObject o) throws JSONException
    {
      Entry e = new Entry(o.getString("id"), Type.valueOf(o.getString("t")), o.getLong("d"), o.optLong("q", 0));
      e.timeMs = o.optLong("ts", 0);
      e.brand = o.optString("b", "");
      e.volumeL = o.optDouble("v", 0);
      e.title = o.optString("ti", "");
      e.note = o.optString("n", "");
      if (o.has("mk") && !o.isNull("mk"))
        e.manualKm = o.getDouble("mk");
      return e;
    }
  }

  /// Oil reminder state against the global interval settings.
  public static final class OilInfo
  {
    public OilKind kind = OilKind.NONE;
    @Nullable
    public Entry lastOil;
    public double distKm;
    public long remainingKm;
    public double monthsUsed;
    public long remainingDays;
    public float progressKm;
    public float progressTime;
  }

  /// Fuel economy over the refuel entries that have a known segment distance.
  public static final class FuelInfo
  {
    @Nullable
    public Entry lastFuel;
    /// Mean efficiency, or -1 when no segment has a known distance yet.
    public double avgKmPerL = -1;
    /// Distance used per refuel entry id; absent for the baseline entry and
    /// for refuels whose segment distance is unknown (no trips, no override).
    public final Map<String, Double> segmentKm = new HashMap<>();
  }

  private static final String PREFS = "moto_maintenance";
  private static final String KEY_ENTRIES = "entries";
  private static final String KEY_INTERVAL_KM = "interval_km";
  private static final String KEY_INTERVAL_MONTHS = "interval_months";
  private static final String KEY_DUE_KM = "due_km";
  private static final String KEY_DUE_DAYS = "due_days";
  private static final String KEY_L100 = "fuel_l100";

  public static final int DEFAULT_INTERVAL_KM = id.moto.nav.BuildConfig.MOTO_CAR ? 10_000 : 2500;
  public static final int DEFAULT_INTERVAL_MONTHS = id.moto.nav.BuildConfig.MOTO_CAR ? 6 : 3;
  public static final int DEFAULT_DUE_KM = id.moto.nav.BuildConfig.MOTO_CAR ? 1000 : 500;
  public static final int DEFAULT_DUE_DAYS = 30;

  private static final double DAYS_PER_MONTH = 30.4375;
  private static final long CACHE_TTL_MS = 60_000L;

  private static volatile OilInfo sCachedOil;
  private static volatile long sCachedAtMs;

  private MotoMaintenanceLog() {}

  // ------------------------------------------------------------ storage

  @NonNull
  private static SharedPreferences prefs(@NonNull Context context)
  {
    return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
  }

  @NonNull
  public static List<Entry> load(@NonNull Context context)
  {
    List<Entry> result = new ArrayList<>();
    try
    {
      JSONArray arr = new JSONArray(prefs(context).getString(KEY_ENTRIES, "[]"));
      for (int i = 0; i < arr.length(); i++)
        result.add(Entry.fromJson(arr.getJSONObject(i)));
    }
    catch (JSONException | IllegalArgumentException ignored)
    {
      // A corrupt entry list must not take the log down with it.
    }
    sortEntries(result);
    return result;
  }

  public static void save(@NonNull Context context, @NonNull List<Entry> entries)
  {
    List<Entry> sorted = new ArrayList<>(entries);
    sortEntries(sorted);
    JSONArray arr = new JSONArray();
    for (Entry e : sorted)
    {
      try
      {
        arr.put(e.toJson());
      }
      catch (JSONException ignored)
      {}
    }
    prefs(context).edit().putString(KEY_ENTRIES, arr.toString()).commit();
    MotoPersistentData.backup(context);
    invalidateCache();
  }

  private static final Comparator<Entry> ENTRY_ORDER = Comparator.comparingLong((Entry e) -> e.dateDay)
                                                           .thenComparingLong(e -> Math.max(0L, e.timeMs))
                                                           .thenComparingLong(e -> e.seq);

  /// Entries in log order: by date, then timestamp when known, then creation sequence.
  public static void sortEntries(@NonNull List<Entry> entries)
  {
    entries.sort(ENTRY_ORDER);
  }

  // ------------------------------------------------------------ settings (global)

  public static int intervalKm(@NonNull Context context)
  {
    return clamp(prefs(context).getInt(KEY_INTERVAL_KM, DEFAULT_INTERVAL_KM), 100,
                 id.moto.nav.BuildConfig.MOTO_CAR ? 30_000 : 20_000);
  }

  public static int intervalMonths(@NonNull Context context)
  {
    return clamp(prefs(context).getInt(KEY_INTERVAL_MONTHS, DEFAULT_INTERVAL_MONTHS), 1, 24);
  }

  public static int dueKm(@NonNull Context context)
  {
    return clamp(prefs(context).getInt(KEY_DUE_KM, DEFAULT_DUE_KM), 0, 5_000);
  }

  public static int dueDays(@NonNull Context context)
  {
    return clamp(prefs(context).getInt(KEY_DUE_DAYS, DEFAULT_DUE_DAYS), 0, 365);
  }

  /// True when fuel economy is shown as L/100 km instead of km/L.
  public static boolean fuelL100(@NonNull Context context)
  {
    return prefs(context).getBoolean(KEY_L100, false);
  }

  public static void saveSettings(@NonNull Context context, int intervalKm, int intervalMonths, int dueKm, int dueDays,
                                  boolean fuelL100)
  {
    prefs(context)
        .edit()
        .putInt(KEY_INTERVAL_KM, clamp(intervalKm, 100, 20_000))
        .putInt(KEY_INTERVAL_MONTHS, clamp(intervalMonths, 1, 24))
        .putInt(KEY_DUE_KM, clamp(dueKm, 0, 5_000))
        .putInt(KEY_DUE_DAYS, clamp(dueDays, 0, 365))
        .putBoolean(KEY_L100, fuelL100)
        .commit();
    MotoPersistentData.backup(context);
    invalidateCache();
  }

  public static void saveFuelFormat(@NonNull Context context, boolean fuelL100)
  {
    prefs(context).edit().putBoolean(KEY_L100, fuelL100).commit();
    MotoPersistentData.backup(context);
  }

  /// Deletes every log entry (reminder/format preferences are kept).
  public static void clearAll(@NonNull Context context)
  {
    prefs(context).edit().remove(KEY_ENTRIES).commit();
    MotoPersistentData.backup(context);
    invalidateCache();
  }

  private static int clamp(int value, int min, int max)
  {
    return Math.max(min, Math.min(max, value));
  }

  // ------------------------------------------------------------ trip distances

  /// Local calendar day (epochDay) a trip started on.
  static long tripDay(long startMs)
  {
    return Instant.ofEpochMilli(startMs).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay();
  }

  /// Start of a local calendar day in epoch milliseconds.
  static long dayStartMs(long epochDay)
  {
    return LocalDate.ofEpochDay(epochDay).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
  }

  /// Kilometres ridden in trips starting in [fromMs, toMsExclusive).
  static double distanceBetweenMs(@NonNull List<MotoTrips.Trip> trips, long fromMs, long toMsExclusive)
  {
    if (toMsExclusive <= fromMs)
      return 0;
    double meters = 0;
    for (MotoTrips.Trip t : trips)
    {
      if (t.start >= fromMs && t.start < toMsExclusive)
        meters += t.meters;
    }
    return meters / 1000.0;
  }

  static double fuelSegmentKm(@NonNull List<MotoTrips.Trip> trips, @NonNull Entry prev, @NonNull Entry cur)
  {
    if (prev.timeMs > 0 && cur.timeMs > 0 && cur.timeMs > prev.timeMs)
      return distanceBetweenMs(trips, prev.timeMs, cur.timeMs);
    if (cur.dateDay <= prev.dateDay)
      return 0;
    long fromMs = prev.timeMs > 0 ? prev.timeMs : dayStartMs(prev.dateDay);
    long toMs = cur.timeMs > 0 ? cur.timeMs : dayStartMs(cur.dateDay);
    return distanceBetweenMs(trips, fromMs, toMs);
  }

  /// Kilometres ridden in trips starting in [fromDay, toDayExclusive).
  static double distanceKm(@NonNull List<MotoTrips.Trip> trips, long fromDay, long toDayExclusive)
  {
    double meters = 0;
    for (MotoTrips.Trip t : trips)
    {
      long day = tripDay(t.start);
      if (day >= fromDay && day < toDayExclusive)
        meters += t.meters;
    }
    return meters / 1000.0;
  }

  /// All-time ridden kilometres in trips starting on or before {@code day},
  /// or -1 when no trip starts on or before it (odometer unknown).
  static double odometerKm(@NonNull List<MotoTrips.Trip> trips, long day)
  {
    double meters = 0;
    boolean any = false;
    for (MotoTrips.Trip t : trips)
    {
      if (tripDay(t.start) <= day)
      {
        meters += t.meters;
        any = true;
      }
    }
    return any ? meters / 1000.0 : -1;
  }

  // ------------------------------------------------------------ computation

  @NonNull
  static OilInfo oilInfo(@NonNull List<Entry> entries, @NonNull List<MotoTrips.Trip> trips, long todayDay,
                         int intervalKm, int intervalMonths, int dueKm, int dueDays)
  {
    OilInfo info = new OilInfo();
    Entry last = null;
    for (Entry e : entries)
    {
      if (e.type == Type.OIL && (last == null || ENTRY_ORDER.compare(e, last) > 0))
        last = e;
    }
    info.lastOil = last;
    if (last == null)
      return info;

    info.distKm = distanceKm(trips, last.dateDay, todayDay + 1);
    long daysSince = Math.max(0, todayDay - last.dateDay);
    info.monthsUsed = daysSince / DAYS_PER_MONTH;
    info.remainingKm = Math.round(intervalKm - info.distKm);
    long targetDays = Math.round(intervalMonths * DAYS_PER_MONTH);
    info.remainingDays = targetDays - daysSince;
    info.progressKm = intervalKm > 0 ? clamp01((float) (info.distKm / intervalKm)) : 0;
    info.progressTime = intervalMonths > 0 ? clamp01((float) (info.monthsUsed / intervalMonths)) : 0;

    if (info.remainingKm <= 0 || info.remainingDays <= 0)
      info.kind = OilKind.OVERDUE;
    else if (info.remainingKm <= dueKm || info.remainingDays <= dueDays)
      info.kind = OilKind.DUE_SOON;
    else
      info.kind = OilKind.OK;
    return info;
  }

  @NonNull
  static FuelInfo fuelInfo(@NonNull List<Entry> entries, @NonNull List<MotoTrips.Trip> trips)
  {
    FuelInfo info = new FuelInfo();
    List<Entry> fuels = new ArrayList<>();
    for (Entry e : entries)
      if (e.type == Type.FUEL)
        fuels.add(e);
    sortEntries(fuels);
    if (fuels.isEmpty())
      return info;
    info.lastFuel = fuels.get(fuels.size() - 1);

    // The first refuel is the baseline: efficiency needs a previous fill.
    double distSum = 0;
    double fuelSum = 0;
    for (int i = 1; i < fuels.size(); i++)
    {
      Entry prev = fuels.get(i - 1);
      Entry cur = fuels.get(i);
      double km = cur.manualKm != null ? cur.manualKm : fuelSegmentKm(trips, prev, cur);
      if (km > 0 && cur.volumeL > 0 && Double.isFinite(km))
      {
        info.segmentKm.put(cur.id, km);
        distSum += km;
        fuelSum += cur.volumeL;
      }
    }
    if (fuelSum > 0 && distSum > 0)
      info.avgKmPerL = distSum / fuelSum;
    return info;
  }

  private static float clamp01(float v)
  {
    return v < 0 ? 0 : Math.min(v, 1f);
  }

  /// Oil brands from earlier entries, newest first, for autocomplete.
  @NonNull
  static List<String> brands(@NonNull List<Entry> entries)
  {
    List<Entry> oils = new ArrayList<>();
    for (Entry e : entries)
      if (e.type == Type.OIL && !e.brand.isEmpty())
        oils.add(e);
    sortEntries(oils);
    Set<String> seen = new LinkedHashSet<>();
    for (int i = oils.size() - 1; i >= 0; i--)
      seen.add(oils.get(i).brand);
    return new ArrayList<>(seen);
  }

  // ------------------------------------------------------------ cached status

  /// Oil status for the header icon and the reminder banner. Recomputing
  /// parses the whole trip history, so it is cached for a minute and
  /// invalidated whenever the log itself is saved.
  @NonNull
  public static OilInfo cachedOilInfo(@NonNull Context context)
  {
    long now = System.currentTimeMillis();
    OilInfo cached = sCachedOil;
    if (cached != null && now - sCachedAtMs < CACHE_TTL_MS)
      return cached;
    OilInfo fresh = oilInfo(load(context), MotoTrips.get(context).load(), LocalDate.now().toEpochDay(),
                            intervalKm(context), intervalMonths(context), dueKm(context), dueDays(context));
    sCachedOil = fresh;
    sCachedAtMs = now;
    return fresh;
  }

  public static void invalidateCache()
  {
    sCachedOil = null;
    sCachedAtMs = 0;
  }

  /// One-line oil state for subtitles and the banner, whichever target is tighter.
  @NonNull
  static String oilLine(@NonNull OilInfo info)
  {
    if (info.kind == OilKind.NONE || info.lastOil == null)
      return MotoI18n.t("No oil logged yet");
    NumberFormat nf = NumberFormat.getNumberInstance(Locale.US);
    nf.setMaximumFractionDigits(0);
    if (info.kind == OilKind.OVERDUE)
    {
      if (info.remainingKm <= 0)
        return MotoI18n.t("Oil overdue") + " · " + nf.format(Math.abs(info.remainingKm)) + MotoI18n.t(" km over");
      long overDays = Math.abs(info.remainingDays);
      return MotoI18n.t("Oil overdue") + " · " + overDays
    + (overDays == 1 ? MotoI18n.t(" day over") : MotoI18n.t(" days over"));
    }
    String kmPart = nf.format(info.remainingKm) + MotoI18n.t(" km left");
    String dayPart =
        info.remainingDays + (info.remainingDays == 1 ? MotoI18n.t(" day left") : MotoI18n.t(" days left"));
    String both = kmPart + " · " + dayPart;
    return info.kind == OilKind.DUE_SOON ? MotoI18n.t("Oil due soon") + " · " + both
                                         : MotoI18n.t("Next oil in") + " " + both;
  }

  static List<Entry> sortedCopy(@NonNull List<Entry> entries)
  {
    List<Entry> copy = new ArrayList<>(entries);
    sortEntries(copy);
    return copy;
  }
}
