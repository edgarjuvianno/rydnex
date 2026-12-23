package id.moto.link.protocol;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class TripMessageTest
{
  private static Messages.Trip trip(int stops, int linePoints)
  {
    List<Gpx.Point> pts = new ArrayList<>();
    for (int i = 0; i < stops; i++)
      pts.add(new Gpx.Point("Stop with a fairly long name number " + i, -6.9 + i * 0.01, 107.6, i % 5 == 1,
                            i % 5 == 2 ? StopType.FUEL : StopType.STOP));
    // A wiggly line so simplification can't drop most of it.
    double[] line = new double[linePoints * 2];
    for (int i = 0; i < linePoints; i++)
    {
      line[2 * i] = -6.9 + i * 0.0003;
      line[2 * i + 1] = 107.6 + (i % 2 == 0 ? 0 : 0.0004) + i * 0.00001;
    }
    return new Messages.Trip("t1", "Lembang loop", pts, line, Geo.lengthMeters(line));
  }

  @Test
  public void polylineRoundTripsToAMeter() throws ProtocolException
  {
    double[] line = {-6.91472, 107.60981, -6.8125, 107.617, 38.5, -120.2, 40.7, -120.95};

    assertArrayEquals(line, Polyline.decode(Polyline.encode(line)), 1e-5);
    assertEquals("_p~iF~ps|U_ulLnnqC_mqNvxq`@",
                 Polyline.encode(new double[] {38.5, -120.2, 40.7, -120.95, 43.252, -126.453}));
  }

  @Test
  public void brokenPolylineIsRejected()
  {
    try
    {
      Polyline.decode("_p~iF~ps|U_");
      fail();
    }
    catch (ProtocolException expected)
    {}
  }

  @Test
  public void tripRoundTrips() throws ProtocolException
  {
    Messages.Trip t = trip(4, 50);

    Messages.Trip back = Messages.parseTrip(Messages.trip(t));

    assertEquals("t1", back.id);
    assertEquals("Lembang loop", back.name);
    assertEquals(4, back.points.size());
    assertEquals(t.points.get(3).name, back.points.get(3).name);
    assertTrue(back.points.get(1).via);
    assertFalse(back.points.get(2).via);
    assertEquals(StopType.FUEL, back.points.get(2).type);
    assertEquals(StopType.STOP, back.points.get(3).type);
    assertEquals(t.points.get(2).lat, back.points.get(2).lat, 1e-6);
    assertArrayEquals(t.line, back.line, 1e-5);
    assertEquals(Math.round(t.meters), back.meters, 0);
  }

  @Test
  public void hundredStopsAndTenThousandPointsFit() throws ProtocolException
  {
    Messages.Trip t = trip(Gpx.MAX_STOPS, 10_000);

    Message m = Messages.trip(t);

    assertTrue(m.payload.length <= Protocol.MAX_MESSAGE);
    assertEquals(10_000 * 2, Messages.parseTrip(m).line.length);
  }

  @Test
  public void tooLongLineIsSimplifiedToFit() throws ProtocolException
  {
    Messages.Trip t = trip(Gpx.MAX_STOPS, 100_000);

    Message m = Messages.trip(t);

    assertTrue(m.payload.length <= Protocol.MAX_MESSAGE);
    Messages.Trip back = Messages.parseTrip(m);
    assertTrue(back.line.length < t.line.length);
    assertEquals(t.line[t.line.length - 2], back.line[back.line.length - 2], 1e-5);
    assertEquals(Gpx.MAX_STOPS, back.points.size());
  }

  // A recorded ride: a winding 300 km track, one point a second with elevation and time, close to the 5 MB limit.
  @Test
  public void multiMegabyteGpxFitsOneMessage() throws Exception
  {
    StringBuilder sb = new StringBuilder("<gpx><trk><name>Long ride</name><trkseg>\n");
    int n = 40_000;
    for (int i = 0; i < n; i++)
    {
      double t = i / 40.0;
      sb.append(String.format(java.util.Locale.ROOT,
                              "<trkpt lat=\"%.7f\" lon=\"%.7f\"><ele>%.1f</ele><time>2026-12-02T01:00:00Z</time>"
                                  + "</trkpt>\n",
                              -6.9 + i * 0.00006, 107.6 + 0.01 * Math.sin(t), 700 + 300 * Math.sin(t / 7)));
    }
    byte[] gpx = sb.append("</trkseg></trk></gpx>").toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
    assertTrue(gpx.length > 3_000_000 && gpx.length < Gpx.MAX_BYTES);

    Gpx.Trip parsed = Gpx.parse(new java.io.ByteArrayInputStream(gpx), "ride.gpx");
    Message m = Messages.trip(new Messages.Trip("t1", parsed.name, parsed.points, parsed.line, parsed.meters));

    assertTrue(m.payload.length <= Protocol.MAX_MESSAGE);
    Messages.Trip back = Messages.parseTrip(m);
    assertEquals(parsed.points.size(), back.points.size());
    assertTrue(back.line.length > 1000);
  }

  @Test
  public void badTripsAreRejected()
  {
    String[] bad = {"{\"name\":\"x\",\"pts\":[{\"la\":1,\"lo\":1},{\"la\":2,\"lo\":2}],\"line\":\"\"}",
                    "{\"id\":\"a\",\"pts\":[{\"la\":1,\"lo\":1}],\"line\":\"\"}",
                    "{\"id\":\"a\",\"pts\":[{\"la\":91,\"lo\":1},{\"la\":2,\"lo\":2}],\"line\":\"\"}",
                    "{\"id\":\"a\",\"pts\":[{\"la\":1,\"lo\":1},{\"la\":2,\"lo\":2}],\"line\":\"_p~\"}"};
    for (String json : bad)
      try
      {
        Messages.parseTrip(Message.json(Protocol.TRIP, json));
        fail(json);
      }
      catch (ProtocolException expected)
      {}
  }

  @Test
  public void ackRoundTrips() throws ProtocolException
  {
    assertEquals("t1", Messages.parseTripAck(Messages.tripAck("t1")));
  }

  @Test
  public void helloCarriesMinorAndOldHelloMeansNoTrips() throws ProtocolException
  {
    Messages.Hello h = Messages.parseHello(Messages.hello("RYDNEX", "Head unit"));
    Messages.Hello old = Messages.parseHello(Message.json(Protocol.HELLO, "{\"v\":1,\"app\":\"x\",\"name\":\"y\"}"));

    assertTrue(Protocol.supportsTrips(h.minor));
    assertEquals(0, old.minor);
    assertFalse(Protocol.supportsTrips(old.minor));
    assertTrue(Protocol.isCompatible(old.version));
  }
}
