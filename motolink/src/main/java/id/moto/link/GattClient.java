package id.moto.link;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.BluetoothStatusCodes;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import id.moto.link.protocol.Framer;
import id.moto.link.protocol.Message;
import id.moto.link.protocol.Protocol;
import id.moto.link.protocol.Reassembler;
import java.util.ArrayDeque;
import java.util.Arrays;

/// GATT client for one head unit connection. Everything runs on the main thread: GATT callbacks are delivered
/// there, and one operation is in flight at a time with its own timeout. Any failure tears the connection down
/// (disconnect + close) and reports it once; reconnecting is the caller's job.
@SuppressLint("MissingPermission")
final class GattClient
{
  interface Callback
  {
    /// MTU negotiated and notifications enabled; {@link #send} works from now on.
    void onReady();

    void onMessage(Message message);

    /// @param authError the head unit refused us for lack of a valid bond or authorization.
    void onDisconnected(int status, boolean authError);
  }

  private static final String TAG = "MotoLinkGatt";
  private static final long CONNECT_TIMEOUT_MS = 10_000L;
  private static final long OP_TIMEOUT_MS = 10_000L;
  // STATE_CONNECTED arrives before encryption and the Service Changed indication have settled.
  private static final long DISCOVERY_DELAY_MS = 300L;
  private static final long DISCOVERY_DELAY_BONDED_MS = 1000L;
  /// Our own status for timeouts, same value Android uses for GATT_CONNECTION_TIMEOUT.
  static final int STATUS_TIMEOUT = 0x93;
  static final int STATUS_NO_SERVICE = 0x101;

  private abstract static class Op
  {
    final String name;

    Op(String name)
    {
      this.name = name;
    }

    /// @return true if the op is waiting for a callback, false if it already finished.
    abstract boolean start(BluetoothGatt gatt) throws OpException;
  }

  private static final class OpException extends Exception
  {
    OpException(String message)
    {
      super(message);
    }
  }

  private final Context mContext;
  private final Callback mCallback;
  private final Handler mHandler = new Handler(Looper.getMainLooper());
  private BluetoothGatt mGatt;
  private BluetoothGattCharacteristic mToHead;
  private BluetoothGattCharacteristic mToPhone;
  private int mMtu = Protocol.DEFAULT_MTU;
  private boolean mReady;
  private final ArrayDeque<Op> mOps = new ArrayDeque<>();
  private Op mCurrent;
  private Framer mFramer = new Framer();
  private final Reassembler mReassembler = new Reassembler();

  private final Runnable mConnectTimeout = () -> fail(STATUS_TIMEOUT, "connect timeout");
  private final Runnable mOpTimeout = () -> fail(STATUS_TIMEOUT, "op timeout: " + (mCurrent == null ? "?" : mCurrent.name));
  private final Runnable mDiscover = this::discover;

  GattClient(Context context, Callback callback)
  {
    mContext = context.getApplicationContext();
    mCallback = callback;
  }

  boolean isActive()
  {
    return mGatt != null;
  }

  boolean isReady()
  {
    return mReady;
  }

  void connect(BluetoothDevice device)
  {
    close();
    Log.i(TAG, "Connecting");
    // autoConnect=true is unreliable on many stacks; we time out ourselves and the service reconnects.
    mGatt = device.connectGatt(mContext, false, mGattCallback, BluetoothDevice.TRANSPORT_LE,
                               BluetoothDevice.PHY_LE_1M_MASK, mHandler);
    if (mGatt == null)
    {
      mHandler.post(() -> mCallback.onDisconnected(BluetoothGatt.GATT_FAILURE, false));
      return;
    }
    mHandler.postDelayed(mConnectTimeout, CONNECT_TIMEOUT_MS);
  }

  /// Tears the connection down without reporting it.
  void close()
  {
    BluetoothGatt gatt = mGatt;
    mGatt = null;
    reset();
    if (gatt == null)
      return;
    try
    {
      gatt.disconnect();
      gatt.close();
    }
    catch (RuntimeException e)
    {
      Log.w(TAG, "close failed", e);
    }
  }

  /// Queues a message. Dropped if the link isn't ready.
  boolean send(Message m)
  {
    if (!mReady)
    {
      Log.w(TAG, "Not ready, dropping " + m);
      return false;
    }
    for (byte[] packet : mFramer.encode(m, Protocol.packetSize(mMtu)))
      enqueue(new Op("write") {
        @Override
        @SuppressWarnings("deprecation")
        boolean start(BluetoothGatt gatt) throws OpException
        {
          int result;
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            result = gatt.writeCharacteristic(mToHead, packet, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);
          else
          {
            mToHead.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);
            mToHead.setValue(packet);
            result = gatt.writeCharacteristic(mToHead) ? BluetoothStatusCodes.SUCCESS : -1;
          }
          if (result != BluetoothStatusCodes.SUCCESS)
            throw new OpException("writeCharacteristic " + result);
          return true;
        }
      });
    return true;
  }

  private void reset()
  {
    mHandler.removeCallbacks(mConnectTimeout);
    mHandler.removeCallbacks(mOpTimeout);
    mHandler.removeCallbacks(mDiscover);
    mOps.clear();
    mCurrent = null;
    mReady = false;
    mToHead = null;
    mToPhone = null;
    mMtu = Protocol.DEFAULT_MTU;
    mFramer = new Framer();
    mReassembler.reset();
  }

  private void fail(int status, String reason)
  {
    if (mGatt == null)
      return;
    boolean auth = isAuthError(status);
    Log.w(TAG, "Link down: " + reason + " (status " + status + (auth ? ", auth" : "") + ")");
    close();
    mCallback.onDisconnected(status, auth);
  }

  private static boolean isAuthError(int status)
  {
    return status == BluetoothGatt.GATT_INSUFFICIENT_AUTHENTICATION
        || status == BluetoothGatt.GATT_INSUFFICIENT_AUTHORIZATION
        || status == BluetoothGatt.GATT_INSUFFICIENT_ENCRYPTION;
  }

  // ---- Setup after connect ----

  private void discover()
  {
    BluetoothGatt gatt = mGatt;
    if (gatt == null)
      return;
    // A bonded device keeps its GATT cache, so the table may already be there.
    if (gatt.getService(Protocol.SERVICE) != null)
    {
      onServices(gatt);
      return;
    }
    if (!gatt.discoverServices())
    {
      fail(BluetoothGatt.GATT_FAILURE, "discoverServices refused");
      return;
    }
    mHandler.postDelayed(mOpTimeout, OP_TIMEOUT_MS);
  }

  private void onServices(BluetoothGatt gatt)
  {
    mHandler.removeCallbacks(mOpTimeout);
    BluetoothGattService service = gatt.getService(Protocol.SERVICE);
    mToHead = service == null ? null : service.getCharacteristic(Protocol.TO_HEAD);
    mToPhone = service == null ? null : service.getCharacteristic(Protocol.TO_PHONE);
    BluetoothGattDescriptor cccd = mToPhone == null ? null : mToPhone.getDescriptor(Protocol.CCCD);
    if (mToHead == null || cccd == null)
    {
      fail(STATUS_NO_SERVICE, "RYDNEX LINK service missing");
      return;
    }
    enqueue(new Op("mtu") {
      @Override
      boolean start(BluetoothGatt g) throws OpException
      {
        if (!g.requestMtu(Protocol.REQUEST_MTU))
          throw new OpException("requestMtu refused");
        return true;
      }
    });
    enqueue(new Op("subscribe") {
      @Override
      @SuppressWarnings("deprecation")
      boolean start(BluetoothGatt g) throws OpException
      {
        if (!g.setCharacteristicNotification(mToPhone, true))
          throw new OpException("setCharacteristicNotification refused");
        byte[] value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE;
        int result;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
          result = g.writeDescriptor(cccd, value);
        else
        {
          cccd.setValue(value);
          result = g.writeDescriptor(cccd) ? BluetoothStatusCodes.SUCCESS : -1;
        }
        if (result != BluetoothStatusCodes.SUCCESS)
          throw new OpException("writeDescriptor " + result);
        return true;
      }
    });
    enqueue(new Op("ready") {
      @Override
      boolean start(BluetoothGatt g)
      {
        mReady = true;
        Log.i(TAG, "Ready, MTU " + mMtu);
        mCallback.onReady();
        return false;
      }
    });
  }

  // ---- Operation queue ----

  private void enqueue(Op op)
  {
    mOps.add(op);
    if (mCurrent == null)
      next();
  }

  private void next()
  {
    while (mCurrent == null && mGatt != null)
    {
      Op op = mOps.poll();
      if (op == null)
        return;
      mCurrent = op;
      boolean waiting;
      try
      {
        waiting = op.start(mGatt);
      }
      catch (OpException | RuntimeException e)
      {
        fail(BluetoothGatt.GATT_FAILURE, op.name + ": " + e.getMessage());
        return;
      }
      if (waiting)
        mHandler.postDelayed(mOpTimeout, OP_TIMEOUT_MS);
      else
        mCurrent = null;
    }
  }

  private void complete(String name, int status)
  {
    Op op = mCurrent;
    if (op == null || !op.name.equals(name))
    {
      Log.w(TAG, "Unexpected " + name + " callback");
      return;
    }
    mHandler.removeCallbacks(mOpTimeout);
    mCurrent = null;
    // A failed MTU request leaves us at 23 bytes, which still works.
    if (status != BluetoothGatt.GATT_SUCCESS && !name.equals("mtu"))
    {
      fail(status, name + " failed");
      return;
    }
    next();
  }

  // ---- Callbacks (main thread) ----

  private final BluetoothGattCallback mGattCallback = new BluetoothGattCallback() {
    @Override
    public void onConnectionStateChange(BluetoothGatt gatt, int status, int newState)
    {
      if (gatt != mGatt)
        return;
      if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS)
      {
        mHandler.removeCallbacks(mConnectTimeout);
        boolean bonded = gatt.getDevice().getBondState() == BluetoothDevice.BOND_BONDED;
        Log.i(TAG, "Connected" + (bonded ? " (bonded)" : ""));
        mHandler.postDelayed(mDiscover, bonded ? DISCOVERY_DELAY_BONDED_MS : DISCOVERY_DELAY_MS);
      }
      else if (newState == BluetoothProfile.STATE_DISCONNECTED || status != BluetoothGatt.GATT_SUCCESS)
        fail(status, "disconnected");
    }

    @Override
    public void onServicesDiscovered(BluetoothGatt gatt, int status)
    {
      if (gatt != mGatt)
        return;
      if (status != BluetoothGatt.GATT_SUCCESS)
        fail(status, "discovery failed");
      else
        onServices(gatt);
    }

    @Override
    public void onServiceChanged(BluetoothGatt gatt)
    {
      if (gatt != mGatt)
        return;
      // The head unit's table changed (Moto Nav update); start over with a fresh discovery.
      fail(BluetoothGatt.GATT_SUCCESS, "service changed");
    }

    @Override
    public void onMtuChanged(BluetoothGatt gatt, int mtu, int status)
    {
      if (gatt != mGatt)
        return;
      if (status == BluetoothGatt.GATT_SUCCESS)
        mMtu = mtu;
      complete("mtu", status);
    }

    @Override
    public void onDescriptorWrite(BluetoothGatt gatt, BluetoothGattDescriptor descriptor, int status)
    {
      if (gatt == mGatt)
        complete("subscribe", status);
    }

    @Override
    public void onCharacteristicWrite(BluetoothGatt gatt, BluetoothGattCharacteristic c, int status)
    {
      if (gatt == mGatt)
        complete("write", status);
    }

    @Override
    public void onCharacteristicChanged(BluetoothGatt gatt, BluetoothGattCharacteristic c, byte[] value)
    {
      onPacket(gatt, c, value);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onCharacteristicChanged(BluetoothGatt gatt, BluetoothGattCharacteristic c)
    {
      // Android 13+ calls the value-passing variant above instead.
      if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU)
        onPacket(gatt, c, c.getValue());
    }
  };

  private void onPacket(BluetoothGatt gatt, BluetoothGattCharacteristic c, byte[] value)
  {
    if (gatt != mGatt || value == null || !Protocol.TO_PHONE.equals(c.getUuid()))
      return;
    Message m = mReassembler.feed(Arrays.copyOf(value, value.length));
    if (m != null)
      mCallback.onMessage(m);
  }
}
