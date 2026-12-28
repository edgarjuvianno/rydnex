package id.moto.nav.engine.util;

import android.os.Build;
import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/**
 * API 25+ compatible streaming I/O, atomic-replace move, and symlink helpers.
 */
public final class IoCompat
{
  private static final int BUFFER_BYTES = 8192;

  private IoCompat() {}

  @NonNull
  public static byte[] readAllBytes(@NonNull InputStream in) throws IOException
  {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    copy(in, out);
    return out.toByteArray();
  }

  public static long copy(@NonNull InputStream in, @NonNull OutputStream out) throws IOException
  {
    byte[] buf = new byte[BUFFER_BYTES];
    long total = 0L;
    int n;
    while ((n = in.read(buf)) >= 0)
    {
      if (n > 0)
      {
        out.write(buf, 0, n);
        total += n;
      }
    }
    return total;
  }

  @NonNull
  public static String readFileUtf8(@NonNull File file) throws IOException
  {
    try (FileInputStream in = new FileInputStream(file))
    {
      return new String(readAllBytes(in), StandardCharsets.UTF_8);
    }
  }

  public static void writeFileUtf8(@NonNull File file, @NonNull String content) throws IOException
  {
    File parent = file.getParentFile();
    if (parent != null && !parent.exists())
      parent.mkdirs();
    try (FileOutputStream out = new FileOutputStream(file))
    {
      out.write(content.getBytes(StandardCharsets.UTF_8));
    }
  }

  public static void moveReplace(@NonNull File from, @NonNull File to, boolean atomic) throws IOException
  {
    if (Build.VERSION.SDK_INT >= 26)
    {
      Api26.moveReplace(from, to, atomic);
      return;
    }
    if (to.exists() && !to.delete())
    {
      // Continue; renameTo or copy-overwrite may still succeed.
    }
    if (from.renameTo(to))
      return;
    File parent = to.getParentFile();
    if (parent != null && !parent.exists())
      parent.mkdirs();
    try (FileInputStream in = new FileInputStream(from);
         FileOutputStream out = new FileOutputStream(to))
    {
      copy(in, out);
    }
    if (!from.delete())
      from.deleteOnExit();
  }

  public static boolean isSymlink(@NonNull File file)
  {
    if (Build.VERSION.SDK_INT >= 26)
      return Api26.isSymlink(file);
    try
    {
      File canon;
      if (file.getParent() == null)
      {
        canon = file;
      }
      else
      {
        File canonDir = file.getParentFile().getCanonicalFile();
        canon = new File(canonDir, file.getName());
      }
      return !canon.getCanonicalFile().equals(canon.getAbsoluteFile());
    }
    catch (IOException e)
    {
      return false;
    }
  }

  @RequiresApi(26)
  private static final class Api26
  {
    static void moveReplace(@NonNull File from, @NonNull File to, boolean atomic) throws IOException
    {
      if (atomic)
      {
        try
        {
          Files.move(from.toPath(), to.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
          return;
        }
        catch (IOException ignored)
        {
          // Fall back to non-atomic replace below (cross-device / unsupported FS).
        }
      }
      Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }

    static boolean isSymlink(@NonNull File file)
    {
      return Files.isSymbolicLink(file.toPath());
    }
  }
}
