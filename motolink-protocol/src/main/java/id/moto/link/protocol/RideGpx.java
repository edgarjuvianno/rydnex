package id.moto.link.protocol;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/// Writes a recorded ride as a GPX track. Seconds in the track are since the ride start, which is the ride id.
public final class RideGpx
{
  private RideGpx() {}

  public static String write(Rides.Track t, String name)
  {
    SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
    fmt.setTimeZone(TimeZone.getTimeZone("UTC"));
    StringBuilder sb = new StringBuilder(t.size() * 100 + 300);
    sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
    sb.append("<gpx version=\"1.1\" creator=\"RYDNEX\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n");
    sb.append("<trk><name>").append(escape(name)).append("</name><trkseg>\n");
    for (int i = 0; i < t.size(); i++)
    {
      sb.append("<trkpt lat=\"").append(String.format(Locale.US, "%.6f", t.lat[i])).append("\" lon=\"")
          .append(String.format(Locale.US, "%.6f", t.lon[i])).append("\">");
      if (t.ele != null)
        sb.append("<ele>").append(String.format(Locale.US, "%.1f", t.ele[i])).append("</ele>");
      sb.append("<time>").append(fmt.format(new Date((t.id + t.sec[i]) * 1000L))).append("</time></trkpt>\n");
    }
    sb.append("</trkseg></trk>\n</gpx>\n");
    return sb.toString();
  }

  private static String escape(String s)
  {
    return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
  }
}
