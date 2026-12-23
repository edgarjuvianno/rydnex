package id.moto.link.protocol;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/// Bike position and ride history messages. Coordinates travel as integers of 1e-6 degrees, delta coded.
public final class Rides
{
  /// Points per TRIP_PART: about 30 KB of JSON, well under {@link Protocol#MAX_MESSAGE}.
  public static final int POINTS_PER_PART = 1000;
  public static final int CHART_POINTS = 240;
  public static final String ERR_GONE = "gone";
  public static final String ERR_BUSY = "busy";

  private Rides() {}

  /// Where the bike is. {@link #fixTime} is when the head unit got the fix, in ms since the epoch.
  public static final class BikePos
  {
    public final double lat;
    public final double lon;
    public final int accuracyM;
    public final long fixTime;
    public final boolean parked;

    public BikePos(double lat, double lon, int accuracyM, long fixTime, boolean parked)
    {
      this.lat = lat;
      this.lon = lon;
      this.accuracyM = accuracyM;
      this.fixTime = fixTime;
      this.parked = parked;
    }
  }

  public static final class Totals
  {
    public final double meters;
    public final int count;
    public final long durationMs;

    public Totals(double meters, int count, long durationMs)
    {
      this.meters = meters;
      this.count = count;
      this.durationMs = durationMs;
    }
  }

  /// One recorded ride. The id is the start time in seconds, which is unique on one head unit.
  public static final class Summary
  {
    public final long id;
    public final long endSec;
    public final double meters;
    public final long movingMs;
    public final float maxKmh;
    public final float avgKmh;
    public final int climbM;
    /// -1 when the ride has no lean data.
    public final int maxLeanDeg;
    public final int points;

    public Summary(long id, long endSec, double meters, long movingMs, float maxKmh, float avgKmh, int climbM,
                   int maxLeanDeg, int points)
    {
      this.id = id;
      this.endSec = endSec;
      this.meters = meters;
      this.movingMs = movingMs;
      this.maxKmh = maxKmh;
      this.avgKmh = avgKmh;
      this.climbM = climbM;
      this.maxLeanDeg = maxLeanDeg;
      this.points = points;
    }
  }

  public static final class RidesList
  {
    public final Totals week;
    public final Totals month;
    public final Totals all;
    public final List<Summary> rides;

    public RidesList(Totals week, Totals month, Totals all, List<Summary> rides)
    {
      this.week = week;
      this.month = month;
      this.all = all;
      this.rides = rides;
    }
  }

  /// The track of one ride. {@link #ele} is null when no altitude was recorded.
  public static final class Track
  {
    public final long id;
    public final double[] lat;
    public final double[] lon;
    public final long[] sec;
    public final double[] ele;
    public final int[] speedChart;
    public final int[] altChart;

    public Track(long id, double[] lat, double[] lon, long[] sec, double[] ele, int[] speedChart, int[] altChart)
    {
      this.id = id;
      this.lat = lat;
      this.lon = lon;
      this.sec = sec;
      this.ele = ele;
      this.speedChart = speedChart;
      this.altChart = altChart;
    }

    public int size()
    {
      return lat.length;
    }
  }

  public static final class TripPart
  {
    public final long id;
    public final int seq;
    public final int total;
    public final boolean hasEle;
    /// Quads of absolute then delta coded values: lat e6, lon e6, seconds, altitude in decimetres.
    public final int[] d;
    public final int[] speedChart;
    public final int[] altChart;

    TripPart(long id, int seq, int total, boolean hasEle, int[] d, int[] speedChart, int[] altChart)
    {
      this.id = id;
      this.seq = seq;
      this.total = total;
      this.hasEle = hasEle;
      this.d = d;
      this.speedChart = speedChart;
      this.altChart = altChart;
    }
  }

  public static final class TripErr
  {
    public final long id;
    public final String reason;

    public TripErr(long id, String reason)
    {
      this.id = id;
      this.reason = reason;
    }
  }

  // ---- bike position

  public static Message bikePos(BikePos p)
  {
    Map<String, Object> o = new LinkedHashMap<>();
    o.put("lat", Math.round(p.lat * 1e6) / 1e6);
    o.put("lon", Math.round(p.lon * 1e6) / 1e6);
    o.put("acc", p.accuracyM);
    o.put("t", p.fixTime);
    o.put("parked", p.parked);
    return Message.json(Protocol.BIKE_POS, Json.write(o));
  }

  public static BikePos parseBikePos(Message m) throws ProtocolException
  {
    Map<String, Object> o = object(m, Protocol.BIKE_POS);
    double lat = Json.getDouble(o, "lat", 999);
    double lon = Json.getDouble(o, "lon", 999);
    if (Math.abs(lat) > 90 || Math.abs(lon) > 180)
      throw new ProtocolException("bad bike position");
    return new BikePos(lat, lon, Json.getInt(o, "acc", -1), Json.getLong(o, "t", 0), Json.getBoolean(o, "parked", false));
  }

  // ---- ride list

  public static Message tripsReq(int limit)
  {
    Map<String, Object> o = new LinkedHashMap<>();
    o.put("limit", limit);
    return Message.json(Protocol.TRIPS_REQ, Json.write(o));
  }

  public static int parseTripsReq(Message m) throws ProtocolException
  {
    return Math.max(1, Math.min(100, Json.getInt(object(m, Protocol.TRIPS_REQ), "limit", 30)));
  }

  public static Message tripsList(RidesList l)
  {
    Map<String, Object> o = new LinkedHashMap<>();
    o.put("week", totals(l.week));
    o.put("month", totals(l.month));
    o.put("all", totals(l.all));
    List<Object> rides = new ArrayList<>();
    for (Summary s : l.rides)
    {
      Map<String, Object> r = new LinkedHashMap<>();
      r.put("id", s.id);
      r.put("end", s.endSec);
      r.put("m", Math.round(s.meters));
      r.put("mov", s.movingMs);
      r.put("max", Math.round(s.maxKmh * 10) / 10.0);
      r.put("avg", Math.round(s.avgKmh * 10) / 10.0);
      r.put("climb", s.climbM);
      r.put("lean", s.maxLeanDeg);
      r.put("pts", s.points);
      rides.add(r);
    }
    o.put("rides", rides);
    return Message.json(Protocol.TRIPS_LIST, Json.write(o));
  }

  public static RidesList parseTripsList(Message m) throws ProtocolException
  {
    Map<String, Object> o = object(m, Protocol.TRIPS_LIST);
    List<Summary> rides = new ArrayList<>();
    Object list = o.get("rides");
    if (list instanceof List)
    {
      for (Object item : (List<?>) list)
      {
        if (!(item instanceof Map))
          throw new ProtocolException("bad ride");
        @SuppressWarnings("unchecked")
        Map<String, Object> r = (Map<String, Object>) item;
        rides.add(new Summary(Json.getLong(r, "id", 0), Json.getLong(r, "end", 0), Json.getDouble(r, "m", 0),
                              Json.getLong(r, "mov", 0), (float) Json.getDouble(r, "max", 0),
                              (float) Json.getDouble(r, "avg", 0), Json.getInt(r, "climb", 0),
                              Json.getInt(r, "lean", -1), Json.getInt(r, "pts", 0)));
      }
    }
    return new RidesList(totals(o.get("week")), totals(o.get("month")), totals(o.get("all")), rides);
  }

  private static Map<String, Object> totals(Totals t)
  {
    Map<String, Object> o = new LinkedHashMap<>();
    o.put("m", Math.round(t.meters));
    o.put("n", t.count);
    o.put("dur", t.durationMs);
    return o;
  }

  @SuppressWarnings("unchecked")
  private static Totals totals(Object v)
  {
    if (!(v instanceof Map))
      return new Totals(0, 0, 0);
    Map<String, Object> o = (Map<String, Object>) v;
    return new Totals(Json.getDouble(o, "m", 0), Json.getInt(o, "n", 0), Json.getLong(o, "dur", 0));
  }

  // ---- one ride

  public static Message tripReq(long id)
  {
    return idMessage(Protocol.TRIP_REQ, id);
  }

  public static long parseTripReq(Message m) throws ProtocolException
  {
    return Json.getLong(object(m, Protocol.TRIP_REQ), "id", 0);
  }

  public static Message tripCancel(long id)
  {
    return idMessage(Protocol.TRIP_CANCEL, id);
  }

  public static long parseTripCancel(Message m) throws ProtocolException
  {
    return Json.getLong(object(m, Protocol.TRIP_CANCEL), "id", 0);
  }

  public static Message tripErr(TripErr e)
  {
    Map<String, Object> o = new LinkedHashMap<>();
    o.put("id", e.id);
    o.put("why", e.reason);
    return Message.json(Protocol.TRIP_ERR, Json.write(o));
  }

  public static TripErr parseTripErr(Message m) throws ProtocolException
  {
    Map<String, Object> o = object(m, Protocol.TRIP_ERR);
    return new TripErr(Json.getLong(o, "id", 0), Json.getString(o, "why", ""));
  }

  private static Message idMessage(int type, long id)
  {
    Map<String, Object> o = new LinkedHashMap<>();
    o.put("id", id);
    return Message.json(type, Json.write(o));
  }

  /// Splits a track into parts of at most {@link #POINTS_PER_PART} points. Each part starts with absolute values,
  /// so a part can be decoded alone. The charts ride in the first part.
  public static List<Message> tripParts(Track t)
  {
    int total = Math.max(1, (t.size() + POINTS_PER_PART - 1) / POINTS_PER_PART);
    List<Message> out = new ArrayList<>();
    for (int seq = 0; seq < total; seq++)
    {
      int from = seq * POINTS_PER_PART;
      int to = Math.min(t.size(), from + POINTS_PER_PART);
      List<Object> d = new ArrayList<>();
      long pLat = 0;
      long pLon = 0;
      long pSec = 0;
      long pAlt = 0;
      for (int i = from; i < to; i++)
      {
        long la = Math.round(t.lat[i] * 1e6);
        long lo = Math.round(t.lon[i] * 1e6);
        long alt = t.ele == null ? 0 : Math.round(t.ele[i] * 10);
        d.add(la - pLat);
        d.add(lo - pLon);
        d.add(t.sec[i] - pSec);
        d.add(alt - pAlt);
        pLat = la;
        pLon = lo;
        pSec = t.sec[i];
        pAlt = alt;
      }
      Map<String, Object> o = new LinkedHashMap<>();
      o.put("id", t.id);
      o.put("seq", seq);
      o.put("total", total);
      o.put("ele", t.ele != null);
      o.put("d", d);
      if (seq == 0)
      {
        o.put("sp", ints(t.speedChart));
        o.put("al", ints(t.altChart));
      }
      out.add(Message.json(Protocol.TRIP_PART, Json.write(o)));
    }
    return out;
  }

  public static TripPart parseTripPart(Message m) throws ProtocolException
  {
    Map<String, Object> o = object(m, Protocol.TRIP_PART);
    int seq = Json.getInt(o, "seq", -1);
    int total = Json.getInt(o, "total", 0);
    if (seq < 0 || total < 1 || seq >= total)
      throw new ProtocolException("bad trip part " + seq + "/" + total);
    int[] d = intArray(o.get("d"));
    if (d.length % 4 != 0)
      throw new ProtocolException("bad trip points");
    return new TripPart(Json.getLong(o, "id", 0), seq, total, Json.getBoolean(o, "ele", false), d,
                        intArray(o.get("sp")), intArray(o.get("al")));
  }

  /// Joins all parts of one ride, in any order. Throws when parts are missing or from another ride.
  public static Track assemble(List<TripPart> parts) throws ProtocolException
  {
    if (parts.isEmpty())
      throw new ProtocolException("no parts");
    int total = parts.get(0).total;
    TripPart[] byseq = new TripPart[total];
    for (TripPart p : parts)
    {
      if (p.id != parts.get(0).id || p.total != total)
        throw new ProtocolException("parts of different rides");
      byseq[p.seq] = p;
    }
    int n = 0;
    for (TripPart p : byseq)
    {
      if (p == null)
        throw new ProtocolException("missing part");
      n += p.d.length / 4;
    }
    double[] lat = new double[n];
    double[] lon = new double[n];
    long[] sec = new long[n];
    boolean hasEle = byseq[0].hasEle;
    double[] ele = hasEle ? new double[n] : null;
    int k = 0;
    for (TripPart p : byseq)
    {
      long la = 0;
      long lo = 0;
      long s = 0;
      long alt = 0;
      for (int i = 0; i < p.d.length; i += 4, k++)
      {
        la += p.d[i];
        lo += p.d[i + 1];
        s += p.d[i + 2];
        alt += p.d[i + 3];
        lat[k] = la / 1e6;
        lon[k] = lo / 1e6;
        sec[k] = s;
        if (hasEle)
          ele[k] = alt / 10.0;
      }
    }
    return new Track(parts.get(0).id, lat, lon, sec, ele, byseq[0].speedChart, byseq[0].altChart);
  }

  /// At most {@link #CHART_POINTS} evenly spaced values of a per-second series.
  public static int[] decimate(float[] series)
  {
    int n = Math.min(series.length, CHART_POINTS);
    int[] out = new int[n];
    for (int i = 0; i < n; i++)
    {
      float v = series[n == 1 ? 0 : (int) ((long) i * (series.length - 1) / (n - 1))];
      out[i] = Float.isNaN(v) ? 0 : Math.round(v);
    }
    return out;
  }

  private static List<Object> ints(int[] a)
  {
    List<Object> l = new ArrayList<>();
    if (a != null)
      for (int v : a)
        l.add(v);
    return l;
  }

  private static int[] intArray(Object v) throws ProtocolException
  {
    if (v == null)
      return new int[0];
    if (!(v instanceof List))
      throw new ProtocolException("expected an array");
    List<?> l = (List<?>) v;
    int[] out = new int[l.size()];
    for (int i = 0; i < out.length; i++)
    {
      Object x = l.get(i);
      if (!(x instanceof Number))
        throw new ProtocolException("expected a number");
      out[i] = ((Number) x).intValue();
    }
    return out;
  }

  private static Map<String, Object> object(Message m, int type) throws ProtocolException
  {
    if (m.type != type)
      throw new ProtocolException("expected " + Protocol.typeName(type) + ", got " + m);
    return Json.parseObject(m.text());
  }
}
