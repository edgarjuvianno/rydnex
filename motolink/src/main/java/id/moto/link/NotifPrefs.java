package id.moto.link;

import android.content.Context;
import android.content.SharedPreferences;
import java.time.LocalDate;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/// What the rider chose to send to the head unit. Apps are off until switched on.
final class NotifPrefs
{
  private static final String PREFS = "notifications";
  private static final String KEY_ENABLED = "enabled";
  private static final String KEY_HIDE_TEXT = "hide_text";
  private static final String KEY_SKIP_SILENT = "skip_silent";
  private static final String KEY_SEEN = "seen";
  private static final String KEY_ALLOWED = "allowed";
  private static final String KEY_SENT_DAY = "sent_day";
  private static final String KEY_SENT_COUNT = "sent_count";

  private final SharedPreferences mPrefs;

  NotifPrefs(Context context)
  {
    mPrefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
  }

  /// The old "Send notifications" switch, now only read once to carry it over to Features.FORWARD.
  boolean enabled()
  {
    return mPrefs.getBoolean(KEY_ENABLED, true);
  }


  boolean hideText()
  {
    return mPrefs.getBoolean(KEY_HIDE_TEXT, false);
  }

  void setHideText(boolean on)
  {
    mPrefs.edit().putBoolean(KEY_HIDE_TEXT, on).apply();
  }

  boolean skipSilent()
  {
    return mPrefs.getBoolean(KEY_SKIP_SILENT, true);
  }

  void setSkipSilent(boolean on)
  {
    mPrefs.edit().putBoolean(KEY_SKIP_SILENT, on).apply();
  }

  /// Packages that posted a notification the listener could forward; listed even without a launcher icon.
  Set<String> seen()
  {
    return new HashSet<>(mPrefs.getStringSet(KEY_SEEN, Collections.emptySet()));
  }

  void markSeen(String pkg)
  {
    Set<String> seen = mPrefs.getStringSet(KEY_SEEN, Collections.emptySet());
    if (seen.contains(pkg))
      return;
    Set<String> copy = new HashSet<>(seen);
    copy.add(pkg);
    mPrefs.edit().putStringSet(KEY_SEEN, copy).apply();
  }

  boolean isAllowed(String pkg)
  {
    return mPrefs.getStringSet(KEY_ALLOWED, Collections.emptySet()).contains(pkg);
  }

  void setAllowed(String pkg, boolean allowed)
  {
    Set<String> copy = new HashSet<>(mPrefs.getStringSet(KEY_ALLOWED, Collections.emptySet()));
    if (allowed ? copy.add(pkg) : copy.remove(pkg))
      mPrefs.edit().putStringSet(KEY_ALLOWED, copy).apply();
  }

  /// Notifications forwarded today, for the home screen.
  int sentToday()
  {
    return mPrefs.getLong(KEY_SENT_DAY, -1) == LocalDate.now().toEpochDay() ? mPrefs.getInt(KEY_SENT_COUNT, 0) : 0;
  }

  void countSent()
  {
    mPrefs.edit().putLong(KEY_SENT_DAY, LocalDate.now().toEpochDay()).putInt(KEY_SENT_COUNT, sentToday() + 1).apply();
  }

  int allowedCount()
  {
    return mPrefs.getStringSet(KEY_ALLOWED, Collections.emptySet()).size();
  }
}
