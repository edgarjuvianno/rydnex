package id.moto.nav.moto;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothHidDevice;
import android.bluetooth.BluetoothHidDeviceAppSdpSettings;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import java.util.Locale;
import java.util.function.Supplier;

/// Shows the head unit to the paired phone as a media-key remote (HID). Samsung One UI only treats a Bluetooth
/// device as connected, for example to start Driving mode, while a classic profile is up. The head unit never sends
/// any key: the connection exists only so the phone sees the head unit as connected.
@SuppressLint("MissingPermission")
final class MotoHidLink
{
  private static final String TAG = "MotoHidLink";
  private static final long RECONNECT_MS = 20_000;
  // Consumer control page: play/pause, next, previous, volume up/down.
  private static final byte[] DESCRIPTOR = {
      0x05, 0x0C, 0x09, 0x01, (byte) 0xA1, 0x01, (byte) 0x85, 0x01, 0x15, 0x00, 0x25, 0x01, 0x75, 0x01, (byte) 0x95,
      0x05, 0x09, (byte) 0xCD, 0x09, (byte) 0xB5, 0x09, (byte) 0xB6, 0x09, (byte) 0xE9, 0x09, (byte) 0xEA,
      (byte) 0x81, 0x02, (byte) 0x95, 0x03, (byte) 0x81, 0x03, (byte) 0xC0};

  private final Context mContext;
  private final Supplier<String> mPairedAddress;
  private final Handler mHandler = new Handler(Looper.getMainLooper());
  @Nullable
  private Object mApi28;
  private boolean mStarted;

  private final Runnable mConnect = new Runnable() {
    @Override
    public void run()
    {
      if (Build.VERSION.SDK_INT >= 28 && mApi28 != null)
        ((Api28Impl) mApi28).connectPairedPhone();
      mHandler.postDelayed(this, RECONNECT_MS);
    }
  };

  MotoHidLink(@NonNull Context context, @NonNull Supplier<String> pairedAddress)
  {
    mContext = context.getApplicationContext();
    mPairedAddress = pairedAddress;
  }

  void start()
  {
    if (mStarted || Build.VERSION.SDK_INT < 28)
      return;
    BluetoothAdapter adapter = mContext.getSystemService(BluetoothManager.class).getAdapter();
    if (adapter == null)
      return;
    mStarted = true;
    Api28Impl impl = new Api28Impl(mContext, mPairedAddress, () -> mStarted);
    mApi28 = impl;
    impl.start(adapter);
    mHandler.postDelayed(mConnect, RECONNECT_MS);
  }

  void stop()
  {
    if (!mStarted)
      return;
    mStarted = false;
    mHandler.removeCallbacks(mConnect);
    if (Build.VERSION.SDK_INT >= 28 && mApi28 != null)
      ((Api28Impl) mApi28).stop();
    mApi28 = null;
  }

  @RequiresApi(28)
  private static final class Api28Impl
  {
    private final Context mContext;
    private final Supplier<String> mPairedAddress;
    private final Supplier<Boolean> mIsStarted;
    @Nullable
    private BluetoothHidDevice mHid;
    private boolean mRegistered;

    private final BluetoothHidDevice.Callback mCallback = new BluetoothHidDevice.Callback() {
      @Override
      public void onAppStatusChanged(BluetoothDevice pluggedDevice, boolean registered)
      {
        mRegistered = registered;
        if (registered)
          connectPairedPhone();
      }
    };

    private final BluetoothProfile.ServiceListener mListener = new BluetoothProfile.ServiceListener() {
      @Override
      public void onServiceConnected(int profile, BluetoothProfile proxy)
      {
        if (!mIsStarted.get())
        {
          mContext.getSystemService(BluetoothManager.class).getAdapter().closeProfileProxy(profile, proxy);
          return;
        }
        mHid = (BluetoothHidDevice) proxy;
        BluetoothHidDeviceAppSdpSettings sdp = new BluetoothHidDeviceAppSdpSettings(
            "RYDNEX", "RYDNEX media keys", "RYDNEX", BluetoothHidDevice.SUBCLASS1_NONE, DESCRIPTOR);
        if (!mHid.registerApp(sdp, null, null, mContext.getMainExecutor(), mCallback))
          Log.w(TAG, "registerApp refused");
      }

      @Override
      public void onServiceDisconnected(int profile)
      {
        mHid = null;
        mRegistered = false;
      }
    };

    Api28Impl(@NonNull Context context, @NonNull Supplier<String> pairedAddress, @NonNull Supplier<Boolean> isStarted)
    {
      mContext = context;
      mPairedAddress = pairedAddress;
      mIsStarted = isStarted;
    }

    void start(@NonNull BluetoothAdapter adapter)
    {
      adapter.getProfileProxy(mContext, mListener, BluetoothProfile.HID_DEVICE);
    }

    void stop()
    {
      if (mHid != null)
      {
        mHid.unregisterApp();
        mContext.getSystemService(BluetoothManager.class).getAdapter()
            .closeProfileProxy(BluetoothProfile.HID_DEVICE, mHid);
      }
      mHid = null;
      mRegistered = false;
    }

    void connectPairedPhone()
    {
      String address = mPairedAddress.get();
      if (mHid == null || !mRegistered || address == null)
        return;
      for (BluetoothDevice device : mHid.getDevicesMatchingConnectionStates(new int[] {BluetoothProfile.STATE_CONNECTED,
                                                                                        BluetoothProfile.STATE_CONNECTING}))
      {
        if (device.getAddress().toUpperCase(Locale.ROOT).equals(address))
          return;
      }
      for (BluetoothDevice device : mContext.getSystemService(BluetoothManager.class).getAdapter().getBondedDevices())
      {
        if (device.getAddress().toUpperCase(Locale.ROOT).equals(address))
          mHid.connect(device);
      }
    }
  }
}
