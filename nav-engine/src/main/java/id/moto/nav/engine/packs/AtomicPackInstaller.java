package id.moto.nav.engine.packs;

import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import id.moto.nav.engine.routing.ValhallaEngine;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/// Downloads one region (3 assets) with HTTP Range resume + SHA-256 verification, then installs it atomically:
/// guard against SIGBUS (defer while riding, close native handles first), streaming zstd decompression
/// straight to disk (never a byte[] of the payload), atomic rename / ref-counted valhalla_tiles install, and
/// temp-file hygiene. Every phase is cancellable.
public final class AtomicPackInstaller
{
  private static final String TAG = "AtomicPackInstaller";
  private static final int BUF = 64 * 1024;
  private static final long SPACE_MARGIN = 64L * 1024 * 1024;

  public interface Hooks
  {
    boolean isRiding();

    /// Close every native handle that maps pack files (ValhallaEngine + SqlitePoiSearch).
    void closeHandles();

    /// Reopen handles / refresh the map after files changed.
    void reloadHandles();
  }

  public interface Progress
  {
    /// @param phase "downloading" | "verifying" | "waiting" | "installing"
    void onProgress(@NonNull String phase, long doneBytes, long totalBytes);
  }

  public static final class CancelledException extends IOException
  {
    public CancelledException()
    {
      super("cancelled");
    }
  }

  private final File mMapsDir;
  private final File mDlDir;
  private final PackManifest mManifest;
  private final Hooks mHooks;

  public AtomicPackInstaller(@NonNull File mapsDir, @NonNull PackManifest manifest, @NonNull Hooks hooks)
  {
    mMapsDir = mapsDir;
    mDlDir = new File(mapsDir, ".dl");
    mManifest = manifest;
    mHooks = hooks;
  }

  public void install(@NonNull PackManifest.Region region, @NonNull Progress progress, @NonNull AtomicBoolean cancel)
      throws Exception
  {
    validateRegionId(region.id);
    if (!region.available())
      throw new IOException("region " + region.id + " is not published yet");
    //noinspection ResultOfMethodCallIgnored
    mDlDir.mkdirs();
    long need = region.totalDownloadBytes() + region.unpackedBytes() + SPACE_MARGIN;
    long free = mMapsDir.getUsableSpace();
    if (free < need)
      throw new IOException(String.format(Locale.US, "Not enough storage: need %d MB, free %d MB", need >> 20, free >> 20));

    final long total = region.totalDownloadBytes();
    long done = 0;
    for (PackManifest.Asset a : region.assets)
    {
      File verified = new File(mDlDir, a.name);
      if (!(verified.isFile() && verified.length() == a.size && sha256(verified, cancel).equals(a.sha256)))
      {
        download(a, done, total, progress, cancel);
        progress.onProgress("verifying", done + a.size, total);
        File part = new File(mDlDir, a.name + ".part");
        String got = sha256(part, cancel);
        if (!got.equals(a.sha256))
        {
          //noinspection ResultOfMethodCallIgnored
          part.delete();
          throw new IOException("SHA-256 mismatch for " + a.name + " (got " + got + ")");
        }
        Files.move(part.toPath(), verified.toPath(), StandardCopyOption.REPLACE_EXISTING);
      }
      done += a.size;
      progress.onProgress("downloading", done, total);
    }

    // Everything verified on disk. Never swap files under a riding user: wait until the ride ends.
    while (mHooks.isRiding())
    {
      progress.onProgress("waiting", total, total);
      checkCancel(cancel);
      Thread.sleep(2000);
    }
    checkCancel(cancel);
    progress.onProgress("installing", total, total);
    ValhallaEngine.PACK_LOCK.writeLock().lock();
    try
    {
      mHooks.closeHandles();
      try
      {
        for (PackManifest.Asset a : region.assets)
        {
          checkCancel(cancel);
          installAsset(region, a);
        }
      }
      finally
      {
        mHooks.reloadHandles();
      }
    }
    finally
    {
      ValhallaEngine.PACK_LOCK.writeLock().unlock();
      cleanupTemp();
    }
  }

  private void installAsset(PackManifest.Region region, PackManifest.Asset a) throws Exception
  {
    File src = new File(mDlDir, a.name);
    switch (a.kind)
    {
    case PackManifest.KIND_PMTILES:
      atomicReplace(src, safeDest(region.id + ".pmtiles"));
      break;
    case PackManifest.KIND_POI:
    {
      File tmp = new File(mDlDir, region.id + ".poi.db.tmp");
      ZstdDecompressor.decompressFile(src, tmp);
      atomicReplace(tmp, safeDest(region.id + ".poi.db"));
      //noinspection ResultOfMethodCallIgnored
      src.delete();
      break;
    }
    case PackManifest.KIND_VALHALLA:
    {
      File tar = new File(mDlDir, region.id + ".valhalla.tar");
      try
      {
        ZstdDecompressor.decompressFile(src, tar);
        int n = ValhallaPackInstaller.installTar(tar, region.id, mMapsDir);
        Log.i(TAG, "valhalla " + region.id + ": " + n + " tiles installed");
      }
      finally
      {
        //noinspection ResultOfMethodCallIgnored
        tar.delete();
      }
      //noinspection ResultOfMethodCallIgnored
      src.delete();
      break;
    }
    default:
      throw new IOException("unknown asset kind " + a.kind);
    }
  }

  /// Ref-counted delete of a region (guarded like an install).
  public void uninstall(@NonNull String regionId) throws Exception
  {
    uninstall(regionId, new AtomicBoolean(false));
  }

  public void uninstall(@NonNull String regionId, @NonNull AtomicBoolean cancel) throws Exception
  {
    validateRegionId(regionId);
    while (mHooks.isRiding())
    {
      checkCancel(cancel);
      Thread.sleep(2000);
    }
    checkCancel(cancel);
    ValhallaEngine.PACK_LOCK.writeLock().lock();
    try
    {
      mHooks.closeHandles();
      try
      {
        //noinspection ResultOfMethodCallIgnored
        safeDest(regionId + ".pmtiles").delete();
        //noinspection ResultOfMethodCallIgnored
        safeDest(regionId + ".poi.db").delete();
        ValhallaPackInstaller.uninstallRegion(regionId, mMapsDir);
      }
      finally
      {
        mHooks.reloadHandles();
      }
    }
    finally
    {
      ValhallaEngine.PACK_LOCK.writeLock().unlock();
    }
  }

  private static void validateRegionId(@NonNull String regionId) throws IOException
  {
    if (!regionId.matches("[a-z0-9-]+"))
      throw new IOException("invalid regionId: " + regionId);
  }

  @NonNull
  private File safeDest(@NonNull String filename) throws IOException
  {
    File dest = new File(mMapsDir, filename);
    String base = mMapsDir.getCanonicalPath() + File.separator;
    if (!dest.getCanonicalPath().startsWith(base))
      throw new IOException("path escapes mapsDir: " + filename);
    return dest;
  }

  /// Cache hygiene: partial/verified downloads older than {@code maxAgeMs} and every temp file.
  public void cleanupStale(long maxAgeMs)
  {
    File[] files = mDlDir.listFiles();
    if (files == null)
      return;
    long now = System.currentTimeMillis();
    for (File f : files)
      if (f.getName().endsWith(".tmp") || f.getName().endsWith(".tar") || now - f.lastModified() > maxAgeMs)
        //noinspection ResultOfMethodCallIgnored
        f.delete();
  }

  public void cleanupTemp()
  {
    File[] files = mDlDir.listFiles();
    if (files == null)
      return;
    for (File f : files)
      if (f.getName().endsWith(".tmp") || f.getName().endsWith(".tar"))
        //noinspection ResultOfMethodCallIgnored
        f.delete();
  }

  private static void atomicReplace(File from, File to) throws IOException
  {
    try
    {
      Files.move(from.toPath(), to.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }
    catch (Exception e)
    {
      Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }
  }

  private void download(PackManifest.Asset a, long doneBefore, long total, Progress progress, AtomicBoolean cancel)
      throws Exception
  {
    File part = new File(mDlDir, a.name + ".part");
    long have = part.isFile() ? part.length() : 0;
    if (have > a.size)
    {
      //noinspection ResultOfMethodCallIgnored
      part.delete();
      have = 0;
    }
    if (have == a.size)
      return;  // fully downloaded earlier; verified by the caller
    HttpURLConnection c = (HttpURLConnection) new URL(mManifest.urlFor(a)).openConnection();
    c.setConnectTimeout(15_000);
    c.setReadTimeout(20_000);
    c.setRequestProperty("User-Agent", "RYDNEX-Packs/1");
    if (have > 0)
      c.setRequestProperty("Range", "bytes=" + have + "-");
    try
    {
      int code = c.getResponseCode();
      if (code == 416)
      {
        //noinspection ResultOfMethodCallIgnored
        part.delete();
        throw new IOException("server rejected resume range for " + a.name + " - retry");
      }
      if (code != 200 && code != 206)
        throw new IOException("HTTP " + code + " for " + a.name);
      boolean resumed = code == 206 && have > 0;
      if (!resumed)
        have = 0;
      Log.i(TAG, (resumed ? "resuming " : "downloading ") + a.name + " from " + have + "/" + a.size);
      try (InputStream in = c.getInputStream(); RandomAccessFile out = new RandomAccessFile(part, "rw"))
      {
        out.setLength(have);
        out.seek(have);
        byte[] buf = new byte[BUF];
        long pos = have;
        long lastReport = 0;
        int n;
        while ((n = in.read(buf)) > 0)
        {
          out.write(buf, 0, n);
          pos += n;
          checkCancel(cancel);
          long now = System.currentTimeMillis();
          if (now - lastReport > 250)
          {
            lastReport = now;
            progress.onProgress("downloading", doneBefore + pos, total);
          }
        }
        if (pos != a.size)
          throw new IOException("incomplete download of " + a.name + " (" + pos + "/" + a.size + ")");
      }
    }
    finally
    {
      c.disconnect();
    }
  }

  private static void checkCancel(AtomicBoolean cancel) throws CancelledException
  {
    if (cancel.get())
      throw new CancelledException();
  }

  @NonNull
  static String sha256(@NonNull File f, @Nullable AtomicBoolean cancel) throws Exception
  {
    MessageDigest md = MessageDigest.getInstance("SHA-256");
    try (InputStream in = new FileInputStream(f))
    {
      byte[] buf = new byte[BUF];
      int n;
      while ((n = in.read(buf)) > 0)
      {
        md.update(buf, 0, n);
        if (cancel != null)
          checkCancel(cancel);
      }
    }
    StringBuilder sb = new StringBuilder();
    for (byte b : md.digest())
      sb.append(String.format(Locale.ROOT, "%02x", b));
    return sb.toString();
  }
}
