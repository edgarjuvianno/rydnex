package id.moto.link;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;
import id.moto.link.protocol.Json;
import id.moto.link.protocol.Messages;
import id.moto.link.protocol.ProtocolException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/// Places shared to RYDNEX: waiting ones go out when the link is up and stay until RYDNEX acknowledges them; sent
/// ones are kept as a short history for the home screen. Main thread only.
final class PlaceQueue
{
  private static final String TAG = "MotoLink";
  private static final String PREFS = "places";
  private static final String KEY = "list";
  private static final int MAX_HISTORY = 10;
  private static final float SAME_PLACE_M = 50f;

  static final class Entry
  {
    final Messages.Place place;
    final long time;
    final boolean sent;

    Entry(Messages.Place place, long time, boolean sent)
    {
      this.place = place;
      this.time = time;
      this.sent = sent;
    }
  }

  private final SharedPreferences mPrefs;

  PlaceQueue(Context context)
  {
    mPrefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
  }

  /// Newest first.
  List<Entry> entries()
  {
    List<Entry> out = new ArrayList<>();
    String json = mPrefs.getString(KEY, null);
    if (json == null)
      return out;
    try
    {
      Object list = Json.parse(json);
      if (!(list instanceof List<?> items))
        return out;
      for (Object item : items)
      {
        if (!(item instanceof Map<?, ?>))
          continue;
        @SuppressWarnings("unchecked")
        Map<String, Object> o = (Map<String, Object>) item;
        Messages.Place p = new Messages.Place(Json.getString(o, "id", ""), Json.getString(o, "name", ""),
                                              Json.getString(o, "addr", ""), Json.getDouble(o, "lat", 0),
                                              Json.getDouble(o, "lon", 0), Json.getBoolean(o, "exact", true),
                                              Json.getString(o, "action", Messages.Place.SHOW));
        // Lists saved before duplicates were merged may still hold some; the newest wins.
        boolean dup = false;
        for (Entry kept : out)
          dup |= isSamePlace(kept.place, p);
        if (!dup)
          out.add(new Entry(p, Json.getLong(o, "time", 0), Json.getBoolean(o, "sent", false)));
      }
    }
    catch (ProtocolException e)
    {
      Log.w(TAG, "Dropping a broken place list", e);
    }
    return out;
  }

  List<Messages.Place> pending()
  {
    List<Messages.Place> out = new ArrayList<>();
    for (Entry e : entries())
      if (!e.sent)
        out.add(0, e.place);
    return out;
  }

  /// Adds a place at the top. Sharing the same place again (same name within {@link #SAME_PLACE_M}) replaces the
  /// earlier entry instead of listing it twice.
  void add(Messages.Place place)
  {
    List<Entry> list = entries();
    list.removeIf(e -> isSamePlace(e.place, place));
    list.add(0, new Entry(place, System.currentTimeMillis(), false));
    save(list);
  }

  static boolean isSamePlace(Messages.Place a, Messages.Place b)
  {
    float[] d = new float[1];
    android.location.Location.distanceBetween(a.lat, a.lon, b.lat, b.lon, d);
    return d[0] < SAME_PLACE_M && a.name.equalsIgnoreCase(b.name);
  }

  /// True when the id was waiting.
  boolean markSent(String id)
  {
    List<Entry> list = entries();
    for (int i = 0; i < list.size(); ++i)
    {
      Entry e = list.get(i);
      if (e.place.id.equals(id) && !e.sent)
      {
        list.set(i, new Entry(e.place, e.time, true));
        save(list);
        return true;
      }
    }
    return false;
  }

  void cancel(String id)
  {
    List<Entry> list = entries();
    if (list.removeIf(e -> e.place.id.equals(id) && !e.sent))
      save(list);
  }

  private static final AtomicInteger NEXT_ID = new AtomicInteger();

  static String newId()
  {
    return "p" + Long.toString(System.currentTimeMillis(), 36) + "_" + NEXT_ID.incrementAndGet();
  }

  private void save(List<Entry> list)
  {
    List<Object> out = new ArrayList<>();
    int sent = 0;
    for (Entry e : list)
    {
      // Waiting places are never dropped; sent ones are history.
      if (e.sent && ++sent > MAX_HISTORY)
        continue;
      Map<String, Object> o = new LinkedHashMap<>();
      Messages.Place p = e.place;
      o.put("id", p.id);
      o.put("name", p.name);
      o.put("addr", p.addr);
      o.put("lat", p.lat);
      o.put("lon", p.lon);
      o.put("exact", p.exact);
      o.put("action", p.action);
      o.put("time", e.time);
      o.put("sent", e.sent);
      out.add(o);
    }
    mPrefs.edit().putString(KEY, Json.write(out)).apply();
  }
}
