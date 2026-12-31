package id.moto.link.protocol;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public class MessagesTest
{
  @Test
  public void helloRoundTrip() throws ProtocolException
  {
    Message m = Messages.hello("1.0.0", "Pixel \"8\" ✓");
    assertEquals(Protocol.HELLO, m.type);
    assertEquals("{\"v\":1,\"m\":" + Protocol.MINOR + ",\"app\":\"1.0.0\",\"name\":\"Pixel \\\"8\\\" ✓\"}", m.text());
    Messages.Hello h = Messages.parseHello(m);
    assertEquals(Protocol.VERSION, h.version);
    assertEquals("1.0.0", h.app);
    assertEquals("Pixel \"8\" ✓", h.name);
    assertTrue(Protocol.isCompatible(h.version));
  }

  @Test
  public void helloCarriesPin() throws ProtocolException
  {
    assertEquals("", Messages.parseHello(Messages.hello("1.5.0", "A")).pin);
    Message m = Messages.hello("1.6.0", "A", "0427");
    assertEquals("0427", Messages.parseHello(m).pin);
    assertTrue(m.text().endsWith(",\"pin\":\"0427\"}"));
  }

  @Test
  public void pairRefusedRoundTrip() throws ProtocolException
  {
    Message m = Messages.pairRefused(2);
    assertEquals(Protocol.PAIR_REFUSED, m.type);
    assertEquals(2, Messages.parsePairRefused(m));
    assertEquals(0, Messages.parsePairRefused(Message.json(Protocol.PAIR_REFUSED, "{}")));
    assertThrows(ProtocolException.class, () -> Messages.parsePairRefused(Messages.ping(1)));
  }

  @Test
  public void forgottenHasItsOwnType()
  {
    assertEquals(Protocol.FORGOTTEN, Messages.forgotten().type);
    assertEquals("forgotten", Protocol.typeName(Protocol.FORGOTTEN));
  }

  @Test
  public void helloFromNewerPeerParses() throws ProtocolException
  {
    Messages.Hello h = Messages.parseHello(Message.json(Protocol.HELLO, "{\"v\":2,\"app\":\"2.0\",\"x\":[1,{}]}"));
    assertEquals(2, h.version);
    assertEquals("", h.name);
    assertFalse(Protocol.isCompatible(h.version));
  }

  @Test
  public void helloNeedsVersion()
  {
    assertThrows(ProtocolException.class, () -> Messages.parseHello(Message.json(Protocol.HELLO, "{\"app\":\"1\"}")));
    assertThrows(ProtocolException.class, () -> Messages.parseHello(Message.json(Protocol.HELLO, "[1]")));
    assertThrows(ProtocolException.class, () -> Messages.parseHello(Messages.battery(5, false)));
  }

  @Test
  public void batteryRoundTrip() throws ProtocolException
  {
    Message m = Messages.battery(77, true);
    assertEquals("{\"level\":77,\"charging\":true}", m.text());
    Messages.Battery b = Messages.parseBattery(m);
    assertEquals(77, b.level);
    assertTrue(b.charging);
    assertEquals(-1, b.signal);
    assertEquals("", b.net);
    assertThrows(ProtocolException.class,
                 () -> Messages.parseBattery(Message.json(Protocol.BATTERY, "{\"level\":101}")));
  }

  @Test
  public void batterySignal() throws ProtocolException
  {
    Message m = Messages.battery(55, false, 3, "4G");
    assertEquals("{\"level\":55,\"charging\":false,\"signal\":3,\"net\":\"4G\"}", m.text());
    Messages.Battery b = Messages.parseBattery(m);
    assertEquals(3, b.signal);
    assertEquals("4G", b.net);
    // Out of range bars read as unknown rather than failing the whole message.
    b = Messages.parseBattery(Message.json(Protocol.BATTERY, "{\"level\":5,\"signal\":9}"));
    assertEquals(-1, b.signal);
  }

  @Test
  public void pingPong() throws ProtocolException
  {
    assertEquals(1764483120123L, Messages.parseTime(Messages.ping(1764483120123L)));
    assertEquals(42L, Messages.parseTime(Messages.pong(42L)));
    assertThrows(ProtocolException.class, () -> Messages.parseTime(Messages.battery(1, false)));
  }

  @Test
  public void jsonValues() throws ProtocolException
  {
    Map<String, Object> o = Json.parseObject(
        " { \"a\" : -12 , \"b\":1.5e2,\"c\":\"x\\n\\u00e9\\/\",\"d\":[true,false,null],\"e\":{},\"f\":[] } ");
    assertEquals(-12L, o.get("a"));
    assertEquals(150.0, o.get("b"));
    assertEquals("x\né/", o.get("c"));
    assertEquals(Arrays.asList(true, false, null), o.get("d"));
    assertTrue(((Map<?, ?>) o.get("e")).isEmpty());
    assertTrue(((List<?>) o.get("f")).isEmpty());
    assertEquals(150, Json.getInt(o, "b", 0));
    assertEquals(7, Json.getInt(o, "missing", 7));
    assertEquals("fallback", Json.getString(o, "a", "fallback"));
  }

  @Test
  public void jsonWriteRoundTrip() throws ProtocolException
  {
    Map<String, Object> o = new LinkedHashMap<>();
    o.put("s", "tab\tquote\"slash\\ctrl\u0001");
    o.put("n", 3);
    o.put("d", -6.91766);
    o.put("nan", Double.NaN);
    o.put("list", Arrays.asList(1, "two", null));
    String text = Json.write(o);
    Map<String, Object> back = Json.parseObject(text);
    assertEquals(o.get("s"), back.get("s"));
    assertEquals(3L, back.get("n"));
    assertEquals(-6.91766, back.get("d"));
    assertNull(back.get("nan"));
    assertEquals(Arrays.asList(1L, "two", null), back.get("list"));
  }

  @Test
  public void jsonRejectsMalformed()
  {
    for (String bad : new String[] {"", "{", "{\"a\"}", "{\"a\":}", "[1,]", "{\"a\":1}x", "\"\\q\"", "tru", "-",
                                    "{a:1}", "\"\\u12\""})
      assertThrows(bad, ProtocolException.class, () -> Json.parse(bad));
    StringBuilder deep = new StringBuilder();
    for (int i = 0; i < 100; ++i)
      deep.append('[');
    assertThrows(ProtocolException.class, () -> Json.parse(deep.toString()));
  }

  @Test
  public void bigIntegerFallsBackToDouble() throws ProtocolException
  {
    assertEquals(1e20, Json.parse("100000000000000000000"));
  }
  @Test
  public void notifRoundTrip() throws ProtocolException
  {
    String hash = Messages.iconHash("com.whatsapp:241");
    Message m = Messages.notif(
        new Messages.Notif("0|com.whatsapp|1|null|10123", "WhatsApp", "Raka", "Udah otw?", 1764483120L, hash));
    assertEquals(Protocol.NOTIF, m.type);
    Messages.Notif n = Messages.parseNotif(m);
    assertEquals("0|com.whatsapp|1|null|10123", n.id);
    assertEquals("WhatsApp", n.app);
    assertEquals("Raka", n.title);
    assertEquals("Udah otw?", n.text);
    assertEquals(1764483120L, n.time);
    assertEquals(hash, n.icon);
  }

  @Test
  public void notifWithoutIconOmitsIt() throws ProtocolException
  {
    Message m = Messages.notif(new Messages.Notif("k", "Gmail", "KAI", "", 1L, ""));
    assertFalse(m.text().contains("icon"));
    assertEquals("", Messages.parseNotif(m).icon);
  }

  @Test
  public void notifNeedsId()
  {
    assertThrows(ProtocolException.class,
                 () -> Messages.parseNotif(Message.json(Protocol.NOTIF, "{\"app\":\"Gmail\"}")));
  }

  @Test
  public void notifClearRoundTrip() throws ProtocolException
  {
    List<String> ids = Arrays.asList("0|com.whatsapp|1|null|10123", "burst|org.telegram.messenger");
    assertEquals(ids, Messages.parseNotifClear(Messages.notifClear(ids)));
    assertTrue(Messages.parseNotifClear(Message.json(Protocol.NOTIF_CLEAR, "{}")).isEmpty());
    assertEquals(Arrays.asList("a"),
                 Messages.parseNotifClear(Message.json(Protocol.NOTIF_CLEAR, "{\"ids\":[\"a\",\"\",3]}")));
  }

  @Test
  public void notifRemovedRoundTrip() throws ProtocolException
  {
    assertEquals("0|com.whatsapp|1|null|10123",
                 Messages.parseNotifRemoved(Messages.notifRemoved("0|com.whatsapp|1|null|10123")));
    assertThrows(ProtocolException.class, () -> Messages.parseNotifRemoved(Message.json(Protocol.NOTIF_REMOVED, "{}")));
  }

  @Test
  public void iconHashIsStableHex()
  {
    String h = Messages.iconHash("com.whatsapp:241");
    assertEquals(Protocol.ICON_HASH_BYTES * 2, h.length());
    assertTrue(Messages.isIconHash(h));
    assertEquals(h, Messages.iconHash("com.whatsapp:241"));
    assertFalse(h.equals(Messages.iconHash("com.whatsapp:242")));
    assertFalse(Messages.isIconHash("A1B2C3D4E5F60718"));
    assertFalse(Messages.isIconHash("a1b2c3"));
    assertFalse(Messages.isIconHash("../../etc/passwd"));
  }

  @Test
  public void iconRequestRoundTrip() throws ProtocolException
  {
    String h = Messages.iconHash("x");
    assertEquals(h, Messages.parseIconRequest(Messages.iconRequest(h)));
    assertThrows(ProtocolException.class,
                 () -> Messages.parseIconRequest(Message.json(Protocol.ICON_REQ, "{\"icon\":\"../a\"}")));
  }

  @Test
  public void iconRoundTrip() throws ProtocolException
  {
    String h = "a1b2c3d4e5f60718";
    byte[] png = {(byte) 0x89, 'P', 'N', 'G', 0, (byte) 0xFF};
    Message m = Messages.icon(h, png);
    assertEquals(Protocol.ICON, m.type);
    assertEquals(Protocol.ICON_HASH_BYTES + png.length, m.payload.length);
    Messages.Icon icon = Messages.parseIcon(m);
    assertEquals(h, icon.hash);
    assertTrue(Arrays.equals(png, icon.png));
    assertThrows(ProtocolException.class, () -> Messages.parseIcon(new Message(Protocol.ICON, new byte[8])));
  }

  @Test
  public void iconSurvivesFraming() throws ProtocolException
  {
    byte[] png = new byte[3000];
    for (int i = 0; i < png.length; ++i)
      png[i] = (byte) i;
    Message m = Messages.icon("0011223344556677", png);
    Reassembler r = new Reassembler();
    Message out = null;
    for (byte[] p : new Framer().encode(m, Protocol.packetSize(185)))
      out = r.feed(p);
    assertEquals(m, out);
  }

  @Test
  public void callRoundTrip() throws ProtocolException
  {
    Message ringing = Messages.call(new Messages.Call(Messages.Call.RINGING, "Ibu", "WhatsApp"));
    Messages.Call c = Messages.parseCall(ringing);
    assertTrue(c.isRinging());
    assertEquals("Ibu", c.name);
    assertEquals("WhatsApp", c.app);

    Message idle = Messages.call(new Messages.Call(Messages.Call.IDLE, "Ibu", "WhatsApp"));
    assertEquals("{\"state\":\"idle\"}", idle.text());
    assertFalse(Messages.parseCall(idle).isRinging());
    assertThrows(ProtocolException.class, () -> Messages.parseCall(Message.json(Protocol.CALL, "{}")));
  }
  @Test
  public void placeRoundTrip() throws ProtocolException
  {
    Message m = Messages.place(new Messages.Place("p7", "Kopi Toko Djawa", "Jl. Braga No.81, Bandung", -6.91766,
                                                  107.60938, true, Messages.Place.NAVIGATE));
    assertEquals(Protocol.PLACE, m.type);
    Messages.Place p = Messages.parsePlace(m);
    assertEquals("p7", p.id);
    assertEquals("Kopi Toko Djawa", p.name);
    assertEquals("Jl. Braga No.81, Bandung", p.addr);
    assertEquals(-6.91766, p.lat, 0);
    assertEquals(107.60938, p.lon, 0);
    assertTrue(p.exact);
    assertEquals(Messages.Place.NAVIGATE, p.action);
  }

  @Test
  public void placeChecksCoordinatesAndAction() throws ProtocolException
  {
    assertThrows(ProtocolException.class,
                 () -> Messages.parsePlace(Message.json(Protocol.PLACE, "{\"id\":\"a\",\"lat\":91,\"lon\":0}")));
    assertThrows(ProtocolException.class,
                 () -> Messages.parsePlace(Message.json(Protocol.PLACE, "{\"id\":\"a\",\"lat\":1}")));
    assertThrows(ProtocolException.class,
                 () -> Messages.parsePlace(Message.json(Protocol.PLACE, "{\"lat\":1,\"lon\":2}")));
    Messages.Place p = Messages.parsePlace(
        Message.json(Protocol.PLACE, "{\"id\":\"a\",\"lat\":-6,\"lon\":107,\"action\":\"teleport\"}"));
    assertEquals("unknown actions fall back to showing the place", Messages.Place.SHOW, p.action);
    assertTrue(p.exact);
    assertEquals(-6.0, p.lat, 0);
  }

  @Test
  public void placeAckRoundTrip() throws ProtocolException
  {
    assertEquals("p7", Messages.parsePlaceAck(Messages.placeAck("p7")));
    Messages.Ack legacy = Messages.parsePlaceAckFull(Messages.placeAck("p7"));
    assertEquals("p7", legacy.id);
    assertTrue(legacy.ok);
    assertEquals("", legacy.error);

    Message okMsg = Messages.placeAck("p8", true, "");
    assertEquals("{\"id\":\"p8\",\"ok\":true}", okMsg.text());
    Messages.Ack okAck = Messages.parsePlaceAckFull(okMsg);
    assertEquals("p8", okAck.id);
    assertTrue(okAck.ok);
    assertEquals("", okAck.error);
    assertEquals("p8", Messages.parsePlaceAck(okMsg));

    Message failMsg = Messages.placeAck("p9", false, "no_route");
    assertEquals("{\"id\":\"p9\",\"ok\":false,\"err\":\"no_route\"}", failMsg.text());
    Messages.Ack failAck = Messages.parsePlaceAckFull(failMsg);
    assertEquals("p9", failAck.id);
    assertFalse(failAck.ok);
    assertEquals("no_route", failAck.error);
    assertEquals("p9", Messages.parsePlaceAck(failMsg));

    assertThrows(ProtocolException.class, () -> Messages.parsePlaceAck(Message.json(Protocol.PLACE_ACK, "{}")));
    assertThrows(ProtocolException.class, () -> Messages.parsePlaceAckFull(Message.json(Protocol.PLACE_ACK, "{}")));
  }

  @Test
  public void tripAckRoundTrip() throws ProtocolException
  {
    assertEquals("t1", Messages.parseTripAck(Messages.tripAck("t1")));
    Messages.Ack legacy = Messages.parseTripAckFull(Messages.tripAck("t1"));
    assertEquals("t1", legacy.id);
    assertTrue(legacy.ok);
    assertEquals("", legacy.error);

    Message okMsg = Messages.tripAck("t2", true, "");
    assertEquals("{\"id\":\"t2\",\"ok\":true}", okMsg.text());
    Messages.Ack okAck = Messages.parseTripAckFull(okMsg);
    assertEquals("t2", okAck.id);
    assertTrue(okAck.ok);
    assertEquals("", okAck.error);

    Message failMsg = Messages.tripAck("t3", false, "import_failed");
    assertEquals("{\"id\":\"t3\",\"ok\":false,\"err\":\"import_failed\"}", failMsg.text());
    Messages.Ack failAck = Messages.parseTripAckFull(failMsg);
    assertEquals("t3", failAck.id);
    assertFalse(failAck.ok);
    assertEquals("import_failed", failAck.error);

    assertThrows(ProtocolException.class, () -> Messages.parseTripAckFull(Message.json(Protocol.TRIP_ACK, "{}")));
  }
  @Test
  public void weatherRoundTrip() throws ProtocolException
  {
    Messages.Weather w = new Messages.Weather(
        "Bandung", 3, 24, 28, 19, 1764482280L,
        Arrays.asList(new Messages.Weather.Hour(14, 61, 70, 1.2, 23), new Messages.Weather.Hour(15, 3, 20, 0, 22)));
    Message m = Messages.weather(w);
    assertEquals(Protocol.WEATHER, m.type);
    Messages.Weather out = Messages.parseWeather(m);
    assertEquals("Bandung", out.city);
    assertEquals(3, out.code);
    assertEquals(24, out.temp);
    assertEquals(28, out.hi);
    assertEquals(19, out.lo);
    assertEquals(1764482280L, out.time);
    assertEquals(2, out.hours.size());
    Messages.Weather.Hour h = out.hours.get(0);
    assertEquals(14, h.hour);
    assertEquals(61, h.code);
    assertEquals(70, h.pop);
    assertEquals(1.2, h.mm, 0);
    assertEquals(23, h.temp);
    assertEquals("stored text parses the same", 2, Messages.parseWeather(m.text()).hours.size());
  }

  @Test
  public void weatherNeedsTimeAndCode()
  {
    assertThrows(ProtocolException.class, () -> Messages.parseWeather(Message.json(Protocol.WEATHER, "{\"code\":3}")));
    assertThrows(ProtocolException.class, () -> Messages.parseWeather("{\"t\":5}"));
  }
  @Test
  public void findRoundTrip() throws ProtocolException
  {
    assertTrue(Messages.parseRing(Messages.find(true)));
    assertFalse(Messages.parseRing(Messages.find(false)));
    assertEquals(Protocol.FIND_STATE, Messages.findState(false).type);
    assertFalse(Messages.parseRing(Messages.findState(false)));
    assertThrows(ProtocolException.class, () -> Messages.parseRing(Message.json(Protocol.FIND, "{}")));
    assertThrows(ProtocolException.class, () -> Messages.parseRing(Messages.placeAck("x")));
  }

  @Test
  public void navTurnRoundTrip() throws ProtocolException
  {
    Messages.NavTurn t = new Messages.NavTurn(true, "ROUNDABOUT", 2, 180, "Jl. Asia Afrika", 4200, 540);
    Message m = Messages.navTurn(t);
    assertEquals(Protocol.NAV_TURN, m.type);
    Messages.NavTurn out = Messages.parseNavTurn(m);
    assertTrue(out.active);
    assertEquals("ROUNDABOUT", out.dir);
    assertEquals(2, out.exit);
    assertEquals(180, out.distMeters);
    assertEquals("Jl. Asia Afrika", out.street);
    assertEquals(4200, out.remMeters);
    assertEquals(540, out.remSeconds);

    Messages.NavTurn cleared = Messages.parseNavTurn(Messages.navTurnClear());
    assertFalse(cleared.active);
    assertEquals("{\"on\":false}", Messages.navTurnClear().text());
  }
}
