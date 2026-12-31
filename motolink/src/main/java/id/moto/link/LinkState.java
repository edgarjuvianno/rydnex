package id.moto.link;

import android.content.Context;
import android.content.SharedPreferences;
import id.moto.link.protocol.Messages;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import org.json.JSONException;
import org.json.JSONObject;

/// What the phone knows about its head units. Stored values survive restarts; the rest is the live link state,
/// which is about the current head unit: the one linked, or being tried. Main thread only.
final class LinkState
{
  enum Status
  {
    NOT_PAIRED,
    /// Paired, link service stopped; CompanionDeviceManager wakes us when Moto Nav shows up.
    WAITING,
    CONNECTING,
    CONNECTED,
    BLUETOOTH_OFF,
    /// Every head unit refused us (it uses another phone, or the bond is lost on one side).
    REPAIR_NEEDED,
    /// Moto Nav speaks another protocol version.
    UPDATE_NEEDED,
  }

  interface Listener
  {
    void onLinkStateChanged();
  }

  /// A paired head unit.
  static final class HeadUnit
  {
    final String address;
    final String name;
    final String app;
    final long seen;
    final int association;
    /// It refused this phone; skipped by automatic reconnects until it shows up or the rider retries.
    final boolean refused;
    /// The refusal is because RYDNEX forgot this phone, so only pairing again helps.
    final boolean forgotten;
    /// Protocol minor version from its last hello; 0 until a hello from RYDNEX 1.12+ was seen.
    final int minor;

    HeadUnit(String address, JSONObject o)
    {
      this.address = address;
      String n = o.optString("alias", "");
      if (n.isEmpty())
        n = o.optString("name", "");
      name = n.isEmpty() ? "RYDNEX" : n;
      app = o.optString("app", "");
      seen = o.optLong("seen", 0);
      association = o.optInt("assoc", -1);
      refused = o.optBoolean("refused", false);
      forgotten = refused && o.optBoolean("forgotten", false);
      minor = o.optInt("minor", 0);
    }
  }

  private static final String PREFS = "link";
  // Every paired head unit, as {address: {name, alias, app, seen, assoc, refused}}.
  private static final String KEY_UNITS = "units";
  private static final String KEY_CURRENT = "current";
  /// PIN typed for the head unit being paired; sent in hello until RYDNEX answers.
  private static final String KEY_PIN = "pairing_pin";
  /// Tries left after RYDNEX refused the PIN (0 = its pairing closed); absent when nothing was refused.
  private static final String KEY_PIN_REFUSED = "pin_refused";
  // One-head-unit keys from before, moved into KEY_UNITS once.
  private static final String KEY_ADDRESS = "address";
  private static final String KEY_ASSOCIATION = "association";
  private static final String KEY_HEAD_NAME = "head_name";
  private static final String KEY_HEAD_APP = "head_app";
  private static final String KEY_LAST_SEEN = "last_seen";
  private static final String KEY_REPAIR = "repair_needed";
  private static final String KEY_WEATHER = "weather";

  private static LinkState sInstance;

  private final SharedPreferences mPrefs;
  private final List<Listener> mListeners = new ArrayList<>();
  private Status mStatus;
  private int mHeadBattery = -1;
  private boolean mHeadCharging;
  private long mConnectedSince;
  private int mHeadVersion;
  private long mSeenSaved;
  private String mSeenFor;
  private Messages.Ack mLastPlaceAck;
  private Messages.Ack mLastTripAck;

  private LinkState(Context context)
  {
    mPrefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    migrate();
    mStatus = restingStatus();
  }

  private void migrate()
  {
    String address = mPrefs.getString(KEY_ADDRESS, null);
    if (address == null || mPrefs.contains(KEY_UNITS))
      return;
    JSONObject all = new JSONObject();
    try
    {
      all.put(address, new JSONObject()
                           .put("name", mPrefs.getString(KEY_HEAD_NAME, ""))
                           .put("app", mPrefs.getString(KEY_HEAD_APP, ""))
                           .put("seen", mPrefs.getLong(KEY_LAST_SEEN, 0))
                           .put("assoc", mPrefs.getInt(KEY_ASSOCIATION, -1))
                           .put("refused", mPrefs.getBoolean(KEY_REPAIR, false)));
    }
    catch (JSONException ignored)
    {
    }
    mPrefs.edit()
        .putString(KEY_UNITS, all.toString())
        .putString(KEY_CURRENT, address)
        .remove(KEY_ADDRESS)
        .remove(KEY_ASSOCIATION)
        .remove(KEY_HEAD_NAME)
        .remove(KEY_HEAD_APP)
        .remove(KEY_LAST_SEEN)
        .remove(KEY_REPAIR)
        .apply();
  }

  /// The status while the service is stopped.
  Status restingStatus()
  {
    List<HeadUnit> units = units();
    if (units.isEmpty())
      return Status.NOT_PAIRED;
    for (HeadUnit u : units)
      if (!u.refused)
        return Status.WAITING;
    return Status.REPAIR_NEEDED;
  }

  static synchronized LinkState get(Context context)
  {
    if (sInstance == null)
      sInstance = new LinkState(context);
    return sInstance;
  }

  void addListener(Listener l)
  {
    mListeners.add(l);
  }

  void removeListener(Listener l)
  {
    mListeners.remove(l);
  }

  /// For state kept elsewhere (places, notification settings) that the screens also show.
  void notifyChanged()
  {
    changed();
  }

  private void changed()
  {
    for (Listener l : new ArrayList<>(mListeners))
      l.onLinkStateChanged();
  }

  // ---- Head units ----

  private JSONObject all()
  {
    try
    {
      return new JSONObject(mPrefs.getString(KEY_UNITS, "{}"));
    }
    catch (JSONException e)
    {
      return new JSONObject();
    }
  }

  /// Sets one field of a stored head unit; null or "" removes it. Unknown head units are left alone.
  private void put(String address, String field, Object value)
  {
    JSONObject all = all();
    JSONObject o = all.optJSONObject(address);
    if (o == null)
      return;
    try
    {
      if (value == null || "".equals(value))
        o.remove(field);
      else
        o.put(field, value);
    }
    catch (JSONException ignored)
    {
    }
    mPrefs.edit().putString(KEY_UNITS, all.toString()).apply();
  }

  /// Paired head units, the most recently seen first.
  List<HeadUnit> units()
  {
    JSONObject all = all();
    List<HeadUnit> list = new ArrayList<>();
    for (Iterator<String> it = all.keys(); it.hasNext();)
    {
      String address = it.next();
      JSONObject o = all.optJSONObject(address);
      if (o != null)
        list.add(new HeadUnit(address, o));
    }
    list.sort((a, b) -> Long.compare(b.seen, a.seen));
    return list;
  }

  HeadUnit unit(String address)
  {
    if (address == null)
      return null;
    JSONObject o = all().optJSONObject(address);
    return o == null ? null : new HeadUnit(address, o);
  }

  /// The paired head unit with this Bluetooth address (any case), or null.
  String find(String address)
  {
    if (address == null)
      return null;
    for (Iterator<String> it = all().keys(); it.hasNext();)
    {
      String a = it.next();
      if (a.equalsIgnoreCase(address))
        return a;
    }
    return null;
  }

  String findByAssociation(int id)
  {
    for (HeadUnit u : units())
      if (u.association == id)
        return u.address;
    return null;
  }

  boolean isPaired()
  {
    return mPrefs.getString(KEY_UNITS, "{}").length() > 2;
  }

  /// The head unit linked or being tried; else the last one linked.
  String address()
  {
    return mPrefs.getString(KEY_CURRENT, null);
  }

  void setCurrent(String address)
  {
    if (address == null || address.equals(address()))
      return;
    mPrefs.edit().putString(KEY_CURRENT, address).apply();
    mHeadVersion = 0;
    changed();
  }

  /// Adds a freshly bonded head unit, or refreshes one paired again, and makes it current.
  void addUnit(String address, int association)
  {
    JSONObject all = all();
    try
    {
      JSONObject o = all.optJSONObject(address);
      if (o == null)
        all.put(address, o = new JSONObject());
      o.remove("refused");
      if (association >= 0)
        o.put("assoc", association);
    }
    catch (JSONException ignored)
    {
    }
    mPrefs.edit().putString(KEY_UNITS, all.toString()).putString(KEY_CURRENT, address).apply();
    setStatus(Status.WAITING);
  }

  String pairingPin()
  {
    return mPrefs.getString(KEY_PIN, "");
  }

  /// Also clears a refusal: the rider typed a new PIN, or RYDNEX accepted the last one (empty).
  void setPairingPin(String pin)
  {
    mPrefs.edit().putString(KEY_PIN, pin).remove(KEY_PIN_REFUSED).apply();
    changed();
  }

  void onPairRefused(int triesLeft)
  {
    mPrefs.edit().remove(KEY_PIN).putInt(KEY_PIN_REFUSED, triesLeft).apply();
    changed();
  }

  /// Tries left after a refused PIN, or -1 when no PIN was refused.
  int pinRefusal()
  {
    return mPrefs.getInt(KEY_PIN_REFUSED, -1);
  }

  /// RYDNEX refused the PIN: don't connect until the rider types a new one.
  boolean isAwaitingPin()
  {
    return pinRefusal() >= 0;
  }

  void removeUnit(String address)
  {
    JSONObject all = all();
    all.remove(address);
    SharedPreferences.Editor e = mPrefs.edit().putString(KEY_UNITS, all.toString());
    if (address.equals(address()))
      e.remove(KEY_CURRENT).remove(KEY_PIN).remove(KEY_PIN_REFUSED);
    e.apply();
    mHeadBattery = -1;
    setStatus(restingStatus());
    changed();
  }

  /// A name given on this phone; empty goes back to the name RYDNEX sends.
  void setAlias(String address, String alias)
  {
    put(address, "alias", alias.trim());
    changed();
  }

  void setRefused(String address, boolean refused)
  {
    HeadUnit u = unit(address);
    if (u == null || u.refused == refused)
      return;
    put(address, "refused", refused ? Boolean.TRUE : null);
    put(address, "forgotten", null);
    changed();
  }

  /// RYDNEX forgot this phone: refused until the rider pairs again.
  void setForgotten(String address)
  {
    if (unit(address) == null)
      return;
    put(address, "refused", Boolean.TRUE);
    put(address, "forgotten", Boolean.TRUE);
    changed();
  }

  /// The rider asked to try again: forget every refusal.
  void clearRefused()
  {
    for (HeadUnit u : units())
      if (u.refused)
        put(u.address, "refused", null);
    if (mStatus == Status.REPAIR_NEEDED)
      setStatus(restingStatus());
  }

  // ---- Live state ----

  Status status()
  {
    return mStatus;
  }

  void setStatus(Status status)
  {
    if (status == Status.CONNECTED && mStatus != Status.CONNECTED)
      mConnectedSince = System.currentTimeMillis();
    if (status != Status.CONNECTED)
      mHeadBattery = -1;
    if (status == mStatus)
      return;
    mStatus = status;
    changed();
  }

  void onHello(String name, String app, int version, int minor)
  {
    mHeadVersion = version;
    String address = address();
    put(address, "name", name);
    put(address, "app", app);
    put(address, "minor", minor);
    put(address, "refused", null);
    changed();
  }

  void onHeadBattery(int level, boolean charging)
  {
    mHeadBattery = level;
    mHeadCharging = charging;
    changed();
  }

  void onPlaceAck(Messages.Ack ack)
  {
    mLastPlaceAck = ack;
    changed();
  }

  Messages.Ack lastPlaceAck(String id)
  {
    return mLastPlaceAck != null && id != null && id.equals(mLastPlaceAck.id) ? mLastPlaceAck : null;
  }

  void onTripAck(Messages.Ack ack)
  {
    mLastTripAck = ack;
    changed();
  }

  Messages.Ack lastTripAck(String id)
  {
    return mLastTripAck != null && id != null && id.equals(mLastTripAck.id) ? mLastTripAck : null;
  }

  /// The last forecast sent to the head unit, as the weather message's JSON.
  void onWeather(String json)
  {
    mPrefs.edit().putString(KEY_WEATHER, json).apply();
    changed();
  }

  String weather()
  {
    return mPrefs.getString(KEY_WEATHER, null);
  }

  /// Called on every message; a minute's precision is enough for "Last seen".
  void markSeen()
  {
    long now = System.currentTimeMillis();
    if (now - mSeenSaved < 60_000L && address() != null && address().equals(mSeenFor))
      return;
    mSeenSaved = now;
    mSeenFor = address();
    put(mSeenFor, "seen", now);
  }

  String headName()
  {
    HeadUnit u = unit(address());
    return u == null ? "RYDNEX" : u.name;
  }

  String headApp()
  {
    HeadUnit u = unit(address());
    return u == null ? "" : u.app;
  }

  int headVersion()
  {
    return mHeadVersion;
  }

  int headBattery()
  {
    return mHeadBattery;
  }

  boolean headCharging()
  {
    return mHeadCharging;
  }

  long connectedSince()
  {
    return mConnectedSince;
  }

  long lastSeen()
  {
    HeadUnit u = unit(address());
    return u == null ? 0 : u.seen;
  }
}
