package id.moto.nav.moto;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import id.moto.nav.engine.packs.IslandPackManager;
import id.moto.nav.engine.search.SqlitePoiSearch;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

public final class MotoTripsActivity extends AppCompatActivity
{
  private static final String STATE_DAY = "day";
  private static final LruCache<Long, String> FROM_TO_CACHE = new LruCache<>(128);
  private static final ExecutorService FROM_TO_EXEC =
      Executors.newSingleThreadExecutor(r -> new Thread(r, "trip-geocode"));
  private static final Handler MAIN = new Handler(Looper.getMainLooper());

  private MotoColors mColors;
  private LinearLayout mContent;
  private TextView mDayLabel;
  private TextView mDayNext;
  // Start of the day whose trips are listed; 0 means today.
  private long mDay;

  private int dp(int value)
  {
    return MotoUiScale.dp(this, value);
  }

  @Override
  protected void onCreate(Bundle savedInstanceState)
  {
    super.onCreate(savedInstanceState);
    if (savedInstanceState != null)
      mDay = savedInstanceState.getLong(STATE_DAY);
    WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
    mColors = MotoColors.of(this);

    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setBackgroundColor(mColors.background);

    LinearLayout header = new LinearLayout(this);
    header.setOrientation(LinearLayout.HORIZONTAL);
    header.setGravity(Gravity.CENTER_VERTICAL);
    header.setPadding(dp(12), dp(10), dp(12), dp(10));
    header.addView(MotoColors.backButton(this, mColors.surfaceHigh, mColors.text, v -> finish()),
                   MotoColors.backParams(this));
    TextView title = text(MotoI18n.t("Trips"), 22, true, mColors.text);
    title.setPadding(dp(12), 0, 0, 0);
    header.addView(title);
    header.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
    header.addView(compactDayBar());
    header.addView(new MotoHeaderStatus(this, mColors));
    root.addView(header);

    ScrollView scroll = new ScrollView(this);
    mContent = new LinearLayout(this);
    mContent.setOrientation(LinearLayout.VERTICAL);
    mContent.setPadding(dp(12), 0, dp(12), dp(12));
    scroll.addView(mContent);
    root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

    ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
      Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
      v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
      return WindowInsetsCompat.CONSUMED;
    });
    setContentView(root);
  }

  @Override
  protected void onSaveInstanceState(@NonNull Bundle outState)
  {
    super.onSaveInstanceState(outState);
    outState.putLong(STATE_DAY, mDay);
  }

  @Override
  protected void onResume()
  {
    super.onResume();
    if (mColors != null && mColors.dark != MotoThemeSwitcher.isDark())
    {
      recreate();
      return;
    }
    androidx.core.view.WindowInsetsControllerCompat bars =
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
    bars.setSystemBarsBehavior(androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
    bars.hide(WindowInsetsCompat.Type.systemBars());
    render();
  }

  private void render()
  {
    mContent.removeAllViews();
    MotoTrips recorder = MotoTrips.get(this);
    List<MotoTrips.Trip> trips = recorder.load();

    LinearLayout summary = new LinearLayout(this);
    summary.setOrientation(LinearLayout.HORIZONTAL);
    long now = System.currentTimeMillis();
    summary.addView(summaryCard(MotoI18n.t("Today"), trips, startOfDay(0), now));
    summary.addView(summaryCard(MotoI18n.t("This week"), trips, startOfWeek(), now));
    summary.addView(summaryCard(MotoI18n.t("This month"), trips, startOfMonth(), now));
    summary.addView(summaryCard(MotoI18n.t("All time"), trips, 0, now));
    mContent.addView(summary);

    long today = startOfDay(0);
    if (mDay == 0 || mDay > today)
      mDay = today;
    long dayEnd = nextDay(mDay);
    updateDayBar(today);

    if (mDay == today && recorder.isRecording())
    {
      TextView live = text(MotoI18n.t("● Recording · ") + km(recorder.currentMeters()) + MotoI18n.t(" since ")
                               + time(recorder.currentStart()),
                           15, true, mColors.ok);
      live.setPadding(dp(4), dp(4), 0, dp(4));
      mContent.addView(live);
    }

    double meters = 0;
    long ms = 0;
    int count = 0;
    for (MotoTrips.Trip t : trips)
      if (t.start >= mDay && t.start < dayEnd)
      {
        meters += t.meters;
        ms += t.end - t.start;
        count++;
      }

    if (count == 0)
    {
      String hint = trips.isEmpty() ? MotoI18n.t("No trips yet. A trip starts automatically when you ride faster than "
                                                 + "10 km/h and ends after 5 minutes stopped.")
                                    : MotoI18n.t("No trips on this day.");
      TextView empty = text(hint, 15, false, mColors.textDim);
      empty.setPadding(dp(4), dp(12), dp(4), 0);
      mContent.addView(empty);
      return;
    }

    TextView total = text(
        count + (count == 1 ? MotoI18n.t(" trip · ") : MotoI18n.t(" trips · ")) + km(meters) + " · " + duration(ms), 14,
        false, mColors.textDim);
    total.setPadding(dp(4), dp(4), 0, dp(6));
    mContent.addView(total);
    // Trips are stored newest first; a day reads better oldest first.
    for (int i = trips.size() - 1; i >= 0; i--)
    {
      MotoTrips.Trip t = trips.get(i);
      if (t.start >= mDay && t.start < dayEnd)
        mContent.addView(tripRow(t));
    }
  }

  @NonNull
  private View compactDayBar()
  {
    LinearLayout bar = new LinearLayout(this);
    bar.setOrientation(LinearLayout.HORIZONTAL);
    bar.setGravity(Gravity.CENTER_VERTICAL);
    bar.setBackground(MotoColors.rounded(mColors.surfaceHigh, dp(19)));
    TextView prev = dayButton("◀", true);
    prev.setOnClickListener(v -> {
      mDay = previousDay(mDay);
      render();
    });
    mDayLabel = text("", 14, true, mColors.text);
    mDayLabel.setGravity(Gravity.CENTER);
    mDayLabel.setMinWidth(dp(108));
    mDayLabel.setPadding(dp(8), 0, dp(8), 0);
    mDayLabel.setOnClickListener(v -> pickDay(startOfDay(0)));
    mDayNext = dayButton("▶", false);
    mDayNext.setOnClickListener(v -> {
      long today = startOfDay(0);
      if (mDay < today)
      {
        mDay = nextDay(mDay);
        render();
      }
    });
    bar.addView(prev, new LinearLayout.LayoutParams(dp(38), dp(38)));
    bar.addView(mDayLabel, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(38)));
    bar.addView(mDayNext, new LinearLayout.LayoutParams(dp(38), dp(38)));
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(38));
    lp.rightMargin = dp(14);
    bar.setLayoutParams(lp);
    return bar;
  }

  private void updateDayBar(long today)
  {
    mDayLabel.setText(dayLabel(mDay, today));
    boolean canGoNext = mDay < today;
    mDayNext.setTextColor(canGoNext ? mColors.text : mColors.textDim);
    mDayNext.setAlpha(canGoNext ? 1f : 0.4f);
  }

  @NonNull
  private TextView dayButton(@NonNull String arrow, boolean enabled)
  {
    TextView b = text(arrow, 15, true, enabled ? mColors.text : mColors.textDim);
    b.setGravity(Gravity.CENTER);
    b.setAlpha(enabled ? 1f : 0.4f);
    return b;
  }

  private void pickDay(long today)
  {
    Calendar c = Calendar.getInstance();
    c.setTimeInMillis(mDay);
    DatePickerDialog dialog = new DatePickerDialog(this, (view, year, month, dayOfMonth) -> {
      Calendar picked = Calendar.getInstance();
      picked.clear();
      picked.set(year, month, dayOfMonth);
      mDay = Math.min(picked.getTimeInMillis(), today);
      render();
    }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH));
    dialog.getDatePicker().setMaxDate(System.currentTimeMillis());
    dialog.show();
  }

  @NonNull
  private static String dayLabel(long day, long today)
  {
    if (day == today)
      return MotoI18n.t("Today");
    if (day == previousDay(today))
      return MotoI18n.t("Yesterday");
    Calendar c = Calendar.getInstance();
    c.setTimeInMillis(day);
    Calendar now = Calendar.getInstance();
    String pattern = c.get(Calendar.YEAR) == now.get(Calendar.YEAR) ? "EEE, d MMM" : "EEE, d MMM yyyy";
    return new SimpleDateFormat(pattern, MotoI18n.locale()).format(new Date(day));
  }

  @NonNull
  private View summaryCard(@NonNull String label, @NonNull List<MotoTrips.Trip> trips, long from, long to)
  {
    double meters = 0;
    long ms = 0;
    int count = 0;
    for (MotoTrips.Trip t : trips)
      if (t.start >= from && t.start <= to)
      {
        meters += t.meters;
        ms += t.end - t.start;
        count++;
      }
    LinearLayout card = new LinearLayout(this);
    card.setOrientation(LinearLayout.VERTICAL);
    card.setPadding(dp(12), dp(8), dp(12), dp(8));
    card.setBackground(MotoColors.rounded(mColors.card, dp(14)));
    card.addView(text(label, 12, false, mColors.textDim));
    card.addView(text(km(meters), 22, true, mColors.text));
    card.addView(text(count + (count == 1 ? MotoI18n.t(" trip · ") : MotoI18n.t(" trips · ")) + duration(ms), 12, false,
                      mColors.textDim));
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    lp.setMargins(dp(4), dp(2), dp(4), dp(2));
    card.setLayoutParams(lp);
    return card;
  }

  @NonNull
  private View tripRow(@NonNull MotoTrips.Trip t)
  {
    LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setPadding(dp(12), dp(10), dp(12), dp(10));
    // Lightens while pressed, so the row reads as tappable.
    int strokePx = Math.max(1, dp(1));
    android.graphics.drawable.GradientDrawable pressedBg = MotoColors.rounded(mColors.surfaceHigh, dp(16));
    pressedBg.setStroke(strokePx, mColors.hudStroke);
    android.graphics.drawable.GradientDrawable normalBg = MotoColors.rounded(mColors.card, dp(16));
    normalBg.setStroke(strokePx, mColors.hudStroke);
    android.graphics.drawable.StateListDrawable bg = new android.graphics.drawable.StateListDrawable();
    bg.addState(new int[] {android.R.attr.state_pressed}, pressedBg);
    bg.addState(new int[0], normalBg);
    row.setBackground(bg);
    LinearLayout.LayoutParams thumbLp = new LinearLayout.LayoutParams(dp(64), dp(54));
    thumbLp.rightMargin = dp(12);
    MotoRouteView thumb = new MotoRouteView(this, t.path, mColors.accent, false);
    thumb.setPlaceholder((mColors.textDim & 0x00FFFFFF) | 0x80000000);
    thumb.setRadarTheme(mColors);
    row.addView(thumb, thumbLp);
    LinearLayout head = new LinearLayout(this);
    head.setOrientation(LinearLayout.VERTICAL);
    LinearLayout timeLine = new LinearLayout(this);
    timeLine.setOrientation(LinearLayout.HORIZONTAL);
    timeLine.setGravity(Gravity.CENTER_VERTICAL);
    TextView timeView = text(time(t.start) + " – " + time(t.end), 16, true, mColors.text);
    timeView.setSingleLine(true);
    timeView.setEllipsize(android.text.TextUtils.TruncateAt.END);
    timeLine.addView(timeView);
    TextView periodPill = text(MotoI18n.t(periodOf(t.start)), 11, true, mColors.textDim);
    periodPill.setSingleLine(true);
    periodPill.setEllipsize(android.text.TextUtils.TruncateAt.END);
    periodPill.setPadding(dp(7), dp(2), dp(7), dp(2));
    android.graphics.drawable.GradientDrawable pillBg = MotoColors.rounded(mColors.background, dp(6));
    pillBg.setStroke(strokePx, mColors.hudStroke);
    periodPill.setBackground(pillBg);
    LinearLayout.LayoutParams pillLp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    pillLp.leftMargin = dp(8);
    timeLine.addView(periodPill, pillLp);
    head.addView(timeLine);
    TextView where = text("", 13, false, mColors.textDim);
    where.setSingleLine(true);
    where.setEllipsize(android.text.TextUtils.TruncateAt.END);
    where.setVisibility(View.GONE);
    head.addView(where);
    resolveFromTo(this, t.start, t.path, s -> {
      if (!isFinishing() && !isDestroyed() && !s.isEmpty())
      {
        where.setText(s);
        where.setVisibility(View.VISIBLE);
      }
    });
    LinearLayout.LayoutParams headLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 2.2f);
    headLp.rightMargin = dp(12);
    row.addView(head, headLp);
    row.addView(stat(km(t.meters), MotoI18n.t("distance")));
    row.addView(stat(duration(t.end - t.start), MotoI18n.t("duration")));
    row.addView(stat(Math.round(t.avgKmh()) + " km/h", MotoI18n.t("average")));
    row.addView(stat(Math.round(t.maxKmh) + " km/h", MotoI18n.t("top speed"), mColors.accent));
    TextView chevron = text("›", 28, false, mColors.textDim);
    chevron.setPadding(dp(8), 0, 0, dp(4));
    row.addView(chevron);
    row.setOnClickListener(v
                           -> startActivity(new android.content.Intent(this, MotoTripDetailActivity.class)
                                                .putExtra(MotoTripDetailActivity.EXTRA_START, t.start)));
    row.setOnLongClickListener(v -> {
      new AlertDialog.Builder(this)
          .setMessage(MotoI18n.t("Delete this trip?"))
          .setPositiveButton(MotoI18n.t("Delete"),
                             (d, w) -> {
                               MotoTrips.get(this).delete(t);
                               render();
                             })
          .setNegativeButton(MotoI18n.t("Cancel"), null)
          .show();
      return true;
    });
    LinearLayout.LayoutParams lp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    lp.setMargins(dp(4), dp(4), dp(4), dp(4));
    row.setLayoutParams(lp);
    return row;
  }

  /// Resolves {@code "Start street → End street"} asynchronously via offline {@code poi.db}, cached by {@code tripKey}.
  static void resolveFromTo(@NonNull Context context, long tripKey, @NonNull double[] path,
                            @NonNull Consumer<String> onResult)
  {
    if (path.length < 4)
    {
      onResult.accept("");
      return;
    }
    String cached = FROM_TO_CACHE.get(tripKey);
    if (cached != null)
    {
      onResult.accept(cached);
      return;
    }
    final Context appCtx = context.getApplicationContext();
    FROM_TO_EXEC.execute(() -> {
      SqlitePoiSearch.get().ensureLoaded(IslandPackManager.get(appCtx).mapsDir());
      String from = MotoPlaces.spotName(path[0], path[1]);
      String to = MotoPlaces.spotName(path[path.length - 2], path[path.length - 1]);
      String resolved;
      if (from.isEmpty() && to.isEmpty())
        resolved = "";
      else if (from.isEmpty())
        resolved = to;
      else if (to.isEmpty() || from.equals(to))
        resolved = from;
      else
        resolved = from + " → " + to;
      if (!resolved.isEmpty())
        FROM_TO_CACHE.put(tripKey, resolved);
      MAIN.post(() -> onResult.accept(resolved));
    });
  }

  @NonNull
  private static String periodOf(long millis)
  {
    Calendar cal = Calendar.getInstance();
    cal.setTimeInMillis(millis);
    int hour = cal.get(Calendar.HOUR_OF_DAY);
    if (hour >= 5 && hour < 12)
      return "Morning";
    if (hour >= 12 && hour < 18)
      return "Afternoon";
    return "Night";
  }

  @NonNull
  private View stat(@NonNull String value, @NonNull String label)
  {
    return stat(value, label, mColors.text);
  }

  @NonNull
  private View stat(@NonNull String value, @NonNull String label, int valueColor)
  {
    LinearLayout col = new LinearLayout(this);
    col.setOrientation(LinearLayout.VERTICAL);
    TextView valView = text(value, 16, true, valueColor);
    valView.setSingleLine(true);
    valView.setEllipsize(android.text.TextUtils.TruncateAt.END);
    TextView lblView = text(label, 12, false, mColors.textDim);
    lblView.setSingleLine(true);
    lblView.setEllipsize(android.text.TextUtils.TruncateAt.END);
    col.addView(valView);
    col.addView(lblView);
    col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.85f));
    return col;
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

  @NonNull
  static String km(double meters)
  {
    return meters < 1000 ? Math.round(meters) + " m" : String.format(Locale.ENGLISH, "%.1f km", meters / 1000.0);
  }

  @NonNull
  private static String duration(long ms)
  {
    long min = Math.max(0, Math.round(ms / 60000.0));
    return min >= 60 ? (min / 60) + MotoI18n.t(" h ") + (min % 60) + " min" : min + " min";
  }

  @NonNull
  private static String time(long ms)
  {
    return new SimpleDateFormat("HH:mm", Locale.ENGLISH).format(new Date(ms));
  }

  static long startOfWeek()
  {
    Calendar c = Calendar.getInstance();
    c.setTimeInMillis(startOfDay(0));
    // Weeks start on Monday.
    int back = (c.get(Calendar.DAY_OF_WEEK) - Calendar.MONDAY + 7) % 7;
    c.add(Calendar.DAY_OF_MONTH, -back);
    return c.getTimeInMillis();
  }

  private static long startOfDay(int daysAgo)
  {
    Calendar c = Calendar.getInstance();
    c.set(Calendar.HOUR_OF_DAY, 0);
    c.set(Calendar.MINUTE, 0);
    c.set(Calendar.SECOND, 0);
    c.set(Calendar.MILLISECOND, 0);
    c.add(Calendar.DAY_OF_MONTH, -daysAgo);
    return c.getTimeInMillis();
  }

  // Calendar arithmetic rather than +/- 24 h, so days that are not 24 h long still land on midnight.
  private static long nextDay(long day)
  {
    return shiftDay(day, 1);
  }

  private static long previousDay(long day)
  {
    return shiftDay(day, -1);
  }

  private static long shiftDay(long day, int amount)
  {
    Calendar c = Calendar.getInstance();
    c.setTimeInMillis(day);
    c.add(Calendar.DAY_OF_MONTH, amount);
    return c.getTimeInMillis();
  }

  static long startOfMonth()
  {
    Calendar c = Calendar.getInstance();
    c.set(Calendar.DAY_OF_MONTH, 1);
    c.set(Calendar.HOUR_OF_DAY, 0);
    c.set(Calendar.MINUTE, 0);
    c.set(Calendar.SECOND, 0);
    c.set(Calendar.MILLISECOND, 0);
    return c.getTimeInMillis();
  }
}
