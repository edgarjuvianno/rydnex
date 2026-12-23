package id.moto.link;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import org.junit.Test;

/// Fixtures follow the URL shapes Google Maps and other apps produce. Replace them with real shared texts when a
/// format change breaks the parser.
public class PlaceLinkTest
{
  private static final double EPS = 1e-9;

  /// Redirects keyed by URL.
  private static final class FakeWeb implements PlaceLink.Web
  {
    final Map<String, String> redirects = new HashMap<>();
    final Map<String, String> rendered = new HashMap<>();
    int requests;
    int renders;

    @Override
    public String redirect(String url)
    {
      ++requests;
      return redirects.get(url);
    }

    @Override
    public String render(String url)
    {
      ++renders;
      return rendered.get(url);
    }
  }

  private static final String LONG_PLACE =
      "https://www.google.com/maps/place/Kopi+Toko+Djawa/@-6.9176012,107.6068411,17z/data=!3m1!4b1!4m6!3m5"
      + "!1s0x2e68e63b8c5f3b0b:0x4f2d1c7c9b5e1a2!8m2!3d-6.91766!4d107.60938!16s%2Fg%2F11c5l1l1l1?entry=ttu";

  @Test
  public void shortLinkWithNameAndAddress() throws IOException
  {
    FakeWeb web = new FakeWeb();
    web.redirects.put("https://maps.app.goo.gl/AbCdEf123", LONG_PLACE);
    PlaceLink.Result r = PlaceLink.parse(
        "Kopi Toko Djawa\nJl. Braga No.81, Braga, Kec. Sumur Bandung, Kota Bandung, Jawa Barat 40111\n"
            + "https://maps.app.goo.gl/AbCdEf123",
        web);
    assertEquals("Kopi Toko Djawa", r.name);
    assertEquals("Jl. Braga No.81, Braga, Kec. Sumur Bandung, Kota Bandung, Jawa Barat 40111", r.addr);
    assertEquals(-6.91766, r.lat, EPS);
    assertEquals(107.60938, r.lon, EPS);
    assertTrue("the !3d!4d pin beats the @ map centre", r.exact);
  }

  @Test
  public void bareShortLinkTakesNameFromUrl() throws IOException
  {
    FakeWeb web = new FakeWeb();
    web.redirects.put("https://maps.app.goo.gl/AbCdEf123", LONG_PLACE);
    PlaceLink.Result r = PlaceLink.parse("https://maps.app.goo.gl/AbCdEf123", web);
    assertEquals("Kopi Toko Djawa", r.name);
    assertEquals("", r.addr);
    assertEquals(-6.91766, r.lat, EPS);
  }

  @Test
  public void redirectChainAndConsentPage() throws IOException
  {
    FakeWeb web = new FakeWeb();
    web.redirects.put("https://maps.app.goo.gl/x", "https://goo.gl/maps/y");
    web.redirects.put("https://goo.gl/maps/y",
                      "https://consent.google.com/ml?continue=" + LONG_PLACE.replace(":", "%3A").replace("/", "%2F")
                          .replace("?", "%3F").replace("=", "%3D").replace("!", "%21")
                          + "&gl=NL");
    PlaceLink.Result r = PlaceLink.parse("https://maps.app.goo.gl/x", web);
    assertEquals(107.60938, r.lon, EPS);
    assertEquals(2, web.requests);
  }

  @Test
  public void relativeRedirect() throws IOException
  {
    FakeWeb web = new FakeWeb();
    web.redirects.put("https://maps.app.goo.gl/x", "/maps?q=-6.2,106.8");
    PlaceLink.Result r = PlaceLink.parse("https://maps.app.goo.gl/x", web);
    assertEquals(-6.2, r.lat, EPS);
    assertEquals(106.8, r.lon, EPS);
  }

  @Test
  public void mapCentreIsApproximate()
  {
    PlaceLink.Result r = PlaceLink.fromUrl("https://www.google.com/maps/@-6.9147,107.6098,15z?entry=ttu", "", "");
    assertEquals(-6.9147, r.lat, EPS);
    assertEquals(107.6098, r.lon, EPS);
    assertFalse(r.exact);
  }

  @Test
  public void coordinateQueryParameters()
  {
    PlaceLink.Result q = PlaceLink.fromUrl("https://maps.google.com/?q=-6.917,107.609", "", "");
    assertEquals(-6.917, q.lat, EPS);
    assertTrue(q.exact);
    PlaceLink.Result api = PlaceLink.fromUrl(
        "https://www.google.com/maps/search/?api=1&query=-7.79,110.36", "", "");
    assertEquals(110.36, api.lon, EPS);
    PlaceLink.Result ll = PlaceLink.fromUrl("https://maps.google.com/maps?ll=-8.65,115.21&z=14", "", "");
    assertEquals(-8.65, ll.lat, EPS);
    PlaceLink.Result dir = PlaceLink.fromUrl(
        "https://www.google.com/maps/dir/?api=1&destination=-6.2%2C106.8&travelmode=driving", "", "");
    assertEquals(106.8, dir.lon, EPS);
  }

  @Test
  public void textQueryBecomesNameWhenOnlyCentreIsKnown()
  {
    PlaceLink.Result r = PlaceLink.fromUrl(
        "https://www.google.com/maps/search/bengkel+jaya+motor/@-6.93,107.62,16z", "", "");
    assertFalse(r.exact);
    PlaceLink.Result q = PlaceLink.fromUrl("https://maps.google.com/maps?q=Bengkel+Jaya&ll=-6.93,107.62", "", "");
    assertEquals("Bengkel Jaya", q.name);
    assertTrue(q.exact);
  }

  @Test
  public void geoUris() throws IOException
  {
    FakeWeb web = new FakeWeb();
    PlaceLink.Result plain = PlaceLink.parse("geo:-6.91766,107.60938", web);
    assertEquals(-6.91766, plain.lat, EPS);
    PlaceLink.Result labelled = PlaceLink.parse("geo:0,0?q=-6.91766,107.60938(Kopi%20Toko%20Djawa)", web);
    assertEquals("Kopi Toko Djawa", labelled.name);
    assertEquals(107.60938, labelled.lon, EPS);
    PlaceLink.Result named = PlaceLink.parse("Meeting point\ngeo:-6.9,107.6;u=35?z=17", web);
    assertEquals("Meeting point", named.name);
    assertEquals(0, web.requests);
  }

  /// Real share from Google Maps (2026-12): the short link resolves to a feature id with no coordinates.
  private static final String FEATURE_ONLY =
      "https://www.google.com/maps/place/Sambal+Bakar+Indonesia,+Gg.+Dakota+Raya+No.48,+Sukaraja,+Cicendo,+Bandung"
      + "+City,+West+Java+40175/data=!4m2!3m1!1s0x2e68e50001ace1e3:0xf9b7f82357f63965!18m1!1e1?utm_source=mstt_1"
      + "&entry=gps&coh=192189";

  @Test
  public void featureOnlyLinkIsRenderedForThePin() throws IOException
  {
    FakeWeb web = new FakeWeb();
    web.redirects.put("https://maps.app.goo.gl/vFcudnQjubN7syBr8", FEATURE_ONLY);
    web.rendered.put(FEATURE_ONLY,
                     "https://www.google.com/maps/place/Sambal+Bakar+Indonesia/@-6.8940,107.5800,17z/data=!4m6!3m5"
                         + "!1s0x2e68e50001ace1e3:0xf9b7f82357f63965!8m2!3d-6.8941234!4d107.5801234!16s%2Fg%2F11");
    PlaceLink.Result r = PlaceLink.parse("https://maps.app.goo.gl/vFcudnQjubN7syBr8", web);
    assertEquals("Sambal Bakar Indonesia", r.name);
    assertEquals("Gg. Dakota Raya No.48, Sukaraja, Cicendo, Bandung City, West Java 40175", r.addr);
    assertEquals(-6.8941234, r.lat, EPS);
    assertEquals(107.5801234, r.lon, EPS);
    assertTrue(r.exact);
  }

  @Test
  public void renderedPageWithoutPinFindsNothing() throws IOException
  {
    // A page that only got as far as its map centre: that centre comes from the viewer's IP.
    FakeWeb web = new FakeWeb();
    web.redirects.put("https://maps.app.goo.gl/c", FEATURE_ONLY);
    web.rendered.put(FEATURE_ONLY, "https://www.google.com/maps/@-6.8911104,107.5970048,13z");
    assertNull(PlaceLink.parse("https://maps.app.goo.gl/c", web));
    web.rendered.clear();
    assertNull(PlaceLink.parse("https://maps.app.goo.gl/c", web));
  }

  @Test
  public void polbanShareLink() throws IOException
  {
    FakeWeb web = new FakeWeb();
    web.redirects.put("https://maps.app.goo.gl/Loi8kMPaGMJgG5YKA",
                      "https://www.google.com/maps/place/Politeknik+Negeri+Bandung/@-6.8785321,107.5623504,15z/data="
                          + "!4m6!3m5!1s0x2e68e420abc30acf:0x10569255865460a5!8m2!3d-6.8722074!4d107.5737725!16s%2Fg"
                          + "%2F121p7nx4!18m1!1e1?entry=tts&g_ep=EgoyMDI2MTEyMy4wIOC7DCoASAFQAw%3D%3D");
    PlaceLink.Result r = PlaceLink.parse("https://maps.app.goo.gl/Loi8kMPaGMJgG5YKA", web);
    assertEquals("Politeknik Negeri Bandung", r.name);
    assertEquals(-6.8722074, r.lat, EPS);
    assertEquals(107.5737725, r.lon, EPS);
    assertTrue(r.exact);
    assertEquals("no page load when the link already has the pin", 0, web.renders);
  }

  @Test
  public void noLocation() throws IOException
  {
    FakeWeb web = new FakeWeb();
    assertNull(PlaceLink.parse("Just some text", web));
    assertNull(PlaceLink.parse("geo:0,0?q=coffee", web));
    assertNull(PlaceLink.parse("See https://example.com/maps/page.", web));
    assertEquals("only Google Maps pages are loaded", 0, web.renders);
  }

  @Test
  public void rejectsOutOfRangeCoordinates()
  {
    assertNull(PlaceLink.fromUrl("https://maps.google.com/?q=95.0,10.0", "", ""));
  }

  private static PlaceLink.Result parse(String text) throws IOException
  {
    return PlaceLink.parse(text, new FakeWeb());
  }

  @Test
  public void wazeLongLink() throws IOException
  {
    PlaceLink.Result r = parse("Gedung Sate\nhttps://waze.com/ul?ll=-6.90240%2C107.61870&navigate=yes&zoom=17");
    assertEquals(-6.9024, r.lat, EPS);
    assertEquals(107.6187, r.lon, EPS);
    assertTrue(r.exact);
    assertEquals("Gedung Sate", r.name);
  }

  @Test
  public void wazeToParameter() throws IOException
  {
    PlaceLink.Result r = parse("https://www.waze.com/ul?to=ll.-6.9024,107.6187");
    assertEquals(-6.9024, r.lat, EPS);
    assertEquals(107.6187, r.lon, EPS);
  }

  @Test
  public void wazeShortLinkIsFollowed() throws IOException
  {
    FakeWeb web = new FakeWeb();
    web.redirects.put("https://waze.com/ul/hqqx3bz", "https://www.waze.com/live-map/directions?to=ll.-6.9024%2C107.6187");
    PlaceLink.Result r = PlaceLink.parse("Shared from Waze: https://waze.com/ul/hqqx3bz", web);
    assertEquals(-6.9024, r.lat, EPS);
    assertEquals(107.6187, r.lon, EPS);
  }

  @Test
  public void osmAnd() throws IOException
  {
    PlaceLink.Result r = parse("https://osmand.net/go?lat=-6.9024&lon=107.6187&z=16");
    assertEquals(-6.9024, r.lat, EPS);
    assertEquals(107.6187, r.lon, EPS);
    assertTrue(r.exact);
    r = parse("https://osmand.net/map?pin=-6.9024,107.6187#16/-6.9/107.6");
    assertEquals(-6.9024, r.lat, EPS);
  }

  @Test
  public void openStreetMapMarkerBeatsCentre() throws IOException
  {
    PlaceLink.Result r = parse("https://www.openstreetmap.org/?mlat=-6.9024&mlon=107.6187#map=17/-6.9000/107.6000");
    assertEquals(-6.9024, r.lat, EPS);
    assertTrue(r.exact);
    r = parse("https://www.openstreetmap.org/#map=17/-6.9000/107.6000");
    assertEquals(-6.9, r.lat, EPS);
    assertFalse("only the map centre", r.exact);
  }

  @Test
  public void hereWeGo() throws IOException
  {
    PlaceLink.Result r = parse("https://wego.here.com/?map=-6.9024,107.6187,17,normal");
    assertEquals(-6.9024, r.lat, EPS);
    assertEquals(107.6187, r.lon, EPS);
  }

  @Test
  public void organicMapsLink() throws IOException
  {
    // Vectors from libs/ge0/ge0_tests/parser_tests.cpp.
    PlaceLink.Result r = parse("ge0://Bzqqqqqqqq/Cafe_Mocha");
    assertEquals(45, r.lat, 1e-5);
    assertEquals(45, r.lon, 1e-5);
    assertEquals("Cafe Mocha", r.name);
    r = parse("Look: https://ge0.me/Byqqqqqqqq/Name");
    assertEquals(45, r.lat, 1e-5);
    assertEquals(0, r.lon, 1e-5);
    assertEquals("Name", r.name);
    assertNull(parse("ge0://short"));
  }

  @Test
  public void plainCoordinates() throws IOException
  {
    PlaceLink.Result r = parse("-6.9024, 107.6187");
    assertEquals(-6.9024, r.lat, EPS);
    assertEquals(107.6187, r.lon, EPS);
    r = parse("Gedung Sate -6.90240 107.61870");
    assertEquals(107.6187, r.lon, EPS);
    assertEquals("Gedung Sate", r.name);
  }

  @Test
  public void ordinaryNumbersAreNotCoordinates() throws IOException
  {
    assertNull(parse("see you at 10.5, 20.5 or 3 pm"));
    assertNull(parse("call 0812 3456 7890"));
  }
}
