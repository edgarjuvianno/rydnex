package id.moto.link.protocol;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/// Weather helpers both apps share: reading Open-Meteo's answer, naming WMO codes, and when to warn about rain.
public final class Forecast
{
  /// The head unit warns when an hour reaches this chance of rain or {@link #WET_MM}.
  public static final int WET_POP = 60;
  public static final double WET_MM = 0.5;
  public static final int HOURS = 12;

  private Forecast() {}

  public static String url(double lat, double lon)
  {
    return String.format(Locale.ROOT,
                         "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f"
                             + "&current=temperature_2m,weather_code"
                             + "&hourly=temperature_2m,weather_code,precipitation_probability,precipitation"
                             + "&daily=temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=2",
                         lat, lon);
  }

  /// Turns Open-Meteo's JSON into the weather message, keeping {@link #HOURS} hours from the current one.
  @SuppressWarnings("unchecked")
  public static Messages.Weather parse(String json, String city, long nowSeconds) throws ProtocolException
  {
    Map<String, Object> root = Json.parseObject(json);
    if (!(root.get("current") instanceof Map) || !(root.get("hourly") instanceof Map))
      throw new ProtocolException("no current or hourly weather");
    Map<String, Object> current = (Map<String, Object>) root.get("current");
    Map<String, Object> hourly = (Map<String, Object>) root.get("hourly");
    String now = Json.getString(current, "time", "");
    if (now.length() < 13)
      throw new ProtocolException("no current time");
    List<?> times = list(hourly, "time");
    int first = -1;
    for (int i = 0; i < times.size() && first < 0; ++i)
      if (times.get(i) instanceof String t && t.startsWith(now.substring(0, 13)))
        first = i;
    if (first < 0)
      throw new ProtocolException("current hour not in the hourly list");
    List<Messages.Weather.Hour> hours = new ArrayList<>();
    for (int i = first; i < Math.min(times.size(), first + HOURS); ++i)
    {
      String t = (String) times.get(i);
      hours.add(new Messages.Weather.Hour(Integer.parseInt(t.substring(11, 13)), (int) num(hourly, "weather_code", i),
                                          (int) Math.round(num(hourly, "precipitation_probability", i)),
                                          num(hourly, "precipitation", i),
                                          (int) Math.round(num(hourly, "temperature_2m", i))));
    }
    int hi = Integer.MIN_VALUE;
    int lo = Integer.MIN_VALUE;
    if (root.get("daily") instanceof Map)
    {
      Map<String, Object> daily = (Map<String, Object>) root.get("daily");
      if (!list(daily, "temperature_2m_max").isEmpty())
      {
        hi = (int) Math.round(num(daily, "temperature_2m_max", 0));
        lo = (int) Math.round(num(daily, "temperature_2m_min", 0));
      }
    }
    return new Messages.Weather(city, Json.getInt(current, "weather_code", 0),
                                (int) Math.round(Json.getDouble(current, "temperature_2m", 0)), hi, lo, nowSeconds,
                                hours);
  }

  /// City name from Nominatim's reverse geocoding at city zoom, or "".
  public static String parseCity(String json)
  {
    try
    {
      return Json.getString(Json.parseObject(json), "name", "");
    }
    catch (ProtocolException e)
    {
      return "";
    }
  }

  public static String nominatimUrl(double lat, double lon)
  {
    return String.format(Locale.ROOT,
                         "https://nominatim.openstreetmap.org/reverse?format=jsonv2&zoom=10&accept-language=en"
                             + "&lat=%.4f&lon=%.4f",
                         lat, lon);
  }

  public static boolean isWet(Messages.Weather.Hour h)
  {
    return h.pop >= WET_POP || h.mm >= WET_MM;
  }

  /// The first coming hour (after the current one) that is wet, or null.
  public static Messages.Weather.Hour nextRain(Messages.Weather w)
  {
    for (int i = 1; i < w.hours.size(); ++i)
      if (isWet(w.hours.get(i)))
        return w.hours.get(i);
    return null;
  }

  /// "Rain around 14:00 · 70%", "Rain now · 80%", or "" when the coming hours look dry.
  public static String rainHint(Messages.Weather w)
  {
    if (!w.hours.isEmpty() && isWet(w.hours.get(0)))
      return "Rain now · " + w.hours.get(0).pop + "%";
    Messages.Weather.Hour h = nextRain(w);
    return h == null ? "" : String.format(Locale.ROOT, "Rain around %02d:00 · %d%%", h.hour, h.pop);
  }

  /// Short name of a WMO weather code.
  public static String name(int code)
  {
    if (code == 0)
      return "Clear";
    if (code <= 2)
      return "Partly cloudy";
    if (code == 3)
      return "Cloudy";
    if (code == 45 || code == 48)
      return "Fog";
    if (code >= 51 && code <= 57)
      return "Drizzle";
    if (code >= 61 && code <= 67 || code >= 80 && code <= 82)
      return "Rain";
    if (code >= 71 && code <= 77 || code == 85 || code == 86)
      return "Snow";
    if (code >= 95)
      return "Thunderstorm";
    return "Cloudy";
  }

  /// Emoji for a WMO weather code.
  public static String emoji(int code)
  {
    if (code == 0)
      return "☀️";
    if (code <= 2)
      return "⛅";
    if (code == 45 || code == 48)
      return "🌫️";
    if (code >= 51 && code <= 67 || code >= 80 && code <= 82)
      return "🌧️";
    if (code >= 71 && code <= 77 || code == 85 || code == 86)
      return "❄️";
    if (code >= 95)
      return "⛈️";
    return "☁️";
  }

  private static List<?> list(Map<String, Object> o, String key)
  {
    Object v = o.get(key);
    return v instanceof List<?> l ? l : Collections.emptyList();
  }

  /// A number from one of Open-Meteo's arrays; missing values (null) count as 0.
  private static double num(Map<String, Object> o, String key, int i)
  {
    List<?> l = list(o, key);
    return i < l.size() && l.get(i) instanceof Number n ? n.doubleValue() : 0;
  }
}
