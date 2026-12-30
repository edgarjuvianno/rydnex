package id.moto.nav.moto;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AutoCompleteTextView;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import id.moto.nav.R;
import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/// Oil-change reminders, fuel economy and service notes on top of the
/// recorded Trip History. All derived values come from MotoMaintenanceLog.
public final class MotoMaintenanceActivity extends AppCompatActivity
{
  private MotoColors mColors;
  private LinearLayout mLeft;
  private LinearLayout mChips;
  private LinearLayout mList;
  @Nullable
  private MotoMaintenanceLog.Type mFilter;

  private List<MotoMaintenanceLog.Entry> mEntries = new ArrayList<>();
  private List<MotoTrips.Trip> mTrips = new ArrayList<>();
  private MotoMaintenanceLog.OilInfo mOil = new MotoMaintenanceLog.OilInfo();
  private MotoMaintenanceLog.FuelInfo mFuel = new MotoMaintenanceLog.FuelInfo();
  private int mIntervalKm = MotoMaintenanceLog.DEFAULT_INTERVAL_KM;
  private int mIntervalMonths = MotoMaintenanceLog.DEFAULT_INTERVAL_MONTHS;
  private boolean mFuelL100;

  private int dp(int value)
  {
    return MotoUiScale.dp(this, value);
  }

  @Override
  protected void onCreate(Bundle savedInstanceState)
  {
    super.onCreate(savedInstanceState);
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
    TextView title = text(MotoI18n.t("Maintenance"), 22, true, mColors.text);
    title.setPadding(dp(12), 0, 0, 0);
    header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    header.addView(new MotoHeaderStatus(this, mColors));
    root.addView(header);

    LinearLayout body = new LinearLayout(this);
    body.setOrientation(LinearLayout.HORIZONTAL);
    body.setPadding(dp(12), dp(4), dp(12), dp(12));

    ScrollView leftScroll = new ScrollView(this);
    leftScroll.setVerticalScrollBarEnabled(false);
    mLeft = new LinearLayout(this);
    mLeft.setOrientation(LinearLayout.VERTICAL);
    leftScroll.addView(mLeft);
    body.addView(leftScroll, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

    LinearLayout right = card();
    LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.15f);
    rightLp.leftMargin = dp(12);
    body.addView(right, rightLp);

    LinearLayout rightHead = new LinearLayout(this);
    rightHead.setOrientation(LinearLayout.HORIZONTAL);
    rightHead.setGravity(Gravity.CENTER_VERTICAL);
    rightHead.setPadding(0, 0, 0, dp(8));

    mChips = new LinearLayout(this);
    mChips.setOrientation(LinearLayout.HORIZONTAL);
    mChips.setGravity(Gravity.CENTER_VERTICAL);
    rightHead.addView(mChips, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

    TextView addService =
        pillButtonWithIcon(MotoI18n.t("+ Service note"), R.drawable.ic_moto_wrench, mColors.surfaceHigh, mColors.text);
    addService.setOnClickListener(v -> showServiceDialog(null));
    LinearLayout.LayoutParams addLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
    addLp.leftMargin = dp(6);
    rightHead.addView(addService, addLp);
    right.addView(rightHead);

    ScrollView listScroll = new ScrollView(this);
    listScroll.setVerticalScrollBarEnabled(false);
    mList = new LinearLayout(this);
    mList.setOrientation(LinearLayout.VERTICAL);
    listScroll.addView(mList);
    right.addView(listScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

    root.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

    ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
      Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
      v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
      return WindowInsetsCompat.CONSUMED;
    });
    setContentView(root);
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

  // ------------------------------------------------------------ rendering

  private void render()
  {
    mEntries = MotoMaintenanceLog.load(this);
    mTrips = MotoTrips.get(this).load();
    mIntervalKm = MotoMaintenanceLog.intervalKm(this);
    mIntervalMonths = MotoMaintenanceLog.intervalMonths(this);
    mFuelL100 = MotoMaintenanceLog.fuelL100(this);
    long today = LocalDate.now().toEpochDay();
    mOil = MotoMaintenanceLog.oilInfo(mEntries, mTrips, today, mIntervalKm, mIntervalMonths,
                                      MotoMaintenanceLog.dueKm(this), MotoMaintenanceLog.dueDays(this));
    mFuel = MotoMaintenanceLog.fuelInfo(mEntries, mTrips);

    mLeft.removeAllViews();
    mLeft.addView(oilCard());
    mLeft.addView(fuelCard());
    renderList();
  }

  @NonNull
  private View oilCard()
  {
    LinearLayout card = card();
    int color = oilColor(mOil.kind);

    LinearLayout head = new LinearLayout(this);
    head.setGravity(Gravity.CENTER_VERTICAL);
    head.addView(icon(R.drawable.ic_moto_drop, mColors.accent, dp(22)));
    TextView title = text(MotoI18n.t("Oil Change"), 16, true, mColors.text);
    LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    titleLp.leftMargin = dp(8);
    title.setLayoutParams(titleLp);
    head.addView(title);

    if (mOil.kind == MotoMaintenanceLog.OilKind.DUE_SOON || mOil.kind == MotoMaintenanceLog.OilKind.OVERDUE
        || mOil.kind == MotoMaintenanceLog.OilKind.OK)
    {
      String badge = switch (mOil.kind)
      {
        case DUE_SOON -> MotoI18n.t("Due soon");
        case OVERDUE -> MotoI18n.t("Overdue");
        default -> MotoI18n.t("OK");
      };
      TextView pill = text(badge.toUpperCase(Locale.ENGLISH), 11, true, 0xFFFFFFFF);
      pill.setBackground(MotoColors.rounded(color, dp(10)));
      pill.setPadding(dp(8), dp(3), dp(8), dp(3));
      head.addView(pill);
    }

    ImageView gearBtn = icon(R.drawable.ic_settings, mColors.textDim, dp(36));
    gearBtn.setPadding(dp(8), dp(8), dp(8), dp(8));
    gearBtn.setContentDescription(MotoI18n.t("Reminder settings"));
    gearBtn.setOnClickListener(v -> showReminderDialog());
    LinearLayout.LayoutParams gearLp = new LinearLayout.LayoutParams(dp(36), dp(36));
    gearLp.leftMargin = dp(6);
    gearBtn.setLayoutParams(gearLp);
    head.addView(gearBtn);

    card.addView(head);

    LinearLayout meterRow = new LinearLayout(this);
    meterRow.setOrientation(LinearLayout.HORIZONTAL);
    LinearLayout.LayoutParams rowLp =
        new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    rowLp.topMargin = dp(4);
    meterRow.setLayoutParams(rowLp);

    boolean hasOil = mOil.lastOil != null;
    LinearLayout distCol = new LinearLayout(this);
    distCol.setOrientation(LinearLayout.VERTICAL);
    LinearLayout.LayoutParams distLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
    distLp.rightMargin = dp(5);
    distCol.setLayoutParams(distLp);
    String distLabel =
        MotoI18n.t("Distance: ") + (hasOil ? grouped(mOil.distKm) : "0") + " / " + grouped(mIntervalKm) + " km";
    addMeter(distCol, distLabel, hasOil ? mOil.progressKm : 0f, color);

    LinearLayout timeCol = new LinearLayout(this);
    timeCol.setOrientation(LinearLayout.VERTICAL);
    LinearLayout.LayoutParams timeLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
    timeLp.leftMargin = dp(5);
    timeCol.setLayoutParams(timeLp);
    String timeLabel = hasOil
                         ? MotoI18n.t("Time: ") + String.format(Locale.US, "%.1f", mOil.monthsUsed) + " / "
                               + String.format(Locale.US, "%.1f", (double) mIntervalMonths) + " " + MotoI18n.t("months")
                         : MotoI18n.t("Time: ") + "0 / " + (mIntervalMonths * 30) + " d";
    addMeter(timeCol, timeLabel, hasOil ? mOil.progressTime : 0f, color);

    meterRow.addView(distCol);
    meterRow.addView(timeCol);
    card.addView(meterRow);

    String infoText;
    if (!hasOil)
    {
      infoText = MotoI18n.t("No oil logged yet. Log a change to start the reminder.");
    }
    else
    {
      String last = MotoI18n.t("Last: ") + dateFmt(mOil.lastOil.dateDay);
      String brand = mOil.lastOil.brand;
      infoText = (brand.isEmpty() ? "" : brand + " · ") + volFmt(mOil.lastOil.volumeL) + " · " + last;
    }

    LinearLayout bottomRow = new LinearLayout(this);
    bottomRow.setOrientation(LinearLayout.HORIZONTAL);
    bottomRow.setGravity(Gravity.CENTER_VERTICAL);
    LinearLayout.LayoutParams bottomLp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    bottomLp.topMargin = dp(8);
    bottomRow.setLayoutParams(bottomLp);

    TextView lastLine = text(infoText, 12, false, mColors.textDim);
    lastLine.setMaxLines(2);
    lastLine.setEllipsize(android.text.TextUtils.TruncateAt.END);
    LinearLayout.LayoutParams lastLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    lastLp.rightMargin = dp(8);
    bottomRow.addView(lastLine, lastLp);

    TextView log =
        pillButtonWithIcon(MotoI18n.t("Log Oil Change"), R.drawable.ic_moto_drop, mColors.accent, mColors.onAccent);
    log.setOnClickListener(v -> showOilDialog(null));
    bottomRow.addView(log, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(38)));
    card.addView(bottomRow);
    return card;
  }

  @NonNull
  private View fuelCard()
  {
    LinearLayout card = card();
    LinearLayout.LayoutParams cardLp = (LinearLayout.LayoutParams) card.getLayoutParams();
    cardLp.topMargin = dp(8);
    card.setLayoutParams(cardLp);

    LinearLayout head = new LinearLayout(this);
    head.setOrientation(LinearLayout.HORIZONTAL);
    head.setGravity(Gravity.CENTER_VERTICAL);
    head.addView(icon(R.drawable.ic_moto_fuel, mColors.accent, dp(22)));

    TextView title = text(MotoI18n.t("Fuel Economy"), 16, true, mColors.text);
    LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    titleLp.leftMargin = dp(8);
    titleLp.rightMargin = dp(8);
    title.setLayoutParams(titleLp);
    head.addView(title);

    LinearLayout formatRow = new LinearLayout(this);
    formatRow.setOrientation(LinearLayout.HORIZONTAL);
    formatRow.setGravity(Gravity.CENTER_VERTICAL);
    formatRow.setBackground(MotoColors.rounded(mColors.surfaceHigh, dp(15)));
    formatRow.setPadding(dp(2), dp(2), dp(2), dp(2));
    formatRow.addView(formatChip("km/L", !mFuelL100, v -> {
      MotoMaintenanceLog.saveFuelFormat(this, false);
      render();
    }));

    TextView other = formatChip("L/100 km", mFuelL100, v -> {
      MotoMaintenanceLog.saveFuelFormat(this, true);
      render();
    });
    LinearLayout.LayoutParams otherLp = (LinearLayout.LayoutParams) other.getLayoutParams();
    otherLp.leftMargin = dp(2);
    formatRow.addView(other, otherLp);

    head.addView(formatRow);
    card.addView(head);

    LinearLayout bottomRow = new LinearLayout(this);
    bottomRow.setOrientation(LinearLayout.HORIZONTAL);
    bottomRow.setGravity(Gravity.CENTER_VERTICAL);
    LinearLayout.LayoutParams bottomLp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    bottomLp.topMargin = dp(8);
    bottomRow.setLayoutParams(bottomLp);

    LinearLayout statsCol = new LinearLayout(this);
    statsCol.setOrientation(LinearLayout.VERTICAL);
    LinearLayout.LayoutParams statsLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    statsLp.rightMargin = dp(8);
    statsCol.setLayoutParams(statsLp);

    String avg = mFuel.avgKmPerL > 0 ? effFmt(mFuel.avgKmPerL) : "—";
    TextView avgView = text(avg, 24, true, mColors.text);
    avgView.setMaxLines(1);
    avgView.setEllipsize(android.text.TextUtils.TruncateAt.END);
    statsCol.addView(avgView);

    String lastLine;
    if (mFuel.lastFuel == null)
      lastLine = MotoI18n.t("No refuels logged yet.");
    else
    {
      Double seg = mFuel.segmentKm.get(mFuel.lastFuel.id);
      lastLine = MotoI18n.t("Last: ") + volFmt(mFuel.lastFuel.volumeL)
               + (seg != null ? " · " + grouped(seg) + " km" : "") + " · " + dateFmt(mFuel.lastFuel.dateDay);
    }
    TextView last = text(lastLine, 12, false, mColors.textDim);
    last.setMaxLines(2);
    last.setEllipsize(android.text.TextUtils.TruncateAt.END);
    statsCol.addView(last);
    bottomRow.addView(statsCol);

    TextView log =
        pillButtonWithIcon(MotoI18n.t("Log Refuel"), R.drawable.ic_moto_fuel, mColors.accent, mColors.onAccent);
    log.setOnClickListener(v -> showFuelDialog(null));
    bottomRow.addView(log, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(38)));
    card.addView(bottomRow);
    return card;
  }

  private void renderList()
  {
    mList.removeAllViews();
    LinearLayout chips = mChips;
    chips.removeAllViews();
    chips.addView(chip(MotoI18n.t("All"), mFilter == null, () -> {
      mFilter = null;
      renderList();
    }));
    chips.addView(chip(MotoI18n.t("Oil"), mFilter == MotoMaintenanceLog.Type.OIL, () -> {
      mFilter = MotoMaintenanceLog.Type.OIL;
      renderList();
    }));
    chips.addView(chip(MotoI18n.t("Fuel"), mFilter == MotoMaintenanceLog.Type.FUEL, () -> {
      mFilter = MotoMaintenanceLog.Type.FUEL;
      renderList();
    }));
    chips.addView(chip(MotoI18n.t("Service"), mFilter == MotoMaintenanceLog.Type.SERVICE, () -> {
      mFilter = MotoMaintenanceLog.Type.SERVICE;
      renderList();
    }));

    List<MotoMaintenanceLog.Entry> sorted = MotoMaintenanceLog.sortedCopy(mEntries);
    boolean any = false;
    for (int i = sorted.size() - 1; i >= 0; i--)
    {
      MotoMaintenanceLog.Entry e = sorted.get(i);
      if (mFilter != null && e.type != mFilter)
        continue;
      any = true;
      mList.addView(entryRow(e));
    }
    if (!any)
    {
      LinearLayout emptyBox = new LinearLayout(this);
      emptyBox.setOrientation(LinearLayout.VERTICAL);
      emptyBox.setGravity(Gravity.CENTER_HORIZONTAL);
      emptyBox.setPadding(dp(12), dp(24), dp(12), dp(12));
      emptyBox.addView(icon(R.drawable.ic_moto_wrench, mColors.textDim, dp(28)));

      TextView emptyTitle = text(MotoI18n.t("No maintenance entries yet"), 14, true, mColors.text);
      emptyTitle.setGravity(Gravity.CENTER);
      emptyTitle.setPadding(0, dp(8), 0, dp(4));
      emptyBox.addView(emptyTitle);

      TextView emptySub =
          text(MotoI18n.t(id.moto.nav.BuildConfig.MOTO_CAR ? "Log oil, fuel, or service notes to track car health."
                                                           : "Log oil, fuel, or service notes to track bike health."),
               12, false, mColors.textDim);
      emptySub.setGravity(Gravity.CENTER);
      emptyBox.addView(emptySub);

      mList.addView(emptyBox, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                            ViewGroup.LayoutParams.WRAP_CONTENT));
    }
  }

  @NonNull
  private View entryRow(@NonNull MotoMaintenanceLog.Entry e)
  {
    LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setPadding(dp(12), dp(10), dp(12), dp(10));
    android.graphics.drawable.StateListDrawable bg = new android.graphics.drawable.StateListDrawable();
    bg.addState(new int[] {android.R.attr.state_pressed}, MotoColors.rounded(mColors.surfaceHigh, dp(16)));
    bg.addState(new int[0], MotoColors.rounded(mColors.card, dp(16)));
    row.setBackground(bg);
    row.setOnClickListener(v -> {
      switch (e.type)
      {
      case OIL -> showOilDialog(e);
      case FUEL -> showFuelDialog(e);
      case SERVICE -> showServiceDialog(e);
      }
    });

    int iconRes = switch (e.type)
    {
      case OIL -> R.drawable.ic_moto_drop;
      case FUEL -> R.drawable.ic_moto_fuel;
      case SERVICE -> R.drawable.ic_moto_wrench;
    };
    row.addView(iconCircle(iconRes));

    LinearLayout texts = new LinearLayout(this);
    texts.setOrientation(LinearLayout.VERTICAL);
    LinearLayout.LayoutParams textsLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    textsLp.leftMargin = dp(12);
    texts.setLayoutParams(textsLp);
    String title = switch (e.type)
    {
      case OIL -> MotoI18n.t("Oil Change");
      case FUEL -> MotoI18n.t("Fuel Refill");
      case SERVICE -> e.title.isEmpty() ? MotoI18n.t("Service Note") : e.title;
    };
    texts.addView(text(dateFmt(e.dateDay) + " · " + title, 15, true, mColors.text));
    TextView sub = text(subtitle(e), 13, false, mColors.textDim);
    sub.setMaxLines(2);
    sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
    texts.addView(sub);
    row.addView(texts);

    ImageView del = new ImageView(this);
    del.setImageResource(android.R.drawable.ic_menu_delete);
    del.setColorFilter(mColors.textDim);
    int pad = dp(8);
    del.setPadding(pad, pad, pad, pad);
    del.setContentDescription(MotoI18n.t("Delete"));
    android.util.TypedValue out = new android.util.TypedValue();
    if (getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, out, true))
      del.setBackgroundResource(out.resourceId);
    del.setOnClickListener(v -> confirmDelete(e));

    LinearLayout.LayoutParams delLp = new LinearLayout.LayoutParams(dp(36), dp(36));
    delLp.leftMargin = dp(6);
    row.addView(del, delLp);

    LinearLayout.LayoutParams lp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    lp.bottomMargin = dp(8);
    row.setLayoutParams(lp);
    return row;
  }

  @NonNull
  private String subtitle(@NonNull MotoMaintenanceLog.Entry e)
  {
    double odo = MotoMaintenanceLog.odometerKm(mTrips, e.dateDay);
    String odoPart = odo >= 0 ? " (" + grouped(odo) + " km)" : "";
    return switch (e.type)
    {
      case OIL -> (e.brand.isEmpty() ? MotoI18n.t("Oil Change") : e.brand) + " · " + volFmt(e.volumeL) + odoPart;
      case FUEL ->
      {
        Double seg = mFuel.segmentKm.get(e.id);
        if (seg != null)
          yield volFmt(e.volumeL) + " · " + effFmt(seg / e.volumeL) + " (" + grouped(seg) + MotoI18n.t(" km since last")
              + ")";
        yield volFmt(e.volumeL)
            + (isFirstFuel(e) ? " · " + MotoI18n.t("Baseline refuel") : " · " + MotoI18n.t("no trip data"));
      }
      case SERVICE -> (!e.note.isEmpty() ? e.note : e.title) + odoPart;
    };
  }

  private boolean isFirstFuel(@NonNull MotoMaintenanceLog.Entry e)
  {
    for (MotoMaintenanceLog.Entry x : MotoMaintenanceLog.sortedCopy(mEntries))
      if (x.type == MotoMaintenanceLog.Type.FUEL)
        return x.id.equals(e.id);
    return false;
  }

  private void confirmDelete(@NonNull MotoMaintenanceLog.Entry e)
  {
    new AlertDialog.Builder(this)
        .setMessage(MotoI18n.t("Delete ") + entryLabel(e) + "?")
        .setPositiveButton(MotoI18n.t("Delete"),
                           (d, w) -> {
                             mEntries.removeIf(x -> x.id.equals(e.id));
                             MotoMaintenanceLog.save(this, mEntries);
                             render();
                           })
        .setNegativeButton(MotoI18n.t("Cancel"), null)
        .show();
  }

  @NonNull
  private String entryLabel(@NonNull MotoMaintenanceLog.Entry e)
  {
    return switch (e.type)
    {
      case OIL -> MotoI18n.t("Oil Change");
      case FUEL -> MotoI18n.t("Fuel Refill");
      case SERVICE -> e.title.isEmpty() ? MotoI18n.t("Service Note") : e.title;
    };
  }

  // ------------------------------------------------------------ dialogs

  private void showOilDialog(@Nullable MotoMaintenanceLog.Entry existing)
  {
    LinearLayout form = dialogCard(R.drawable.ic_moto_drop,
                                   existing == null ? MotoI18n.t("Log Oil Change") : MotoI18n.t("Edit Oil Change"));
    long[] day = {existing != null ? existing.dateDay : LocalDate.now().toEpochDay()};
    form.addView(fieldLabel(MotoI18n.t("Date")));
    form.addView(dateField(day));

    form.addView(fieldLabel(MotoI18n.t("Oil brand & spec")));
    AutoCompleteTextView brand = input(MotoI18n.t(id.moto.nav.BuildConfig.MOTO_CAR ? "Shell Helix Ultra 0W-20"
                                                                                   : "Motul GP Power 10W-40"));
    brand.setSingleLine(true);
    brand.setText(existing != null ? existing.brand : "");
    brand.setAdapter(new android.widget.ArrayAdapter<>(this, android.R.layout.simple_dropdown_item_1line,
                                                       MotoMaintenanceLog.brands(mEntries)));
    brand.setThreshold(1);
    form.addView(brand);

    form.addView(fieldLabel(MotoI18n.t("Volume (liters)")));
    double[] volume = {existing != null && existing.volumeL > 0 ? existing.volumeL
                                                               : id.moto.nav.BuildConfig.MOTO_CAR ? 4.0 : 1.2};
    TextView volumeText = text(volFmt(volume[0]), 17, true, mColors.text);
    form.addView(volumeStepper(volume, volumeText));

    TextView hint =
        text(MotoI18n.t("Reminder triggers on whichever target is reached first based on Trip History: every ")
                 + grouped(mIntervalKm) + MotoI18n.t(" km / ") + mIntervalMonths + MotoI18n.t(" months"),
             13, false, mColors.textDim);
    hint.setPadding(0, dp(12), 0, 0);
    form.addView(hint);

    AlertDialog dialog = dialog(form);
    addDialogButtons(form, () -> dialog.dismiss(), () -> {
      MotoMaintenanceLog.Entry e = resolveEntry(existing, MotoMaintenanceLog.Type.OIL, day[0]);
      e.brand = brand.getText().toString().trim();
      e.volumeL = Math.round(volume[0] * 10) / 10.0;
      upsert(e);
      dialog.dismiss();
      render();
    });
    dialog.show();
  }

  private void showFuelDialog(@Nullable MotoMaintenanceLog.Entry existing)
  {
    LinearLayout form =
        dialogCard(R.drawable.ic_moto_fuel, existing == null ? MotoI18n.t("Log Refuel") : MotoI18n.t("Edit Refuel"));
    long[] day = {existing != null ? existing.dateDay : LocalDate.now().toEpochDay()};
    form.addView(fieldLabel(MotoI18n.t("Date")));
    form.addView(dateField(day));

    form.addView(fieldLabel(MotoI18n.t("Volume (liters)")));
    double[] volume = {existing != null && existing.volumeL > 0 ? existing.volumeL
                                                               : id.moto.nav.BuildConfig.MOTO_CAR ? 30.0 : 5.0};
    TextView volumeText = text(volFmt(volume[0]), 17, true, mColors.text);
    form.addView(volumeStepper(volume, volumeText, id.moto.nav.BuildConfig.MOTO_CAR ? 0.5 : 0.1));

    form.addView(fieldLabel(MotoI18n.t("Distance since last refuel (km, optional)")));
    EditText manual = input(MotoI18n.t("From Trip History"));
    manual.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
    manual.setSingleLine(true);
    if (existing != null && existing.manualKm != null)
      manual.setText(existing.manualKm == Math.rint(existing.manualKm) ? String.valueOf(existing.manualKm.longValue())
                                                                       : String.valueOf(existing.manualKm));
    form.addView(manual);
    TextView hint = text(MotoI18n.t("Leave empty to use Trip History. Set it when trips are missing or incomplete."),
                         13, false, mColors.textDim);
    hint.setPadding(0, dp(6), 0, 0);
    form.addView(hint);

    AlertDialog dialog = dialog(form);
    addDialogButtons(form, () -> dialog.dismiss(), () -> {
      MotoMaintenanceLog.Entry e = resolveEntry(existing, MotoMaintenanceLog.Type.FUEL, day[0]);
      e.volumeL = Math.round(volume[0] * 10) / 10.0;
      String raw = manual.getText().toString().trim();
      if (raw.isEmpty())
        e.manualKm = null;
      else
      {
        try
        {
          double v = Double.parseDouble(raw);
          e.manualKm = Double.isFinite(v) && v > 0 ? v : null;
        }
        catch (NumberFormatException ignored)
        {
          e.manualKm = null;
        }
      }
      upsert(e);
      dialog.dismiss();
      render();
    });
    dialog.show();
  }

  private void showServiceDialog(@Nullable MotoMaintenanceLog.Entry existing)
  {
    LinearLayout form = dialogCard(R.drawable.ic_moto_wrench, existing == null ? MotoI18n.t("Add Service / Part Note")
                                                                               : MotoI18n.t("Edit Service Note"));
    long[] day = {existing != null ? existing.dateDay : LocalDate.now().toEpochDay()};
    form.addView(fieldLabel(MotoI18n.t("Date")));
    form.addView(dateField(day));

    if (id.moto.nav.BuildConfig.MOTO_CAR)
      form.addView(servicePresets());
    form.addView(fieldLabel(MotoI18n.t("Title (optional)")));
    EditText title = input(MotoI18n.t("Service Note"));
    title.setSingleLine(true);
    title.setText(existing != null ? existing.title : "");
    form.addView(title);
    if (id.moto.nav.BuildConfig.MOTO_CAR)
      bindServicePresets(form, title);

    form.addView(fieldLabel(MotoI18n.t("Note")));
    EditText note = input("");
    note.setGravity(Gravity.TOP);
    note.setMinLines(3);
    note.setText(existing != null ? existing.note : "");
    form.addView(note);

    AlertDialog dialog = dialog(form);
    addDialogButtons(form, () -> dialog.dismiss(), () -> {
      MotoMaintenanceLog.Entry e = resolveEntry(existing, MotoMaintenanceLog.Type.SERVICE, day[0]);
      e.title = title.getText().toString().trim();
      e.note = note.getText().toString().trim();
      upsert(e);
      dialog.dismiss();
      render();
    });
    dialog.show();
  }

  @NonNull
  private static MotoMaintenanceLog.Entry resolveEntry(@Nullable MotoMaintenanceLog.Entry existing,
                                                       @NonNull MotoMaintenanceLog.Type type, long pickedDay)
  {
    long todayDay = LocalDate.now().toEpochDay();
    long clampedDay = Math.min(pickedDay, todayDay);
    MotoMaintenanceLog.Entry e = existing != null ? existing : MotoMaintenanceLog.Entry.create(type, clampedDay);
    if ((existing != null && existing.dateDay != clampedDay) || (existing == null && clampedDay != todayDay))
      e.timeMs = 0;
    e.dateDay = clampedDay;
    return e;
  }

  private void showReminderDialog()
  {
    LinearLayout form = dialogCard(R.drawable.ic_moto_drop, MotoI18n.t("Reminder settings"));
    int[] km = {mIntervalKm};
    int[] months = {mIntervalMonths};
    int[] dueKm = {MotoMaintenanceLog.dueKm(this)};
    int[] dueDays = {MotoMaintenanceLog.dueDays(this)};

    TextView kmText = text(grouped(km[0]), 17, true, mColors.text);
    TextView monthsText = text(String.valueOf(months[0]), 17, true, mColors.text);
    TextView dueKmText = text(grouped(dueKm[0]), 17, true, mColors.text);
    TextView dueDaysText = text(String.valueOf(dueDays[0]), 17, true, mColors.text);

    LinearLayout.LayoutParams cellLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    LinearLayout.LayoutParams rowLp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    rowLp.topMargin = dp(10);

    // Baris 1: Interval vs Warn (km)
    LinearLayout row1 = new LinearLayout(this);
    row1.setOrientation(LinearLayout.HORIZONTAL);
    LinearLayout c1 = new LinearLayout(this);
    c1.setOrientation(LinearLayout.VERTICAL);
    c1.setPadding(0, 0, dp(6), 0);
    c1.addView(fieldLabel(MotoI18n.t("Remind every (km)")));
    c1.addView(intStepper(km, 100, id.moto.nav.BuildConfig.MOTO_CAR ? 30_000 : 20_000, 100, kmText));
    LinearLayout c2 = new LinearLayout(this);
    c2.setOrientation(LinearLayout.VERTICAL);
    c2.setPadding(dp(6), 0, 0, 0);
    c2.addView(fieldLabel(MotoI18n.t("Warn me (km before due)")));
    c2.addView(intStepper(dueKm, 0, 5_000, 100, dueKmText));
    row1.addView(c1, cellLp);
    row1.addView(c2, cellLp);
    form.addView(row1);

    // Baris 2: Interval vs Warn (bulan/hari)
    LinearLayout row2 = new LinearLayout(this);
    row2.setOrientation(LinearLayout.HORIZONTAL);
    LinearLayout c3 = new LinearLayout(this);
    c3.setOrientation(LinearLayout.VERTICAL);
    c3.setPadding(0, 0, dp(6), 0);
    c3.addView(fieldLabel(MotoI18n.t("Remind every (months)")));
    c3.addView(intStepper(months, 1, 24, 1, monthsText));
    LinearLayout c4 = new LinearLayout(this);
    c4.setOrientation(LinearLayout.VERTICAL);
    c4.setPadding(dp(6), 0, 0, 0);
    c4.addView(fieldLabel(MotoI18n.t("Warn me (days before due)")));
    c4.addView(intStepper(dueDays, 0, 365, 1, dueDaysText));
    row2.addView(c3, cellLp);
    row2.addView(c4, cellLp);
    form.addView(row2, rowLp);

    TextView hint = text(MotoI18n.t("Reminder triggers on whichever target is reached first based on Trip History."),
                         13, false, mColors.textDim);
    hint.setPadding(0, dp(12), 0, 0);
    form.addView(hint);

    AlertDialog dialog = dialog(form, 720);
    addDialogButtons(form, () -> dialog.dismiss(), () -> {
      MotoMaintenanceLog.saveSettings(this, km[0], months[0], dueKm[0], dueDays[0], mFuelL100);
      dialog.dismiss();
      render();
    });
    dialog.show();
  }

  private void upsert(@NonNull MotoMaintenanceLog.Entry e)
  {
    boolean replaced = false;
    for (int i = 0; i < mEntries.size(); i++)
    {
      if (mEntries.get(i).id.equals(e.id))
      {
        mEntries.set(i, e);
        replaced = true;
        break;
      }
    }
    if (!replaced)
      mEntries.add(e);
    MotoMaintenanceLog.save(this, mEntries);
    mEntries = MotoMaintenanceLog.load(this);
  }

  // ------------------------------------------------------------ form pieces

  @NonNull
  private LinearLayout dialogCard(int iconRes, @NonNull String title)
  {
    LinearLayout form = new LinearLayout(this);
    form.setOrientation(LinearLayout.VERTICAL);
    form.setBackground(MotoColors.rounded(mColors.card, dp(20)));
    form.setPadding(dp(20), dp(16), dp(20), dp(16));
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(520), ViewGroup.LayoutParams.WRAP_CONTENT);
    form.setLayoutParams(lp);

    LinearLayout head = new LinearLayout(this);
    head.setGravity(Gravity.CENTER_VERTICAL);
    head.addView(icon(iconRes, mColors.accent, dp(24)));
    TextView t = text(title, 20, true, mColors.text);
    LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    titleLp.leftMargin = dp(10);
    t.setLayoutParams(titleLp);
    head.addView(t);
    TextView close = text("✕", 18, true, mColors.textDim);
    close.setPadding(dp(10), dp(8), dp(4), dp(8));
    head.addView(close);
    // dialog() wires the ✕ to dismiss once the AlertDialog exists.
    form.setTag(close);
    form.addView(head);
    return form;
  }

  @NonNull
  private AlertDialog dialog(@NonNull LinearLayout form)
  {
    return dialog(form, 540);
  }

  @NonNull
  private AlertDialog dialog(@NonNull LinearLayout form, int maxWidthDp)
  {
    ScrollView scroll = new ScrollView(this);
    scroll.setFillViewport(true);
    scroll.addView(
        form, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

    AlertDialog dialog = new AlertDialog.Builder(this).setView(scroll).create();
    TextView close = (TextView) form.getTag();
    if (close != null)
      close.setOnClickListener(v -> dialog.dismiss());

    dialog.setOnShowListener(d -> {
      android.view.Window w = dialog.getWindow();
      if (w == null)
        return;

      w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
      w.clearFlags(android.view.WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
      w.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);

      int marginDp = maxWidthDp > 540 ? 48 : 32;
      int width = Math.min(dp(maxWidthDp), getResources().getDisplayMetrics().widthPixels - dp(marginDp));
      int[] lastSize = {-1, -1};
      Runnable applyLayout = () ->
      {
        android.graphics.Rect r = new android.graphics.Rect();
        w.getDecorView().getWindowVisibleDisplayFrame(r);
        int visibleH = r.height() > 0 ? r.height() : getResources().getDisplayMetrics().heightPixels;
        int maxH = (int) (visibleH * 0.90f);

        scroll.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                       View.MeasureSpec.makeMeasureSpec(maxH, View.MeasureSpec.AT_MOST));
        int height = scroll.getMeasuredHeight() > maxH ? maxH : ViewGroup.LayoutParams.WRAP_CONTENT;
        if (width != lastSize[0] || height != lastSize[1])
        {
          lastSize[0] = width;
          lastSize[1] = height;
          w.setLayout(width, height);
        }

        View focused = form.findFocus();
        if (focused != null)
          scroll.post(()
                          -> scroll.requestChildRectangleOnScreen(
                              focused,
                              new android.graphics.Rect(0, 0, focused.getWidth(), focused.getHeight() + dp(24)),
                              false));
      };

      applyLayout.run();
      android.view.ViewTreeObserver.OnGlobalLayoutListener layoutListener = applyLayout::run;
      scroll.getViewTreeObserver().addOnGlobalLayoutListener(layoutListener);
      dialog.setOnDismissListener(dismissed -> {
        if (scroll.getViewTreeObserver().isAlive())
          scroll.getViewTreeObserver().removeOnGlobalLayoutListener(layoutListener);
      });
    });
    return dialog;
  }

  private void addDialogButtons(@NonNull LinearLayout form, @NonNull Runnable onCancel, @NonNull Runnable onSave)
  {
    LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setPadding(0, dp(18), 0, 0);
    TextView cancel = pillButton(MotoI18n.t("Cancel"), mColors.surfaceHigh, mColors.text);
    cancel.setOnClickListener(v -> onCancel.run());
    row.addView(cancel, new LinearLayout.LayoutParams(0, dp(48), 1f));
    TextView save = pillButton(MotoI18n.t("Save Log"), mColors.accent, mColors.onAccent);
    LinearLayout.LayoutParams saveLp = new LinearLayout.LayoutParams(0, dp(48), 1f);
    saveLp.leftMargin = dp(12);
    save.setLayoutParams(saveLp);
    save.setOnClickListener(v -> onSave.run());
    row.addView(save);
    form.addView(row);
  }

  @NonNull
  private TextView fieldLabel(@NonNull String s)
  {
    TextView t = text(s.toUpperCase(Locale.ENGLISH), 11, true, mColors.textDim);
    t.setPadding(0, dp(14), 0, dp(6));
    return t;
  }

  @NonNull
  private AutoCompleteTextView input(@NonNull String hint)
  {
    // AutoCompleteTextView everywhere: only the brand field gets an adapter.
    AutoCompleteTextView e = new AutoCompleteTextView(this);
    e.setHint(hint);
    e.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, MotoUiScale.sp(this, 16));
    e.setTextColor(mColors.text);
    e.setHintTextColor(mColors.textDim);
    e.setBackground(MotoColors.rounded(mColors.surfaceHigh, dp(12)));
    e.setPadding(dp(14), dp(12), dp(14), dp(12));
    e.setSingleLine(false);
    return e;
  }

  @NonNull
  private TextView dateField(@NonNull long[] dayHolder)
  {
    TextView f = text(dateFmt(dayHolder[0]), 16, false, mColors.text);
    f.setBackground(MotoColors.rounded(mColors.surfaceHigh, dp(12)));
    f.setPadding(dp(14), dp(12), dp(14), dp(12));
    f.setOnClickListener(v -> {
      LocalDate picked0 = LocalDate.ofEpochDay(dayHolder[0]);
      DatePickerDialog dialog = new DatePickerDialog(this, (view, year, month, dayOfMonth) -> {
        dayHolder[0] = LocalDate.of(year, month + 1, dayOfMonth).toEpochDay();
        f.setText(dateFmt(dayHolder[0]));
      }, picked0.getYear(), picked0.getMonthValue() - 1, picked0.getDayOfMonth());
      dialog.getDatePicker().setMaxDate(System.currentTimeMillis());
      dialog.show();
    });
    return f;
  }

  @NonNull
  private View volumeStepper(@NonNull double[] value, @NonNull TextView display)
  {
    return volumeStepper(value, display, 0.1);
  }

  private static final String[] CAR_SERVICE_PRESETS = {
      "Engine oil & filter", "Transmission / ATF", "AC & air filter", "Tire rotation & alignment", "Brake pads",
      "Radiator coolant", "12V Battery"};

  /// Empty scroller; bindServicePresets fills it once the Title field exists.
  @NonNull
  private View servicePresets()
  {
    android.widget.HorizontalScrollView scroll = new android.widget.HorizontalScrollView(this);
    scroll.setTag("service_presets");
    scroll.setHorizontalScrollBarEnabled(false);
    LinearLayout.LayoutParams lp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    lp.topMargin = dp(8);
    scroll.setLayoutParams(lp);
    return scroll;
  }

  private void bindServicePresets(@NonNull LinearLayout form, @NonNull EditText title)
  {
    View found = form.findViewWithTag("service_presets");
    if (!(found instanceof android.widget.HorizontalScrollView))
      return;
    LinearLayout pills = new LinearLayout(this);
    pills.setOrientation(LinearLayout.HORIZONTAL);
    for (String preset : CAR_SERVICE_PRESETS)
    {
      final String label = MotoI18n.t(preset);
      TextView pill = text(label, 13, true, mColors.text);
      pill.setSingleLine(true);
      pill.setEllipsize(android.text.TextUtils.TruncateAt.END);
      pill.setGravity(Gravity.CENTER);
      pill.setMinHeight(dp(44));
      pill.setPadding(dp(14), 0, dp(14), 0);
      pill.setBackground(MotoColors.rounded(mColors.surfaceHigh, dp(20)));
      pill.setOnClickListener(v -> {
        title.setText(label);
        title.setSelection(label.length());
      });
      LinearLayout.LayoutParams plp =
          new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
      plp.rightMargin = dp(6);
      pills.addView(pill, plp);
    }
    ((android.widget.HorizontalScrollView) found).addView(pills);
  }

  @NonNull
  private View volumeStepper(@NonNull double[] value, @NonNull TextView display, double delta)
  {
    LinearLayout row = new LinearLayout(this);
    row.setGravity(Gravity.CENTER_VERTICAL);
    TextView minus = stepButton("−");
    minus.setOnClickListener(v -> {
      value[0] = Math.max(0.1, Math.round((value[0] - delta) * 10) / 10.0);
      display.setText(volFmt(value[0]));
    });
    row.addView(minus, new LinearLayout.LayoutParams(dp(52), dp(48)));
    display.setGravity(Gravity.CENTER);
    row.addView(display, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    TextView plus = stepButton("+");
    plus.setOnClickListener(v -> {
      value[0] = Math.min(100.0, Math.round((value[0] + delta) * 10) / 10.0);
      display.setText(volFmt(value[0]));
    });
    row.addView(plus, new LinearLayout.LayoutParams(dp(52), dp(48)));
    return row;
  }

  @NonNull
  private View intStepper(@NonNull int[] value, int min, int max, int step, @NonNull TextView display)
  {
    LinearLayout row = new LinearLayout(this);
    row.setGravity(Gravity.CENTER_VERTICAL);
    TextView minus = stepButton("−");
    minus.setOnClickListener(v -> {
      value[0] = Math.max(min, value[0] - step);
      display.setText(grouped(value[0]));
    });
    row.addView(minus, new LinearLayout.LayoutParams(dp(52), dp(48)));
    display.setGravity(Gravity.CENTER);
    row.addView(display, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    TextView plus = stepButton("+");
    plus.setOnClickListener(v -> {
      value[0] = Math.min(max, value[0] + step);
      display.setText(grouped(value[0]));
    });
    row.addView(plus, new LinearLayout.LayoutParams(dp(52), dp(48)));
    return row;
  }

  @NonNull
  private TextView stepButton(@NonNull String glyph)
  {
    TextView b = text(glyph, 22, true, mColors.text);
    b.setGravity(Gravity.CENTER);
    b.setBackground(MotoColors.rounded(mColors.surfaceHigh, dp(12)));
    return b;
  }

  // ------------------------------------------------------------ pieces & formatting

  @NonNull
  private LinearLayout card()
  {
    LinearLayout card = new LinearLayout(this);
    card.setOrientation(LinearLayout.VERTICAL);
    card.setPadding(dp(14), dp(10), dp(14), dp(10));
    card.setBackground(MotoColors.rounded(mColors.card, dp(18)));
    card.setLayoutParams(
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    return card;
  }

  private void addMeter(@NonNull LinearLayout parent, @NonNull String label, float progress, int color)
  {
    LinearLayout row = new LinearLayout(this);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setPadding(0, dp(4), 0, dp(4));
    TextView l = text(label, 12, true, mColors.text);
    l.setMaxLines(1);
    l.setEllipsize(android.text.TextUtils.TruncateAt.END);
    l.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    row.addView(l);
    parent.addView(row);

    LinearLayout track = new LinearLayout(this);
    track.setOrientation(LinearLayout.HORIZONTAL);
    track.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(5)));
    track.setBackground(MotoColors.rounded(mColors.surfaceHigh, dp(3)));
    track.setClipToOutline(true);
    float p = Math.max(0f, Math.min(1f, progress));
    View fill = new View(this);
    fill.setBackground(MotoColors.rounded(color, dp(3)));
    track.addView(fill, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, p));
    View rest = new View(this);
    track.addView(rest, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f - p));
    parent.addView(track);
  }

  @NonNull
  private TextView pillButton(@NonNull String label, int bg, int fg)
  {
    TextView b = text(label, 16, true, fg);
    b.setGravity(Gravity.CENTER);
    b.setBackground(MotoColors.rounded(bg, dp(24)));
    b.setPadding(dp(18), dp(10), dp(18), dp(10));
    return b;
  }

  @NonNull
  private TextView pillButtonWithIcon(@NonNull String label, int iconRes, int bg, int fg)
  {
    TextView b = text(label, 13, true, fg);
    b.setGravity(Gravity.CENTER);
    b.setBackground(MotoColors.rounded(bg, dp(19)));
    b.setPadding(dp(14), 0, dp(14), 0);
    b.setMaxLines(1);
    b.setEllipsize(android.text.TextUtils.TruncateAt.END);
    android.graphics.drawable.Drawable d = androidx.core.content.ContextCompat.getDrawable(this, iconRes);
    if (d != null)
    {
      d = d.mutate();
      d.setTint(fg);
      int sz = dp(16);
      d.setBounds(0, 0, sz, sz);
      b.setCompoundDrawables(d, null, null, null);
    }
    b.setCompoundDrawablePadding(dp(6));
    return b;
  }

  @NonNull
  private TextView chip(@NonNull String label, boolean selected, @NonNull Runnable onClick)
  {
    int activeBg = (mColors.accent & 0x00FFFFFF) | (mColors.dark ? 0x33000000 : 0x1F000000);
    TextView c = text(label, 13, selected, selected ? mColors.accent : mColors.textDim);
    c.setBackground(MotoColors.rounded(selected ? activeBg : mColors.surfaceHigh, dp(14)));
    c.setPadding(dp(12), dp(6), dp(12), dp(6));
    c.setOnClickListener(v -> onClick.run());
    LinearLayout.LayoutParams lp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    lp.rightMargin = dp(6);
    c.setLayoutParams(lp);
    return c;
  }

  @NonNull
  private TextView formatChip(@NonNull String label, boolean selected, @NonNull View.OnClickListener onClick)
  {
    TextView c = text(label, 12, selected, selected ? mColors.text : mColors.textDim);
    c.setGravity(Gravity.CENTER);
    if (selected)
      c.setBackground(MotoColors.rounded(mColors.card, dp(13)));
    c.setPadding(dp(10), 0, dp(10), 0);
    c.setOnClickListener(onClick);
    c.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(26)));
    return c;
  }

  @NonNull
  private View iconCircle(int res)
  {
    FrameLayout circle = new FrameLayout(this);
    circle.setBackground(MotoColors.oval(mColors.surfaceHigh));
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(44), dp(44));
    circle.setLayoutParams(lp);
    ImageView img = new ImageView(this);
    img.setImageResource(res);
    img.setColorFilter(mColors.accent);
    FrameLayout.LayoutParams imgLp = new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER);
    circle.addView(img, imgLp);
    return circle;
  }

  @NonNull
  private ImageView icon(int res, int tint, int size)
  {
    ImageView img = new ImageView(this);
    img.setImageResource(res);
    img.setColorFilter(tint);
    img.setLayoutParams(new LinearLayout.LayoutParams(size, size));
    return img;
  }

  private int oilColor(@NonNull MotoMaintenanceLog.OilKind kind)
  {
    return switch (kind)
    {
      case OVERDUE -> mColors.bad;
      case DUE_SOON -> mColors.warn;
      case OK -> mColors.ok;
      case NONE -> mColors.accent;
    };
  }

  @NonNull
  private String effFmt(double kmPerL)
  {
    if (!(kmPerL > 0) || !Double.isFinite(kmPerL))
      return "—";
    return mFuelL100 ? String.format(Locale.US, "%.1f", 100.0 / kmPerL) + " L/100km"
                     : String.format(Locale.US, "%.1f", kmPerL) + " km/L";
  }

  @NonNull
  private static String volFmt(double liters)
  {
    return String.format(Locale.US, "%.1f", liters) + " L";
  }

  @NonNull
  private static String grouped(double value)
  {
    NumberFormat nf = NumberFormat.getNumberInstance(java.util.Locale.US);
    nf.setMaximumFractionDigits(0);
    return nf.format(value);
  }

  @NonNull
  private static String dateFmt(long epochDay)
  {
    java.util.Date d =
        java.util.Date.from(LocalDate.ofEpochDay(epochDay).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant());
    return new SimpleDateFormat("d MMM yyyy", MotoI18n.locale()).format(d);
  }

  @NonNull
  private TextView text(@NonNull String s, int sp, boolean bold, int color)
  {
    TextView t = new TextView(this);
    t.setText(s);
    t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, MotoUiScale.sp(this, sp));
    t.setTextColor(color);
    if (bold)
      t.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
    return t;
  }
}
