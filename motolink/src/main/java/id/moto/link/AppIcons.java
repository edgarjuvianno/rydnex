package id.moto.link;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import id.moto.link.protocol.Messages;
import id.moto.link.protocol.Protocol;
import java.io.ByteArrayOutputStream;
import java.util.HashMap;
import java.util.Map;

/// App labels and launcher icons for forwarded notifications. Main thread only.
final class AppIcons
{
  private final Context mContext;
  private final PackageManager mPm;
  /// Icon hash → package, for answering the head unit's icon requests.
  private final Map<String, String> mPackages = new HashMap<>();
  private final Map<String, String> mHashes = new HashMap<>();

  private static AppIcons sInstance;

  static AppIcons get(Context context)
  {
    if (sInstance == null)
      sInstance = new AppIcons(context.getApplicationContext());
    return sInstance;
  }

  private AppIcons(Context context)
  {
    mContext = context;
    mPm = context.getPackageManager();
  }

  String label(String pkg)
  {
    try
    {
      ApplicationInfo info = mPm.getApplicationInfo(pkg, 0);
      return mPm.getApplicationLabel(info).toString();
    }
    catch (PackageManager.NameNotFoundException e)
    {
      return pkg;
    }
  }

  Drawable icon(String pkg)
  {
    try
    {
      return mPm.getApplicationIcon(pkg);
    }
    catch (PackageManager.NameNotFoundException e)
    {
      return mPm.getDefaultActivityIcon();
    }
  }

  /// Hash of the app's current icon; it changes with the app version so updated icons get fetched again.
  String hash(String pkg)
  {
    long version;
    try
    {
      android.content.pm.PackageInfo pi = mPm.getPackageInfo(pkg, 0);
      version = android.os.Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode;
    }
    catch (PackageManager.NameNotFoundException e)
    {
      return "";
    }
    String key = pkg + ":" + version;
    String hash = mHashes.get(key);
    if (hash == null)
    {
      hash = Messages.iconHash(key);
      mHashes.put(key, hash);
      mPackages.put(hash, pkg);
    }
    return hash;
  }

  /// PNG for an icon hash handed out by {@link #hash}, or null when it is unknown (e.g. after a restart and an
  /// app update in between).
  byte[] png(String hash)
  {
    String pkg = mPackages.get(hash);
    if (pkg == null)
    {
      for (String seen : new NotifPrefs(mContext).seen())
        if (hash.equals(hash(seen)))
        {
          pkg = seen;
          break;
        }
      if (pkg == null)
        return null;
    }
    int size = Protocol.ICON_SIZE;
    Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
    Drawable d = icon(pkg);
    d.setBounds(0, 0, size, size);
    d.draw(new Canvas(bitmap));
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
    bitmap.recycle();
    return out.toByteArray();
  }
}
