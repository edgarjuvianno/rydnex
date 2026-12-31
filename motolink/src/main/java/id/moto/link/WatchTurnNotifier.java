package id.moto.link;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import id.moto.link.protocol.Messages;
import java.util.Locale;

/// Posts silent-audio, high-priority turn-by-turn alerts on channel "watch_turns_high" (slot #402)
/// so Wear OS, Huawei Health, Zepp, Mi Fitness, and Garmin watches pop up over the watchface
/// for active RYDNEX BLE navigation (NAV_TURN).
final class WatchTurnNotifier
{
  static final String CHANNEL_ID = "watch_turns_alert";
  static final int NOTIF_ID = 402;
  static final long AUTO_CANCEL_MS = 6_000L;

  private static @Nullable Handler sHandler;
  private static final Runnable sAutoCancel = new Runnable() {
    @Override
    public void run()
    {
      if (sAppContext != null)
        cancelNow(sAppContext);
    }
  };

  // All mutable state below is accessed strictly on the main Looper via runOnMain().
  private static @Nullable Context sAppContext;
  private static String sLastStepSig = "";
  private static int sLastStage;
  private static int sMinDistMeters = Integer.MAX_VALUE;

  private WatchTurnNotifier() {}

  @NonNull
  private static Handler handler()
  {
    if (sHandler == null)
      sHandler = new Handler(Looper.getMainLooper());
    return sHandler;
  }

  private static void runOnMain(@NonNull Runnable action)
  {
    if (Looper.myLooper() == Looper.getMainLooper())
      action.run();
    else
      handler().post(action);
  }

  static void onBleTurn(@NonNull Context ctx, @NonNull Messages.NavTurn turn)
  {
    final Context app = ctx.getApplicationContext();
    runOnMain(() -> {
      if (!turn.active)
      {
        resetStageAndCancel(app);
        return;
      }
      if (!WatchTurnPrefs.isActive(app))
        return;
      evaluateAndPost(app, turn.dir, turn.exit, turn.distMeters, turn.street, turn.remMeters, turn.remSeconds);
    });
  }

  static void onBleNavClear(@NonNull Context ctx)
  {
    final Context app = ctx.getApplicationContext();
    runOnMain(() -> resetStageAndCancel(app));
  }

  static void onBleDisconnected(@NonNull Context ctx)
  {
    final Context app = ctx.getApplicationContext();
    runOnMain(() -> resetStageAndCancel(app));
  }

  static void onDisabled(@NonNull Context ctx)
  {
    final Context app = ctx.getApplicationContext();
    runOnMain(() -> resetStageAndCancel(app));
  }

  static void sendTestAlert(@NonNull Context ctx)
  {
    final Context app = ctx.getApplicationContext();
    if (!Features.canPost(app))
    {
      Toast.makeText(ctx, I18n.t("Allow notifications first."), Toast.LENGTH_SHORT).show();
      return;
    }
    runOnMain(() -> postAlert(app, "LEFT", 0, 250, "Jl. Asia Afrika", 1200, 180, 1));
    Toast.makeText(ctx, I18n.t("Test alert sent to watch"), Toast.LENGTH_SHORT).show();
  }

  @NonNull
  static String stepSignature(@NonNull String dir, int exit, @NonNull String street)
  {
    return dir + "|" + exit + "|" + street.trim().toLowerCase(Locale.ROOT);
  }

  static int evaluateStage(int currentStage, boolean sameStep, int distMeters, @NonNull String dir, int exit,
                           @NonNull String preset)
  {
    if ("STRAIGHT".equals(dir) && exit == 0)
      return 0;
    int stageBase = sameStep ? currentStage : 0;
    int headsUp = WatchTurnPrefs.headsUpMeters(preset);
    int action = "ARRIVE".equals(dir) ? Math.min(WatchTurnPrefs.actionMeters(preset), 40)
                                      : WatchTurnPrefs.actionMeters(preset);
    if (stageBase < 2 && distMeters <= action)
      return 2;
    if (stageBase < 1 && headsUp > 0 && distMeters <= headsUp)
      return 1;
    return 0;
  }

  @NonNull
  static String formatAlertTitle(@NonNull String dir, int exit, int distMeters, int stage,
                                 @NonNull String arrowMode, @NonNull String action)
  {
    boolean iconOnly = WatchTurnPrefs.ARROW_ICON_ONLY.equals(arrowMode);
    String prefix = iconOnly ? "" : directionPrefix(dir, exit, WatchTurnPrefs.ARROW_TEXT.equals(arrowMode));
    if ("ARRIVE".equals(dir) && (stage >= 2 || distMeters <= 30))
    {
      String text = distMeters > 0 && stage < 2 ? distMeters + " m · " + action : action;
      return prefix.isEmpty() ? text : prefix + " " + text;
    }
    String distLabel = distMeters >= 1000 ? String.format(Locale.US, "%.1f km", distMeters / 1000.0)
                                          : distMeters + " m";
    String text = distLabel + " · " + action;
    return prefix.isEmpty() ? text : prefix + " " + text;
  }

  @NonNull
  static String formatAlertBody(@NonNull String street, @Nullable String remainingText, @NonNull String fallbackAction)
  {
    String rem = remainingText != null ? remainingText.trim() : "";
    if (!street.isEmpty() && !rem.isEmpty())
      return street + " · " + rem;
    if (!street.isEmpty())
      return street;
    if (!rem.isEmpty())
      return rem;
    return fallbackAction;
  }

  @NonNull
  private static String maneuverAction(@NonNull String dir, int exit, boolean urgent)
  {
    if (urgent)
    {
      switch (dir)
      {
      case "LEFT": return I18n.t("TURN LEFT!");
      case "SHARP_LEFT": return I18n.t("SHARP LEFT!");
      case "SLIGHT_LEFT": return I18n.t("KEEP LEFT!");
      case "RIGHT": return I18n.t("TURN RIGHT!");
      case "SHARP_RIGHT": return I18n.t("SHARP RIGHT!");
      case "SLIGHT_RIGHT": return I18n.t("KEEP RIGHT!");
      case "UTURN_LEFT":
      case "UTURN_RIGHT": return I18n.t("U-TURN NOW!");
      case "ROUNDABOUT": return exit > 0 ? String.format(Locale.US, I18n.t("EXIT %d NOW!"), exit)
                                         : I18n.t("ROUNDABOUT!");
      case "EXIT": return exit > 0 ? String.format(Locale.US, I18n.t("EXIT %d NOW!"), exit)
                                   : I18n.t("EXIT NOW!");
      case "ARRIVE": return I18n.t("ARRIVING!");
      default: return I18n.t("CONTINUE!");
      }
    }
    switch (dir)
    {
    case "LEFT": return I18n.t("Turn left");
    case "SHARP_LEFT": return I18n.t("Sharp left");
    case "SLIGHT_LEFT": return I18n.t("Keep left");
    case "RIGHT": return I18n.t("Turn right");
    case "SHARP_RIGHT": return I18n.t("Sharp right");
    case "SLIGHT_RIGHT": return I18n.t("Keep right");
    case "UTURN_LEFT":
    case "UTURN_RIGHT": return I18n.t("U-turn");
    case "ROUNDABOUT": return exit > 0 ? String.format(Locale.US, I18n.t("Exit %d"), exit)
                                       : I18n.t("Roundabout");
    case "EXIT": return exit > 0 ? String.format(Locale.US, I18n.t("Exit %d"), exit)
                                 : I18n.t("Take exit");
    case "ARRIVE": return I18n.t("Destination");
    default: return I18n.t("Continue");
    }
  }

  @NonNull
  static String directionPrefix(@NonNull String dir, int exit, boolean plain)
  {
    if (plain)
    {
      switch (dir)
      {
      case "LEFT":
      case "SHARP_LEFT":
      case "SLIGHT_LEFT": return "<<";
      case "RIGHT":
      case "SHARP_RIGHT":
      case "SLIGHT_RIGHT": return ">>";
      case "UTURN_LEFT":
      case "UTURN_RIGHT": return "U-TURN";
      case "ROUNDABOUT":
      case "EXIT": return exit > 0 ? "EXIT " + exit : "EXIT";
      case "ARRIVE": return "EXIT";
      default: return "^";
      }
    }
    switch (dir)
    {
    case "LEFT":
    case "SHARP_LEFT": return "\u2B05\uFE0F";
    case "SLIGHT_LEFT": return "\u2196\uFE0F";
    case "RIGHT":
    case "SHARP_RIGHT": return "\u27A1\uFE0F";
    case "SLIGHT_RIGHT": return "\u2197\uFE0F";
    case "UTURN_LEFT":
    case "UTURN_RIGHT": return "\u21A9\uFE0F";
    case "ROUNDABOUT": return "\uD83D\uDD04";
    case "ARRIVE": return "\uD83C\uDFC1";
    case "EXIT":
    default: return "\u2B06\uFE0F";
    }
  }

  private static void evaluateAndPost(@NonNull Context app, @NonNull String dir, int exit, int distMeters,
                                      @NonNull String street, int remMeters, int remSeconds)
  {
    int prevStage = sLastStage;
    String preset = WatchTurnPrefs.preset(app);
    int stage = evaluateStep(dir, exit, distMeters, street, preset);
    if (stage == 0)
    {
      if (prevStage > 0 && sLastStage == 0)
      {
        int headsUp = WatchTurnPrefs.headsUpMeters(preset);
        if (headsUp > 0 && distMeters > headsUp)
        {
          handler().removeCallbacks(sAutoCancel);
          cancelNow(app);
        }
      }
      return;
    }
    postAlert(app, dir, exit, distMeters, street, remMeters, remSeconds, stage);
  }

  static int evaluateStep(@NonNull String dir, int exit, int distMeters, @NonNull String street,
                          @NonNull String preset)
  {
    String sig = stepSignature(dir, exit, street);
    boolean sameStep = sig.equals(sLastStepSig) && distMeters <= sMinDistMeters + 60;
    if (!sameStep)
    {
      sLastStepSig = sig;
      sLastStage = 0;
      sMinDistMeters = distMeters;
    }
    else
    {
      sMinDistMeters = Math.min(sMinDistMeters, distMeters);
    }
    int stage = evaluateStage(sLastStage, sameStep, distMeters, dir, exit, preset);
    if (stage > 0)
      sLastStage = stage;
    return stage;
  }

  static void resetTestState()
  {
    sLastStepSig = "";
    sLastStage = 0;
    sMinDistMeters = Integer.MAX_VALUE;
  }

  private static void postAlert(@NonNull Context app, @NonNull String dir, int exit, int distMeters,
                                @NonNull String street, int remMeters, int remSeconds, int stage)
  {
    sAppContext = app;
    NotificationManager nm = app.getSystemService(NotificationManager.class);
    if (nm == null)
      return;
    ensureChannel(nm);

    String arrowMode = WatchTurnPrefs.arrowMode(app);
    boolean urgent = stage >= 2;
    String action = maneuverAction(dir, exit, urgent);
    String title = formatAlertTitle(dir, exit, distMeters, stage, arrowMode, action);
    String remainingText = "";
    if (remMeters > 0 || remSeconds > 0)
    {
      int min = Math.max(1, Math.round(remSeconds / 60f));
      remainingText = RidesActivity.km(remMeters) + " (" + min + " min)";
    }
    String body = formatAlertBody(street, remainingText, action);

    Notification notif = new Notification.Builder(app, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_link)
        .setLargeIcon(renderManeuverTile(dir, exit, urgent))
        .setContentTitle(title)
        .setContentText(body)
        .setCategory(Notification.CATEGORY_MESSAGE)
        .setPriority(Notification.PRIORITY_HIGH)
        .setVibrate(new long[] {0, 1})
        .setVisibility(Notification.VISIBILITY_PUBLIC)
        .setOngoing(false)
        .setAutoCancel(true)
        .setOnlyAlertOnce(false)
        .build();

    try
    {
      nm.notify(NOTIF_ID, notif);
    }
    catch (SecurityException ignored)
    {
    }
    handler().removeCallbacks(sAutoCancel);
    handler().postDelayed(sAutoCancel, AUTO_CANCEL_MS);
  }

  private static void ensureChannel(@NonNull NotificationManager nm)
  {
    nm.deleteNotificationChannel("watch_turns");
    nm.deleteNotificationChannel("watch_turns_high");
    nm.deleteNotificationChannel("watch_turns_bridge");
    if (nm.getNotificationChannel(CHANNEL_ID) != null)
      return;
    NotificationChannel ch = new NotificationChannel(CHANNEL_ID, I18n.t("Smartwatch turn alerts"),
                                                     NotificationManager.IMPORTANCE_HIGH);
    ch.setSound(null, null);
    ch.enableVibration(true);
    ch.setVibrationPattern(new long[] {0, 1});
    ch.setShowBadge(false);
    ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
    nm.createNotificationChannel(ch);
  }

  private static void resetStageAndCancel(@NonNull Context app)
  {
    sLastStepSig = "";
    sLastStage = 0;
    sMinDistMeters = Integer.MAX_VALUE;
    handler().removeCallbacks(sAutoCancel);
    cancelNow(app);
  }

  private static void cancelNow(@NonNull Context app)
  {
    sAppContext = null;
    NotificationManager nm = app.getSystemService(NotificationManager.class);
    if (nm != null)
      nm.cancel(NOTIF_ID);
  }

  @NonNull
  private static Bitmap renderManeuverTile(@NonNull String dir, int exit, boolean actionStage)
  {
    int sz = 96;
    Bitmap bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888);
    Canvas c = new Canvas(bmp);
    Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    bg.setColor(actionStage ? 0xFF16A34A : 0xFF2FA36B);
    c.drawRoundRect(new RectF(0, 0, sz, sz), 22f, 22f, bg);

    Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    p.setStyle(Paint.Style.STROKE);
    p.setColor(Color.WHITE);
    p.setStrokeWidth(8f);
    p.setStrokeCap(Paint.Cap.ROUND);
    p.setStrokeJoin(Paint.Join.ROUND);

    Path path = new Path();
    if ("ROUNDABOUT".equals(dir))
    {
      c.drawCircle(48f, 50f, 21f, p);
      // Top-right exit arrow stub so even without an exit digit it reads unmistakably as a roundabout.
      path.moveTo(63f, 35f);
      path.lineTo(74f, 24f);
      path.moveTo(63f, 24f);
      path.lineTo(74f, 24f);
      path.lineTo(74f, 35f);
      c.drawPath(path, p);
      if (exit > 0)
      {
        Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        tp.setColor(Color.WHITE);
        tp.setTextSize(24f);
        tp.setTypeface(Typeface.DEFAULT_BOLD);
        tp.setTextAlign(Paint.Align.CENTER);
        c.drawText(String.valueOf(exit), 48f, 58f, tp);
      }
      return bmp;
    }
    if ("ARRIVE".equals(dir))
    {
      path.moveTo(28f, 76f);
      path.lineTo(28f, 20f);
      path.lineTo(70f, 20f);
      path.lineTo(60f, 34f);
      path.lineTo(70f, 48f);
      path.lineTo(28f, 48f);
      c.drawPath(path, p);
      return bmp;
    }
    if ("SHARP_LEFT".equals(dir))
    {
      path.moveTo(64f, 74f);
      path.lineTo(64f, 30f);
      path.lineTo(28f, 62f);
      path.moveTo(28f, 44f);
      path.lineTo(28f, 62f);
      path.lineTo(46f, 62f);
    }
    else if ("SHARP_RIGHT".equals(dir))
    {
      path.moveTo(32f, 74f);
      path.lineTo(32f, 30f);
      path.lineTo(68f, 62f);
      path.moveTo(50f, 62f);
      path.lineTo(68f, 62f);
      path.lineTo(68f, 44f);
    }
    else if ("LEFT".equals(dir))
    {
      path.moveTo(64f, 74f);
      path.lineTo(64f, 44f);
      path.lineTo(26f, 44f);
      path.moveTo(40f, 30f);
      path.lineTo(26f, 44f);
      path.lineTo(40f, 58f);
    }
    else if ("RIGHT".equals(dir))
    {
      path.moveTo(32f, 74f);
      path.lineTo(32f, 44f);
      path.lineTo(70f, 44f);
      path.moveTo(56f, 30f);
      path.lineTo(70f, 44f);
      path.lineTo(56f, 58f);
    }
    else if ("SLIGHT_LEFT".equals(dir))
    {
      path.moveTo(62f, 74f);
      path.lineTo(32f, 28f);
      path.moveTo(30f, 46f);
      path.lineTo(32f, 28f);
      path.lineTo(50f, 30f);
    }
    else if ("SLIGHT_RIGHT".equals(dir))
    {
      path.moveTo(34f, 74f);
      path.lineTo(64f, 28f);
      path.moveTo(46f, 30f);
      path.lineTo(64f, 28f);
      path.lineTo(66f, 46f);
    }
    else if ("UTURN_LEFT".equals(dir) || "UTURN_RIGHT".equals(dir))
    {
      boolean left = "UTURN_LEFT".equals(dir);
      float xStart = left ? 64f : 32f;
      float xEnd = left ? 32f : 64f;
      path.moveTo(xStart, 72f);
      path.lineTo(xStart, 38f);
      path.arcTo(new RectF(32f, 22f, 64f, 54f), left ? 0f : 180f, left ? -180f : 180f, false);
      path.lineTo(xEnd, 64f);
      path.moveTo(xEnd - 12f, 52f);
      path.lineTo(xEnd, 64f);
      path.lineTo(xEnd + 12f, 52f);
    }
    else
    {
      path.moveTo(48f, 76f);
      path.lineTo(48f, 24f);
      path.moveTo(34f, 38f);
      path.lineTo(48f, 24f);
      path.lineTo(62f, 38f);
    }
    c.drawPath(path, p);
    return bmp;
  }
}
