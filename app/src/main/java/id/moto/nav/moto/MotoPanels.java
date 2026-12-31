package id.moto.nav.moto;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.location.Location;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import id.moto.nav.MotoMainActivity;
import id.moto.nav.engine.routing.MotoCostingProfile;
import id.moto.nav.engine.routing.RouteMarkData;
import id.moto.nav.engine.routing.RouteMarkType;
import id.moto.nav.engine.routing.RouteOption;
import id.moto.link.protocol.StopType;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

final class MotoPanels implements MotoSearchListener
{
  enum Mode
  {
    NONE,
    SEARCH,
    SAVED,
    PLACE,
    ROUTE,
    WEATHER
  }

  interface Host
  {
    @NonNull
    MotoColors colors();

    void onPanelModeChanged();

    void navigateToSaved(@NonNull MotoPlaces.Place place);

    void openMenu();

    void savePlace(@NonNull String title, double lat, double lon);
  }

  private static final String[][] CATEGORIES = id.moto.nav.BuildConfig.MOTO_CAR
      ? new String[][] {
            {"Rest Area", "Rest area "}, {"Fuel", "Fuel "},       {"Car Repair", "Car repair "},
            {"Parking", "Parking "},     {"Food", "Food "},       {"Café", "Cafe "},
            {"ATM", "ATM "},             {"Mosque", "Mosque "},   {"Toilet", "Toilet "},
            {"Hospital", "Hospital "}}
      : new String[][] {
            {"Fuel", "Fuel "},         {"Food", "Food "},         {"Café", "Cafe "},
            {"Parking", "Parking "},   {"ATM", "ATM "},           {"Repair", "Repair "},
            {"Mosque", "Mosque "},     {"Toilet", "Toilet "},     {"Hospital", "Hospital "},
            {"Pharmacy", "Pharmacy "}};
  // Adding a stop on the way: just the usual reasons to pull over.
  private static final String[][] STOP_CATEGORIES = id.moto.nav.BuildConfig.MOTO_CAR
      ? new String[][] {{"Fuel", "Gas station "}, {"Rest Area", "Rest area "}, {"Food", "Restaurant "},
                        {"Parking", "Parking "}}
      : new String[][] {{"Fuel", "Gas station "}, {"Food", "Restaurant "}, {"Café", "Cafe "}};
  private static final int MAX_RESULTS = 40;
  private static final int TITLE_SP = 20;
  private static final int BODY_SP = 16;
  private static final int SMALL_SP = 13;
  private static final int kForecastHours = 5;
  private static final int ROW_DP = 44;
  // Via points: small blue dots, unlike the red stops.
  private static final int VIA_COLOR = 0xFF2F6BEB;
  private static final int BUTTON_DP = 48;

  private final MotoMainActivity mActivity;
  private final Host mHost;
  private final Handler mHandler = new Handler(Looper.getMainLooper());
  final FrameLayout mRoot;
  // Floats over the visible map; MotoBar places it beside the panel.
  final FrameLayout mPopup;
  // Header strip above map and panel while a menu screen (Bookmarks) is open.
  final LinearLayout mHeader;

  private Mode mMode = Mode.NONE;
  private Mode mExplicit = Mode.NONE;
  @Nullable
  private id.moto.link.protocol.Messages.Weather mWeather;
  @Nullable
  private MotoMapObject mPlace;
  private boolean mPickStop;
  private boolean mPickStart;
  private boolean mSavedTrips;
  // Trip planner and Bookmarks act as screens of the menu: back returns there, starting a ride stays on the map.
  private boolean mFromMenu;
  // Bookmarks screen: the place picked in the list, and a spot tapped on the map waiting to be saved.
  @Nullable
  private String mSelectedPlace;
  @Nullable
  private MotoMapObject mSaveCandidate;
  // Trip planner screen: the trip picked in the list, its route previewed on the map.
  @Nullable
  private String mSelectedTrip;
  // Trip planner edit and new trip screens: a draft of the ride, pushed to the router on every change.
  private static final int EDIT_NONE = 0;
  private static final int EDIT_TRIP = 1;
  private static final int EDIT_NEW = 2;
  private int mTripEdit = EDIT_NONE;
  // What the editor's search box is picking, if it is open.
  private static final int PICK_NONE = 0;
  private static final int PICK_END = 1;
  private static final int PICK_STOP = 2;
  private static final int PICK_START = 3;
  private int mTripPick = PICK_NONE;
  @Nullable
  private String mDraftOriginal;
  // Null starts from the rider's position.
  @Nullable
  private MotoTripPlans.Waypoint mDraftStart;
  // Stops in riding order, the destination last.
  private final List<MotoTripPlans.Waypoint> mDraft = new java.util.ArrayList<>();
  @Nullable
  private EditText mTripName;
  @Nullable
  private MotoMapObject mTripCandidate;
  private static final String PIN_CATEGORY = MotoI18n.t("RYDNEX bookmarks");
  private long mPinCategory = -1;
  private boolean mPinsShown = true;
  // A saved ride shown from its stored line; it stops being a preview once anything builds a route.
  @Nullable
  private MotoTripPlans.Plan mPreview;
  // A GPX file under review in the trip planner, before it is saved.
  @Nullable
  private MotoTripPlans.Plan mImport;
  @Nullable
  private id.moto.link.protocol.Gpx.Trip mImportTrip;
  private boolean mImportBusy;
  // A trip sent from the phone is saved on arrival; its review replaces that entry.
  @Nullable
  private String mImportSavedAs;
  private boolean mFromSearch;
  private boolean mLocalPlace;
  private boolean mResumeNav;
  // Adding a stop from the detour preview ends guidance to rebuild the route: go on by itself once it is built.

  @Nullable
  private EditText mQuery;
  @Nullable
  private LinearLayout mResults;
  @Nullable
  private TextView mStatus;
  private LinearLayout mLoading;
  private boolean mCategory;
  private long mSearchStamp;
  private boolean mListening = true;
  @Nullable
  private MotoSearchResult[] mLastResults;
  // Add a stop while navigating: the result being previewed with its detour, else null.
  @Nullable
  private MotoSearchResult mStopPick;
  @Nullable
  private MotoDetour mStopDetour;
  @Nullable
  private double[] mDetourLine;
  private final Runnable mRunSearch = this::runSearch;
  private final Runnable mCloseBehindMenu = () ->
  {
    if (mMode != Mode.SAVED)
      return;
    if (mSavedTrips)
      cancelTripPreview();
    closeExplicit();
  };

  MotoPanels(@NonNull MotoMainActivity activity, @NonNull Host host)
  {
    mActivity = activity;
    mHost = host;
    mRoot = new FrameLayout(activity);
    mRoot.setClickable(true);
    mRoot.setElevation(dp(8));
    MotoColors.applyRoundOutline(mRoot, 22);
    mRoot.setVisibility(View.GONE);
    mPopup = new FrameLayout(activity);
    mPopup.setVisibility(View.GONE);
    mHeader = new LinearLayout(activity);
    mHeader.setOrientation(LinearLayout.HORIZONTAL);
    mHeader.setGravity(Gravity.CENTER_VERTICAL);
    mHeader.setVisibility(View.GONE);
    // Pins left over from a session that ended on the Bookmarks screen go once bookmarks are loaded.
    MotoBookmarkManager.INSTANCE.addLoadingListener(new MotoBookmarkManager.BookmarksLoadingListener() {
      @Override
      public void onBookmarksLoadingFinished()
      {
        updatePins();
      }
    });
    if (!MotoBookmarkManager.INSTANCE.isAsyncBookmarksLoadingInProgress())
      mHandler.post(this::updatePins);
  }

  @NonNull
  Mode mode()
  {
    return mMode;
  }

  boolean isOpen()
  {
    return mMode != Mode.NONE;
  }

  /// The hourly forecast, opened by tapping the weather card.
  void openWeather(@NonNull id.moto.link.protocol.Messages.Weather w)
  {
    mWeather = w;
    mExplicit = Mode.WEATHER;
    sync();
  }

  void openSearch(@Nullable String query)
  {
    mExplicit = Mode.SEARCH;
    mPickStop = false;
    mPickStart = false;
    String q = query == null ? "" : query;
    sync();
    setQuery(q, !q.trim().isEmpty() && q.endsWith(" "));
  }

  void openAddStop()
  {
    MotoRoutingController rc = MotoRoutingController.get();
    if (rc.getEndPoint() == null || MotoFramework.nativeIsRoutePointsLimitReached())
      return;
    mPickStop = true;
    mPickStart = false;
    mExplicit = Mode.SEARCH;
    sync();
    setQuery("", false);
  }

  // The menu opens trips and bookmarks separately, so the saved panel shows one kind at a time.
  void openSaved(boolean trips)
  {
    mHandler.removeCallbacks(mCloseBehindMenu);
    if (!trips && mSelectedTrip != null)
      cancelTripPreview();
    mSavedTrips = trips;
    mFromMenu = true;
    mSelectedPlace = null;
    mSaveCandidate = null;
    if (mMode != Mode.SAVED)
    {
      mSelectedTrip = null;
      mTripEdit = EDIT_NONE;
      mTripPick = PICK_NONE;
      mTripCandidate = null;
      mDraft.clear();
      mImport = null;
      mImportTrip = null;
    }
    mExplicit = Mode.SAVED;
    boolean was = mMode == Mode.SAVED;
    sync();
    if (was)
    {
      render();
      mHost.onPanelModeChanged();
    }
  }

  void startPlanNamed(@NonNull String name)
  {
    for (MotoTripPlans.Plan plan : MotoTripPlans.load(mActivity))
      if (plan.name.equals(name))
      {
        cancelTripPreview();
        close();
        startPlan(plan);
        return;
      }
  }

  void setPlace(@Nullable MotoMapObject place)
  {
    if (isBookmarks())
    {
      onBookmarksMapTap(place);
      return;
    }
    // The trip planner list stays beside the map; a tapped spot opens nothing there.
    if (isTrips())
    {
      if (mTripEdit != EDIT_NONE)
      {
        mTripCandidate = place;
        renderPopup();
      }
      else if (place != null)
        mActivity.closePlacePage();
      return;
    }
    if (mLocalPlace && place == null)
      return;
    mLocalPlace = false;
    mPlace = place;
    if (place == null)
      mFromSearch = false;
    sync();
  }

  void refresh()
  {
    MotoRoutingController rc = MotoRoutingController.get();
    if (mResumeNav && !rc.isPlanning())
      mResumeNav = false;
    sync();
    if (mMode == Mode.ROUTE)
      render();
    else if (isTrips())
      renderPopup();
  }

  void restyle()
  {
    render();
  }

  boolean back()
  {
    switch (mMode)
    {
    case PLACE ->
    {
      closePlace();
      return true;
    }
    case SAVED ->
    {
      if (mTripPick != PICK_NONE && !mDraft.isEmpty())
        closeTripPick();
      else if (mTripEdit != EDIT_NONE)
        cancelTripEdit();
      else if (mImport != null)
        cancelImport();
      else
        backFromSaved();
      return true;
    }
    case SEARCH, WEATHER ->
    {
      if (mStopPick != null)
        backToStopResults();
      else
        closeExplicit();
      return true;
    }
    case ROUTE ->
    {
      mPreview = null;
      MotoRoutingController.get().cancel();
      return true;
    }
    default ->
    {
      return false;
    }
    }
  }

  void close()
  {
    if (mPlace != null)
      closePlace();
    closeExplicit();
  }

  private void closePlace()
  {
    if (mLocalPlace)
    {
      mLocalPlace = false;
      mPlace = null;
      sync();
    }
    else
      mActivity.closePlacePage();
  }

  private void backFromSaved()
  {
    if (!mFromMenu)
    {
      if (mSavedTrips)
        cancelTripPreview();
      closeExplicit();
      return;
    }
    // The menu covers the map first, so the home screen doesn't flash between the two screens.
    mHost.openMenu();
    mHandler.postDelayed(mCloseBehindMenu, 600L);
  }

  private void closeExplicit()
  {
    mFromMenu = false;
    boolean wasSearch = mExplicit == Mode.SEARCH;
    mExplicit = Mode.NONE;
    mPickStop = false;
    mPickStart = false;
    mFromSearch = false;
    mSaveCandidate = null;
    clearStopPick();
    if (wasSearch)
      stopSearch();
    sync();
  }

  private void sync()
  {
    MotoRoutingController rc = MotoRoutingController.get();
    Mode next;
    if (mPlace != null)
      next = Mode.PLACE;
    else if (mExplicit != Mode.NONE)
      next = mExplicit;
    else if (rc.isPlanning() && !rc.isNavigating())
      next = Mode.ROUTE;
    else
      next = Mode.NONE;
    if (next == mMode)
      return;
    Mode prev = mMode;
    mMode = next;
    if (prev == Mode.SEARCH && next != Mode.SEARCH)
      hideKeyboard();
    render();
    mHost.onPanelModeChanged();
  }

  private void render()
  {
    mRoot.removeAllViews();
    MotoColors c = mHost.colors();
    mRoot.setBackground(MotoColors.hudSurface(mActivity, c, 22));
    updatePins();
    renderPopup();
    renderHeader();
    if (mMode == Mode.NONE)
    {
      mRoot.setVisibility(View.GONE);
      return;
    }
    mRoot.setVisibility(View.VISIBLE);
    View content = switch (mMode)
    {
      case SEARCH -> buildSearch();
      case SAVED ->
        !mSavedTrips             ? buildBookmarks()
        : mTripEdit != EDIT_NONE ? buildTripEditor()
        : mImport != null        ? buildImport()
                                 : buildSaved();
      case PLACE -> buildPlace();
      case ROUTE -> buildRoute();
      case WEATHER -> buildWeather();
      default -> new View(mActivity);
    };
    if (mMode == Mode.SAVED)
    {
      LinearLayout wrap = new LinearLayout(mActivity);
      wrap.setOrientation(LinearLayout.VERTICAL);
      wrap.addView(savedHeader());
      content.setPadding(content.getPaddingLeft(), dp(6), content.getPaddingRight(), content.getPaddingBottom());
      wrap.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
      content = wrap;
    }
    mRoot.addView(content, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                        ViewGroup.LayoutParams.MATCH_PARENT));
  }

  @NonNull
  private LinearLayout column()
  {
    LinearLayout col = new LinearLayout(mActivity);
    col.setOrientation(LinearLayout.VERTICAL);
    col.setPadding(dp(10), dp(10), dp(10), dp(10));
    return col;
  }

  @NonNull
  private LinearLayout header(@NonNull String title, @Nullable String sub, @NonNull Runnable onBack)
  {
    MotoColors c = mHost.colors();
    LinearLayout head = new LinearLayout(mActivity);
    head.setOrientation(LinearLayout.HORIZONTAL);
    head.setGravity(Gravity.CENTER_VERTICAL);
    head.addView(backButton(onBack, c.surfaceHigh, c.text), new LinearLayout.LayoutParams(dp(44), dp(44)));
    LinearLayout texts = new LinearLayout(mActivity);
    texts.setOrientation(LinearLayout.VERTICAL);
    TextView t = text(TITLE_SP, true, c.text);
    t.setText(title);
    t.setMaxLines(2);
    t.setEllipsize(TextUtils.TruncateAt.END);
    texts.addView(t);
    if (sub != null && !sub.isEmpty())
    {
      TextView s = text(SMALL_SP + 1, false, c.textDim);
      s.setText(sub);
      s.setSingleLine(true);
      s.setEllipsize(TextUtils.TruncateAt.END);
      LinearLayout.LayoutParams lp =
          new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
      lp.topMargin = dp(3);
      texts.addView(s, lp);
    }
    LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    tlp.leftMargin = dp(12);
    head.addView(texts, tlp);
    return head;
  }

  @NonNull
  private ImageView backButton(@NonNull Runnable onBack, int bg, int fg)
  {
    return MotoColors.backButton(mActivity, bg, fg, v -> onBack.run());
  }

  /// Now (temperature, rain line, high and low) and the next hours as big rows; the first likely-rain hour is
  /// highlighted. Same sky gradient as the spec's weather panel, so it reads as the card opened up.
  @NonNull
  private View buildWeather()
  {
    id.moto.link.protocol.Messages.Weather w = mWeather;
    boolean dark = Color.luminance(mHost.colors().card) < 0.5f;
    android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable(
        android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
        dark ? new int[] {0xFF3B4A72, 0xFF2A3350} : new int[] {0xFF3F78C4, 0xFF6E9BD6});
    bg.setCornerRadius(dp(22));
    mRoot.setBackground(bg);
    LinearLayout col = column();
    LinearLayout head = new LinearLayout(mActivity);
    head.setOrientation(LinearLayout.HORIZONTAL);
    head.setGravity(Gravity.CENTER_VERTICAL);
    head.addView(backButton(this::closeExplicit, 0x2EFFFFFF, Color.WHITE),
                 new LinearLayout.LayoutParams(dp(44), dp(44)));
    TextView title = text(TITLE_SP, true, Color.WHITE);
    title.setText(MotoI18n.t("Weather"));
    LinearLayout.LayoutParams tlp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    tlp.leftMargin = dp(12);
    head.addView(title, tlp);
    col.addView(head);
    if (w == null)
      return col;

    LinearLayout now = new LinearLayout(mActivity);
    now.setOrientation(LinearLayout.HORIZONTAL);
    now.setGravity(Gravity.CENTER_VERTICAL);
    TextView temp = text(44, false, Color.WHITE);
    temp.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    temp.setText(w.temp + "°");
    now.addView(temp);
    LinearLayout facts = new LinearLayout(mActivity);
    facts.setOrientation(LinearLayout.VERTICAL);
    TextView rain = text(17, true, Color.WHITE);
    rain.setText(MotoWeatherCard.rainLine(w));
    rain.setSingleLine(true);
    rain.setEllipsize(TextUtils.TruncateAt.END);
    facts.addView(rain);
    String range = MotoWeatherCard.range(w);
    if (!range.isEmpty())
    {
      TextView r = text(SMALL_SP, false, 0xCCFFFFFF);
      r.setText(range);
      r.setPadding(0, dp(4), 0, 0);
      facts.addView(r);
    }
    LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    flp.leftMargin = dp(14);
    now.addView(facts, flp);
    LinearLayout.LayoutParams nlp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    nlp.topMargin = dp(12);
    nlp.bottomMargin = dp(8);
    col.addView(now, nlp);

    // The list starts at the hour the forecast was fetched, which may be a while ago: rows start after this hour.
    int nowHour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
    int first = 1;
    for (int i = 0; i < w.hours.size(); ++i)
      if (w.hours.get(i).hour == nowHour)
      {
        first = i + 1;
        break;
      }
    int last = Math.min(w.hours.size() - 1, first + kForecastHours - 1);
    boolean marked = false;
    for (int i = first; i <= last; ++i)
    {
      id.moto.link.protocol.Messages.Weather.Hour h = w.hours.get(i);
      boolean hot = !marked && h.pop >= MotoWeatherCard.kRainPop;
      marked |= hot;
      if (!hot)
      {
        View rule = new View(mActivity);
        rule.setBackgroundColor(0x1FFFFFFF);
        col.addView(rule, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
      }
      col.addView(hourRow(h, hot, dark), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
    }
    return col;
  }

  /// Time, sky, temperature, a thin chance-of-rain bar and the %. The first likely-rain hour is highlighted.
  @NonNull
  private View hourRow(@NonNull id.moto.link.protocol.Messages.Weather.Hour h, boolean hot, boolean dark)
  {
    // The card is blue in both themes, so the highlight is white-on-blue rather than theme-tinted.
    int accent = 0xFFFFFFFF;
    LinearLayout row = new LinearLayout(mActivity);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setPadding(dp(8), 0, dp(8), 0);
    if (hot)
    {
      android.graphics.drawable.LayerDrawable bg =
          new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] {
              MotoColors.rounded(0x2EFFFFFF, dp(12)), MotoColors.rounded(accent, dp(2))});
      bg.setLayerWidth(1, dp(3));
      bg.setLayerInset(1, 0, dp(8), 0, dp(8));
      row.setBackground(bg);
    }
    TextView time = text(17, true, Color.WHITE);
    time.setText(String.format(Locale.ROOT, "%02d:00", h.hour));
    row.addView(time, new LinearLayout.LayoutParams(dp(56), ViewGroup.LayoutParams.WRAP_CONTENT));
    if (hot)
    {
      android.widget.ImageView drop = new android.widget.ImageView(mActivity);
      drop.setImageResource(id.moto.nav.R.drawable.moto_wx_drop);
      drop.setColorFilter(accent);
      LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(22), dp(22));
      dlp.rightMargin = dp(8);
      row.addView(drop, dlp);
    }
    else
    {
      TextView icon = text(19, false, Color.WHITE);
      icon.setText(hourIcon(h));
      row.addView(icon, new LinearLayout.LayoutParams(dp(30), ViewGroup.LayoutParams.WRAP_CONTENT));
    }
    TextView temp = text(17, true, Color.WHITE);
    temp.setText(h.temp + "°");
    row.addView(temp, new LinearLayout.LayoutParams(dp(46), ViewGroup.LayoutParams.WRAP_CONTENT));
    int pct = Math.max(0, Math.min(100, h.pop));
    LinearLayout bar = new LinearLayout(mActivity);
    bar.setBackground(MotoColors.rounded(0x40FFFFFF, dp(3)));
    View fill = new View(mActivity);
    fill.setBackground(MotoColors.rounded(hot ? accent : 0xCCFFFFFF, dp(3)));
    bar.addView(fill, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, pct));
    bar.addView(new View(mActivity), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 100 - pct));
    bar.setWeightSum(100);
    row.addView(bar, new LinearLayout.LayoutParams(0, dp(6), 1f));
    TextView pop = text(15, true, Color.WHITE);
    pop.setGravity(Gravity.END);
    pop.setText(h.pop + "%");
    row.addView(pop, new LinearLayout.LayoutParams(dp(44), ViewGroup.LayoutParams.WRAP_CONTENT));
    return row;
  }

  @NonNull
  private static String hourIcon(@NonNull id.moto.link.protocol.Messages.Weather.Hour h)
  {
    if (id.moto.link.protocol.Forecast.isWet(h))
      return "🌧";
    boolean day = h.hour >= 6 && h.hour < 18;
    if (h.code <= 1)
      return day ? "☀️" : "🌙";
    return "☁️";
  }

  @NonNull
  private View buildSearch()
  {
    if (mStopPick != null && mStopDetour != null)
      return buildStopPreview(mStopPick, mStopDetour);
    MotoColors c = mHost.colors();
    LinearLayout col = column();
    LinearLayout head = new LinearLayout(mActivity);
    head.setOrientation(LinearLayout.HORIZONTAL);
    head.setGravity(Gravity.CENTER_VERTICAL);
    ensureQuery();
    mQuery.setHint(mPickStart  ? MotoI18n.t("Where to start from")
                   : mPickStop ? MotoI18n.t("Add a stop on the way")
                               : MotoI18n.t("Search places or addresses"));
    mQuery.setTextColor(c.text);
    mQuery.setHintTextColor(c.textDim);
    mQuery.setBackground(MotoColors.rounded(c.surfaceHigh, dp(22)));
    if (mQuery.getParent() instanceof ViewGroup parent)
      parent.removeView(mQuery);
    // One way out, as everywhere: ← (or system Back). The keyboard's delete clears the text.
    // Same height as the search field beside it.
    head.addView(backButton(this::closeExplicit, c.surfaceHigh, c.text), new LinearLayout.LayoutParams(dp(44), dp(44)));
    LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(0, dp(44), 1f);
    qlp.leftMargin = dp(8);
    head.addView(mQuery, qlp);
    col.addView(head);

    HorizontalScrollView chipScroll = new HorizontalScrollView(mActivity);
    chipScroll.setHorizontalScrollBarEnabled(false);
    chipScroll.setHorizontalFadingEdgeEnabled(true);
    chipScroll.setFadingEdgeLength(dp(24));
    LinearLayout chips = new LinearLayout(mActivity);
    chips.setOrientation(LinearLayout.HORIZONTAL);
    for (String[] cat : mPickStop ? STOP_CATEGORIES : CATEGORIES)
    {
      TextView chip = text(SMALL_SP + 1, false, c.text);
      chip.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
      chip.setText(MotoI18n.t(cat[0]));
      chip.setGravity(Gravity.CENTER);
      chip.setPadding(dp(12), 0, dp(14), 0);
      android.graphics.drawable.GradientDrawable chipBg = new android.graphics.drawable.GradientDrawable();
      chipBg.setCornerRadius(dp(19));
      chipBg.setColor(c.surfaceHigh);
      chip.setBackground(chipBg);
      int[] style = categoryStyle(cat[0]);
      android.graphics.drawable.Drawable icon = tinted(style[0], style[1]);
      if (icon != null)
      {
        icon.setBounds(0, 0, dp(22), dp(22));
        chip.setCompoundDrawables(icon, null, null, null);
        chip.setCompoundDrawablePadding(dp(6));
      }
      chip.setOnClickListener(v -> setQuery(cat[1], true));
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(ROW_DP));
      lp.rightMargin = dp(6);
      chips.addView(chip, lp);
    }
    chipScroll.addView(chips);
    LinearLayout.LayoutParams clp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    clp.topMargin = dp(10);
    col.addView(chipScroll, clp);

    mStatus = text(SMALL_SP + 1, false, c.textDim);
    mStatus.setPadding(dp(4), 0, 0, 0);
    mStatus.setVisibility(View.GONE);
    LinearLayout.LayoutParams slp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    slp.topMargin = dp(10);
    col.addView(mStatus, slp);

    mLoading = buildLoading(c);
    mLoading.setVisibility(View.GONE);
    LinearLayout.LayoutParams llp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    llp.topMargin = dp(10);
    col.addView(mLoading, llp);

    ScrollView scroll = new ScrollView(mActivity);
    mResults = new LinearLayout(mActivity);
    mResults.setOrientation(LinearLayout.VERTICAL);
    scroll.addView(
        mResults, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
    rlp.topMargin = dp(10);
    col.addView(scroll, rlp);
    renderResults();
    return col;
  }

  @NonNull
  private LinearLayout buildLoading(@NonNull MotoColors c)
  {
    LinearLayout box = new LinearLayout(mActivity);
    box.setOrientation(LinearLayout.VERTICAL);
    LinearLayout line = new LinearLayout(mActivity);
    line.setGravity(Gravity.CENTER_VERTICAL);
    line.setPadding(dp(4), 0, 0, 0);
    android.widget.ProgressBar spinner = new android.widget.ProgressBar(mActivity);
    spinner.setIndeterminate(true);
    spinner.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(c.accent));
    line.addView(spinner, new LinearLayout.LayoutParams(dp(18), dp(18)));
    TextView label = text(SMALL_SP + 1, false, c.textDim);
    label.setText(MotoI18n.t("Searching maps…"));
    label.setPadding(dp(8), 0, 0, 0);
    line.addView(label);
    box.addView(line);
    for (int i = 0; i < 2; ++i)
    {
      View card = new View(mActivity);
      card.setBackground(MotoColors.rounded(c.surfaceHigh, dp(12)));
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
      lp.topMargin = dp(6);
      box.addView(card, lp);
    }
    return box;
  }

  private void setLoading(boolean loading)
  {
    if (mLoading != null)
      mLoading.setVisibility(loading ? View.VISIBLE : View.GONE);
  }

  private void ensureQuery()
  {
    if (mQuery != null)
      return;
    mQuery = new EditText(mActivity);
    mQuery.setSingleLine(true);
    mQuery.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
    mQuery.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI
                         | EditorInfo.IME_FLAG_NO_FULLSCREEN);
    mQuery.setTextSize(TypedValue.COMPLEX_UNIT_SP, MotoUiScale.sp(mActivity, BODY_SP));
    mQuery.setPadding(dp(16), 0, dp(16), 0);
    mQuery.addTextChangedListener(new TextWatcher() {
      @Override
      public void beforeTextChanged(CharSequence s, int start, int count, int after)
      {}

      @Override
      public void onTextChanged(CharSequence s, int start, int before, int count)
      {}

      @Override
      public void afterTextChanged(Editable s)
      {
        if (mListening)
        {
          mCategory = false;
          scheduleSearch();
        }
      }
    });
    mQuery.setOnEditorActionListener((v, actionId, event) -> {
      if (actionId == EditorInfo.IME_ACTION_SEARCH || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER))
      {
        hideKeyboard();
        return true;
      }
      return false;
    });
  }

  private void setQuery(@NonNull String query, boolean category)
  {
    if (mQuery == null)
      render();
    if (mQuery == null)
      return;
    mListening = false;
    mQuery.setText(category ? query.trim() : query);
    mQuery.setSelection(mQuery.getText().length());
    mListening = true;
    mCategory = category;
    if (query.trim().isEmpty())
    {
      mLastResults = null;
      MotoSearchEngine.INSTANCE.cancel();
      setLoading(false);
      renderResults();
      mQuery.requestFocus();
      mQuery.post(this::showKeyboard);
    }
    else
    {
      hideKeyboard();
      mHandler.removeCallbacks(mRunSearch);
      runSearch();
    }
  }

  private void scheduleSearch()
  {
    mHandler.removeCallbacks(mRunSearch);
    mHandler.postDelayed(mRunSearch, 350L);
  }

  private void runSearch()
  {
    if (mQuery == null || (mMode != Mode.SEARCH && !isTripPicking()))
      return;
    String text = mQuery.getText().toString();
    if (text.trim().isEmpty())
    {
      mLastResults = null;
      MotoSearchEngine.INSTANCE.cancel();
      setLoading(false);
      renderResults();
      return;
    }
    String query = mCategory ? text.trim() + " " : text;
    MotoSearchEngine.INSTANCE.cancel();
    MotoSearchEngine.INSTANCE.removeListener(this);
    MotoSearchEngine.INSTANCE.addListener(this);
    Location loc = MotoLocationHelper.get(mActivity).getSavedLocation();
    mSearchStamp = System.nanoTime();
    MotoSearchEngine.INSTANCE.setQuery(query);
    boolean started = MotoSearchEngine.INSTANCE.searchInteractive(
        query, mCategory, mCategory ? "en" : MotoFramework.keyboardLocale(mActivity), mSearchStamp, true, loc != null,
        loc != null ? loc.getLatitude() : 0, loc != null ? loc.getLongitude() : 0);
    setStatus(started ? "" : MotoI18n.t("Search unavailable"));
    setLoading(started && (mLastResults == null || mLastResults.length == 0));
  }

  private void setStatus(@NonNull String status)
  {
    if (mStatus == null)
      return;
    mStatus.setText(status);
    mStatus.setVisibility(status.isEmpty() ? View.GONE : View.VISIBLE);
  }

  private void stopSearch()
  {
    mHandler.removeCallbacks(mRunSearch);
    MotoSearchEngine.INSTANCE.removeListener(this);
    MotoSearchEngine.INSTANCE.cancel();
    mLastResults = null;
    setLoading(false);
    mListening = false;
    if (mQuery != null)
      mQuery.setText("");
    mListening = true;
  }

  @Override
  public void onResultsUpdate(@NonNull MotoSearchResult[] results, long timestamp)
  {
    if (timestamp != mSearchStamp)
      return;
    mLastResults = results;
    if (results.length > 0 || !MotoOnlineRelay.get(mActivity).isAvailable())
      setLoading(false);
    renderResults();
  }

  @Override
  public void onResultsEnd(long timestamp)
  {
    if (timestamp != mSearchStamp)
      return;
    setLoading(false);
    setStatus(mLastResults == null || mLastResults.length == 0 ? MotoI18n.t("No places found") : "");
  }

  private void renderResults()
  {
    if (mResults == null)
      return;
    mResults.removeAllViews();
    String text = mQuery == null ? "" : mQuery.getText().toString().trim();
    if (isTripPicking())
    {
      renderTripResults(text);
      return;
    }
    if (text.isEmpty())
    {
      setStatus(mPickStop ? MotoI18n.t("Search a place to stop at on the way") : "");
      if (mPickStart)
        mResults.addView(row(MotoI18n.t("My position"), MotoI18n.t("Start from where you are"), "", () -> {
                           MotoMapObject me = MotoLocationHelper.get(mActivity).getMyPosition();
                           if (me == null)
                           {
                             android.widget.Toast
                                 .makeText(mActivity, MotoI18n.t("Waiting for GPS"), android.widget.Toast.LENGTH_SHORT)
                                 .show();
                             return;
                           }
                           closeExplicit();
                           setStart(me);
                         }), rowParams());
      return;
    }
    if (mLastResults == null)
      return;
    setStatus("");
    if (mPickStop && renderStopResults())
      return;
    int n = 0;
    for (int i = 0; i < mLastResults.length && n < MAX_RESULTS; i++)
    {
      MotoSearchResult r = mLastResults[i];
      if (r.type != MotoSearchResult.TYPE_RESULT)
        continue;
      n++;
      final int index = i;
      String type = r.description == null ? "" : r.description.localizedFeatureType;
      String region = r.description == null ? "" : r.description.region;
      String dist = r.description == null || r.description.distance == null || !r.description.distance.isValid()
                      ? ""
                      : r.description.distance.toString(mActivity);
      String title = r.name == null || r.name.isEmpty() ? type : r.name;
      mResults.addView(resultRow(title, type, region, dist, n == 1, mCategory && n == 1, () -> onResult(r, index)));
    }
  }

  // Detour from the route ahead, or null without a route being followed.
  @Nullable
  private MotoDetour detourTo(double lat, double lon)
  {
    MotoRoutingInfo info = MotoRoutingController.get().getCachedRoutingInfo();
    if (info == null || mDetourLine == null)
      return null;
    double done = info.completionPercent / 100;
    return MotoDetour.estimate(mDetourLine, done, lat, lon,
                               MotoDetour.speed(mDetourLine, done, info.totalTimeInSeconds));
  }

  // While navigating, stop candidates are sorted by detour, not distance. @return false to list them as usual.
  private boolean renderStopResults()
  {
    if (!MotoRoutingController.get().isNavigating())
      return false;
    if (mDetourLine == null)
      mDetourLine = MotoFramework.nativeGetRouteLine();
    List<MotoSearchResult> results = new java.util.ArrayList<>();
    java.util.Map<MotoSearchResult, MotoDetour> detours = new java.util.HashMap<>();
    for (MotoSearchResult r : mLastResults)
    {
      MotoDetour d = r.type == MotoSearchResult.TYPE_RESULT ? detourTo(r.lat, r.lon) : null;
      if (d == null)
        continue;
      results.add(r);
      detours.put(r, d);
    }
    if (results.isEmpty())
      return false;
    results.sort((a, b) -> {
      MotoDetour da = detours.get(a);
      MotoDetour db = detours.get(b);
      return da.minutes != db.minutes ? Integer.compare(da.minutes, db.minutes) : Double.compare(da.offM, db.offM);
    });
    for (int i = 0; i < results.size() && i < MAX_RESULTS; i++)
    {
      MotoSearchResult r = results.get(i);
      MotoDetour d = detours.get(r);
      String type = r.description == null ? "" : r.description.localizedFeatureType;
      String title = r.name == null || r.name.isEmpty() ? type : r.name;
      mResults.addView(
          resultRow(title, type, d.offLabel(), "+" + d.minutes + " min", false, false, () -> onResult(r, 0)));
    }
    return true;
  }

  private void clearStopPick()
  {
    if (mStopPick != null)
      hideDetour();
    mStopPick = null;
    mStopDetour = null;
    mDetourLine = null;
  }

  // Removes the dashed detour and follows the rider again, as before the preview framed the stop.
  private void hideDetour()
  {
    MotoFramework.nativeHideDetour();
    if (MotoRoutingController.get().isNavigating()
        && MotoLocationState.getMode()
               == MotoLocationState.NOT_FOLLOW)
      MotoLocationState.nativeSwitchToNextMode();
  }

  private void backToStopResults()
  {
    hideDetour();
    mStopPick = null;
    mStopDetour = null;
    render();
  }

  @NonNull
  private View buildStopPreview(@NonNull MotoSearchResult r, @NonNull MotoDetour d)
  {
    MotoColors c = mHost.colors();
    LinearLayout col = column();
    col.addView(header(MotoI18n.t("Add stop"), null, this::backToStopResults));
    String type = r.description == null ? "" : r.description.localizedFeatureType;
    String name = r.name == null || r.name.isEmpty() ? type : r.name;
    LinearLayout body = new LinearLayout(mActivity);
    body.setOrientation(LinearLayout.VERTICAL);
    body.setPadding(dp(4), dp(14), dp(4), 0);
    TextView t = text(TITLE_SP + 2, true, c.text);
    t.setText(name);
    t.setMaxLines(2);
    t.setEllipsize(TextUtils.TruncateAt.END);
    body.addView(t);
    String sub = join(type, r.description == null ? null : r.description.region);
    if (!sub.isEmpty())
    {
      TextView s = text(SMALL_SP + 1, false, c.textDim);
      s.setText(sub);
      s.setMaxLines(2);
      s.setEllipsize(TextUtils.TruncateAt.END);
      LinearLayout.LayoutParams lp =
          new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
      lp.topMargin = dp(3);
      body.addView(s, lp);
    }
    LinearLayout facts = new LinearLayout(mActivity);
    facts.setOrientation(LinearLayout.HORIZONTAL);
    facts.addView(
        fact("+" + d.minutes + " min",
             d.onRoute() ? MotoI18n.t("detour · on route") : MotoI18n.t("detour · ") + d.offLabel(), c.accent),
        new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    MotoRoutingInfo info = MotoRoutingController.get().getCachedRoutingInfo();
    if (info != null)
    {
      long arrive = System.currentTimeMillis() + 1000L * (info.totalTimeInSeconds + d.minutes * 60L);
      facts.addView(fact(new java.text.SimpleDateFormat("HH:mm", Locale.ENGLISH).format(new Date(arrive)),
                         MotoI18n.t("new arrival"), c.text),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    }
    LinearLayout.LayoutParams flp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    flp.topMargin = dp(18);
    body.addView(facts, flp);
    TextView order = text(SMALL_SP + 1, false, c.textDim);
    order.setText(stopOrder(name, c.accent));
    order.setMaxLines(2);
    order.setEllipsize(TextUtils.TruncateAt.END);
    LinearLayout.LayoutParams olp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    olp.topMargin = dp(14);
    body.addView(order, olp);
    col.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

    TextView add = button(MotoI18n.t("Add as next stop"), true);
    add.setOnClickListener(v -> {
      MotoMapObject obj = MotoMapObject.createMapObject(MotoMapObject.SEARCH, name, type, r.lat, r.lon);
      addStopAndRide(obj, MotoRoutingController.get().isNavigating());
      closeExplicit();
      sync();
    });
    col.addView(add, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(BUTTON_DP)));
    return col;
  }

  // A stop added mid-ride rebuilds the route; guidance goes on by itself once it is built.
  private void addStopAndRide(@NonNull MotoMapObject stop, boolean navigating)
  {
    MotoRoutingController rc = MotoRoutingController.get();
    rc.addStop(stop);
    mResumeNav = navigating;
    if (navigating)
      rc.requestMotoAutoStart();
  }

  /// Where a next stop goes: You → new stop → the stop after it, if any → destination.
  @NonNull
  private CharSequence stopOrder(@NonNull String stop, int accent)
  {
    String next = null;
    String dest = null;
    int stops = 0;
    RouteMarkData[] points = MotoFramework.nativeGetRoutePoints();
    if (points != null)
    {
      int count = points.length;
      RouteMarkData[] ordered = points.clone();
      java.util.Arrays.sort(ordered, java.util.Comparator.comparingInt(m -> routeIndex(m, count)));
      for (RouteMarkData m : ordered)
        if (m.mPointType == RouteMarkType.Finish)
          dest = m.mTitle;
        else if (m.mPointType == RouteMarkType.Intermediate && !MotoGpxImport.VIA_TITLE.equals(m.mTitle))
        {
          if (next == null)
            next = m.mTitle;
          stops++;
        }
    }
    android.text.SpannableStringBuilder s = new android.text.SpannableStringBuilder(MotoI18n.t("You  →  "));
    int start = s.length();
    s.append(stop);
    s.setSpan(new android.text.style.ForegroundColorSpan(accent), start, s.length(), 0);
    s.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), start, s.length(), 0);
    if (next != null)
      s.append("  →  ").append(next);
    if (stops > 1)
      s.append("  →  …");
    if (dest != null && !dest.isEmpty())
      s.append("  →  ").append(dest);
    return s;
  }

  @NonNull
  private View fact(@NonNull String big, @NonNull String small, int color)
  {
    MotoColors c = mHost.colors();
    LinearLayout box = new LinearLayout(mActivity);
    box.setOrientation(LinearLayout.VERTICAL);
    TextView b = text(TITLE_SP + 8, true, color);
    b.setText(big);
    box.addView(b);
    TextView s = text(SMALL_SP, false, c.textDim);
    s.setText(small);
    s.setPadding(0, dp(4), 0, 0);
    box.addView(s);
    return box;
  }

  private void onResult(@NonNull MotoSearchResult r, int index)
  {
    hideKeyboard();
    String type = r.description == null ? "" : r.description.localizedFeatureType;
    MotoMapObject obj = MotoMapObject.createMapObject(MotoMapObject.SEARCH, r.name == null ? "" : r.name, type, r.lat, r.lon);
    if (isTripPicking())
    {
      String title = r.name == null || r.name.isEmpty() ? type : r.name;
      applyTripPick(new MotoTripPlans.Waypoint(title, r.lat, r.lon, false, MotoStopTypes.near(r.lat, r.lon)));
      return;
    }
    if (mPickStart)
    {
      closeExplicit();
      setStart(obj);
      return;
    }
    if (mPickStop && MotoRoutingController.get().isNavigating())
    {
      MotoDetour d = detourTo(r.lat, r.lon);
      if (d != null)
      {
        mStopPick = r;
        mStopDetour = d;
        Location me = MotoLocationHelper.get(mActivity).getSavedLocation();
        MotoFramework.nativeShowDetour(new double[] {d.joinLat, d.joinLon, r.lat, r.lon},
                                   me == null ? new double[0] : new double[] {me.getLatitude(), me.getLongitude()});
        render();
        return;
      }
    }
    if (mPickStop)
    {
      addStopAndRide(obj, MotoRoutingController.get().isNavigating());
      closeExplicit();
      sync();
      return;
    }
    mFromSearch = true;
    MotoSearchEngine.INSTANCE.selectResult(index);
    mActivity.getMapScene().setSelectedPlace(r.lat, r.lon, r.name);
    mHandler.postDelayed(() -> {
      if (mPlace == null && mMode == Mode.SEARCH && mFromSearch)
      {
        MotoFramework.nativeSetViewportCenter(r.lat, r.lon, 16);
        setPlace(obj);
      }
    }, 700L);
  }

  @NonNull
  private View buildSaved()
  {
    MotoColors c = mHost.colors();
    LinearLayout col = column();
    List<MotoTripPlans.Plan> plans = MotoTripPlans.load(mActivity);
    ScrollView scroll = new ScrollView(mActivity);
    LinearLayout list = new LinearLayout(mActivity);
    list.setOrientation(LinearLayout.VERTICAL);
    for (MotoTripPlans.Plan plan : plans)
      list.addView(tripRow(plan, plan.name.equals(mSelectedTrip)), rowParams());
    if (plans.isEmpty())
      col.addView(emptyTrips(), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
    else
    {
      scroll.addView(
          list, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
      col.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
    }
    col.addView(tripActions());
    return col;
  }

  @NonNull
  private View emptyTrips()
  {
    return emptyState(id.moto.nav.R.drawable.ic_moto_route, MotoI18n.t("No saved trips yet"),
                      MotoI18n.t("Plan one here, import a .gpx file, or send one from RYDNEX LINK."));
  }

  @NonNull
  private View emptyState(int iconRes, @NonNull String title, @Nullable String sub)
  {
    MotoColors c = mHost.colors();
    LinearLayout box = new LinearLayout(mActivity);
    box.setOrientation(LinearLayout.VERTICAL);
    box.setGravity(Gravity.CENTER);
    box.setPadding(dp(16), 0, dp(16), 0);
    android.graphics.drawable.Drawable ico = tinted(iconRes, c.textDim);
    if (ico != null)
    {
      ImageView iv = new ImageView(mActivity);
      iv.setImageDrawable(ico);
      LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(28), dp(28));
      ilp.bottomMargin = dp(8);
      box.addView(iv, ilp);
    }
    TextView t = text(BODY_SP, true, c.text);
    t.setText(title);
    t.setGravity(Gravity.CENTER);
    box.addView(t);
    if (sub != null)
    {
      TextView s = text(SMALL_SP, false, c.textDim);
      s.setText(sub);
      s.setGravity(Gravity.CENTER);
      LinearLayout.LayoutParams slp =
          new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
      slp.topMargin = dp(4);
      box.addView(s, slp);
    }
    return box;
  }

  // Pinned under the list, outside its scroll.
  @NonNull
  private View tripActions()
  {
    MotoColors c = mHost.colors();
    LinearLayout bar = new LinearLayout(mActivity);
    bar.setOrientation(LinearLayout.VERTICAL);
    View line = new View(mActivity);
    line.setBackgroundColor(c.surfaceHigh);
    bar.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
    LinearLayout row = new LinearLayout(mActivity);
    row.setOrientation(LinearLayout.HORIZONTAL);
    TextView importGpx = pill(MotoI18n.t("Import GPX"), false);
    importGpx.setTextSize(TypedValue.COMPLEX_UNIT_SP, MotoUiScale.sp(mActivity, 15));
    importGpx.setTypeface(Typeface.DEFAULT_BOLD);
    importGpx.setSingleLine(true);
    importGpx.setEllipsize(TextUtils.TruncateAt.END);
    importGpx.setOnClickListener(v -> importGpx());
    LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(0, dp(48), 1f);
    ilp.rightMargin = dp(8);
    row.addView(importGpx, ilp);
    TextView add = pill(MotoI18n.t("+  New trip"), true);
    add.setTextSize(TypedValue.COMPLEX_UNIT_SP, MotoUiScale.sp(mActivity, 15));
    add.setTypeface(Typeface.DEFAULT_BOLD);
    add.setSingleLine(true);
    add.setEllipsize(TextUtils.TruncateAt.END);
    add.setOnClickListener(v -> openNewTrip());
    row.addView(add, new LinearLayout.LayoutParams(0, dp(48), 1f));
    LinearLayout.LayoutParams rlp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    rlp.topMargin = dp(10);
    bar.addView(row, rlp);
    return bar;
  }

  private void importGpx()
  {
    if (!mImportBusy)
      mActivity.pickGpx(this::readGpx);
  }

  // Parsed off the main thread; names come from the map afterwards, which needs the main thread.
  private void readGpx(@NonNull android.net.Uri uri)
  {
    mImportBusy = true;
    android.content.ContentResolver cr = mActivity.getContentResolver();
    new Thread(() -> {
      String fileName = MotoI18n.t("Imported trip");
      long size = -1;
      try (android.database.Cursor cur = cr.query(uri, null, null, null, null))
      {
        if (cur != null && cur.moveToFirst())
        {
          int n = cur.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
          int z = cur.getColumnIndex(android.provider.OpenableColumns.SIZE);
          if (n >= 0 && !cur.isNull(n))
            fileName = cur.getString(n);
          if (z >= 0 && !cur.isNull(z))
            size = cur.getLong(z);
        }
      }
      catch (RuntimeException ignored)
      {
        // The name is only a fallback for the trip name.
      }
      id.moto.link.protocol.Gpx.Trip trip = null;
      String error;
      if (size > id.moto.link.protocol.Gpx.MAX_BYTES)
        error = MotoI18n.t("File too large (max 5 MB)");
      else
      {
        error = null;
        try (java.io.InputStream in = cr.openInputStream(uri))
        {
          if (in == null)
            error = MotoI18n.t("Can't read this file");
          else
            trip = id.moto.link.protocol.Gpx.parse(new java.io.BufferedInputStream(in), fileName);
        }
        catch (id.moto.link.protocol.Gpx.GpxException e)
        {
          error = switch (e.reason)
          {
            case TOO_LARGE -> MotoI18n.t("File too large (max 5 MB)");
            case BROKEN -> MotoI18n.t("This is not a GPX file");
            case NO_ROUTE -> MotoI18n.t("No route in this file");
          };
        }
        catch (java.io.IOException | RuntimeException e)
        {
          error = MotoI18n.t("Can't read this file");
        }
      }
      id.moto.link.protocol.Gpx.Trip parsed = trip;
      String failed = error;
      mHandler.post(() -> {
        mImportBusy = false;
        if (failed != null)
          android.widget.Toast.makeText(mActivity, failed, android.widget.Toast.LENGTH_LONG).show();
        else if (isTrips() && mTripEdit == EDIT_NONE)
          openImport(parsed);
      });
    }, "GpxImport").start();
  }

  private void openImport(@NonNull id.moto.link.protocol.Gpx.Trip trip)
  {
    MotoTripPlans.Plan plan =
        MotoGpxImport.toPlan(trip, MotoTripPlans.uniqueName(mActivity, trip.name), MotoGpxImport.MAP);
    cancelTripPreview();
    mImport = plan;
    mImportTrip = trip;
    mImportSavedAs = null;
    startPlan(plan);
    render();
  }

  void reviewTrip(@NonNull id.moto.link.protocol.Gpx.Trip trip, @NonNull String savedName)
  {
    for (MotoTripPlans.Plan p : MotoTripPlans.load(mActivity))
      if (p.name.equals(savedName))
      {
        cancelTripPreview();
        mImport = p;
        mImportTrip = trip;
        mImportSavedAs = savedName;
        startPlan(p);
        render();
        return;
      }
  }

  private void cancelImport()
  {
    mImport = null;
    mImportTrip = null;
    mImportSavedAs = null;
    cancelTripPreview();
    render();
  }

  private void saveImport(boolean ride)
  {
    MotoTripPlans.Plan p = mImport;
    if (p == null)
      return;
    if (mImportSavedAs != null)
      MotoTripPlans.delete(mActivity, mImportSavedAs);
    mImportSavedAs = null;
    // Riding it now counts as opening it.
    MotoTripPlans.Plan plan =
        new MotoTripPlans.Plan(MotoTripPlans.uniqueName(mActivity, p.name), p.start, p.waypoints, p.route, !ride);
    MotoTripPlans.add(mActivity, plan);
    mImport = null;
    mImportTrip = null;
    if (!ride)
    {
      mSelectedTrip = plan.name;
      render();
      return;
    }
    rideTrip(plan);
  }

  // From the trip's start when the rider is near it, else joined at its nearest point; the saved trip stays whole.
  private void rideTrip(@NonNull MotoTripPlans.Plan plan)
  {
    MotoGpxImport.Join join = joinFor(plan);
    cancelTripPreview();
    close();
    if (join == null)
    {
      startPlan(plan);
      startNavigation();
      return;
    }
    MotoRoutingController.get().requestMotoAutoStart();
    startPlan(new MotoTripPlans.Plan(plan.name, null, join.waypoints, null));
  }

  @Nullable
  private MotoGpxImport.Join joinFor(@NonNull MotoTripPlans.Plan plan)
  {
    Location loc = MotoLocationHelper.get(mActivity).getSavedLocation();
    return loc == null ? null : MotoGpxImport.join(plan, loc.getLatitude(), loc.getLongitude());
  }

  @NonNull
  private View buildImport()
  {
    MotoColors c = mHost.colors();
    MotoTripPlans.Plan plan = mImport;
    id.moto.link.protocol.Gpx.Trip trip = mImportTrip;
    LinearLayout col = column();
    if (plan == null || trip == null)
      return col;
    LinearLayout top = new LinearLayout(mActivity);
    top.setOrientation(LinearLayout.VERTICAL);

    LinearLayout nameRow = new LinearLayout(mActivity);
    nameRow.setOrientation(LinearLayout.HORIZONTAL);
    nameRow.setGravity(Gravity.CENTER_VERTICAL);
    TextView name = text(BODY_SP + 2, true, c.text);
    name.setText(plan.name);
    name.setSingleLine(true);
    name.setEllipsize(TextUtils.TruncateAt.END);
    nameRow.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    android.widget.ImageView pencil = new android.widget.ImageView(mActivity);
    pencil.setImageDrawable(tinted(id.moto.nav.R.drawable.ic_edit, c.textDim));
    pencil.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);
    pencil.setPadding(dp(8), dp(8), dp(8), dp(8));
    pencil.setOnClickListener(v -> renameImport());
    nameRow.addView(pencil, new LinearLayout.LayoutParams(dp(44), dp(44)));
    nameRow.setOnClickListener(v -> renameImport());
    top.addView(nameRow);

    boolean fromTrack = trip.routePoints == 0 && plan.viaCount() > 0;
    String sub = (fromTrack ? MotoI18n.t("from GPX track · ") : MotoI18n.t("from GPX · "))
               + formatDistance(plan.route.meters) + " · ~" + formatDuration(plan.route.seconds);
    if (trip.routeCount > 1)
      sub += " · 1 of " + trip.routeCount + MotoI18n.t(" routes");
    TextView subtitle = text(SMALL_SP, false, c.textDim);
    subtitle.setText(sub);
    top.addView(subtitle);

    MotoGpxImport.Join join = joinFor(plan);
    if (join != null)
    {
      TextView note = text(SMALL_SP, false, c.text);
      boolean named = plan.start != null && !MotoGpxImport.START_TITLE.equals(plan.start.title);
      String startAt = named ? ", in " + plan.start.title : "";
      String joinAt = MotoFramework.nativeGetAddress(join.lat, join.lon);
      Location loc = MotoLocationHelper.get(mActivity).getSavedLocation();
      double away = loc == null || plan.start == null
                      ? 0
                      : id.moto.link.protocol.Geo.distance(loc.getLatitude(), loc.getLongitude(), plan.start.lat,
                                                           plan.start.lon);
      note.setText(MotoI18n.t("This trip starts ") + formatDistance(away) + MotoI18n.t(" away") + startAt
                   + MotoI18n.t(". Ride now joins it at the nearest point")
                   + (joinAt == null || joinAt.isEmpty() ? "" : ": " + joinAt) + ", " + formatDistance(join.meters)
                   + MotoI18n.t(" from you."));
      note.setPadding(dp(12), dp(10), dp(12), dp(10));
      note.setBackground(MotoColors.rounded(c.surfaceHigh, dp(12)));
      LinearLayout.LayoutParams nlp =
          new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
      nlp.topMargin = dp(10);
      top.addView(note, nlp);
    }

    LinearLayout stops = new LinearLayout(mActivity);
    stops.setOrientation(LinearLayout.VERTICAL);
    if (plan.start != null)
      stops.addView(importRow(c.ok, dp(12),
                              fromTrack && !MotoGpxImport.START_TITLE.equals(plan.start.title)
                                  ? MotoI18n.t("Start · ") + plan.start.title
                                  : plan.start.title,
                              false));
    List<MotoTripPlans.Waypoint> named = new java.util.ArrayList<>();
    for (int i = 0; i < plan.waypoints.size() - 1; i++)
      if (!plan.waypoints.get(i).via)
        named.add(plan.waypoints.get(i));
    for (int i = 0; i < Math.min(2, named.size()); i++)
    {
      String label = MotoI18n.t("Stop ") + (i + 1);
      String title = named.get(i).title;
      stops.addView(importRow(c.accent, dp(10), MotoStopTypes.icon(named.get(i).type),
                              title.equals(label) ? label : label + " · " + title, false));
    }
    if (named.size() > 2)
    {
      int more = named.size() - 2;
      stops.addView(importRow(c.accent, dp(10),
                              more + (more == 1 ? MotoI18n.t(" more stop") : MotoI18n.t(" more stops")), false));
    }
    int vias = plan.viaCount();
    if (vias > 0)
      stops.addView(importRow(VIA_COLOR, dp(8),
                              vias + (vias == 1 ? MotoI18n.t(" via point") : MotoI18n.t(" via points"))
                                  + (fromTrack ? MotoI18n.t(" along the track") : ""),
                              true));
    stops.addView(importRow(c.accent, dp(12), plan.destination().title, false));
    LinearLayout.LayoutParams stlp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    stlp.topMargin = dp(8);
    top.addView(stops, stlp);

    if (trip.routePoints > id.moto.link.protocol.Gpx.MAX_STOPS)
      top.addView(importNote(trip.routePoints + MotoI18n.t(" route points → ") + named.size()
                                 + (named.size() == 1 ? MotoI18n.t(" named stop") : MotoI18n.t(" named stops")),
                             c.warn));
    if (vias > 0)
      top.addView(
          importNote(MotoI18n.t("Via points keep the route on the track. They are passed silently."), c.textDim));

    ScrollView scroll = new ScrollView(mActivity);
    scroll.addView(
        top, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    col.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

    LinearLayout row = new LinearLayout(mActivity);
    row.setOrientation(LinearLayout.HORIZONTAL);
    TextView save = button(MotoI18n.t("☆ Save"), false);
    save.setOnClickListener(v -> saveImport(false));
    LinearLayout.LayoutParams svp = new LinearLayout.LayoutParams(0, dp(BUTTON_DP), 1f);
    svp.rightMargin = dp(8);
    row.addView(save, svp);
    TextView ride = button(join == null ? MotoI18n.t("Ride now") : MotoI18n.t("Join route"), true);
    ride.setOnClickListener(v -> saveImport(true));
    row.addView(ride, new LinearLayout.LayoutParams(0, dp(BUTTON_DP), 1.45f));
    LinearLayout.LayoutParams rlp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    rlp.topMargin = dp(10);
    col.addView(row, rlp);
    return col;
  }

  @NonNull
  private View importRow(int dotColor, int dotSize, @NonNull String label, boolean dim)
  {
    return importRow(dotColor, dotSize, 0, label, dim);
  }

  @NonNull
  private View importRow(int dotColor, int dotSize, @DrawableRes int icon, @NonNull String label, boolean dim)
  {
    MotoColors c = mHost.colors();
    LinearLayout row = new LinearLayout(mActivity);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setMinimumHeight(dp(34));
    FrameLayout slot = new FrameLayout(mActivity);
    if (icon != 0)
    {
      ImageView i = new ImageView(mActivity);
      i.setImageResource(icon);
      slot.addView(i, new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER));
    }
    else
    {
      View dot = new View(mActivity);
      dot.setBackground(MotoColors.rounded(dotColor, dotSize / 2));
      slot.addView(dot, new FrameLayout.LayoutParams(dotSize, dotSize, Gravity.CENTER));
    }
    row.addView(slot, new LinearLayout.LayoutParams(dp(20), dp(20)));
    TextView t = text(dim ? SMALL_SP : BODY_SP - 1, false, dim ? c.textDim : c.text);
    t.setText(label);
    t.setSingleLine(true);
    t.setEllipsize(TextUtils.TruncateAt.END);
    LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    tlp.leftMargin = dp(10);
    row.addView(t, tlp);
    return row;
  }

  @NonNull
  private View importNote(@NonNull String label, int color)
  {
    TextView t = text(SMALL_SP, false, color);
    t.setText(label);
    t.setPadding(0, dp(6), 0, 0);
    return t;
  }

  private void renameImport()
  {
    MotoTripPlans.Plan p = mImport;
    if (p == null)
      return;
    EditText input = new EditText(mActivity);
    input.setSingleLine(true);
    input.setHint(MotoI18n.t("Trip name"));
    input.setText(p.name);
    input.setSelectAllOnFocus(true);
    FrameLayout box = new FrameLayout(mActivity);
    box.setPadding(dp(24), dp(8), dp(24), 0);
    box.addView(input);
    new android.app.AlertDialog.Builder(mActivity)
        .setTitle(MotoI18n.t("Trip name"))
        .setView(box)
        .setPositiveButton("OK",
                           (d, w) -> {
                             String name = input.getText().toString().trim();
                             MotoTripPlans.Plan cur = mImport;
                             if (name.isEmpty() || cur == null)
                               return;
                             String unique =
                                 name.equals(mImportSavedAs) ? name : MotoTripPlans.uniqueName(mActivity, name);
                             mImport = new MotoTripPlans.Plan(unique, cur.start, cur.waypoints, cur.route, true);
                             render();
                           })
        .setNegativeButton(MotoI18n.t("Cancel"), null)
        .show();
  }

  @NonNull
  private View tripRow(@NonNull MotoTripPlans.Plan plan, boolean selected)
  {
    MotoColors c = mHost.colors();
    LinearLayout box = new LinearLayout(mActivity);
    box.setOrientation(LinearLayout.VERTICAL);
    box.setPadding(dp(14), dp(9), dp(8), dp(9));
    box.setBackground(rowBackground(selected));
    LinearLayout row = new LinearLayout(mActivity);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setMinimumHeight(dp(38));
    LinearLayout texts = new LinearLayout(mActivity);
    texts.setOrientation(LinearLayout.VERTICAL);
    TextView t = text(BODY_SP, true, c.text);
    t.setText(plan.name);
    t.setSingleLine(true);
    t.setEllipsize(TextUtils.TruncateAt.END);
    texts.addView(t);
    int stops = plan.stopCount();
    TextView s = text(SMALL_SP, false, c.textDim);
    s.setText((stops == 0 ? "" : stops + (stops == 1 ? MotoI18n.t(" stop · ") : MotoI18n.t(" stops · ")))
              + MotoI18n.t("to ") + plan.destination().title);

    s.setSingleLine(true);
    s.setEllipsize(TextUtils.TruncateAt.END);
    LinearLayout.LayoutParams slp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    slp.topMargin = dp(2);
    LinearLayout line = new LinearLayout(mActivity);
    line.setOrientation(LinearLayout.HORIZONTAL);
    line.setGravity(Gravity.CENTER_VERTICAL);
    if (plan.fresh)
    {
      TextView badge = text(SMALL_SP - 3, true, c.onAccent);
      badge.setText(MotoI18n.t("New"));
      badge.setPadding(dp(6), 0, dp(6), 0);
      badge.setBackground(MotoColors.rounded(c.accent, dp(6)));
      LinearLayout.LayoutParams blp =
          new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
      blp.rightMargin = dp(6);
      line.addView(badge, blp);
    }
    // Each kind of stop once, in riding order; a few, so the stop count still shows.
    java.util.Set<StopType> kinds = new java.util.LinkedHashSet<>();
    for (int i = 0; i < plan.waypoints.size() - 1 && kinds.size() < 3; i++)
      if (!plan.waypoints.get(i).via && plan.waypoints.get(i).type != StopType.STOP)
        kinds.add(plan.waypoints.get(i).type);
    for (StopType k : kinds)
    {
      ImageView i = new ImageView(mActivity);
      i.setImageResource(MotoStopTypes.icon(k));
      LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(18), dp(18));
      ilp.rightMargin = dp(4);
      line.addView(i, ilp);
    }
    if (!kinds.isEmpty())
      ((LinearLayout.LayoutParams) line.getChildAt(line.getChildCount() - 1).getLayoutParams()).rightMargin = dp(6);
    line.addView(s, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    texts.addView(line, slp);
    row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    if (plan.route != null)
    {
      TextView d = text(SMALL_SP + 1, true, c.textDim);
      d.setText(formatDistance(plan.route.meters));
      d.setPadding(dp(10), 0, dp(4), 0);
      row.addView(d);
    }
    if (!selected)
      row.addView(goButton(MotoI18n.t("Ride"), () -> {
                    MotoTripPlans.markSeen(mActivity, plan.name);
                    rideTrip(plan);
                  }), goParams());
    box.addView(row);
    if (selected)
      addRowActions(
          box,
          rowActionPill(MotoI18n.t("Delete"), c.accent, c.surfaceHigh, 12, () -> confirmDeleteTrip(plan)),
          rowActionPill(MotoI18n.t("Edit"), c.text, c.surfaceHigh, 12, () -> openTripEdit(plan)),
          rowActionPill(MotoI18n.t("Ride"), c.onAccent, c.accent, 15, () -> {
            MotoTripPlans.markSeen(mActivity, plan.name);
            if (MotoRoutingController.get().isBuilt() && joinFor(plan) == null)
            {
              closeExplicit();
              startNavigation();
            }
            else
            {
              rideTrip(plan);
            }
          }));
    box.setOnClickListener(v -> {
      if (selected)
      {
        cancelTripPreview();
        render();
      }
      else
        selectTrip(plan);
    });
    return box;
  }

  /// The always-visible primary action of a list row (Start, Navigate): a round red button.
  @NonNull
  private View goButton(@NonNull String label, @NonNull Runnable onClick)
  {
    MotoColors c = mHost.colors();
    android.widget.ImageView go = new android.widget.ImageView(mActivity);
    go.setImageDrawable(tinted(id.moto.nav.R.drawable.ic_moto_navigate, c.onAccent));
    go.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);
    go.setPadding(dp(11), dp(11), dp(11), dp(11));
    go.setBackground(MotoColors.rounded(c.accent, dp(22)));
    go.setContentDescription(label);
    go.setOnClickListener(v -> onClick.run());
    return go;
  }

  @NonNull
  private LinearLayout.LayoutParams goParams()
  {
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(44), dp(44));
    lp.leftMargin = dp(8);
    return lp;
  }

  /// A list row: grey at rest; the picked one turns white with a red outline.
  @NonNull
  private android.graphics.drawable.GradientDrawable rowBackground(boolean selected)
  {
    MotoColors c = mHost.colors();
    android.graphics.drawable.GradientDrawable bg = MotoColors.rounded(selected ? c.card : c.surfaceHigh, dp(14));
    if (selected)
      bg.setStroke(dp(2), c.accent);
    return bg;
  }

  /// Actions of a selected list row, aligned right; the primary one goes last.
  private void addRowActions(@NonNull LinearLayout box, @NonNull View... views)
  {
    LinearLayout actions = new LinearLayout(mActivity);
    actions.setOrientation(LinearLayout.HORIZONTAL);
    actions.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
    for (int i = 0; i < views.length; i++)
    {
      View v = views[i];
      if (views.length >= 3 && v instanceof TextView)
        v.setPadding(dp(11), 0, dp(11), 0);
      LinearLayout.LayoutParams lp =
          new LinearLayout.LayoutParams(v instanceof TextView ? ViewGroup.LayoutParams.WRAP_CONTENT : dp(44), dp(44));
      if (i > 0)
        lp.leftMargin = dp(6);
      actions.addView(v, lp);
    }
    LinearLayout.LayoutParams alp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    alp.topMargin = dp(8);
    alp.rightMargin = dp(2);
    box.addView(actions, alp);
  }

  @NonNull
  private TextView rowActionPill(@NonNull String label, int textColor, int bgColor, int padDp, @NonNull Runnable onClick)
  {
    TextView b = text(14, true, textColor);
    b.setText(label);
    b.setSingleLine(true);
    b.setEllipsize(TextUtils.TruncateAt.END);
    b.setGravity(Gravity.CENTER);
    b.setPadding(dp(padDp), 0, dp(padDp), 0);
    b.setBackground(MotoColors.rounded(bgColor, dp(22)));
    b.setOnClickListener(v -> onClick.run());
    return b;
  }

  @NonNull
  private TextView textButton(@NonNull String label, boolean primary, @NonNull Runnable onClick)
  {
    MotoColors c = mHost.colors();
    TextView b = text(15, true, primary ? c.onAccent : c.accent);
    b.setText(label);
    b.setSingleLine(true);
    b.setEllipsize(TextUtils.TruncateAt.END);
    b.setGravity(Gravity.CENTER);
    b.setPadding(dp(16), 0, dp(16), 0);
    b.setBackground(MotoColors.rounded(primary ? c.accent : c.surfaceHigh, dp(22)));
    b.setOnClickListener(v -> onClick.run());
    return b;
  }

  @NonNull
  private View iconButton(int icon, int tint, @NonNull String label, @NonNull Runnable onClick)
  {
    MotoColors c = mHost.colors();
    android.widget.ImageView b = new android.widget.ImageView(mActivity);
    b.setImageDrawable(tinted(icon, tint));
    b.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);
    b.setPadding(dp(9), dp(9), dp(9), dp(9));
    b.setBackground(MotoColors.rounded(c.surfaceHigh, dp(22)));
    b.setContentDescription(label);
    b.setOnClickListener(v -> onClick.run());
    return b;
  }

  // Shows the whole route beside the list: the stored line when there is one, else it is built.
  private void selectTrip(@NonNull MotoTripPlans.Plan plan)
  {
    if (plan.name.equals(mSelectedTrip) && MotoRoutingController.get().isPlanning())
      return;
    mSelectedTrip = plan.name;
    startPlan(plan);
    render();
  }

  private void cancelTripPreview()
  {
    mSelectedTrip = null;
    mPreview = null;
    mActivity.cancelMotoPending();
    MotoRoutingController rc = MotoRoutingController.get();
    if (rc.isPlanning())
      rc.cancel();
  }

  private void confirmDeleteTrip(@NonNull MotoTripPlans.Plan plan)
  {
    new android.app.AlertDialog.Builder(mActivity)
        .setMessage(MotoI18n.t("Delete trip \"") + plan.name + "\"?")
        .setPositiveButton(MotoI18n.t("Delete"),
                           (d, w) -> {
                             MotoTripPlans.delete(mActivity, plan.name);
                             if (plan.name.equals(mSelectedTrip))
                               cancelTripPreview();
                             render();
                           })
        .setNegativeButton(MotoI18n.t("Cancel"), null)
        .show();
  }

  @Nullable
  private MotoTripPlans.Plan selectedTrip()
  {
    if (mSelectedTrip == null)
      return null;
    for (MotoTripPlans.Plan plan : MotoTripPlans.load(mActivity))
      if (plan.name.equals(mSelectedTrip))
        return plan;
    return null;
  }

  private boolean isTripPicking()
  {
    return isTrips() && mTripEdit != EDIT_NONE && mTripPick != PICK_NONE;
  }

  private void openTripEdit(@NonNull MotoTripPlans.Plan plan)
  {
    MotoTripPlans.markSeen(mActivity, plan.name);
    if (!plan.name.equals(mSelectedTrip) || (!MotoRoutingController.get().isPlanning() && mPreview == null))
    {
      mSelectedTrip = plan.name;
      startPlan(plan);
    }
    openEditor(EDIT_TRIP, plan.name, plan.start, plan.waypoints);
  }

  // A new trip starts from searching its destination.
  void openNewTrip()
  {
    cancelTripPreview();
    openEditor(EDIT_NEW, "", null, java.util.Collections.emptyList());
    mTripPick = PICK_END;
    render();
    setQuery("", false);
  }

  private void openEditor(int kind, @NonNull String name, @Nullable MotoTripPlans.Waypoint start,
                          @NonNull List<MotoTripPlans.Waypoint> points)
  {
    mTripEdit = kind;
    mTripPick = PICK_NONE;
    mTripCandidate = null;
    mDraftOriginal = kind == EDIT_TRIP ? name : null;
    mDraftStart = start;
    mDraft.clear();
    mDraft.addAll(points);
    mTripName = new EditText(mActivity);
    mTripName.setSingleLine(true);
    mTripName.setText(name);
    mTripName.setHint(MotoI18n.t("Trip name (optional)"));
    mTripName.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
    mTripName.setTextSize(TypedValue.COMPLEX_UNIT_SP, MotoUiScale.sp(mActivity, BODY_SP));
    mTripName.setPadding(dp(12), 0, dp(12), 0);
    render();
  }

  private void leaveEditor()
  {
    mTripEdit = EDIT_NONE;
    mTripCandidate = null;
    mDraftOriginal = null;
    mDraft.clear();
    mTripName = null;
    closeTripPick();
    mActivity.closePlacePage();
  }

  private void cancelTripEdit()
  {
    String original = mDraftOriginal;
    hideKeyboard();
    leaveEditor();
    cancelTripPreview();
    MotoTripPlans.Plan plan = null;
    for (MotoTripPlans.Plan p : MotoTripPlans.load(mActivity))
      if (p.name.equals(original))
        plan = p;
    if (plan != null)
      selectTrip(plan);
    else
      render();
  }

  private static boolean sameWaypoint(@Nullable MotoTripPlans.Waypoint a, @Nullable MotoTripPlans.Waypoint b)
  {
    if (a == b)
      return true;
    if (a == null || b == null)
      return false;
    return Double.compare(a.lat, b.lat) == 0 && Double.compare(a.lon, b.lon) == 0
        && a.via == b.via && a.type == b.type && a.title.equals(b.title);
  }

  private static boolean sameWaypoints(@NonNull List<MotoTripPlans.Waypoint> a,
                                       @NonNull List<MotoTripPlans.Waypoint> b)
  {
    if (a.size() != b.size())
      return false;
    for (int i = 0; i < a.size(); i++)
      if (!sameWaypoint(a.get(i), b.get(i)))
        return false;
    return true;
  }

  private void saveTripEdit()
  {
    String name = mTripName == null ? "" : mTripName.getText().toString().trim();
    if (name.isEmpty())
      name = mDraft.get(mDraft.size() - 1).title;
    MotoTripPlans.Waypoint start = mDraftStart;
    MotoRoutingController rc = MotoRoutingController.get();
    RouteMarkData[] points = rc.isPlanning() ? MotoFramework.nativeGetRoutePoints() : null;
    if (start == null && points != null)
      start = MotoTripPlans.startFrom(points, startTitle(points));
    MotoTripPlans.SavedRoute route = currentRoute();
    if (route == null && mDraftOriginal != null)
    {
      for (MotoTripPlans.Plan orig : MotoTripPlans.load(mActivity))
      {
        if (orig.name.equals(mDraftOriginal))
        {
          if ((sameWaypoint(mDraftStart, orig.start) || sameWaypoint(start, orig.start))
              && sameWaypoints(mDraft, orig.waypoints))
            route = orig.route;
          break;
        }
      }
    }
    MotoTripPlans.Plan plan = new MotoTripPlans.Plan(name, start, mDraft, route);
    if (mDraftOriginal != null && !mDraftOriginal.equalsIgnoreCase(name))
      MotoTripPlans.delete(mActivity, mDraftOriginal);
    MotoTripPlans.add(mActivity, plan);
    hideKeyboard();
    leaveEditor();
    mSelectedTrip = name;
    mPreview = plan.start != null && plan.route != null ? plan : null;
    render();
  }

  // The router follows the draft: the whole ride is planned again after each change.
  private void pushDraft()
  {
    mPreview = null;
    if (mDraft.isEmpty())
    {
      MotoRoutingController rc = MotoRoutingController.get();
      if (rc.isPlanning())
        rc.cancel();
      render();
      return;
    }
    List<MotoMapObject> stops = new java.util.ArrayList<>();
    List<String> symbols = new java.util.ArrayList<>();
    for (int i = 0; i < mDraft.size() - 1; i++)
    {
      stops.add(toMapObject(mDraft.get(i)));
      symbols.add(MotoStopTypes.symbol(mDraft.get(i).type, mDraft.get(i).via));
    }
    mActivity.startMotoPlan(mDraftStart == null ? null : toMapObject(mDraftStart), stops, symbols,
                            toMapObject(mDraft.get(mDraft.size() - 1)), null);
    render();
  }

  private void openTripPick(int pick)
  {
    mTripPick = pick;
    render();
    setQuery("", false);
  }

  private void closeTripPick()
  {
    if (mTripPick == PICK_NONE)
      return;
    mTripPick = PICK_NONE;
    hideKeyboard();
    stopSearch();
    render();
  }

  private void applyTripPick(@NonNull MotoTripPlans.Waypoint w)
  {
    hideKeyboard();
    switch (mTripPick)
    {
    case PICK_START -> mDraftStart = w;
    case PICK_STOP -> mDraft.add(Math.max(0, mDraft.size() - 1), w);
    default ->
    {
      if (mDraft.isEmpty())
        mDraft.add(w);
      else
        mDraft.set(mDraft.size() - 1, w);
    }
    }
    mTripPick = PICK_NONE;
    stopSearch();
    pushDraft();
  }

  // Bookmarks that match come first, then the map search.
  private void renderTripResults(@NonNull String text)
  {
    if (mResults == null)
      return;
    if (mTripPick == PICK_START)
      mResults.addView(iconRow(id.moto.nav.R.drawable.ic_search_my_position, 0xFF1F6FE0, MotoI18n.t("My location"),
                               MotoI18n.t("Start from where you are"),
                               () -> {
                                 hideKeyboard();
                                 mDraftStart = null;
                                 mTripPick = PICK_NONE;
                                 stopSearch();
                                 pushDraft();
                               }),
                       rowParams());
    if (text.isEmpty())
    {
      setStatus("");
      return;
    }
    Location loc = MotoLocationHelper.get(mActivity).getSavedLocation();
    String needle = text.toLowerCase(Locale.ROOT);
    for (MotoPlaces.Place p : MotoPlaces.load(mActivity))
    {
      if (!p.nickname.toLowerCase(Locale.ROOT).contains(needle)
          && !MotoPlaces.where(p).toLowerCase(Locale.ROOT).contains(needle))
        continue;
      String dist = distanceTo(loc, p.lat, p.lon);
      mResults.addView(iconRow(id.moto.nav.R.drawable.ic_moto_star, 0xFFE8A400, p.nickname,
                               dist.isEmpty() ? MotoI18n.t("Bookmark") : MotoI18n.t("Bookmark · ") + dist,
                               ()
                                   -> applyTripPick(new MotoTripPlans.Waypoint(p.nickname, p.lat, p.lon, false,
                                                                               MotoStopTypes.near(p.lat, p.lon)))),
                       rowParams());
    }
    if (mLastResults == null)
      return;
    setStatus("");
    int n = 0;
    for (int i = 0; i < mLastResults.length && n < MAX_RESULTS; i++)
    {
      MotoSearchResult r = mLastResults[i];
      if (r.type != MotoSearchResult.TYPE_RESULT)
        continue;
      n++;
      final int index = i;
      String type = r.description == null ? "" : r.description.localizedFeatureType;
      String region = r.description == null ? "" : r.description.region;
      String dist = r.description == null || r.description.distance == null || !r.description.distance.isValid()
                      ? ""
                      : r.description.distance.toString(mActivity);
      String title = r.name == null || r.name.isEmpty() ? type : r.name;
      mResults.addView(iconRow(id.moto.nav.R.drawable.ic_moto_pin, c().accent, title, join(region, dist),
                               () -> onResult(r, index)),
                       rowParams());
    }
  }

  @NonNull
  private MotoColors c()
  {
    return mHost.colors();
  }

  @NonNull
  private View iconRow(int icon, int tint, @NonNull String title, @NonNull String sub, @NonNull Runnable action)
  {
    MotoColors c = mHost.colors();
    LinearLayout row = new LinearLayout(mActivity);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setPadding(dp(12), dp(8), dp(12), dp(8));
    row.setBackground(MotoColors.rounded(c.surfaceHigh, dp(12)));
    android.widget.ImageView iv = new android.widget.ImageView(mActivity);
    iv.setImageDrawable(tinted(icon, tint));
    row.addView(iv, new LinearLayout.LayoutParams(dp(20), dp(20)));
    LinearLayout texts = new LinearLayout(mActivity);
    texts.setOrientation(LinearLayout.VERTICAL);
    TextView t = text(BODY_SP, false, c.text);
    t.setText(title);
    t.setMaxLines(2);
    t.setEllipsize(TextUtils.TruncateAt.END);
    texts.addView(t);
    if (!sub.isEmpty())
    {
      TextView st = text(SMALL_SP, false, c.textDim);
      st.setText(sub);
      st.setMaxLines(2);
      st.setEllipsize(TextUtils.TruncateAt.END);
      texts.addView(st);
    }
    LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    tlp.leftMargin = dp(10);
    row.addView(texts, tlp);
    row.setOnClickListener(v -> action.run());
    return row;
  }

  @NonNull
  private View buildTripEditor()
  {
    MotoColors c = mHost.colors();
    LinearLayout col = column();
    boolean picking = mTripPick != PICK_NONE;
    // While picking a stop or a new start only the search shows; a new trip keeps its name and start above it.
    boolean showDraft = !picking || mDraft.isEmpty();
    LinearLayout top = new LinearLayout(mActivity);
    top.setOrientation(LinearLayout.VERTICAL);
    if (showDraft && mTripName != null)
    {
      if (mTripName.getParent() instanceof ViewGroup parent)
        parent.removeView(mTripName);
      mTripName.setTextColor(c.text);
      mTripName.setHintTextColor(c.textDim);
      android.graphics.drawable.GradientDrawable nbg = MotoColors.rounded(c.card, dp(10));
      nbg.setStroke(Math.max(1, dp(1)), (c.textDim & 0x00FFFFFF) | 0x66000000);
      mTripName.setBackground(nbg);
      top.addView(mTripName, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ROW_DP)));
      LinearLayout points = new LinearLayout(mActivity);
      points.setOrientation(LinearLayout.VERTICAL);
      points.setClipChildren(false);
      int last = mDraft.size();
      points.addView(draftRow("S", 0xFF1F6FE0, mDraftStart == null ? MotoI18n.t("My location") : mDraftStart.title,
                              null, null, () -> openTripPick(PICK_START)),
                     draftParams());
      // Via points show as one removable row; rows then no longer match draft indexes, so dragging is off.
      int vias = 0;
      for (MotoTripPlans.Waypoint w : mDraft)
        if (w.via)
          vias++;
      int stop = 0;
      for (int i = 0; i < mDraft.size(); i++)
      {
        final int idx = i;
        boolean end = i == mDraft.size() - 1;
        if (end && vias > 0)
          points.addView(
              draftRow("·", VIA_COLOR, vias + (vias == 1 ? MotoI18n.t(" via point") : MotoI18n.t(" via points")), null,
                       ()
                           -> {
                         mDraft.removeIf(w -> w.via && w != mDraft.get(mDraft.size() - 1));
                         pushDraft();
                       },
                       null),
              draftParams());
        if (mDraft.get(i).via && !end)
          continue;
        if (!end)
          stop++;
        View.OnTouchListener drag = last > 1 && vias == 0 ? dragHandle(points, i + 1, last, (from, to) -> {
          MotoTripPlans.Waypoint w = mDraft.remove(from - 1);
          mDraft.add(to - 1, w);
          pushDraft();
        }) : null;
        points.addView(draftRow(end ? "⚑" : String.valueOf(stop), c.accent,
                                end ? 0 : MotoStopTypes.icon(mDraft.get(i).type), mDraft.get(i).title, drag,
                                ()
                                    -> {
                                  mDraft.remove(idx);
                                  if (mDraft.isEmpty())
                                    mTripPick = PICK_END;
                                  pushDraft();
                                  if (mTripPick == PICK_END)
                                    setQuery("", false);
                                },
                                null),
                       draftParams());
      }
      LinearLayout.LayoutParams plp =
          new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
      plp.topMargin = dp(6);
      top.addView(points, plp);
    }
    if (!picking)
    {
      if (!mDraft.isEmpty() && !MotoFramework.nativeIsRoutePointsLimitReached())
      {
        TextView add = text(BODY_SP, true, c.accent);
        add.setText(MotoI18n.t("+ Add stop"));
        add.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable abg = MotoColors.rounded(c.card, dp(10));
        abg.setStroke(Math.max(1, dp(1)), c.accent);
        add.setBackground(abg);
        add.setOnClickListener(v -> openTripPick(PICK_STOP));
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ROW_DP));
        alp.topMargin = dp(6);
        top.addView(add, alp);
      }
      ScrollView scroll = new ScrollView(mActivity);
      scroll.addView(
          top, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
      col.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

      boolean canSave = !mDraft.isEmpty();
      TextView saveBtn = button(MotoI18n.t("Save trip"), true);
      saveBtn.setEnabled(canSave);
      saveBtn.setAlpha(canSave ? 1f : 0.45f);
      saveBtn.setOnClickListener(v -> {
        if (!mDraft.isEmpty())
          saveTripEdit();
      });
      LinearLayout.LayoutParams sblp =
          new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(BUTTON_DP));
      sblp.topMargin = dp(10);
      col.addView(saveBtn, sblp);
      return col;
    }
    col.addView(top);
    col.addView(tripSearchBox(), searchBoxParams(showDraft));
    mStatus = text(SMALL_SP + 1, false, c.textDim);
    mStatus.setVisibility(View.GONE);
    LinearLayout.LayoutParams slp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    slp.topMargin = dp(6);
    col.addView(mStatus, slp);
    ScrollView scroll = new ScrollView(mActivity);
    mResults = new LinearLayout(mActivity);
    mResults.setOrientation(LinearLayout.VERTICAL);
    scroll.addView(
        mResults, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
    rlp.topMargin = dp(4);
    col.addView(scroll, rlp);
    renderResults();
    return col;
  }

  @NonNull
  private LinearLayout.LayoutParams searchBoxParams(boolean belowDraft)
  {
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ROW_DP));
    lp.topMargin = belowDraft ? dp(6) : 0;
    return lp;
  }

  @NonNull
  private View tripSearchBox()
  {
    MotoColors c = mHost.colors();
    LinearLayout box = new LinearLayout(mActivity);
    box.setOrientation(LinearLayout.HORIZONTAL);
    box.setGravity(Gravity.CENTER_VERTICAL);
    android.graphics.drawable.GradientDrawable bg = MotoColors.rounded(c.card, dp(10));
    bg.setStroke(dp(2), c.accent);
    box.setBackground(bg);
    box.setPadding(dp(10), 0, dp(2), 0);
    android.widget.ImageView icon = new android.widget.ImageView(mActivity);
    icon.setImageDrawable(tinted(id.moto.nav.R.drawable.ic_search, c.text));
    box.addView(icon, new LinearLayout.LayoutParams(dp(20), dp(20)));
    ensureQuery();
    if (mQuery.getParent() instanceof ViewGroup parent)
      parent.removeView(mQuery);
    mQuery.setHint(mTripPick == PICK_START  ? MotoI18n.t("Where to start from")
                   : mTripPick == PICK_STOP ? MotoI18n.t("Add a stop on the way")
                                            : MotoI18n.t("Search a destination"));
    mQuery.setBackground(null);
    mQuery.setPadding(dp(8), 0, dp(8), 0);
    box.addView(mQuery, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
    // A new trip has nothing to fall back to until it has a destination.
    if (!mDraft.isEmpty())
    {
      box.addView(backButton(this::closeTripPick, 0, c.text), 0, new LinearLayout.LayoutParams(dp(40), dp(40)));
    }
    return box;
  }

  @NonNull
  private LinearLayout.LayoutParams draftParams()
  {
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ROW_DP));
    lp.topMargin = dp(6);
    return lp;
  }

  @NonNull
  private View draftRow(@NonNull String badge, int badgeColor, @NonNull String name,
                        @Nullable View.OnTouchListener drag, @Nullable Runnable remove, @Nullable Runnable change)
  {
    return draftRow(badge, badgeColor, 0, name, drag, remove, change);
  }

  // icon: a stop type's icon shown instead of the badge, 0 for the badge.
  @NonNull
  private View draftRow(@NonNull String badge, int badgeColor, @DrawableRes int icon, @NonNull String name,
                        @Nullable View.OnTouchListener drag, @Nullable Runnable remove, @Nullable Runnable change)
  {
    MotoColors c = mHost.colors();
    LinearLayout row = new LinearLayout(mActivity);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setPadding(dp(10), 0, dp(4), 0);
    row.setBackground(MotoColors.rounded(c.surfaceHigh, dp(10)));
    if (icon != 0)
    {
      ImageView i = new ImageView(mActivity);
      i.setImageResource(icon);
      row.addView(i, new LinearLayout.LayoutParams(dp(22), dp(22)));
    }
    else
    {
      TextView b = text(SMALL_SP - 1, true, 0xFFFFFFFF);
      b.setText(badge);
      b.setGravity(Gravity.CENTER);
      b.setBackground(MotoColors.rounded(badgeColor, dp(11)));
      row.addView(b, new LinearLayout.LayoutParams(dp(22), dp(22)));
    }
    TextView n = text(BODY_SP, false, c.text);
    n.setText(name);
    n.setSingleLine(true);
    n.setEllipsize(TextUtils.TruncateAt.END);
    LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    nlp.leftMargin = dp(10);
    row.addView(n, nlp);
    if (change != null)
    {
      TextView ch = text(SMALL_SP, false, c.textDim);
      ch.setText(MotoI18n.t("Change"));
      ch.setGravity(Gravity.CENTER);
      ch.setPadding(dp(10), 0, dp(10), 0);
      row.addView(
          ch, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
      row.setOnClickListener(v -> change.run());
    }
    if (drag != null)
    {
      TextView handle = text(BODY_SP + 4, false, c.textDim);
      handle.setText("≡");
      handle.setGravity(Gravity.CENTER);
      handle.setOnTouchListener(drag);
      row.addView(handle, new LinearLayout.LayoutParams(dp(36), ViewGroup.LayoutParams.MATCH_PARENT));
    }
    if (remove != null)
    {
      android.widget.ImageView x = new android.widget.ImageView(mActivity);
      x.setImageDrawable(tinted(id.moto.nav.R.drawable.ic_close, c.accent));
      x.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);
      x.setPadding(dp(7), dp(7), dp(7), dp(7));
      x.setBackground(MotoColors.rounded(c.card, dp(8)));
      x.setOnClickListener(v -> remove.run());
      row.addView(x, new LinearLayout.LayoutParams(dp(32), dp(32)));
    }
    return row;
  }

  private boolean isTrips()
  {
    return mMode == Mode.SAVED && mSavedTrips;
  }

  private boolean isBookmarks()
  {
    return mMode == Mode.SAVED && !mSavedTrips;
  }

  // Saved and Trips live in the floating side panel, so the dock and map stay put.
  boolean isScreen()
  {
    return false;
  }

  // The full-screen header is unused now; the controls sit at the top of the panel (savedHeader).
  private void renderHeader()
  {
    mHeader.removeAllViews();
    mHeader.setVisibility(View.GONE);
  }

  @NonNull
  private View savedHeader()
  {
    MotoColors c = mHost.colors();
    boolean editing = mSavedTrips && mTripEdit != EDIT_NONE;
    LinearLayout head = new LinearLayout(mActivity);
    head.setOrientation(LinearLayout.HORIZONTAL);
    head.setGravity(Gravity.CENTER_VERTICAL);
    head.setPadding(dp(10), dp(10), dp(10), 0);
    if (editing || mImport != null)
    {
      TextView cancel = text(14, true, c.text);
      cancel.setText(MotoI18n.t("Cancel"));
      cancel.setGravity(Gravity.CENTER);
      cancel.setPadding(dp(14), 0, dp(14), 0);
      cancel.setBackground(MotoColors.rounded(c.pill, dp(21)));
      cancel.setOnClickListener(v -> {
        if (editing)
          cancelTripEdit();
        else
          cancelImport();
      });
      head.addView(cancel, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(42)));
      TextView t = text(BODY_SP, true, c.text);
      t.setText(mTripEdit == EDIT_TRIP  ? MotoI18n.t("Edit trip")
                : mTripEdit == EDIT_NEW ? MotoI18n.t("New trip")
                                        : MotoI18n.t("Import trip"));
      t.setSingleLine(true);
      t.setEllipsize(TextUtils.TruncateAt.END);
      t.setGravity(Gravity.CENTER);
      head.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
      return head;
    }
    head.addView(backButton(this::backFromSaved, c.pill, c.text), new LinearLayout.LayoutParams(dp(42), dp(42)));
    LinearLayout tabs = new LinearLayout(mActivity);
    tabs.setOrientation(LinearLayout.HORIZONTAL);
    tabs.setBackground(MotoColors.rounded(c.surfaceHigh, dp(21)));
    tabs.setPadding(dp(3), dp(3), dp(3), dp(3));
    for (int i = 0; i < 2; ++i)
    {
      boolean trips = i == 1;
      boolean active = trips == mSavedTrips;
      LinearLayout tab = new LinearLayout(mActivity);
      tab.setOrientation(LinearLayout.HORIZONTAL);
      tab.setGravity(Gravity.CENTER);
      tab.setClickable(true);
      if (active)
        tab.setBackground(MotoColors.rounded(c.accent, dp(18)));
      ImageView icon = new ImageView(mActivity);
      icon.setImageDrawable(
          tinted(trips ? id.moto.nav.R.drawable.ic_moto_route : id.moto.nav.R.drawable.ic_moto_star,
                 active ? c.onAccent : c.text));
      tab.addView(icon, new LinearLayout.LayoutParams(dp(15), dp(15)));
      TextView label = text(14, true, active ? c.onAccent : c.text);
      label.setText(MotoI18n.t(trips ? "Trips" : "Saved"));
      label.setSingleLine(true);
      LinearLayout.LayoutParams llp =
          new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
      llp.leftMargin = dp(6);
      tab.addView(label, llp);
      tab.setOnClickListener(v -> {
        if (trips != mSavedTrips)
          openSaved(trips);
      });
      tabs.addView(tab, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
    }
    LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, dp(42), 1f);
    tlp.leftMargin = dp(8);
    head.addView(tabs, tlp);
    return head;
  }

  @NonNull
  private View buildBookmarks()
  {
    MotoColors c = mHost.colors();
    LinearLayout col = column();
    List<MotoPlaces.Place> places = MotoPlaces.load(mActivity);
    ScrollView scroll = new ScrollView(mActivity);
    LinearLayout list = new LinearLayout(mActivity);
    list.setOrientation(LinearLayout.VERTICAL);
    Location loc = MotoLocationHelper.get(mActivity).getSavedLocation();
    for (MotoPlaces.Place p : places)
      list.addView(bookmarkRow(p, distanceTo(loc, p.lat, p.lon), p.nickname.equals(mSelectedPlace)), rowParams());
    if (places.isEmpty())
    {
      list.addView(emptyState(id.moto.nav.R.drawable.ic_moto_star_outline, MotoI18n.t("No bookmarks yet"), null),
                   new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(220)));
    }
    scroll.addView(
        list, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    col.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
    // Pinned under the rows, so it stays put while they scroll.
    View rule = new View(mActivity);
    rule.setBackgroundColor(c.textDim & 0x33FFFFFF);
    LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
    rlp.topMargin = dp(6);
    col.addView(rule, rlp);
    TextView hint = text(SMALL_SP, false, c.textDim);
    hint.setText(MotoI18n.t("Tap a spot on the map to save it"));
    hint.setGravity(Gravity.CENTER);
    hint.setPadding(0, dp(8), 0, dp(2));
    col.addView(hint);
    return col;
  }

  @NonNull
  private View bookmarkRow(@NonNull MotoPlaces.Place p, @NonNull String dist, boolean selected)
  {
    MotoColors c = mHost.colors();
    LinearLayout box = new LinearLayout(mActivity);
    box.setOrientation(LinearLayout.VERTICAL);
    box.setPadding(dp(14), dp(9), dp(8), dp(9));
    box.setBackground(rowBackground(selected));
    LinearLayout row = new LinearLayout(mActivity);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    LinearLayout texts = new LinearLayout(mActivity);
    texts.setOrientation(LinearLayout.VERTICAL);
    TextView t = text(BODY_SP, true, c.text);
    t.setText(p.nickname);
    t.setSingleLine(true);
    t.setEllipsize(TextUtils.TruncateAt.END);
    texts.addView(t);
    String where = MotoPlaces.where(p);
    // Distance joins the address in grey: red is kept for actions.
    if (!dist.isEmpty())
      where = where.isEmpty() ? dist : where + " · " + dist;
    if (!where.isEmpty())
    {
      TextView s = text(SMALL_SP, false, c.textDim);
      s.setText(where);
      s.setMaxLines(2);
      s.setEllipsize(TextUtils.TruncateAt.END);
      LinearLayout.LayoutParams slp =
          new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
      slp.topMargin = dp(2);
      texts.addView(s, slp);
    }
    row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    Runnable navigate = () ->
    {
      closeExplicit();
      mHost.navigateToSaved(p);
    };
    if (!selected)
      row.addView(goButton(MotoI18n.t("Navigate"), navigate), goParams());
    box.addView(row);
    // Delete only on the row the rider picked, and still confirmed.
    if (selected)
      addRowActions(box, textButton(MotoI18n.t("Delete"), false, () -> confirmDeletePlace(p)),
                    textButton(MotoI18n.t("Navigate"), true, navigate));
    box.setOnClickListener(v -> {
      if (selected)
      {
        mSelectedPlace = null;
        render();
      }
      else
        selectPlace(p);
    });
    return box;
  }

  private void selectPlace(@NonNull MotoPlaces.Place p)
  {
    mSelectedPlace = p.nickname;
    mSaveCandidate = null;
    MotoFramework.nativeZoomToPoint(p.lat, p.lon, 16, true);
    render();
  }

  private void confirmDeletePlace(@NonNull MotoPlaces.Place p)
  {
    new android.app.AlertDialog.Builder(mActivity)
        .setMessage(MotoI18n.t("Delete bookmark \"") + p.nickname + "\"?")
        .setPositiveButton(MotoI18n.t("Delete"),
                           (d, w) -> {
                             MotoPlaces.remove(mActivity, p);
                             if (p.nickname.equals(mSelectedPlace))
                               mSelectedPlace = null;
                             render();
                           })
        .setNegativeButton(MotoI18n.t("Cancel"), null)
        .show();
  }

  // On the bookmarks screen a map tap picks one of its pins or offers to save the tapped spot.
  private void onBookmarksMapTap(@Nullable MotoMapObject place)
  {
    mSaveCandidate = null;
    if (place instanceof MotoBookmark b && b.getCategoryId() == mPinCategory)
    {
      MotoPlaces.Place nearest = null;
      float best = Float.MAX_VALUE;
      float[] out = new float[1];
      for (MotoPlaces.Place p : MotoPlaces.load(mActivity))
      {
        Location.distanceBetween(b.getLat(), b.getLon(), p.lat, p.lon, out);
        if (out[0] < best)
        {
          best = out[0];
          nearest = p;
        }
      }
      if (nearest != null)
        mSelectedPlace = nearest.nickname;
      render();
      return;
    }
    mSaveCandidate = place;
    if (mSelectedPlace != null)
    {
      // A tap on the map unselects the row.
      mSelectedPlace = null;
      render();
    }
    renderPopup();
  }

  private void renderPopup()
  {
    mPopup.removeAllViews();
    if (isTrips())
    {
      renderTripChip();
      renderTripCandidate();
      mPopup.setVisibility(mPopup.getChildCount() > 0 ? View.VISIBLE : View.GONE);
      return;
    }
    MotoMapObject p = mSaveCandidate;
    if (p == null || !isBookmarks())
    {
      mPopup.setVisibility(View.GONE);
      return;
    }
    MotoColors c = mHost.colors();
    // A POI's own name, else the street: a type like MotoI18n.t("Building") is no name to say later.
    // An unnamed feature is titled by its type and has no subtitle.
    String name = p.getTitle();
    String sub = p.getSubtitle();
    if (name == null || name.isEmpty() || sub == null || sub.isEmpty())
      name = MotoPlaces.spotName(p.getLat(), p.getLon());
    LinearLayout card = new LinearLayout(mActivity);
    card.setOrientation(LinearLayout.VERTICAL);
    card.setPadding(dp(14), dp(12), dp(14), dp(12));
    card.setBackground(MotoColors.hudSolidSurface(mActivity, c, 16));
    card.setElevation(dp(8));
    card.setClickable(true);
    TextView t = text(BODY_SP, true, c.text);
    t.setText(name.isEmpty() ? MotoI18n.t("Selected spot") : name);
    t.setSingleLine(true);
    t.setEllipsize(TextUtils.TruncateAt.END);
    card.addView(t);
    Location loc = MotoLocationHelper.get(mActivity).getSavedLocation();
    String dist = distanceTo(loc, p.getLat(), p.getLon());
    if (!dist.isEmpty())
    {
      TextView d = text(SMALL_SP, false, c.textDim);
      d.setText(dist + MotoI18n.t(" from you"));
      LinearLayout.LayoutParams dlp =
          new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
      dlp.topMargin = dp(3);
      card.addView(d, dlp);
    }
    EditText input = new EditText(mActivity);
    input.setSingleLine(true);
    input.setText(name);
    input.setHint(MotoI18n.t("Name you will say, e.g. office"));
    input.setSelectAllOnFocus(true);
    input.setTextColor(c.text);
    input.setHintTextColor(c.textDim);
    input.setTextSize(TypedValue.COMPLEX_UNIT_SP, MotoUiScale.sp(mActivity, BODY_SP - 1));
    input.setImeOptions(EditorInfo.IME_ACTION_DONE);
    input.setPadding(dp(10), dp(8), dp(10), dp(8));
    input.setBackground(MotoColors.rounded(c.surfaceHigh, dp(10)));
    LinearLayout.LayoutParams ilp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    ilp.topMargin = dp(8);
    card.addView(input, ilp);
    LinearLayout buttons = new LinearLayout(mActivity);
    buttons.setOrientation(LinearLayout.HORIZONTAL);
    TextView cancel = pill(MotoI18n.t("Cancel"), false);
    cancel.setOnClickListener(v -> {
      mSaveCandidate = null;
      mActivity.closePlacePage();
      renderPopup();
    });
    buttons.addView(cancel, new LinearLayout.LayoutParams(0, dp(40), 1f));
    TextView save = pill(MotoI18n.t("★ Save bookmark"), true);
    final String title = name;
    Runnable doSave = () ->
    {
      String nick = input.getText().toString().trim();
      if (nick.isEmpty())
        return;
      InputMethodManager imm = (InputMethodManager) mActivity.getSystemService(Context.INPUT_METHOD_SERVICE);
      if (imm != null)
        imm.hideSoftInputFromWindow(input.getWindowToken(), 0);
      MotoPlaces.add(mActivity, new MotoPlaces.Place(nick, title, p.getLat(), p.getLon()));
      mSelectedPlace = nick;
      mSaveCandidate = null;
      mActivity.closePlacePage();
      render();
    };
    save.setOnClickListener(v -> doSave.run());
    input.setOnEditorActionListener((v, action, e) -> {
      doSave.run();
      return true;
    });
    LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, dp(40), 1.45f);
    slp.leftMargin = dp(8);
    buttons.addView(save, slp);
    LinearLayout.LayoutParams blp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    blp.topMargin = dp(10);
    card.addView(buttons, blp);
    FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(dp(280), ViewGroup.LayoutParams.WRAP_CONTENT,
                                                                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
    clp.topMargin = dp(14);
    mPopup.addView(card, clp);
    mPopup.setVisibility(View.VISIBLE);
  }

  // Length, ride time and stops of the previewed trip in the map's corner, or that its route is still building.
  private void renderTripChip()
  {
    MotoTripPlans.Plan plan = selectedTrip();
    MotoRoutingController rc = MotoRoutingController.get();
    boolean editing = mTripEdit != EDIT_NONE;
    MotoColors c = mHost.colors();
    if (editing && mDraft.isEmpty())
    {
      TextView hint = text(BODY_SP - 1, false, c.textDim);
      hint.setText(MotoI18n.t("Search a destination or tap the map"));
      hint.setPadding(dp(14), dp(8), dp(14), dp(8));
      hint.setBackground(MotoColors.hudSurface(mActivity, c, 14));
      hint.setElevation(dp(4));
      FrameLayout.LayoutParams hlp =
          new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                                       Gravity.TOP | Gravity.CENTER_HORIZONTAL);
      hlp.topMargin = dp(12);
      mPopup.addView(hint, hlp);
      return;
    }
    if ((!editing && plan == null) || !rc.isPlanning())
      return;
    LinearLayout chip = new LinearLayout(mActivity);
    chip.setOrientation(LinearLayout.HORIZONTAL);
    chip.setGravity(Gravity.CENTER_VERTICAL);
    chip.setPadding(dp(12), dp(8), dp(14), dp(8));
    chip.setBackground(MotoColors.hudSurface(mActivity, c, 14));
    chip.setElevation(dp(4));
    MotoRoutingInfo info = rc.isBuilt() ? rc.getCachedRoutingInfo() : null;
    MotoTripPlans.SavedRoute saved = previewRoute();
    TextView big = text(BODY_SP, true, c.text);
    TextView rest = text(BODY_SP, false, c.text);
    int stops = editing ? 0 : plan.stopCount();
    String stopText = stops == 0 ? "" : " · " + stops + (stops == 1 ? MotoI18n.t(" stop") : MotoI18n.t(" stops"));
    if (saved != null || info != null)
    {
      big.setText(saved != null ? formatDistance(saved.meters) : info.distToTarget.toString(mActivity));
      rest.setText(" · " + formatDuration(saved != null ? saved.seconds : info.totalTimeInSeconds) + MotoI18n.t(" ride")
                   + stopText);
    }
    else if (rc.isBuilding() || rc.getBuildState() == MotoRoutingController.BuildState.NONE)
    {
      android.widget.ProgressBar spin = new android.widget.ProgressBar(mActivity);
      spin.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(c.accent));
      LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(dp(18), dp(18));
      plp.rightMargin = dp(8);
      chip.addView(spin, plp);
      rest.setText(MotoI18n.t("Finding route…"));
    }
    else
      rest.setText(MotoI18n.t("No route"));
    chip.addView(big);
    chip.addView(rest);
    // The editor keeps the top of the map for the tapped spot's popup.
    FrameLayout.LayoutParams lp =
        new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                                     (editing ? Gravity.BOTTOM : Gravity.TOP) | Gravity.START);
    lp.setMargins(dp(10), dp(10), dp(10), dp(10));
    mPopup.addView(chip, lp);
  }

  // A spot tapped on the map while editing a trip: add it as a stop or make it the destination.
  private void renderTripCandidate()
  {
    MotoMapObject p = mTripCandidate;
    if (p == null || mTripEdit == EDIT_NONE)
      return;
    MotoColors c = mHost.colors();
    String name = spotTitle(p);
    LinearLayout card = new LinearLayout(mActivity);
    card.setOrientation(LinearLayout.VERTICAL);
    card.setPadding(dp(14), dp(12), dp(14), dp(12));
    card.setBackground(MotoColors.hudSolidSurface(mActivity, c, 16));
    card.setElevation(dp(8));
    card.setClickable(true);
    TextView t = text(BODY_SP, true, c.text);
    t.setText(name);
    t.setSingleLine(true);
    t.setEllipsize(TextUtils.TruncateAt.END);
    card.addView(t);
    LinearLayout buttons = new LinearLayout(mActivity);
    buttons.setOrientation(LinearLayout.HORIZONTAL);
    MotoTripPlans.Waypoint w =
        new MotoTripPlans.Waypoint(name, p.getLat(), p.getLon(), false, MotoStopTypes.near(p.getLat(), p.getLon()));
    if (!mDraft.isEmpty() && !MotoFramework.nativeIsRoutePointsLimitReached())
    {
      TextView stop = pill(MotoI18n.t("Add as stop"), true);
      stop.setTextSize(TypedValue.COMPLEX_UNIT_SP, MotoUiScale.sp(mActivity, 14));
      stop.setOnClickListener(v -> {
        mDraft.add(mDraft.size() - 1, w);
        dropTripCandidate();
        pushDraft();
      });
      LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(38));
      slp.rightMargin = dp(8);
      buttons.addView(stop, slp);
    }
    TextView end = pill(MotoI18n.t("Set as end"), mDraft.isEmpty());
    end.setTextSize(TypedValue.COMPLEX_UNIT_SP, MotoUiScale.sp(mActivity, 14));
    end.setOnClickListener(v -> {
      if (mDraft.isEmpty())
        mDraft.add(w);
      else
        mDraft.set(mDraft.size() - 1, w);
      dropTripCandidate();
      closeTripPick();
      pushDraft();
    });
    buttons.addView(end, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(38)));
    LinearLayout.LayoutParams blp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    blp.topMargin = dp(10);
    card.addView(buttons, blp);
    FrameLayout.LayoutParams lp =
        new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                                     Gravity.TOP | Gravity.CENTER_HORIZONTAL);
    lp.topMargin = dp(12);
    mPopup.addView(card, lp);
  }

  private void dropTripCandidate()
  {
    mTripCandidate = null;
    mActivity.closePlacePage();
  }

  // A POI's own name, else the street: a type like MotoI18n.t("Building") is no name to say later.
  @NonNull
  private static String spotTitle(@NonNull MotoMapObject p)
  {
    String name = p.getTitle();
    String sub = p.getSubtitle();
    if (name == null || name.isEmpty() || sub == null || sub.isEmpty())
      name = MotoPlaces.spotName(p.getLat(), p.getLon());
    return name.isEmpty() ? MotoI18n.t("Selected spot") : name;
  }

  // Bookmarks live in MotoPlaces; while their screen is open they are mirrored as pins in a hidden core category.
  private void updatePins()
  {
    boolean show = isBookmarks();
    if (!show && !mPinsShown)
      return;
    MotoBookmarkManager bm = MotoBookmarkManager.INSTANCE;
    if (bm.isAsyncBookmarksLoadingInProgress())
      return;
    if (mPinCategory < 0)
    {
      for (MotoBookmarkCategory cat : bm.getCategories())
        if (PIN_CATEGORY.equals(cat.getName()))
          mPinCategory = cat.getId();
      if (mPinCategory < 0)
      {
        if (!show)
        {
          mPinsShown = false;
          return;
        }
        mPinCategory = bm.createCategory(PIN_CATEGORY);
      }
    }
    List<MotoPlaces.Place> places = show ? MotoPlaces.load(mActivity) : java.util.Collections.emptyList();
    String[] names = new String[places.size()];
    double[] lats = new double[places.size()];
    double[] lons = new double[places.size()];
    int selected = -1;
    for (int i = 0; i < places.size(); i++)
    {
      MotoPlaces.Place p = places.get(i);
      names[i] = p.nickname;
      lats[i] = p.lat;
      lons[i] = p.lon;
      if (p.nickname.equals(mSelectedPlace))
        selected = i;
    }
    bm.replaceCategoryPins(mPinCategory, names, lats, lons, selected);
    mPinsShown = show;
  }

  @NonNull
  private TextView pill(@NonNull String label, boolean primary)
  {
    MotoColors c = mHost.colors();
    TextView b = text(14, true, primary ? c.onAccent : c.text);
    b.setText(label);
    b.setSingleLine(false);
    b.setMaxLines(1);
    b.setHorizontallyScrolling(false);
    b.setEllipsize(TextUtils.TruncateAt.END);
    int minSp = Math.max(8, Math.round(MotoUiScale.sp(mActivity, 10f)));
    int maxSp = Math.max(minSp + 1, Math.round(MotoUiScale.sp(mActivity, 14f)));
    androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
        b, minSp, maxSp, 1, TypedValue.COMPLEX_UNIT_SP);
    b.setGravity(Gravity.CENTER);
    b.setPadding(dp(12), 0, dp(12), 0);
    b.setBackground(MotoColors.rounded(primary ? c.accent : c.surfaceHigh, dp(12)));
    return b;
  }

  @NonNull
  private View infoTile(@NonNull String value, @NonNull String label, int valueColor)
  {
    MotoColors c = mHost.colors();
    LinearLayout tile = new LinearLayout(mActivity);
    tile.setOrientation(LinearLayout.VERTICAL);
    tile.setPadding(dp(10), dp(8), dp(10), dp(8));
    tile.setBackground(MotoColors.rounded(c.surfaceHigh, dp(12)));
    TextView v = text(BODY_SP, true, valueColor);
    v.setText(value);
    v.setSingleLine(true);
    v.setEllipsize(TextUtils.TruncateAt.END);
    tile.addView(v);
    TextView l = text(SMALL_SP - 1, false, c.textDim);
    l.setText(label);
    tile.addView(l);
    return tile;
  }

  // Opens the trip planner with this place as the destination.
  private void planTripTo(@NonNull MotoMapObject p, @NonNull String title)
  {
    mFromSearch = false;
    mPickStop = false;
    stopSearch();
    MotoTripPlans.Waypoint w =
        new MotoTripPlans.Waypoint(title, p.getLat(), p.getLon(), false, MotoStopTypes.near(p.getLat(), p.getLon()));
    mLocalPlace = false;
    mPlace = null;
    mActivity.closePlacePage();
    openSaved(true);
    mFromMenu = false;
    openEditor(EDIT_NEW, "", null, java.util.Collections.singletonList(w));
  }

  @NonNull
  private View buildPlace()
  {
    MotoColors c = mHost.colors();
    MotoMapObject p = mPlace;
    LinearLayout col = column();
    if (p == null)
      return col;
    String title = p.getTitle();
    String type = p.getSubtitle();
    if (title == null || title.isEmpty())
      title = type == null || type.isEmpty() ? MotoI18n.t("Selected place") : type;
    col.addView(header(title, type != null && !type.equals(title) ? type : null, this::closePlace));

    ScrollView scroll = new ScrollView(mActivity);
    LinearLayout body = new LinearLayout(mActivity);
    body.setOrientation(LinearLayout.VERTICAL);
    Location loc = MotoLocationHelper.get(mActivity).getSavedLocation();
    String dist = distanceTo(loc, p.getLat(), p.getLon());
    String coords = String.format(Locale.US, "%.5f, %.5f", p.getLat(), p.getLon());
    LinearLayout tiles = new LinearLayout(mActivity);
    tiles.setOrientation(LinearLayout.HORIZONTAL);
    String bearing;
    if (loc != null)
    {
      Location target = new Location("");
      target.setLatitude(p.getLat());
      target.setLongitude(p.getLon());
      int deg = (((int) Math.round(loc.bearingTo(target))) % 360 + 360) % 360;
      String[] rose = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
      bearing = rose[((deg + 22) / 45) % 8] + " · " + deg + "°";
    }
    else
      bearing = "—";
    tiles.addView(infoTile(dist.isEmpty() ? "—" : dist, MotoI18n.t("Distance"), c.accent),
                  new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    LinearLayout.LayoutParams brlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    brlp.leftMargin = dp(6);
    tiles.addView(infoTile(bearing, MotoI18n.t("Bearing"), c.text), brlp);
    body.addView(tiles);
    String address = p.getAddress();
    if (address != null && !address.isEmpty())
    {
      TextView a = text(BODY_SP - 1, false, c.text);
      a.setText(address);
      LinearLayout.LayoutParams lp =
          new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
      lp.topMargin = dp(10);
      body.addView(a, lp);
    }
    LinearLayout coordCard = new LinearLayout(mActivity);
    coordCard.setOrientation(LinearLayout.VERTICAL);
    coordCard.setPadding(dp(12), dp(8), dp(12), dp(8));
    coordCard.setBackground(MotoColors.rounded(c.surfaceHigh, dp(12)));
    TextView cl = text(SMALL_SP - 1, false, c.textDim);
    cl.setText(MotoI18n.t("Coordinates"));
    coordCard.addView(cl);
    TextView cc = text(SMALL_SP, false, c.text);
    cc.setText(coords);
    coordCard.addView(cc);
    LinearLayout.LayoutParams cclp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    cclp.topMargin = dp(8);
    body.addView(coordCard, cclp);
    scroll.addView(
        body, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
    slp.topMargin = dp(12);
    col.addView(scroll, slp);

    MotoRoutingController rc = MotoRoutingController.get();
    boolean navigating = rc.isNavigating();
    boolean planning = rc.isPlanning() || navigating;
    final String placeTitle = title;
    Runnable doGo = () -> {
      mFromSearch = false;
      mExplicit = Mode.NONE;
      mPickStop = false;
      mLocalPlace = false;
      mPlace = null;
      stopSearch();
      if (planning)
      {
        addStopAndRide(p, navigating);
        closePlace();
      }
      else
        mActivity.startLocationToPoint(p);
    };
    if (!planning && !navigating)
    {
      // 3-action Place state: stack [☆ Save | + Plan] (2 cols, dp(44)) above full-width Start (dp(48)).
      LinearLayout stack = new LinearLayout(mActivity);
      stack.setOrientation(LinearLayout.VERTICAL);
      LinearLayout topRow = new LinearLayout(mActivity);
      topRow.setOrientation(LinearLayout.HORIZONTAL);
      TextView save = button(MotoI18n.t("☆ Save"), false);
      save.setOnClickListener(v -> mHost.savePlace(placeTitle, p.getLat(), p.getLon()));
      topRow.addView(save, new LinearLayout.LayoutParams(0, dp(44), 1f));
      TextView plan = button("+ " + MotoI18n.t("Plan"), false);
      plan.setOnClickListener(v -> planTripTo(p, placeTitle));
      LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(0, dp(44), 1f);
      plp.leftMargin = dp(8);
      topRow.addView(plan, plp);
      stack.addView(topRow,
                    new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
      TextView go = button(MotoI18n.t("Start"), true);
      go.setOnClickListener(v -> doGo.run());
      LinearLayout.LayoutParams glp =
          new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
      glp.topMargin = dp(8);
      stack.addView(go, glp);
      LinearLayout.LayoutParams blp =
          new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
      blp.topMargin = dp(10);
      col.addView(stack, blp);
    }
    else
    {
      LinearLayout buttons = new LinearLayout(mActivity);
      buttons.setOrientation(LinearLayout.HORIZONTAL);
      if (!navigating)
      {
        TextView save = button(MotoI18n.t("☆ Save"), false);
        save.setOnClickListener(v -> mHost.savePlace(placeTitle, p.getLat(), p.getLon()));
        buttons.addView(save, new LinearLayout.LayoutParams(0, dp(BUTTON_DP), 1f));
      }
      TextView go = button(MotoI18n.t("Add stop"), true);
      go.setOnClickListener(v -> doGo.run());
      LinearLayout.LayoutParams glp =
          new LinearLayout.LayoutParams(0, dp(BUTTON_DP), navigating ? 1f : 1.45f);
      if (!navigating)
        glp.leftMargin = dp(8);
      buttons.addView(go, glp);
      LinearLayout.LayoutParams blp =
          new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
      blp.topMargin = dp(10);
      col.addView(buttons, blp);
    }
    return col;
  }

  @NonNull
  private View buildRoute()
  {
    MotoColors c = mHost.colors();
    MotoRoutingController rc = MotoRoutingController.get();
    LinearLayout col = column();

    String big;
    String small;
    MotoRoutingInfo info = rc.isBuilt() ? rc.getCachedRoutingInfo() : null;
    MotoTripPlans.SavedRoute saved = previewRoute();
    boolean ready = info != null || saved != null;
    if (saved != null)
    {
      big = formatDuration(saved.seconds) + "  ·  " + formatDistance(saved.meters);
      small = MotoI18n.t("Arrive ")
            + new SimpleDateFormat("HH:mm", Locale.getDefault())
                  .format(new Date(System.currentTimeMillis() + saved.seconds * 1000L));
    }
    else if (info != null)
    {
      big = formatDuration(info.totalTimeInSeconds) + "  ·  " + info.distToTarget.toString(mActivity);
      small = MotoI18n.t("Arrive ")
            + new SimpleDateFormat("HH:mm", Locale.getDefault())
                  .format(new Date(System.currentTimeMillis() + info.totalTimeInSeconds * 1000L));
      List<RouteOption> opts = rc.getRouteOptions();
      int ai = rc.getActiveRouteIndex();
      if (opts != null && ai >= 0 && ai < opts.size() && opts.get(ai).hasToll)
        small += " · " + MotoI18n.t("Toll road");
    }
    else if (rc.isBuilding())
    {
      big = MotoI18n.t("Finding route…");
      small = null;
    }
    else
    {
      big = MotoI18n.t("No route");
      small = MotoI18n.t("Try another destination");
    }
    col.addView(header(big, small, () -> {
      mPreview = null;
      rc.cancel();
    }));

    // T6.1: Compact motorcycle profile bar [Fast | Touring | ADV] (all No-Toll, >= 44dp touch targets).
    col.addView(buildProfileBar(c, rc));

    LinearLayout card = new LinearLayout(mActivity);
    card.setOrientation(LinearLayout.VERTICAL);
    card.setPadding(dp(14), dp(2), dp(4), dp(2));
    card.setBackground(MotoColors.rounded(c.surfaceHigh, dp(16)));
    RouteMarkData[] points = MotoFramework.nativeGetRoutePoints();
    if (points != null)
    {
      int count = points.length;
      // Rows must sit at their route position: dragging maps a card child index straight to a route point index.
      RouteMarkData[] ordered = points.clone();
      java.util.Arrays.sort(ordered, java.util.Comparator.comparingInt(m -> routeIndex(m, count)));
      // Via points of an imported trip show as one row; rows then no longer match route indexes, so no dragging.
      List<Integer> vias = new java.util.ArrayList<>();
      for (RouteMarkData m : ordered)
        if (m.mPointType == RouteMarkType.Intermediate && MotoGpxImport.VIA_TITLE.equals(m.mTitle))
          vias.add(m.mIntermediateIndex);
      for (RouteMarkData m : ordered)
      {
        int index = routeIndex(m, count);
        if (m.mPointType == RouteMarkType.Finish && !vias.isEmpty())
          card.addView(
              stopRow(MotoI18n.t("Via"),
                      vias.size() + (vias.size() == 1 ? MotoI18n.t(" via point") : MotoI18n.t(" via points")),
                      ()
                          -> {
                        // Highest first, as removing a point renumbers the ones after it.
                        for (int k = vias.size() - 1; k >= 0; k--)
                          MotoFramework.nativeRemoveRoutePoint(RouteMarkType.Intermediate, vias.get(k));
                        MotoRoutingController.get().checkAndBuildRoute();
                        render();
                      },
                      null),
              new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (m.mPointType == RouteMarkType.Intermediate && vias.contains(m.mIntermediateIndex))
          continue;
        String label = m.mPointType == RouteMarkType.Start  ? MotoI18n.t("From")
                     : m.mPointType == RouteMarkType.Finish ? MotoI18n.t("To")
                                                            : MotoI18n.t("Stop");
        String name = m.mIsMyPosition                        ? MotoI18n.t("My position")
                    : m.mTitle == null || m.mTitle.isEmpty() ? MotoI18n.t("Point")
                                                             : m.mTitle;
        Runnable remove = null;
        if (m.mPointType == RouteMarkType.Intermediate)
        {
          final int idx = m.mIntermediateIndex;
          remove = () ->
          {
            MotoFramework.nativeRemoveRoutePoint(RouteMarkType.Intermediate, idx);
            MotoRoutingController.get().checkAndBuildRoute();
            render();
          };
        }
        // Only stops and the destination can be reordered; the ride always begins at the start point.
        // Handles only with two or more stops: with one there is nothing to order.
        boolean movable = m.mPointType != RouteMarkType.Start && count > 3 && vias.isEmpty();
        Runnable change = m.mPointType == RouteMarkType.Start ? this::pickStart : null;
        card.addView(
            stopRow(label, name, movable ? dragHandle(card, index, count - 1) : null, remove, change),
            new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
      }
    }
    if (rc.getStartPoint() != null && rc.getEndPoint() != null && !MotoFramework.nativeIsRoutePointsLimitReached())
      card.addView(
          stopRow("+", MotoI18n.t("Add stop"), null, () -> {
            mPickStop = true;
            mExplicit = Mode.SEARCH;
            sync();
            setQuery("", false);
          }), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    LinearLayout routeBody = new LinearLayout(mActivity);
    routeBody.setOrientation(LinearLayout.VERTICAL);
    List<RouteOption> options = rc.getRouteOptions();
    if (!options.isEmpty() && saved == null)
    {
      View alts = buildAlternateCards(c, rc, options);
      LinearLayout.LayoutParams alp =
          new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
      alp.bottomMargin = dp(8);
      routeBody.addView(alts, alp);
    }
    routeBody.addView(
        card, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    ScrollView scroll = new ScrollView(mActivity);
    scroll.setVerticalScrollBarEnabled(false);
    scroll.addView(
        routeBody, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
    lp.topMargin = dp(8);
    col.addView(scroll, lp);

    LinearLayout buttons = new LinearLayout(mActivity);
    buttons.setOrientation(LinearLayout.HORIZONTAL);
    TextView save = button(MotoI18n.t("☆ Save"), false);
    // A trip is only worth keeping once the router has proven it can be ridden.
    save.setEnabled(ready);
    save.setAlpha(ready ? 1f : 0.4f);
    save.setOnClickListener(v -> {
      if (MotoRoutingController.get().isBuilt() || previewRoute() != null)
        askPlanName();
    });
    buttons.addView(save, new LinearLayout.LayoutParams(0, dp(BUTTON_DP), 1f));
    TextView start = button(mResumeNav ? MotoI18n.t("Continue")
                                       : id.moto.nav.BuildConfig.MOTO_CAR ? MotoI18n.t("Start driving")
                                                                          : MotoI18n.t("Start"), true);
    start.setEnabled(ready);
    start.setAlpha(ready ? 1f : 0.4f);
    start.setOnClickListener(v -> {
      if (MotoRoutingController.get().isBuilt() || previewRoute() != null)
        startNavigation();
    });
    LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, dp(BUTTON_DP), 1.45f);
    slp.leftMargin = dp(8);
    buttons.addView(start, slp);
    LinearLayout.LayoutParams blp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    blp.topMargin = dp(10);
    col.addView(buttons, blp);
    return col;
  }


  @NonNull
  private View buildProfileBar(@NonNull MotoColors c, @NonNull MotoRoutingController rc)
  {
    LinearLayout row = new LinearLayout(mActivity);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    LinearLayout.LayoutParams rlp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    rlp.topMargin = dp(8);
    row.setLayoutParams(rlp);

    MotoCostingProfile active = rc.getProfile();
    MotoCostingProfile[] profiles = id.moto.nav.BuildConfig.MOTO_CAR
        ? new MotoCostingProfile[] {MotoCostingProfile.CAR_TOLL, MotoCostingProfile.CAR_NO_TOLL,
                                    MotoCostingProfile.CAR_SCENIC}
        : new MotoCostingProfile[] {MotoCostingProfile.FASTEST, MotoCostingProfile.TOURING,
                                    MotoCostingProfile.ADVENTURE};
    String[] labels = id.moto.nav.BuildConfig.MOTO_CAR
        ? new String[] {MotoI18n.t("Via Toll"), MotoI18n.t("No Toll"), MotoI18n.t("Scenic")}
        : new String[] {MotoI18n.t("Fast"), MotoI18n.t("Touring"), MotoI18n.t("ADV")};
    for (int i = 0; i < profiles.length; i++)
    {
      final MotoCostingProfile p = profiles[i];
      boolean selected = p == active;
      TextView chip = text(SMALL_SP + 1, selected, selected ? c.onAccent : c.text);
      chip.setText(labels[i]);
      chip.setSingleLine(true);
      chip.setMaxLines(1);
      chip.setEllipsize(TextUtils.TruncateAt.END);
      chip.setGravity(Gravity.CENTER);
      chip.setMinimumHeight(dp(ROW_DP));
      chip.setPadding(dp(8), 0, dp(8), 0);
      chip.setBackground(MotoColors.rounded(selected ? c.accent : c.surfaceHigh, dp(12)));
      chip.setOnClickListener(v -> {
        mPreview = null;
        rc.setProfile(p);
      });
      LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, dp(ROW_DP), 1f);
      if (i > 0)
        clp.leftMargin = dp(6);
      row.addView(chip, clp);
    }
    return row;
  }

  @NonNull
  private View buildAlternateCards(@NonNull MotoColors c, @NonNull MotoRoutingController rc,
                                   @NonNull List<RouteOption> options)
  {
    LinearLayout list = new LinearLayout(mActivity);
    list.setOrientation(LinearLayout.VERTICAL);
    int activeIdx = rc.getActiveRouteIndex();
    RouteOption primary = options.get(0);
    int limit = Math.min(3, options.size());
    for (int i = 0; i < limit; i++)
    {
      final int idx = i;
      RouteOption opt = options.get(i);
      boolean selected = i == activeIdx;

      LinearLayout card = new LinearLayout(mActivity);
      card.setOrientation(LinearLayout.HORIZONTAL);
      card.setGravity(Gravity.CENTER_VERTICAL);
      card.setMinimumHeight(dp(ROW_DP));
      card.setPadding(dp(12), dp(8), dp(12), dp(8));
      android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
      bg.setCornerRadius(dp(12));
      bg.setColor(selected ? (c.dark ? 0xFF2A161A : 0xFFFDE8EA) : c.surfaceHigh);
      if (selected)
        bg.setStroke(dp(2), c.accent);
      card.setBackground(bg);

      View dot = new View(mActivity);
      android.graphics.drawable.GradientDrawable dotBg = new android.graphics.drawable.GradientDrawable();
      dotBg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
      if (selected)
        dotBg.setColor(c.accent);
      else
      {
        dotBg.setColor(0x00000000);
        dotBg.setStroke(dp(2), c.textDim);
      }
      dot.setBackground(dotBg);
      card.addView(dot, new LinearLayout.LayoutParams(dp(10), dp(10)));

      String summary;
      String dist = formatDistance(opt.lengthKm * 1000.0);
      if (i == 0)
      {
        summary = MotoI18n.t("Primary") + " · " + formatDuration((int) Math.round(opt.timeSec)) + " · " + dist;
      }
      else
      {
        long dMin = Math.round((opt.timeSec - primary.timeSec) / 60.0);
        String unit = MotoI18n.isIndonesian() ? "mnt" : "min";
        String delta = dMin == 0 ? "±0 " + unit : String.format(Locale.US, "%+d %s", dMin, unit);
        summary = "Alt " + i + " · " + delta + " · " + dist;
      }

      LinearLayout textCol = new LinearLayout(mActivity);
      textCol.setOrientation(LinearLayout.VERTICAL);
      textCol.setGravity(Gravity.CENTER_VERTICAL);
      LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
      colLp.leftMargin = dp(10);

      TextView label = text(SMALL_SP + 1, true, c.text);
      label.setText(summary);
      label.setSingleLine(true);
      label.setMaxLines(1);
      label.setEllipsize(TextUtils.TruncateAt.END);
      textCol.addView(label,
                      new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

      if (!opt.viaSummary.isEmpty())
      {
        TextView via = text(SMALL_SP, true, selected ? c.text : c.textDim);
        via.setText(MotoI18n.t("via ") + opt.viaSummary);
        via.setSingleLine(true);
        via.setMaxLines(1);
        via.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams viaLp =
            new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        viaLp.topMargin = dp(1);
        textCol.addView(via, viaLp);
      }
      card.addView(textCol, colLp);

      if (opt.hasToll)
      {
        TextView badge = text(SMALL_SP - 1, true, 0xFF111827);
        badge.setText(MotoI18n.t("TOLL"));
        badge.setSingleLine(true);
        badge.setMaxLines(1);
        badge.setEllipsize(TextUtils.TruncateAt.END);
        badge.setGravity(Gravity.CENTER);
        badge.setPadding(dp(8), dp(3), dp(8), dp(3));
        android.graphics.drawable.GradientDrawable badgeBg = new android.graphics.drawable.GradientDrawable();
        badgeBg.setCornerRadius(dp(10));
        badgeBg.setColor(0xFFF59E0B);
        badge.setBackground(badgeBg);
        LinearLayout.LayoutParams blp2 =
            new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp2.leftMargin = dp(8);
        card.addView(badge, blp2);
      }

      card.setOnClickListener(v -> rc.setActiveRouteIndex(idx));
      LinearLayout.LayoutParams clp =
          new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
      if (i > 0)
        clp.topMargin = dp(6);
      list.addView(card, clp);
    }
    return list;
  }

  private static int routeIndex(@NonNull RouteMarkData m, int count)
  {
    if (m.mPointType == RouteMarkType.Start)
      return 0;
    if (m.mPointType == RouteMarkType.Finish)
      return count - 1;
    return m.mIntermediateIndex + 1;
  }

  private void movePoint(int from, int to)
  {
    MotoFramework.nativeMoveRoutePoint(from, to);
    MotoRoutingController.get().checkAndBuildRoute();
    render();
  }

  // Drag a stop row by its handle, like reordering stops in other map apps; the route is rebuilt once on release.
  @SuppressLint("ClickableViewAccessibility")
  @NonNull
  private View.OnTouchListener dragHandle(@NonNull LinearLayout card, int from, int last)
  {
    return dragHandle(card, from, last, this::movePoint);
  }

  private interface Mover
  {
    void move(int from, int to);
  }

  @SuppressLint("ClickableViewAccessibility")
  @NonNull
  private View.OnTouchListener dragHandle(@NonNull LinearLayout card, int from, int last, @NonNull Mover mover)
  {
    return new View.OnTouchListener() {
      private float mDownY;
      private int mTarget;
      @Nullable
      private android.graphics.drawable.Drawable mBackground;

      @Override
      public boolean onTouch(View v, MotionEvent e)
      {
        View row = card.getChildAt(from);
        int h = row.getHeight();
        switch (e.getActionMasked())
        {
        case MotionEvent.ACTION_DOWN ->
        {
          mDownY = e.getRawY();
          mTarget = from;
          mBackground = row.getBackground();
          v.getParent().requestDisallowInterceptTouchEvent(true);
          row.setBackground(MotoColors.rounded(mHost.colors().card, dp(12)));
          row.setElevation(dp(6));
          return true;
        }
        case MotionEvent.ACTION_MOVE ->
        {
          float dy = e.getRawY() - mDownY;
          row.setTranslationY(Math.max((1 - from) * h, Math.min((last - from) * h, dy)));
          int target = Math.max(1, Math.min(last, from + Math.round(dy / h)));
          if (target != mTarget)
          {
            mTarget = target;
            for (int i = 1; i <= last; i++)
            {
              if (i == from)
                continue;
              float shift = 0;
              if (from < target && i > from && i <= target)
                shift = -h;
              else if (from > target && i >= target && i < from)
                shift = h;
              card.getChildAt(i).animate().translationY(shift).setDuration(120).start();
            }
          }
          return true;
        }
        case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
        {
          for (int i = 1; i <= last; i++)
          {
            View other = card.getChildAt(i);
            other.animate().cancel();
            other.setTranslationY(0);
          }
          row.setElevation(0);
          row.setBackground(mBackground);
          if (e.getActionMasked() == MotionEvent.ACTION_UP && mTarget != from)
            mover.move(from, mTarget);
          return true;
        }
        default ->
        {
          return false;
        }
        }
      }
    };
  }

  private void askPlanName()
  {
    RouteMarkData[] points = MotoFramework.nativeGetRoutePoints();
    List<MotoTripPlans.Waypoint> waypoints = points == null ? java.util.Collections.emptyList()
                                                            : MotoTripPlans.waypointsFrom(points);
    if (waypoints.isEmpty())
      return;
    MotoTripPlans.Waypoint start = MotoTripPlans.startFrom(points, startTitle(points));
    MotoTripPlans.SavedRoute route = currentRoute();
    EditText input = new EditText(mActivity);
    input.setSingleLine(true);
    input.setHint(MotoI18n.t("Trip name"));
    input.setText(waypoints.get(waypoints.size() - 1).title);
    input.setSelectAllOnFocus(true);
    FrameLayout box = new FrameLayout(mActivity);
    box.setPadding(dp(24), dp(8), dp(24), 0);
    box.addView(input);
    new android.app.AlertDialog.Builder(mActivity)
        .setTitle(MotoI18n.t("Save trip"))
        .setMessage(MotoI18n.t("Find it in Menu › Trip planner."))
        .setView(box)
        .setPositiveButton(MotoI18n.t("Save"),
                           (d, w) -> {
                             String name = input.getText().toString().trim();
                             if (name.isEmpty())
                               return;
                             MotoTripPlans.add(mActivity, new MotoTripPlans.Plan(name, start, waypoints, route));
                             android.widget.Toast
                                 .makeText(mActivity, MotoI18n.t("Saved trip \"") + name + "\"",
                                           android.widget.Toast.LENGTH_SHORT)
                                 .show();
                           })
        .setNegativeButton(MotoI18n.t("Cancel"), null)
        .show();
  }

  private void startPlan(@NonNull MotoTripPlans.Plan plan)
  {
    List<MotoMapObject> stops = new java.util.ArrayList<>();
    List<String> symbols = new java.util.ArrayList<>();
    for (int i = 0; i < plan.waypoints.size() - 1; i++)
    {
      MotoTripPlans.Waypoint w = plan.waypoints.get(i);
      stops.add(toMapObject(w));
      symbols.add(MotoStopTypes.symbol(w.type, w.via));
    }
    mPreview = plan.start != null && plan.route != null ? plan : null;
    mActivity.startMotoPlan(plan.start == null ? null : toMapObject(plan.start), stops, symbols,
                            toMapObject(plan.destination()), plan.route == null ? null : plan.route.line);
  }

  // The saved route on screen, while no build has replaced it and it still belongs to the planned destination.
  @Nullable
  private MotoTripPlans.SavedRoute previewRoute()
  {
    MotoTripPlans.Plan plan = mPreview;
    MotoRoutingController rc = MotoRoutingController.get();
    MotoMapObject end = rc.getEndPoint();
    if (plan == null || plan.route == null || rc.getBuildState() != MotoRoutingController.BuildState.NONE || end == null)
      return null;
    MotoTripPlans.Waypoint dest = plan.destination();
    if (Math.abs(end.getLat() - dest.lat) > 1e-6 || Math.abs(end.getLon() - dest.lon) > 1e-6)
      return null;
    return plan.route;
  }

  // The route to store with a saved ride: the built one, or the saved line still shown unchanged.
  @Nullable
  private MotoTripPlans.SavedRoute currentRoute()
  {
    MotoRoutingController rc = MotoRoutingController.get();
    MotoRoutingInfo info = rc.isBuilt() ? rc.getCachedRoutingInfo() : null;
    double[] line = info == null ? null : MotoFramework.nativeGetRouteLine();
    if (line != null && line.length >= 4)
      return MotoTripPlans.savedRoute(line, info.totalTimeInSeconds);
    return previewRoute();
  }

  @NonNull
  private static String formatDistance(double meters)
  {
    if (meters < 1000)
      return Math.round(meters / 10) * 10 + " m";
    if (meters < 10000)
      return String.format(Locale.US, "%.1f km", meters / 1000);
    return Math.round(meters / 1000) + " km";
  }

  // MotoI18n.t("My position") means nothing once saved, so a start taken from GPS is named after its address.
  @NonNull
  private static String startTitle(@NonNull RouteMarkData[] points)
  {
    for (RouteMarkData p : points)
      if (p.mPointType == RouteMarkType.Start && p.mIsMyPosition)
      {
        String address = MotoFramework.nativeGetAddress(p.mLat, p.mLon);
        return address == null || address.isEmpty() ? MotoI18n.t("Saved start") : address;
      }
    return MotoI18n.t("Saved start");
  }

  private void pickStart()
  {
    mPickStart = true;
    mPickStop = false;
    mExplicit = Mode.SEARCH;
    sync();
    setQuery("", false);
  }

  private void setStart(@NonNull MotoMapObject start)
  {
    // MotoRoutingController.setStartPoint() drops every stop, so only the start mark is replaced.
    MotoFramework.nativeReplaceRoutePoint(start.getTitle(), start.getSubtitle(), RouteMarkType.Start, 0,
                                      start.isMyPosition(), start.getLat(), start.getLon());
    MotoRoutingController.get().checkAndBuildRoute();
  }

  // Turn-by-turn guidance only runs from the rider's position, so a planned start is swapped for it on Start.
  private void startNavigation()
  {
    MotoRoutingController rc = MotoRoutingController.get();
    MotoMapObject start = rc.getStartPoint();
    boolean preview = previewRoute() != null;
    if (start != null && start.isMyPosition() && preview)
    {
      // Only the saved line is on screen; guidance needs a built route.
      mPreview = null;
      mResumeNav = false;
      rc.requestMotoAutoStart();
      rc.checkAndBuildRoute();
      render();
      return;
    }
    if (start == null || start.isMyPosition())
    {
      mPreview = null;
      mResumeNav = false;
      if (rc.isBuilt())
      {
        rc.start();
      }
      else if (rc.isBuilding() || mActivity.getMotoPendingEnd() != null)
      {
        rc.requestMotoAutoStart();
      }
      else if (rc.isPlanning())
      {
        rc.requestMotoAutoStart();
        rc.checkAndBuildRoute();
      }
      return;
    }
    MotoMapObject me = MotoLocationHelper.get(mActivity).getMyPosition();
    if (me == null)
    {
      android.widget.Toast.makeText(mActivity, MotoI18n.t("Waiting for GPS"), android.widget.Toast.LENGTH_SHORT).show();
      return;
    }
    android.widget.Toast
        .makeText(mActivity, MotoI18n.t("Routing from your position"), android.widget.Toast.LENGTH_SHORT)
        .show();
    mPreview = null;
    mResumeNav = false;
    rc.requestMotoAutoStart();
    setStart(me);
    render();
  }

  @NonNull
  private static MotoMapObject toMapObject(@NonNull MotoTripPlans.Waypoint w)
  {
    return MotoMapObject.createMapObject(MotoMapObject.SEARCH, w.title, "", w.lat, w.lon);
  }

  @NonNull
  private View stopRow(@NonNull String label, @NonNull String name, @Nullable Runnable remove,
                       @Nullable Runnable onClick)
  {
    return stopRow(label, name, null, remove, onClick);
  }

  @NonNull
  private View stopRow(@NonNull String label, @NonNull String name, @Nullable View.OnTouchListener drag,
                       @Nullable Runnable remove, @Nullable Runnable onClick)
  {
    MotoColors c = mHost.colors();
    LinearLayout row = new LinearLayout(mActivity);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setMinimumHeight(dp(ROW_DP));
    TextView l = text(SMALL_SP - 1, true, onClick != null ? c.accent : c.textDim);
    l.setText(label.toUpperCase(Locale.ROOT));
    row.addView(l, new LinearLayout.LayoutParams(dp(48), ViewGroup.LayoutParams.WRAP_CONTENT));
    TextView n = text(BODY_SP, true, onClick != null ? c.accent : c.text);
    n.setText(name);
    n.setMaxLines(2);
    n.setEllipsize(TextUtils.TruncateAt.END);
    row.addView(n, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    if (remove != null)
    {
      TextView x = text(BODY_SP, false, c.textDim);
      x.setText("✕");
      x.setGravity(Gravity.CENTER);
      x.setOnClickListener(v -> remove.run());
      row.addView(x, new LinearLayout.LayoutParams(dp(40), dp(40)));
    }
    if (drag != null)
    {
      TextView handle = text(BODY_SP + 4, false, c.textDim);
      handle.setText("≡");
      handle.setGravity(Gravity.CENTER);
      handle.setOnTouchListener(drag);
      row.addView(handle, new LinearLayout.LayoutParams(dp(48), ViewGroup.LayoutParams.MATCH_PARENT));
    }
    if (onClick != null)
      row.setOnClickListener(v -> onClick.run());
    return row;
  }

  @NonNull
  private View row(@NonNull String title, @NonNull String sub, @NonNull String right, @NonNull Runnable action)
  {
    MotoColors c = mHost.colors();
    LinearLayout row = new LinearLayout(mActivity);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setPadding(dp(14), dp(9), dp(14), dp(9));
    row.setBackground(MotoColors.rounded(c.surfaceHigh, dp(14)));
    LinearLayout texts = new LinearLayout(mActivity);
    texts.setOrientation(LinearLayout.VERTICAL);
    TextView t = text(BODY_SP, true, c.text);
    t.setText(title);
    t.setMaxLines(2);
    t.setEllipsize(TextUtils.TruncateAt.END);
    texts.addView(t);
    if (!sub.isEmpty())
    {
      TextView s = text(SMALL_SP, false, c.textDim);
      s.setText(sub);
      s.setMaxLines(2);
      s.setEllipsize(TextUtils.TruncateAt.END);
      LinearLayout.LayoutParams lp =
          new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
      lp.topMargin = dp(2);
      texts.addView(s, lp);
    }
    row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    if (!right.isEmpty())
    {
      TextView r = text(SMALL_SP + 1, true, c.accent);
      r.setText(right);
      r.setPadding(dp(10), 0, 0, 0);
      row.addView(r);
    }
    row.setOnClickListener(v -> action.run());
    return row;
  }

  @NonNull
  private View resultRow(@NonNull String title, @Nullable String type, @Nullable String region, @NonNull String dist,
                         boolean first, boolean nearest, @NonNull Runnable action)
  {
    MotoColors c = mHost.colors();
    LinearLayout wrap = new LinearLayout(mActivity);
    wrap.setOrientation(LinearLayout.VERTICAL);
    if (!first && !nearest)
    {
      View line = new View(mActivity);
      line.setBackgroundColor((c.textDim & 0x00FFFFFF) | 0x26000000);
      LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1);
      llp.leftMargin = dp(48);
      wrap.addView(line, llp);
    }
    LinearLayout row = new LinearLayout(mActivity);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setPadding(dp(2), dp(12), dp(4), dp(12));
    android.util.TypedValue tv = new android.util.TypedValue();
    if (nearest)
    {
      row.setPadding(dp(10), dp(12), dp(12), dp(12));
      // Same as a selected row elsewhere: an outline, no tinted fill.
      row.setBackground(rowBackground(true));
    }
    else if (mActivity.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true))
      row.setBackgroundResource(tv.resourceId);

    int[] style = categoryStyle(type == null ? "" : type);
    android.widget.ImageView icon = new android.widget.ImageView(mActivity);
    android.graphics.drawable.Drawable d = tinted(style[0], style[1]);
    if (d != null)
      icon.setImageDrawable(d);
    row.addView(icon, new LinearLayout.LayoutParams(dp(34), dp(34)));

    LinearLayout texts = new LinearLayout(mActivity);
    texts.setOrientation(LinearLayout.VERTICAL);
    TextView t = text(BODY_SP, false, c.text);
    t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    t.setText(title);
    t.setMaxLines(2);
    t.setEllipsize(TextUtils.TruncateAt.END);
    texts.addView(t);
    String sub = join(type, region);
    if (!sub.isEmpty())
    {
      TextView s = text(SMALL_SP, false, c.textDim);
      s.setText(sub);
      s.setMaxLines(2);
      s.setEllipsize(TextUtils.TruncateAt.END);
      LinearLayout.LayoutParams lp =
          new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
      lp.topMargin = dp(3);
      texts.addView(s, lp);
    }
    LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    tlp.leftMargin = dp(14);
    row.addView(texts, tlp);

    if (!dist.isEmpty() || nearest)
    {
      LinearLayout right = new LinearLayout(mActivity);
      right.setOrientation(LinearLayout.VERTICAL);
      right.setGravity(Gravity.END);
      if (nearest)
      {
        TextView tag = text(SMALL_SP - 2, true, c.accent);
        tag.setText(MotoI18n.t("Nearest"));
        tag.setSingleLine(true);
        right.addView(tag);
      }
      if (!dist.isEmpty())
      {
        TextView r = text(SMALL_SP, nearest, nearest ? c.accent : c.textDim);
        r.setText(dist);
        r.setSingleLine(true);
        LinearLayout.LayoutParams dlp =
            new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (nearest)
          dlp.topMargin = dp(3);
        right.addView(r, dlp);
      }
      LinearLayout.LayoutParams rlp =
          new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
      rlp.leftMargin = dp(10);
      row.addView(right, rlp);
    }
    row.setOnClickListener(v -> action.run());
    wrap.addView(row);
    if (nearest)
    {
      TextView others = text(SMALL_SP - 1, true, c.textDim);
      others.setText(MotoI18n.t("MORE NEARBY"));
      LinearLayout.LayoutParams olp =
          new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
      olp.topMargin = dp(14);
      olp.bottomMargin = dp(2);
      olp.leftMargin = dp(4);
      wrap.addView(others, olp);
    }
    return wrap;
  }

  @NonNull
  private static int[] categoryStyle(@NonNull String type)
  {
    String t = type.toLowerCase(Locale.ROOT);
    if (t.contains("café") || t.contains("cafe") || t.contains("coffee"))
      return new int[] {id.moto.nav.R.drawable.ic_category_eat, 0xFF8D6E63};
    if (t.contains("repair") || t.contains("bengkel") || t.contains("workshop"))
      return new int[] {id.moto.nav.R.drawable.ic_moto_wrench, 0xFFFB8C00};
    if (t.contains("fuel") || t.contains("petrol") || t.contains("gas"))
      return new int[] {id.moto.nav.R.drawable.ic_category_fuel, 0xFFF57C00};
    if (t.contains("restaurant") || t.contains("food") || t.contains("cafe") || t.contains("bakery")
        || t.contains("fast"))
      return new int[] {id.moto.nav.R.drawable.ic_category_eat, 0xFFE53935};
    if (t.contains("parking"))
      return new int[] {id.moto.nav.R.drawable.ic_category_parking, 0xFF1E88E5};
    if (t.contains("atm") || t.contains("bank"))
      return new int[] {id.moto.nav.R.drawable.ic_category_atm, 0xFF43A047};
    if (t.contains("hospital") || t.contains("clinic") || t.contains("doctor"))
      return new int[] {id.moto.nav.R.drawable.ic_category_hospital, 0xFFD81B60};
    if (t.contains("pharmacy") || t.contains("chemist"))
      return new int[] {id.moto.nav.R.drawable.ic_category_pharmacy, 0xFF00897B};
    if (t.contains("mosque") || t.contains("worship") || t.contains("church") || t.contains("temple"))
      return new int[] {id.moto.nav.R.drawable.ic_category_tourism, 0xFF8E24AA};
    if (t.contains("hotel") || t.contains("guest") || t.contains("hostel"))
      return new int[] {id.moto.nav.R.drawable.ic_category_hotel, 0xFF5E35B1};
    if (t.contains("shop") || t.contains("mall") || t.contains("market") || t.contains("store"))
      return new int[] {id.moto.nav.R.drawable.ic_category_shopping, 0xFF00ACC1};
    if (t.contains("police"))
      return new int[] {id.moto.nav.R.drawable.ic_category_police, 0xFF3949AB};
    if (t.contains("bus") || t.contains("station") || t.contains("transport"))
      return new int[] {id.moto.nav.R.drawable.ic_category_transport, 0xFF546E7A};
    if (t.contains("toilet"))
      return new int[] {id.moto.nav.R.drawable.ic_category_toilet, 0xFF6D4C41};
    return new int[] {id.moto.nav.R.drawable.ic_category_tourism, 0xFF757575};
  }

  @Nullable
  private android.graphics.drawable.Drawable tinted(int res, int color)
  {
    android.graphics.drawable.Drawable d = androidx.core.content.ContextCompat.getDrawable(mActivity, res);
    if (d == null)
      return null;
    d = d.mutate();
    if (d instanceof android.graphics.drawable.LayerDrawable layers && layers.getNumberOfLayers() > 1)
      layers.getDrawable(0).setTint(color);
    else
      d.setTint(color);
    return d;
  }

  @NonNull
  private View sectionLabel(@NonNull String label)
  {
    TextView t = text(SMALL_SP, true, mHost.colors().textDim);
    t.setText(label.toUpperCase(Locale.ROOT));
    t.setPadding(dp(4), dp(8), 0, dp(6));
    return t;
  }

  @NonNull
  private LinearLayout.LayoutParams rowParams()
  {
    LinearLayout.LayoutParams lp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    lp.bottomMargin = dp(6);
    return lp;
  }

  @NonNull
  private TextView button(@NonNull String label, boolean primary)
  {
    MotoColors c = mHost.colors();
    int targetSp = primary ? 16 : 14;
    TextView b = text(targetSp, true, primary ? c.onAccent : c.text);
    b.setText(label);
    b.setSingleLine(false);
    b.setMaxLines(1);
    b.setHorizontallyScrolling(false);
    b.setEllipsize(TextUtils.TruncateAt.END);
    int minSp = Math.max(8, Math.round(MotoUiScale.minSp(mActivity, 10f)));
    int maxSp = Math.max(minSp + 1, Math.round(MotoUiScale.sp(mActivity, targetSp)));
    androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
        b, minSp, maxSp, 1, TypedValue.COMPLEX_UNIT_SP);
    b.setPadding(dp(10), 0, dp(10), 0);
    b.setGravity(Gravity.CENTER);
    android.graphics.drawable.GradientDrawable bg = MotoColors.rounded(primary ? c.accent : c.hudSubtle, dp(16));
    if (!primary)
      bg.setStroke(Math.max(1, dp(1)), c.hudStroke);
    b.setBackground(bg);
    return b;
  }

  @NonNull
  private TextView text(int sp, boolean bold, int color)
  {
    TextView t = new TextView(mActivity);
    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, MotoUiScale.sp(mActivity, sp));
    t.setTypeface(Typeface.create("sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
    t.setTextColor(color);
    t.setIncludeFontPadding(false);
    return t;
  }

  @NonNull
  private static String join(@Nullable String a, @Nullable String b)
  {
    boolean ha = a != null && !a.isEmpty();
    boolean hb = b != null && !b.isEmpty();
    if (ha && hb)
      return a + "  ·  " + b;
    return ha ? a : hb ? b : "";
  }

  @NonNull
  private static String distanceTo(@Nullable Location loc, double lat, double lon)
  {
    if (loc == null)
      return "";
    float[] out = new float[1];
    Location.distanceBetween(loc.getLatitude(), loc.getLongitude(), lat, lon, out);
    float m = out[0];
    if (m < 1000)
      return Math.round(m / 10f) * 10 + " m";
    if (m < 10000)
      return String.format(Locale.US, "%.1f km", m / 1000f);
    return Math.round(m / 1000f) + " km";
  }

  @NonNull
  private static String formatDuration(int seconds)
  {
    int minutes = Math.max(1, Math.round(seconds / 60f));
    if (minutes < 60)
      return minutes + " min";
    return minutes / 60 + " h " + minutes % 60 + " min";
  }

  private void showKeyboard()
  {
    if (mQuery == null)
      return;
    InputMethodManager imm = (InputMethodManager) mActivity.getSystemService(Context.INPUT_METHOD_SERVICE);
    if (imm != null)
      imm.showSoftInput(mQuery, InputMethodManager.SHOW_IMPLICIT);
  }

  private void hideKeyboard()
  {
    if (mQuery == null)
      return;
    InputMethodManager imm = (InputMethodManager) mActivity.getSystemService(Context.INPUT_METHOD_SERVICE);
    if (imm != null)
      imm.hideSoftInputFromWindow(mQuery.getWindowToken(), 0);
    mQuery.clearFocus();
  }

  private int dp(int v)
  {
    return MotoUiScale.dp(mActivity, v);
  }
}
