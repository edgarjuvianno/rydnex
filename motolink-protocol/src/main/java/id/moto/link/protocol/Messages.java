package id.moto.link.protocol;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/// Typed builders and parsers for the protocol messages.
public final class Messages
{
  private Messages() {}

  /// Sent by both sides right after the link is up. A different {@link #version} means one app needs an update.
  public static final class Hello
  {
    public final int version;
    /// See {@link Protocol#MINOR}.
    public final int minor;
    public final String app;
    public final String name;
    /// Pairing PIN the rider typed on the phone; empty once paired, and from LINK apps older than 1.6.
    public final String pin;

    public Hello(int version, String app, String name)
    {
      this(version, 0, app, name, "");
    }

    public Hello(int version, int minor, String app, String name, String pin)
    {
      this.version = version;
      this.minor = minor;
      this.app = app;
      this.name = name;
      this.pin = pin;
    }
  }

  public static final class Battery
  {
    public final int level;
    public final boolean charging;
    /// Mobile signal bars 0..4, or -1 when unknown (no SIM, or a LINK app older than 1.2).
    public final int signal;
    /// Mobile network label such as "4G" or "5G"; empty when unknown.
    public final String net;

    public Battery(int level, boolean charging, int signal, String net)
    {
      this.level = level;
      this.charging = charging;
      this.signal = signal;
      this.net = net;
    }
  }

  /// A phone notification. {@link #id} is the phone's notification key; an update reuses it.
  public static final class Notif
  {
    public final String id;
    public final String app;
    public final String title;
    public final String text;
    /// Post time, epoch seconds.
    public final long time;
    /// Hex icon hash, empty when the phone sent none.
    public final String icon;

    public Notif(String id, String app, String title, String text, long time, String icon)
    {
      this.id = id;
      this.app = app;
      this.title = title;
      this.text = text;
      this.time = time;
      this.icon = icon;
    }
  }

  public static final class Call
  {
    public static final String RINGING = "ringing";
    public static final String IDLE = "idle";

    public final String state;
    public final String name;
    public final String app;

    public Call(String state, String name, String app)
    {
      this.state = state;
      this.name = name;
      this.app = app;
    }

    public boolean isRinging()
    {
      return RINGING.equals(state);
    }
  }

  public static final class Icon
  {
    public final String hash;
    public final byte[] png;

    public Icon(String hash, byte[] png)
    {
      this.hash = hash;
      this.png = png;
    }
  }

  /// A place shared on the phone. The phone queues it until Moto Nav acknowledges its {@link #id}.
  public static final class Place
  {
    public static final String NAVIGATE = "navigate";
    public static final String SHOW = "show";
    public static final String SAVE = "save";

    public final String id;
    public final String name;
    public final String addr;
    public final double lat;
    public final double lon;
    /// False when the coordinates are only the map centre of the shared link.
    public final boolean exact;
    public final String action;

    public Place(String id, String name, String addr, double lat, double lon, boolean exact, String action)
    {
      this.id = id;
      this.name = name;
      this.addr = addr;
      this.lat = lat;
      this.lon = lon;
      this.exact = exact;
      this.action = action;
    }
  }

  /// A trip sent from the phone, already parsed from GPX there: start first, destination last.
  public static final class Trip
  {
    public final String id;
    public final String name;
    public final List<Gpx.Point> points;
    /// Flat [lat0, lon0, ...] for the map.
    public final double[] line;
    public final double meters;

    public Trip(String id, String name, List<Gpx.Point> points, double[] line, double meters)
    {
      this.id = id;
      this.name = name;
      this.points = points;
      this.line = line;
      this.meters = meters;
    }
  }

  /// Forecast for the phone's position. Codes are WMO weather codes.
  public static final class Weather
  {
    public static final class Hour
    {
      /// Local hour of day, 0-23.
      public final int hour;
      public final int code;
      /// Precipitation probability, percent.
      public final int pop;
      /// Precipitation, mm.
      public final double mm;
      public final int temp;

      public Hour(int hour, int code, int pop, double mm, int temp)
      {
        this.hour = hour;
        this.code = code;
        this.pop = pop;
        this.mm = mm;
        this.temp = temp;
      }
    }

    public final String city;
    public final int code;
    public final int temp;
    public final int hi;
    public final int lo;
    /// When the forecast was fetched, epoch seconds.
    public final long time;
    /// The coming hours, starting with the current one.
    public final List<Hour> hours;

    public Weather(String city, int code, int temp, int hi, int lo, long time, List<Hour> hours)
    {
      this.city = city;
      this.code = code;
      this.temp = temp;
      this.hi = hi;
      this.lo = lo;
      this.time = time;
      this.hours = hours;
    }
  }

  public static final class TrafficReq
  {
    public final String id;
    public final double lat;
    public final double lon;
    public final int zoom;

    public TrafficReq(String id, double lat, double lon, int zoom)
    {
      this.id = id;
      this.lat = lat;
      this.lon = lon;
      this.zoom = zoom;
    }
  }

  public static final class TrafficRes
  {
    public final String id;
    public final String status;
    public final String data;

    public TrafficRes(String id, String status, String data)
    {
      this.id = id;
      this.status = status;
      this.data = data;
    }
  }

  public static final class IncidentsReq
  {
    public final String id;
    public final double minLon;
    public final double minLat;
    public final double maxLon;
    public final double maxLat;
    /// BCP-47 language tag for incident descriptions ("" = server default).
    public final String language;

    public IncidentsReq(String id, double minLon, double minLat, double maxLon, double maxLat, String language)
    {
      this.id = id;
      this.minLon = minLon;
      this.minLat = minLat;
      this.maxLon = maxLon;
      this.maxLat = maxLat;
      this.language = language == null ? "" : language;
    }
  }

  public static final class IncidentsRes
  {
    public final String id;
    public final String status;
    public final String data;

    public IncidentsRes(String id, String status, String data)
    {
      this.id = id;
      this.status = status;
      this.data = data;
    }
  }

  public static Message hello(String app, String name)
  {
    return hello(app, name, "");
  }

  /// @param pin the pairing PIN typed by the rider, or empty when already paired.
  public static Message hello(String app, String name, String pin)
  {
    Map<String, Object> o = new LinkedHashMap<>();
    o.put("v", Protocol.VERSION);
    o.put("m", Protocol.MINOR);
    o.put("app", app);
    o.put("name", name);
    if (!pin.isEmpty())
      o.put("pin", pin);
    return Message.json(Protocol.HELLO, Json.write(o));
  }

  /// Head unit → phone: the pairing PIN was wrong. {@code triesLeft} 0 means pairing closed on the head unit.
  public static Message pairRefused(int triesLeft)
  {
    return Message.json(Protocol.PAIR_REFUSED, "{\"left\":" + triesLeft + "}");
  }

  public static Message forgotten()
  {
    return Message.json(Protocol.FORGOTTEN, "{}");
  }

  public static int parsePairRefused(Message m) throws ProtocolException
  {
    return Json.getInt(object(m, Protocol.PAIR_REFUSED), "left", 0);
  }

  public static Hello parseHello(Message m) throws ProtocolException
  {
    Map<String, Object> o = object(m, Protocol.HELLO);
    int v = Json.getInt(o, "v", -1);
    if (v < 0)
      throw new ProtocolException("hello without version");
    return new Hello(v, Json.getInt(o, "m", 0), Json.getString(o, "app", ""), Json.getString(o, "name", ""),
                     Json.getString(o, "pin", ""));
  }

  public static Message battery(int level, boolean charging)
  {
    return battery(level, charging, -1, "");
  }

  /// Signal and network are optional fields, so older peers ignore them and newer ones read -1 / "" when absent.
  public static Message battery(int level, boolean charging, int signal, String net)
  {
    Map<String, Object> o = new LinkedHashMap<>();
    o.put("level", level);
    o.put("charging", charging);
    if (signal >= 0)
      o.put("signal", signal);
    if (!net.isEmpty())
      o.put("net", net);
    return Message.json(Protocol.BATTERY, Json.write(o));
  }

  public static Battery parseBattery(Message m) throws ProtocolException
  {
    Map<String, Object> o = object(m, Protocol.BATTERY);
    int level = Json.getInt(o, "level", -1);
    if (level < 0 || level > 100)
      throw new ProtocolException("bad battery level " + level);
    int signal = Json.getInt(o, "signal", -1);
    return new Battery(level, Json.getBoolean(o, "charging", false), signal >= 0 && signal <= 4 ? signal : -1,
                       Json.getString(o, "net", ""));
  }

  public static Message notif(Notif n)
  {
    Map<String, Object> o = new LinkedHashMap<>();
    o.put("id", n.id);
    o.put("app", n.app);
    o.put("title", n.title);
    o.put("text", n.text);
    o.put("t", n.time);
    if (!n.icon.isEmpty())
      o.put("icon", n.icon);
    return Message.json(Protocol.NOTIF, Json.write(o));
  }

  public static Notif parseNotif(Message m) throws ProtocolException
  {
    Map<String, Object> o = object(m, Protocol.NOTIF);
    String id = Json.getString(o, "id", "");
    if (id.isEmpty())
      throw new ProtocolException("notif without id");
    return new Notif(id, Json.getString(o, "app", ""), Json.getString(o, "title", ""), Json.getString(o, "text", ""),
                     Json.getLong(o, "t", 0), Json.getString(o, "icon", ""));
  }

  public static Message notifRemoved(String id)
  {
    return Message.json(Protocol.NOTIF_REMOVED, Json.write(Collections.singletonMap("id", id)));
  }

  public static String parseNotifRemoved(Message m) throws ProtocolException
  {
    String id = Json.getString(object(m, Protocol.NOTIF_REMOVED), "id", "");
    if (id.isEmpty())
      throw new ProtocolException("notif_removed without id");
    return id;
  }

  public static Message notifClear(List<String> ids)
  {
    return Message.json(Protocol.NOTIF_CLEAR, Json.write(Collections.singletonMap("ids", ids)));
  }

  public static List<String> parseNotifClear(Message m) throws ProtocolException
  {
    Object ids = object(m, Protocol.NOTIF_CLEAR).get("ids");
    List<String> out = new ArrayList<>();
    if (ids instanceof List)
      for (Object id : (List<?>) ids)
        if (id instanceof String && !((String) id).isEmpty())
          out.add((String) id);
    return out;
  }

  public static Message iconRequest(String hash)
  {
    return Message.json(Protocol.ICON_REQ, Json.write(Collections.singletonMap("icon", hash)));
  }

  public static String parseIconRequest(Message m) throws ProtocolException
  {
    String hash = Json.getString(object(m, Protocol.ICON_REQ), "icon", "");
    if (!isIconHash(hash))
      throw new ProtocolException("bad icon hash " + hash);
    return hash;
  }

  /// Binary payload: the raw hash bytes, then the PNG.
  public static Message icon(String hash, byte[] png)
  {
    byte[] h = unhex(hash);
    byte[] payload = new byte[h.length + png.length];
    System.arraycopy(h, 0, payload, 0, h.length);
    System.arraycopy(png, 0, payload, h.length, png.length);
    return new Message(Protocol.ICON, payload);
  }

  public static Icon parseIcon(Message m) throws ProtocolException
  {
    if (m.type != Protocol.ICON)
      throw new ProtocolException("expected icon, got " + m);
    int n = Protocol.ICON_HASH_BYTES;
    if (m.payload.length <= n)
      throw new ProtocolException("icon without image");
    return new Icon(hex(Arrays.copyOf(m.payload, n)), Arrays.copyOfRange(m.payload, n, m.payload.length));
  }

  public static Message call(Call c)
  {
    Map<String, Object> o = new LinkedHashMap<>();
    o.put("state", c.state);
    if (c.isRinging())
    {
      o.put("name", c.name);
      o.put("app", c.app);
    }
    return Message.json(Protocol.CALL, Json.write(o));
  }

  public static Call parseCall(Message m) throws ProtocolException
  {
    Map<String, Object> o = object(m, Protocol.CALL);
    String state = Json.getString(o, "state", "");
    if (state.isEmpty())
      throw new ProtocolException("call without state");
    return new Call(state, Json.getString(o, "name", ""), Json.getString(o, "app", ""));
  }

  /// Icon hash: the first {@link Protocol#ICON_HASH_BYTES} bytes of SHA-256 over {@code key}, in lower-case hex.
  /// The phone keys it on package and version, so an app update brings a fresh icon.
  public static String iconHash(String key)
  {
    try
    {
      byte[] d = MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
      return hex(Arrays.copyOf(d, Protocol.ICON_HASH_BYTES));
    }
    catch (NoSuchAlgorithmException e)
    {
      throw new IllegalStateException(e);
    }
  }

  public static boolean isIconHash(String s)
  {
    if (s.length() != Protocol.ICON_HASH_BYTES * 2)
      return false;
    for (int i = 0; i < s.length(); ++i)
      if (Character.digit(s.charAt(i), 16) < 0 || Character.isUpperCase(s.charAt(i)))
        return false;
    return true;
  }

  private static String hex(byte[] b)
  {
    StringBuilder sb = new StringBuilder(b.length * 2);
    for (byte x : b)
      sb.append(Character.forDigit((x >> 4) & 0xF, 16)).append(Character.forDigit(x & 0xF, 16));
    return sb.toString();
  }

  private static byte[] unhex(String s)
  {
    if (!isIconHash(s))
      throw new IllegalArgumentException("bad icon hash " + s);
    byte[] b = new byte[s.length() / 2];
    for (int i = 0; i < b.length; ++i)
      b[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16);
    return b;
  }

  public static Message place(Place p)
  {
    Map<String, Object> o = new LinkedHashMap<>();
    o.put("id", p.id);
    o.put("name", p.name);
    o.put("addr", p.addr);
    o.put("lat", p.lat);
    o.put("lon", p.lon);
    o.put("exact", p.exact);
    o.put("action", p.action);
    return Message.json(Protocol.PLACE, Json.write(o));
  }

  public static Place parsePlace(Message m) throws ProtocolException
  {
    Map<String, Object> o = object(m, Protocol.PLACE);
    String id = Json.getString(o, "id", "");
    double lat = Json.getDouble(o, "lat", Double.NaN);
    double lon = Json.getDouble(o, "lon", Double.NaN);
    if (id.isEmpty() || !(lat >= -90 && lat <= 90) || !(lon >= -180 && lon <= 180))
      throw new ProtocolException("bad place " + m.text());
    String action = Json.getString(o, "action", Place.SHOW);
    if (!action.equals(Place.NAVIGATE) && !action.equals(Place.SAVE))
      action = Place.SHOW;
    return new Place(id, Json.getString(o, "name", ""), Json.getString(o, "addr", ""), lat, lon,
                     Json.getBoolean(o, "exact", true), action);
  }

  public static final class Ack
  {
    public final String id;
    public final boolean ok;
    public final String error;

    public Ack(String id, boolean ok, String error)
    {
      this.id = id == null ? "" : id;
      this.ok = ok;
      this.error = error == null ? "" : error;
    }
  }

  private static Message ackMessage(int type, String id, boolean ok, String error)
  {
    Map<String, Object> o = new LinkedHashMap<>();
    o.put("id", id);
    o.put("ok", ok);
    if (error != null && !error.isEmpty())
      o.put("err", error);
    return Message.json(type, Json.write(o));
  }

  private static Ack parseAckFull(Message m, int type, String label) throws ProtocolException
  {
    Map<String, Object> o = object(m, type);
    String id = Json.getString(o, "id", "");
    if (id.isEmpty())
      throw new ProtocolException(label + " without id");
    return new Ack(id, Json.getBoolean(o, "ok", true), Json.getString(o, "err", ""));
  }

  public static Message placeAck(String id)
  {
    return Message.json(Protocol.PLACE_ACK, Json.write(Collections.singletonMap("id", id)));
  }

  public static Message placeAck(String id, boolean ok, String error)
  {
    return ackMessage(Protocol.PLACE_ACK, id, ok, error);
  }

  public static String parsePlaceAck(Message m) throws ProtocolException
  {
    String id = Json.getString(object(m, Protocol.PLACE_ACK), "id", "");
    if (id.isEmpty())
      throw new ProtocolException("place_ack without id");
    return id;
  }

  public static Ack parsePlaceAckFull(Message m) throws ProtocolException
  {
    return parseAckFull(m, Protocol.PLACE_ACK, "place_ack");
  }

  public static Message weather(Weather w)
  {
    Map<String, Object> o = new LinkedHashMap<>();
    o.put("city", w.city);
    o.put("code", w.code);
    o.put("temp", w.temp);
    o.put("hi", w.hi);
    o.put("lo", w.lo);
    o.put("t", w.time);
    List<Object> hours = new ArrayList<>();
    for (Weather.Hour h : w.hours)
    {
      Map<String, Object> ho = new LinkedHashMap<>();
      ho.put("h", h.hour);
      ho.put("code", h.code);
      ho.put("pop", h.pop);
      ho.put("mm", h.mm);
      ho.put("temp", h.temp);
      hours.add(ho);
    }
    o.put("hours", hours);
    return Message.json(Protocol.WEATHER, Json.write(o));
  }

  public static Weather parseWeather(Message m) throws ProtocolException
  {
    return parseWeather(object(m, Protocol.WEATHER));
  }

  /// Also reads a weather payload stored as text, e.g. to show the last forecast after a restart.
  public static Weather parseWeather(String json) throws ProtocolException
  {
    return parseWeather(Json.parseObject(json));
  }

  @SuppressWarnings("unchecked")
  private static Weather parseWeather(Map<String, Object> o) throws ProtocolException
  {
    long time = Json.getLong(o, "t", 0);
    if (time <= 0 || !(o.get("code") instanceof Number))
      throw new ProtocolException("weather without time or code");
    List<Weather.Hour> hours = new ArrayList<>();
    if (o.get("hours") instanceof List<?> list)
      for (Object item : list)
        if (item instanceof Map)
        {
          Map<String, Object> h = (Map<String, Object>) item;
          hours.add(new Weather.Hour(Json.getInt(h, "h", 0), Json.getInt(h, "code", 0), Json.getInt(h, "pop", 0),
                                     Json.getDouble(h, "mm", 0), Json.getInt(h, "temp", 0)));
        }
    return new Weather(Json.getString(o, "city", ""), Json.getInt(o, "code", 0), Json.getInt(o, "temp", 0),
                       Json.getInt(o, "hi", Integer.MIN_VALUE), Json.getInt(o, "lo", Integer.MIN_VALUE), time, hours);
  }

  /// Head unit → phone: start or stop ringing.
  public static Message find(boolean ring)
  {
    return Message.json(Protocol.FIND, Json.write(Collections.singletonMap("ring", ring)));
  }

  /// Phone → head unit: ringing stopped on the phone (found, or timed out).
  public static Message findState(boolean ring)
  {
    return Message.json(Protocol.FIND_STATE, Json.write(Collections.singletonMap("ring", ring)));
  }

  /// The ring flag of a find or find_state message.
  public static boolean parseRing(Message m) throws ProtocolException
  {
    if (m.type != Protocol.FIND && m.type != Protocol.FIND_STATE)
      throw new ProtocolException("not a find message: " + m);
    Map<String, Object> o = Json.parseObject(m.text());
    if (!(o.get("ring") instanceof Boolean))
      throw new ProtocolException("find without ring");
    return (Boolean) o.get("ring");
  }

  /// Liveness check from the phone; the head unit answers with {@link #pong} carrying the same time.
  public static Message ping(long time)
  {
    return Message.json(Protocol.PING, "{\"t\":" + time + "}");
  }

  public static Message pong(long time)
  {
    return Message.json(Protocol.PONG, "{\"t\":" + time + "}");
  }

  public static long parseTime(Message m) throws ProtocolException
  {
    if (m.type != Protocol.PING && m.type != Protocol.PONG)
      throw new ProtocolException("not a ping/pong: " + m);
    return Json.getLong(Json.parseObject(m.text()), "t", 0);
  }

  /// The line is simplified further until the message fits {@link Protocol#MAX_MESSAGE}.
  public static Message trip(Trip t)
  {
    double[] line = t.line;
    double tolerance = Gpx.LINE_TOLERANCE_M;
    while (true)
    {
      Message m = trip(t, line);
      if (m.payload.length <= Protocol.MAX_MESSAGE || line.length <= 4)
        return m;
      tolerance *= 2;
      line = Geo.simplify(t.line, tolerance);
    }
  }

  private static Message trip(Trip t, double[] line)
  {
    List<Object> pts = new ArrayList<>();
    for (Gpx.Point p : t.points)
    {
      Map<String, Object> po = new LinkedHashMap<>();
      po.put("n", cut(p.name, Protocol.MAX_TITLE));
      po.put("la", Math.round(p.lat * 1e6) / 1e6);
      po.put("lo", Math.round(p.lon * 1e6) / 1e6);
      if (p.via)
        po.put("v", true);
      if (p.type != StopType.STOP)
        po.put("k", p.type.code);
      pts.add(po);
    }
    Map<String, Object> o = new LinkedHashMap<>();
    o.put("id", t.id);
    o.put("name", cut(t.name, Protocol.MAX_TITLE));
    o.put("m", Math.round(t.meters));
    o.put("pts", pts);
    o.put("line", Polyline.encode(line));
    return Message.json(Protocol.TRIP, Json.write(o));
  }

  @SuppressWarnings("unchecked")
  public static Trip parseTrip(Message m) throws ProtocolException
  {
    Map<String, Object> o = object(m, Protocol.TRIP);
    String id = Json.getString(o, "id", "");
    if (id.isEmpty())
      throw new ProtocolException("trip without id");
    List<Gpx.Point> points = new ArrayList<>();
    if (o.get("pts") instanceof List<?> list)
      for (Object item : list)
      {
        if (!(item instanceof Map))
          throw new ProtocolException("bad trip point");
        Map<String, Object> p = (Map<String, Object>) item;
        double lat = Json.getDouble(p, "la", Double.NaN);
        double lon = Json.getDouble(p, "lo", Double.NaN);
        if (!(lat >= -90 && lat <= 90) || !(lon >= -180 && lon <= 180))
          throw new ProtocolException("bad trip point");
        points.add(new Gpx.Point(Json.getString(p, "n", ""), lat, lon, Json.getBoolean(p, "v", false),
                                 StopType.fromCode(Json.getString(p, "k", ""))));
      }
    if (points.size() < 2 || points.size() > Gpx.MAX_STOPS)
      throw new ProtocolException("trip with " + points.size() + " points");
    double[] line = Polyline.decode(Json.getString(o, "line", ""));
    return new Trip(id, Json.getString(o, "name", ""), points, line, Json.getDouble(o, "m", Geo.lengthMeters(line)));
  }

  public static Message tripAck(String id)
  {
    return Message.json(Protocol.TRIP_ACK, Json.write(Collections.singletonMap("id", id)));
  }

  public static Message tripAck(String id, boolean ok, String error)
  {
    return ackMessage(Protocol.TRIP_ACK, id, ok, error);
  }

  public static String parseTripAck(Message m) throws ProtocolException
  {
    String id = Json.getString(object(m, Protocol.TRIP_ACK), "id", "");
    if (id.isEmpty())
      throw new ProtocolException("trip_ack without id");
    return id;
  }

  public static Ack parseTripAckFull(Message m) throws ProtocolException
  {
    return parseAckFull(m, Protocol.TRIP_ACK, "trip_ack");
  }

  public static Message trafficReq(String id, double lat, double lon, int zoom)
  {
    Map<String, Object> o = new LinkedHashMap<>();
    o.put("id", id);
    o.put("lat", lat);
    o.put("lon", lon);
    o.put("zoom", zoom);
    return Message.json(Protocol.TRAFFIC_REQ, Json.write(o));
  }

  public static TrafficReq parseTrafficReq(Message m) throws ProtocolException
  {
    Map<String, Object> o = object(m, Protocol.TRAFFIC_REQ);
    String id = Json.getString(o, "id", "");
    double lat = Json.getDouble(o, "lat", Double.NaN);
    double lon = Json.getDouble(o, "lon", Double.NaN);
    int zoom = Math.max(0, Math.min(22, Json.getInt(o, "zoom", 12)));
    if (id.isEmpty() || !(lat >= -90 && lat <= 90) || !(lon >= -180 && lon <= 180))
      throw new ProtocolException("bad traffic_req " + m.text());
    return new TrafficReq(id, lat, lon, zoom);
  }

  public static final class WeatherReq
  {
    public final double lat;
    public final double lon;

    public WeatherReq(double lat, double lon)
    {
      this.lat = lat;
      this.lon = lon;
    }
  }

  public static Message weatherReq(double lat, double lon)
  {
    Map<String, Object> o = new LinkedHashMap<>();
    o.put("lat", Math.round(lat * 100.0) / 100.0);
    o.put("lon", Math.round(lon * 100.0) / 100.0);
    return Message.json(Protocol.WEATHER_REQ, Json.write(o));
  }

  public static WeatherReq parseWeatherReq(Message m) throws ProtocolException
  {
    Map<String, Object> o = object(m, Protocol.WEATHER_REQ);
    double lat = Json.getDouble(o, "lat", Double.NaN);
    double lon = Json.getDouble(o, "lon", Double.NaN);
    if (!Double.isFinite(lat) || !Double.isFinite(lon) || lat < -90 || lat > 90 || lon < -180 || lon > 180
        || (Math.abs(lat) < 1e-4 && Math.abs(lon) < 1e-4))
      throw new ProtocolException("bad weather_req coords");
    return new WeatherReq(lat, lon);
  }

  public static final class NavTurn
  {
    public final boolean active;
    public final String dir;
    public final int exit;
    public final int distMeters;
    public final String street;
    public final int remMeters;
    public final int remSeconds;

    public NavTurn(boolean active, String dir, int exit, int distMeters, String street, int remMeters, int remSeconds)
    {
      this.active = active;
      this.dir = dir == null ? "STRAIGHT" : dir;
      this.exit = Math.max(0, Math.min(12, exit));
      this.distMeters = Math.max(0, distMeters);
      this.street = street == null ? "" : street;
      this.remMeters = Math.max(0, remMeters);
      this.remSeconds = Math.max(0, remSeconds);
    }
  }

  public static Message navTurn(NavTurn t)
  {
    if (!t.active)
      return navTurnClear();
    Map<String, Object> o = new LinkedHashMap<>();
    o.put("on", true);
    o.put("d", t.dir);
    o.put("ex", t.exit);
    o.put("m", t.distMeters);
    o.put("st", cut(t.street, Protocol.MAX_TITLE));
    o.put("rm", t.remMeters);
    o.put("rs", t.remSeconds);
    return Message.json(Protocol.NAV_TURN, Json.write(o));
  }

  public static Message navTurnClear()
  {
    Map<String, Object> o = new LinkedHashMap<>();
    o.put("on", false);
    return Message.json(Protocol.NAV_TURN, Json.write(o));
  }

  public static NavTurn parseNavTurn(Message m) throws ProtocolException
  {
    Map<String, Object> o = object(m, Protocol.NAV_TURN);
    boolean active = Boolean.TRUE.equals(o.get("on"));
    if (!active)
      return new NavTurn(false, "STRAIGHT", 0, 0, "", 0, 0);
    String dir = Json.getString(o, "d", "STRAIGHT");
    int exit = Math.max(0, Math.min(12, Json.getInt(o, "ex", 0)));
    int distM = Math.max(0, Json.getInt(o, "m", 0));
    String street = cut(Json.getString(o, "st", ""), Protocol.MAX_TITLE);
    int remM = Math.max(0, Json.getInt(o, "rm", 0));
    int remS = Math.max(0, Json.getInt(o, "rs", 0));
    return new NavTurn(true, dir, exit, distM, street, remM, remS);
  }

  public static Message trafficRes(String id, String status, String data)
  {
    Map<String, Object> o = new LinkedHashMap<>();
    o.put("id", id);
    o.put("status", status);
    if (data != null && !data.isEmpty())
      o.put("data", data);
    return Message.json(Protocol.TRAFFIC_RES, Json.write(o));
  }

  public static TrafficRes parseTrafficRes(Message m) throws ProtocolException
  {
    Map<String, Object> o = object(m, Protocol.TRAFFIC_RES);
    String id = Json.getString(o, "id", "");
    if (id.isEmpty())
      throw new ProtocolException("traffic_res without id");
    return new TrafficRes(id, Json.getString(o, "status", "error"), Json.getString(o, "data", ""));
  }

  public static Message incidentsReq(String id, double minLon, double minLat, double maxLon, double maxLat,
                                     String language)
  {
    Map<String, Object> o = new LinkedHashMap<>();
    o.put("id", id);
    o.put("minLon", minLon);
    o.put("minLat", minLat);
    o.put("maxLon", maxLon);
    o.put("maxLat", maxLat);
    if (language != null && !language.isEmpty())
      o.put("lang", language);
    return Message.json(Protocol.INCIDENTS_REQ, Json.write(o));
  }

  public static IncidentsReq parseIncidentsReq(Message m) throws ProtocolException
  {
    Map<String, Object> o = object(m, Protocol.INCIDENTS_REQ);
    String id = Json.getString(o, "id", "");
    double minLon = Json.getDouble(o, "minLon", Double.NaN);
    double minLat = Json.getDouble(o, "minLat", Double.NaN);
    double maxLon = Json.getDouble(o, "maxLon", Double.NaN);
    double maxLat = Json.getDouble(o, "maxLat", Double.NaN);
    if (id.isEmpty() || !(minLon >= -180 && minLon <= 180) || !(maxLon >= -180 && maxLon <= 180)
        || !(minLat >= -90 && minLat <= 90) || !(maxLat >= -90 && maxLat <= 90) || minLon > maxLon || minLat > maxLat)
      throw new ProtocolException("bad incidents_req " + m.text());
    return new IncidentsReq(id, minLon, minLat, maxLon, maxLat, Json.getString(o, "lang", ""));
  }

  public static Message incidentsRes(String id, String status, String data)
  {
    Map<String, Object> o = new LinkedHashMap<>();
    o.put("id", id);
    o.put("status", status);
    if (data != null && !data.isEmpty())
      o.put("data", data);
    return Message.json(Protocol.INCIDENTS_RES, Json.write(o));
  }

  public static IncidentsRes parseIncidentsRes(Message m) throws ProtocolException
  {
    Map<String, Object> o = object(m, Protocol.INCIDENTS_RES);
    String id = Json.getString(o, "id", "");
    if (id.isEmpty())
      throw new ProtocolException("incidents_res without id");
    return new IncidentsRes(id, Json.getString(o, "status", "error"), Json.getString(o, "data", ""));
  }

  private static String cut(String s, int max)
  {
    return s.length() <= max ? s : s.substring(0, max);
  }

  private static Map<String, Object> object(Message m, int type) throws ProtocolException
  {
    if (m.type != type)
      throw new ProtocolException("expected " + Protocol.typeName(type) + ", got " + m);
    return Json.parseObject(m.text());
  }
}
