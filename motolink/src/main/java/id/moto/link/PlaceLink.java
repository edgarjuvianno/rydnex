package id.moto.link;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/// Finds a place in text shared by a maps app. Pure Java: the network goes through {@link Web} so the parser runs
/// in JVM tests. Tried in order, first hit wins:
/// 1. a geo: URI;
/// 2. the URL in the text, after following short-link redirects without cookies;
/// 3. a !3d…!4d… pin, then q= / ll= / query= / destination= coordinates (exact);
/// 4. an @lat,lon map centre (approximate);
/// 5. the pin the page itself adds when loaded in a browser engine: newer Google Maps share links resolve to
///    /maps/place/Name,+Address/data=…!1s<feature id> with no coordinates at all.
/// The page itself is never scraped: its map centre comes from the viewer's IP, not from the place.
final class PlaceLink
{
  /// Network access, stubbed in tests.
  interface Web
  {
    /// The Location header of a GET to {@code url}, or null when it doesn't redirect.
    String redirect(String url) throws IOException;

    /// Opens {@code url} in a real browser engine and returns the first address it moves to that carries a
    /// !3d…!4d… pin, or null. Google Maps' scripts add the pin to links that come without one.
    String render(String url);

    /// Called with every URL the parser looks at, for diagnostics.
    default void trace(String url) {}
  }

  static final class Result
  {
    final String name;
    final String addr;
    final double lat;
    final double lon;
    final boolean exact;

    Result(String name, String addr, double lat, double lon, boolean exact)
    {
      this.name = name;
      this.addr = addr;
      this.lat = lat;
      this.lon = lon;
      this.exact = exact;
    }
  }

  private static final int MAX_REDIRECTS = 6;
  private static final String NUM = "(-?\\d{1,3}(?:\\.\\d+)?)";
  private static final Pattern GEO = Pattern.compile("geo:" + NUM + "," + NUM + "(?:[^\\s?]*)(\\?\\S*)?");
  private static final Pattern URL = Pattern.compile("https?://\\S+", Pattern.CASE_INSENSITIVE);
  private static final Pattern PIN = Pattern.compile("!3d" + NUM + "!4d" + NUM);
  private static final Pattern PAIR = Pattern.compile("^\\s*" + NUM + "\\s*,\\s*" + NUM + "\\s*(?:\\((.*)\\))?\\s*$");
  private static final Pattern CENTRE = Pattern.compile("/@" + NUM + "," + NUM + "(?:,|$|/|\\?)");
  private static final Pattern PLACE_NAME = Pattern.compile("/maps/place/([^/@?]+)");
  private static final String[] COORD_PARAMS = {"q", "ll", "query", "destination", "daddr", "sll", "pin"};
  /// lat/lon in two parameters: OsmAnd (lat, lon), OpenStreetMap (mlat, mlon, the marker).
  private static final String[][] SPLIT_PARAMS = {{"mlat", "mlon"}, {"lat", "lon"}};
  /// HERE WeGo: map=lat,lon,zoom,style.
  private static final Pattern HERE_MAP = Pattern.compile("^\\s*" + NUM + "\\s*,\\s*" + NUM + "(?:,.*)?$");
  /// Waze: to=ll.lat,lon.
  private static final Pattern WAZE_TO = Pattern.compile("^ll\\." + NUM + "," + NUM + "$");
  /// OpenStreetMap: #map=zoom/lat/lon.
  private static final Pattern OSM_MAP = Pattern.compile("#map=\\d{1,2}(?:\\.\\d+)?/" + NUM + "/" + NUM);
  /// Coordinates typed or copied as text: at least three decimals so that ordinary numbers do not match.
  private static final Pattern PLAIN = Pattern.compile("(?<![\\d.])(-?\\d{1,2}\\.\\d{3,})\\s*[,;\\s]\\s*(-?\\d{1,3}\\.\\d{3,})(?![\\d.])");
  /// Organic Maps / CoMaps: ge0://ZCoordsXXX/Name, om://..., https://ge0.me/..., https://omaps.app/...
  private static final Pattern GE0 = Pattern.compile(
      "(?:ge0://|om://|https?://(?:ge0\\.me|omaps\\.app)/)([A-Za-z0-9_-])([A-Za-z0-9_-]{9})(?:/([^\\s?#]*))?");
  private static final String BASE64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";
  private static final int GE0_COORD_BITS = 30;

  private PlaceLink() {}

  /// Null when nothing in the text points at a location.
  static Result parse(String shared, Web web) throws IOException
  {
    if (shared == null)
      return null;
    List<String> lines = textLines(shared);
    String name = lines.isEmpty() ? "" : lines.get(0);
    String addr = lines.size() > 1 ? lines.get(1) : "";

    Matcher geo = GEO.matcher(shared);
    if (geo.find())
    {
      Result r = fromGeo(geo, name, addr);
      if (r != null)
        return r;
    }

    Result ge0 = fromGe0(shared, name, addr);
    if (ge0 != null)
      return ge0;

    Matcher url = URL.matcher(shared);
    if (!url.find())
      return fromPlainText(shared);
    String link = trimUrl(url.group());
    web.trace(link);
    for (int i = 0; i < MAX_REDIRECTS && isShortLink(link); ++i)
    {
      String next = web.redirect(link);
      if (next == null)
        break;
      link = unwrapConsent(resolve(link, next));
      web.trace(link);
    }
    Result r = fromUrl(link, name, addr);
    if (r != null)
      return r;
    // Only Google Maps pages get loaded: running an arbitrary shared page's scripts buys nothing.
    String rendered = isGoogleMaps(link) ? web.render(link) : null;
    if (rendered == null)
      return null;
    web.trace(rendered);
    // The shared link carries "Name, Address"; the rendered one only the name.
    String[] na = nameAndAddress(link, name, addr);
    r = fromUrl(rendered, na[0], na[1]);
    // Only a pin counts: the map centre of a page that is still loading comes from the viewer's IP.
    return r != null && r.exact ? r : null;
  }

  /// Google puts "Name, Address" in the /place/ segment when the shared text has neither.
  private static String[] nameAndAddress(String url, String name, String addr)
  {
    if (!name.isEmpty())
      return new String[] {name, addr};
    String place = placeName(url);
    int comma = place.indexOf(", ");
    if (comma < 0 || !addr.isEmpty())
      return new String[] {place, addr};
    return new String[] {place.substring(0, comma), place.substring(comma + 2)};
  }

  /// A long maps URL, without network access.
  static Result fromUrl(String url, String name, String addr)
  {
    String[] na = nameAndAddress(url, name, addr);
    name = na[0];
    addr = na[1];
    String decoded = decode(url);
    Result best = null;
    Matcher pin = PIN.matcher(decoded);
    // The place pin is the last one in the data= blob; earlier ones can be the viewport.
    while (pin.find())
      best = result(pin.group(1), pin.group(2), true, name, addr);
    if (best != null)
      return best;
    for (String[] keys : SPLIT_PARAMS)
    {
      String lat = queryParam(url, keys[0]);
      String lon = queryParam(url, keys[1]);
      Result r = lat == null || lon == null ? null : result(lat.trim(), lon.trim(), true, name, addr);
      if (r != null)
        return r;
    }
    String to = queryParam(url, "to");
    Matcher waze = to == null ? null : WAZE_TO.matcher(to);
    if (waze != null && waze.matches())
    {
      Result r = result(waze.group(1), waze.group(2), true, name, addr);
      if (r != null)
        return r;
    }
    String map = queryParam(url, "map");
    Matcher here = map == null ? null : HERE_MAP.matcher(map);
    if (here != null && here.matches())
    {
      Result r = result(here.group(1), here.group(2), false, name, addr);
      if (r != null)
        return r;
    }
    for (String key : COORD_PARAMS)
    {
      String value = queryParam(url, key);
      if (value == null)
        continue;
      Matcher pair = PAIR.matcher(value);
      if (pair.matches())
      {
        String label = pair.group(3);
        Result r = result(pair.group(1), pair.group(2), true,
                          name.isEmpty() && label != null ? label.trim() : name, addr);
        if (r != null)
          return r;
      }
      else if (name.isEmpty() && (key.equals("q") || key.equals("query")))
        name = value.trim();
    }
    Matcher centre = CENTRE.matcher(decoded);
    if (centre.find())
      return result(centre.group(1), centre.group(2), false, name, addr);
    Matcher osm = OSM_MAP.matcher(decoded);
    if (osm.find())
      return result(osm.group(1), osm.group(2), false, name, addr);
    return null;
  }

  /// Organic Maps / CoMaps links carry the point in 9 base64 characters (3 bits of latitude and 3 of longitude each),
  /// the same encoding as libs/ge0/parser.cpp.
  static Result fromGe0(String shared, String name, String addr)
  {
    Matcher m = GE0.matcher(shared);
    if (!m.find())
      return null;
    String code = m.group(2);
    long lat = 0;
    long lon = 0;
    int shift = GE0_COORD_BITS - 3;
    for (int i = 0; i < code.length(); ++i, shift -= 3)
    {
      int a = BASE64.indexOf(code.charAt(i));
      lat |= (long) (((a >> 5 & 1) << 2) | ((a >> 3 & 1) << 1) | (a >> 1 & 1)) << shift;
      lon |= (long) (((a >> 4 & 1) << 2) | ((a >> 2 & 1) << 1) | (a & 1)) << shift;
    }
    long half = 1L << (3 * (10 - code.length()) - 1);
    lat += half;
    lon += half;
    long max = (1L << GE0_COORD_BITS) - 1;
    double la = (double) lat / max * 180 - 90;
    double lo = (double) lon / (max + 1.0) * 360.0 - 180;
    String label = m.group(3) == null ? "" : decode(m.group(3)).replace('_', ' ').trim();
    String title = label.isEmpty() ? name : label;
    return result(String.valueOf(la), String.valueOf(lo), true, NotifText.clean(title, 120), addr);
  }

  /// "-6.9024, 107.6187" typed or copied as plain text.
  private static Result fromPlainText(String shared)
  {
    Matcher m = PLAIN.matcher(shared);
    if (!m.find())
      return null;
    String rest = NotifText.clean(shared.replace(m.group(), "").trim(), 120);
    return result(m.group(1), m.group(2), true, rest, "");
  }

  private static Result fromGeo(Matcher geo, String name, String addr)
  {
    Result r = result(geo.group(1), geo.group(2), true, name, addr);
    String query = geo.group(3);
    String q = query == null ? null : queryParam("x:" + query, "q");
    if (q != null)
    {
      Matcher pair = PAIR.matcher(q);
      if (pair.matches())
      {
        String label = pair.group(3);
        Result labelled = result(pair.group(1), pair.group(2), true,
                                 name.isEmpty() && label != null ? label.trim() : name, addr);
        if (labelled != null)
          return labelled;
      }
      else if (r != null && name.isEmpty())
        return new Result(q.trim(), addr, r.lat, r.lon, true);
    }
    return r;
  }

  /// Null for out-of-range coordinates or 0,0 (what apps send when they only have a search query).
  private static Result result(String lat, String lon, boolean exact, String name, String addr)
  {
    double la;
    double lo;
    try
    {
      la = Double.parseDouble(lat);
      lo = Double.parseDouble(lon);
    }
    catch (NumberFormatException e)
    {
      return null;
    }
    if (la < -90 || la > 90 || lo < -180 || lo > 180 || la == 0 && lo == 0)
      return null;
    return new Result(name, addr, la, lo, exact);
  }

  /// Non-empty lines of the shared text that aren't URLs: Google Maps sends the name, then the address.
  static List<String> textLines(String shared)
  {
    List<String> out = new ArrayList<>();
    for (String line : shared.split("\\r?\\n"))
    {
      String t = URL.matcher(line).replaceAll("").trim();
      if (t.isEmpty() || GEO.matcher(t).find())
        continue;
      out.add(NotifText.clean(t, 120));
    }
    return out;
  }

  static boolean isGoogleMaps(String url)
  {
    String host = host(url);
    boolean google = host.equals("google.com") || host.startsWith("google.") || host.contains(".google.");
    return google && (host.startsWith("maps.") || url.contains("/maps"));
  }

  static boolean isShortLink(String url)
  {
    String host = host(url);
    return host.equals("maps.app.goo.gl") || host.equals("goo.gl") || host.equals("g.co")
        || host.equals("maps.google.com") && url.contains("/maps/s/") || host.endsWith("page.link")
        || host.endsWith("waze.com") && url.contains("/ul/h") || host.equals("share.here.com") || host.equals("her.is");
  }

  /// EU users get bounced through a consent page that carries the real URL in continue=.
  private static String unwrapConsent(String url)
  {
    if (!host(url).startsWith("consent."))
      return url;
    String target = queryParam(url, "continue");
    return target == null ? url : target;
  }

  private static String placeName(String url)
  {
    Matcher m = PLACE_NAME.matcher(url);
    return m.find() ? decode(m.group(1)).trim() : "";
  }

  private static String trimUrl(String url)
  {
    // Sentence punctuation glued to the end of the link.
    while (!url.isEmpty() && ".,;:!?)]}>\"'".indexOf(url.charAt(url.length() - 1)) >= 0)
      url = url.substring(0, url.length() - 1);
    return url;
  }

  private static String resolve(String base, String location)
  {
    try
    {
      return new URI(base).resolve(location.trim()).toString();
    }
    catch (URISyntaxException | IllegalArgumentException e)
    {
      return location.trim();
    }
  }

  private static String host(String url)
  {
    try
    {
      String h = new URI(url).getHost();
      return h == null ? "" : h.toLowerCase(Locale.ROOT);
    }
    catch (URISyntaxException e)
    {
      return "";
    }
  }

  /// Decoded value of the first {@code key} query parameter, or null.
  static String queryParam(String url, String key)
  {
    int q = url.indexOf('?');
    if (q < 0)
      return null;
    String query = url.substring(q + 1);
    int hash = query.indexOf('#');
    if (hash >= 0)
      query = query.substring(0, hash);
    for (String part : query.split("&"))
    {
      int eq = part.indexOf('=');
      String k = eq < 0 ? part : part.substring(0, eq);
      if (k.equals(key))
        return eq < 0 ? "" : decode(part.substring(eq + 1));
    }
    return null;
  }

  private static String decode(String s)
  {
    try
    {
      return URLDecoder.decode(s, "UTF-8");
    }
    catch (IllegalArgumentException | java.io.UnsupportedEncodingException e)
    {
      return s;
    }
  }
}
