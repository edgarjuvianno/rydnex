package id.moto.link;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/// Minimal Mapbox Vector Tile decoder for TomTom's "Traffic flow" layer (protobuf-lite,
/// no dependency): walks the Tile message, picks the flow layer, and returns each
/// feature as tile-local [x,y] point pairs with its traffic_level (fraction 0..1 of
/// free-flow speed for relative tiles, or absolute km/h — callers pass the type).
/// Geometry is delta+zigzag encoded per the MVT spec; only LineString features
/// (TomTom road shapes) are decoded, others are skipped.
final class TrafficTiles
{
  private TrafficTiles() {}

  static final class Feature
  {
    /// Tile-local coordinates in [0..4096] space, flat [x0,y0,x1,y1,...].
    final float[] points;
    /// traffic_level tag: fraction for relative tiles, km/h for absolute. -1 when absent.
    final double level;
    final boolean roadClosure;

    Feature(float[] points, double level, boolean roadClosure)
    {
      this.points = points;
      this.level = level;
      this.roadClosure = roadClosure;
    }
  }

  private static final class Reader
  {
    final byte[] buf;
    int pos;
    final int end;

    Reader(byte[] buf, int pos, int end)
    {
      this.buf = buf;
      this.pos = pos;
      this.end = end;
    }

    boolean eof()
    {
      return pos >= end;
    }

    long varint()
    {
      long v = 0;
      int s = 0;
      while (pos < end)
      {
        int b = buf[pos++] & 0xFF;
        if (s >= 64)
          throw new IllegalStateException("varint too long");
        v |= (long) (b & 0x7F) << s;
        s += 7;
        if ((b & 0x80) == 0)
          break;
      }
      return v;
    }

    int tag()
    {
      return (int) varint();
    }

    byte[] bytes()
    {
      long len = varint();
      if (len < 0 || len > end - pos)
        throw new IllegalStateException("bad length");
      byte[] out = new byte[(int) len];
      System.arraycopy(buf, pos, out, 0, (int) len);
      pos += (int) len;
      return out;
    }

    void skip(int wireType)
    {
      switch (wireType)
      {
      case 0: varint(); break;
      case 1: pos = Math.min(end, pos + 8); break;
      case 5: pos = Math.min(end, pos + 4); break;
      case 2: bytes(); break;
      default: pos = end; break;
      }
    }
  }

  private static long zigzag(long n)
  {
    return (n >>> 1) ^ -(n & 1);
  }

  /// Decodes the (single) "Traffic flow" layer of a TomTom vector tile payload.
  /// Returns an empty list for empty/invalid tiles.
  static List<Feature> decodeFlow(byte[] tile)
  {
    List<Feature> out = new ArrayList<>();
    if (tile == null || tile.length == 0)
      return out;
    try
    {
      Reader top = new Reader(tile, 0, tile.length);
      while (!top.eof())
      {
        int t = top.tag();
        int field = t >>> 3;
        int wire = t & 7;
        if (field == 3 && wire == 2)
        {
          byte[] layer = top.bytes();
          try
          {
            decodeLayer(layer, out);
          }
          catch (RuntimeException e)
          {
            // Malformed layer: keep whatever was decoded from earlier layers.
            return out;
          }
        }
        else
        {
          top.skip(wire);
        }
      }
    }
    catch (RuntimeException e)
    {
      // Malformed tile envelope: return whatever was decoded so far.
    }
    return out;
  }

  private static void decodeLayer(byte[] layer, List<Feature> out)
  {
    List<String> keys = new ArrayList<>();
    List<Object> values = new ArrayList<>();
    List<byte[]> features = new ArrayList<>();
    String name = null;

    Reader r = new Reader(layer, 0, layer.length);
    while (!r.eof())
    {
      int t = r.tag();
      int field = t >>> 3;
      int wire = t & 7;
      if (field == 1 && wire == 2)
        name = new String(r.bytes(), StandardCharsets.UTF_8);
      else if (field == 2 && wire == 2)
        features.add(r.bytes());
      else if (field == 3 && wire == 2)
        keys.add(new String(r.bytes(), StandardCharsets.UTF_8));
      else if (field == 4 && wire == 2)
        values.add(readValue(r.bytes()));
      else
        r.skip(wire);
    }
    if (name == null || !name.equals("Traffic flow"))
      return;

    for (byte[] feat : features)
    {
      try
      {
        out.addAll(decodeFeature(feat, keys, values));
      }
      catch (RuntimeException e)
      {
        // Skip the malformed feature, keep the rest of the layer.
      }
    }
  }

  // MVT Value message: 1=string, 2=float, 3=double, 4=int64, 5=uint64, 6=sint64 (zigzag), 7=bool.
  private static Object readValue(byte[] v)
  {
    Reader r = new Reader(v, 0, v.length);
    while (!r.eof())
    {
      int t = r.tag();
      int field = t >>> 3;
      int wire = t & 7;
      if (field == 1 && wire == 2)
        return new String(r.bytes(), StandardCharsets.UTF_8);
      if (field == 2 && wire == 5 && r.pos + 4 <= r.end)
      {
        int bits = (r.buf[r.pos] & 0xFF) | ((r.buf[r.pos + 1] & 0xFF) << 8) | ((r.buf[r.pos + 2] & 0xFF) << 16)
                 | ((r.buf[r.pos + 3] & 0xFF) << 24);
        r.pos += 4;
        return (double) Float.intBitsToFloat(bits);
      }
      if (field == 3 && wire == 1 && r.pos + 8 <= r.end)
      {
        long bits = 0;
        for (int i = 0; i < 8; i++)
          bits |= (long) (r.buf[r.pos + i] & 0xFF) << (8 * i);
        r.pos += 8;
        return Double.longBitsToDouble(bits);
      }
      if ((field == 4 || field == 5) && wire == 0)
        return (double) r.varint();
      if (field == 6 && wire == 0)
        return (double) zigzag(r.varint());
      if (field == 7 && wire == 0)
        return r.varint() != 0;
      r.skip(wire);
    }
    return null;
  }

  // One Feature per geometry part: a MoveTo after the first part starts a new
  // sub-path, and joining parts would draw a straight chord between them.
  private static List<Feature> decodeFeature(byte[] feat, List<String> keys, List<Object> values)
  {
    List<Feature> out = new ArrayList<>();
    List<Long> tags = new ArrayList<>();
    List<Long> geometry = new ArrayList<>();
    int type = 0;

    Reader r = new Reader(feat, 0, feat.length);
    while (!r.eof())
    {
      int t = r.tag();
      int field = t >>> 3;
      int wire = t & 7;
      // TomTom's schema differs from stock MVT (verified against live tiles):
      // Feature: 2=tags packed, 3=type varint (2=LineString), 4=geometry packed.
      if (field == 3 && wire == 0)
        type = (int) r.varint();
      else if (field == 2 && wire == 2)
      {
        byte[] packed = r.bytes();
        for (long v : unpack(packed))
          tags.add(v);
      }
      else if (field == 4 && wire == 2)
      {
        byte[] packed = r.bytes();
        for (long v : unpack(packed))
          geometry.add(v);
      }
      else
        r.skip(wire);
    }
    if (type != 2 || geometry.size() < 4) // 2 = LINESTRING
      return out;
    if (tags.size() % 2 != 0)
      return out;

    double level = -1;
    boolean closure = false;
    for (int i = 0; i + 1 < tags.size(); i += 2)
    {
      int ki = (int) (long) tags.get(i);
      int vi = (int) (long) tags.get(i + 1);
      if (ki < 0 || ki >= keys.size() || vi < 0 || vi >= values.size())
        continue;
      String key = keys.get(ki);
      Object val = values.get(vi);
      if (key.equals("traffic_level") && val instanceof Number)
        level = ((Number) val).doubleValue();
      else if (key.equals("road_closure"))
        closure = Boolean.TRUE.equals(val);
    }

    // Decode delta geometry: MoveTo=1, LineTo=2, ClosePath=7 commands with counts.
    // Deltas stay cumulative across parts; only the point list resets at a MoveTo.
    List<Float> pts = new ArrayList<>();
    long x = 0, y = 0;
    int idx = 0;
    while (idx < geometry.size())
    {
      long cmd = geometry.get(idx++);
      int cmdId = (int) (cmd & 0x7);
      int count = (int) (cmd >>> 3);
      if (cmdId == 1)
      {
        flushPart(out, pts, level, closure);
        pts.clear();
      }
      if (cmdId == 1 || cmdId == 2)
      {
        for (int c = 0; c < count && idx + 1 < geometry.size(); c++)
        {
          x += zigzag(geometry.get(idx++));
          y += zigzag(geometry.get(idx++));
          pts.add((float) x);
          pts.add((float) y);
        }
      }
      else if (cmdId == 7)
      {
        // ClosePath: no points (TomTom roads are open lines).
      }
      else
      {
        break;
      }
    }
    flushPart(out, pts, level, closure);
    return out;
  }

  private static void flushPart(List<Feature> out, List<Float> pts, double level, boolean closure)
  {
    if (pts.size() < 4)
      return;
    float[] flat = new float[pts.size()];
    for (int i = 0; i < pts.size(); i++)
      flat[i] = pts.get(i);
    out.add(new Feature(flat, level, closure));
  }

  private static List<Long> unpack(byte[] packed)
  {
    List<Long> out = new ArrayList<>();
    Reader r = new Reader(packed, 0, packed.length);
    while (!r.eof())
      out.add(r.varint());
    return out;
  }

  /// Tile coordinates for a lat/lon at {@code zoom} (WebMercator grid, same as TomTom).
  static int[] tileXY(double lat, double lon, int zoom)
  {
    int n = 1 << zoom;
    int x = (int) Math.floor((lon + 180.0) / 360.0 * n);
    double latR = Math.toRadians(lat);
    double y = (1.0 - Math.log(Math.tan(latR) + 1.0 / Math.cos(latR)) / Math.PI) / 2.0 * n;
    int yi = (int) Math.floor(y);
    x = Math.max(0, Math.min(n - 1, x));
    yi = Math.max(0, Math.min(n - 1, yi));
    return new int[] {x, yi};
  }

  /// Converts a tile-local point to lat/lon.
  static double[] tileToLatLon(int tx, int ty, int zoom, float px, float py)
  {
    int n = 1 << zoom;
    double lon = (tx + px / 4096.0) / n * 360.0 - 180.0;
    double latRad = Math.atan(Math.sinh(Math.PI * (1.0 - 2.0 * (ty + py / 4096.0) / n)));
    return new double[] {Math.toDegrees(latRad), lon};
  }

  /// Fetches and decodes one TomTom flow tile. Throws IOException on HTTP failure so the
  /// caller's quota/backoff handling sees 429/403 like the JSON path.
  static List<Feature> fetchTile(String apiKey, double lat, double lon, int zoom) throws IOException
  {
    int[] xy = tileXY(lat, lon, zoom);
    String url = "https://api.tomtom.com/traffic/map/4/tile/flow/absolute/" + zoom + "/" + xy[0] + "/" + xy[1]
               + ".pbf?key=" + java.net.URLEncoder.encode(apiKey, "UTF-8");
    byte[] body = Http.getBytes(url);
    return decodeFlow(body);
  }
}
