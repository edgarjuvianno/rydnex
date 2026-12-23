package id.moto.nav.engine.routing;

import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/// JNI bridge to libvalhalla_jni.so (actor_t over a local .valhalla.tar).
/// Lazy background init; all native calls serialized (single native mutex in C++,
/// synchronized here as well). nativeClose() releases the mmap before a pack
/// file is swapped/deleted (closing late risks SIGBUS - blueprint edge case 1).
public final class ValhallaEngine
{
  private static final String TAG = "ValhallaEngine";

  private static boolean sLibLoaded;
  private static boolean sLibTried;
  private static boolean sInitialized;

  private ValhallaEngine() {}

  static
  {
    try
    {
      System.loadLibrary("valhalla_jni");
      sLibLoaded = true;
    }
    catch (UnsatisfiedLinkError e)
    {
      Log.w(TAG, "libvalhalla_jni.so not available in this build yet", e);
    }
    sLibTried = true;
  }

  public static boolean isLibraryLoaded()
  {
    return sLibLoaded;
  }

  public static synchronized boolean init(@NonNull String tileExtractTarPath, @NonNull String configJson)
  {
    if (!sLibLoaded)
      return false;
    if (sInitialized)
      return true;
    try
    {
      sInitialized = nativeInit(tileExtractTarPath, configJson);
      return sInitialized;
    }
    catch (Exception e)
    {
      Log.e(TAG, "nativeInit failed", e);
      return false;
    }
  }

  @Nullable
  public static synchronized String route(@NonNull String requestJson)
  {
    if (!sLibLoaded || !sInitialized)
      return null;
    return nativeRoute(requestJson);
  }

  @Nullable
  public static synchronized String traceRoute(@NonNull String requestJson)
  {
    if (!sLibLoaded || !sInitialized)
      return null;
    return nativeTraceRoute(requestJson);
  }

  public static synchronized void close()
  {
    if (sLibLoaded && sInitialized)
    {
      try { nativeClose(); } catch (Exception ignored) {}
    }
    sInitialized = false;
  }

  private static native boolean nativeInit(String tileExtractTarPath, String configJson);
  private static native String nativeRoute(String requestJson);
  private static native String nativeTraceRoute(String requestJson);
  private static native void nativeClose();
}
