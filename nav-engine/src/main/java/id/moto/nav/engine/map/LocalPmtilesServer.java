package id.moto.nav.engine.map;

import android.content.Context;
import android.content.res.AssetManager;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/// Minimal loopback HTTP server serving every .pmtiles file in a packs directory
/// (world-base.pmtiles + island packs) with Range support.
/// MapLibre Native Android 12 cannot open pmtiles:// file URLs (it forwards the
/// path to its HTTP loader), so packs are served on 127.0.0.1 instead - still
/// fully offline. PMTiles readers use HTTP Range reads for header/root/tiles.
/// Process-lifecycle singleton with health check: forDirectory() rebinds a fresh
/// socket (new port) if the previous one died while the app was backgrounded;
/// callers must re-read getUrlFor() after each call and inject the current port
/// into the style JSON (MapSceneController does this before every setStyle()).
public final class LocalPmtilesServer implements AutoCloseable
{
  private final File mDir;
  @Nullable private volatile File mInternalFilesDir;
  @Nullable private volatile AssetManager mAssets;
  private final ServerSocket mSocket;
  private final ExecutorService mPool = Executors.newCachedThreadPool();
  private volatile boolean mClosed;

  private static LocalPmtilesServer sInstance;
  private static String sInstancePath;

  @NonNull
  public static synchronized LocalPmtilesServer forDirectory(@NonNull File dir) throws IOException
  {
    return forDirectory(dir, null);
  }

  @NonNull
  public static synchronized LocalPmtilesServer forDirectory(@NonNull File dir, @Nullable Context context)
      throws IOException
  {
    String path = dir.getAbsolutePath();
    if (sInstance != null && path.equals(sInstancePath) && sInstance.isHealthy())
    {
      if (context != null)
      {
        Context app = context.getApplicationContext();
        sInstance.mAssets = app.getAssets();
        sInstance.mInternalFilesDir = app.getFilesDir();
      }
      return sInstance;
    }
    if (sInstance != null)
      sInstance.close();
    sInstance = new LocalPmtilesServer(dir);
    if (context != null)
    {
      Context app = context.getApplicationContext();
      sInstance.mAssets = app.getAssets();
      sInstance.mInternalFilesDir = app.getFilesDir();
    }
    sInstancePath = path;
    android.util.Log.i("PmtilesServer", "singleton (re)bound for " + path);
    return sInstance;
  }

  public boolean isHealthy()
  {
    return !mClosed && !mSocket.isClosed() && mSocket.getLocalPort() > 0;
  }

  private LocalPmtilesServer(@NonNull File dir) throws IOException
  {
    mDir = dir;
    mSocket = new ServerSocket(0, 50, java.net.InetAddress.getByName("127.0.0.1"));
    android.util.Log.i("PmtilesServer", "listening on http://127.0.0.1:" + mSocket.getLocalPort()
                                        + " dir=" + dir.getAbsolutePath());
    Thread acceptor = new Thread(() -> {
      while (!mClosed)
      {
        try
        {
          Socket client = mSocket.accept();
          mPool.execute(() -> handle(client));
        }
        catch (IOException e)
        {
          if (!mClosed)
            android.util.Log.w("PmtilesServer", "accept failed", e);
          return;
        }
      }
    }, "pmtiles-acceptor");
    acceptor.setDaemon(true);
    acceptor.start();
  }

  @NonNull
  public String getUrlFor(@NonNull String fileName)
  {
    return String.format(Locale.US, "http://127.0.0.1:%d/%s", mSocket.getLocalPort(), fileName);
  }

  @NonNull
  public String getUrl()
  {
    return getUrlFor("world-base.pmtiles");
  }

  @NonNull
  public String getGlyphsUrlTemplate()
  {
    return String.format(Locale.US, "http://127.0.0.1:%d/fonts/{fontstack}/{range}.pbf", mSocket.getLocalPort());
  }

  @Nullable
  private byte[] resolveGlyphPbf(@NonNull String requestTarget)
  {
    String path = requestTarget;
    int query = path.indexOf('?');
    if (query >= 0)
      path = path.substring(0, query);
    try
    {
      path = URLDecoder.decode(path, "UTF-8");
    }
    catch (java.io.UnsupportedEncodingException e)
    {
      return null;
    }
    if (!path.startsWith("/fonts/") || path.contains(".."))
      return null;
    String rel = path.substring(1); // "fonts/<fontstack>/<range>.pbf"
    String[] segs = rel.split("/");
    if (segs.length != 3 || !segs[2].endsWith(".pbf"))
      return null;
    String fontStack = segs[1];
    String rangeFile = segs[2];
    String range = rangeFile.substring(0, rangeFile.length() - 4);

    AssetManager assets = mAssets;
    if (assets != null)
    {
      String[] candidates = {
          "fonts/" + fontStack + "/" + rangeFile,
          "fonts/Roboto Medium/" + rangeFile
      };
      for (String candidate : candidates)
      {
        try (InputStream is = assets.open(candidate))
        {
          return id.moto.nav.engine.util.IoCompat.readAllBytes(is);
        }
        catch (IOException ignored)
        {
        }
      }
    }
    return buildEmptyGlyphsPbf(fontStack, range);
  }

  @NonNull
  private static byte[] buildEmptyGlyphsPbf(@NonNull String fontStack, @NonNull String range)
  {
    byte[] nameBytes = fontStack.getBytes(StandardCharsets.UTF_8);
    byte[] rangeBytes = range.getBytes(StandardCharsets.UTF_8);
    ByteArrayOutputStream stack = new ByteArrayOutputStream();
    stack.write(0x0a);
    writeVarint(stack, nameBytes.length);
    stack.write(nameBytes, 0, nameBytes.length);
    stack.write(0x12);
    writeVarint(stack, rangeBytes.length);
    stack.write(rangeBytes, 0, rangeBytes.length);

    byte[] stackBytes = stack.toByteArray();
    ByteArrayOutputStream root = new ByteArrayOutputStream();
    root.write(0x0a);
    writeVarint(root, stackBytes.length);
    root.write(stackBytes, 0, stackBytes.length);
    return root.toByteArray();
  }

  private static void writeVarint(@NonNull ByteArrayOutputStream out, int val)
  {
    int v = val;
    while (v > 0x7F)
    {
      out.write((v & 0x7F) | 0x80);
      v >>>= 7;
    }
    out.write(v & 0x7F);
  }

  @Nullable
  private File resolve(String requestTarget)
  {
    String name = requestTarget;
    int slash = name.indexOf('/');
    if (slash >= 0)
      name = name.substring(slash + 1);
    int query = name.indexOf('?');
    if (query >= 0)
      name = name.substring(0, query);
    if (name.isEmpty() || name.contains("..") || name.contains("/"))
      return null;
    if ("world-base.pmtiles".equals(name) && mInternalFilesDir != null)
    {
      File wb = new File(mInternalFilesDir, name);
      if (wb.isFile())
        return wb;
    }
    File file = new File(mDir, name);
    return file.isFile() ? file : null;
  }

  private void handle(@NonNull Socket client)
  {
    try (client; InputStream in = client.getInputStream(); OutputStream out = client.getOutputStream())
    {
      String head = readHead(in);
      int cr = head.indexOf('\r');
      int lf = head.indexOf('\n');
      int lineEnd = cr >= 0 && lf >= 0 ? Math.min(cr, lf) : (cr >= 0 ? cr : lf);
      android.util.Log.d("PmtilesServer",
                         "request: " + (lineEnd > 0 ? head.substring(0, lineEnd) : (head.isEmpty() ? "?" : head)));
      String[] lines = head.split("\r\n");
      String requestLine = lines.length > 0 ? lines[0] : "";
      String[] parts = requestLine.split(" ");
      boolean isHead = requestLine.startsWith("HEAD");
      String target = parts.length >= 2 ? parts[1] : "";
      if (target.startsWith("/fonts/"))
      {
        byte[] pbf = resolveGlyphPbf(target);
        if (pbf != null)
        {
          String hdr = "HTTP/1.1 200 OK\r\nContent-Type: application/x-protobuf\r\nContent-Length: "
                     + pbf.length + "\r\nConnection: close\r\n\r\n";
          out.write(hdr.getBytes(StandardCharsets.US_ASCII));
          if (!isHead)
            out.write(pbf);
          out.flush();
          return;
        }
      }
      File file = !target.isEmpty() ? resolve(target) : null;
      if (file == null)
      {
        out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
            .getBytes(StandardCharsets.US_ASCII));
        out.flush();
        return;
      }
      long fileLength = file.length();
      long start = 0;
      long end = fileLength - 1;
      boolean partial = false;
      for (String line : lines)
      {
        if (line.toLowerCase(Locale.US).startsWith("range:"))
        {
          partial = true;
          String spec = line.substring(line.indexOf(':') + 1).trim().replace("bytes=", "");
          String[] rangeParts = spec.split("-", 2);
          if (rangeParts.length == 2)
          {
            if (!rangeParts[0].isEmpty())
              start = Long.parseLong(rangeParts[0]);
            if (!rangeParts[1].isEmpty())
              end = Long.parseLong(rangeParts[1]);
          }
        }
      }
      if (start < 0 || start > end || end >= fileLength)
      {
        end = fileLength - 1;
        partial = false;
        start = 0;
      }
      long length = end - start + 1;
      StringBuilder header = new StringBuilder();
      header.append(partial ? "HTTP/1.1 206 Partial Content\r\n" : "HTTP/1.1 200 OK\r\n");
      header.append("Content-Type: application/octet-stream\r\n");
      header.append("Accept-Ranges: bytes\r\n");
      header.append(String.format(Locale.US, "Content-Length: %d\r\n", length));
      if (partial)
        header.append(String.format(Locale.US, "Content-Range: bytes %d-%d/%d\r\n", start, end, fileLength));
      header.append("Connection: close\r\n\r\n");
      out.write(header.toString().getBytes(StandardCharsets.US_ASCII));
      if (!isHead)
      {
        try (java.io.RandomAccessFile raf = new java.io.RandomAccessFile(file, "r"))
        {
          raf.seek(start);
          byte[] buf = new byte[64 * 1024];
          long remaining = length;
          while (remaining > 0)
          {
            int read = raf.read(buf, 0, (int) Math.min(buf.length, remaining));
            if (read < 0)
              break;
            out.write(buf, 0, read);
            remaining -= read;
          }
        }
      }
      out.flush();
    }
    catch (Exception ignored)
    {
    }
  }

  @NonNull
  private static String readHead(@NonNull InputStream in) throws IOException
  {
    StringBuilder head = new StringBuilder();
    int b;
    while ((b = in.read()) >= 0)
    {
      head.append((char) b);
      int n = head.length();
      if (n >= 4 && head.substring(n - 4).equals("\r\n\r\n"))
        break;
      if (n > 8192)
        break;
    }
    return head.toString();
  }

  @Override
  public void close()
  {
    mClosed = true;
    try { mSocket.close(); } catch (IOException ignored) {}
    mPool.shutdownNow();
  }
}
