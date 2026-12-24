package id.moto.nav.engine.packs;

import androidx.annotation.NonNull;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/// Multi-pack Valhalla installer (locked decision: tile_dir mode).
/// Valhalla's tile_extract accepts only ONE .tar, so regional packs are
/// extracted into one shared <packsDir>/valhalla_tiles/ tree. Each pack owns a
/// <region>.manifest listing its .gph paths; uninstall deletes only .gph files
/// not referenced by any other installed region's manifest (ref-counting), so
/// cross-border routes (Bandung -> Jogja -> Bali) keep working with any subset
/// of regions installed. Files are plain .tar here; .tar.zst arrives with the
/// Phase 5 downloader (native zstd in libvalhalla_jni).
public final class ValhallaPackInstaller
{
  public static final String TILES_DIR_NAME = "valhalla_tiles";

  private ValhallaPackInstaller() {}

  @NonNull
  public static File tilesDir(@NonNull File packsDir)
  {
    File dir = new File(packsDir, TILES_DIR_NAME);
    dir.mkdirs();
    return dir;
  }

  @NonNull
  public static List<String> installedRegions(@NonNull File packsDir)
  {
    List<String> out = new ArrayList<>();
    File[] manifests = packsDir.listFiles((d, n) -> n.endsWith(".manifest"));
    if (manifests != null)
    {
      Arrays.sort(manifests);
      for (File m : manifests)
        out.add(m.getName().replace(".manifest", ""));
    }
    return out;
  }

  /// Extracts a regional .valhalla.tar into the shared tile tree and records its manifest.
  public static int installTar(@NonNull File tarFile, @NonNull String region, @NonNull File packsDir)
      throws Exception
  {
    File tiles = tilesDir(packsDir);
    String tilesBase = tiles.getCanonicalPath() + File.separator;
    Set<String> owned = new LinkedHashSet<>(readManifest(new File(packsDir, region + ".manifest")));
    int count = 0;
    try (InputStream in = new FileInputStream(tarFile))
    {
      byte[] header = new byte[512];
      while (in.read(header) == 512)
      {
        if (isZeroBlock(header))
          break;
        String name = tarName(header);
        long size = tarSize(header);
        if (name.endsWith(".gph") || name.endsWith("index.bin"))
        {
          if (name.contains(".."))
            throw new IOException("unsafe tar entry: " + name);
          File dest = new File(tiles, name);
          if (!dest.getCanonicalPath().startsWith(tilesBase))
            throw new IOException("tar entry escapes tiles dir: " + name);
          File parent = dest.getParentFile();
          if (parent != null)
            parent.mkdirs();
          File tmp = new File(dest.getAbsolutePath() + ".tmp");
          copyExact(in, tmp, size);
          atomicReplace(tmp, dest);
          owned.add(name);
          count++;
        }
        else
        {
          skipExact(in, size);
        }
      }
    }
    writeManifest(new File(packsDir, region + ".manifest"), owned);
    return count;
  }

  /// Removes a region's tiles that no other installed region still references.
  public static int uninstallRegion(@NonNull String region, @NonNull File packsDir) throws Exception
  {
    File tiles = tilesDir(packsDir);
    Set<String> stillUsed = new HashSet<>();
    File[] manifests = packsDir.listFiles((d, n) -> n.endsWith(".manifest")
                                                     && !n.equals(region + ".manifest"));
    if (manifests != null)
      for (File m : manifests)
        stillUsed.addAll(readManifest(m));
    int deleted = 0;
    for (String rel : readManifest(new File(packsDir, region + ".manifest")))
    {
      if (!stillUsed.contains(rel))
      {
        File f = new File(tiles, rel);
        if (f.isFile() && f.delete())
          deleted++;
      }
    }
    new File(packsDir, region + ".manifest").delete();
    return deleted;
  }

  @NonNull
  private static List<String> readManifest(@NonNull File manifest) throws Exception
  {
    List<String> out = new ArrayList<>();
    if (!manifest.isFile())
      return out;
    String text = new String(java.nio.file.Files.readAllBytes(manifest.toPath()), StandardCharsets.UTF_8);
    for (String line : text.split("\n"))
    {
      String trimmed = line.trim();
      if (!trimmed.isEmpty())
        out.add(trimmed);
    }
    return out;
  }

  private static void writeManifest(@NonNull File manifest, @NonNull Set<String> entries) throws Exception
  {
    StringBuilder sb = new StringBuilder();
    for (String e : entries)
      sb.append(e).append('\n');
    File tmp = new File(manifest.getAbsolutePath() + ".tmp");
    Files.write(tmp.toPath(), sb.toString().getBytes(StandardCharsets.UTF_8));
    atomicReplace(tmp, manifest);
  }

  private static void atomicReplace(@NonNull File from, @NonNull File to) throws IOException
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

  private static boolean isZeroBlock(byte[] header)
  {
    for (byte b : header)
      if (b != 0)
        return false;
    return true;
  }

  @NonNull
  private static String tarName(byte[] header)
  {
    String name = new String(header, 0, 100, StandardCharsets.UTF_8).trim();
    String prefix = new String(header, 345, 155, StandardCharsets.UTF_8).trim();
    return prefix.isEmpty() || name.isEmpty() ? name : prefix + "/" + name;
  }

  private static long tarSize(byte[] header)
  {
    String octal = new String(header, 124, 12, StandardCharsets.UTF_8).trim();
    try { return Long.parseLong(octal, 8); } catch (NumberFormatException e) { return 0; }
  }

  private static void copyExact(InputStream in, File dest, long size) throws Exception
  {
    long written = 0;
    try (OutputStream out = new FileOutputStream(dest))
    {
      byte[] buf = new byte[8192];
      long remaining = size;
      while (remaining > 0)
      {
        int read = in.read(buf, 0, (int) Math.min(buf.length, remaining));
        if (read < 0)
          break;
        out.write(buf, 0, read);
        written += read;
        remaining -= read;
      }
    }
    if (written != size)
    {
      //noinspection ResultOfMethodCallIgnored
      dest.delete();
      throw new IOException("truncated tar entry: expected " + size + " bytes, got " + written);
    }
    skipPadding(in, size);
  }

  private static void skipExact(InputStream in, long size) throws Exception
  {
    long remaining = size;
    byte[] buf = new byte[8192];
    while (remaining > 0)
    {
      long skipped = in.skip(Math.min(remaining, buf.length));
      if (skipped <= 0)
      {
        if (in.read(buf, 0, (int) Math.min(buf.length, remaining)) < 0)
          break;
        skipped = Math.min(remaining, buf.length);
      }
      remaining -= skipped;
    }
    skipPadding(in, size);
  }

  private static void skipPadding(InputStream in, long size) throws Exception
  {
    long padding = (512 - (size % 512)) % 512;
    while (padding > 0)
    {
      long skipped = in.skip(padding);
      if (skipped <= 0)
      {
        if (in.read() < 0)
          break;
        skipped = 1;
      }
      padding -= skipped;
    }
  }
}
