package id.moto.nav.moto;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.location.Location;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import id.moto.nav.R;

// Navigation off: big speed over KM/H and a divider (spec home-cards-merged.html). With a forecast the right side is
// one icon row (heading · altitude · GPS accuracy) over the weather tile; without one it is HEADING and ALTITUDE with
// labels and a GPS chip under them.
final class MotoSpeedCard extends LinearLayout
{
  private static final String[] kDirs = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};

  private final TextView mSpeed;
  private final TextView mHeading;
  private final TextView mAltitude;
  private final Rose mRose;
  private final TextView mGps;
  private final LinearLayout mFull;
  private final LinearLayout mSpeedCol;
  private final View mDivider;
  private final LinearLayout mCompact;
  private final View mRecDot;
  private final Rose mRose2;
  private final TextView mHeading2;
  private final TextView mAltitude2;
  private final ImageView mGpsIcon2;
  private final TextView mGps2;
  private boolean mRecording;
  private boolean mHasMovingHeading;
  private float mCompassHeadingDeg = Float.NaN;

  MotoSpeedCard(@NonNull Context context)
  {
    super(context);
    setOrientation(HORIZONTAL);
    setGravity(Gravity.CENTER_VERTICAL);
    setPadding(dp(14), 0, dp(13), 0);
    GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[] {0xFF2B3446, 0xFF1A202B});
    bg.setCornerRadius(dp(24));
    setBackground(bg);

    LinearLayout speedCol = new LinearLayout(context);
    speedCol.setOrientation(VERTICAL);
    speedCol.setGravity(Gravity.CENTER_HORIZONTAL);
    mSpeed = text(42f, 1f);
    mSpeed.setGravity(Gravity.CENTER_HORIZONTAL);
    mSpeed.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    mSpeed.setIncludeFontPadding(false);
    speedCol.addView(mSpeed, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    TextView unit = text(11.5f, 0.72f);
    unit.setText("KM/H");
    unit.setLetterSpacing(0.06f);
    LinearLayout unitRow = new LinearLayout(context);
    unitRow.setOrientation(HORIZONTAL);
    unitRow.setGravity(Gravity.CENTER_VERTICAL);
    unitRow.setPadding(0, dp(3), 0, 0);
    unitRow.addView(unit);
    mRecDot = new View(context);
    mRecDot.setBackground(MotoColors.oval(0xFF3DDC84));
    mRecDot.setVisibility(GONE);
    LayoutParams dotLp = new LayoutParams(dp(6), dp(6));
    dotLp.leftMargin = dp(5);
    unitRow.addView(mRecDot, dotLp);
    speedCol.addView(unitRow,
                     new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    mSpeedCol = speedCol;
    addView(speedCol, new LayoutParams(dp(76), ViewGroup.LayoutParams.WRAP_CONTENT));

    View divider = new View(context);
    divider.setBackgroundColor(0x2EFFFFFF);
    LayoutParams divLp = new LayoutParams(Math.max(1, dp(1) / 2), ViewGroup.LayoutParams.MATCH_PARENT);
    divLp.setMargins(dp(9), dp(14), dp(13), dp(14));
    mDivider = divider;
    addView(divider, divLp);

    LinearLayout right = new LinearLayout(context);
    right.setOrientation(VERTICAL);
    LinearLayout stats = new LinearLayout(context);
    stats.setOrientation(HORIZONTAL);
    mRose = new Rose(context);
    mHeading = text(17, 1f);
    stats.addView(stat(MotoI18n.t("HEADING"), mRose, dp(18), mHeading),
                  new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    ImageView mountain = new ImageView(context);
    mountain.setImageResource(R.drawable.ic_moto_mountain);
    mountain.setColorFilter(0x99FFFFFF);
    mAltitude = text(17, 1f);
    stats.addView(stat(MotoI18n.t("ALTITUDE"), mountain, dp(15), mAltitude),
                  new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    right.addView(stats);
    mGps = text(11.5f, 1f);
    mGps.setCompoundDrawablePadding(dp(4));
    mGps.setPadding(dp(6), dp(2), dp(7), dp(2));
    mGps.setBackground(MotoColors.rounded(0x1AFFFFFF, dp(10)));
    LayoutParams gpsLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    gpsLp.topMargin = dp(8);
    right.addView(mGps, gpsLp);
    mFull = right;
    addView(right, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

    mCompact = new LinearLayout(context);
    mCompact.setOrientation(VERTICAL);
    mCompact.setGravity(Gravity.CENTER_VERTICAL);
    LinearLayout row = new LinearLayout(context);
    row.setOrientation(HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setPadding(dp(1), 0, dp(3), 0);
    mRose2 = new Rose(context);
    mHeading2 = text(14f, 1f);
    row.addView(mini(mRose2, dp(15), mHeading2), new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    row.addView(separator());
    ImageView mountain2 = new ImageView(context);
    mountain2.setImageResource(R.drawable.ic_moto_mountain);
    mountain2.setColorFilter(0x99FFFFFF);
    mAltitude2 = text(14f, 1f);
    row.addView(mini(mountain2, dp(14), mAltitude2), new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    row.addView(separator());
    mGpsIcon2 = new ImageView(context);
    mGpsIcon2.setImageResource(R.drawable.ic_moto_gps);
    mGps2 = text(14f, 1f);
    row.addView(mini(mGpsIcon2, dp(12), mGps2), new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    mCompact.addView(row, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    mCompact.setVisibility(GONE);
    addView(mCompact, new LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
  }

  void setRecording(boolean recording)
  {
    if (recording == mRecording)
      return;
    mRecording = recording;
    mRecDot.setVisibility(recording ? VISIBLE : GONE);
  }

  void setOnSpeedClickListener(@Nullable Runnable onClick)
  {
    mSpeedCol.setOnClickListener(onClick != null ? v -> onClick.run() : null);
    mSpeedCol.setClickable(onClick != null);
  }

  /// The weather tile shown under the icon row while there is a forecast.
  void setTile(@NonNull View tile)
  {
    LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
    lp.topMargin = dp(7);
    mCompact.addView(tile, lp);
  }

  void showWeather(boolean weather)
  {
    mFull.setVisibility(weather ? GONE : VISIBLE);
    mCompact.setVisibility(weather ? VISIBLE : GONE);
    setPadding(dp(weather ? 10 : 14), weather ? dp(9) : 0, weather ? dp(9) : dp(13), weather ? dp(9) : 0);
    // The tile needs the width for its rain line.
    mSpeedCol.getLayoutParams().width = dp(weather ? 64 : 76);
    ((LayoutParams) mDivider.getLayoutParams()).setMargins(dp(weather ? 6 : 9), dp(14), dp(weather ? 10 : 13), dp(14));
    mSpeedCol.requestLayout();
  }

  /// One icon + value, centred in its share of the row.
  @NonNull
  private LinearLayout mini(@NonNull View icon, int iconSize, @NonNull TextView value)
  {
    LinearLayout m = new LinearLayout(getContext());
    m.setOrientation(HORIZONTAL);
    m.setGravity(Gravity.CENTER);
    m.addView(icon, new LayoutParams(iconSize, iconSize));
    value.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    LayoutParams vLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    vLp.leftMargin = dp(4);
    m.addView(value, vLp);
    return m;
  }

  @NonNull
  private View separator()
  {
    View v = new View(getContext());
    v.setBackgroundColor(0x33FFFFFF);
    v.setLayoutParams(new LayoutParams(Math.max(1, dp(1) / 2), dp(12)));
    return v;
  }

  @NonNull
  private LinearLayout stat(@NonNull String label, @NonNull View icon, int iconSize, @NonNull TextView value)
  {
    LinearLayout col = new LinearLayout(getContext());
    col.setOrientation(VERTICAL);
    TextView l = text(9, 0.6f);
    l.setTypeface(Typeface.DEFAULT_BOLD);
    l.setLetterSpacing(0.08f);
    l.setText(label);
    col.addView(l);
    LinearLayout row = new LinearLayout(getContext());
    row.setOrientation(HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.addView(icon, new LayoutParams(iconSize, iconSize));
    value.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    LayoutParams vLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    vLp.leftMargin = dp(5);
    row.addView(value, vLp);
    LayoutParams rowLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    rowLp.topMargin = dp(2);
    col.addView(row, rowLp);
    return col;
  }

  void setCompassHeading(float azimuthDeg)
  {
    mCompassHeadingDeg = azimuthDeg;
    if (!mHasMovingHeading)
      applyHeadingDisplay(true, azimuthDeg);
  }

  private void applyHeadingDisplay(boolean hasHeading, float deg)
  {
    int idx = ((Math.round(deg / 45f) % 8) + 8) % 8;
    String label = hasHeading ? kDirs[idx] : "—";
    mHeading.setText(label);
    mRose.set(hasHeading, hasHeading ? deg : 0f);
    mHeading2.setText(label);
    mRose2.set(hasHeading, hasHeading ? deg : 0f);
  }

  /// @param loc the latest fix, or null without one. @param gps chip text, @param gpsTint its colour.
  void update(@Nullable Location loc, @NonNull String gps, int gpsTint)
  {
    boolean fix = loc != null;
    mSpeed.setText(fix ? String.valueOf(loc.hasSpeed() ? Math.round(loc.getSpeed() * 3.6f) : 0) : "--");
    // GPS bearing is noise while standing still; fall back to landscape phone compass heading.
    mHasMovingHeading = fix && loc.hasBearing() && loc.hasSpeed() && loc.getSpeed() > 1.5f;
    boolean hasCompass = !Float.isNaN(mCompassHeadingDeg);
    boolean showHeading = mHasMovingHeading || hasCompass;
    float headingDeg = mHasMovingHeading ? loc.getBearing() : (hasCompass ? mCompassHeadingDeg : 0f);
    applyHeadingDisplay(showHeading, headingDeg);
    mAltitude.setText(fix && loc.hasAltitude() ? Math.round(loc.getAltitude()) + " m" : "—");
    mAltitude2.setText(mAltitude.getText());
    mGps2.setText(fix && loc.hasAccuracy() ? "±" + Math.round(loc.getAccuracy()) + " m" : "…");
    mGps2.setTextColor(gpsTint);
    mGpsIcon2.setColorFilter(gpsTint);
    mGps.setText(gps);
    mGps.setTextColor(gpsTint);
    Drawable icon = getContext().getDrawable(R.drawable.ic_moto_gps);
    if (icon != null)
    {
      icon = icon.mutate();
      icon.setTint(gpsTint);
      icon.setBounds(0, 0, dp(10), dp(10));
    }
    mGps.setCompoundDrawablesRelative(icon, null, null, null);
  }

  private int dp(float v)
  {
    return MotoUiScale.dp(getContext(), v);
  }

  @NonNull
  private TextView text(float sp, float alpha)
  {
    TextView t = new TextView(getContext());
    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, MotoUiScale.sp(getContext(), sp));
    t.setTextColor(Color.WHITE);
    t.setAlpha(alpha);
    t.setSingleLine(true);
    t.setEllipsize(TextUtils.TruncateAt.END);
    return t;
  }

  /// A ring with a red north-pointing needle turned to the heading; just the ring without one.
  private static final class Rose extends View
  {
    private final Paint mRing = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mNeedle = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mPath = new Path();
    private boolean mOn;
    private float mDeg;

    Rose(@NonNull Context context)
    {
      super(context);
      mRing.setStyle(Paint.Style.STROKE);
      mRing.setColor(0x59FFFFFF);
      mRing.setStrokeWidth(
          TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 1, getResources().getDisplayMetrics()));
    }

    void set(boolean on, float deg)
    {
      if (on == mOn && deg == mDeg)
        return;
      mOn = on;
      mDeg = deg;
      invalidate();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas)
    {
      float c = getWidth() / 2f;
      float r = c - mRing.getStrokeWidth();
      canvas.drawCircle(c, c, r, mRing);
      if (!mOn)
        return;
      canvas.save();
      canvas.rotate(mDeg, c, c);
      mPath.reset();
      mPath.moveTo(c, c - r * 0.75f);
      mPath.lineTo(c + r * 0.3f, c + r * 0.1f);
      mPath.lineTo(c - r * 0.3f, c + r * 0.1f);
      mPath.close();
      mNeedle.setColor(0xFFFF5A5A);
      canvas.drawPath(mPath, mNeedle);
      mPath.reset();
      mPath.moveTo(c, c + r * 0.75f);
      mPath.lineTo(c - r * 0.3f, c + r * 0.1f);
      mPath.lineTo(c + r * 0.3f, c + r * 0.1f);
      mPath.close();
      mNeedle.setColor(0x99FFFFFF);
      canvas.drawPath(mPath, mNeedle);
      canvas.restore();
    }
  }
}
