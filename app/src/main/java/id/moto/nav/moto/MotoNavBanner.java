package id.moto.nav.moto;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import id.moto.nav.engine.navigation.NavSnapshot;
import java.util.Locale;

/// Turn-by-turn banner: maneuver glyph + instruction + distance, road name, posted speed limit badge and a
/// sharp-bend chip. Every dynamic text is bounded (maxLines + ellipsis) so it survives 320 dp / 1.25x fonts.
public final class MotoNavBanner extends LinearLayout
{
  private final MotoColors mColors;
  private final TextView mGlyph;
  private final TextView mPrimary;
  private final TextView mDistance;
  private final TextView mRoad;
  private final TextView mLimit;
  private final TextView mBend;
  private final TextView mStatus;

  public MotoNavBanner(@NonNull Context context)
  {
    super(context);
    mColors = MotoColors.of(context);
    setOrientation(VERTICAL);
    setVisibility(GONE);

    LinearLayout card = new LinearLayout(context);
    card.setOrientation(HORIZONTAL);
    card.setGravity(Gravity.CENTER_VERTICAL);
    card.setPadding(dp(14), dp(10), dp(14), dp(10));
    GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[] {0xFF2B3446, 0xFF1A202B});
    bg.setCornerRadius(dp(24));
    card.setBackground(bg);

    mGlyph = text(34, 0xFFFFFFFF, true);
    mGlyph.setGravity(Gravity.CENTER);
    card.addView(mGlyph, new LayoutParams(dp(48), LayoutParams.WRAP_CONTENT));

    LinearLayout col = new LinearLayout(context);
    col.setOrientation(VERTICAL);
    mPrimary = text(18, 0xFFFFFFFF, true);
    mPrimary.setMaxLines(2);
    mRoad = text(13, mColors.textDim, false);
    mRoad.setMaxLines(1);
    col.addView(mPrimary);
    col.addView(mRoad);
    LayoutParams colLp = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
    colLp.leftMargin = dp(8);
    card.addView(col, colLp);

    mDistance = text(22, mColors.accent, true);
    mDistance.setMaxLines(1);
    LayoutParams dLp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
    dLp.leftMargin = dp(8);
    card.addView(mDistance, dLp);

    mLimit = text(16, 0xFF000000, true);
    mLimit.setGravity(Gravity.CENTER);
    mLimit.setMaxLines(1);
    GradientDrawable ring = new GradientDrawable();
    ring.setShape(GradientDrawable.OVAL);
    ring.setColor(0xFFFFFFFF);
    ring.setStroke(dp(4), 0xFFD8101C);
    mLimit.setBackground(ring);
    mLimit.setVisibility(GONE);
    LayoutParams lLp = new LayoutParams(dp(48), dp(48));
    lLp.leftMargin = dp(10);
    card.addView(mLimit, lLp);
    addView(card);

    mBend = text(15, 0xFF000000, true);
    mBend.setMaxLines(1);
    mBend.setPadding(dp(14), dp(6), dp(14), dp(6));
    mBend.setBackground(MotoColors.rounded(mColors.warn, dp(18)));
    mBend.setVisibility(GONE);
    LayoutParams bLp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
    bLp.topMargin = dp(6);
    bLp.gravity = Gravity.CENTER_HORIZONTAL;
    addView(mBend, bLp);

    mStatus = text(13, 0xFFFFFFFF, true);
    mStatus.setMaxLines(1);
    mStatus.setPadding(dp(12), dp(4), dp(12), dp(4));
    mStatus.setBackground(MotoColors.rounded(mColors.accent, dp(14)));
    mStatus.setVisibility(GONE);
    LayoutParams sLp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
    sLp.topMargin = dp(6);
    sLp.gravity = Gravity.CENTER_HORIZONTAL;
    addView(mStatus, sLp);
  }

  private final Runnable mHideBend = () -> hideBend();

  private void hideBend()
  {
    mBend.setVisibility(GONE);
  }

  public void bind(@NonNull NavSnapshot s)
  {
    if (s.state == NavSnapshot.State.IDLE)
    {
      setVisibility(GONE);
      return;
    }
    setVisibility(VISIBLE);
    mGlyph.setText(glyph(s.maneuverType, s.maneuverModifier));
    mPrimary.setText(s.primaryText);
    mRoad.setText(s.roadName);
    mDistance.setText(s.state == NavSnapshot.State.ARRIVED ? "" : formatDistance(s.distanceToManeuverM));
    if (s.speedLimitKmh > 0)
    {
      mLimit.setText(String.valueOf(s.speedLimitKmh));
      mLimit.setVisibility(VISIBLE);
    }
    else
    {
      mLimit.setVisibility(GONE);
    }
    if (s.sharpBend != null)
    {
      mBend.setText("⚠ " + s.sharpBend);
      mBend.setVisibility(VISIBLE);
      removeCallbacks(mHideBend);
      postDelayed(mHideBend, 6000);
    }
    switch (s.state)
    {
      case REROUTING:
      case OFF_ROUTE:
        mStatus.setText("Rerouting…");
        mStatus.setVisibility(VISIBLE);
        break;
      case ARRIVED:
        mStatus.setText("Arrived");
        mStatus.setVisibility(VISIBLE);
        break;
      default:
        mStatus.setVisibility(GONE);
    }
  }

  @NonNull
  static String formatDistance(double m)
  {
    if (m >= 1000)
      return String.format(Locale.US, "%.1f km", m / 1000.0);
    return String.format(Locale.US, "%d m", (int) (Math.round(m / 10.0) * 10));
  }

  @NonNull
  static String glyph(@NonNull String type, @NonNull String modifier)
  {
    if ("ARRIVE".equals(type))
      return "⚑";
    switch (modifier)
    {
      case "LEFT": return "←";
      case "RIGHT": return "→";
      case "SHARP_LEFT": return "↙";
      case "SHARP_RIGHT": return "↘";
      case "SLIGHT_LEFT": return "↖";
      case "SLIGHT_RIGHT": return "↗";
      case "U_TURN": return "↶";
      default: return "↑";
    }
  }

  private TextView text(float sp, int color, boolean bold)
  {
    TextView t = new TextView(getContext());
    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, MotoUiScale.sp(getContext(), sp));
    t.setTextColor(color);
    t.setEllipsize(TextUtils.TruncateAt.END);
    if (bold)
      t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
    return t;
  }

  private int dp(int v)
  {
    return MotoUiScale.dp(getContext(), v);
  }
}
