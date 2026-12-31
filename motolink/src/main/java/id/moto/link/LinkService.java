package id.moto.link;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.ActivityManager;
import android.app.AlarmManager;
import android.app.ApplicationExitInfo;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.telephony.SignalStrength;
import android.telephony.TelephonyCallback;
import android.telephony.TelephonyDisplayInfo;
import android.telephony.TelephonyManager;
import android.util.Base64;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import id.moto.link.protocol.Message;
import id.moto.link.protocol.Messages;
import id.moto.link.protocol.Protocol;
import id.moto.link.protocol.ProtocolException;
import id.moto.link.protocol.Rides;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.GZIPOutputStream;

@SuppressLint("MissingPermission")
public final class LinkService extends Service implements GattClient.Callback
{
  private static final String TAG = "MotoLink";
  private static final String GZIP_PREFIX = "gz:";
  static final String ACTION_RECONNECT = "id.moto.link.RECONNECT";
  private static final String EXTRA_REASON = "reason";
  private static final String EXTRA_ADDRESS = "address";
  private static final String CHANNEL = "link";
  private static final String CHANNEL_QUIET = "link_quiet";
  private static final int NOTIFICATION_ID = 1;

  private static final long BACKOFF_MIN_MS = 2_000L;
  private static final long BACKOFF_MAX_MS = 64_000L;
  private static final long AUTH_RETRY_MS = 2_000L;
  private static final long GIVE_UP_MS = 10 * 60_000L;
  private static final long IDLE_PROBE_MS = 15 * 60_000L;
  private static final long PING_INTERVAL_MS = 2 * 60_000L;
  private static final long PONG_TIMEOUT_MS = 30_000L;

  private static final long MIN_SEARCH_INTERVAL_MS = 350L;
  private static final long MIN_TRAFFIC_INTERVAL_MS = 5_000L;
  private static final long MIN_INCIDENTS_INTERVAL_MS = 30_000L;
  private static final long SEARCH_CACHE_TTL_MS = 60_000L;

  private static LinkService sLinked;

  private final Handler mHandler = new Handler(Looper.getMainLooper());
  private final ExecutorService mOnlineExecutor = Executors.newSingleThreadExecutor();
  private final java.util.Set<String> mInFlightIds = new java.util.HashSet<>();
  private LinkState mState;
  private GattClient mClient;
  private long mBackoffMs = BACKOFF_MIN_MS;
  private long mDownSince;
  private int mAuthFailures;
  private String mWanted;
  private int mTurn;
  private boolean mHelloReceived;
  private int mPeerMinor;

  private long mLastTrafficMs;
  private long mLastIncidentsMs;

  private int mBatteryLevel = -1;
  private boolean mBatteryCharging;
  private int mSentBatteryLevel = -1;
  private boolean mSentBatteryCharging;
  private int mSignal = -1;
  private String mNet = "";
  private int mSentSignal = -1;
  private String mSentNet = "";
  @Nullable
  private TelephonyManager mTelephony;
  @Nullable
  private Object mTelephonyReg;

  private final Runnable mPing = new Runnable() {
    @Override
    public void run()
    {
      if (mClient.isReady() && mClient.send(Messages.ping(System.currentTimeMillis())))
        mHandler.postDelayed(mPongTimeout, PONG_TIMEOUT_MS);
      mHandler.postDelayed(this, PING_INTERVAL_MS);
    }
  };
  private final Runnable mWeatherTick = new Runnable() {
    @Override
    public void run()
    {
      if (sLinked == null)
        return;
      WeatherUpdater.update(LinkService.this);
      mHandler.postDelayed(this, WeatherUpdater.INTERVAL_MS);
    }
  };
  private final Runnable mPongTimeout = () ->
  {
    Log.w(TAG, "No pong, dropping the link");
    mClient.close();
    onDisconnected(GattClient.STATUS_TIMEOUT, false);
  };

  private final BroadcastReceiver mAdapterReceiver = new BroadcastReceiver() {
    @Override
    public void onReceive(Context context, Intent intent)
    {
      int state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR);
      if (state == BluetoothAdapter.STATE_ON)
        kick("bluetooth on");
      else if (state == BluetoothAdapter.STATE_TURNING_OFF || state == BluetoothAdapter.STATE_OFF)
      {
        WatchTurnNotifier.onBleDisconnected(context);
        mClient.close();
        mState.setStatus(LinkState.Status.BLUETOOTH_OFF);
        goIdle();
      }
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
      mBatteryCharging =
          status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL;
      sendBatteryIfChanged();
    }
  };

  static void start(Context context, String reason)
  {
    start(context, reason, null);
  }

  static void start(Context context, String reason, String address)
  {
    if (!LinkState.get(context).isPaired() || !hasPermission(context))
      return;
    Intent intent = new Intent(context, LinkService.class).putExtra(EXTRA_REASON, reason);
    if (address != null)
      intent.putExtra(EXTRA_ADDRESS, address);
    try
    {
      context.startForegroundService(intent);
    }
    catch (IllegalStateException | SecurityException e)
    {
      Log.w(TAG, "Unable to start the link service (" + reason + ")", e);
    }
  }

  static void stop(Context context)
  {
    context.stopService(new Intent(context, LinkService.class));
    cancelAlarm(context);
  }

  static boolean isLinked()
  {
    return sLinked != null;
  }

  static boolean forward(Message m)
  {
    LinkService s = sLinked;
    return s != null && s.mClient.send(m);
  }

  static void sendPlace(Context context, Messages.Place place)
  {
    new PlaceQueue(context).add(place);
    LinkState.get(context).notifyChanged();
    LinkService s = sLinked;
    if (s != null)
    {
      synchronized (s.mInFlightIds)
      {
        s.mInFlightIds.add(place.id);
      }
      if (s.mClient.send(Messages.place(place)))
        return;
      synchronized (s.mInFlightIds)
      {
        s.mInFlightIds.remove(place.id);
      }
    }
    start(context, "place");
  }

  static boolean sendTrip(Context context, Messages.Trip trip, int stops, String address)
  {
    Message m = Messages.trip(trip);
    new TripQueue(context).add(trip.id, trip.name, stops, address, m);
    LinkState state = LinkState.get(context);
    state.notifyChanged();
    LinkState.HeadUnit unit = state.unit(address);
    LinkService s = sLinked;
    if (address.equals(state.address()) && unit != null && Protocol.supportsTrips(unit.minor) && s != null)
    {
      synchronized (s.mInFlightIds)
      {
        s.mInFlightIds.add(trip.id);
      }
      if (s.mClient.send(m))
        return true;
      synchronized (s.mInFlightIds)
      {
        s.mInFlightIds.remove(trip.id);
      }
    }
    if (address.equals(state.address()))
      start(context, "trip");
    return false;
  }

  static boolean hasPermission(Context context)
  {
    return Build.VERSION.SDK_INT < Build.VERSION_CODES.S
        || context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
  }

  @Override
  public void onCreate()
  {
    super.onCreate();
    I18n.init(this);
    mState = LinkState.get(this);
    mClient = new GattClient(this, this);
    if (Build.VERSION.SDK_INT >= 30)
      Api30Exit.logLastExit(this);
    NotificationManager nm = getSystemService(NotificationManager.class);
    nm.createNotificationChannel(
        new NotificationChannel(CHANNEL, "Link to RYDNEX", NotificationManager.IMPORTANCE_LOW));
    nm.createNotificationChannel(
        new NotificationChannel(CHANNEL_QUIET, "Link to RYDNEX (hidden)", NotificationManager.IMPORTANCE_MIN));
    androidx.core.content.ContextCompat.registerReceiver(
        this, mAdapterReceiver, new IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED),
        androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED);
    Intent battery = androidx.core.content.ContextCompat.registerReceiver(
        this, mBatteryReceiver, new IntentFilter(Intent.ACTION_BATTERY_CHANGED),
        androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED);
    if (battery != null)
      mBatteryReceiver.onReceive(this, battery);
    mTelephony = getSystemService(TelephonyManager.class);
    if (Build.VERSION.SDK_INT >= 31 && mTelephony != null)
    {
      try
      {
        mTelephonyReg = Api31Telephony.register(this, mTelephony, () -> sendBatteryIfChanged(),
                                                (sig, net) -> {
                                                  if (sig >= 0)
                                                    mSignal = sig;
                                                  if (net != null)
                                                    mNet = net;
                                                });
      }
      catch (SecurityException e)
      {
        Log.w(TAG, "No signal updates", e);
        mTelephony = null;
      }
    }
  }

  @Override
  public int onStartCommand(Intent intent, int flags, int startId)
  {
    if (!mState.isPaired() || !hasPermission(this))
    {
      stopSelf();
      return START_NOT_STICKY;
    }
    try
    {
      if (Build.VERSION.SDK_INT >= 29)
        startForeground(NOTIFICATION_ID, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
      else
        startForeground(NOTIFICATION_ID, buildNotification());
    }
    catch (RuntimeException e)
    {
      Log.w(TAG, "startForeground failed", e);
      stopSelf();
      return START_NOT_STICKY;
    }
    String reason = intent == null ? "restart" : intent.getStringExtra(EXTRA_REASON);
    String wanted = intent == null ? null : mState.find(intent.getStringExtra(EXTRA_ADDRESS));
    if (wanted == null && ("presence".equals(reason) || "acl".equals(reason)))
    {
      List<LinkState.HeadUnit> units = mState.units();
      if (units.size() == 1)
        wanted = units.get(0).address;
      else
        mState.clearRefused();
    }
    if (wanted != null)
      mWanted = wanted;
    if ("manual".equals(reason))
      mState.clearRefused();
    if (mState.status() == LinkState.Status.REPAIR_NEEDED && mWanted == null)
    {
      stopSelf();
      return START_NOT_STICKY;
    }
    kick(reason == null ? "start" : reason);
    return START_STICKY;
  }

  @Override
  public void onDestroy()
  {
    sLinked = null;
    mPeerMinor = 0;
    mHandler.removeCallbacksAndMessages(null);
    mOnlineExecutor.shutdownNow();
    mClient.close();
    unregisterReceiver(mAdapterReceiver);
    unregisterReceiver(mBatteryReceiver);
    if (Build.VERSION.SDK_INT >= 31 && mTelephony != null && mTelephonyReg != null)
      Api31Telephony.unregister(mTelephony, mTelephonyReg);
    mTelephonyReg = null;
    WatchTurnNotifier.onBleDisconnected(this);
    LinkState.Status s = mState.status();
    if (s == LinkState.Status.CONNECTED || s == LinkState.Status.CONNECTING)
      mState.setStatus(mState.isPaired() ? LinkState.Status.WAITING : LinkState.Status.NOT_PAIRED);
    super.onDestroy();
  }

  @Override
  public IBinder onBind(Intent intent)
  {
    return null;
  }

  private void kick(String reason)
  {
    if (mClient.isActive())
      return;
    String target = pickTarget();
    if (target == null)
    {
      mState.setStatus(LinkState.Status.REPAIR_NEEDED);
      stopSelf();
      return;
    }
    if (!target.equals(mState.address()))
      mAuthFailures = 0;
    mState.setCurrent(target);
    BluetoothDevice device = headUnit();
    if (device == null)
    {
      mState.setStatus(LinkState.Status.BLUETOOTH_OFF);
      goIdle();
      return;
    }
    if (device.getBondState() != BluetoothDevice.BOND_BONDED)
    {
      Log.w(TAG, "Head unit is not bonded any more");
      refused();
      return;
    }
    Log.i(TAG, "Connecting (" + reason + ")");
    cancelAlarm(this);
    if (mDownSince == 0)
      mDownSince = SystemClock.elapsedRealtime();
    mState.setStatus(LinkState.Status.CONNECTING);
    updateNotification();
    mClient.connect(device);
  }

  private String pickTarget()
  {
    String wanted = mWanted;
    mWanted = null;
    if (mState.unit(wanted) != null)
      return wanted;
    List<String> open = new ArrayList<>();
    for (LinkState.HeadUnit u : mState.units())
      if (!u.refused)
        open.add(u.address);
    return open.isEmpty() ? null : open.get(mTurn % open.size());
  }

  private void refused()
  {
    mAuthFailures = 0;
    mState.setRefused(mState.address(), true);
    ++mTurn;
    if (mState.restingStatus() == LinkState.Status.REPAIR_NEEDED)
    {
      Log.w(TAG, "Every head unit refuses us, re-pair needed");
      mState.setStatus(LinkState.Status.REPAIR_NEEDED);
      stopSelf();
      return;
    }
    mState.setStatus(LinkState.Status.CONNECTING);
    scheduleAlarm(this, AUTH_RETRY_MS);
  }

  private BluetoothDevice headUnit()
  {
    BluetoothManager bm = getSystemService(BluetoothManager.class);
    BluetoothAdapter adapter = bm == null ? null : bm.getAdapter();
    String address = mState.address();
    if (adapter == null || !adapter.isEnabled() || address == null)
      return null;
    for (BluetoothDevice d : adapter.getBondedDevices())
      if (d.getAddress().equalsIgnoreCase(address))
        return d;
    return adapter.getRemoteDevice(address);
  }

  @Override
  public void onReady()
  {
    mHelloReceived = false;
    mPeerMinor = 0;
    if (mState.isAwaitingPin())
    {
      stop(this);
      return;
    }
    mClient.send(Messages.hello(BuildConfig.VERSION_NAME, deviceName(), mState.pairingPin()));
  }

  @Override
  public void onMessage(Message m)
  {
    try
    {
      if (m.type == Protocol.HELLO)
      {
        onHello(Messages.parseHello(m));
        return;
      }
      if (m.type == Protocol.PAIR_REFUSED && !mHelloReceived)
      {
        WatchTurnNotifier.onBleDisconnected(this);
        synchronized (mInFlightIds)
        {
          mInFlightIds.clear();
        }
        if (mState.pairingPin().isEmpty())
        {
          Log.w(TAG, "RYDNEX doesn't know this phone");
          mClient.close();
          mState.setForgotten(mState.address());
          refused();
          return;
        }
        int left = Messages.parsePairRefused(m);
        Log.w(TAG, "RYDNEX refused the pairing PIN, " + left + " tries left");
        mState.onPairRefused(left);
        stop(this);
        return;
      }
      if (!mHelloReceived || mState.status() != LinkState.Status.CONNECTED)
        return;
      if (m.type == Protocol.FORGOTTEN)
      {
        Log.w(TAG, "RYDNEX forgot this phone");
        WatchTurnNotifier.onBleDisconnected(this);
        synchronized (mInFlightIds)
        {
          mInFlightIds.clear();
        }
        mClient.close();
        mState.setForgotten(mState.address());
        refused();
        return;
      }
      mState.markSeen();
      switch (m.type)
      {
      case Protocol.PONG: mHandler.removeCallbacks(mPongTimeout); break;
      case Protocol.PING: mClient.send(Messages.pong(Messages.parseTime(m))); break;
      case Protocol.BATTERY:
        Messages.Battery b = Messages.parseBattery(m);
        mState.onHeadBattery(b.level, b.charging);
        updateNotification();
        break;
      case Protocol.FIND:
        if (!Messages.parseRing(m))
          FindPhone.stop(false);
        else if (Features.isOn(this, Features.FIND))
          FindPhone.start(this);
        else
          forward(Messages.findState(false));
        break;
      case Protocol.NOTIF_CLEAR: NotifListener.clear(Messages.parseNotifClear(m)); break;
      case Protocol.PLACE_ACK:
      {
        Messages.Ack ack = Messages.parsePlaceAckFull(m);
        synchronized (mInFlightIds)
        {
          mInFlightIds.remove(ack.id);
        }
        PlaceQueue q = new PlaceQueue(this);
        if (ack.ok)
          q.markSent(ack.id);
        else
          q.cancel(ack.id);
        mState.onPlaceAck(ack);
        break;
      }
      case Protocol.TRIP_ACK:
      {
        Messages.Ack ack = Messages.parseTripAckFull(m);
        synchronized (mInFlightIds)
        {
          mInFlightIds.remove(ack.id);
        }
        TripQueue q = new TripQueue(this);
        if (ack.ok)
          q.markSent(ack.id);
        else
          q.cancel(ack.id);
        mState.onTripAck(ack);
        if (!ack.ok)
          mHandler.post(() -> android.widget.Toast.makeText(
              this, I18n.t("RYDNEX couldn't import this GPX route."), android.widget.Toast.LENGTH_LONG).show());
        break;
      }
      case Protocol.BIKE_POS:
      {
        Rides.BikePos bp = Rides.parseBikePos(m);
        WeatherUpdater.onPeerCoord(this, bp.lat, bp.lon);
        if (Features.isOn(this, Features.BIKE))
        {
          BikeStore.get(this).onPos(bp);
          mState.notifyChanged();
        }
        break;
      }
      case Protocol.WEATHER_REQ:
      {
        Messages.WeatherReq wr = Messages.parseWeatherReq(m);
        WeatherUpdater.onPeerCoord(this, wr.lat, wr.lon);
        if (Features.isOn(this, Features.WEATHER) && WeatherUpdater.isStoredFresh(this))
        {
          Message cached = WeatherUpdater.stored(this);
          if (cached != null)
            mClient.send(cached);
        }
        break;
      }
      case Protocol.NAV_TURN:
        WatchTurnNotifier.onBleTurn(this, Messages.parseNavTurn(m));
        break;
      case Protocol.TRIPS_LIST: RidesRepo.get(this).onList(m); break;
      case Protocol.TRIP_PART: RidesRepo.get(this).onPart(Rides.parseTripPart(m)); break;
      case Protocol.TRIP_ERR: RidesRepo.get(this).onErr(Rides.parseTripErr(m)); break;
      case Protocol.ICON_REQ:
        String hash = Messages.parseIconRequest(m);
        byte[] png = AppIcons.get(this).png(hash);
        if (png != null)
          mClient.send(Messages.icon(hash, png));
        break;
      case Protocol.TRAFFIC_REQ:
      {
        if (!Protocol.supportsOnlineData(mPeerMinor))
        {
          Log.w(TAG, "Ignoring TRAFFIC_REQ: peer minor " + mPeerMinor + " lacks online data");
          break;
        }
        Messages.TrafficReq req = Messages.parseTrafficReq(m);
        WeatherUpdater.onPeerCoord(this, req.lat, req.lon);
        long now = SystemClock.elapsedRealtime();
        if (now - mLastTrafficMs < MIN_TRAFFIC_INTERVAL_MS)
        {
          forward(Messages.trafficRes(req.id, OnlineData.FetchStatus.BLOCKED.name().toLowerCase(Locale.ROOT), null));
          break;
        }
        mLastTrafficMs = now;
        fetchTrafficAsync(req);
        break;
      }
      case Protocol.INCIDENTS_REQ:
      {
        if (!Protocol.supportsIncidents(mPeerMinor))
        {
          Log.w(TAG, "Ignoring INCIDENTS_REQ: peer minor " + mPeerMinor + " lacks incidents");
          break;
        }
        Messages.IncidentsReq req = Messages.parseIncidentsReq(m);
        long now = SystemClock.elapsedRealtime();
        if (now - mLastIncidentsMs < MIN_INCIDENTS_INTERVAL_MS)
        {
          forward(Messages.incidentsRes(req.id, OnlineData.FetchStatus.BLOCKED.name().toLowerCase(Locale.ROOT), null));
          break;
        }
        mLastIncidentsMs = now;
        fetchIncidentsAsync(req);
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

  private void fetchTrafficAsync(Messages.TrafficReq req)
  {
    Context appContext = getApplicationContext();
    mOnlineExecutor.execute(() -> {
      if (sLinked != this)
        return;
      // One zoom-12 tile around the point covers the whole corridor ahead; the head unit
      // filters it to the route. (Zoom in the request is ignored: tiles are fixed zoom.)
      OnlineData.FetchResult res = OnlineData.fetchFlowTiles(appContext, req.lat, req.lon);
      String payload = compressIfSmaller(res.body);
      Message reply = Messages.trafficRes(req.id, res.status.name().toLowerCase(Locale.ROOT), payload);
      mHandler.post(() -> {
        if (sLinked == this)
          forwardReply(reply);
      });
    });
  }

  private void fetchIncidentsAsync(Messages.IncidentsReq req)
  {
    Context appContext = getApplicationContext();
    mOnlineExecutor.execute(() -> {
      if (sLinked != this)
        return;
      OnlineData.FetchResult res =
          OnlineData.fetchIncidents(appContext, req.minLon, req.minLat, req.maxLon, req.maxLat, req.language);
      String payload = compressIfSmaller(res.body);
      Message reply = Messages.incidentsRes(req.id, res.status.name().toLowerCase(Locale.ROOT), payload);
      mHandler.post(() -> {
        if (sLinked == this)
          forwardReply(reply);
      });
    });
  }

  // An oversized reply makes the framer throw; dropping it (the head unit then
  // just times out this one request) beats crashing the phone app.
  private static void forwardReply(Message reply)
  {
    if (reply.payload.length > Protocol.MAX_MESSAGE)
    {
      Log.w(TAG, "Dropping oversized reply: " + reply.payload.length + " bytes");
      return;
    }
    try
    {
      forward(reply);
    }
    catch (RuntimeException e)
    {
      Log.w(TAG, "Failed to forward reply: " + e.getMessage());
    }
  }

  @Nullable
  private static String compressIfSmaller(@Nullable String raw)
  {
    if (raw == null || raw.isEmpty() || raw.startsWith(GZIP_PREFIX))
      return raw;
    try
    {
      String compressed = gzipToBase64(raw);
      if (compressed.length() < raw.length())
      {
        return compressed;
      }
    }
    catch (IOException e)
    {
      Log.w(TAG, "Failed to gzip payload", e);
    }
    return raw;
  }

  @NonNull
  private static String gzipToBase64(@NonNull String json) throws IOException
  {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    try (GZIPOutputStream gzip = new GZIPOutputStream(out))
    {
      gzip.write(json.getBytes(StandardCharsets.UTF_8));
    }
    return GZIP_PREFIX + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
  }

  private void onHello(Messages.Hello hello)
  {
    mHelloReceived = true;
    mPeerMinor = hello.minor;
    mAuthFailures = 0;
    mDownSince = 0;
    mBackoffMs = BACKOFF_MIN_MS;
    mState.markSeen();
    if (!mState.pairingPin().isEmpty())
      mState.setPairingPin("");
    mState.onHello(hello.name, hello.app, hello.version, hello.minor);
    Log.i(TAG, "Hello from head unit, protocol " + hello.version + ", RYDNEX " + hello.app);
    if (!Protocol.isCompatible(hello.version))
    {
      sLinked = null;
      WatchTurnNotifier.onBleDisconnected(this);
      synchronized (mInFlightIds)
      {
        mInFlightIds.clear();
      }
      mState.setStatus(LinkState.Status.UPDATE_NEEDED);
      updateNotification();
      return;
    }
    mState.setStatus(LinkState.Status.CONNECTED);
    sLinked = this;
    for (Messages.Place p : new PlaceQueue(this).pending())
    {
      boolean send;
      synchronized (mInFlightIds)
      {
        send = mInFlightIds.add(p.id);
      }
      if (send)
        mClient.send(Messages.place(p));
    }
    if (Protocol.supportsTrips(hello.minor))
      for (TripQueue.Entry te : new TripQueue(this).pendingEntries(mState.address()))
      {
        boolean send;
        synchronized (mInFlightIds)
        {
          send = mInFlightIds.add(te.id);
        }
        if (send)
          mClient.send(Message.json(Protocol.TRIP, te.message));
      }
    Message weather = Features.isOn(this, Features.WEATHER) ? WeatherUpdater.stored(this) : null;
    if (weather != null)
      mClient.send(weather);
    mHandler.removeCallbacks(mWeatherTick);
    mWeatherTick.run();
    mSentBatteryLevel = -1;
    mSentSignal = -1;
    mSentNet = "";
    sendBatteryIfChanged();
    NotifListener.syncActive();
    mHandler.removeCallbacks(mPing);
    mHandler.postDelayed(mPing, PING_INTERVAL_MS);
    updateNotification();
  }

  @Override
  public void onDisconnected(int status, boolean authError)
  {
    WatchTurnNotifier.onBleDisconnected(this);
    synchronized (mInFlightIds)
    {
      mInFlightIds.clear();
    }
    RidesRepo.get(this).onLinkLost();
    sLinked = null;
    mPeerMinor = 0;
    mHandler.removeCallbacks(mPing);
    mHandler.removeCallbacks(mPongTimeout);
    boolean wasLinked = mHelloReceived;
    mHelloReceived = false;
    if (mState.status() == LinkState.Status.CONNECTED)
      mState.markSeen();
    long now = SystemClock.elapsedRealtime();
    if (mDownSince == 0)
      mDownSince = now;
    if (authError && ++mAuthFailures >= 2)
    {
      Log.w(TAG, "Head unit keeps refusing us");
      refused();
      return;
    }
    if (!wasLinked && !authError)
      ++mTurn;
    if (now - mDownSince > GIVE_UP_MS)
    {
      mState.setStatus(LinkState.Status.WAITING);
      goIdle();
      return;
    }
    mState.setStatus(LinkState.Status.CONNECTING);
    long delay = authError ? AUTH_RETRY_MS : mBackoffMs;
    mBackoffMs = Math.min(BACKOFF_MAX_MS, mBackoffMs * 2);
    Log.i(TAG, "Reconnecting in " + delay / 1000 + " s (status " + status + ")");
    scheduleAlarm(this, delay);
    updateNotification();
  }

  private void goIdle()
  {
    sLinked = null;
    mPeerMinor = 0;
    mClient.close();
    mDownSince = 0;
    mBackoffMs = BACKOFF_MIN_MS;
    if (mState.isPaired() && mState.status() != LinkState.Status.REPAIR_NEEDED)
      scheduleAlarm(this, IDLE_PROBE_MS);
    stopSelf();
  }

  private void sendBatteryIfChanged()
  {
    if (!mHelloReceived || mState.status() != LinkState.Status.CONNECTED || mBatteryLevel < 0)
      return;
    if (mBatteryLevel == mSentBatteryLevel && mBatteryCharging == mSentBatteryCharging && mSignal == mSentSignal
        && mNet.equals(mSentNet))
      return;
    if (mClient.send(Messages.battery(mBatteryLevel, mBatteryCharging, mSignal, mNet)))
    {
      mSentBatteryLevel = mBatteryLevel;
      mSentBatteryCharging = mBatteryCharging;
      mSentSignal = mSignal;
      mSentNet = mNet;
    }
  }

  private String deviceName()
  {
    String name = Settings.Global.getString(getContentResolver(), Settings.Global.DEVICE_NAME);
    return name == null || name.isEmpty() ? Build.MODEL : name;
  }

  private static PendingIntent alarmIntent(Context context)
  {
    Intent intent = new Intent(context, LinkReceiver.class).setAction(ACTION_RECONNECT);
    return PendingIntent.getBroadcast(context, 0, intent,
                                      PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
  }

  private static void scheduleAlarm(Context context, long delayMs)
  {
    AlarmManager am = context.getSystemService(AlarmManager.class);
    am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + delayMs,
                            alarmIntent(context));
  }

  private static void cancelAlarm(Context context)
  {
    context.getSystemService(AlarmManager.class).cancel(alarmIntent(context));
  }

  private Notification buildNotification()
  {
    String text;
    switch (mState.status())
    {
    case CONNECTED:
      int battery = mState.headBattery();
      text = I18n.t("Connected to ") + mState.headName() + (battery >= 0 ? " · " + battery + "%" : "");
      break;
    case UPDATE_NEEDED: text = I18n.t("Update RYDNEX LINK or RYDNEX"); break;
    default: text = I18n.t("Looking for ") + mState.headName();
    }
    PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                                                   PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    Notification.Builder nb = new Notification.Builder(this, Features.isOn(this, Features.STATUS) ? CHANNEL : CHANNEL_QUIET)
        .setSmallIcon(R.drawable.ic_link)
        .setContentTitle("RYDNEX LINK")
        .setContentText(text)
        .setContentIntent(open)
        .setOngoing(true);
    if (Build.VERSION.SDK_INT >= 31)
      nb.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
    return nb.build();
  }

  private void updateNotification()
  {
    getSystemService(NotificationManager.class).notify(NOTIFICATION_ID, buildNotification());
  }

  @RequiresApi(30)
  private static final class Api30Exit
  {
    static void logLastExit(Context ctx)
    {
      ActivityManager am = ctx.getSystemService(ActivityManager.class);
      if (am == null)
        return;
      List<ApplicationExitInfo> exits = am.getHistoricalProcessExitReasons(null, 0, 1);
      if (!exits.isEmpty())
      {
        ApplicationExitInfo e = exits.get(0);
        Log.i(TAG, String.format(Locale.ROOT, "Last exit: reason %d, importance %d, %s", e.getReason(),
                                 e.getImportance(), e.getDescription()));
      }
    }
  }

  @RequiresApi(31)
  private static final class Api31Telephony
  {
    interface Sink
    {
      void accept(int signal, @Nullable String net);
    }

    static Object register(Context ctx, TelephonyManager tm, Runnable onUpdate, Sink sink)
    {
      TelephonyCallback cb = new PhoneCallback(onUpdate, sink);
      tm.registerTelephonyCallback(ctx.getMainExecutor(), cb);
      return cb;
    }

    static void unregister(TelephonyManager tm, Object reg)
    {
      if (reg instanceof TelephonyCallback)
        tm.unregisterTelephonyCallback((TelephonyCallback) reg);
    }

    private static final class PhoneCallback extends TelephonyCallback
        implements TelephonyCallback.SignalStrengthsListener, TelephonyCallback.DisplayInfoListener
    {
      private final Runnable mOnUpdate;
      private final Sink mSink;

      PhoneCallback(Runnable onUpdate, Sink sink)
      {
        mOnUpdate = onUpdate;
        mSink = sink;
      }

      @Override
      public void onSignalStrengthsChanged(@NonNull SignalStrength strength)
      {
        mSink.accept(strength.getLevel(), null);
        mOnUpdate.run();
      }

      @Override
      public void onDisplayInfoChanged(@NonNull TelephonyDisplayInfo info)
      {
        mSink.accept(-1, netLabel(info));
        mOnUpdate.run();
      }
    }

    @NonNull
    static String netLabel(@NonNull TelephonyDisplayInfo info)
    {
      switch (info.getOverrideNetworkType())
      {
      case TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_NSA:
      case TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_ADVANCED: return "5G";
      case TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_LTE_CA:
      case TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_LTE_ADVANCED_PRO: return "4G+";
      default: break;
      }
      switch (info.getNetworkType())
      {
      case TelephonyManager.NETWORK_TYPE_NR: return "5G";
      case TelephonyManager.NETWORK_TYPE_LTE:
      case TelephonyManager.NETWORK_TYPE_IWLAN: return "4G";
      case TelephonyManager.NETWORK_TYPE_UMTS:
      case TelephonyManager.NETWORK_TYPE_HSDPA:
      case TelephonyManager.NETWORK_TYPE_HSUPA:
      case TelephonyManager.NETWORK_TYPE_HSPA:
      case TelephonyManager.NETWORK_TYPE_HSPAP:
      case TelephonyManager.NETWORK_TYPE_TD_SCDMA: return "3G";
      case TelephonyManager.NETWORK_TYPE_EDGE:
      case TelephonyManager.NETWORK_TYPE_GPRS:
      case TelephonyManager.NETWORK_TYPE_GSM: return "2G";
      default: return "";
      }
    }
  }
}
