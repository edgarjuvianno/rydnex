package id.moto.link.protocol;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;
import org.xml.sax.Attributes;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

// Turns a GPX file into a trip: <rte> points are the stops, else the first <trk> gives start, destination and
// via points every ~15 km with <wpt> as named stops along it. The line drawn on the map is the track, else the route.
public final class Gpx
{
  public static final int MAX_BYTES = 5 * 1024 * 1024;
  public static final int MAX_STOPS = 100;
  public static final int MAX_VIAS = 20;
  public static final double VIA_SPACING_M = 15_000;
  // Longer lines spread MAX_VIAS evenly instead: length / (MAX_VIAS + 1).
  public static final double VIA_SPACING_LIMIT_M = 300_000;
  public static final double VIA_MIN_GAP_M = 3_000;
  public static final double LINE_TOLERANCE_M = 5;

  public static final class Point
  {
    // Empty when the file has no name for it.
    public final String name;
    public final double lat;
    public final double lon;
    // Passed silently to keep the route on the GPX line, never announced as a stop.
    public final boolean via;
    public final StopType type;

    public Point(String name, double lat, double lon, boolean via)
    {
      this(name, lat, lon, via, StopType.STOP);
    }

    public Point(String name, double lat, double lon, boolean via, StopType type)
    {
      this.name = name;
      this.lat = lat;
      this.lon = lon;
      this.via = via;
      this.type = type;
    }
  }

  public static final class Trip
  {
    public final String name;
    // Start first, destination last.
    public final List<Point> points;
    // Simplified flat [lat0, lon0, ...] for the map.
    public final double[] line;
    // Measured on the full line.
    public final double meters;
    // Routes (or tracks) in the file; only the first one is used.
    public final int routeCount;
    // Points of the <rte> used, 0 when the stops come from a track or waypoints.
    public final int routePoints;

    public Trip(String name, List<Point> points, double[] line, double meters, int routeCount, int routePoints)
    {
      this.routePoints = routePoints;
      this.name = name;
      this.points = points;
      this.line = line;
      this.meters = meters;
      this.routeCount = routeCount;
    }
  }

  public static final class GpxException extends Exception
  {
    public enum Reason
    {
      TOO_LARGE,
      BROKEN,
      NO_ROUTE
    }

    public final Reason reason;

    GpxException(Reason reason)
    {
      super(reason.name());
      this.reason = reason;
    }
  }

  private Gpx() {}

  public static Trip parse(InputStream in, String fileName) throws GpxException, IOException
  {
    Handler h = new Handler();
    try
    {
      SAXParserFactory f = SAXParserFactory.newInstance();
      f.setNamespaceAware(true);
      disable(f, "http://xml.org/sax/features/external-general-entities");
      disable(f, "http://xml.org/sax/features/external-parameter-entities");
      disable(f, "http://apache.org/xml/features/nonvalidating/load-external-dtd");
      SAXParser p = f.newSAXParser();
      p.parse(new Limited(in), h);
    }
    catch (TooLarge e)
    {
      throw new GpxException(GpxException.Reason.TOO_LARGE);
    }
    catch (SAXException | ParserConfigurationException e)
    {
      throw new GpxException(GpxException.Reason.BROKEN);
    }
    return build(h, fileName);
  }

  private static void disable(SAXParserFactory f, String feature)
  {
    try
    {
      f.setFeature(feature, false);
    }
    catch (Exception ignored)
    {
      // Not every parser knows every feature; the others still apply.
    }
  }

  private static Trip build(Handler h, String fileName) throws GpxException
  {
    String name = firstNonEmpty(h.metadataName, h.rteName, h.trkName, stripExtension(fileName));
    List<Point> track = h.trk.size() >= 2 ? h.trk : null;
    List<Point> stops;
    List<Point> lineSource;
    int routeCount;
    int routePoints = 0;
    if (h.rte.size() >= 2)
    {
      routePoints = h.rte.size();
      routeCount = h.rteCount;
      stops = h.rte.size() <= MAX_STOPS ? new ArrayList<>(h.rte) : thinRoute(h.rte);
      lineSource = track != null ? track : h.rte;
    }
    else if (track != null)
    {
      routeCount = h.trkCount;
      stops = alongTrack(track, h.wpt);
      lineSource = track;
    }
    else if (h.wpt.size() >= 2)
    {
      routeCount = 1;
      stops = new ArrayList<>(h.wpt);
      lineSource = h.wpt;
    }
    else
      throw new GpxException(GpxException.Reason.NO_ROUTE);

    double[] line = flat(lineSource);
    return new Trip(name, cap(stops), Geo.simplify(line, LINE_TOLERANCE_M), Geo.lengthMeters(line), routeCount,
                    routePoints);
  }

  // Named route points stay; dropped shaping points come back as vias with the track rule.
  private static List<Point> thinRoute(List<Point> rte)
  {
    double[] cum = cumulative(rte);
    List<Placed> named = new ArrayList<>();
    for (int i = 0; i < rte.size(); i++)
    {
      Point p = rte.get(i);
      if (i == 0 || i == rte.size() - 1 || !p.name.isEmpty())
        named.add(new Placed(p, cum[i]));
    }
    return withVias(rte, cum, named);
  }

  private static List<Point> alongTrack(List<Point> track, List<Point> wpts)
  {
    double[] cum = cumulative(track);
    List<Placed> named = new ArrayList<>();
    named.add(new Placed(track.get(0), 0));
    for (Point w : wpts)
      named.add(new Placed(w, cum[nearest(track, w)]));
    named.add(new Placed(track.get(track.size() - 1), cum[cum.length - 1]));
    return withVias(track, cum, named);
  }

  private static List<Point> withVias(List<Point> line, double[] cum, List<Placed> named)
  {
    double length = cum[cum.length - 1];
    double spacing = length > VIA_SPACING_LIMIT_M ? length / (MAX_VIAS + 1) : VIA_SPACING_M;
    List<Placed> all = new ArrayList<>(named);
    int vias = 0;
    int i = 0;
    for (double at = spacing; at < length - VIA_MIN_GAP_M && vias < MAX_VIAS; at += spacing)
    {
      while (cum[i] < at)
        i++;
      // Interpolated, as tracks drawn by hand can have points tens of km apart.
      Point a = line.get(i - 1);
      Point b = line.get(i);
      double t = (at - cum[i - 1]) / (cum[i] - cum[i - 1]);
      Point v = new Point("", a.lat + t * (b.lat - a.lat), a.lon + t * (b.lon - a.lon), true);
      if (farFromAll(v, named))
      {
        all.add(new Placed(v, at));
        vias++;
      }
    }
    // Stable: start stays first and destination last even when a stop shares their position.
    all.sort(Comparator.comparingDouble(p -> p.at));
    List<Point> out = new ArrayList<>(all.size());
    for (Placed p : all)
      out.add(p.point);
    return out;
  }

  private static boolean farFromAll(Point v, List<Placed> named)
  {
    for (Placed n : named)
      if (Geo.distance(v.lat, v.lon, n.point.lat, n.point.lon) < VIA_MIN_GAP_M)
        return false;
    return true;
  }

  // Vias go first; then the middle stops are sampled evenly, keeping start and destination.
  private static List<Point> cap(List<Point> stops)
  {
    if (stops.size() > MAX_STOPS)
      stops.removeIf(p -> p.via);
    if (stops.size() <= MAX_STOPS)
      return stops;
    List<Point> out = new ArrayList<>(MAX_STOPS);
    for (int k = 0; k < MAX_STOPS; k++)
      out.add(stops.get((int) Math.round((double) k * (stops.size() - 1) / (MAX_STOPS - 1))));
    return out;
  }

  private static double[] cumulative(List<Point> line)
  {
    double[] cum = new double[line.size()];
    for (int i = 1; i < cum.length; i++)
    {
      Point a = line.get(i - 1);
      Point b = line.get(i);
      cum[i] = cum[i - 1] + Geo.distance(a.lat, a.lon, b.lat, b.lon);
    }
    return cum;
  }

  private static int nearest(List<Point> line, Point p)
  {
    int best = 0;
    double bestD = Double.MAX_VALUE;
    for (int i = 0; i < line.size(); i++)
    {
      double d = Geo.distance(p.lat, p.lon, line.get(i).lat, line.get(i).lon);
      if (d < bestD)
      {
        bestD = d;
        best = i;
      }
    }
    return best;
  }

  private static double[] flat(List<Point> points)
  {
    double[] out = new double[points.size() * 2];
    for (int i = 0; i < points.size(); i++)
    {
      out[2 * i] = points.get(i).lat;
      out[2 * i + 1] = points.get(i).lon;
    }
    return out;
  }

  private static String stripExtension(String fileName)
  {
    return fileName.toLowerCase(Locale.ROOT).endsWith(".gpx") ? fileName.substring(0, fileName.length() - 4) : fileName;
  }

  private static String firstNonEmpty(String... values)
  {
    for (String v : values)
      if (v != null && !v.isEmpty())
        return v;
    return "";
  }

  private static final class Placed
  {
    final Point point;
    final double at;

    Placed(Point point, double at)
    {
      this.point = point;
      this.at = at;
    }
  }

  private static final class Handler extends DefaultHandler
  {
    final List<Point> rte = new ArrayList<>();
    final List<Point> trk = new ArrayList<>();
    final List<Point> wpt = new ArrayList<>();
    int rteCount;
    int trkCount;
    String metadataName;
    String rteName;
    String trkName;

    private final List<String> path = new ArrayList<>();
    private final StringBuilder text = new StringBuilder();
    private double lat = Double.NaN;
    private double lon = Double.NaN;
    private String pointName = "";
    // <sym> wins over <type>: it is the one planners set from a fixed list.
    private StopType symType = StopType.STOP;
    private StopType typeType = StopType.STOP;

    @Override
    public void startElement(String uri, String localName, String qName, Attributes attrs)
    {
      String el = local(localName, qName);
      path.add(el);
      text.setLength(0);
      switch (el)
      {
      case "rte" -> rteCount++;
      case "trk" -> trkCount++;
      case "rtept", "trkpt", "wpt" ->
      {
        lat = coord(attrs.getValue("lat"), 90);
        lon = coord(attrs.getValue("lon"), 180);
        pointName = "";
        symType = StopType.STOP;
        typeType = StopType.STOP;
      }
      default ->
      {
      }
      }
    }

    @Override
    public void characters(char[] ch, int start, int length)
    {
      text.append(ch, start, length);
    }

    @Override
    public void endElement(String uri, String localName, String qName)
    {
      String el = local(localName, qName);
      String parent = path.size() >= 2 ? path.get(path.size() - 2) : "";
      if (el.equals("name"))
      {
        String n = text.toString().trim();
        switch (parent)
        {
        case "metadata" -> metadataName = n;
        case "rte" ->
        {
          if (rteCount == 1)
            rteName = n;
        }
        case "trk" ->
        {
          if (trkCount == 1)
            trkName = n;
        }
        case "rtept", "trkpt", "wpt" -> pointName = n;
        default ->
        {
        }
        }
      }
      else if ((el.equals("sym") || el.equals("type")) && isPoint(parent))
      {
        StopType t = StopType.fromGpx(text.toString().trim());
        if (el.equals("sym"))
          symType = t;
        else
          typeType = t;
      }
      else if (!Double.isNaN(lat) && !Double.isNaN(lon))
      {
        if (el.equals("rtept") && rteCount == 1)
          rte.add(new Point(pointName, lat, lon, false, pointType()));
        else if (el.equals("trkpt") && trkCount == 1)
          trk.add(new Point(pointName, lat, lon, false, pointType()));
        else if (el.equals("wpt"))
          wpt.add(new Point(pointName, lat, lon, false, pointType()));
      }
      path.remove(path.size() - 1);
    }

    private StopType pointType()
    {
      return symType != StopType.STOP ? symType : typeType;
    }

    private static boolean isPoint(String el)
    {
      return el.equals("rtept") || el.equals("trkpt") || el.equals("wpt");
    }

    private static String local(String localName, String qName)
    {
      if (localName != null && !localName.isEmpty())
        return localName;
      int colon = qName.indexOf(':');
      return colon < 0 ? qName : qName.substring(colon + 1);
    }

    private static double coord(String value, double limit)
    {
      if (value == null)
        return Double.NaN;
      try
      {
        double v = Double.parseDouble(value.trim());
        return Math.abs(v) <= limit ? v : Double.NaN;
      }
      catch (NumberFormatException e)
      {
        return Double.NaN;
      }
    }
  }

  private static final class TooLarge extends IOException
  {
  }

  private static final class Limited extends FilterInputStream
  {
    private long read;

    Limited(InputStream in)
    {
      super(in);
    }

    @Override
    public int read() throws IOException
    {
      int b = super.read();
      if (b >= 0)
        count(1);
      return b;
    }

    @Override
    public int read(byte[] b, int off, int len) throws IOException
    {
      int n = super.read(b, off, len);
      if (n > 0)
        count(n);
      return n;
    }

    private void count(int n) throws TooLarge
    {
      read += n;
      if (read > MAX_BYTES)
        throw new TooLarge();
    }
  }
}
