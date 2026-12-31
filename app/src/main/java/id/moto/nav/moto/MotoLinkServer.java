package id.moto.nav.moto;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattServer;
import android.bluetooth.BluetoothGattServerCallback;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.le.AdvertiseCallback;
import android.bluetooth.le.AdvertiseData;
import android.bluetooth.le.AdvertiseSettings;
import android.bluetooth.le.BluetoothLeAdvertiser;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelUuid;
import android.os.SystemClock;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import id.moto.nav.BuildConfig;
import id.moto.link.protocol.Framer;
import id.moto.link.protocol.Message;
import id.moto.link.protocol.Messages;
import id.moto.link.protocol.Protocol;
import id.moto.link.protocol.ProtocolException;
import id.moto.link.protocol.Reassembler;
import id.moto.link.protocol.Rides;
import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.json.JSONException;
import org.json.JSONObject;

/// Moto Link GATT server: the head unit side of the link to the RYDNEX LINK phone app.
/// All state lives on the main thread; binder callbacks are copied and posted there.
@SuppressLint("MissingPermission")
public final class MotoLinkServer
{
  public interface Listener
  {
    void onPhoneLinkChanged();
  }

  public interface OnlineDataListener
  {
    void onTrafficResult(@NonNull Messages.TrafficRes result);

    void onIncidentsResult(@NonNull Messages.IncidentsRes result);

    default void onSearchResult(@NonNull String id, @NonNull String status, @Nullable String data) {}
  }

  public interface AckCallback
  {
    void done(boolean ok, @NonNull String error);
  }

  /// What the phone forwards: notifications, calls, and icons as they arrive. Separate from {@link Listener} so the
  /// home screen and the Settings card can both listen.
  public interface PhoneListener extends Listener
  {
    void onPhoneNotification(@NonNull Messages.Notif notif);

    void onPhoneNotificationRemoved(@NonNull String id);

    void onPhoneCall(@NonNull Messages.Call call);

    /// An icon requested by {@link #getIcon} arrived.
    void onPhoneIcon(@NonNull String hash);

    /// A place shared on the phone; invoke {@code ack.done(ok, err)} once execution finishes.
    void onPhonePlace(@NonNull Messages.Place place, @NonNull AckCallback ack);

    /// A trip sent from RYDNEX LINK, once per trip id; already saved as {@code plan}.
    void onPhoneTrip(@NonNull id.moto.link.protocol.Gpx.Trip trip, @NonNull MotoTripPlans.Plan plan,
                     @NonNull AckCallback ack);

    /// A forecast for the phone's position.
    void onPhoneWeather(@NonNull Messages.Weather weather);

    /// The phone stopped ringing: found it there, or it timed out.
    void onPhoneFindStopped();
  }

  private static final String TAG = "MotoLink";
  private static final String PREFS = "moto_link";
  private static final String KEY_ADDRESS = "phone_address";
  private static final long BIKE_POS_MS = 60_000;
  private static final String KEY_PHONES = "phones";
  private static final String KEY_NAME = "phone_name";
  private static final String KEY_ALIAS = "phone_alias";
  private static final String KEY_APP = "phone_app";
  private static final String KEY_LAST_SEEN = "phone_last_seen";
  private static final String KEY_WEATHER = "weather";

  private static final int PIN_TRIES = 3;
  private static final long PAIRING_SCAN_MS = 45_000L;
  private static final long BOND_PROMPT_MS = 30_000L;
  private static final long PAIRING_WINDOW_MS = 120_000L;
  private static final long NOTIFY_TIMEOUT_MS = 30_000L;
  private static final long NOTIFY_RETRY_MS = 100L;
  private static final int NOTIFY_RETRIES = 5;
  private static final long ADAPTER_SETTLE_MS = 1500L;
  private static final String HEAD_UNIT_NAME = BuildConfig.MOTO_CAR ? "RYDNEX CAR" : "RYDNEX";

  private static MotoLinkServer sInstance;

  private static final class Peer
  {
    final BluetoothDevice device;
    int mtu = Protocol.DEFAULT_MTU;
    boolean subscribed;
    final Reassembler in = new Reassembler();
    final Framer out = new Framer();

    Peer(BluetoothDevice device)
    {
      this.device = device;
    }
  }

  private static final class Packet
  {
    final Peer peer;
    final byte[] value;
    int retries;

    Packet(Peer peer, byte[] value)
    {
      this.peer = peer;
      this.value = value;
    }
  }

  private final Context mContext;
  private final MotoHidLink mHidLink;
  private final SharedPreferences mPrefs;
  private long mSeenSaved;
  private final Handler mHandler = new Handler(Looper.getMainLooper());
  @Nullable
  private Listener mListener;
  @Nullable
  private PhoneListener mPhoneListener;
  @Nullable
  private OnlineDataListener mOnlineDataListener;
  @Nullable
  private final MotoLinkIcons mIcons;
  @Nullable
  private Messages.Place mPendingPlace;
  @Nullable
  private AckCallback mPendingPlaceAck;
  @Nullable
  private String mAlreadySavedPlaceId;
  @Nullable
  private id.moto.link.protocol.Gpx.Trip mPendingTrip;
  @Nullable
  private MotoTripPlans.Plan mPendingPlan;
  private static final int MAX_PENDING_NOTIFS = 30;

  private static final class PendingNotifEvent
  {
    @Nullable final Messages.Notif notif;
    @Nullable final String removedId;

    PendingNotifEvent(@NonNull Messages.Notif notif)
    {
      this.notif = notif;
      this.removedId = null;
    }

    PendingNotifEvent(@NonNull String removedId)
    {
      this.notif = null;
      this.removedId = removedId;
    }
  }

  private final ArrayDeque<PendingNotifEvent> mPendingNotifs = new ArrayDeque<>();
  private final ArrayDeque<String> mPlaceIds = new ArrayDeque<>();
  private final Set<String> mRequestedIcons = new HashSet<>();
  private boolean mStarted;

  @Nullable
  private BluetoothGattServer mServer;
  @Nullable
  private BluetoothGattCharacteristic mToPhone;
  private final ArrayDeque<BluetoothGattService> mPendingServices = new ArrayDeque<>();
  private boolean mReady;

  @Nullable
  private BluetoothLeAdvertiser mAdvertiser;
  private boolean mAdvertising;
  private boolean mAdvertisingFast;
  private boolean mAdvertiseName = true;

  private final Map<String, Peer> mPeers = new HashMap<>();
  @Nullable
  private Peer mPhone;
  private long mLinkedSince;
  private int mPhoneBattery = -1;
  private boolean mPhoneCharging;
  private int mPhoneSignal = -1;
  private String mPhoneNet = "";
  private boolean mVersionMismatch;
  private int mPhoneVersion;
  private int mPhoneMinor;

  private boolean mFinding;
  private long mFindStart;
  private boolean mFindRefused;

  private long mPairingUntil;
  private String mPairingPin = "";
  private int mWrongPins;
  @Nullable
  private String mWrongPinPhone;
  private boolean mClosedByWrongPins;
  @Nullable
  private String mOldLinkPhone;
  @Nullable
  private String mBondingPhone;
  private long mBondingSince;
  private final Runnable mPairingScan = new Runnable() {
    @Override
    public void run()
    {
      BluetoothAdapter adapter = adapter();
      if (adapter != null && canScan())
        adapter.startDiscovery();
      mHandler.postDelayed(this, PAIRING_SCAN_MS);
    }
  };
  private final Runnable mPairingTimeout = this::closePairing;

  private final ArrayDeque<Packet> mQueue = new ArrayDeque<>();
  @Nullable
  private Packet mInFlight;
  private final Runnable mNotifyTimeout = this::onNotifyTimeout;

  private int mBatteryLevel = -1;
  private boolean mBatteryCharging;
  private final java.util.concurrent.ExecutorService mRidesExecutor =
      java.util.concurrent.Executors.newSingleThreadExecutor();
  private volatile long mCancelledRide;
  private boolean mBikeParked;
  private final Runnable mBikePosTick = new Runnable() {
    @Override
    public void run()
    {
      sendBikePos(false);
      mHandler.postDelayed(this, BIKE_POS_MS);
    }
  };
  private int mSentBatteryLevel = -1;
  private boolean mSentBatteryCharging;
  private final AdvertiseCallback mAdvertiseCallback = new AdvertiseCallback() {
    @Override
    public void onStartSuccess(AdvertiseSettings settingsInEffect)
    {
      Log.i(TAG, "Advertising" + (mAdvertisingFast ? " (pairing)" : ""));
    }

    @Override
    public void onStartFailure(int errorCode)
    {
      mHandler.post(() -> {
        Log.w(TAG, "Advertising failed: " + errorCode);
        mAdvertising = false;
        if (errorCode == ADVERTISE_FAILED_DATA_TOO_LARGE && mAdvertiseName)
        {
          mAdvertiseName = false;
          updateAdvertising();
        }
      });
    }
  };

  private final BroadcastReceiver mAdapterReceiver = new BroadcastReceiver() {
    @Override
    public void onReceive(Context context, Intent intent)
    {
      int state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR);
      if (state == BluetoothAdapter.STATE_ON)
      {
        mHandler.postDelayed(MotoLinkServer.this::open, ADAPTER_SETTLE_MS);
        changed();
      }
      else if (state == BluetoothAdapter.STATE_TURNING_OFF || state == BluetoothAdapter.STATE_OFF)
      {
        boolean wasLinked = mPhone != null;
        mPhoneBattery = -1;
        mPhoneSignal = -1;
        mPhoneNet = "";
        close();
        if (!wasLinked)
          changed();
      }
    }
  };

  private final BroadcastReceiver mBondReceiver = new BroadcastReceiver() {
    @Override
    public void onReceive(Context context, Intent intent)
    {
      BluetoothDevice device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
      int state = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.BOND_NONE);
      if (device == null || !isPairing())
        return;
      if (state == BluetoothDevice.BOND_BONDING)
      {
        String name = device.getName();
        mBondingPhone = name == null || name.isEmpty() ? "A phone" : name;
        mBondingSince = SystemClock.elapsedRealtime();
      }
      else
        mBondingPhone = null;
      changed();
    }
  };

  private final BroadcastReceiver mBatteryReceiver = new BroadcastReceiver() {
    @Override
    public void onReceive(Context context, Intent intent)
    {
      int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
      int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
      int status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
      if (level < 0 || scale <= 0)
        return;
      mBatteryLevel = level * 100 / scale;
      boolean wasCharging = mBatteryCharging;
      mBatteryCharging =
          status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL;
      if (mBatteryCharging && !wasCharging)
        mBikeParked = false;
      sendBatteryIfChanged();
    }
  };

  private final BluetoothGattServerCallback mCallback = new BluetoothGattServerCallback() {
    @Override
    public void onServiceAdded(int status, BluetoothGattService service)
    {
      mHandler.post(() -> onServiceAddedMain(status, service));
    }

    @Override
    public void onConnectionStateChange(BluetoothDevice device, int status, int newState)
    {
      mHandler.post(() -> {
        if (newState == BluetoothProfile.STATE_CONNECTED)
          onConnected(device);
        else if (newState == BluetoothProfile.STATE_DISCONNECTED)
          onDisconnected(device, status);
      });
    }

    @Override
    public void onMtuChanged(BluetoothDevice device, int mtu)
    {
      mHandler.post(() -> {
        Peer peer = mPeers.get(key(device));
        if (peer != null)
          peer.mtu = mtu;
        Log.i(TAG, "MTU " + mtu);
      });
    }

    @Override
    public void onCharacteristicWriteRequest(BluetoothDevice device, int requestId,
                                             BluetoothGattCharacteristic characteristic, boolean preparedWrite,
                                             boolean responseNeeded, int offset, byte[] value)
    {
      byte[] copy = value == null ? new byte[0] : Arrays.copyOf(value, value.length);
      mHandler.post(() -> onWrite(device, requestId, characteristic, preparedWrite, responseNeeded, offset, copy));
    }

    @Override
    public void onDescriptorWriteRequest(BluetoothDevice device, int requestId, BluetoothGattDescriptor descriptor,
                                         boolean preparedWrite, boolean responseNeeded, int offset, byte[] value)
    {
      byte[] copy = value == null ? new byte[0] : Arrays.copyOf(value, value.length);
      mHandler.post(
          () -> onDescriptorWrite(device, requestId, descriptor, preparedWrite, responseNeeded, offset, copy));
    }

    @Override
    public void onDescriptorReadRequest(BluetoothDevice device, int requestId, int offset,
                                        BluetoothGattDescriptor descriptor)
    {
      mHandler.post(() -> {
        Peer peer = mPeers.get(key(device));
        byte[] value = peer != null && peer.subscribed ? BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                                                       : BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE;
        if (offset > value.length)
          respond(device, requestId, BluetoothGatt.GATT_INVALID_OFFSET, offset, null);
        else
          respond(device, requestId, BluetoothGatt.GATT_SUCCESS, offset,
                  Arrays.copyOfRange(value, offset, value.length));
      });
    }

    @Override
    public void onCharacteristicReadRequest(BluetoothDevice device, int requestId, int offset,
                                            BluetoothGattCharacteristic characteristic)
    {
      mHandler.post(() -> respond(device, requestId, BluetoothGatt.GATT_READ_NOT_PERMITTED, offset, null));
    }

    @Override
    public void onExecuteWrite(BluetoothDevice device, int requestId, boolean execute)
    {
      mHandler.post(() -> respond(device, requestId, BluetoothGatt.GATT_REQUEST_NOT_SUPPORTED, 0, null));
    }

    @Override
    public void onNotificationSent(BluetoothDevice device, int status)
    {
      mHandler.post(() -> onSent(device, status));
    }
  };

  private MotoLinkServer(@NonNull Context context)
  {
    mContext = context.getApplicationContext();
    mHidLink = new MotoHidLink(mContext, this::pairedAddress);
    mPrefs = mContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    mIcons = new MotoLinkIcons(mContext);
    migratePhone();
  }

  public static final class Phone
  {
    @NonNull
    public final String address;
    @NonNull
    public final String name;
    @NonNull
    public final String app;
    public final long lastSeen;

    Phone(@NonNull String address, @NonNull JSONObject o)
    {
      this.address = address;
      String n = o.optString("alias", "");
      if (n.isEmpty())
        n = o.optString("name", "");
      name = n.isEmpty() ? "Phone" : n;
      app = o.optString("app", "");
      lastSeen = o.optLong("seen", 0);
    }
  }

  @NonNull
  private JSONObject phones()
  {
    try
    {
      return new JSONObject(mPrefs.getString(KEY_PHONES, "{}"));
    }
    catch (JSONException e)
    {
      return new JSONObject();
    }
  }

  @NonNull
  private JSONObject phone(@NonNull JSONObject all, @NonNull String address)
  {
    JSONObject o = all.optJSONObject(address);
    if (o == null)
    {
      o = new JSONObject();
      try
      {
        all.put(address, o);
      }
      catch (JSONException ignored)
      {}
    }
    return o;
  }

  private void putPhone(@NonNull String address, @NonNull String field, @Nullable Object value)
  {
    JSONObject all = phones();
    try
    {
      JSONObject o = phone(all, address);
      if (value == null || "".equals(value))
        o.remove(field);
      else
        o.put(field, value);
    }
    catch (JSONException ignored)
    {}
    mPrefs.edit().putString(KEY_PHONES, all.toString()).apply();
  }

  private void migratePhone()
  {
    String address = pairedAddress();
    if (address == null || mPrefs.contains(KEY_PHONES))
      return;
    JSONObject all = new JSONObject();
    try
    {
      all.put(address, new JSONObject()
                           .put("name", mPrefs.getString(KEY_NAME, ""))
                           .put("alias", mPrefs.getString(KEY_ALIAS, ""))
                           .put("app", mPrefs.getString(KEY_APP, ""))
                           .put("seen", mPrefs.getLong(KEY_LAST_SEEN, 0)));
    }
    catch (JSONException ignored)
    {}
    mPrefs.edit()
        .putString(KEY_PHONES, all.toString())
        .remove(KEY_NAME)
        .remove(KEY_ALIAS)
        .remove(KEY_APP)
        .remove(KEY_LAST_SEEN)
        .apply();
  }

  @NonNull
  public List<Phone> getPhones()
  {
    JSONObject all = phones();
    List<Phone> list = new ArrayList<>();
    for (Iterator<String> it = all.keys(); it.hasNext();)
    {
      String address = it.next();
      JSONObject o = all.optJSONObject(address);
      if (o != null)
        list.add(new Phone(address, o));
    }
    String inUse = pairedAddress();
    list.sort((a, b) -> {
      boolean ua = a.address.equals(inUse);
      boolean ub = b.address.equals(inUse);
      if (ua != ub)
        return ua ? -1 : 1;
      return Long.compare(b.lastSeen, a.lastSeen);
    });
    return list;
  }

  @Nullable
  public Phone getPhone(@NonNull String address)
  {
    JSONObject o = phones().optJSONObject(address);
    return o == null ? null : new Phone(address, o);
  }

  @Nullable
  public String getPhoneInUse()
  {
    return pairedAddress();
  }

  public void usePhone(@NonNull String address)
  {
    if (address.equals(pairedAddress()) || getPhone(address) == null)
      return;
    dropPhoneInUse();
    mPrefs.edit().putString(KEY_ADDRESS, address).apply();
    Log.i(TAG, "Switched phone");
    updateAdvertising();
    changed();
  }

  private void dropPhoneInUse()
  {
    String address = pairedAddress();
    if (address != null)
    {
      Peer peer = mPeers.get(address);
      if (peer != null)
        disconnect(peer);
    }
    mPhone = null;
    mPhoneBattery = -1;
    mPhoneSignal = -1;
    mPhoneNet = "";
    mPhoneMinor = 0;
    mSeenSaved = 0;
  }

  @NonNull
  public static synchronized MotoLinkServer get(@NonNull Context context)
  {
    if (sInstance == null)
      sInstance = new MotoLinkServer(context);
    return sInstance;
  }

  public void setListener(@Nullable Listener listener)
  {
    mListener = listener;
  }

  public boolean wasFindRefused()
  {
    return mFindRefused;
  }

  public boolean isFinding()
  {
    return mFinding;
  }

  public void clearPhoneNotifs(@NonNull java.util.List<String> ids)
  {
    Peer phone = mPhone;
    if (phone != null && !mVersionMismatch && !ids.isEmpty())
      send(phone, Messages.notifClear(ids));
  }

  public boolean setFindPhone(boolean ring)
  {
    Peer phone = mPhone;
    if (phone == null || mVersionMismatch)
    {
      mFinding = false;
      return !ring;
    }
    mFinding = ring;
    if (ring)
      mFindStart = android.os.SystemClock.elapsedRealtime();
    send(phone, Messages.find(ring));
    changed();
    return true;
  }

  public void putWeather(@NonNull Messages.Weather weather)
  {
    Messages.Weather stored = getWeather();
    if (stored != null && stored.time > weather.time)
      return;
    mPrefs.edit().putString(KEY_WEATHER, Messages.weather(weather).text()).apply();
    if (mPhoneListener != null)
      mPhoneListener.onPhoneWeather(weather);
  }

  @Nullable
  public Messages.Weather getWeather()
  {
    String json = mPrefs.getString(KEY_WEATHER, null);
    if (json == null)
      return null;
    try
    {
      return Messages.parseWeather(json);
    }
    catch (ProtocolException e)
    {
      return null;
    }
  }

  public void setPhoneListener(@Nullable PhoneListener listener)
  {
    mPhoneListener = listener;
    if (listener != null && !mPendingNotifs.isEmpty())
    {
      List<PendingNotifEvent> queued = new ArrayList<>(mPendingNotifs);
      mPendingNotifs.clear();
      for (PendingNotifEvent ev : queued)
      {
        if (ev.notif != null)
          listener.onPhoneNotification(ev.notif);
        else if (ev.removedId != null)
          listener.onPhoneNotificationRemoved(ev.removedId);
      }
    }
    Messages.Place place = mPendingPlace;
    if (listener != null && place != null)
    {
      AckCallback pendingAck = mPendingPlaceAck;
      mPendingPlace = null;
      mPendingPlaceAck = null;
      listener.onPhonePlace(place, pendingAck != null ? pendingAck : (ok, err) -> {});
    }
    id.moto.link.protocol.Gpx.Trip trip = mPendingTrip;
    MotoTripPlans.Plan plan = mPendingPlan;
    if (listener != null && trip != null && plan != null)
    {
      mPendingTrip = null;
      mPendingPlan = null;
      listener.onPhoneTrip(trip, plan, (ok, err) -> {});
    }
  }

  public boolean consumeAlreadySavedPlace(@NonNull String placeId)
  {
    if (placeId.equals(mAlreadySavedPlaceId))
    {
      mAlreadySavedPlaceId = null;
      return true;
    }
    return false;
  }

  @NonNull
  private AckCallback makeAck(@NonNull Peer originPeer, boolean isTrip, @NonNull String id,
                              boolean defaultOkOnTimeout, @NonNull String timeoutError)
  {
    java.util.concurrent.atomic.AtomicBoolean once = new java.util.concurrent.atomic.AtomicBoolean(false);
    Runnable safety = () -> {
      if (once.compareAndSet(false, true))
      {
        if (!defaultOkOnTimeout)
        {
          mPlaceIds.remove(id);
          if (!isTrip && mPendingPlace != null && id.equals(mPendingPlace.id))
          {
            mPendingPlace = null;
            mPendingPlaceAck = null;
          }
        }
        Peer target = mPhone != null ? mPhone : originPeer;
        if (target != null)
          send(target, isTrip ? Messages.tripAck(id, defaultOkOnTimeout, defaultOkOnTimeout ? "" : timeoutError)
                              : Messages.placeAck(id, defaultOkOnTimeout, defaultOkOnTimeout ? "" : timeoutError));
      }
    };
    mHandler.postDelayed(safety, 12_000L);
    return (ok, error) -> mHandler.post(() -> {
      if (once.compareAndSet(false, true))
      {
        mHandler.removeCallbacks(safety);
        if (!ok)
          mPlaceIds.remove(id);
        Peer target = mPhone != null ? mPhone : originPeer;
        if (target != null)
          send(target, isTrip ? Messages.tripAck(id, ok, error) : Messages.placeAck(id, ok, error));
      }
    });
  }

  private void bringCockpitToFront()
  {
    try
    {
      android.content.Intent intent =
          new android.content.Intent(mContext, id.moto.nav.MotoMainActivity.class)
              .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK
                        | android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP);
      mContext.startActivity(intent);
    }
    catch (RuntimeException e)
    {
      Log.w(TAG, "Couldn't bring cockpit to front for phone place", e);
    }
  }

  public void setOnlineDataListener(@Nullable OnlineDataListener listener)
  {
    mOnlineDataListener = listener;
  }

  public boolean supportsPhoneOnlineData()
  {
    return mPhone != null && !mVersionMismatch && Protocol.supportsOnlineData(mPhoneMinor);
  }

  public boolean supportsPhoneIncidents()
  {
    return mPhone != null && !mVersionMismatch && Protocol.supportsIncidents(mPhoneMinor);
  }

  private static boolean isValidCoord(double lat, double lon)
  {
    return !Double.isNaN(lat) && !Double.isNaN(lon) && lat >= -90.0 && lat <= 90.0 && lon >= -180.0 && lon <= 180.0;
  }

  public boolean requestSearch(@NonNull String requestId, @NonNull String query, double lat, double lon)
  {
    Peer phone = mPhone;
    if (!supportsPhoneOnlineData() || phone == null || !isValidCoord(lat, lon))
      return false;
    try
    {
      JSONObject o = new JSONObject()
                         .put("id", requestId)
                         .put("query", query)
                         .put("lat", lat)
                         .put("lon", lon);
      send(phone, id.moto.link.protocol.Message.json(Protocol.SEARCH_REQ, o.toString()));
      return true;
    }
    catch (JSONException e)
    {
      return false;
    }
  }

  public boolean requestTraffic(@NonNull String requestId, double lat, double lon, int zoom)
  {
    Peer phone = mPhone;
    if (!supportsPhoneOnlineData() || phone == null)
      return false;
    int safeZoom = Math.max(0, Math.min(22, zoom));
    send(phone, Messages.trafficReq(requestId, lat, lon, safeZoom));
    return true;
  }

  public boolean requestIncidents(@NonNull String requestId, double minLon, double minLat, double maxLon, double maxLat,
                                  @Nullable String language)
  {
    Peer phone = mPhone;
    if (!supportsPhoneIncidents() || phone == null)
      return false;
    if (!isValidCoord(minLat, minLon) || !isValidCoord(maxLat, maxLon) || minLon > maxLon || minLat > maxLat)
      return false;
    send(phone, Messages.incidentsReq(requestId, minLon, minLat, maxLon, maxLat, language));
    return true;
  }

  @Nullable
  public Bitmap getIcon(@NonNull String hash)
  {
    if (hash.isEmpty())
      return null;
    Bitmap b = mIcons.get(hash);
    Peer phone = mPhone;
    if (b == null && phone != null && !mVersionMismatch && Messages.isIconHash(hash) && mRequestedIcons.add(hash))
      send(phone, Messages.iconRequest(hash));
    return b;
  }

  public void start()
  {
    if (mStarted)
      return;
    if (!hasPermissions())
    {
      Log.w(TAG, "Missing Bluetooth permissions");
      return;
    }
    mStarted = true;
    mHidLink.start();
    mHandler.postDelayed(mBikePosTick, BIKE_POS_MS);
    Intent battery =
        ContextCompat.registerReceiver(mContext, mBatteryReceiver, new IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                                       ContextCompat.RECEIVER_NOT_EXPORTED);
    if (battery != null)
      mBatteryReceiver.onReceive(mContext, battery);
    ContextCompat.registerReceiver(mContext, mBondReceiver, new IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED),
                                   ContextCompat.RECEIVER_NOT_EXPORTED);
    ContextCompat.registerReceiver(mContext, mAdapterReceiver, new IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED),
                                   ContextCompat.RECEIVER_NOT_EXPORTED);
    open();
  }

  public void stop()
  {
    if (!mStarted)
      return;
    mStarted = false;
    mContext.unregisterReceiver(mBatteryReceiver);
    mContext.unregisterReceiver(mBondReceiver);
    mContext.unregisterReceiver(mAdapterReceiver);
    mHidLink.stop();
    mHandler.removeCallbacks(mBikePosTick);
    close();
  }

  public boolean isStarted()
  {
    return mStarted;
  }

  public boolean isPaired()
  {
    return pairedAddress() != null;
  }

  public boolean isBluetoothEnabled()
  {
    BluetoothAdapter adapter = adapter();
    return adapter != null && adapter.isEnabled();
  }

  public boolean isLinked()
  {
    return mStarted && mPhone != null && isBluetoothEnabled();
  }

  @Nullable
  private Phone phoneInUse()
  {
    String address = pairedAddress();
    return address == null ? null : getPhone(address);
  }

  @NonNull
  public String getPhoneName()
  {
    Phone p = phoneInUse();
    return p == null ? "Phone" : p.name;
  }

  public void setPhoneAlias(@NonNull String address, @NonNull String alias)
  {
    if (getPhone(address) == null)
      return;
    putPhone(address, "alias", alias.trim());
    changed();
  }

  @NonNull
  public String getPhoneApp()
  {
    Phone p = phoneInUse();
    return p == null ? "" : p.app;
  }

  public int getPhoneBattery()
  {
    return mPhone == null ? -1 : mPhoneBattery;
  }

  public boolean isPhoneCharging()
  {
    return mPhoneCharging;
  }

  public int getPhoneSignal()
  {
    return mPhone == null ? -1 : mPhoneSignal;
  }

  @NonNull
  public String getPhoneNet()
  {
    return mPhone == null ? "" : mPhoneNet;
  }

  public long getLinkedSince()
  {
    return mPhone == null ? 0 : mLinkedSince;
  }

  public long getLastSeen()
  {
    Phone p = phoneInUse();
    return p == null ? 0 : p.lastSeen;
  }

  public boolean isVersionMismatch()
  {
    return mPhone != null && mVersionMismatch;
  }

  public int getPhoneVersion()
  {
    return mPhoneVersion;
  }

  public boolean isPairing()
  {
    return pairingRemainingMs() > 0;
  }

  public long pairingRemainingMs()
  {
    return Math.max(0, mPairingUntil - SystemClock.elapsedRealtime());
  }

  @NonNull
  public String getPairingPin()
  {
    return mPairingPin;
  }

  @Nullable
  public String getWrongPinPhone()
  {
    return mWrongPinPhone;
  }

  @Nullable
  public String getBondingPhone()
  {
    return mBondingPhone;
  }

  public long bondingRemainingMs()
  {
    return Math.max(0, mBondingSince + BOND_PROMPT_MS - SystemClock.elapsedRealtime());
  }

  @Nullable
  private BluetoothAdapter adapter()
  {
    BluetoothManager manager = (BluetoothManager) mContext.getSystemService(Context.BLUETOOTH_SERVICE);
    return manager == null ? null : manager.getAdapter();
  }

  private boolean canScan()
  {
    return ContextCompat.checkSelfPermission(mContext, Manifest.permission.BLUETOOTH_SCAN)
 == PackageManager.PERMISSION_GRANTED;
  }

  @Nullable
  public String getOldLinkPhone()
  {
    return mOldLinkPhone;
  }

  public int pinTriesLeft()
  {
    return PIN_TRIES - mWrongPins;
  }

  public boolean wasClosedByWrongPins()
  {
    return mClosedByWrongPins;
  }

  public void clearPairingNotice()
  {
    mClosedByWrongPins = false;
  }

  public boolean isAdvertising()
  {
    return mAdvertising;
  }

  public void openPairing()
  {
    start();
    mPairingPin = String.format(Locale.ROOT, "%04d", new SecureRandom().nextInt(10_000));
    mWrongPins = 0;
    mWrongPinPhone = null;
    mOldLinkPhone = null;
    mBondingPhone = null;
    mClosedByWrongPins = false;
    mPairingUntil = SystemClock.elapsedRealtime() + PAIRING_WINDOW_MS;
    mHandler.removeCallbacks(mPairingScan);
    mPairingScan.run();
    mHandler.removeCallbacks(mPairingTimeout);
    mHandler.postDelayed(mPairingTimeout, PAIRING_WINDOW_MS);
    Log.i(TAG, "Pairing window open");
    restartAdvertising();
    changed();
  }

  public void closePairing()
  {
    mClosedByWrongPins = false;
    if (mPairingUntil == 0)
      return;
    mPairingUntil = 0;
    mBondingPhone = null;
    mHandler.removeCallbacks(mPairingTimeout);
    mHandler.removeCallbacks(mPairingScan);
    BluetoothAdapter adapter = adapter();
    if (adapter != null && canScan())
      adapter.cancelDiscovery();
    Log.i(TAG, "Pairing window closed");
    restartAdvertising();
    changed();
  }

  public void forgetPhone(@NonNull String address)
  {
    JSONObject all = phones();
    all.remove(address);
    SharedPreferences.Editor e = mPrefs.edit().putString(KEY_PHONES, all.toString());
    if (address.equals(pairedAddress()))
    {
      Peer peer = mPeers.get(address);
      if (peer != null)
        send(peer, Messages.forgotten());
      dropPhoneInUse();
      e.remove(KEY_ADDRESS);
    }
    e.apply();
    Log.i(TAG, "Phone forgotten");
    updateAdvertising();
    changed();
  }

  private boolean hasPermissions()
  {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S)
      return true;
    return ContextCompat.checkSelfPermission(mContext, Manifest.permission.BLUETOOTH_CONNECT)
     == PackageManager.PERMISSION_GRANTED
 && ContextCompat.checkSelfPermission(mContext, Manifest.permission.BLUETOOTH_ADVERTISE)
        == PackageManager.PERMISSION_GRANTED;
  }

  private void open()
  {
    if (mServer != null || !mStarted)
      return;
    mHandler.removeCallbacks(mBikePosTick);
    mHandler.postDelayed(mBikePosTick, BIKE_POS_MS);
    BluetoothManager manager = (BluetoothManager) mContext.getSystemService(Context.BLUETOOTH_SERVICE);
    BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
    if (adapter == null || !adapter.isEnabled())
      return;
    try
    {
      mServer = manager.openGattServer(mContext, mCallback);
      if (mServer == null)
        return;
      mAdvertiser = adapter.getBluetoothLeAdvertiser();
      mPendingServices.clear();
      mPendingServices.add(buildService());
      addNextService();
    }
    catch (RuntimeException e)
    {
      Log.w(TAG, "Unable to open GATT server", e);
      close();
    }
  }

  @NonNull
  private BluetoothGattService buildService()
  {
    BluetoothGattService service =
        new BluetoothGattService(Protocol.SERVICE, BluetoothGattService.SERVICE_TYPE_PRIMARY);
    mToPhone = new BluetoothGattCharacteristic(Protocol.TO_PHONE, BluetoothGattCharacteristic.PROPERTY_NOTIFY,
                                               BluetoothGattCharacteristic.PERMISSION_READ_ENCRYPTED_MITM);
    mToPhone.addDescriptor(
        new BluetoothGattDescriptor(Protocol.CCCD, BluetoothGattDescriptor.PERMISSION_READ_ENCRYPTED_MITM
                                                       | BluetoothGattDescriptor.PERMISSION_WRITE_ENCRYPTED_MITM));
    BluetoothGattCharacteristic toHead =
        new BluetoothGattCharacteristic(Protocol.TO_HEAD, BluetoothGattCharacteristic.PROPERTY_WRITE,
                                        BluetoothGattCharacteristic.PERMISSION_WRITE_ENCRYPTED_MITM);
    service.addCharacteristic(mToPhone);
    service.addCharacteristic(toHead);
    return service;
  }

  private void addNextService()
  {
    BluetoothGattServer server = mServer;
    BluetoothGattService next = mPendingServices.peek();
    if (server == null || next == null)
      return;
    if (!server.addService(next))
    {
      Log.w(TAG, "addService refused");
      close();
    }
  }

  private void onServiceAddedMain(int status, @NonNull BluetoothGattService service)
  {
    if (mServer == null)
      return;
    if (status != BluetoothGatt.GATT_SUCCESS)
    {
      Log.w(TAG, "Service " + service.getUuid() + " not added: " + status);
      close();
      return;
    }
    mPendingServices.poll();
    if (!mPendingServices.isEmpty())
    {
      addNextService();
      return;
    }
    mReady = true;
    Log.i(TAG, "GATT server ready");
    updateAdvertising();
  }

  private void close()
  {
    mHandler.removeCallbacks(mPairingTimeout);
    if (mPairingUntil > 0)
      mHandler.postDelayed(mPairingTimeout, pairingRemainingMs());
    stopAdvertising();
    BluetoothGattServer server = mServer;
    if (server != null)
    {
      try
      {
        for (Peer peer : mPeers.values())
          server.cancelConnection(peer.device);
        server.clearServices();
        server.close();
      }
      catch (RuntimeException e)
      {
        Log.w(TAG, "close failed", e);
      }
    }
    mServer = null;
    mToPhone = null;
    mReady = false;
    mPendingServices.clear();
    mPeers.clear();
    mQueue.clear();
    mInFlight = null;
    boolean wasLinked = mPhone != null;
    mPhone = null;
    mPhoneMinor = 0;
    if (wasLinked)
    {
      mPendingNotifs.clear();
      changed();
    }
  }

  private boolean shouldAdvertise()
  {
    if (!mReady || mServer == null)
      return false;
    if (isPairing())
      return true;
    String address = pairedAddress();
    return address != null && !mPeers.containsKey(address);
  }

  private void updateAdvertising()
  {
    if (shouldAdvertise())
      startAdvertising();
    else
      stopAdvertising();
  }

  private void restartAdvertising()
  {
    if (mAdvertising && mAdvertisingFast != isPairing())
      stopAdvertising();
    updateAdvertising();
  }

  private void startAdvertising()
  {
    if (mAdvertising || mAdvertiser == null)
      return;
    mAdvertisingFast = isPairing();
    AdvertiseSettings settings = new AdvertiseSettings.Builder()
                                     .setAdvertiseMode(mAdvertisingFast ? AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY
                                                                        : AdvertiseSettings.ADVERTISE_MODE_BALANCED)
                                     .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM)
                                     .setConnectable(true)
                                     .build();
    AdvertiseData data = new AdvertiseData.Builder().addServiceUuid(new ParcelUuid(Protocol.SERVICE)).build();
    AdvertiseData scan = new AdvertiseData.Builder().setIncludeDeviceName(mAdvertiseName).build();
    try
    {
      mAdvertiser.startAdvertising(settings, data, scan, mAdvertiseCallback);
      mAdvertising = true;
    }
    catch (RuntimeException e)
    {
      Log.w(TAG, "startAdvertising failed", e);
    }
  }

  private void stopAdvertising()
  {
    if (!mAdvertising || mAdvertiser == null)
      return;
    try
    {
      mAdvertiser.stopAdvertising(mAdvertiseCallback);
    }
    catch (RuntimeException ignored)
    {}
    mAdvertising = false;
  }

  @NonNull
  private static String key(@NonNull BluetoothDevice device)
  {
    return device.getAddress().toUpperCase(Locale.ROOT);
  }

  @Nullable
  private String pairedAddress()
  {
    return mPrefs.getString(KEY_ADDRESS, null);
  }

  private boolean isPairedPhone(@NonNull BluetoothDevice device)
  {
    return key(device).equals(pairedAddress());
  }

  private boolean isAllowed(@NonNull BluetoothDevice device)
  {
    return isPairedPhone(device) || isPairing();
  }

  private void onConnected(@NonNull BluetoothDevice device)
  {
    String key = key(device);
    if (!mPeers.containsKey(key))
      mPeers.put(key, new Peer(device));
    Log.i(TAG, "Connected " + (isPairedPhone(device) ? "paired phone" : "other device"));
    updateAdvertising();
  }

  private void onDisconnected(@NonNull BluetoothDevice device, int status)
  {
    Peer peer = mPeers.remove(key(device));
    if (peer == null)
      return;
    Log.i(TAG, "Disconnected, status " + status);
    dropPackets(peer);
    if (mPhone == peer)
    {
      mPhone = null;
      mPhoneMinor = 0;
      mPhoneBattery = -1;
      mPhoneSignal = -1;
      mPhoneNet = "";
      mPendingNotifs.clear();
      if (mFinding)
      {
        mFinding = false;
        if (mPhoneListener != null)
          mPhoneListener.onPhoneFindStopped();
      }
      mSeenSaved = 0;
      markSeen();
      changed();
    }
    updateAdvertising();
  }

  private void disconnect(@NonNull Peer peer)
  {
    BluetoothGattServer server = mServer;
    if (server == null)
      return;
    try
    {
      server.cancelConnection(peer.device);
    }
    catch (RuntimeException e)
    {
      Log.w(TAG, "cancelConnection failed", e);
    }
  }

  private void respond(@NonNull BluetoothDevice device, int requestId, int status, int offset, @Nullable byte[] value)
  {
    BluetoothGattServer server = mServer;
    if (server == null)
      return;
    try
    {
      server.sendResponse(device, requestId, status, offset, value);
    }
    catch (RuntimeException e)
    {
      Log.w(TAG, "sendResponse failed", e);
    }
  }

  private void onWrite(@NonNull BluetoothDevice device, int requestId, @NonNull BluetoothGattCharacteristic c,
                       boolean prepared, boolean responseNeeded, int offset, @NonNull byte[] value)
  {
    Peer peer = mPeers.get(key(device));
    int status = BluetoothGatt.GATT_SUCCESS;
    if (!Protocol.TO_HEAD.equals(c.getUuid()))
      status = BluetoothGatt.GATT_WRITE_NOT_PERMITTED;
    else if (prepared || offset != 0)
      status = BluetoothGatt.GATT_REQUEST_NOT_SUPPORTED;
    else if (peer == null || !isAllowed(device))
      status = BluetoothGatt.GATT_INSUFFICIENT_AUTHORIZATION;
    if (responseNeeded)
      respond(device, requestId, status, offset, null);
    if (status != BluetoothGatt.GATT_SUCCESS)
    {
      Log.w(TAG, "Write rejected: " + status);
      return;
    }
    Message m = peer.in.feed(value);
    if (m != null)
      onMessage(peer, m);
  }

  private void onDescriptorWrite(@NonNull BluetoothDevice device, int requestId, @NonNull BluetoothGattDescriptor d,
                                 boolean prepared, boolean responseNeeded, int offset, @NonNull byte[] value)
  {
    Peer peer = mPeers.get(key(device));
    int status = BluetoothGatt.GATT_SUCCESS;
    if (!Protocol.CCCD.equals(d.getUuid()))
      status = BluetoothGatt.GATT_WRITE_NOT_PERMITTED;
    else if (prepared || offset != 0 || value.length != 2)
      status = BluetoothGatt.GATT_REQUEST_NOT_SUPPORTED;
    else if (peer == null || !isAllowed(device))
      status = BluetoothGatt.GATT_INSUFFICIENT_AUTHORIZATION;
    if (responseNeeded)
      respond(device, requestId, status, offset, status == BluetoothGatt.GATT_SUCCESS ? value : null);
    if (status != BluetoothGatt.GATT_SUCCESS)
      return;
    peer.subscribed = (value[0] & 0x01) != 0;
    Log.i(TAG, "Notifications " + (peer.subscribed ? "on" : "off"));
  }

  private void onMessage(@NonNull Peer peer, @NonNull Message m)
  {
    try
    {
      if (m.type == Protocol.HELLO)
      {
        onHello(peer, Messages.parseHello(m));
        return;
      }
      if (peer != mPhone || mVersionMismatch)
        return;
      markSeen();
      switch (m.type)
      {
      case Protocol.PING: send(peer, Messages.pong(Messages.parseTime(m))); break;
      case Protocol.PONG: break;
      case Protocol.BATTERY:
        Messages.Battery b = Messages.parseBattery(m);
        mPhoneBattery = b.level;
        mPhoneCharging = b.charging;
        mPhoneSignal = b.signal;
        mPhoneNet = b.net;
        changed();
        break;
      case Protocol.NOTIF:
        Messages.Notif n = Messages.parseNotif(m);
        if (mPhoneListener != null)
          mPhoneListener.onPhoneNotification(n);
        else
        {
          mPendingNotifs.removeIf(ev -> ev.notif != null && n.id.equals(ev.notif.id));
          while (mPendingNotifs.size() >= MAX_PENDING_NOTIFS)
            mPendingNotifs.removeFirst();
          mPendingNotifs.addLast(new PendingNotifEvent(n));
        }
        break;
      case Protocol.NOTIF_REMOVED:
        String id = Messages.parseNotifRemoved(m);
        if (mPhoneListener != null)
          mPhoneListener.onPhoneNotificationRemoved(id);
        else
        {
          boolean removedQueued = mPendingNotifs.removeIf(ev -> ev.notif != null && id.equals(ev.notif.id));
          if (!removedQueued)
          {
            while (mPendingNotifs.size() >= MAX_PENDING_NOTIFS)
              mPendingNotifs.removeFirst();
            mPendingNotifs.addLast(new PendingNotifEvent(id));
          }
        }
        break;
      case Protocol.CALL:
        Messages.Call call = Messages.parseCall(m);
        if (mPhoneListener != null)
          mPhoneListener.onPhoneCall(call);
        break;
      case Protocol.FIND_STATE:
        if (!Messages.parseRing(m) && mFinding)
        {
          mFinding = false;
          mFindRefused = android.os.SystemClock.elapsedRealtime() - mFindStart < 3000L;
          if (mPhoneListener != null)
            mPhoneListener.onPhoneFindStopped();
          changed();
        }
        break;
      case Protocol.WEATHER: putWeather(Messages.parseWeather(m)); break;
      case Protocol.PLACE:
      {
        Messages.Place place = Messages.parsePlace(m);
        if (mPlaceIds.contains(place.id))
        {
          send(peer, Messages.placeAck(place.id, true, ""));
          break;
        }
        mPlaceIds.addLast(place.id);
        if (mPlaceIds.size() > 32)
          mPlaceIds.removeFirst();
        boolean isNav = Messages.Place.NAVIGATE.equals(place.action);
        AckCallback ack = makeAck(peer, false, place.id, !isNav, isNav ? "no_route" : "");
        if (mPhoneListener != null)
        {
          mPhoneListener.onPhonePlace(place, ack);
        }
        else if (Messages.Place.SAVE.equals(place.action))
        {
          MotoPlaces.add(mContext, new MotoPlaces.Place(place.name, place.name, place.lat, place.lon));
          mAlreadySavedPlaceId = place.id;
          mPendingPlace = place;
          mPendingPlaceAck = null;
          ack.done(true, "");
        }
        else
        {
          mPendingPlace = place;
          mPendingPlaceAck = ack;
          bringCockpitToFront();
        }
        break;
      }
      case Protocol.TRIP:
      {
        Messages.Trip trip = Messages.parseTrip(m);
        if (mPlaceIds.contains(trip.id))
        {
          send(peer, Messages.tripAck(trip.id, true, ""));
          break;
        }
        mPlaceIds.addLast(trip.id);
        if (mPlaceIds.size() > 32)
          mPlaceIds.removeFirst();
        AckCallback ack = makeAck(peer, true, trip.id, false, "import_failed");
        new Thread(() -> {
          id.moto.link.protocol.Gpx.Trip gpx = null;
          MotoTripPlans.Plan saved = null;
          try
          {
            gpx = MotoGpxImport.fromMessage(trip);
            saved = MotoGpxImport.save(mContext, gpx);
          }
          catch (RuntimeException e)
          {
            Log.e(TAG, "Failed to import GPX trip from phone", e);
          }
          final id.moto.link.protocol.Gpx.Trip finalGpx = gpx;
          final MotoTripPlans.Plan finalSaved = saved;
          mHandler.post(() -> {
            if (finalGpx == null || finalSaved == null)
            {
              ack.done(false, "import_failed");
              return;
            }
            if (mPhoneListener != null)
            {
              mPhoneListener.onPhoneTrip(finalGpx, finalSaved, ack);
            }
            else
            {
              mPendingTrip = finalGpx;
              mPendingPlan = finalSaved;
              ack.done(true, "");
            }
          });
        }, "moto-gpx-import").start();
        break;
      }
      case Protocol.TRIPS_REQ: sendRides(peer, Rides.parseTripsReq(m)); break;
      case Protocol.TRIP_REQ:
        mCancelledRide = 0;
        sendRide(peer, Rides.parseTripReq(m));
        break;
      case Protocol.TRIP_CANCEL: mCancelledRide = Rides.parseTripCancel(m); break;
      case Protocol.ICON:
        Messages.Icon icon = Messages.parseIcon(m);
        if (mIcons.put(icon.hash, icon.png) && mPhoneListener != null)
          mPhoneListener.onPhoneIcon(icon.hash);
        break;
      case Protocol.SEARCH_RES:
      {
        try
        {
          JSONObject o = new JSONObject(m.text());
          String reqId = o.optString("id", "");
          String status = o.optString("status", "error");
          String data = o.optString("data", "");
          OnlineDataListener listener = mOnlineDataListener;
          if (listener != null && !reqId.isEmpty())
            listener.onSearchResult(reqId, status, data);
        }
        catch (JSONException e)
        {
          Log.w(TAG, "Bad SEARCH_RES: " + e.getMessage());
        }
        break;
      }
      case Protocol.TRAFFIC_RES:
      {
        Messages.TrafficRes res = Messages.parseTrafficRes(m);
        OnlineDataListener listener = mOnlineDataListener;
        if (listener != null)
          listener.onTrafficResult(res);
        break;
      }
      case Protocol.INCIDENTS_RES:
      {
        Messages.IncidentsRes res = Messages.parseIncidentsRes(m);
        OnlineDataListener listener = mOnlineDataListener;
        if (listener != null)
          listener.onIncidentsResult(res);
        break;
      }
      default: Log.i(TAG, "Ignoring " + m);
      }
    }
    catch (ProtocolException e)
    {
      Log.w(TAG, "Bad " + m + ": " + e.getMessage());
    }
  }

  static boolean sendsPin(@NonNull String app)
  {
    String[] v = app.split("\\.");
    try
    {
      int major = Integer.parseInt(v[0]);
      return major > 1 || (major == 1 && v.length > 1 && Integer.parseInt(v[1]) >= 6);
    }
    catch (NumberFormatException e)
    {
      return false;
    }
  }

  private void onHello(@NonNull Peer peer, @NonNull Messages.Hello hello)
  {
    BluetoothDevice device = peer.device;
    if (!isPairedPhone(device))
    {
      if (!isPairing() || device.getBondState() != BluetoothDevice.BOND_BONDED)
      {
        disconnect(peer);
        return;
      }
      if (hello.pin.isEmpty())
      {
        if (!sendsPin(hello.app))
          mOldLinkPhone = hello.name.isEmpty() ? "A phone" : hello.name;
        send(peer, Messages.pairRefused(pinTriesLeft()));
        mHandler.postDelayed(() -> disconnect(peer), 1000);
        changed();
        return;
      }
      if (!hello.pin.equals(mPairingPin))
      {
        onWrongPin(peer, hello.name);
        return;
      }
      dropPhoneInUse();
      mPrefs.edit().putString(KEY_ADDRESS, key(device)).apply();
      Log.i(TAG, "Paired a new phone");
      closePairing();
    }
    putPhone(key(device), "name", hello.name);
    putPhone(key(device), "app", hello.app);
    boolean fresh = mPhone != peer;
    mPhone = peer;
    mPhoneVersion = hello.version;
    mPhoneMinor = hello.minor;
    mVersionMismatch = !Protocol.isCompatible(hello.version);
    if (fresh)
    {
      mLinkedSince = System.currentTimeMillis();
      mRequestedIcons.clear();
    }
    markSeen();
    Log.i(TAG, "Hello from phone, protocol " + hello.version + ", app " + hello.app);
    send(peer, Messages.hello(BuildConfig.MOTO_VERSION, HEAD_UNIT_NAME));
    if (!mVersionMismatch)
    {
      mSentBatteryLevel = -1;
      sendBatteryIfChanged();
      sendBikePos(false);
    }
    updateAdvertising();
    changed();
  }

  private void sendBatteryIfChanged()
  {
    Peer phone = mPhone;
    if (phone == null || mVersionMismatch || mBatteryLevel < 0)
      return;
    if (mBatteryLevel == mSentBatteryLevel && mBatteryCharging == mSentBatteryCharging)
      return;
    mSentBatteryLevel = mBatteryLevel;
    mSentBatteryCharging = mBatteryCharging;
    send(phone, Messages.battery(mBatteryLevel, mBatteryCharging));
  }

  private void markSeen()
  {
    long now = System.currentTimeMillis();
    String address = pairedAddress();
    if (address == null || now - mSeenSaved < 60_000L)
      return;
    mSeenSaved = now;
    putPhone(address, "seen", now);
  }

  private void onWrongPin(@NonNull Peer peer, @NonNull String phone)
  {
    ++mWrongPins;
    mWrongPinPhone = phone.isEmpty() ? "A phone" : phone;
    Log.w(TAG, "Wrong pairing PIN, " + pinTriesLeft() + " tries left");
    send(peer, Messages.pairRefused(pinTriesLeft()));
    mHandler.postDelayed(() -> disconnect(peer), 1000);
    if (pinTriesLeft() <= 0)
    {
      closePairing();
      mClosedByWrongPins = true;
    }
    changed();
  }

  private void changed()
  {
    Listener l = mListener;
    if (l != null)
      l.onPhoneLinkChanged();
    PhoneListener p = mPhoneListener;
    if (p != null)
      p.onPhoneLinkChanged();
  }

  private void sendRides(@NonNull Peer peer, int limit)
  {
    mRidesExecutor.execute(() -> {
      Message list = MotoRides.list(mContext, limit);
      mHandler.post(() -> {
        if (peer == mPhone)
          send(peer, list);
      });
    });
  }

  private void sendRide(@NonNull Peer peer, long id)
  {
    mRidesExecutor.execute(() -> {
      List<Message> parts = MotoRides.ride(mContext, id);
      mHandler.post(() -> {
        if (peer != mPhone || mCancelledRide == id)
          return;
        if (parts == null)
        {
          send(peer, Rides.tripErr(new Rides.TripErr(id, Rides.ERR_GONE)));
          return;
        }
        for (Message part : parts)
          send(peer, part);
      });
    });
  }

  private void sendBikePos(boolean parked)
  {
    Peer phone = mPhone;
    if (phone == null || mVersionMismatch || mBikeParked && !parked)
      return;
    android.location.Location loc = MotoGpsLocation.get(mContext);
    if (loc == null || !parked && (!mBatteryCharging || System.currentTimeMillis() - loc.getTime() > 120_000))
      return;
    send(phone, Rides.bikePos(new Rides.BikePos(loc.getLatitude(), loc.getLongitude(),
                                                loc.hasAccuracy() ? Math.round(loc.getAccuracy()) : -1, loc.getTime(),
                                                parked)));
  }

  public void requestPhoneWeather(double lat, double lon)
  {
    Peer phone = mPhone;
    if (phone == null || mVersionMismatch || !Protocol.supportsWeatherReq(mPhoneMinor))
      return;
    if (!Double.isFinite(lat) || !Double.isFinite(lon) || lat < -90 || lat > 90 || lon < -180 || lon > 180
        || (Math.abs(lat) < 1e-4 && Math.abs(lon) < 1e-4))
      return;
    send(phone, Messages.weatherReq(lat, lon));
  }

  public void sendNavTurn(@NonNull Message msg)
  {
    Peer phone = mPhone;
    if (phone == null || mVersionMismatch || !Protocol.supportsNavTurn(mPhoneMinor))
      return;
    send(phone, msg);
  }

  public void sendBikeParked()
  {
    sendBikePos(true);
    mBikeParked = true;
  }

  public void setBikeParkedManually(boolean parked)
  {
    if (parked)
      sendBikeParked();
    else
      mBikeParked = false;
  }

  public boolean isBikeParked()
  {
    return mBikeParked;
  }

  private void send(@NonNull Peer peer, @NonNull Message m)
  {
    if (!peer.subscribed)
    {
      Log.w(TAG, "Not subscribed, dropping " + m);
      return;
    }
    for (byte[] p : peer.out.encode(m, Protocol.packetSize(peer.mtu)))
      mQueue.add(new Packet(peer, p));
    pump();
  }

  private void pump()
  {
    if (mInFlight != null)
      return;
    BluetoothGattServer server = mServer;
    BluetoothGattCharacteristic toPhone = mToPhone;
    if (server == null || toPhone == null)
    {
      mQueue.clear();
      return;
    }
    Packet p = mQueue.poll();
    if (p == null)
      return;
    if (mPeers.get(key(p.peer.device)) != p.peer)
    {
      pump();
      return;
    }
    int result;
    try
    {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
        result = server.notifyCharacteristicChanged(p.peer.device, toPhone, false, p.value);
      else
      {
        toPhone.setValue(p.value);
        result = server.notifyCharacteristicChanged(p.peer.device, toPhone, false) ? BluetoothGatt.GATT_SUCCESS
                                                                                   : BluetoothGatt.GATT_FAILURE;
      }
    }
    catch (RuntimeException e)
    {
      Log.w(TAG, "notify failed", e);
      result = BluetoothGatt.GATT_FAILURE;
    }
    if (result == BluetoothGatt.GATT_SUCCESS)
    {
      mInFlight = p;
      mHandler.postDelayed(mNotifyTimeout, NOTIFY_TIMEOUT_MS);
      return;
    }
    if (++p.retries <= NOTIFY_RETRIES)
    {
      mQueue.addFirst(p);
      mHandler.postDelayed(this::pump, NOTIFY_RETRY_MS);
      return;
    }
    Log.w(TAG, "notify keeps failing (" + result + "), dropping the link");
    dropPackets(p.peer);
    disconnect(p.peer);
    pump();
  }

  private void onSent(@NonNull BluetoothDevice device, int status)
  {
    Packet p = mInFlight;
    if (p == null || !key(p.peer.device).equals(key(device)))
      return;
    if (status != BluetoothGatt.GATT_SUCCESS)
      Log.w(TAG, "notification sent with status " + status);
    mInFlight = null;
    mHandler.removeCallbacks(mNotifyTimeout);
    pump();
  }

  private void onNotifyTimeout()
  {
    Packet p = mInFlight;
    if (p == null)
      return;
    Log.w(TAG, "No onNotificationSent in 30 s, dropping the link");
    mInFlight = null;
    dropPackets(p.peer);
    disconnect(p.peer);
    pump();
  }

  private void dropPackets(@NonNull Peer peer)
  {
    for (Iterator<Packet> it = mQueue.iterator(); it.hasNext();)
      if (it.next().peer == peer)
        it.remove();
    if (mInFlight != null && mInFlight.peer == peer)
    {
      mInFlight = null;
      mHandler.removeCallbacks(mNotifyTimeout);
      mHandler.post(this::pump);
    }
    peer.in.reset();
  }

  @NonNull
  List<String> debugPeers()
  {
    List<String> out = new ArrayList<>();
    for (Peer p : mPeers.values())
      out.add((isPairedPhone(p.device) ? "phone" : "other") + " mtu " + p.mtu + (p.subscribed ? " subscribed" : ""));
    return out;
  }
}
