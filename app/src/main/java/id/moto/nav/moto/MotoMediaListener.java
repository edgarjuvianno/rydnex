package id.moto.nav.moto;

import android.app.Notification;
import android.app.Person;
import android.os.Build;
import android.os.Bundle;
import android.os.Parcelable;
import android.os.Process;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/// Media sessions need a granted listener; it also feeds the head unit's own notifications to the side pager.
public class MotoMediaListener extends NotificationListenerService
{
  private static final String TAG = "MotoNotifs";
  private static final int MAX_TITLE = 80;
  private static final int MAX_TEXT = 300;
  /// Keeps local keys apart from the ones RYDNEX LINK sends.
  static final String KEY_PREFIX = "local|";

  public interface Listener
  {
    /// @param alert false for a silent update of a notification already shown.
    void onLocalNotification(@NonNull String key, @NonNull String pkg, @NonNull String title, @NonNull String text,
                             boolean alert);

    void onLocalNotificationRemoved(@NonNull String key);
  }

  @Nullable
  private static MotoMediaListener sInstance;
  @Nullable
  private static Listener sListener;

  /// Clear all on the notifications card: dismisses these head-unit notifications from the shade too.
  static void cancel(@NonNull java.util.List<String> keys)
  {
    MotoMediaListener l = sInstance;
    if (l == null)
      return;
    for (String key : keys)
      try
      {
        l.cancelNotification(key.startsWith(KEY_PREFIX) ? key.substring(KEY_PREFIX.length()) : key);
      }
      catch (RuntimeException ignored)
      {
        // Unbound meanwhile.
      }
  }

  /// Main thread only. Hands over what is already in the shade, without alerts.
  static void setListener(@Nullable Listener listener)
  {
    sListener = listener;
    if (listener != null && sInstance != null)
      sInstance.replayActive();
  }

  /// Keys of currently active local notifications in the shade (prefixed with {@link #KEY_PREFIX}).
  @NonNull
  static java.util.Set<String> activeKeys()
  {
    java.util.Set<String> keys = new java.util.HashSet<>();
    MotoMediaListener l = sInstance;
    if (l == null)
      return keys;
    try
    {
      StatusBarNotification[] active = l.getActiveNotifications();
      if (active != null)
      {
        for (StatusBarNotification sbn : active)
          keys.add(KEY_PREFIX + sbn.getKey());
      }
    }
    catch (RuntimeException ignored)
    {
    }
    return keys;
  }

  @Override
  public void onListenerConnected()
  {
    sInstance = this;
    replayActive();
  }

  @Override
  public void onListenerDisconnected()
  {
    if (sInstance == this)
      sInstance = null;
  }

  private void replayActive()
  {
    StatusBarNotification[] active;
    try
    {
      active = getActiveNotifications();
    }
    catch (RuntimeException e)
    {
      return;
    }
    if (active == null)
      return;
    // Oldest first, so the newest ends up on top.
    java.util.Arrays.sort(active, (a, b) -> Long.compare(a.getPostTime(), b.getPostTime()));
    for (StatusBarNotification sbn : active)
      post(sbn, false);
  }

  @Override
  public void onNotificationPosted(StatusBarNotification sbn)
  {
    post(sbn, (sbn.getNotification().flags & Notification.FLAG_ONLY_ALERT_ONCE) == 0);
  }

  @Override
  public void onNotificationRemoved(StatusBarNotification sbn)
  {
    Listener l = sListener;
    if (l != null)
      l.onLocalNotificationRemoved(KEY_PREFIX + sbn.getKey());
  }

  private void post(@NonNull StatusBarNotification sbn, boolean alert)
  {
    Listener l = sListener;
    String pkg = sbn.getPackageName();
    if (l == null || pkg.equals(getPackageName()) || "android".equals(pkg) || "com.android.systemui".equals(pkg)
        || !sbn.getUser().equals(Process.myUserHandle()))
      return;
    try
    {
      Notification n = sbn.getNotification();
      if (!isMessage(n))
        return;
      String[] content = content(n.extras);
      if (content[0].isEmpty() && content[1].isEmpty())
        return;
      l.onLocalNotification(KEY_PREFIX + sbn.getKey(), pkg, content[0], content[1], alert);
    }
    catch (RuntimeException e)
    {
      // Apps put all sorts of things in extras; one bad notification must not kill the listener.
      Log.w(TAG, "Skipping a notification from " + pkg, e);
    }
  }

  /// False for status-like notifications (music, navigation, downloads, calls) and group summaries whose children
  /// come one by one.
  private static boolean isMessage(@NonNull Notification n)
  {
    if ((n.flags & (Notification.FLAG_ONGOING_EVENT | Notification.FLAG_FOREGROUND_SERVICE
                    | Notification.FLAG_GROUP_SUMMARY))
        != 0)
      return false;
    String c = n.category;
    return !n.extras.containsKey(Notification.EXTRA_MEDIA_SESSION) && !Notification.CATEGORY_CALL.equals(c)
        && !Notification.CATEGORY_PROGRESS.equals(c) && !Notification.CATEGORY_TRANSPORT.equals(c)
        && !Notification.CATEGORY_SERVICE.equals(c) && !Notification.CATEGORY_SYSTEM.equals(c)
        && !Notification.CATEGORY_NAVIGATION.equals(c);
  }

  /// Title and text. MessagingStyle (WhatsApp, Telegram, …) gives the latest message and its sender.
  @SuppressWarnings("deprecation")
  @NonNull
  private static String[] content(@NonNull Bundle extras)
  {
    String title = clean(extras.getCharSequence(Notification.EXTRA_TITLE), MAX_TITLE);
    Parcelable[] messages = extras.getParcelableArray(Notification.EXTRA_MESSAGES);
    if (messages != null && messages.length > 0 && messages[messages.length - 1] instanceof Bundle last)
    {
      String text = clean(last.getCharSequence("text"), MAX_TEXT);
      CharSequence sender = last.getCharSequence("sender");
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
      {
        Person person = last.getParcelable("sender_person");
        if (person != null && person.getName() != null)
          sender = person.getName();
      }
      if (!text.isEmpty() && sender != null)
      {
        String from = clean(sender, MAX_TITLE);
        String conversation = clean(extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE), MAX_TITLE);
        if (!conversation.isEmpty() && !conversation.equals(from))
          from = clean(from + " @ " + conversation, MAX_TITLE);
        return new String[] {from, text};
      }
    }
    CharSequence text = extras.getCharSequence(Notification.EXTRA_BIG_TEXT);
    if (text == null || text.length() == 0)
      text = extras.getCharSequence(Notification.EXTRA_TEXT);
    return new String[] {title, clean(text, MAX_TEXT)};
  }

  @NonNull
  private static String clean(@Nullable CharSequence s, int max)
  {
    if (s == null)
      return "";
    String t = s.toString().replaceAll("\\s+", " ").trim();
    return t.length() <= max ? t : t.substring(0, max - 1) + "…";
  }
}
