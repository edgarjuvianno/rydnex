package id.moto.link.protocol;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

public class RidesTest
{
  private static Rides.Track track(int n, boolean ele)
  {
    double[] lat = new double[n];
    double[] lon = new double[n];
    long[] sec = new long[n];
    double[] alt = ele ? new double[n] : null;
    for (int i = 0; i < n; i++)
    {
      lat[i] = -6.9 + i * 0.00011;
      lon[i] = 107.6 + (i % 7) * 0.00004 - i * 0.00002;
      sec[i] = i * 3L;
      if (ele)
        alt[i] = 700 + (i % 50) * 0.7 - 5;
    }
    return new Rides.Track(1_700_000_000L, lat, lon, sec, alt, new int[] {0, 40, 55}, new int[] {700, 702});
  }

  @Test
  public void bikePosRoundTrip() throws Exception
  {
    Rides.BikePos p = Rides.parseBikePos(Rides.bikePos(new Rides.BikePos(-6.917464, 107.619123, 12, 1_700_000_123_000L, true)));
    assertEquals(-6.917464, p.lat, 1e-9);
    assertEquals(107.619123, p.lon, 1e-9);
    assertEquals(12, p.accuracyM);
    assertEquals(1_700_000_123_000L, p.fixTime);
    assertTrue(p.parked);
  }

  @Test
  public void bikePosRejectsNonsense()
  {
    try
    {
      Rides.parseBikePos(Message.json(Protocol.BIKE_POS, "{\"lat\":95,\"lon\":10}"));
      fail();
    }
    catch (ProtocolException expected)
    {}
  }

  @Test
  public void ridesListRoundTrip() throws Exception
  {
    List<Rides.Summary> rides = new ArrayList<>();
    rides.add(new Rides.Summary(1_700_000_000L, 1_700_002_280L, 24300, 2_280_000L, 92.4f, 38.2f, 133, 34, 760));
    rides.add(new Rides.Summary(1_699_990_000L, 1_699_990_000L, 0, 0, 0, 0, 0, -1, 0));
    Rides.RidesList l = Rides.parseTripsList(Rides.tripsList(new Rides.RidesList(
        new Rides.Totals(88600, 16, 13_680_000L), new Rides.Totals(71200, 14, 11_160_000L),
        new Rides.Totals(302100, 48, 48_780_000L), rides)));
    assertEquals(16, l.week.count);
    assertEquals(302100, l.all.meters, 0.5);
    assertEquals(2, l.rides.size());
    Rides.Summary s = l.rides.get(0);
    assertEquals(1_700_000_000L, s.id);
    assertEquals(133, s.climbM);
    assertEquals(34, s.maxLeanDeg);
    assertEquals(92.4f, s.maxKmh, 0.05f);
    assertEquals(-1, l.rides.get(1).maxLeanDeg);
    assertEquals(30, Rides.parseTripsReq(Rides.tripsReq(500)) == 100 ? 30 : 0);
  }

  @Test
  public void ridePartsRoundTripWithAltitude() throws Exception
  {
    Rides.Track t = track(2500, true);
    List<Message> msgs = Rides.tripParts(t);
    assertEquals(3, msgs.size());
    List<Rides.TripPart> parts = new ArrayList<>();
    for (Message m : msgs)
    {
      assertTrue(m.payload.length < Protocol.MAX_MESSAGE);
      parts.add(Rides.parseTripPart(m));
    }
    Collections.reverse(parts);
    Rides.Track back = Rides.assemble(parts);
    assertEquals(2500, back.size());
    for (int i = 0; i < 2500; i += 97)
    {
      assertEquals(t.lat[i], back.lat[i], 1e-6);
      assertEquals(t.lon[i], back.lon[i], 1e-6);
      assertEquals(t.sec[i], back.sec[i]);
      assertEquals(t.ele[i], back.ele[i], 0.06);
    }
    assertArrayEquals(new int[] {0, 40, 55}, back.speedChart);
    assertArrayEquals(new int[] {700, 702}, back.altChart);
  }

  @Test
  public void rideWithoutAltitudeHasNoEle() throws Exception
  {
    List<Rides.TripPart> parts = new ArrayList<>();
    for (Message m : Rides.tripParts(track(10, false)))
      parts.add(Rides.parseTripPart(m));
    assertNull(Rides.assemble(parts).ele);
  }

  @Test
  public void missingPartIsAnError() throws Exception
  {
    List<Rides.TripPart> parts = new ArrayList<>();
    List<Message> msgs = Rides.tripParts(track(2500, true));
    parts.add(Rides.parseTripPart(msgs.get(0)));
    parts.add(Rides.parseTripPart(msgs.get(2)));
    try
    {
      Rides.assemble(parts);
      fail();
    }
    catch (ProtocolException expected)
    {}
  }

  @Test
  public void decimateKeepsEnds()
  {
    float[] s = new float[1000];
    for (int i = 0; i < s.length; i++)
      s[i] = i;
    int[] d = Rides.decimate(s);
    assertEquals(Rides.CHART_POINTS, d.length);
    assertEquals(0, d[0]);
    assertEquals(999, d[d.length - 1]);
    assertEquals(3, Rides.decimate(new float[] {1, Float.NaN, 3}).length);
  }

  @Test
  public void gpxHasTimeAndElevation()
  {
    String gpx = RideGpx.write(track(3, true), "RYDNEX 2023-11-14 22:13");
    assertTrue(gpx.contains("<trkpt lat=\"-6.900000\" lon=\"107.600000\"><ele>695.0</ele><time>2023-11-14T22:13:20Z</time>"));
    assertTrue(gpx.contains("<time>2023-11-14T22:13:26Z</time>"));
    assertTrue(gpx.contains("<name>RYDNEX 2023-11-14 22:13</name>"));
  }
}
