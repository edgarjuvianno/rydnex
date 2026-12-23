package id.moto.nav.engine.packs;

import android.util.Log;
import androidx.annotation.NonNull;
import java.io.File;
import java.io.IOException;

/// Streaming Zstandard decompression done entirely in native code (libvalhalla_jni.so, zstd 1.5.6 decoder):
/// fixed 64 KB in/out buffers, no byte[] in the Java heap, so multi-hundred-MB packs cannot OOM the app.
public final class ZstdDecompressor
{
  private static final String TAG = "ZstdDecompressor";
  private static boolean sLoaded;

  static
  {
    try
    {
      System.loadLibrary("valhalla_jni");
      sLoaded = true;
    }
    catch (UnsatisfiedLinkError e)
    {
      Log.w(TAG, "libvalhalla_jni.so not available", e);
    }
  }

  private ZstdDecompressor() {}

  /// @return number of decompressed bytes written to {@code dstOut}
  public static long decompressFile(@NonNull File srcZst, @NonNull File dstOut) throws IOException
  {
    if (!sLoaded)
      throw new IOException("native zstd unavailable");
    long n = nativeDecompress(srcZst.getAbsolutePath(), dstOut.getAbsolutePath());
    if (n < 0)
    {
      //noinspection ResultOfMethodCallIgnored
      dstOut.delete();
      throw new IOException("zstd decompress failed (" + n + ") for " + srcZst.getName());
    }
    return n;
  }

  private static native long nativeDecompress(String srcPath, String dstPath);
}
