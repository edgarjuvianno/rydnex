package id.moto.nav.engine.routing;

import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/// JNI bridge to libvalhalla_jni.so (actor_t over a local .valhalla.tar).
/// Lazy background init; all native calls serialized (single native mutex in C++,
/// synchronized here as well). {@link #PACK_LOCK} prevents pack swaps while native
/// routing/init holds mmap handles.
public final class ValhallaEngine
{
  private static final String TAG = "ValhallaEngine";

  public static final ReentrantReadWriteLock PACK_LOCK = new ReentrantReadWriteLock();

  private static boolean sLibLoaded;
  private static boolean sLibTried;
  private static boolean sInitialized;
  @Nullable private static String sConfigJson;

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

  public static boolean init(@NonNull String tileExtractTarPath, @NonNull String configJson)
  {
    if (!sLibLoaded || (PACK_LOCK.isWriteLocked() && !PACK_LOCK.isWriteLockedByCurrentThread()))
      return false;
    PACK_LOCK.readLock().lock();
    try
    {
      synchronized (ValhallaEngine.class)
      {
        if (sInitialized && configJson.equals(sConfigJson))
          return true;
        if (sInitialized)
        {
          try { nativeClose(); } catch (Exception ignored) {}
          sInitialized = false;
        }
        try
        {
          sInitialized = nativeInit(tileExtractTarPath, configJson);
          sConfigJson = sInitialized ? configJson : null;
          return sInitialized;
        }
        catch (Exception e)
        {
          Log.e(TAG, "nativeInit failed", e);
          sConfigJson = null;
          return false;
        }
      }
    }
    finally
    {
      PACK_LOCK.readLock().unlock();
    }
  }

  @Nullable
  public static String route(@NonNull String requestJson)
  {
    if (!sLibLoaded || (PACK_LOCK.isWriteLocked() && !PACK_LOCK.isWriteLockedByCurrentThread()))
      return null;
    PACK_LOCK.readLock().lock();
    try
    {
      synchronized (ValhallaEngine.class)
      {
        if (!sInitialized)
          return null;
        return nativeRoute(requestJson);
      }
    }
    finally
    {
      PACK_LOCK.readLock().unlock();
    }
  }

  @Nullable
  public static String traceRoute(@NonNull String requestJson)
  {
    if (!sLibLoaded || (PACK_LOCK.isWriteLocked() && !PACK_LOCK.isWriteLockedByCurrentThread()))
      return null;
    PACK_LOCK.readLock().lock();
    try
    {
      synchronized (ValhallaEngine.class)
      {
        if (!sInitialized)
          return null;
        return nativeTraceRoute(requestJson);
      }
    }
    finally
    {
      PACK_LOCK.readLock().unlock();
    }
  }

  public static synchronized void close()
  {
    if (sLibLoaded && sInitialized)
    {
      try { nativeClose(); } catch (Exception ignored) {}
    }
    sInitialized = false;
    sConfigJson = null;
  }

  private static native boolean nativeInit(String tileExtractTarPath, String configJson);
  private static native String nativeRoute(String requestJson);
  private static native String nativeTraceRoute(String requestJson);
  private static native void nativeClose();
}
