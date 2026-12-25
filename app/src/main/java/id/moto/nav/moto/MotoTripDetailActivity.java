package id.moto.nav.moto;

import android.graphics.Typeface;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

// Peaks and per-second charts of one recorded trip.
public final class MotoTripDetailActivity extends AppCompatActivity
{
  static final String EXTRA_START = "start";

  private MotoColors mColors;
  private MotoTripMapView mTripMap;
  private String mResolvedFromTo = "";

  private int dp(int value)
  {
    return MotoUiScale.dp(this, value);
  }

  @Override
  protected void onStart()
  {
    super.onStart();
    if (mTripMap != null)
      mTripMap.onStart();
  }

  @Override
  protected void onResume()
  {
    super.onResume();
    if (mTripMap != null)
      mTripMap.onResume();
    WindowInsetsControllerCompat bars = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
    bars.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
    bars.hide(WindowInsetsCompat.Type.systemBars());
    if (mColors != null && mColors.dark != MotoThemeSwitcher.isDark())
      recreate();
  }

  @Override
  protected void onPause()
  {
    if (mTripMap != null)
      mTripMap.onPause();
    super.onPause();
  }

  @Override
  protected void onStop()
  {
    if (mTripMap != null)
      mTripMap.onStop();
    super.onStop();
  }

  @Override
  public void onLowMemory()
  {
    super.onLowMemory();
    if (mTripMap != null)
      mTripMap.onLowMemory();
  }

  @Override
  protected void onSaveInstanceState(Bundle outState)
  {
    super.onSaveInstanceState(outState);
    if (mTripMap != null)
      mTripMap.onSaveInstanceState(outState);
  }

  @Override
  protected void onDestroy()
  {
    if (mTripMap != null)
      mTripMap.onDestroy();
    super.onDestroy();
  }

  @Override
  protected void onCreate(Bundle savedInstanceState)
  {
    super.onCreate(savedInstanceState);
    WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
    mColors = MotoColors.of(this);

    MotoTrips trips = MotoTrips.get(this);
    long start = getIntent().getLongExtra(EXTRA_START, 0);
    MotoTrips.Trip trip = null;
    for (MotoTrips.Trip t : trips.load())
      if (t.start == start)
        trip = t;
    if (trip == null)
    {
      finish();
      return;
    }

    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setBackgroundColor(mColors.background);

    LinearLayout header = new LinearLayout(this);
    header.setOrientation(LinearLayout.HORIZONTAL);
    header.setGravity(Gravity.CENTER_VERTICAL);
    header.setPadding(dp(12), dp(10), dp(12), dp(10));
    header.addView(MotoColors.backButton(this, mColors.surfaceHigh, mColors.text, v -> finish()),
                   MotoColors.backParams(this));
    SimpleDateFormat day = new SimpleDateFormat("EEE, d MMM", MotoI18n.locale());
    SimpleDateFormat time = new SimpleDateFormat("HH:mm", Locale.ENGLISH);
    final String titleText = day.format(new Date(trip.start)) + " · " + time.format(new Date(trip.start)) + " – "
                             + time.format(new Date(trip.end));
    LinearLayout titles = new LinearLayout(this);
    titles.setOrientation(LinearLayout.VERTICAL);
    titles.setPadding(dp(12), 0, 0, 0);
    titles.addView(text(titleText, 22, true, mColors.text));
    TextView sub = text("", 13, false, mColors.textDim);
    sub.setSingleLine(true);
    sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
    sub.setVisibility(View.GONE);
    titles.addView(sub);
    MotoTripsActivity.resolveFromTo(this, trip.start, trip.path, resolved -> {
      if (isFinishing() || isDestroyed() || resolved == null || resolved.isEmpty())
        return;
      mResolvedFromTo = resolved;
      sub.setText(resolved);
      sub.setVisibility(View.VISIBLE);
    });
    header.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    header.addView(new MotoHeaderStatus(this, mColors));
    root.addView(header);

    LinearLayout body = new LinearLayout(this);
    body.setOrientation(LinearLayout.HORIZONTAL);
    body.setPadding(dp(12), 0, dp(12), dp(12));
    root.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

    MotoTrips.Trip shown = trip;
    MotoTripSamples.Series series = trips.series(trip);
    final double[] tripPath = trip.path;
    final String statsLine =
        String.format(Locale.US, "%.1f km · %d min", trip.meters / 1000, Math.round(trip.movingMs / 60_000.0));

    // Left: the route and the trip in numbers.
    LinearLayout left = new LinearLayout(this);
    left.setOrientation(LinearLayout.VERTICAL);
    android.widget.FrameLayout mapBox = new android.widget.FrameLayout(this);
    mapBox.setBackground(MotoColors.rounded(mColors.card, dp(16)));
    if (tripPath != null && tripPath.length >= 4)
    {
      mTripMap = new MotoTripMapView(this, tripPath, mColors);
      mTripMap.setOnExpandClickListener(
          v -> MotoTripMapView.showFullscreen(this, titleText, mResolvedFromTo, statsLine, tripPath));
      mapBox.addView(mTripMap, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                           ViewGroup.LayoutParams.MATCH_PARENT));
    }
    else
    {
      TextView none = text(MotoI18n.t("No route recorded"), 14, false, mColors.textDim);
      none.setGravity(Gravity.CENTER);
      mapBox.addView(none, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                       ViewGroup.LayoutParams.MATCH_PARENT));
    }
    left.addView(mapBox, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
    float leanL = series == null ? Float.NaN : max(series.leanDeg);
    float leanR = series == null ? Float.NaN : max(negate(series.leanDeg));
    float climb = series == null ? Float.NaN : MotoTripSamples.climb(series.altitudeM);
    left.addView(tileRow(tile(MotoI18n.t("Distance"), String.format(Locale.US, "%.1f", trip.meters / 1000), "km"),
                         tile(MotoI18n.t("Riding time"), String.valueOf(Math.round(trip.movingMs / 60_000.0)), "min"),
                         tile(MotoI18n.t("Average"), String.valueOf(Math.round(trip.avgKmh())), "km/h")));
    left.addView(tileRow(
        tile(MotoI18n.t("Top speed"), String.valueOf(Math.round(trip.maxKmh)), "km/h"),
        tile(MotoI18n.t("Climb"), Float.isNaN(climb) ? "–" : "+" + Math.round(climb), "m"),
        tile(MotoI18n.t("Max lean L/R"),
             Float.isNaN(leanL) ? "–"
                                : Math.round(leanL) + "°" + (Float.isNaN(leanR) ? "" : "/" + Math.round(leanR) + "°"),
             "")));
    LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.4f);
    leftLp.rightMargin = dp(8);
    body.addView(left, leftLp);

    // Right: one chart at a time.
    LinearLayout right = new LinearLayout(this);
    right.setOrientation(LinearLayout.VERTICAL);
    right.setPadding(dp(12), dp(10), dp(12), dp(8));
    right.setBackground(MotoColors.rounded(mColors.card, dp(16)));
    LinearLayout tabs = new LinearLayout(this);
    tabs.setGravity(Gravity.CENTER_VERTICAL);
    right.addView(tabs);
    MotoChartView chart = new MotoChartView(this, mColors);
    LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
    clp.topMargin = dp(6);
    if (series == null)
    {
      TextView none =
          text(MotoI18n.t("Charts are recorded for trips ridden from v1.10 on."), 15, false, mColors.textDim);
      none.setGravity(Gravity.CENTER);
      right.addView(none, clp);
    }
    else
    {
      right.addView(chart, clp);
      String[] names = {MotoI18n.t("Speed"), MotoI18n.t("Altitude"), MotoI18n.t("Lean"), MotoI18n.t("Accel")};
      TextView[] tabViews = new TextView[names.length];
      for (int i = 0; i < names.length; i++)
      {
        final int tab = i;
        TextView t = text(names[i], 14, true, mColors.textDim);
        t.setPadding(dp(14), dp(6), dp(14), dp(6));
        t.setOnClickListener(v -> showTab(tab, chart, series, shown.start, tabViews));
        LinearLayout.LayoutParams tlp =
            new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.rightMargin = dp(6);
        tabs.addView(t, tlp);
        tabViews[i] = t;
      }
      showTab(0, chart, series, trip.start, tabViews);
      chart.setListener(second -> {
        if (mTripMap != null)
          mTripMap.setHighlight(pathIndexAt(shown, second));
      });
    }
    tabs.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
    TextView delete = text(MotoI18n.t("Delete trip"), 13, true, mColors.accent);
    delete.setGravity(Gravity.CENTER);
    delete.setMinHeight(dp(36));
    delete.setPadding(dp(14), 0, dp(14), 0);
    delete.setBackground(MotoColors.rounded(mColors.surfaceHigh, dp(18)));
    delete.setOnClickListener(v
                              -> new AlertDialog.Builder(this)
                                     .setMessage(MotoI18n.t("Delete this trip?"))
                                     .setPositiveButton(MotoI18n.t("Delete"),
                                                        (d, w) -> {
                                                          MotoTrips.get(this).delete(shown);
                                                          finish();
                                                        })
                                     .setNegativeButton(MotoI18n.t("Cancel"), null)
                                     .show());
    tabs.addView(delete);
    body.addView(right, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.6f));

    ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
      Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
      v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
      return WindowInsetsCompat.CONSUMED;
    });
    setContentView(root);
  }

  private void showTab(int tab, @NonNull MotoChartView chart, @NonNull MotoTripSamples.Series s, long start,
                       @NonNull TextView[] tabs)
  {
    for (int i = 0; i < tabs.length; i++)
    {
      boolean on = i == tab;
      tabs[i].setTextColor(on ? mColors.onAccent : mColors.textDim);
      tabs[i].setBackground(MotoColors.rounded(on ? mColors.accent : mColors.surfaceHigh, dp(16)));
    }
    switch (tab)
    {
    case 0 -> chart.setData(s.speedKmh, "km/h", false, 0, null, null, start);
    case 1 -> chart.setData(s.altitudeM, "m", false, 0, null, null, start);
    case 2 -> chart.setData(s.leanDeg, "°", true, 0, "L", "R", start);
    default -> chart.setData(s.accel, "m/s²", true, 1, null, null, start);
    }
  }

  // The path point recorded closest to a second of the ride, or -1 for trips without point times.
  private static int pathIndexAt(@NonNull MotoTrips.Trip trip, int second)
  {
    if (second < 0 || trip.pathSec.length == 0)
      return -1;
    int best = 0;
    for (int i = 1; i < trip.pathSec.length; i++)
      if (Math.abs(trip.pathSec[i] - second) < Math.abs(trip.pathSec[best] - second))
        best = i;
    return best;
  }

  @NonNull
  private LinearLayout tileRow(@NonNull View a, @NonNull View b, @NonNull View c)
  {
    LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.HORIZONTAL);
    for (View v : new View[] {a, b, c})
    {
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(58), 1f);
      lp.setMargins(v == a ? 0 : dp(3), dp(6), v == c ? 0 : dp(3), 0);
      row.addView(v, lp);
    }
    return row;
  }

  @NonNull
  private View tile(@NonNull String label, @NonNull String value, @NonNull String unit)
  {
    LinearLayout card = new LinearLayout(this);
    card.setOrientation(LinearLayout.VERTICAL);
    card.setPadding(dp(10), dp(6), dp(8), dp(6));
    card.setBackground(MotoColors.rounded(mColors.card, dp(12)));
    card.addView(text(label, 12, false, mColors.textDim));
    android.text.SpannableStringBuilder v = new android.text.SpannableStringBuilder(value);
    if (!unit.isEmpty())
    {
      int at = v.length();
      v.append(' ').append(unit);
      v.setSpan(new android.text.style.AbsoluteSizeSpan(12, true), at, v.length(), 0);
      v.setSpan(new android.text.style.ForegroundColorSpan(mColors.textDim), at, v.length(), 0);
    }
    TextView t = text("", 19, true, mColors.text);
    t.setText(v);
    t.setSingleLine(true);
    card.addView(t);
    return card;
  }

  private static float max(@NonNull float[] values)
  {
    float best = Float.NaN;
    for (float v : values)
      if (!Float.isNaN(v) && (Float.isNaN(best) || v > best))
        best = v;
    return best;
  }

  @NonNull
  private static float[] negate(@NonNull float[] values)
  {
    float[] out = new float[values.length];
    for (int i = 0; i < values.length; i++)
      out[i] = -values[i];
    return out;
  }

  @NonNull
  private TextView text(@NonNull String s, int sp, boolean bold, int color)
  {
    TextView t = new TextView(this);
    t.setText(s);
    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, MotoUiScale.sp(this, sp));
    t.setTextColor(color);
    if (bold)
      t.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
    return t;
  }
}
