package id.moto.link;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.location.Location;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.ImageView;
import android.widget.Switch;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;

/// Option C Cockpit Design System tokens, theme persistence (Auto/Light/Dark), and crisp vector helpers.
final class LinkTheme
{
  static final String PREFS = "link_ui";
  static final String KEY_MODE = "theme_mode";
  static final String MODE_AUTO = "auto";
  static final String MODE_LIGHT = "light";
  static final String MODE_DARK = "dark";

  final boolean dark;
  final int bg;
  final int card;
  final int subtle;
  final int stroke;
  final int text;
  final int dim;
  final int accent;
  final int ok;
  final int warn;

  private LinkTheme(boolean dark)
  {
    this.dark = dark;
    if (dark)
    {
      bg = 0xFF0D131A;
      card = 0xFF151E29;
      subtle = 0xFF1C2735;
      stroke = 0xFF273548;
      text = 0xFFF3F6FA;
      dim = 0xFF94A3B8;
      accent = 0xFFE53935;
      ok = 0xFF22C55E;
      warn = 0xFFF59E0B;
    }
    else
    {
      bg = 0xFFF1F5F9;
      card = 0xFFFFFFFF;
      subtle = 0xFFE8EEF5;
      stroke = 0xFFDCE3EC;
      text = 0xFF0F172A;
      dim = 0xFF64748B;
      accent = 0xFFD81B27;
      ok = 0xFF15803D;
      warn = 0xFFB45309;
    }
  }

  @NonNull
  static LinkTheme of(@NonNull Context ctx)
  {
    return new LinkTheme(isDark(ctx));
  }

  @NonNull
  static String getMode(@NonNull Context ctx)
  {
    String m = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_MODE, MODE_AUTO);
    if (MODE_LIGHT.equals(m) || MODE_DARK.equals(m))
      return m;
    return MODE_AUTO;
  }

  static void setMode(@NonNull Context ctx, @NonNull String mode)
  {
    String normalized = MODE_LIGHT.equals(mode) || MODE_DARK.equals(mode) ? mode : MODE_AUTO;
    ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_MODE, normalized).apply();
  }

  static boolean isDark(@NonNull Context ctx)
  {
    String mode = getMode(ctx);
    if (MODE_DARK.equals(mode))
      return true;
    if (MODE_LIGHT.equals(mode))
      return false;
    return (ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
        == Configuration.UI_MODE_NIGHT_YES;
  }

  void applyWindow(@NonNull Activity activity)
  {
    applyWindow(activity, bg);
  }

  void applyWindow(@NonNull Activity activity, int bottomBarColor)
  {
    Window w = activity.getWindow();
    if (w == null)
      return;
    w.getDecorView().setBackgroundColor(bg);
    w.setStatusBarColor(bg);
    w.setNavigationBarColor(bottomBarColor);
    WindowInsetsControllerCompat ic = WindowCompat.getInsetsController(w, w.getDecorView());
    ic.setAppearanceLightStatusBars(!dark);
    ic.setAppearanceLightNavigationBars(!dark);
  }

  static int dp(@NonNull Context ctx, int v)
  {
    return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, ctx.getResources().getDisplayMetrics()));
  }

  static float dp(@NonNull Context ctx, float v)
  {
    return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, ctx.getResources().getDisplayMetrics());
  }

  @NonNull
  static GradientDrawable rounded(int fill, int strokePx, int strokeColor, float radiusPx)
  {
    GradientDrawable d = new GradientDrawable();
    d.setColor(fill);
    d.setCornerRadius(radiusPx);
    if (strokePx > 0)
      d.setStroke(strokePx, strokeColor);
    return d;
  }

  @NonNull
  GradientDrawable cardBg(@NonNull Context ctx)
  {
    return rounded(card, Math.max(1, dp(ctx, 1)), stroke, dp(ctx, 18f));
  }

  @NonNull
  StateListDrawable pressableCardBg(@NonNull Context ctx)
  {
    int sPx = Math.max(1, dp(ctx, 1));
    float r = dp(ctx, 18f);
    StateListDrawable d = new StateListDrawable();
    d.addState(new int[] {android.R.attr.state_pressed}, rounded(subtle, sPx, stroke, r));
    d.addState(new int[0], rounded(card, sPx, stroke, r));
    return d;
  }

  @NonNull
  GradientDrawable recessedBg(@NonNull Context ctx, float radiusDp)
  {
    return rounded(bg, Math.max(1, dp(ctx, 1)), stroke, dp(ctx, radiusDp));
  }

  static void setTextSize(@NonNull TextView tv, float sp)
  {
    float fs = tv.getResources().getConfiguration().fontScale;
    float eff = fs < 1f ? Math.max(0.94f, 0.65f + 0.35f * fs) : Math.min(fs, 1.25f);
    tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, sp * eff);
  }

  @NonNull
  TextView button(@NonNull Context ctx, @NonNull String label, boolean primary, @Nullable Runnable onClick)
  {
    TextView b = new TextView(ctx);
    b.setText(label);
    setTextSize(b, 15.5f);
    b.setTypeface(Typeface.DEFAULT_BOLD);
    b.setTextColor(primary ? 0xFFFFFFFF : text);
    b.setGravity(Gravity.CENTER);
    b.setMinHeight(dp(ctx, 48));
    b.setPadding(dp(ctx, 16), dp(ctx, 10), dp(ctx, 16), dp(ctx, 10));
    int sPx = Math.max(1, dp(ctx, 1));
    float r = dp(ctx, 14f);
    b.setBackground(primary ? rounded(accent, 0, 0, r) : rounded(subtle, sPx, stroke, r));
    if (onClick != null)
      b.setOnClickListener(v -> onClick.run());
    return b;
  }

  @NonNull
  ImageView backButton(@NonNull Context ctx, @NonNull Runnable onBack)
  {
    ImageView b = new ImageView(ctx);
    int pad = dp(ctx, 10);
    b.setPadding(pad, pad, pad, pad);
    b.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
    b.setImageDrawable(new BackArrowDrawable(ctx, text));
    b.setContentDescription(I18n.t("Back"));
    int sPx = Math.max(1, dp(ctx, 1));
    b.setBackground(rounded(subtle, sPx, stroke, dp(ctx, 21f)));
    b.setOnClickListener(v -> onBack.run());
    return b;
  }

  @NonNull
  Switch toggle(@NonNull Context ctx)
  {
    Switch sw = new Switch(ctx);
    int trackW = dp(ctx, 44);
    int trackH = dp(ctx, 24);

    StateListDrawable track = new StateListDrawable();
    track.addState(new int[] {android.R.attr.state_checked}, rounded(accent, 0, 0, trackH / 2f));
    track.addState(new int[0], rounded(subtle, Math.max(1, dp(ctx, 1)), stroke, trackH / 2f));
    sw.setTrackDrawable(track);

    GradientDrawable thumb = new GradientDrawable();
    thumb.setShape(GradientDrawable.OVAL);
    thumb.setSize(trackH, trackH);
    thumb.setColor(0xFFFFFFFF);
    thumb.setStroke(dp(ctx, 3), 0x00000000);
    sw.setThumbDrawable(thumb);
    sw.setSwitchMinWidth(trackW);
    sw.setThumbTextPadding(0);
    sw.setPadding(0, 0, 0, 0);
    sw.setShowText(false);
    return sw;
  }

  static void navigateBack(@NonNull Activity a)
  {
    if (a.isTaskRoot())
      a.startActivity(new Intent(a, MainActivity.class)
                          .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
    a.finish();
  }

  @NonNull
  static Drawable tabIcon(@NonNull Context ctx, int kind, int color)
  {
    return new TabIconDrawable(ctx, kind, color);
  }

  @NonNull
  static Drawable noteIcon(@NonNull Context ctx, boolean hasText, boolean hasPhoto, int color)
  {
    return new NoteIconDrawable(ctx, hasText, hasPhoto, color);
  }

  @NonNull
  static Drawable expandIcon(@NonNull Context ctx, int color)
  {
    return new ExpandIconDrawable(ctx, color);
  }

  @NonNull
  static Drawable recenterIcon(@NonNull Context ctx, int color)
  {
    return new RecenterIconDrawable(ctx, color);
  }

  private static final class BackArrowDrawable extends Drawable
  {
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mPath = new Path();

    BackArrowDrawable(@NonNull Context ctx, int color)
    {
      mPaint.setStyle(Paint.Style.STROKE);
      mPaint.setStrokeWidth(dp(ctx, 2f));
      mPaint.setStrokeCap(Paint.Cap.ROUND);
      mPaint.setStrokeJoin(Paint.Join.ROUND);
      mPaint.setColor(color);
    }

    @Override
    public void draw(@NonNull Canvas canvas)
    {
      Rect b = getBounds();
      float w = b.width();
      float h = b.height();
      if (w <= 0f || h <= 0f)
        return;
      float cy = b.top + h * 0.5f;
      float xL = b.left + w * 0.18f;
      float xR = b.left + w * 0.82f;
      float arm = h * 0.28f;
      mPath.reset();
      mPath.moveTo(xR, cy);
      mPath.lineTo(xL, cy);
      mPath.moveTo(xL + arm, cy - arm);
      mPath.lineTo(xL, cy);
      mPath.lineTo(xL + arm, cy + arm);
      canvas.drawPath(mPath, mPaint);
    }

    @Override
    public void setAlpha(int alpha)
    {
      mPaint.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter)
    {
      mPaint.setColorFilter(colorFilter);
    }

    @Override
    public int getOpacity()
    {
      return PixelFormat.TRANSLUCENT;
    }
  }

  private static final class TabIconDrawable extends Drawable
  {
    private final int mKind;
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mPath = new Path();
    private final RectF mRect = new RectF();

    TabIconDrawable(@NonNull Context ctx, int kind, int color)
    {
      mKind = kind;
      mPaint.setStyle(Paint.Style.STROKE);
      mPaint.setStrokeWidth(dp(ctx, 1.9f));
      mPaint.setStrokeCap(Paint.Cap.ROUND);
      mPaint.setStrokeJoin(Paint.Join.ROUND);
      mPaint.setColor(color);
    }

    @Override
    public void draw(@NonNull Canvas canvas)
    {
      Rect b = getBounds();
      float w = b.width();
      float h = b.height();
      if (w <= 0f || h <= 0f)
        return;
      float l = b.left;
      float t = b.top;
      mPath.reset();
      if (mKind == 0)
      {
        // Home / garage outline
        mPath.moveTo(l + w * 0.14f, t + h * 0.46f);
        mPath.lineTo(l + w * 0.50f, t + h * 0.14f);
        mPath.lineTo(l + w * 0.86f, t + h * 0.46f);
        mPath.moveTo(l + w * 0.24f, t + h * 0.40f);
        mPath.lineTo(l + w * 0.24f, t + h * 0.86f);
        mPath.lineTo(l + w * 0.76f, t + h * 0.86f);
        mPath.lineTo(l + w * 0.76f, t + h * 0.40f);
        canvas.drawPath(mPath, mPaint);
      }
      else if (mKind == 1)
      {
        // Rides pulse / route
        mPath.moveTo(l + w * 0.10f, t + h * 0.56f);
        mPath.lineTo(l + w * 0.30f, t + h * 0.56f);
        mPath.lineTo(l + w * 0.42f, t + h * 0.22f);
        mPath.lineTo(l + w * 0.58f, t + h * 0.80f);
        mPath.lineTo(l + w * 0.70f, t + h * 0.44f);
        mPath.lineTo(l + w * 0.90f, t + h * 0.44f);
        canvas.drawPath(mPath, mPaint);
      }
      else
      {
        // Connected 8-tooth gear cog polygon + inner center hole
        float cx = l + w * 0.5f;
        float cy = t + h * 0.5f;
        float rRoot = w * 0.29f;
        float rTip = w * 0.40f;
        float rHole = w * 0.13f;
        double step = Math.PI / 4.0;
        double dt = 0.16;
        double dr = 0.26;
        for (int i = 0; i < 8; i++)
        {
          double a = i * step;
          float x0 = cx + (float) Math.cos(a - dr) * rRoot;
          float y0 = cy + (float) Math.sin(a - dr) * rRoot;
          float x1 = cx + (float) Math.cos(a - dt) * rTip;
          float y1 = cy + (float) Math.sin(a - dt) * rTip;
          float x2 = cx + (float) Math.cos(a + dt) * rTip;
          float y2 = cy + (float) Math.sin(a + dt) * rTip;
          float x3 = cx + (float) Math.cos(a + dr) * rRoot;
          float y3 = cy + (float) Math.sin(a + dr) * rRoot;
          if (i == 0)
            mPath.moveTo(x0, y0);
          else
            mPath.lineTo(x0, y0);
          mPath.lineTo(x1, y1);
          mPath.lineTo(x2, y2);
          mPath.lineTo(x3, y3);
        }
        mPath.close();
        canvas.drawPath(mPath, mPaint);
        canvas.drawCircle(cx, cy, rHole, mPaint);
      }
    }

    @Override
    public void setAlpha(int alpha)
    {
      mPaint.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter)
    {
      mPaint.setColorFilter(colorFilter);
    }

    @Override
    public int getOpacity()
    {
      return PixelFormat.TRANSLUCENT;
    }
  }

  private static final class NoteIconDrawable extends Drawable
  {
    private final boolean mHasText;
    private final boolean mHasPhoto;
    private final int mWidthPx;
    private final int mHeightPx;
    private final float mCornerPx;
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mPath = new Path();
    private final RectF mRect = new RectF();

    NoteIconDrawable(@NonNull Context ctx, boolean hasText, boolean hasPhoto, int color)
    {
      mHasText = hasText;
      mHasPhoto = hasPhoto;
      mWidthPx = dp(ctx, (hasText && hasPhoto) ? 30 : 20);
      mHeightPx = dp(ctx, 20);
      mCornerPx = dp(ctx, 2.5f);
      mPaint.setStyle(Paint.Style.STROKE);
      mPaint.setStrokeWidth(dp(ctx, 1.7f));
      mPaint.setStrokeCap(Paint.Cap.ROUND);
      mPaint.setStrokeJoin(Paint.Join.ROUND);
      mPaint.setColor(color);
    }

    @Override
    public int getIntrinsicWidth()
    {
      return mWidthPx;
    }

    @Override
    public int getIntrinsicHeight()
    {
      return mHeightPx;
    }

    @Override
    public void draw(@NonNull Canvas canvas)
    {
      Rect b = getBounds();
      float l = b.left;
      float t = b.top;
      float w = b.width() > 0 ? b.width() : mWidthPx;
      float h = b.height() > 0 ? b.height() : mHeightPx;

      if (mHasText && mHasPhoto)
      {
        // Dual side-by-side: Notepad (left 0..0.43w) + Camera (right 0.50w..0.96w)
        drawNotepad(canvas, l + w * 0.04f, t + h * 0.12f, w * 0.40f, h * 0.76f, true);
        drawCamera(canvas, l + w * 0.50f, t + h * 0.16f, w * 0.46f, h * 0.68f);
      }
      else if (!mHasText && mHasPhoto)
      {
        drawCamera(canvas, l + w * 0.10f, t + h * 0.16f, w * 0.80f, h * 0.68f);
      }
      else if (mHasText)
      {
        drawNotepad(canvas, l + w * 0.16f, t + h * 0.12f, w * 0.68f, h * 0.76f, true);
      }
      else
      {
        drawNotepad(canvas, l + w * 0.16f, t + h * 0.12f, w * 0.68f, h * 0.76f, false);
      }
    }

    private void drawNotepad(Canvas canvas, float x, float y, float w, float h, boolean lines)
    {
      mRect.set(x, y, x + w, y + h);
      canvas.drawRoundRect(mRect, mCornerPx, mCornerPx, mPaint);
      mPath.reset();
      if (lines)
      {
        mPath.moveTo(x + w * 0.24f, y + h * 0.30f);
        mPath.lineTo(x + w * 0.76f, y + h * 0.30f);
        mPath.moveTo(x + w * 0.24f, y + h * 0.52f);
        mPath.lineTo(x + w * 0.76f, y + h * 0.52f);
        mPath.moveTo(x + w * 0.24f, y + h * 0.74f);
        mPath.lineTo(x + w * 0.58f, y + h * 0.74f);
      }
      else
      {
        float cx = x + w * 0.5f;
        float cy = y + h * 0.5f;
        float r = Math.min(w, h) * 0.24f;
        mPath.moveTo(cx - r, cy);
        mPath.lineTo(cx + r, cy);
        mPath.moveTo(cx, cy - r);
        mPath.lineTo(cx, cy + r);
      }
      canvas.drawPath(mPath, mPaint);
    }

    private void drawCamera(Canvas canvas, float x, float y, float w, float h)
    {
      mRect.set(x, y + h * 0.18f, x + w, y + h);
      canvas.drawRoundRect(mRect, mCornerPx, mCornerPx, mPaint);
      mPath.reset();
      mPath.moveTo(x + w * 0.28f, y + h * 0.18f);
      mPath.lineTo(x + w * 0.36f, y);
      mPath.lineTo(x + w * 0.64f, y);
      mPath.lineTo(x + w * 0.72f, y + h * 0.18f);
      canvas.drawPath(mPath, mPaint);
      canvas.drawCircle(x + w * 0.5f, y + h * 0.59f, Math.min(w, h) * 0.20f, mPaint);
    }

    @Override
    public void setAlpha(int alpha)
    {
      mPaint.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter)
    {
      mPaint.setColorFilter(colorFilter);
    }

    @Override
    public int getOpacity()
    {
      return PixelFormat.TRANSLUCENT;
    }
  }

  private static final class ExpandIconDrawable extends Drawable
  {
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mPath = new Path();

    ExpandIconDrawable(@NonNull Context ctx, int color)
    {
      mPaint.setStyle(Paint.Style.STROKE);
      mPaint.setStrokeWidth(dp(ctx, 1.8f));
      mPaint.setStrokeCap(Paint.Cap.ROUND);
      mPaint.setStrokeJoin(Paint.Join.ROUND);
      mPaint.setColor(color);
    }

    @Override
    public void draw(@NonNull Canvas canvas)
    {
      Rect b = getBounds();
      float w = b.width();
      float h = b.height();
      if (w <= 0f || h <= 0f)
        return;
      float pad = w * 0.16f;
      float x0 = b.left + pad;
      float y0 = b.top + pad;
      float x1 = b.left + w - pad;
      float y1 = b.top + h - pad;
      float arm = (x1 - x0) * 0.36f;
      float gap = (x1 - x0) * 0.14f;
      float cx = b.left + w * 0.5f;
      float cy = b.top + h * 0.5f;
      mPath.reset();
      mPath.moveTo(cx + gap, cy - gap);
      mPath.lineTo(x1, y0);
      mPath.moveTo(x1 - arm, y0);
      mPath.lineTo(x1, y0);
      mPath.lineTo(x1, y0 + arm);
      mPath.moveTo(cx - gap, cy + gap);
      mPath.lineTo(x0, y1);
      mPath.moveTo(x0 + arm, y1);
      mPath.lineTo(x0, y1);
      mPath.lineTo(x0, y1 - arm);
      canvas.drawPath(mPath, mPaint);
    }

    @Override
    public void setAlpha(int alpha)
    {
      mPaint.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter)
    {
      mPaint.setColorFilter(colorFilter);
    }

    @Override
    public int getOpacity()
    {
      return PixelFormat.TRANSLUCENT;
    }
  }

  private static final class RecenterIconDrawable extends Drawable
  {
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mPath = new Path();

    RecenterIconDrawable(@NonNull Context ctx, int color)
    {
      mPaint.setStyle(Paint.Style.STROKE);
      mPaint.setStrokeWidth(dp(ctx, 1.9f));
      mPaint.setStrokeCap(Paint.Cap.ROUND);
      mPaint.setColor(color);
    }

    @Override
    public void draw(@NonNull Canvas canvas)
    {
      Rect b = getBounds();
      float w = b.width();
      float h = b.height();
      if (w <= 0f || h <= 0f)
        return;
      float cx = b.left + w * 0.5f;
      float cy = b.top + h * 0.5f;
      float r = Math.min(w, h) * 0.28f;
      float tick = Math.min(w, h) * 0.42f;
      canvas.drawCircle(cx, cy, r, mPaint);
      mPath.reset();
      mPath.moveTo(cx, cy - tick);
      mPath.lineTo(cx, cy - r * 0.7f);
      mPath.moveTo(cx, cy + r * 0.7f);
      mPath.lineTo(cx, cy + tick);
      mPath.moveTo(cx - tick, cy);
      mPath.lineTo(cx - r * 0.7f, cy);
      mPath.moveTo(cx + r * 0.7f, cy);
      mPath.lineTo(cx + tick, cy);
      canvas.drawPath(mPath, mPaint);
    }

    @Override
    public void setAlpha(int alpha)
    {
      mPaint.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter)
    {
      mPaint.setColorFilter(colorFilter);
    }

    @Override
    public int getOpacity()
    {
      return PixelFormat.TRANSLUCENT;
    }
  }
}
