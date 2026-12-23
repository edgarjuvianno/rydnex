package id.moto.link.protocol;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.Test;

public class GpxTest
{
  // ~111 m per 0.001 degree of latitude.
  private static final double STEP = 0.001;

  private static Gpx.Trip parseResource(String name) throws Exception
  {
    try (InputStream in = GpxTest.class.getResourceAsStream("/" + name))
    {
      return Gpx.parse(in, name);
    }
  }

  private static Gpx.Trip parse(String xml, String fileName) throws Exception
  {
    return Gpx.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)), fileName);
  }

  private static Gpx.GpxException.Reason failure(String xml)
  {
    try
    {
      parse(xml, "x.gpx");
    }
    catch (Gpx.GpxException e)
    {
      return e.reason;
    }
    catch (Exception e)
    {
      throw new AssertionError(e);
    }
    throw new AssertionError("parsed");
  }

  // A straight track north from Bandung, one point every ~111 m.
  private static String northTrack(double km, String extra)
  {
    StringBuilder sb = new StringBuilder("<gpx xmlns=\"http://www.topografix.com/GPX/1/1\">").append(extra);
    sb.append("<trk><trkseg>");
    int n = (int) Math.round(km * 1000 / 111.2) + 1;
    for (int i = 0; i < n; i++)
      sb.append("<trkpt lat=\"").append(-6.9 + i * STEP).append("\" lon=\"107.6\"/>");
    return sb.append("</trkseg></trk></gpx>").toString();
  }

  private static int vias(List<Gpx.Point> points)
  {
    int n = 0;
    for (Gpx.Point p : points)
      if (p.via)
        n++;
    return n;
  }

  @Test
  public void symAndTypeGiveStopTypes() throws Exception
  {
    Gpx.Trip trip = parse("<gpx><rte>"
                              + "<rtept lat=\"-6.90\" lon=\"107.6\"><name>Home</name></rtept>"
                              + "<rtept lat=\"-6.85\" lon=\"107.6\"><sym>Gas Station</sym></rtept>"
                              + "<rtept lat=\"-6.80\" lon=\"107.6\"><type>Restaurant</type></rtept>"
                              + "<rtept lat=\"-6.75\" lon=\"107.6\"><sym>Scenic Area</sym><type>Food</type></rtept>"
                              + "<rtept lat=\"-6.70\" lon=\"107.6\"><sym>Flag, Blue</sym><type>Lodging</type></rtept>"
                              + "<rtept lat=\"-6.65\" lon=\"107.6\"><sym>Waypoint</sym></rtept>"
                              + "</rte></gpx>",
                          "x.gpx");

    StopType[] expected = {StopType.STOP, StopType.FUEL, StopType.FOOD, StopType.SIGHT, StopType.STAY, StopType.STOP};
    for (int i = 0; i < expected.length; i++)
      assertEquals(expected[i], trip.points.get(i).type);
  }

  @Test
  public void gpxWordsMapToTypes()
  {
    assertEquals(StopType.COFFEE, StopType.fromGpx("Coffee Shop"));
    assertEquals(StopType.PARKING, StopType.fromGpx("Parking Area"));
    assertEquals(StopType.REPAIR, StopType.fromGpx("Car Repair"));
    assertEquals(StopType.TOILET, StopType.fromGpx("Restroom"));
    assertEquals(StopType.TOILET, StopType.fromGpx("WC"));
    assertEquals(StopType.STAY, StopType.fromGpx("Campground"));
    assertEquals(StopType.STOP, StopType.fromGpx("Theater"));
    assertEquals(StopType.STOP, StopType.fromGpx(null));
    assertEquals(StopType.STOP, StopType.fromCode("rocket"));
    for (StopType t : StopType.values())
      assertEquals(t, StopType.fromCode(t.code));
  }

  @Test
  public void kurvigerRouteGivesStopsAndTrackGivesLine() throws Exception
  {
    Gpx.Trip trip = parseResource("kurviger-lembang.gpx");

    assertEquals("Lembang loop", trip.name);
    assertEquals(1, trip.routeCount);
    assertEquals(4, trip.points.size());
    assertEquals("Cimahi", trip.points.get(0).name);
    assertEquals("", trip.points.get(1).name);
    assertEquals("Bandung", trip.points.get(3).name);
    assertEquals(0, vias(trip.points));
    // Both track segments joined: 5 points, none on a straight line.
    assertEquals(10, trip.line.length);
    assertEquals(-6.9147, trip.line[8], 1e-9);
  }

  @Test
  public void calimotoTrackGetsViasAndTrackName() throws Exception
  {
    Gpx.Trip trip = parseResource("calimoto-ride.gpx");

    assertEquals("Puncak tour", trip.name);
    assertEquals(-6.5971, trip.points.get(0).lat, 1e-9);
    assertEquals(-6.82, trip.points.get(trip.points.size() - 1).lat, 1e-9);
    assertFalse(trip.points.get(0).via);
    assertFalse(trip.points.get(trip.points.size() - 1).via);
    int expected = (int) ((trip.meters - Gpx.VIA_MIN_GAP_M) / Gpx.VIA_SPACING_M);
    assertEquals(expected, vias(trip.points));
    assertTrue(expected >= 2);
  }

  @Test
  public void googleMyMapsWaypointsBecomeStopsInFileOrder() throws Exception
  {
    Gpx.Trip trip = parseResource("google-my-maps.gpx");

    assertEquals("google-my-maps", trip.name);
    assertEquals(3, trip.points.size());
    assertEquals("Gedung Sate", trip.points.get(0).name);
    assertEquals("Tangkuban Perahu", trip.points.get(2).name);
    assertEquals(0, vias(trip.points));
  }

  @Test
  public void recordedRideHasViaEvery15Km() throws Exception
  {
    Gpx.Trip trip = parse(northTrack(100, ""), "Ride 2 Dec.GPX");

    assertEquals("Ride 2 Dec", trip.name);
    // At 15, 30 ... 90 km.
    assertEquals(8, trip.points.size());
    assertEquals(6, vias(trip.points));
    assertEquals(-6.9 + 15_000 / 111_195.0, trip.points.get(1).lat, 0.001);
    // The straight track simplifies to its ends.
    assertEquals(4, trip.line.length);
    assertEquals(100_000, trip.meters, 500);
  }

  @Test
  public void longTrackSpreadsAtMost20Vias() throws Exception
  {
    Gpx.Trip trip = parse(northTrack(600, ""), "long.gpx");

    assertEquals(Gpx.MAX_VIAS, vias(trip.points));
    double spacing = trip.meters / (Gpx.MAX_VIAS + 1);
    Gpx.Point first = trip.points.get(1);
    assertEquals(spacing, Geo.distance(-6.9, 107.6, first.lat, first.lon), 200);
  }

  @Test
  public void waypointsAreSortedAlongTrackAndCloseViasDropped() throws Exception
  {
    // Out of file order; the second is ~1 km from the 15 km via.
    String wpts = "<wpt lat=\"-6.45\" lon=\"107.6\"><name>Far</name></wpt>"
                + "<wpt lat=\"-6.7560\" lon=\"107.601\"><name>Near via</name></wpt>";
    Gpx.Trip trip = parse(northTrack(60, wpts), "w.gpx");

    List<Gpx.Point> p = trip.points;
    assertEquals("Near via", p.get(1).name);
    // Vias at 30 and 45 km stay; the 15 km one is dropped.
    assertEquals(2, vias(p));
    assertEquals("Far", p.get(4).name);
    assertEquals(6, p.size());
  }

  @Test
  public void routeOver100PointsKeepsNamedPointsAndAddsVias() throws Exception
  {
    StringBuilder sb = new StringBuilder("<gpx><rte>");
    for (int i = 0; i < 300; i++)
    {
      sb.append("<rtept lat=\"").append(-6.9 + i * STEP).append("\" lon=\"107.6\">");
      if (i == 100 || i == 200)
        sb.append("<name>Stop ").append(i).append("</name>");
      sb.append("</rtept>");
    }
    Gpx.Trip trip = parse(sb.append("</rte></gpx>").toString(), "r.gpx");

    // Start, two named stops, destination; ~33 km gives vias at 15 and 30 km, both more than 3 km from stops.
    List<Gpx.Point> p = trip.points;
    assertEquals(6, p.size());
    assertEquals(300, trip.routePoints);
    assertEquals("Stop 100", p.get(1).name);
    assertTrue(p.get(2).via);
    assertEquals("Stop 200", p.get(3).name);
    assertTrue(p.get(4).via);
  }

  @Test
  public void tooManyNamedStopsAreCappedKeepingEnds() throws Exception
  {
    StringBuilder sb = new StringBuilder("<gpx><rte>");
    for (int i = 0; i < 250; i++)
      sb.append("<rtept lat=\"")
          .append(-6.9 + i * STEP * 50)
          .append("\" lon=\"107.6\"><name>S")
          .append(i)
          .append("</name></rtept>");
    Gpx.Trip trip = parse(sb.append("</rte></gpx>").toString(), "r.gpx");

    assertEquals(Gpx.MAX_STOPS, trip.points.size());
    assertEquals(0, vias(trip.points));
    assertEquals("S0", trip.points.get(0).name);
    assertEquals("S249", trip.points.get(Gpx.MAX_STOPS - 1).name);
  }

  @Test
  public void onlyFirstRouteIsUsedButAllAreCounted() throws Exception
  {
    String xml = "<gpx><rte><name>A</name><rtept lat=\"1\" lon=\"1\"/><rtept lat=\"2\" lon=\"2\"/></rte>"
               + "<rte><name>B</name><rtept lat=\"3\" lon=\"3\"/><rtept lat=\"4\" lon=\"4\"/>"
               + "<rtept lat=\"5\" lon=\"5\"/></rte></gpx>";
    Gpx.Trip trip = parse(xml, "two.gpx");

    assertEquals("A", trip.name);
    assertEquals(2, trip.routeCount);
    assertEquals(2, trip.points.size());
  }

  @Test
  public void badCoordinatesAreSkipped() throws Exception
  {
    String xml = "<gpx><rte><rtept lat=\"1\" lon=\"1\"/><rtept lat=\"x\" lon=\"2\"/><rtept lat=\"95\" lon=\"2\"/>"
               + "<rtept lon=\"3\"/><rtept lat=\"2\" lon=\"2\"/></rte></gpx>";

    assertEquals(2, parse(xml, "b.gpx").points.size());
  }

  @Test
  public void brokenAndEmptyFilesFail()
  {
    assertEquals(Gpx.GpxException.Reason.BROKEN, failure("<gpx><trk><trkseg><trkpt lat=\"1\""));
    assertEquals(Gpx.GpxException.Reason.BROKEN, failure(""));
    assertEquals(Gpx.GpxException.Reason.BROKEN, failure("{\"not\": \"xml\"}"));
  }

  @Test
  public void fileWithoutRouteFails()
  {
    assertEquals(Gpx.GpxException.Reason.NO_ROUTE, failure("<gpx><metadata><name>Empty</name></metadata></gpx>"));
    assertEquals(Gpx.GpxException.Reason.NO_ROUTE, failure("<gpx><wpt lat=\"1\" lon=\"1\"/></gpx>"));
    assertEquals(Gpx.GpxException.Reason.NO_ROUTE,
                 failure("<gpx><trk><trkseg><trkpt lat=\"1\" lon=\"1\"/></trkseg></trk></gpx>"));
  }

  @Test
  public void externalEntitiesAreNotLoaded()
  {
    String xml = "<!DOCTYPE gpx [<!ENTITY x SYSTEM \"file:///etc/passwd\">]><gpx><metadata><name>&x;</name></metadata>"
               + "<rte><rtept lat=\"1\" lon=\"1\"/><rtept lat=\"2\" lon=\"2\"/></rte></gpx>";
    try
    {
      assertEquals("x", parse(xml, "x.gpx").name);
    }
    catch (Gpx.GpxException e)
    {
      // Refusing the DOCTYPE outright is fine too.
    }
    catch (Exception e)
    {
      throw new AssertionError(e);
    }
  }

  @Test
  public void fileOver5MbFails() throws IOException
  {
    byte[] head = "<gpx><!--".getBytes(StandardCharsets.UTF_8);
    byte[] spaces = new byte[Gpx.MAX_BYTES + 1];
    java.util.Arrays.fill(spaces, (byte) ' ');
    InputStream big = new SequenceInputStream(new ByteArrayInputStream(head), new ByteArrayInputStream(spaces));
    try
    {
      Gpx.parse(big, "big.gpx");
      fail();
    }
    catch (Gpx.GpxException e)
    {
      assertEquals(Gpx.GpxException.Reason.TOO_LARGE, e.reason);
    }
  }
}
