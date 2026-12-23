package id.moto.nav.moto;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Log;
import android.util.LruCache;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import id.moto.link.protocol.Messages;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Arrays;

/// App icons sent by Moto Link, keyed by their hash. Kept on disk so each app's icon crosses Bluetooth once.
/// Main thread only; the icons are tiny PNGs.
final class MotoLinkIcons
{
  private static final String TAG = "MotoLink";
  private static final int MAX_FILES = 200;

  private final File mDir;
  private final LruCache<String, Bitmap> mMemory = new LruCache<>(64);

  MotoLinkIcons(@NonNull Context context)
  {
    mDir = new File(context.getFilesDir(), "motolink_icons");
  }

  /// Null when the icon isn't cached yet; the caller asks the phone for it.
  @Nullable
  Bitmap get(@NonNull String hash)
  {
    if (!Messages.isIconHash(hash))
      return null;
    Bitmap b = mMemory.get(hash);
    if (b != null)
      return b;
    File f = file(hash);
    if (!f.isFile())
      return null;
    b = BitmapFactory.decodeFile(f.getPath());
    if (b != null)
      mMemory.put(hash, b);
    return b;
  }

  boolean put(@NonNull String hash, @NonNull byte[] png)
  {
    Bitmap b = BitmapFactory.decodeByteArray(png, 0, png.length);
    if (b == null || !Messages.isIconHash(hash))
      return false;
    mMemory.put(hash, b);
    if (!mDir.isDirectory() && !mDir.mkdirs())
      return true;
    try (FileOutputStream out = new FileOutputStream(file(hash)))
    {
      out.write(png);
    }
    catch (IOException e)
    {
      Log.w(TAG, "Unable to store an icon", e);
    }
    trim();
    return true;
  }

  // App updates leave old icons behind; drop the least recently written ones.
  private void trim()
  {
    File[] files = mDir.listFiles();
    if (files == null || files.length <= MAX_FILES)
      return;
    Arrays.sort(files, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
    for (int i = 0; i < files.length - MAX_FILES; ++i)
      if (!files[i].delete())
        Log.w(TAG, "Unable to delete " + files[i].getName());
  }

  @NonNull
  private File file(@NonNull String hash)
  {
    return new File(mDir, hash + ".png");
  }
}
