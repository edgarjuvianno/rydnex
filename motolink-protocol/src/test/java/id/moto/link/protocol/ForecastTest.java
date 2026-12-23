package id.moto.link.protocol;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;

public class ForecastTest
{
  /// Real Open-Meteo answer for Bandung, fetched 2026-12-01 14:45 local time (a stormy afternoon).
  private static String fixture() throws IOException
  {
    try (InputStream in = ForecastTest.class.getResourceAsStream("/open-meteo-bandung.json"))
    {
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
  }

  @Test
  public void parsesOpenMeteo() throws Exception
  {
    Messages.Weather w = Forecast.parse(fixture(), "Bandung", 1764575100L);
    assertEquals("Bandung", w.city);
    assertEquals(95, w.code);
    assertEquals(25, w.temp);
    assertEquals(29, w.hi);
    assertEquals(21, w.lo);
    assertEquals(1764575100L, w.time);
    assertEquals(Forecast.HOURS, w.hours.size());
    Messages.Weather.Hour first = w.hours.get(0);
    assertEquals("starts at the current hour", 14, first.hour);
    assertEquals(53, first.code);
    assertEquals(80, first.pop);
    assertEquals(0.7, first.mm, 1e-9);
    assertEquals(25, first.temp);
    assertEquals("crosses midnight", 0, w.hours.get(10).hour);
    assertEquals("Rain now · 80%", Forecast.rainHint(w));
  }

  @Test
  public void rainHintLooksAhead()
  {
    Messages.Weather dry = weather(new int[] {10, 20, 30}, new double[] {0, 0, 0});
    assertEquals("", Forecast.rainHint(dry));
    assertNull(Forecast.nextRain(dry));
    Messages.Weather later = weather(new int[] {10, 20, 70}, new double[] {0, 0, 0.1});
    assertEquals("Rain around 16:00 · 70%", Forecast.rainHint(later));
    Messages.Weather heavy = weather(new int[] {10, 30, 10}, new double[] {0, 0.6, 0});
    assertEquals("enough millimetres count even at low odds", 15, Forecast.nextRain(heavy).hour);
  }

  @Test
  public void namesAndEmoji()
  {
    assertEquals("Clear", Forecast.name(0));
    assertEquals("Partly cloudy", Forecast.name(2));
    assertEquals("Cloudy", Forecast.name(3));
    assertEquals("Drizzle", Forecast.name(53));
    assertEquals("Rain", Forecast.name(81));
    assertEquals("Thunderstorm", Forecast.name(95));
    assertTrue(!Forecast.emoji(61).isEmpty());
  }

  @Test
  public void cityFromNominatim()
  {
    assertEquals("Bandung", Forecast.parseCity("{\"place_id\":1,\"name\":\"Bandung\",\"address\":{}}"));
    assertEquals("", Forecast.parseCity("<html>busy</html>"));
  }

  @Test
  public void rejectsBrokenAnswers()
  {
    assertThrows(ProtocolException.class, () -> Forecast.parse("{\"error\":true}", "", 1));
    assertThrows(ProtocolException.class,
                 () -> Forecast.parse("{\"current\":{\"time\":\"2026-12-01T14:45\"},\"hourly\":{\"time\":[]}}", "", 1));
  }

  private static Messages.Weather weather(int[] pop, double[] mm)
  {
    Messages.Weather.Hour[] hours = new Messages.Weather.Hour[pop.length];
    for (int i = 0; i < pop.length; ++i)
      hours[i] = new Messages.Weather.Hour(14 + i, 3, pop[i], mm[i], 24);
    return new Messages.Weather("", 3, 24, 28, 19, 1, pop.length == 0 ? Collections.emptyList() : Arrays.asList(hours));
  }
}
