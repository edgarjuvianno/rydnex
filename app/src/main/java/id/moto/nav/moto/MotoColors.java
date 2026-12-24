package id.moto.nav.moto;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.widget.ImageView;
import androidx.annotation.NonNull;
import androidx.appcompat.widget.SwitchCompat;

public final class MotoColors
{
  public final int screen;
  public final int card;
  public final int background;
  public final int surfaceHigh;
  // A Back-style pill sitting directly on the screen colour, where surfaceHigh would vanish in light mode.
  public final int pill;
  public final int text;
  public final int textDim;
  public final int accent;
  public final int onAccent;
  public final int ok;
  public final int warn;
  public final int bad;
  public final int hudCard;
  public final int hudSolid;
  public final int hudStroke;
  public final int hudSubtle;
  public final int weatherBg;
  public final int weatherStroke;

  public final boolean dark;

  private MotoColors(boolean dark)
  {
    this.dark = dark;
    screen = dark ? 0xFF0B0F17 : 0xFFE8EEF5;
    card = dark ? 0xFF151A21 : 0xFFFFFFFF;
    background = dark ? 0xFF12161B : 0xFFEFF2F5;
    surfaceHigh = dark ? 0xFF1F252D : 0xFFDDE2E8;
    pill = dark ? 0xFF1F252D : 0xFFC9D0DA;
    text = dark ? 0xFFF8FAFC : 0xFF0B1220;
    textDim = dark ? 0xFF94A3B8 : 0xFF526075;
    accent = dark ? 0xFFF01826 : 0xFFD8101C;
    onAccent = 0xFFFFFFFF;
    ok = dark ? 0xFF3DDC84 : 0xFF00702A;
    warn = dark ? 0xFFFFB300 : 0xFF9A5B00;
    bad = dark ? 0xFFFF5252 : 0xFFC00000;
    hudCard = dark ? 0xE80F141C : 0xECFFFFFF;
    hudSolid = dark ? 0xFF111722 : 0xFFFFFFFF;
    hudStroke = dark ? 0x1FFFFFFF : 0x180F172A;
    hudSubtle = dark ? 0xC81E293B : 0xF2F1F5F9;
    weatherBg = dark ? 0x471E3A8A : 0xF2EFF6FF;
    weatherStroke = dark ? 0x3860A5FA : 0x262563EB;
  }

  @NonNull
  public static MotoColors of(@NonNull Context context)
  {
    MotoThemeSwitcher.ensureInit(context);
    return new MotoColors(MotoThemeSwitcher.isDark());
  }

  @NonNull
  public static GradientDrawable oval(int color)
  {
    GradientDrawable d = new GradientDrawable();
    d.setShape(GradientDrawable.OVAL);
    d.setColor(color);
    return d;
  }

  /// The 44 dp (scaled) round back button every screen header starts with.
  @NonNull
  public static ImageView backButton(@NonNull Context context, int bg, int fg, @NonNull View.OnClickListener onBack)
  {
    // An icon rather than the "←" glyph, whose font metrics put it off centre.
    int pad = MotoUiScale.dp(context, 9);
    ImageView b = new ImageView(context);
    b.setImageResource(id.moto.nav.R.drawable.ic_moto_back);
    b.setColorFilter(fg);
    b.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
    b.setPadding(pad, pad, pad, pad);
    b.setContentDescription(MotoI18n.t("Back"));
    b.setBackground(rounded(bg, MotoUiScale.dp(context, 22)));
    b.setOnClickListener(onBack);
    return b;
  }

  /// Layout params for backButton() in a horizontal header.
  @NonNull
  public static android.widget.LinearLayout.LayoutParams backParams(@NonNull Context context)
  {
    int size = MotoUiScale.dp(context, 44);
    return new android.widget.LinearLayout.LayoutParams(size, size);
  }

  /// Styles a SwitchCompat to match the active primary accent colour.
  public static void styleSwitch(@NonNull SwitchCompat sw, @NonNull MotoColors c)
  {
    int[][] states = new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}};
    int thumbUnchecked = c.dark ? 0xFFE2E6ED : 0xFFFFFFFF;
    int trackChecked = (c.accent & 0x00FFFFFF) | 0x73000000;
    int trackUnchecked = (c.textDim & 0x00FFFFFF) | 0x4D000000;
    sw.setThumbTintList(new ColorStateList(states, new int[]{c.accent, thumbUnchecked}));
    sw.setTrackTintList(new ColorStateList(states, new int[]{trackChecked, trackUnchecked}));
  }

  @NonNull
  public static GradientDrawable rounded(int color, float radius)
  {
    GradientDrawable d = new GradientDrawable();
    d.setShape(GradientDrawable.RECTANGLE);
    d.setCornerRadius(radius);
    d.setColor(color);
    return d;
  }

  /// Translucent HUD surface (c.hudCard fill + 1dp c.hudStroke border) with scaled radiusDp.
  @NonNull
  public static GradientDrawable hudSurface(@NonNull Context context, @NonNull MotoColors c, float radiusDp)
  {
    GradientDrawable d = new GradientDrawable();
    d.setShape(GradientDrawable.RECTANGLE);
    d.setCornerRadius(MotoUiScale.dp(context, radiusDp));
    d.setColor(c.hudCard);
    d.setStroke(Math.max(1, MotoUiScale.dp(context, 1.0f)), c.hudStroke);
    return d;
  }

  /// Solid HUD panel/card surface (c.hudSolid fill + 1dp c.hudStroke border) with scaled radiusDp.
  @NonNull
  public static GradientDrawable hudSolidSurface(@NonNull Context context, @NonNull MotoColors c, float radiusDp)
  {
    GradientDrawable d = new GradientDrawable();
    d.setShape(GradientDrawable.RECTANGLE);
    d.setCornerRadius(MotoUiScale.dp(context, radiusDp));
    d.setColor(c.hudSolid);
    d.setStroke(Math.max(1, MotoUiScale.dp(context, 1.0f)), c.hudStroke);
    return d;
  }

  public static void applyRoundOutline(@NonNull View v, float radiusDp)
  {
    v.setOutlineProvider(new android.view.ViewOutlineProvider() {
      @Override
      public void getOutline(View view, android.graphics.Outline outline)
      {
        float r = MotoUiScale.dp(view.getContext(), radiusDp);
        outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), r);
      }
    });
    v.setClipToOutline(true);
  }

  /// Elevated circular floating map button using MotoColors tokens + opaque rim stroke when inactive.
  @NonNull
  public static GradientDrawable mapFab(@NonNull Context context, @NonNull MotoColors c, boolean activeFill)
  {
    GradientDrawable d = new GradientDrawable();
    d.setShape(GradientDrawable.OVAL);
    d.setColor(activeFill ? c.accent : (c.dark ? 0xFF1F2630 : 0xFFFFFFFF));
    if (!activeFill)
    {
      int strokePx = Math.max(1, MotoUiScale.dp(context, 1.0f));
      d.setStroke(strokePx, c.dark ? 0xFF323C4B : 0xFFDADCE0);
    }
    return d;
  }

  /// Elevated pill floating map button (e.g. "+ Stop", "Re-centre") using MotoColors tokens + opaque rim stroke.
  @NonNull
  public static GradientDrawable mapFabPill(@NonNull Context context, @NonNull MotoColors c, boolean activeFill,
                                            float radiusPx)
  {
    GradientDrawable d = new GradientDrawable();
    d.setShape(GradientDrawable.RECTANGLE);
    d.setCornerRadius(radiusPx);
    d.setColor(activeFill ? c.accent : (c.dark ? 0xFF1F2630 : 0xFFFFFFFF));
    if (!activeFill)
    {
      int strokePx = Math.max(1, MotoUiScale.dp(context, 1.0f));
      d.setStroke(strokePx, c.dark ? 0xFF323C4B : 0xFFDADCE0);
    }
    return d;
  }

  public static void applyOvalOutline(@NonNull View v)
  {
    v.setOutlineProvider(new android.view.ViewOutlineProvider() {
      @Override
      public void getOutline(View view, android.graphics.Outline outline)
      {
        outline.setOval(0, 0, view.getWidth(), view.getHeight());
      }
    });
  }

  public static void applyPillOutline(@NonNull View v)
  {
    v.setOutlineProvider(new android.view.ViewOutlineProvider() {
      @Override
      public void getOutline(View view, android.graphics.Outline outline)
      {
        outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), view.getHeight() / 2f);
      }
    });
  }
}
