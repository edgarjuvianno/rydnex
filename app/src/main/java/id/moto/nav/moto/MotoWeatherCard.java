package id.moto.nav.moto;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.TypefaceSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import id.moto.nav.R;
import id.moto.link.protocol.Forecast;
import id.moto.link.protocol.Messages;
import java.util.Locale;

// The phone's forecast as a tappable tile (spec home-cards-merged.html), one look inside the speed card and the
// direction card: sky icon, temperature, "condition" over the rain line, and a › circle, on a sky gradient for the
// condition and day / night with a solid border. White on sky in light and dark themes. Tap opens the forecast panel.
final class MotoWeatherCard extends FrameLayout
{
  /// From this chance of rain an hour counts as likely rain: "Rain from", the highlighted panel hour.
  static final int kRainPop = 40;
  private static final int kRadius = 14;

  private final ImageView mSky;
  private final LinearLayout mRow;
  private final TextView mTemp;
  private final TextView mLine1;
  private final TextView mLine2;
  private final ImageView mChevron;
  /// Loading placeholder; replaces the row.
  private final LinearLayout mState;
  private final View mBar1;
  private final View mBar2;
  private final View mBar3;
  private final TextView mLoadingText;
  @NonNull
  private MotoColors mColors;
  @Nullable
  private Messages.Weather mLastWeather;
  private boolean mLastDay = true;
  @Nullable
  private String mLastAge;

  MotoWeatherCard(@NonNull Context context)
  {
    super(context);
    mColors = MotoColors.of(context);
    MotoColors.applyRoundOutline(this, kRadius);

    mRow = new LinearLayout(context);
    mRow.setOrientation(LinearLayout.HORIZONTAL);
    mRow.setGravity(Gravity.CENTER_VERTICAL);
    mRow.setPadding(dp(8), 0, dp(6), 0);
    mSky = new ImageView(context);
    mSky.setScaleType(ImageView.ScaleType.FIT_CENTER);
    mRow.addView(mSky, new LinearLayout.LayoutParams(dp(26), dp(26)));
    mTemp = text(19f);
    mTemp.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    mTemp.setIncludeFontPadding(false);
    LinearLayout.LayoutParams tempLp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    tempLp.leftMargin = dp(5);
    mRow.addView(mTemp, tempLp);
    LinearLayout col = new LinearLayout(context);
    col.setOrientation(LinearLayout.VERTICAL);
    mLine1 = text(11.5f);
    mLine1.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    mLine1.setIncludeFontPadding(false);
    col.addView(mLine1);
    mLine2 = text(10.5f);
    mLine2.setIncludeFontPadding(false);
    mLine2.setCompoundDrawablePadding(dp(3));
    // Shrinks smoothly before truncating long rain forecast strings ("Raining now", etc.), floor >= 10sp.
    mLine2.setSingleLine(false);
    mLine2.setMaxLines(1);
    mLine2.setHorizontallyScrolling(false);
    int minSp = Math.max(8, Math.round(MotoUiScale.minSp(context, 10f)));
    int maxSp = Math.max(minSp + 1, Math.round(MotoUiScale.sp(context, 11.5f)));
    androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
        mLine2, minSp, maxSp, 1, TypedValue.COMPLEX_UNIT_SP);
    col.addView(mLine2, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(16)));
    LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    colLp.leftMargin = dp(6);
    colLp.rightMargin = dp(4);
    mRow.addView(col, colLp);
    ImageView chevron = new ImageView(context);
    chevron.setImageResource(R.drawable.ic_moto_chevron);
    chevron.setPadding(dp(3), dp(3), dp(3), dp(3));
    mChevron = chevron;
    mRow.addView(chevron, new LinearLayout.LayoutParams(dp(20), dp(20)));
    addView(mRow, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

    mState = new LinearLayout(context);
    mState.setOrientation(LinearLayout.HORIZONTAL);
    mState.setGravity(Gravity.CENTER_VERTICAL);
    mState.setPadding(dp(9), 0, dp(9), 0);
    mBar1 = new View(context);
    mState.addView(mBar1, new LinearLayout.LayoutParams(dp(22), dp(16)));
    LinearLayout bars = new LinearLayout(context);
    bars.setOrientation(LinearLayout.VERTICAL);
    mBar2 = new View(context);
    bars.addView(mBar2, new LinearLayout.LayoutParams(dp(48), dp(7)));
    mBar3 = new View(context);
    LinearLayout.LayoutParams bar3Lp = new LinearLayout.LayoutParams(dp(32), dp(6));
    bar3Lp.topMargin = dp(5);
    bars.addView(mBar3, bar3Lp);
    LinearLayout.LayoutParams barsLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    barsLp.leftMargin = dp(8);
    mState.addView(bars, barsLp);
    mLoadingText = text(11f);
    mLoadingText.setText(MotoI18n.t("Getting weather…"));
    mState.addView(mLoadingText);
    mState.setVisibility(GONE);
    addView(mState, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    setColors(mColors);
  }

  void setColors(@NonNull MotoColors c)
  {
    mColors = c;
    setBackground(weatherSurface(c));
    mTemp.setTextColor(c.text);
    mLine1.setTextColor(c.text);
    int rainTint = rainTextColor(c);
    mLine2.setTextColor(rainTint);
    mChevron.setColorFilter(c.textDim);
    mChevron.setBackground(MotoColors.oval(c.dark ? 0x26FFFFFF : 0x140F172A));
    mBar1.setBackground(MotoColors.rounded(c.dark ? 0x2993C5FD : 0x242563EB, dp(5)));
    mBar2.setBackground(MotoColors.rounded(c.dark ? 0x2993C5FD : 0x242563EB, dp(4)));
    mBar3.setBackground(MotoColors.rounded(c.dark ? 0x1A93C5FD : 0x172563EB, dp(4)));
    mLoadingText.setTextColor(c.textDim);
    if (mLastWeather != null && !isLoading())
      applyDropDrawable(rainTint);
  }

  private static int rainTextColor(@NonNull MotoColors c)
  {
    return c.dark ? 0xFF93C5FD : 0xFF2563EB;
  }

  @NonNull
  private GradientDrawable weatherSurface(@NonNull MotoColors c)
  {
    GradientDrawable g = new GradientDrawable();
    g.setShape(GradientDrawable.RECTANGLE);
    g.setCornerRadius(dp(kRadius));
    g.setColor(c.weatherBg);
    g.setStroke(Math.max(1, dp(1)), c.weatherStroke);
    return g;
  }

  private void applyDropDrawable(int tint)
  {
    Drawable drop = getContext().getDrawable(R.drawable.ic_moto_drop);
    if (drop != null)
    {
      drop = drop.mutate();
      drop.setTint(tint);
      drop.setBounds(0, 0, dp(12), dp(12));
    }
    mLine2.setCompoundDrawablesRelative(drop, null, null, null);
  }

  private int dp(float v)
  {
    return MotoUiScale.dp(getContext(), v);
  }

  @NonNull
  private TextView text(float sp)
  {
    TextView t = new TextView(getContext());
    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, MotoUiScale.sp(getContext(), sp));
    t.setTextColor(Color.WHITE);
    t.setSingleLine(true);
    t.setEllipsize(TextUtils.TruncateAt.END);
    return t;
  }

  static int rainColor(@NonNull MotoColors c)
  {
    return Color.luminance(c.card) < 0.5f ? 0xFF5EA2FF : 0xFF1E63C8;
  }

  /// @param age e.g. "3h" when the forecast is over an hour old, else null.
  void render(@NonNull Messages.Weather w, boolean day, @Nullable String age)
  {
    mLastWeather = w;
    mLastDay = day;
    mLastAge = age;
    showLoading(false);
    boolean wet = wetNow(w);
    mSky.setImageResource(icon(w.code, wet, day));
    setBackground(weatherSurface(mColors));
    mTemp.setText(w.temp + "°");
    mTemp.setTextColor(mColors.text);
    String cond = MotoI18n.t(Forecast.name(w.code));
    mLine1.setText(age == null ? cond : cond + " · " + age);
    mLine1.setTextColor(mColors.text);
    // The " · 40%" tail is for the forecast panel; the tile is too narrow for it.
    CharSequence rain = rainLine(w);
    int dot = rain.toString().indexOf(" · ");
    String head = (dot > 0 ? rain.subSequence(0, dot) : rain).toString();
    mLine2.setText(head.equals(MotoI18n.t("Low chance of rain")) ? MotoI18n.t("Low rain chance") : head);
    int rainTint = rainTextColor(mColors);
    mLine2.setTextColor(rainTint);
    applyDropDrawable(rainTint);
  }

  /// Phone linked, first forecast not in yet: placeholder, not tappable.
  void renderLoading()
  {
    showLoading(true);
    setBackground(weatherSurface(mColors));
  }

  boolean isLoading()
  {
    return mState.getVisibility() == VISIBLE;
  }

  private void showLoading(boolean loading)
  {
    mState.setVisibility(loading ? VISIBLE : GONE);
    mRow.setVisibility(loading ? GONE : VISIBLE);
    mChevron.setVisibility(loading ? GONE : VISIBLE);
  }

  static boolean wetNow(@NonNull Messages.Weather w)
  {
    return !w.hours.isEmpty() && Forecast.isWet(w.hours.get(0));
  }

  @NonNull
  static String range(@NonNull Messages.Weather w)
  {
    return w.hi == Integer.MIN_VALUE ? "" : "H " + w.hi + "°  ·  L " + w.lo + "°";
  }

  @NonNull
  static CharSequence rainLine(@NonNull Messages.Weather w)
  {
    boolean wetNow = wetNow(w);
    String head;
    String tail = null;
    if (wetNow)
    {
      head = MotoI18n.t("Raining now");
      for (Messages.Weather.Hour h : w.hours)
        if (!Forecast.isWet(h))
        {
          tail = String.format(Locale.ROOT, "stops ~%02d:00", h.hour);
          break;
        }
    }
    else
    {
      // Same threshold as the weather panel's highlighted hour.
      Messages.Weather.Hour first = null;
      int max = 0;
      for (Messages.Weather.Hour h : w.hours)
      {
        max = Math.max(max, h.pop);
        if (first == null && h.pop >= kRainPop)
          first = h;
      }
      if (first != null)
      {
        head = String.format(Locale.ROOT, MotoI18n.t("Rain from %02d:00"), first.hour);
        tail = first.pop + "%";
      }
      else if (max > 10)
      {
        head = MotoI18n.t("Low chance of rain");
        tail = max + "%";
      }
      else
        return MotoI18n.t("Dry next hours");
    }
    if (tail == null)
      return head;
    SpannableStringBuilder s = new SpannableStringBuilder(head);
    int start = s.length();
    s.append(" · ").append(tail);
    s.setSpan(new android.text.style.RelativeSizeSpan(0.85f), start, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    s.setSpan(new TypefaceSpan("sans-serif"), start, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    return s;
  }

  private static boolean isRain(int code, boolean wetNow)
  {
    String name = Forecast.name(code);
    return wetNow || name.equals("Drizzle") || name.equals("Rain") || name.equals("Thunderstorm");
  }

  /// Day or night × clear, cloudy, rain. Storms use rain, fog and snow use cloudy.
  @DrawableRes
  static int icon(int code, boolean wetNow, boolean day)
  {
    if (isRain(code, wetNow))
      return R.drawable.moto_wx_icon_rain;
    if (code <= 1)
      return day ? R.drawable.moto_wx_icon_sun : R.drawable.moto_wx_icon_moon;
    return day ? R.drawable.moto_wx_icon_cloud_day : R.drawable.moto_wx_icon_cloud_night;
  }

  /// Card gradient, dark enough everywhere for white text.
  @NonNull
  static int[] skyGradient(int code, boolean wetNow, boolean day)
  {
    if (isRain(code, wetNow))
      return day ? new int[] {0xFF56677F, 0xFF323E4E} : new int[] {0xFF2A3343, 0xFF151A24};
    if (code <= 1)
      return day ? new int[] {0xFF3D86D1, 0xFF2462AE} : new int[] {0xFF24345E, 0xFF121A33};
    return day ? new int[] {0xFF6A82A3, 0xFF465B78} : new int[] {0xFF2F3B55, 0xFF171E2E};
  }
}
