package id.moto.link;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;
import id.moto.link.protocol.Json;
import id.moto.link.protocol.Message;
import id.moto.link.protocol.Protocol;
import id.moto.link.protocol.ProtocolException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/// Trips sent to a head unit: a waiting one keeps its encoded message until that head unit acknowledges it; sent
/// ones are kept, without the message, as a short history for the home screen. Main thread only.
final class TripQueue
{
  private static final String TAG = "MotoLink";
  private static final String PREFS = "trips";
  private static final String KEY = "list";
  private static final int MAX_HISTORY = 5;

  static final class Entry
  {
    final String id;
    final String name;
    final int stops;
    /// The head unit it goes to.
    final String address;
    final long time;
    final boolean sent;
    /// The TRIP message JSON; empty once sent.
    final String message;

    Entry(String id, String name, int stops, String address, long time, boolean sent, String message)
    {
      this.id = id;
      this.name = name;
      this.stops = stops;
      this.address = address;
      this.time = time;
      this.sent = sent;
      this.message = message;
    }
  }

  private final SharedPreferences mPrefs;

  TripQueue(Context context)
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
      if (!(Json.parse(json) instanceof List<?> items))
        return out;
      for (Object item : items)
      {
        if (!(item instanceof Map<?, ?>))
          continue;
        @SuppressWarnings("unchecked")
        Map<String, Object> o = (Map<String, Object>) item;
        out.add(new Entry(Json.getString(o, "id", ""), Json.getString(o, "name", ""), Json.getInt(o, "stops", 0),
                          Json.getString(o, "addr", ""), Json.getLong(o, "time", 0), Json.getBoolean(o, "sent", false),
                          Json.getString(o, "msg", "")));
      }
    }
    catch (ProtocolException e)
    {
      Log.w(TAG, "Dropping a broken trip list", e);
    }
    return out;
  }

  /// Waiting trips for this head unit, oldest first.
  List<Message> pending(String address)
  {
    List<Message> out = new ArrayList<>();
    for (Entry e : entries())
      if (!e.sent && e.address.equals(address) && !e.message.isEmpty())
        out.add(0, Message.json(Protocol.TRIP, e.message));
    return out;
  }

  /// Waiting trip entries for this head unit, oldest first.
  List<Entry> pendingEntries(String address)
  {
    List<Entry> out = new ArrayList<>();
    for (Entry e : entries())
      if (!e.sent && e.address.equals(address) && !e.message.isEmpty())
        out.add(0, e);
    return out;
  }

  void add(String id, String name, int stops, String address, Message message)
  {
    List<Entry> list = entries();
    list.add(0, new Entry(id, name, stops, address, System.currentTimeMillis(), false, message.text()));
    save(list);
  }

  /// True when the id was waiting.
  boolean markSent(String id)
  {
    List<Entry> list = entries();
    for (int i = 0; i < list.size(); ++i)
    {
      Entry e = list.get(i);
      if (e.id.equals(id) && !e.sent)
      {
        list.set(i, new Entry(e.id, e.name, e.stops, e.address, System.currentTimeMillis(), true, ""));
        save(list);
        return true;
      }
    }
    return false;
  }

  void cancel(String id)
  {
    List<Entry> list = entries();
    list.removeIf(e -> e.id.equals(id) && !e.sent);
    save(list);
  }

  private static final AtomicInteger NEXT_ID = new AtomicInteger();

  static String newId()
  {
    return "t" + Long.toString(System.currentTimeMillis(), 36) + "_" + NEXT_ID.incrementAndGet();
  }

  private void save(List<Entry> list)
  {
    List<Object> out = new ArrayList<>();
    int sent = 0;
    for (Entry e : list)
    {
      // Waiting trips are never dropped; sent ones are history.
      if (e.sent && ++sent > MAX_HISTORY)
        continue;
      Map<String, Object> o = new LinkedHashMap<>();
      o.put("id", e.id);
      o.put("name", e.name);
      o.put("stops", e.stops);
      o.put("addr", e.address);
      o.put("time", e.time);
      o.put("sent", e.sent);
      if (!e.sent)
        o.put("msg", e.message);
      out.add(o);
    }
    mPrefs.edit().putString(KEY, Json.write(out)).apply();
  }
}
