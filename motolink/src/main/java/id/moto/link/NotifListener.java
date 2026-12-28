package id.moto.link;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Parcelable;
import android.os.Process;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.telecom.TelecomManager;
import android.util.Log;
import androidx.annotation.RequiresApi;
import id.moto.link.protocol.Messages;
import id.moto.link.protocol.Protocol;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/// Forwards the phone's notifications and incoming calls to Moto Nav while the link is up. Nothing is queued:
/// what arrives while the head unit is away stays on the phone.
public final class NotifListener extends NotificationListenerService
{
  private static final String TAG = "MotoLink";
  private static final int MAX_TRACKED = 256;

  private final Handler mHandler = new Handler(Looper.getMainLooper());
  private NotifPrefs mPrefs;
  private AppIcons mIcons;
  private final NotifText.Burst mBurst = new NotifText.Burst();
  /// Forwarded notification key → title and text, to skip repeats and to forward removals.
  private final Map<String, String> mSent = new LinkedHashMap<>(16, 0.75f, false) {
    @Override
    protected boolean removeEldestEntry(Map.Entry<String, String> eldest)
    {
      return size() > MAX_TRACKED;
    }
  };
  /// Apps with a burst summary scheduled.
  private final Set<String> mBurstPending = new HashSet<>();
  /// Key of the incoming-call notification Moto Nav is showing, or null.
  private String mRingingKey;
  /// The bound listener, for Clear all from the head unit; null while unbound.
  private static NotifListener sInstance;

  /// Dismisses forwarded notifications by key; "burst|pkg" clears that app's clearable ones.
  static void clear(java.util.List<String> ids)
  {
    NotifListener l = sInstance;
    if (l == null || ids.isEmpty())
      return;
    Set<String> burstPkgs = new HashSet<>();
    for (String id : ids)
      if (id.startsWith("burst|"))
        burstPkgs.add(id.substring(6));
      else
        l.cancelNotification(id);
    if (burstPkgs.isEmpty())
      return;
    try
    {
      StatusBarNotification[] active = l.getActiveNotifications();
      if (active != null)
        for (StatusBarNotification sbn : active)
          if (sbn.isClearable() && burstPkgs.contains(sbn.getPackageName()))
            l.cancelNotification(sbn.getKey());
    }
    catch (RuntimeException ignored)
    {
      // The listener got unbound meanwhile.
    }
  }

  static boolean isEnabled(Context context)
  {
    String flat = Settings.Secure.getString(context.getContentResolver(), "enabled_notification_listeners");
    return flat != null && flat.contains(new ComponentName(context, NotifListener.class).flattenToString());
  }

  /// Pushes active phone notifications (and any ringing call) as soon as the BLE link comes up.
  static void syncActive()
  {
    NotifListener l = sInstance;
    if (l == null)
      return;
    l.mHandler.post(l::doSyncActive);
  }

  private void doSyncActive()
  {
    if (!LinkService.isLinked() || !Features.isOn(this, Features.FORWARD))
      return;
    StatusBarNotification[] active;
    RankingMap rankings;
    try
    {
      active = getActiveNotifications();
      rankings = getCurrentRanking();
    }
    catch (RuntimeException e)
    {
      return;
    }
    java.util.Set<String> prevKeys = new java.util.HashSet<>(mSent.keySet());
    mSent.clear();
    mRingingKey = null;
    java.util.Set<String> nextKeys = new java.util.HashSet<>();
    java.util.List<StatusBarNotification> list = new java.util.ArrayList<>();
    if (active != null && active.length > 0)
    {
      java.util.Arrays.sort(active, java.util.Comparator.comparingLong(StatusBarNotification::getPostTime));
      int start = Math.max(0, active.length - 10);
      for (int i = start; i < active.length; i++)
      {
        list.add(active[i]);
        nextKeys.add(active[i].getKey());
      }
    }
    for (String oldKey : prevKeys)
    {
      if (!nextKeys.contains(oldKey))
        LinkService.forward(Messages.notifRemoved(oldKey));
    }
    for (int i = 0; i < list.size(); i++)
    {
      final StatusBarNotification sbn = list.get(i);
      mHandler.postDelayed(() -> {
        if (!LinkService.isLinked() || !Features.isOn(this, Features.FORWARD))
          return;
        try
        {
          onPosted(sbn, rankings, false);
        }
        catch (RuntimeException e)
        {
          Log.w(TAG, "Skipping active notification from " + sbn.getPackageName(), e);
        }
      }, i * 40L);
    }
  }

  @Override
  public void onCreate()
  {
    super.onCreate();
    mPrefs = new NotifPrefs(this);
    mIcons = AppIcons.get(this);
  }

  @Override
  public void onDestroy()
  {
    mHandler.removeCallbacksAndMessages(null);
    if (sInstance == this)
      sInstance = null;
    super.onDestroy();
  }

  /// Fills the per-app list from what is already in the shade, so it isn't empty right after access is granted.
  @Override
  public void onListenerConnected()
  {
    sInstance = this;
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
    for (StatusBarNotification sbn : active)
    {
      String pkg = sbn.getPackageName();
      Notification n = sbn.getNotification();
      if (!pkg.equals(getPackageName()) && sbn.getUser().equals(Process.myUserHandle()) && !isCall(n) && isMessage(n))
        mPrefs.markSeen(pkg);
    }
    syncActive();
  }

  @Override
  public void onListenerDisconnected()
  {
    sInstance = null;
    requestRebind(new ComponentName(this, NotifListener.class));
  }

  @Override
  public void onNotificationPosted(StatusBarNotification sbn, RankingMap rankings)
  {
    try
    {
      onPosted(sbn, rankings);
    }
    catch (RuntimeException e)
    {
      // Apps put all sorts of things in extras; one bad notification must not kill the listener.
      Log.w(TAG, "Skipping a notification from " + sbn.getPackageName(), e);
    }
  }

  @Override
  public void onNotificationRemoved(StatusBarNotification sbn, RankingMap rankings, int reason)
  {
    String key = sbn.getKey();
    if (key.equals(mRingingKey))
    {
      mRingingKey = null;
      LinkService.forward(Messages.call(new Messages.Call(Messages.Call.IDLE, "", "")));
    }
    if (mSent.remove(key) != null)
      LinkService.forward(Messages.notifRemoved(key));
  }

  private void onPosted(StatusBarNotification sbn, RankingMap rankings)
  {
    onPosted(sbn, rankings, true);
  }

  private void onPosted(StatusBarNotification sbn, RankingMap rankings, boolean throttleBurst)
  {
    String pkg = sbn.getPackageName();
    if (pkg.equals(getPackageName()) || !sbn.getUser().equals(Process.myUserHandle()))
      return;
    Notification n = sbn.getNotification();
    Ranking ranking = new Ranking();
    boolean ranked = rankings != null && rankings.getRanking(sbn.getKey(), ranking);
    if (ranked && Build.VERSION.SDK_INT >= 28 && ranking.isSuspended())
      return;

    if (isCall(n))
    {
      onCall(sbn);
      return;
    }
    if (!isMessage(n))
      return;
    mPrefs.markSeen(pkg);
    if (!LinkService.isLinked() || !Features.isOn(this, Features.FORWARD) || !mPrefs.isAllowed(pkg))
      return;
    if (mPrefs.skipSilent() && ranked && ranking.getImportance() < NotificationManager.IMPORTANCE_DEFAULT)
      return;

    String[] content = content(n.extras);
    String title = content[0];
    String text = mPrefs.hideText() ? "" : content[1];
    if (title.isEmpty() && content[1].isEmpty())
      return;
    String key = sbn.getKey();
    String digest = title + '\n' + text;
    if (digest.equals(mSent.get(key)))
      return;
    if (throttleBurst && !mBurst.allow(pkg, System.currentTimeMillis()))
    {
      // The first held one schedules the summary; later ones just add to the count.
      if (mBurstPending.add(pkg))
        mHandler.postDelayed(() -> flushBurst(pkg), NotifText.Burst.WINDOW_MS);
      return;
    }
    mSent.put(key, digest);
    String app = mIcons.label(pkg);
    if (LinkService.forward(Messages.notif(new Messages.Notif(key, app, title.isEmpty() ? app : title, text,
                                                              sbn.getPostTime() / 1000, mIcons.hash(pkg)))))
      mPrefs.countSent();
  }

  private static boolean isCall(Notification n)
  {
    return Notification.CATEGORY_CALL.equals(n.category) || n.extras.containsKey(Notification.EXTRA_CALL_TYPE);
  }

  /// False for status-like notifications: ongoing ones (music, navigation, downloads), group summaries whose
  /// children are sent one by one, media and progress.
  private static boolean isMessage(Notification n)
  {
    if ((n.flags & (Notification.FLAG_ONGOING_EVENT | Notification.FLAG_FOREGROUND_SERVICE
                    | Notification.FLAG_GROUP_SUMMARY)) != 0)
      return false;
    return !n.extras.containsKey(Notification.EXTRA_MEDIA_SESSION) && !Notification.CATEGORY_PROGRESS.equals(n.category)
        && !Notification.CATEGORY_TRANSPORT.equals(n.category);
  }

  private void flushBurst(String pkg)
  {
    mBurstPending.remove(pkg);
    int held = mBurst.takeHeld(pkg);
    if (held == 0)
      return;
    String app = mIcons.label(pkg);
    String title = held + (held == 1 ? " new notification" : " new notifications");
    if (LinkService.forward(Messages.notif(new Messages.Notif("burst|" + pkg, app, title, "",
                                                              System.currentTimeMillis() / 1000, mIcons.hash(pkg)))))
      mPrefs.countSent();
  }

  /// Title and text. MessagingStyle (WhatsApp, Telegram, …) gives the latest message and its sender.
  @SuppressWarnings("deprecation")
  private static String[] content(Bundle extras)
  {
    String title = NotifText.clean(extras.getCharSequence(Notification.EXTRA_TITLE), Protocol.MAX_TITLE);
    Parcelable[] messages = extras.getParcelableArray(Notification.EXTRA_MESSAGES);
    if (messages != null && messages.length > 0 && messages[messages.length - 1] instanceof Bundle last)
    {
      String text = NotifText.clean(last.getCharSequence("text"), Protocol.MAX_TEXT);
      CharSequence sender = Build.VERSION.SDK_INT >= 28 ? Api28.senderName(last) : last.getCharSequence("sender");
      if (!text.isEmpty() && sender != null)
      {
        String conversation = NotifText.clean(extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE),
                                              Protocol.MAX_TITLE);
        boolean group = extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION);
        String from = NotifText.messagingTitle(conversation, NotifText.clean(sender, Protocol.MAX_TITLE), group);
        return new String[] {NotifText.clean(from, Protocol.MAX_TITLE), text};
      }
    }
    CharSequence text = extras.getCharSequence(Notification.EXTRA_BIG_TEXT);
    if (text == null || text.length() == 0)
      text = extras.getCharSequence(Notification.EXTRA_TEXT);
    return new String[] {title, NotifText.clean(text, Protocol.MAX_TEXT)};
  }

  // ---- Calls ----

  /// CallStyle (API 31) says incoming or ongoing; older dialers only set CATEGORY_CALL, where a full-screen intent
  /// means it is ringing.
  @SuppressWarnings("deprecation")
  private void onCall(StatusBarNotification sbn)
  {
    Notification n = sbn.getNotification();
    int type = n.extras.getInt(Notification.EXTRA_CALL_TYPE, 0);
    boolean ringing = type == Notification.CallStyle.CALL_TYPE_INCOMING
                   || type == 0 && n.fullScreenIntent != null;
    String key = sbn.getKey();
    if (!ringing)
    {
      // Answered (now ongoing) or turned into something else: drop the banner.
      if (key.equals(mRingingKey))
      {
        mRingingKey = null;
        LinkService.forward(Messages.call(new Messages.Call(Messages.Call.IDLE, "", "")));
      }
      return;
    }
    String pkg = sbn.getPackageName();
    // Cellular calls always come through; calls from other apps follow that app's switch.
    TelecomManager telecom = getSystemService(TelecomManager.class);
    boolean dialer = telecom != null && pkg.equals(telecom.getDefaultDialerPackage());
    if (key.equals(mRingingKey) || !LinkService.isLinked() || !dialer && !mPrefs.isAllowed(pkg))
      return;
    CharSequence name = Build.VERSION.SDK_INT >= 28 ? Api28.callPersonName(n.extras) : null;
    if (name == null || name.length() == 0)
      name = n.extras.getCharSequence(Notification.EXTRA_TITLE);
    // The phone's own dialer gets no app name, so Moto Nav shows a plain "Incoming call".
    if (LinkService.forward(Messages.call(new Messages.Call(Messages.Call.RINGING,
                                                            NotifText.clean(name, Protocol.MAX_TITLE),
                                                            dialer ? "" : mIcons.label(pkg)))))
      mRingingKey = key;
  }

  @RequiresApi(28)
  private static final class Api28
  {
    @SuppressWarnings("deprecation")
    static CharSequence senderName(Bundle last)
    {
      android.app.Person person = last.getParcelable("sender_person");
      return person != null ? person.getName() : last.getCharSequence("sender");
    }

    @SuppressWarnings("deprecation")
    static CharSequence callPersonName(Bundle extras)
    {
      android.app.Person person = extras.getParcelable(Notification.EXTRA_CALL_PERSON);
      return person != null ? person.getName() : null;
    }
  }
}
