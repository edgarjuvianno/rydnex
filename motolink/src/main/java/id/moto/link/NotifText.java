package id.moto.link;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

/// Pure-Java helpers for the notification listener, kept free of Android types so they run in JVM tests.
final class NotifText
{
  private NotifText() {}

  /// Drops control and format characters (Telegram pads names with them) but keeps whitespace, collapses runs of
  /// blanks, trims, and cuts to {@code max} characters with an ellipsis.
  static String clean(CharSequence s, int max)
  {
    if (s == null)
      return "";
    StringBuilder sb = new StringBuilder(s.length());
    // Pending separator for a run of blanks: 0 none, ' ' or '\n' when the run held a line break.
    char gap = 0;
    for (int i = 0; i < s.length(); ++i)
    {
      char c = s.charAt(i);
      if (c == '\n' || c == '\r')
      {
        gap = '\n';
        continue;
      }
      if (Character.isWhitespace(c) || Character.isSpaceChar(c))
      {
        if (gap == 0)
          gap = ' ';
        continue;
      }
      int type = Character.getType(c);
      // The zero-width joiner glues emoji sequences together, so it stays.
      if (type == Character.CONTROL || type == Character.UNASSIGNED || type == Character.FORMAT && c != '‍')
        continue;
      if (gap != 0 && sb.length() > 0)
        sb.append(gap);
      gap = 0;
      sb.append(c);
    }
    String out = sb.toString();
    if (out.length() <= max)
      return out;
    int end = max - 1;
    // Don't split a surrogate pair.
    if (Character.isHighSurrogate(out.charAt(end - 1)))
      --end;
    return out.substring(0, end).trim() + "…";
  }

  /// Title of a MessagingStyle notification: the sender, prefixed with the conversation for group chats.
  static String messagingTitle(String conversation, String sender, boolean group)
  {
    if (sender.isEmpty())
      return conversation;
    if (!group || conversation.isEmpty() || conversation.equals(sender))
      return sender;
    return conversation + " · " + sender;
  }

  /// Rate limit per app: at most {@link #MAX} notifications in any {@link #WINDOW_MS}; the rest are counted so the
  /// caller can send one summary once the burst is over.
  static final class Burst
  {
    static final int MAX = 5;
    static final long WINDOW_MS = 10_000L;

    private final Map<String, ArrayDeque<Long>> mTimes = new HashMap<>();
    private final Map<String, Integer> mHeld = new HashMap<>();

    /// Records a notification at {@code now}; false means hold it back.
    boolean allow(String app, long now)
    {
      ArrayDeque<Long> times = mTimes.computeIfAbsent(app, k -> new ArrayDeque<>());
      while (!times.isEmpty() && now - times.peekFirst() >= WINDOW_MS)
        times.pollFirst();
      if (times.size() < MAX && !mHeld.containsKey(app))
      {
        times.addLast(now);
        return true;
      }
      mHeld.merge(app, 1, Integer::sum);
      return false;
    }

    /// How many were held back since the last call; resets the app's window.
    int takeHeld(String app)
    {
      Integer n = mHeld.remove(app);
      mTimes.remove(app);
      return n == null ? 0 : n;
    }
  }
}
