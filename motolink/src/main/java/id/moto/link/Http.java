package id.moto.link;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/// Small blocking GET for the weather and city lookups; call it off the main thread.
final class Http
{
  private static final int TIMEOUT_MS = 10_000;
  private static final int MAX_BODY = 256 * 1024;

  private Http() {}

  /// Binary variant for vector tile payloads (.pbf); same timeouts and user-agent as {@link #get}.
  static byte[] getBytes(String url) throws IOException
  {
    HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
    c.setConnectTimeout(TIMEOUT_MS);
    c.setReadTimeout(TIMEOUT_MS);
    c.setRequestProperty("User-Agent", "RYDNEX-LINK/" + BuildConfig.VERSION_NAME + " (Android)");
    try
    {
      if (c.getResponseCode() != HttpURLConnection.HTTP_OK)
        throw new IOException("HTTP " + c.getResponseCode() + " from " + new URL(url).getHost());
      try (InputStream in = c.getInputStream())
      {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0)
        {
          if (out.size() + n > MAX_BODY)
            throw new IOException("body too large from " + new URL(url).getHost());
          out.write(buf, 0, n);
        }
        return out.toByteArray();
      }
    }
    finally
    {
      c.disconnect();
    }
  }

  static String get(String url) throws IOException
  {
    HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
    c.setConnectTimeout(TIMEOUT_MS);
    c.setReadTimeout(TIMEOUT_MS);
    // OpenStreetMap's Nominatim policy asks for an identifying user agent.
    c.setRequestProperty("User-Agent", "RYDNEX-LINK/" + BuildConfig.VERSION_NAME + " (Android)");
    try
    {
      if (c.getResponseCode() != HttpURLConnection.HTTP_OK)
        throw new IOException("HTTP " + c.getResponseCode() + " from " + new URL(url).getHost());
      try (InputStream in = c.getInputStream())
      {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0 && out.size() < MAX_BODY)
          out.write(buf, 0, n);
        return out.toString(StandardCharsets.UTF_8.name());
      }
    }
    finally
    {
      c.disconnect();
    }
  }
}
