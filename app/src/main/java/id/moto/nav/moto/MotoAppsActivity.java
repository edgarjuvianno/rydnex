package id.moto.nav.moto;

import android.content.Intent;
import android.graphics.Typeface;
import android.location.Location;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.PagerSnapHelper;
import androidx.recyclerview.widget.RecyclerView;
import id.moto.nav.R;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executors;

// The menu: RYDNEX widgets stay fixed in a 4 x 3 grid on the left, apps page through a 4 x 3 grid on the right.
public final class MotoAppsActivity extends AppCompatActivity
{
  public static final String EXTRA_PICK_SLOT = "moto_pick_slot";
  private static final int ROWS = 3;

  private int mPickSlot = -1;
  private final List<MotoApps.Entry> mApps = new ArrayList<>();
  private MotoColors mColors;
  private RecyclerView.Adapter<RecyclerView.ViewHolder> mAdapter;
  private LinearLayout mDots;
  @Nullable
  private LinearLayout mWidgets;
  private int mPage;
  @Nullable
  private String mWeekKm;
  private String mFuelSub;

  private int dp(int value)
  {
    return MotoUiScale.dp(this, value);
  }

  private boolean picking()
  {
    return mPickSlot >= 0;
  }

  // Choosing a dock shortcut hides the widgets, so apps take the full width.
  private int columns()
  {
    return picking() ? 8 : 4;
  }

  private int pageSlots()
  {
    return columns() * ROWS;
  }

  @Override
  protected void onCreate(Bundle savedInstanceState)
  {
    super.onCreate(savedInstanceState);
    WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
    mColors = MotoColors.of(this);
    mPickSlot = getIntent().getIntExtra(EXTRA_PICK_SLOT, -1);

    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setBackgroundColor(mColors.screen);

    LinearLayout header = new LinearLayout(this);
    header.setOrientation(LinearLayout.HORIZONTAL);
    header.setGravity(Gravity.CENTER_VERTICAL);
    header.setPadding(dp(12), dp(10), dp(12), dp(8));
    header.addView(MotoColors.backButton(this, mColors.pill, mColors.text, v -> finish()), MotoColors.backParams(this));
    header.addView(title(picking() ? MotoI18n.t("Choose a shortcut") : MotoI18n.t("Menu")),
                   new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    if (picking())
      header.addView(button("Bluetooth", v -> pick(MotoApps.BLUETOOTH)));
    LinearLayout.LayoutParams slp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    slp.leftMargin = dp(20);
    header.addView(new MotoHeaderStatus(this, mColors), slp);
    root.addView(header);

    RecyclerView pages = new RecyclerView(this);
    pages.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
    new PagerSnapHelper().attachToRecyclerView(pages);
    mAdapter = new RecyclerView.Adapter<>() {
      @NonNull
      @Override
      public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType)
      {
        GridLayout grid = new GridLayout(MotoAppsActivity.this);
        grid.setColumnCount(columns());
        grid.setRowCount(ROWS);
        grid.setPadding(dp(6), 0, dp(6), 0);
        grid.setLayoutParams(
            new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return new RecyclerView.ViewHolder(grid) {};
      }

      @Override
      public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position)
      {
        fillPage((GridLayout) holder.itemView, position);
      }

      @Override
      public int getItemCount()
      {
        return pageCount();
      }
    };
    pages.setAdapter(mAdapter);
    pages.addOnScrollListener(new RecyclerView.OnScrollListener() {
      @Override
      public void onScrollStateChanged(@NonNull RecyclerView rv, int state)
      {
        if (state != RecyclerView.SCROLL_STATE_IDLE)
          return;
        int page = ((LinearLayoutManager) rv.getLayoutManager()).findFirstCompletelyVisibleItemPosition();
        if (page >= 0 && page != mPage)
        {
          mPage = page;
          renderDots();
        }
      }
    });
    LinearLayout body = new LinearLayout(this);
    body.setOrientation(LinearLayout.HORIZONTAL);
    if (!picking())
    {
      mWidgets = new LinearLayout(this);
      mWidgets.setOrientation(LinearLayout.VERTICAL);
      mWidgets.setPadding(dp(8), 0, dp(4), dp(8));
      body.addView(mWidgets, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
    }
    LinearLayout appsSide = new LinearLayout(this);
    appsSide.setOrientation(LinearLayout.VERTICAL);
    appsSide.setPadding(dp(4), dp(8), dp(4), dp(4));
    appsSide.setBackground(MotoColors.hudSolidSurface(this, mColors, 20));
    MotoColors.applyRoundOutline(appsSide, 20);
    appsSide.addView(pages, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
    mDots = new LinearLayout(this);
    mDots.setGravity(Gravity.CENTER);
    appsSide.addView(mDots, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(22)));
    LinearLayout.LayoutParams appsLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
    appsLp.setMargins(picking() ? dp(12) : dp(6), dp(5), dp(12), dp(13));
    body.addView(appsSide, appsLp);
    root.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

    ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
      Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
      v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
      return WindowInsetsCompat.CONSUMED;
    });
    setContentView(root);

    Executors.newSingleThreadExecutor().execute(() -> {
      List<MotoApps.Entry> loaded = MotoApps.load(getApplicationContext());
      String week = picking() ? null : weekKm();
      String fuelLine = picking() ? null : fuelSubLine();
      runOnUiThread(() -> {
        mApps.clear();
        mApps.addAll(loaded);
        if (week != null)
          mWeekKm = week;
        if (fuelLine != null)
          mFuelSub = fuelLine;
        mAdapter.notifyDataSetChanged();
        renderDots();
        fillWidgets();
      });
    });
  }

  private int pageCount()
  {
    return Math.max(1, (mApps.size() + pageSlots() - 1) / pageSlots());
  }

  // 2x2 Bento (Trips + Bookmarks | Maintenance + Trip planner) over a full-width Settings bar.
  private void fillWidgets()
  {
    if (mWidgets == null)
      return;
    mWidgets.removeAllViews();
    LinearLayout topRow = new LinearLayout(this);
    topRow.setOrientation(LinearLayout.HORIZONTAL);
    topRow.addView(widgetColumn(tripsWidget(), 0.78f, bookmarksWidget(), 1.22f),
                   weighted(0, ViewGroup.LayoutParams.MATCH_PARENT));
    topRow.addView(widgetColumn(maintenanceWidget(), 0.78f, tripPlannerWidget(), 1.22f),
                   weighted(0, ViewGroup.LayoutParams.MATCH_PARENT));
    mWidgets.addView(topRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

    LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(50));
    slp.setMargins(dp(5), dp(5), dp(5), dp(5));
    mWidgets.addView(settingsBarWidget(), slp);
  }

  @NonNull
  private LinearLayout widgetColumn(@NonNull View top, float topWeight, @NonNull View bottom, float bottomWeight)
  {
    LinearLayout col = new LinearLayout(this);
    col.setOrientation(LinearLayout.VERTICAL);
    LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, topWeight);
    tlp.setMargins(dp(5), dp(5), dp(5), dp(5));
    col.addView(top, tlp);
    LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, bottomWeight);
    blp.setMargins(dp(5), dp(5), dp(5), dp(5));
    col.addView(bottom, blp);
    return col;
  }

  @NonNull
  private static LinearLayout.LayoutParams weighted(int width, int height)
  {
    return new LinearLayout.LayoutParams(width, height, 1f);
  }

  private void fillPage(@NonNull GridLayout grid, int page)
  {
    grid.removeAllViews();
    int cols = columns();
    for (int i = 0; i < pageSlots(); ++i)
    {
      int index = page * pageSlots() + i;
      View cell = index < mApps.size() ? appCell(mApps.get(index)) : new View(this);
      grid.addView(cell, cellParams(i / cols, i % cols, 1, 1));
    }
  }

  @NonNull
  private GridLayout.LayoutParams cellParams(int row, int col, int rowSpan, int colSpan)
  {
    GridLayout.LayoutParams lp =
        new GridLayout.LayoutParams(GridLayout.spec(row, rowSpan, 1f), GridLayout.spec(col, colSpan, 1f));
    lp.width = 0;
    lp.height = 0;
    lp.setMargins(dp(5), dp(5), dp(5), dp(5));
    return lp;
  }

  @NonNull
  private View appCell(@NonNull MotoApps.Entry e)
  {
    LinearLayout cell = new LinearLayout(this);
    cell.setOrientation(LinearLayout.VERTICAL);
    cell.setGravity(Gravity.CENTER);
    ImageView icon = new ImageView(this);
    icon.setImageDrawable(e.icon);
    cell.addView(icon, new LinearLayout.LayoutParams(dp(48), dp(48)));
    TextView label = text(e.label, 12, mColors.text, false);
    label.setGravity(Gravity.CENTER);
    label.setSingleLine(false);
    label.setMaxLines(2);
    label.setPadding(0, dp(3), 0, 0);
    cell.addView(
        label, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    cell.setOnClickListener(v -> {
      if (picking())
      {
        pick(e.packageName);
        return;
      }
      MotoApps.launch(this, e.component);
      finish();
    });
    cell.setOnLongClickListener(v -> {
      if (picking())
        return false;
      showAppMenu(v, e);
      return true;
    });
    return cell;
  }

  @NonNull
  private LinearLayout widget(@DrawableRes int icon, @NonNull String title, @NonNull Runnable open)
  {
    LinearLayout w = new LinearLayout(this);
    w.setOrientation(LinearLayout.VERTICAL);
    w.setPadding(dp(12), dp(8), dp(12), dp(8));
    w.setBackground(MotoColors.hudSolidSurface(this, mColors, 16));
    w.setOnClickListener(v -> open.run());

    LinearLayout head = new LinearLayout(this);
    head.setGravity(Gravity.CENTER_VERTICAL);
    ImageView ic = new ImageView(this);
    ic.setImageResource(icon);
    ic.setColorFilter(mColors.onAccent);
    ic.setPadding(dp(5), dp(5), dp(5), dp(5));
    ic.setBackground(MotoColors.rounded(mColors.accent, dp(8)));
    head.addView(ic, new LinearLayout.LayoutParams(dp(26), dp(26)));
    TextView t = text(title, 14, mColors.text, true);
    t.setMaxLines(1);
    t.setPadding(dp(8), 0, 0, 0);
    head.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    head.addView(text("›", 18, mColors.textDim, false));
    w.addView(head);
    return w;
  }

  @NonNull
  private View spacer()
  {
    View v = new View(this);
    v.setLayoutParams(new LinearLayout.LayoutParams(1, 0, 1f));
    return v;
  }

  // The highlighted item at the bottom of the 2 x 2 widgets, with one red action button, straight on the card.
  @NonNull
  private View feature(@NonNull String name, @NonNull String sub, @Nullable String action, @Nullable Runnable run)
  {
    return feature(name, sub, action, run, false);
  }

  /// A primary action is solid red with a plus: the one thing to do when the widget is empty.
  @NonNull
  private View feature(@NonNull String name, @NonNull String sub, @Nullable String action, @Nullable Runnable run,
                       boolean primary)
  {
    LinearLayout box = new LinearLayout(this);
    box.setOrientation(LinearLayout.VERTICAL);
    if (!name.isEmpty())
    {
      TextView n = text(name, 14, mColors.text, true);
      n.setMaxLines(1);
      n.setEllipsize(TextUtils.TruncateAt.END);
      box.addView(n);
    }
    if (!sub.isEmpty())
    {
      TextView s = text(sub, 11, mColors.textDim, false);
      s.setMaxLines(1);
      s.setEllipsize(TextUtils.TruncateAt.END);
      s.setPadding(0, dp(1), 0, 0);
      box.addView(s);
    }
    if (action != null && run != null)
    {
      LinearLayout b = new LinearLayout(this);
      b.setGravity(Gravity.CENTER);
      // Tonal unless primary: the menu's own entries should stay the focus.
      b.setBackground(MotoColors.rounded(primary ? mColors.accent : mColors.surfaceHigh, dp(10)));
      b.setOnClickListener(v -> run.run());
      if (!primary)
      {
        ImageView ic = new ImageView(this);
        ic.setImageResource(R.drawable.ic_moto_navigate);
        ic.setColorFilter(mColors.accent);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(14), dp(14));
        ilp.rightMargin = dp(5);
        b.addView(ic, ilp);
      }
      b.addView(text(primary ? "+  " + action : action, 12, primary ? 0xFFFFFFFF : mColors.text, true));
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(26));
      lp.topMargin = dp(4);
      box.addView(b, lp);
    }
    return box;
  }

  private void backToMap(@NonNull String action, @Nullable String arg)
  {
    MotoBar.postMenuAction(action, arg);
    finish();
    // Trip planner and Bookmarks are screens of their own: they slide in from the right like a new screen.
    if (MotoBar.MENU_PLACES.equals(action) || MotoBar.MENU_TRIPS.equals(action))
      overridePendingTransition(R.anim.moto_push_in, R.anim.moto_push_out);
  }

  @NonNull
  private View tripPlannerWidget()
  {
    LinearLayout w =
        widget(R.drawable.ic_moto_route, MotoI18n.t("Trip planner"), () -> backToMap(MotoBar.MENU_TRIPS, null));
    List<MotoTripPlans.Plan> plans = MotoTripPlans.load(this);
    if (plans.isEmpty())
    {
      TextView hint = text(MotoI18n.t("No saved trips yet. Plan one, or import a GPX."), 11, mColors.textDim, false);
      hint.setMaxLines(2);
      w.addView(hint);
      w.addView(spacer());
      w.addView(
          feature("", "", MotoI18n.t("Plan a ride"), () -> backToMap(MotoBar.MENU_TRIPS, MotoBar.MENU_NEW_TRIP), true));
    }
    else
    {
      TextView cnt = text(count(plans.size(), "saved trip"), 11, mColors.textDim, false);
      cnt.setMaxLines(1);
      w.addView(cnt);
      w.addView(spacer());
      // Saving puts a trip first, so the first one is the trip worked on last.
      MotoTripPlans.Plan next = plans.get(0);
      StringBuilder sub = new StringBuilder();
      if (next.route != null)
        sub.append(km(next.route.meters)).append(" · ");
      sub.append(count(next.stopCount(), "stop"));
      w.addView(
          feature(next.name, sub.toString(), MotoI18n.t("Ride"), () -> backToMap(MotoBar.MENU_START_TRIP, next.name)));
    }
    return w;
  }

  private static final float kHereMeters = 200;

  @NonNull
  private View bookmarksWidget()
  {
    LinearLayout w =
        widget(R.drawable.ic_moto_star_outline, MotoI18n.t("Bookmarks"), () -> backToMap(MotoBar.MENU_PLACES, null));
    List<MotoPlaces.Place> places = MotoPlaces.load(this);
    TextView cnt =
        text(places.isEmpty() ? MotoI18n.t("No places") : count(places.size(), "place"), 11, mColors.textDim, false);
    cnt.setMaxLines(1);
    w.addView(cnt);
    w.addView(spacer());
    if (places.isEmpty())
    {
      w.addView(feature(MotoI18n.t("Save a place"), MotoI18n.t("Tap a place on the map, then Save"), null, null));
      return w;
    }
    Location loc = MotoGpsLocation.get(this);
    MotoPlaces.Place nearest = places.get(0);
    MotoPlaces.Place here = null;
    float best = Float.MAX_VALUE;
    if (loc != null)
    {
      // A place the rider is already at is no use to navigate to: show the nearest one beyond it.
      float[] out = new float[1];
      float closest = Float.MAX_VALUE;
      for (MotoPlaces.Place p : places)
      {
        Location.distanceBetween(loc.getLatitude(), loc.getLongitude(), p.lat, p.lon, out);
        if (out[0] < kHereMeters)
        {
          if (out[0] < closest)
          {
            closest = out[0];
            here = p;
          }
        }
        else if (out[0] < best)
        {
          best = out[0];
          nearest = p;
        }
      }
      if (best == Float.MAX_VALUE && here != null)
      {
        String where = MotoPlaces.where(here);
        w.addView(feature(MotoI18n.t("You're at ") + here.nickname, where, null, null));
        return w;
      }
    }
    MotoPlaces.Place target = nearest;
    String place = MotoPlaces.where(target);
    String sub = loc == null ? (place.isEmpty() ? MotoI18n.t("Saved place") : place)
                             : MotoI18n.t("Nearest · ") + distance(best) + (place.isEmpty() ? "" : " · " + place);
    w.addView(
        feature(target.nickname, sub, MotoI18n.t("Navigate"), () -> backToMap(MotoBar.MENU_NAVIGATE, target.nickname)));
    return w;
  }

  @NonNull
  private View tripsWidget()
  {
    LinearLayout w = widget(R.drawable.ic_moto_chart, MotoI18n.t("Trips"),
                            () -> startActivity(new Intent(this, MotoTripsActivity.class)));
    w.addView(spacer());
    LinearLayout line = new LinearLayout(this);
    line.setGravity(Gravity.BOTTOM);
    line.addView(text(mWeekKm == null ? "–" : mWeekKm, 20, mColors.text, true));
    TextView label = text(MotoI18n.t("this week"), 12, mColors.textDim, false);
    label.setMaxLines(1);
    label.setPadding(dp(6), 0, 0, dp(2));
    line.addView(label);
    w.addView(line);
    return w;
  }

  @NonNull
  private String intervalLine()
  {
    return String.format(MotoI18n.t("Every %d km / %d months"), MotoMaintenanceLog.intervalKm(this),
                         MotoMaintenanceLog.intervalMonths(this));
  }

  // Reads the maintenance log and trips, so call it off the UI thread.
  @NonNull
  private String fuelSubLine()
  {
    MotoMaintenanceLog.FuelInfo fuel =
        MotoMaintenanceLog.fuelInfo(MotoMaintenanceLog.load(this), MotoTrips.get(this).load());
    if (fuel.avgKmPerL <= 0)
      return intervalLine();
    boolean l100 = MotoMaintenanceLog.fuelL100(this);
    String eff = l100 ? String.format(Locale.US, "%.1f L/100km", 100.0 / fuel.avgKmPerL)
                      : String.format(Locale.US, "%.1f km/L", fuel.avgKmPerL);
    return MotoI18n.t("Fuel Economy") + ": " + eff;
  }

  @NonNull
  private View maintenanceWidget()
  {
    LinearLayout w = widget(R.drawable.ic_moto_wrench, MotoI18n.t("Maintenance"),
                            () -> startActivity(new Intent(this, MotoMaintenanceActivity.class)));
    w.addView(spacer());
    MotoMaintenanceLog.OilInfo oil = MotoMaintenanceLog.cachedOilInfo(this);
    int color = switch (oil.kind)
    {
      case OVERDUE -> mColors.bad;
      case DUE_SOON -> mColors.warn;
      default -> mColors.textDim;
    };
    TextView sub = text(MotoMaintenanceLog.oilLine(oil), 12, color, false);
    sub.setMaxLines(1);
    sub.setEllipsize(TextUtils.TruncateAt.END);
    w.addView(sub);

    String fuelSub = mFuelSub != null ? mFuelSub : intervalLine();
    TextView fuelView = text(fuelSub, 11, mColors.textDim, false);
    fuelView.setMaxLines(1);
    fuelView.setEllipsize(TextUtils.TruncateAt.END);
    fuelView.setPadding(0, dp(2), 0, 0);
    w.addView(fuelView);
    return w;
  }

  @NonNull
  private View settingsBarWidget()
  {
    LinearLayout bar = new LinearLayout(this);
    bar.setOrientation(LinearLayout.HORIZONTAL);
    bar.setGravity(Gravity.CENTER_VERTICAL);
    bar.setPadding(dp(12), 0, dp(12), 0);
    bar.setBackground(MotoColors.hudSolidSurface(this, mColors, 16));
    bar.setOnClickListener(v -> startActivity(new Intent(this, MotoSettingsActivity.class)));

    ImageView ic = new ImageView(this);
    ic.setImageResource(R.drawable.ic_moto_settings);
    ic.setColorFilter(mColors.onAccent);
    ic.setPadding(dp(5), dp(5), dp(5), dp(5));
    ic.setBackground(MotoColors.rounded(mColors.accent, dp(8)));
    bar.addView(ic, new LinearLayout.LayoutParams(dp(26), dp(26)));

    TextView t = text(MotoI18n.t("Settings"), 15, mColors.text, true);
    t.setMaxLines(1);
    t.setPadding(dp(10), 0, 0, 0);
    bar.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    bar.addView(text("›", 18, mColors.textDim, false));
    return bar;
  }

  // Off the UI thread: reads the trip log.
  @NonNull
  private String weekKm()
  {
    Calendar c = Calendar.getInstance();
    c.setFirstDayOfWeek(Calendar.MONDAY);
    c.set(Calendar.DAY_OF_WEEK, Calendar.MONDAY);
    c.set(Calendar.HOUR_OF_DAY, 0);
    c.set(Calendar.MINUTE, 0);
    c.set(Calendar.SECOND, 0);
    c.set(Calendar.MILLISECOND, 0);
    if (c.getTimeInMillis() > System.currentTimeMillis())
      c.add(Calendar.WEEK_OF_YEAR, -1);
    long from = c.getTimeInMillis();
    double meters = 0;
    for (MotoTrips.Trip t : MotoTrips.get(getApplicationContext()).load())
      if (t.start >= from)
        meters += t.meters;
    return km(meters);
  }

  @NonNull
  private static String count(int n, @NonNull String noun)
  {
    return MotoI18n.isIndonesian() ? n + " " + MotoI18n.t(noun) : n + " " + noun + (n == 1 ? "" : "s");
  }

  @NonNull
  private static String km(double meters)
  {
    return meters < 10000 ? String.format(Locale.US, "%.1f km", meters / 1000) : Math.round(meters / 1000) + " km";
  }

  @NonNull
  private static String distance(float m)
  {
    return m < 1000 ? Math.round(m / 10f) * 10 + " m" : km(m);
  }

  private void renderDots()
  {
    mDots.removeAllViews();
    int pages = pageCount();
    if (pages < 2)
      return;
    for (int i = 0; i < pages; ++i)
    {
      boolean active = i == mPage;
      View d = new View(this);
      d.setBackground(active ? MotoColors.rounded(mColors.accent, dp(3)) : MotoColors.oval(mColors.textDim));
      d.setAlpha(active ? 1f : 0.4f);
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(active ? dp(20) : dp(6), dp(6));
      lp.setMargins(dp(4), 0, dp(4), 0);
      mDots.addView(d, lp);
    }
  }

  @Override
  protected void onRestart()
  {
    super.onRestart();
    // Back from Trips or Settings: plans and places may have changed.
    fillWidgets();
  }

  private void pick(@NonNull String item)
  {
    MotoApps.setDockSlot(this, mPickSlot, item);
    finish();
  }

  private void showAppMenu(@NonNull View anchor, @NonNull MotoApps.Entry e)
  {
    android.widget.PopupMenu menu = new android.widget.PopupMenu(this, anchor);
    boolean inDock = MotoApps.dock(this).contains(e.packageName);
    menu.getMenu().add(0, 1, 0, inDock ? MotoI18n.t("Already in dock") : MotoI18n.t("Add to dock")).setEnabled(!inDock);
    menu.getMenu().add(0, 2, 1, MotoI18n.t("App info"));
    menu.setOnMenuItemClickListener(item -> {
      if (item.getItemId() == 1)
      {
        boolean ok = MotoApps.addToDock(this, e.packageName);
        android.widget.Toast
            .makeText(this, ok ? MotoI18n.t("Added to dock") : MotoI18n.t("Dock is full (") + MotoApps.DOCK_MAX + ")",
                      android.widget.Toast.LENGTH_SHORT)
            .show();
      }
      else
        MotoApps.openAppInfo(this, e.packageName);
      return true;
    });
    menu.show();
  }

  @NonNull
  private TextView text(@NonNull CharSequence s, int sp, int color, boolean bold)
  {
    TextView t = new TextView(this);
    t.setText(s);
    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, MotoUiScale.sp(this, sp));
    t.setTextColor(color);
    t.setMaxLines(2);
    t.setEllipsize(TextUtils.TruncateAt.END);
    if (bold)
      t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    return t;
  }

  @NonNull
  private TextView title(@NonNull String s)
  {
    TextView t = text(s, 22, mColors.text, true);
    t.setPadding(dp(12), 0, dp(16), 0);
    return t;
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
    fillWidgets();
    if (mFuelSub != null && !picking())
      Executors.newSingleThreadExecutor().execute(() -> {
        String line = fuelSubLine();
        runOnUiThread(() -> {
          mFuelSub = line;
          fillWidgets();
        });
      });
  }

  @NonNull
  private TextView button(@NonNull String label, @NonNull View.OnClickListener onClick)
  {
    // Same pill as the Back of Settings and Phone link, toned for the screen colour behind the menu.
    TextView t = text(label, 14, mColors.text, true);
    t.setGravity(Gravity.CENTER);
    t.setPadding(dp(16), dp(10), dp(16), dp(10));
    t.setBackground(MotoColors.rounded(mColors.pill, dp(18)));
    t.setOnClickListener(onClick);
    LinearLayout.LayoutParams lp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    lp.rightMargin = dp(10);
    t.setLayoutParams(lp);
    return t;
  }
}
