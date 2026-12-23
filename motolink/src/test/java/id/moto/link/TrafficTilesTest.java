package id.moto.link;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.Test;

/// Hand-built TomTom-style MVT payloads ("Traffic flow" layer) for TrafficTiles.
public class TrafficTilesTest
{
  private static final double EPS = 1e-9;

  private static void varint(ByteArrayOutputStream out, long v)
  {
    while (true)
    {
      int b = (int) (v & 0x7F);
      v >>>= 7;
      if (v == 0)
      {
        out.write(b);
        return;
      }
      out.write(b | 0x80);
    }
  }

  private static byte[] tag(int field, int wire)
  {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    varint(out, (long) (field << 3 | wire));
    return out.toByteArray();
  }

  private static byte[] lenDelim(int field, byte[] payload)
  {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    varint(out, (long) (field << 3 | 2));
    varint(out, payload.length);
    out.write(payload, 0, payload.length);
    return out.toByteArray();
  }

  private static byte[] packedVarints(int field, long... values)
  {
    ByteArrayOutputStream body = new ByteArrayOutputStream();
    for (long v : values)
      varint(body, v);
    return lenDelim(field, body.toByteArray());
  }

  private static byte[] concat(byte[]... parts)
  {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    for (byte[] p : parts)
      out.write(p, 0, p.length);
    return out.toByteArray();
  }

  private static long zz(long n)
  {
    return (n << 1) ^ (n >> 63);
  }

  private static byte[] stringValue(String s)
  {
    return lenDelim(1, s.getBytes(StandardCharsets.UTF_8));
  }

  private static byte[] doubleValue(double d)
  {
    long bits = Double.doubleToLongBits(d);
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    varint(out, (3 << 3) | 1);
    for (int i = 0; i < 8; i++)
      out.write((int) (bits >>> (8 * i)) & 0xFF);
    return out.toByteArray();
  }

  private static byte[] uintValue(long v)
  {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    varint(out, (5 << 3) | 0);
    varint(out, v);
    return out.toByteArray();
  }

  private static byte[] boolValue(boolean b)
  {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    varint(out, (7 << 3) | 0);
    varint(out, b ? 1 : 0);
    return out.toByteArray();
  }

  /// TomTom feature schema used by the decoder: 2=tags packed, 3=type, 4=geometry packed.
  private static byte[] feature(long[] tags, long[] geometry)
  {
    ByteArrayOutputStream type = new ByteArrayOutputStream();
    varint(type, (3 << 3) | 0);
    varint(type, 2);
    return concat(packedVarints(2, tags), type.toByteArray(), packedVarints(4, geometry));
  }

  private static byte[] tile(byte[] feature, String[] keys, byte[][] values)
  {
    ByteArrayOutputStream layer = new ByteArrayOutputStream();
    byte[] name = lenDelim(1, "Traffic flow".getBytes(StandardCharsets.UTF_8));
    layer.write(name, 0, name.length);
    byte[] feat = lenDelim(2, feature);
    layer.write(feat, 0, feat.length);
    for (String k : keys)
    {
      byte[] kb = lenDelim(3, k.getBytes(StandardCharsets.UTF_8));
      layer.write(kb, 0, kb.length);
    }
    for (byte[] v : values)
    {
      byte[] vb = lenDelim(4, v);
      layer.write(vb, 0, vb.length);
    }
    return lenDelim(3, layer.toByteArray());
  }

  /// MoveTo(100,200), LineTo(+10,-5), LineTo(+20,+15).
  private static long[] singleLine()
  {
    return new long[] {9, zz(100), zz(200), 18, zz(10), zz(-5), zz(20), zz(15)};
  }

  @Test
  public void decodesDoubleLevelAndGeometry()
  {
    byte[] tile = tile(feature(new long[] {0, 1, 1, 2}, singleLine()), new String[] {"traffic_level", "road_closure"},
                       new byte[][] {stringValue("x"), doubleValue(42.5), boolValue(false)});
    List<TrafficTiles.Feature> features = TrafficTiles.decodeFlow(tile);
    assertEquals(1, features.size());
    TrafficTiles.Feature f = features.get(0);
    assertEquals(42.5, f.level, EPS);
    assertFalse(f.roadClosure);
    assertEquals(6, f.points.length);
    assertEquals(100f, f.points[0], 0f);
    assertEquals(200f, f.points[1], 0f);
    assertEquals(110f, f.points[2], 0f);
    assertEquals(195f, f.points[3], 0f);
    assertEquals(130f, f.points[4], 0f);
    assertEquals(210f, f.points[5], 0f);
  }

  @Test
  public void decodesUintLevelAndClosure()
  {
    byte[] tile = tile(feature(new long[] {0, 0, 1, 1}, singleLine()), new String[] {"traffic_level", "road_closure"},
                       new byte[][] {uintValue(25), boolValue(true)});
    List<TrafficTiles.Feature> features = TrafficTiles.decodeFlow(tile);
    assertEquals(1, features.size());
    assertEquals(25.0, features.get(0).level, EPS);
    assertTrue(features.get(0).roadClosure);
  }

  @Test
  public void multiPartGeometrySplitsIntoSeparateFeatures()
  {
    long[] geometry = {
        9, zz(100), zz(200), 10, zz(10), zz(-5), // part 1: (100,200) -> (110,195)
        9, zz(90),  zz(105), 10, zz(5),  zz(5)}; // part 2: MoveTo delta is cumulative -> (200,300) -> (205,305)
    byte[] tile =
        tile(feature(new long[] {0, 0}, geometry), new String[] {"traffic_level"}, new byte[][] {uintValue(50)});
    List<TrafficTiles.Feature> features = TrafficTiles.decodeFlow(tile);
    assertEquals(2, features.size());
    assertEquals(4, features.get(0).points.length);
    assertEquals(200f, features.get(1).points[0], 0f);
    assertEquals(300f, features.get(1).points[1], 0f);
    assertEquals(205f, features.get(1).points[2], 0f);
    assertEquals(305f, features.get(1).points[3], 0f);
  }

  @Test
  public void malformedTilesDecodeToEmptyInsteadOfThrowing()
  {
    assertTrue(TrafficTiles.decodeFlow(null).isEmpty());
    assertTrue(TrafficTiles.decodeFlow(new byte[0]).isEmpty());
    assertTrue(TrafficTiles.decodeFlow(new byte[] {0x1A, 0x05, 0x0A, 0x02, 'x'}).isEmpty());
    assertTrue(TrafficTiles.decodeFlow("not a tile at all".getBytes(StandardCharsets.UTF_8)).isEmpty());
  }

  @Test
  public void tileMathRoundTrips()
  {
    int[] xy = TrafficTiles.tileXY(0.0, 0.0, 12);
    assertEquals(2048, xy[0]);
    assertEquals(2048, xy[1]);
    double[] ll = TrafficTiles.tileToLatLon(2048, 2048, 12, 0f, 0f);
    assertEquals(0.0, ll[0], EPS);
    assertEquals(0.0, ll[1], EPS);

    double lat = -6.91766;
    double lon = 107.60938;
    int[] jakarta = TrafficTiles.tileXY(lat, lon, 12);
    double[] back = TrafficTiles.tileToLatLon(jakarta[0], jakarta[1], 12, 2048f, 2048f);
    assertEquals(lat, back[0], 0.05);
    assertEquals(lon, back[1], 0.05);
  }

  @Test
  public void absoluteLevelThresholds()
  {
    assertEquals(-1, OnlineData.levelForAbsoluteKmh(-1));
    assertEquals(2, OnlineData.levelForAbsoluteKmh(0));
    assertEquals(2, OnlineData.levelForAbsoluteKmh(14.9));
    assertEquals(1, OnlineData.levelForAbsoluteKmh(15));
    assertEquals(1, OnlineData.levelForAbsoluteKmh(29.9));
    assertEquals(0, OnlineData.levelForAbsoluteKmh(30));
    assertEquals(0, OnlineData.levelForAbsoluteKmh(120));
  }
}
