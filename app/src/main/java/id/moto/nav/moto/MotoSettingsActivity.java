package id.moto.nav.moto;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.os.SystemClock;
import android.speech.RecognizerIntent;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import id.moto.nav.BuildConfig;
import id.moto.nav.engine.packs.IslandPackManager;
import id.moto.nav.engine.util.SolarCalculator;
import id.moto.nav.engine.packs.PackManifest;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class MotoSettingsActivity extends AppCompatActivity implements MotoVoices.Listener
{
  // Rail pages, in rail order.
  private static final int PAGE_COUNT = 8;
  private static final int PAGE_SETUP = 0;
  private static final int PAGE_PHONE_LINK = 1;
  private static final int PAGE_VOICE = 2;
  private static final int PAGE_RIDE = 3;
  private static final int PAGE_DISPLAY = 4;
  private static final int PAGE_MAPS = 5;
  private static final int PAGE_STORAGE = 6;
  private static final int PAGE_ABOUT = 7;
  static final String KEY_DISABLE_SEARCH_MOVING = "disable_search_while_riding";
  private static final String TAG = "MotoSettingsActivity";
  private static final String KEY_PAGE = "page";

  public static boolean isSearchDisabledWhileRiding(@NonNull Context c)
  {
    return c.getSharedPreferences("moto", MODE_PRIVATE)
        .getBoolean(KEY_DISABLE_SEARCH_MOVING, !BuildConfig.MOTO_CAR);
  }
  private final View[] mPages = new View[PAGE_COUNT];
  private final TextView[] mRailItems = new TextView[PAGE_COUNT];

  @NonNull
  private static String[] pageTitles()
  {
    return new String[] {MotoI18n.t("Setup"),   MotoI18n.t("Phone link"), MotoI18n.t("Voice"),   MotoI18n.t("Ride"),
                         MotoI18n.t("Display"), MotoI18n.t("Maps"),       MotoI18n.t("Storage"), MotoI18n.t("About")};
  }
  private ScrollView mRailScroll;
  private View mRailTopFade;
  private View mRailBottomFade;
  private int mPage = -1;
  private View mSetupDot;
  private LinearLayout mNeededCard;
  private LinearLayout mFeaturesCard;
  @Nullable
  private MotoSetup.Feature mPendingFeature;
  // Music controls sent the rider to Android's notification access page.
  private boolean mAwaitingMusic;
  private boolean mAwaitingPersistentData;
  private Boolean mRootGranted;
  private final ActivityResultLauncher<String[]> mSetupPermissions =
      registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> {
        MotoSetup.Feature feature = mPendingFeature;
        mPendingFeature = null;
        if (result.containsValue(false))
        {
          boolean canAsk = false;
          for (String p : result.keySet())
            canAsk |= shouldShowRequestPermissionRationale(p);
          if (!canAsk)
          {
            Toast.makeText(this, MotoI18n.t("Allow it in App info → Permissions"), Toast.LENGTH_LONG).show();
            startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                     android.net.Uri.parse("package:" + getPackageName())));
          }
        }
        else if (feature != null)
          onFeatureAllowed(feature);
        renderSetup();
      });
  /// Opens pairing once the scan permission is answered either way; without it pairing still works.
  private final ActivityResultLauncher<String> mScanPermission = registerForActivityResult(
      new ActivityResultContracts.RequestPermission(), granted -> MotoLinkServer.get(this).openPairing());
  private final ActivityResultLauncher<Intent> mSetupRole =
      registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), r -> {
        MotoSetup.Feature feature = mPendingFeature;
        mPendingFeature = null;
        if (feature == MotoSetup.Feature.INTERCOM && MotoSetup.granted(this, feature))
          MotoIntercomRedial.setEnabled(this, true);
        else
          MotoIntercomRedial.install(this);
        renderSetup();
      });

  private boolean mPickDark;
  private ImageView mSplashLight;
  private ImageView mSplashDark;
  private TextView mSplashStatus;
  private final ActivityResultLauncher<PickVisualMediaRequest> mSplashPicker =
      registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), uri -> {
        if (uri == null)
          return;
        boolean dark = mPickDark;
        mSplashStatus.setText(MotoI18n.t("Saving…"));
        MotoSplash.save(this, uri, dark, ok -> {
          if (isFinishing())
            return;
          mSplashStatus.setText(ok ? MotoI18n.t("Saved. Tap Preview to see it.")
                                   : MotoI18n.t("Couldn't use that image."));
          renderSplashThumbs();
        });
      });

  private MotoColors mColors;
  private LinearLayout mVoiceList;
  private final ActivityResultLauncher<Intent> mTryVoice =
      registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
        ArrayList<String> heard =
            result.getData() == null ? null : result.getData().getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
        if (result.getResultCode() == RESULT_OK && heard != null && !heard.isEmpty())
          Toast.makeText(this, MotoI18n.t("Heard: \u201C") + heard.get(0) + "\u201D", Toast.LENGTH_LONG).show();
      });
  private LinearLayout mAsrList;
  private SwitchCompat mAsrSwitch;
  private LinearLayout mThemeRow;
  @Nullable
  private LinearLayout mMapsList;
  private View mMapsBack;
  private TextView mMapsCaption;
  private TextView mUpdateAll;
  private TextView mStorage;
  private TextView mStorageMaps;
  private TextView mStorageTripsMaint;
  private TextView mStorageVoices;
  private TextView mStorageCache;
  private TextView mStorageTotal;
  private TextView mStorageFree;
  private View mSegMaps;
  private View mSegVoices;
  private View mSegTripsMaint;
  private View mSegCache;
  @Nullable
  private final IslandPackManager.Listener mPackListener = this::renderMapsSoon;
  private MotoTtsController mTestTts;
  private boolean mMapsPending;
  private final Runnable mRenderMaps = () ->
  {
    mMapsPending = false;
    renderMaps();
  };
  private TextView mThemeHint;
  private final TextView[] mTiles = new TextView[6];
  private TextView mStatus;
  @Nullable
  private LinearLayout mLinkLeft;
  private LinearLayout mLinkRight;
  @Nullable
  private TextView mLinkCountdown;
  @Nullable
  private TextView mBondCountdown;
  @Nullable
  private String mLinkBuiltFor;
  private final Handler mHandler = new Handler(Looper.getMainLooper());
  private final Runnable mStatusTick = new Runnable() {
    @Override
    public void run()
    {
      renderStatus();
      renderPhoneLink();
      mHandler.postDelayed(this, 1000L);
    }
  };

  private int dp(int value)
  {
    return MotoUiScale.dp(this, value);
  }

  @Override
  protected void onDestroy()
  {
    mHandler.removeCallbacksAndMessages(null);
    super.onDestroy();
    if (mFolderDialog != null)
      mFolderDialog.dismiss();
    if (mTestTts != null)
    {
      mTestTts.shutdown();
      mTestTts = null;
    }
  }

  @Override
  protected void onCreate(Bundle savedInstanceState)
  {
    super.onCreate(savedInstanceState);


    WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
    mColors = MotoColors.of(this);

    // Full-width header above the rail: Back sits away from the rail items, the title stays MotoI18n.t("Settings").
    LinearLayout root = column();
    root.setBackgroundColor(mColors.dark ? 0xFF0A0B0D : 0xFFE8EBEF);
    LinearLayout header = new LinearLayout(this);
    header.setOrientation(LinearLayout.HORIZONTAL);
    header.setGravity(Gravity.CENTER_VERTICAL);
    header.setPadding(dp(10), dp(6), dp(12), dp(6));
    header.addView(MotoColors.backButton(this, mColors.surfaceHigh, mColors.text, v -> finish()),
                   MotoColors.backParams(this));
    TextView title = text(MotoI18n.t("Settings"), 24, true, mColors.text);
    title.setPadding(dp(12), 0, 0, 0);
    header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    header.addView(new MotoHeaderStatus(this, mColors));
    root.addView(header, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(60)));

    LinearLayout body = new LinearLayout(this);
    body.setOrientation(LinearLayout.HORIZONTAL);
    LinearLayout.LayoutParams railLp = new LinearLayout.LayoutParams(dp(118), ViewGroup.LayoutParams.MATCH_PARENT);
    railLp.topMargin = dp(4);
    body.addView(rail(), railLp);
    root.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

    LinearLayout pane = column();
    pane.setPadding(dp(14), 0, dp(12), 0);
    android.widget.FrameLayout pages = new android.widget.FrameLayout(this);
    // Today's cards, one rail item each; the new page designs replace them milestone by milestone.
    mNeededCard = bareCard();
    mFeaturesCard = bareCard();
    mPages[PAGE_SETUP] = page(mNeededCard, mFeaturesCard);
    mPages[PAGE_PHONE_LINK] = phoneLinkPage();
    mPages[PAGE_VOICE] = voicePage();
    mPages[PAGE_RIDE] = ridePage();
    mPages[PAGE_DISPLAY] = page(themeCard(), splashCard());
    mPages[PAGE_MAPS] = mapsPage();
    mPages[PAGE_STORAGE] = storagePage();
    mPages[PAGE_ABOUT] = page(updateCard(), statusCard());
    for (View page : mPages)
      pages.addView(page);
    pane.addView(pages, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
    body.addView(pane, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

    int first;
    if (savedInstanceState != null)
      first = savedInstanceState.getInt(KEY_PAGE, PAGE_SETUP);
    else if (getIntent().getBooleanExtra(EXTRA_UPDATE_NOW, false))
      first = PAGE_ABOUT;
    else if (getIntent().hasExtra("settings_page"))
      first = Math.max(0, Math.min(PAGE_COUNT - 1, getIntent().getIntExtra("settings_page", PAGE_SETUP)));
    else if (getIntent().getBooleanExtra(EXTRA_SETUP, false))
      first = PAGE_SETUP;
    else if (getIntent().getBooleanExtra(EXTRA_PHONE_LINK, false))
      first = PAGE_PHONE_LINK;
    else
      first = MotoSetup.missingRequired(this) > 0 ? PAGE_SETUP : PAGE_PHONE_LINK;
    showPage(first);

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
    outState.putInt(KEY_PAGE, mPage);
  }

  @NonNull
  private View rail()
  {
    LinearLayout rail = column();
    rail.setGravity(Gravity.CENTER_HORIZONTAL);
    rail.setPadding(dp(7), dp(3), dp(7), dp(3));
    GradientDrawable bg = new GradientDrawable();
    bg.setColor(mColors.dark ? 0xFF121418 : 0xFFF5F6F8);
    float r = dp(20);
    bg.setCornerRadii(new float[] {0, 0, r, r, 0, 0, 0, 0});
    String[] titles = pageTitles();
    for (int i = 0; i < PAGE_COUNT; i++)
    {
      int index = i;
      TextView item = text(titles[i], 15, false, mColors.textDim);
      item.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
      item.setSingleLine(true);
      item.setEllipsize(TextUtils.TruncateAt.END);
      item.setGravity(Gravity.CENTER_VERTICAL);
      item.setMinHeight(dp(34));
      item.setPadding(dp(12), dp(2), dp(6), dp(2));
      item.setOnClickListener(v -> showPage(index));
      mRailItems[i] = item;
      android.widget.FrameLayout slot = new android.widget.FrameLayout(this);
      slot.addView(item, new android.widget.FrameLayout.LayoutParams(dp(104), ViewGroup.LayoutParams.WRAP_CONTENT));
      if (i == PAGE_SETUP)
      {
        mSetupDot = new View(this);
        mSetupDot.setBackground(MotoColors.oval(mColors.accent));
        android.widget.FrameLayout.LayoutParams dot = new android.widget.FrameLayout.LayoutParams(dp(10), dp(10));
        dot.gravity = Gravity.END | Gravity.TOP;
        dot.setMargins(0, dp(8), dp(6), 0);
        slot.addView(mSetupDot, dot);
      }
      LinearLayout.LayoutParams lp =
          new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
      lp.bottomMargin = dp(1);
      rail.addView(slot, lp);
    }
    // Eight items do not fit shorter screens: the rail itself scrolls, with the
    // rounded background fixed to the viewport instead of scrolling with content.
    // Edge fades over the half-visible next item are the cue that more entries wait.
    int railBg = mColors.dark ? 0xFF121418 : 0xFFF5F6F8;
    mRailScroll = new ScrollView(this) {
      @Override
      protected void onScrollChanged(int l, int t, int oldl, int oldt)
      {
        super.onScrollChanged(l, t, oldl, oldt);
        updateRailFades();
      }
    };
    mRailScroll.setVerticalScrollBarEnabled(false);
    mRailScroll.addView(rail);

    android.widget.FrameLayout container = new android.widget.FrameLayout(this);
    container.setBackground(bg);
    container.addView(mRailScroll, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                               ViewGroup.LayoutParams.MATCH_PARENT));
    mRailBottomFade = railFade(railBg, true);
    android.widget.FrameLayout.LayoutParams bottomLp =
        new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(22));
    bottomLp.gravity = Gravity.BOTTOM;
    container.addView(mRailBottomFade, bottomLp);
    mRailTopFade = railFade(railBg, false);
    android.widget.FrameLayout.LayoutParams topLp =
        new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(22));
    topLp.gravity = Gravity.TOP;
    container.addView(mRailTopFade, topLp);
    mRailScroll.post(this::updateRailFades);
    return container;
  }

  @NonNull
  private View railFade(int bgColor, boolean bottom)
  {
    GradientDrawable fade =
        new GradientDrawable(bottom ? GradientDrawable.Orientation.TOP_BOTTOM : GradientDrawable.Orientation.BOTTOM_TOP,
                             new int[] {0x00000000, bgColor});
    View v = new View(this);
    v.setBackground(fade);
    v.setClickable(false);
    return v;
  }

  private void updateRailFades()
  {
    if (mRailScroll == null || mRailTopFade == null || mRailBottomFade == null)
      return;
    mRailTopFade.setVisibility(mRailScroll.canScrollVertically(-1) ? View.VISIBLE : View.GONE);
    mRailBottomFade.setVisibility(mRailScroll.canScrollVertically(1) ? View.VISIBLE : View.GONE);
  }

  /// One rail page: a card per column, the page scrolls until its cards are redesigned to fit.
  @NonNull
  private View page(@NonNull View left, @Nullable View right)
  {
    LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setPadding(0, dp(4), 0, dp(10));
    LinearLayout l = column();
    l.addView(left);
    row.addView(l, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    if (right != null)
    {
      LinearLayout r = column();
      r.addView(right);
      row.addView(r, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    }
    ScrollView scroll = new ScrollView(this);
    scroll.setVerticalScrollBarEnabled(false);
    scroll.addView(row);
    return scroll;
  }

  private void showPage(int index)
  {
    mPage = index;
    for (int i = 0; i < PAGE_COUNT; i++)
    {
      boolean on = i == index;
      mPages[i].setVisibility(on ? View.VISIBLE : View.GONE);
      TextView item = mRailItems[i];
      item.setBackground(on ? MotoColors.rounded(mColors.dark ? 0xFF3A1216 : 0xFFFBE3E4, dp(14)) : null);
      item.setTextColor(on ? mColors.accent : mColors.textDim);
      item.setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.create("sans-serif-medium", Typeface.NORMAL));
    }

    // Keep the selected rail item on screen (e.g. About restored as the first page).
    if (mRailScroll != null)
    {
      TextView selected = mRailItems[index];
      mRailScroll.post(() -> {
        if (selected.getHeight() == 0)
          return;
        int[] itemLoc = new int[2];
        int[] scrollLoc = new int[2];
        selected.getLocationOnScreen(itemLoc);
        mRailScroll.getLocationOnScreen(scrollLoc);
        int top = itemLoc[1] - scrollLoc[1] + mRailScroll.getScrollY();
        if (top < mRailScroll.getScrollY()
            || top + selected.getHeight() > mRailScroll.getScrollY() + mRailScroll.getHeight())
          mRailScroll.smoothScrollTo(0, Math.max(0, top - dp(6)));
      });
    }

  }

  @Override
  protected void onResume()
  {
    super.onResume();
    if (mColors != null && mColors.dark != MotoThemeSwitcher.isDark())
    {
      getIntent().putExtra("settings_page", mPage);
      recreate();
      return;
    }
    WindowInsetsControllerCompat bars = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
    bars.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
    bars.hide(WindowInsetsCompat.Type.systemBars());
    MotoVoices.setListener(this);
    renderVoices();
    renderVoiceCommands();
    renderTheme();
    if (mAwaitingMusic)
    {
      mAwaitingMusic = false;
      if (MotoSetup.granted(this, MotoSetup.Feature.MUSIC))
        MotoSetup.setWanted(this, MotoSetup.Feature.MUSIC, true);
      else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
        restrictedSettingsSheet();
    }
    if (mAwaitingPersistentData)
    {
      mAwaitingPersistentData = false;
      if (MotoSetup.granted(this, MotoSetup.Feature.PERSISTENT_DATA))
      {
        MotoSetup.setWanted(this, MotoSetup.Feature.PERSISTENT_DATA, true);
        // Granting access changes nothing by itself: every category stays internal until the rider picks a folder.
        onStorageAccessChanged();
      }
    }
    renderSetup();
    if (BuildConfig.MOTO_ROOTED)
    {
      Boolean previousGranted = mRootGranted;
      MotoRoot.recheck(granted -> {
        if (isFinishing() || isDestroyed())
          return;
        boolean changed = previousGranted == null || previousGranted != granted;
        mRootGranted = granted;
        renderSetup();
        // Rebuilding the page loses scroll/interaction state, so only do it when
        // the root verdict actually changed since the previous resume.
        if (!changed)
          return;
        android.view.ViewGroup parent = (android.view.ViewGroup) mPages[PAGE_RIDE].getParent();
        if (parent == null)
          return;
        int idx = parent.indexOfChild(mPages[PAGE_RIDE]);
        if (idx < 0)
          return;
        parent.removeViewAt(idx);
        mPages[PAGE_RIDE] = ridePage();
        mPages[PAGE_RIDE].setVisibility(mPage == PAGE_RIDE ? View.VISIBLE : View.GONE);
        parent.addView(mPages[PAGE_RIDE], idx);
      });
    }
    renderMaps();
    IslandPackManager.get(this).addListener(mPackListener);
    IslandPackManager.get(this).refreshManifest(BuildConfig.MOTO_MAPS_LATEST);
    MotoLinkServer.get(this).setListener(this::renderPhoneLink);
    mHandler.post(mStatusTick);
  }

  @Override
  protected void onPause()
  {
    super.onPause();
    MotoVoices.setListener(null);
    MotoLinkServer.get(this).setListener(null);
    MotoLinkServer.get(this).clearPairingNotice();
    mHandler.removeCallbacks(mStatusTick);
    IslandPackManager.get(this).removeListener(mPackListener);
    mHandler.removeCallbacks(mRenderMaps);
    mMapsPending = false;
  }

  /// Progress comes in many small steps; one redraw for each burst is enough.
  private void renderMapsSoon()
  {
    if (mMapsPending)
      return;
    mMapsPending = true;
    mHandler.postDelayed(mRenderMaps, 300L);
  }

  @Override
  public void onVoicesChanged()
  {
    if (mTestTts != null)
      mTestTts.reload();
    renderVoices();
  }

  /// Voice page: guidance voice left, voice input right; both lists scroll inside their card.
  @NonNull
  private View voicePage()
  {
    LinearLayout page = new LinearLayout(this);
    page.setOrientation(LinearLayout.HORIZONTAL);
    page.setPadding(0, dp(4), 0, dp(10));

    TextView test = button(MotoI18n.t("▶ Test"), false, v -> {
      if (MotoVoices.selected(this) == null)
        Toast.makeText(this, MotoI18n.t("Download a voice first"), Toast.LENGTH_SHORT).show();
      else
      {
        if (mTestTts == null)
          mTestTts = new MotoTtsController(this);
        mTestTts.stopSpeaking();
        String sample = MotoNavSpeech.format(
            this, "In 0.2 kilometers, Turn right onto Jl. Cihampelas. Then You have arrived at your destination.");
        if (!sample.isEmpty())
          mTestTts.speak(sample);
      }
    });
    mVoiceList = column();
    page.addView(listCard(MotoI18n.t("Guidance voice"), test, mVoiceList), cardParams());

    mAsrSwitch = new SwitchCompat(this);
    MotoColors.styleSwitch(mAsrSwitch, mColors);
    mAsrSwitch.setScaleX(1.25f);
    mAsrSwitch.setScaleY(1.25f);
    mAsrList = column();
    page.addView(listCard(MotoI18n.t("Voice commands"), mAsrSwitch, mAsrList), cardParams());
    return page;
  }

  /// Ride/Drive page: ignition card left (rooted) + road card right (all flavors).
  @NonNull
  private View ridePage()
  {
    boolean isRootedVersion = BuildConfig.MOTO_ROOTED;
    LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setPadding(0, dp(4), 0, dp(10));
    if (isRootedVersion)
    {
      LinearLayout l = column();
      l.addView(ignitionCard());
      /// info if actions is disabled because root is not granted
      TextView notGrantedInfo = text(MotoI18n.t("Root access required. Grant permission to enable disabled features."),
                                     14, false, mColors.warn);
      notGrantedInfo.setPadding(dp(4), dp(4), dp(4), 0);
      notGrantedInfo.setVisibility(View.GONE);
      l.addView(notGrantedInfo);

      MotoRoot.check(granted -> {
        if (!isFinishing() && !isDestroyed())
          notGrantedInfo.setVisibility(granted ? View.GONE : View.VISIBLE);
      });
      row.addView(l, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    }

    LinearLayout r = column();
    r.addView(roadCard());
    row.addView(r, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    ScrollView scroll = new ScrollView(this);
    scroll.setVerticalScrollBarEnabled(false);
    scroll.addView(row);
    return scroll;
  }

  /// A full-height half of the page.
  @NonNull
  private LinearLayout.LayoutParams cardParams()
  {
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, MATCH, 1f);
    lp.setMargins(dp(4), dp(4), dp(4), 0);
    return lp;
  }

  private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;

  @NonNull
  private View listCard(@NonNull String title, @NonNull View action, @NonNull LinearLayout list)
  {
    LinearLayout card = bareCard();
    LinearLayout capRow = new LinearLayout(this);
    capRow.setGravity(Gravity.CENTER_VERTICAL);
    capRow.setMinimumHeight(dp(48));
    capRow.addView(caption(title), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    LinearLayout.LayoutParams alp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    alp.rightMargin = action instanceof SwitchCompat ? dp(8) : 0;
    capRow.addView(action, alp);
    card.addView(capRow);
    ScrollView scroll = new ScrollView(this);
    scroll.setVerticalScrollBarEnabled(false);
    // Fades into the card where more rows follow.
    scroll.setVerticalFadingEdgeEnabled(true);
    scroll.setFadingEdgeLength(dp(40));
    scroll.addView(list);
    card.addView(scroll, new LinearLayout.LayoutParams(MATCH, 0, 1f));
    return card;
  }

  /// A list row; the one in use sits on a tint without dividers around it.
  @NonNull
  private View listRow(@NonNull LinearLayout list, @NonNull String title, @NonNull String sub, @NonNull View action,
                       boolean current)
  {
    View row = addSetupRow(list, title, sub, mColors.textDim, action);
    if (current)
    {
      int before = list.getChildCount() - 2;
      if (before >= 0 && "div".equals(list.getChildAt(before).getTag()))
        list.removeViewAt(before);
      row.setTag("cur");
      row.setBackground(MotoColors.rounded(mColors.surfaceHigh, dp(12)));
      row.setPadding(dp(12), dp(2), dp(12), dp(2));
    }
    return row;
  }

  @NonNull
  private View actionFor(int progress, boolean selected, boolean installed, @NonNull String size, @NonNull Runnable use,
                         @NonNull Runnable download)
  {
    if (progress >= 0)
      return text(MotoI18n.t("Downloading ") + progress + "%", 16, true, mColors.textDim);
    if (selected)
      return text(MotoI18n.t("In use"), 16, true, mColors.ok);
    if (installed)
      return button(MotoI18n.t("Use"), false, v -> use.run());
    TextView btn = button(MotoI18n.t("Download · ") + size, false, v -> download.run());
    btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, MotoUiScale.sp(this, 13));
    btn.setPadding(dp(12), dp(8), dp(12), dp(8));
    return btn;
  }

  private void confirmDelete(@NonNull View row, @NonNull String what, @NonNull Runnable delete)
  {
    row.setOnLongClickListener(x -> {
      new android.app.AlertDialog.Builder(this)
          .setMessage(MotoI18n.t("Delete ") + what + "?")
          .setPositiveButton(MotoI18n.t("Delete"), (d, w) -> delete.run())
          .setNegativeButton(MotoI18n.t("Cancel"), null)
          .show();
      return true;
    });
  }

  private void renderVoices()
  {
    renderSetup();
    if (mVoiceList == null)
      return;
    mVoiceList.removeAllViews();
    MotoVoices.Voice selected = MotoVoices.selected(this);
    for (MotoVoices.Voice v : MotoVoices.CATALOG)
    {
      boolean installed = MotoVoices.isInstalled(this, v);
      int progress = MotoVoices.progress(v);
      View row = listRow(mVoiceList, v.name, MotoI18n.t(v.description),
                         actionFor(progress, v == selected, installed, "63 MB",
                                   () -> MotoVoices.select(this, v), () -> MotoVoices.download(this, v)),
                         v == selected);
      if (installed && progress < 0)
        confirmDelete(row, "the " + v.name + " voice", () -> MotoVoices.delete(this, v));
    }
    addSetupRow(mVoiceList, MotoI18n.t("Speed"), "", mColors.textDim, speedStepper());
    SwitchCompat streets = new SwitchCompat(this);
    MotoColors.styleSwitch(streets, mColors);
    streets.setChecked(getSharedPreferences("moto", MODE_PRIVATE).getBoolean("tts_announce_streets", true));
    streets.setScaleX(1.25f);
    streets.setScaleY(1.25f);
    streets.setOnCheckedChangeListener((b, on) -> {
      getSharedPreferences("moto", MODE_PRIVATE).edit().putBoolean("tts_announce_streets", on).apply();
      MotoConfig.TTS.setAnnounceStreets(on);
    });
    addSetupRow(mVoiceList, MotoI18n.t("Street names"), MotoI18n.t("Read with each turn"), mColors.textDim, streets)
        .setOnClickListener(v -> streets.toggle());
  }

  @NonNull
  private View speedStepper()
  {
    return stepper(() -> String.format(Locale.ENGLISH, "%.2f×", MotoVoices.speed(this)), dir -> {
      float speed = Math.round((MotoVoices.speed(this) + dir * 0.1f) * 10) / 10f;
      MotoVoices.setSpeed(this, Math.max(0.7f, Math.min(1.5f, speed)));
    });
  }

  private interface Label
  {
    @NonNull
    String get();
  }

  private interface Step
  {
    void apply(int dir);
  }

  /// − value +, with 48 dp round buttons.
  @NonNull
  private View stepper(@NonNull Label label, @NonNull Step onStep)
  {
    LinearLayout step = new LinearLayout(this);
    step.setGravity(Gravity.CENTER_VERTICAL);
    TextView value = text(label.get(), 18, true, mColors.text);
    value.setGravity(Gravity.CENTER);
    for (int i = 0; i < 2; i++)
    {
      int dir = i == 0 ? -1 : 1;
      TextView b = text(i == 0 ? "−" : "+", 24, true, mColors.text);
      b.setGravity(Gravity.CENTER);
      b.setBackground(MotoColors.oval(mColors.surfaceHigh));
      b.setOnClickListener(v -> {
        onStep.apply(dir);
        value.setText(label.get());
      });
      if (i == 1)
        step.addView(value, new LinearLayout.LayoutParams(dp(62), ViewGroup.LayoutParams.WRAP_CONTENT));
      step.addView(b, new LinearLayout.LayoutParams(dp(48), dp(48)));
    }
    return step;
  }

  private void renderVoiceCommands()
  {
    if (mAsrList == null)
      return;
    boolean available = MotoVoice.available(this);
    boolean on = available && MotoSetup.isOn(this, MotoSetup.Feature.VOICE_COMMANDS);
    mAsrSwitch.setOnCheckedChangeListener(null);
    mAsrSwitch.setEnabled(available);
    mAsrSwitch.setChecked(on);
    mAsrSwitch.setOnCheckedChangeListener((b, checked) -> toggleFeature(b, MotoSetup.Feature.VOICE_COMMANDS, checked));
    mAsrList.removeAllViews();
    mAsrList.setAlpha(on ? 1f : 0.45f);
    if (!available)
      mAsrList.addView(
          text(MotoI18n.t("No voice input on this device. Voice commands stay off."), 15, false, mColors.bad));
    listRow(mAsrList, MotoI18n.t("Language"), MotoI18n.t("You speak"), languageToggle(), false);
    if (Build.VERSION.SDK_INT >= 29 && !BuildConfig.MOTO_CAR)
      addFeatureRow(mAsrList, MotoSetup.Feature.INTERCOM, MotoI18n.t("Intercom redial starts voice"),
                    MotoI18n.t("Redial listens instead of calling"));
    listRow(mAsrList, MotoI18n.t("Try it"), MotoI18n.t("Say \u201Cgo to home\u201D or \u201Copen Spotify\u201D"),
            button(MotoI18n.t("Test"), false, v -> tryVoice()), false);
  }

  @NonNull
  private View languageToggle()
  {
    LinearLayout row = new LinearLayout(this);
    row.setPadding(dp(4), dp(4), dp(4), dp(4));
    row.setBackground(MotoColors.rounded(mColors.surfaceHigh, dp(16)));
    String current = MotoVoice.language(this);
    for (String[] l : MotoVoice.LANGUAGES)
    {
      boolean on = l[0].equals(current);
      TextView t = text(l[1], 14, true, on ? mColors.onAccent : mColors.text);
      t.setGravity(Gravity.CENTER);
      t.setPadding(dp(12), 0, dp(12), 0);
      t.setBackground(on ? MotoColors.rounded(mColors.accent, dp(12)) : null);
      t.setOnClickListener(v -> {
        MotoVoice.setLanguage(this, l[0]);
        renderVoiceCommands();
      });
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
      lp.leftMargin = row.getChildCount() > 0 ? dp(4) : 0;
      row.addView(t, lp);
    }
    return row;
  }

  private void tryVoice()
  {
    Intent intent = MotoVoice.recognizerIntent(this);
    try
    {
      mTryVoice.launch(intent);
    }
    catch (RuntimeException e)
    {
      Toast.makeText(this, MotoI18n.t("No voice input on this device"), Toast.LENGTH_SHORT).show();
    }
  }

  @NonNull
  private View themeCard()
  {
    LinearLayout card = bareCard();
    card.addView(caption(MotoI18n.t("Theme")));
    mThemeRow = new LinearLayout(this);
    mThemeRow.setPadding(dp(4), dp(4), dp(4), dp(4));
    mThemeRow.setBackground(MotoColors.rounded(mColors.surfaceHigh, dp(16)));
    LinearLayout.LayoutParams lp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    lp.topMargin = dp(8);
    card.addView(mThemeRow, lp);
    mThemeHint = text("", 14, false, mColors.textDim);
    mThemeHint.setPadding(dp(2), dp(6), 0, dp(4));
    card.addView(mThemeHint);
    card.addView(caption(MotoI18n.t("App language")));
    card.addView(appLanguageRow());
    addSwitchRow(card, MotoI18n.t("Falling petals"), MotoI18n.t("Over your own splash"), MotoSplash.petals(this),
                 on -> MotoSplash.setPetals(this, on));
    return card;
  }

  @NonNull
  private View appLanguageRow()
  {
    LinearLayout row = new LinearLayout(this);
    row.setPadding(dp(4), dp(4), dp(4), dp(4));
    row.setBackground(MotoColors.rounded(mColors.surfaceHigh, dp(16)));
    boolean indonesian = MotoI18n.isIndonesian();
    String[][] langs = {{"en", "English"}, {"id", "Indonesia"}};
    for (String[] l : langs)
    {
      boolean on = (l[0].equals("id")) == indonesian;
      TextView t = text(l[1], 16, true, on ? mColors.onAccent : mColors.text);
      t.setGravity(Gravity.CENTER);
      t.setBackground(on ? MotoColors.rounded(mColors.accent, dp(12)) : null);
      t.setOnClickListener(v -> {
        if (on)
          return;
        MotoI18n.setIndonesian(this, l[0].equals("id"));
        restartApp();
      });
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(40), 1f);
      lp.leftMargin = row.getChildCount() > 0 ? dp(4) : 0;
      row.addView(t, lp);
    }
    LinearLayout.LayoutParams rlp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    rlp.topMargin = dp(8);
    row.setLayoutParams(rlp);
    return row;
  }

  /// Every text is built at start, so a new language needs a fresh process.
  private void restartApp()
  {
    Toast.makeText(this, MotoI18n.t("Restarts the app"), Toast.LENGTH_SHORT).show();
    Intent launch = getPackageManager().getLaunchIntentForPackage(getPackageName());
    if (launch == null)
      return;
    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
    new Handler(Looper.getMainLooper()).postDelayed(() -> {
      startActivity(launch);
      Runtime.getRuntime().exit(0);
    }, 400L);
  }

  private void renderTheme()
  {
    mThemeRow.removeAllViews();
    String current = getSharedPreferences("moto", Context.MODE_PRIVATE).getString("forced_theme", "auto");
    String[][] modes = {{"auto", MotoI18n.t("Auto")}, {"light", MotoI18n.t("Light")}, {"dark", MotoI18n.t("Dark")}};
    for (String[] m : modes)
    {
      boolean on = m[0].equals(current);
      TextView t = text(m[1], 16, true, on ? mColors.onAccent : mColors.text);
      t.setGravity(Gravity.CENTER);
      t.setBackground(on ? MotoColors.rounded(mColors.accent, dp(12)) : null);
      t.setOnClickListener(v -> {
        String chosen = m[0];
        getSharedPreferences("moto", Context.MODE_PRIVATE).edit().putString("forced_theme", chosen).apply();
        boolean wantDark;
        if ("dark".equals(chosen))
          wantDark = true;
        else if ("light".equals(chosen))
          wantDark = false;
        else
        {
          double[] ll = MotoThemeSwitcher.resolveThemeLocation(this);
          wantDark = !SolarCalculator.isDayTime(ll[0], ll[1], System.currentTimeMillis() / 1000L);
        }
        MotoThemeSwitcher.setMotoDark(wantDark);
        MotoBar.syncTheme();
        if (mColors.dark != wantDark)
        {
          getIntent().putExtra("settings_page", mPage);
          recreate();
          return;
        }
        renderTheme();
      });
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(40), 1f);
      lp.leftMargin = mThemeRow.getChildCount() > 0 ? dp(4) : 0;
      mThemeRow.addView(t, lp);
    }
    mThemeHint.setText(current.equals("auto")
                           ? MotoI18n.t("Auto: light sensor · now ") + MotoI18n.t(mColors.dark ? "Dark" : "Light")
                           : MotoI18n.t("Always ") + MotoI18n.t(current.equals("dark") ? "Dark" : "Light"));
  }

  @NonNull
  private View ignitionCard()
  {
    LinearLayout card = bareCard();

    card.addView(caption(MotoI18n.t("Ignition")));
    View ignitionRow =
        addSwitchRow(card, MotoI18n.t("Follow the ignition"), MotoI18n.t("Wakes and sleeps with the charger"),
                     MotoIgnitionService.isEnabled(this), on -> MotoIgnitionService.setEnabled(this, on));
    View autoOffRow =
        addSwitchRow(card, MotoI18n.t("Power off when parked"), MotoI18n.t("After unplugged for"),
                     MotoIgnitionService.isAutoOffEnabled(this), on -> MotoIgnitionService.setAutoOffEnabled(this, on));

    setRowEnabled(ignitionRow, false, null);
    setRowEnabled(autoOffRow, false, null);

    int step = MotoIgnitionService.AUTO_OFF_STEP_HOURS;
    View autoOffHoursRow = addSetupRow(
        card, MotoI18n.t("Off after"), "", mColors.textDim,
        stepper(()
                    -> MotoIgnitionService.autoOffHours(this) + " h",
                dir -> MotoIgnitionService.setAutoOffHours(this, MotoIgnitionService.autoOffHours(this) + dir * step)));

    setRowEnabled(autoOffHoursRow, false, null);

    MotoRoot.check(granted -> {
      if (!isFinishing() && !isDestroyed())
      {
        setRowEnabled(ignitionRow, granted, v -> toggleChildSwitch(ignitionRow));
        setRowEnabled(autoOffRow, granted, v -> toggleChildSwitch(autoOffRow));
        setRowEnabled(autoOffHoursRow, granted, null);
      }
    });

    return card;
  }

  @NonNull
  private View roadCard()
  {
    boolean isRootedApp = BuildConfig.MOTO_ROOTED;
    LinearLayout card = bareCard();
    SharedPreferences prefs = getSharedPreferences("moto", MODE_PRIVATE);

    card.addView(caption(MotoI18n.t("On the road")));
    addSwitchRow(card, MotoI18n.t("Disable search while riding"),
                 MotoI18n.t("Use voice input instead of typing while moving"),
                 isSearchDisabledWhileRiding(this), on -> {
                   prefs.edit().putBoolean(KEY_DISABLE_SEARCH_MOVING, on).apply();
                   MotoBar.refreshSearchLock();
                 });

    if (isRootedApp)
    {
      // System pop-ups cover the map; RYDNEX shows the same notifications in its own banner. Needs root.
      View popups =
          addSwitchRow(card, MotoI18n.t("Hide system pop-ups"), MotoI18n.t("Keeps Android pop-ups off the map"),
                       prefs.getBoolean("hide_popups", false), on -> {
                         prefs.edit().putBoolean("hide_popups", on).apply();
                         MotoRoot.setHeadsUpEnabled(on);
                       });

      setRowEnabled(popups, false, null);
      MotoRoot.check(granted -> {
        if (!isFinishing() && !isDestroyed())
          setRowEnabled(popups, granted, v -> toggleChildSwitch(popups));
      });
    }

    return card;
  }

  @NonNull
  private View addSwitchRow(@NonNull LinearLayout card, @NonNull String title, @NonNull String sub, boolean value,
                            @NonNull BoolSink sink)
  {
    SwitchCompat sw = new SwitchCompat(this);
    MotoColors.styleSwitch(sw, mColors);
    sw.setChecked(value);
    sw.setScaleX(1.25f);
    sw.setScaleY(1.25f);

    sw.setOnCheckedChangeListener((b, on) -> sink.set(on));
    View row = addSetupRow(card, title, sub, mColors.textDim, sw);

    row.setOnClickListener(v -> sw.toggle());
    return row;
  }

  @NonNull
  private ImageView infoButton(@NonNull String title, @NonNull String body)
  {
    ImageView info = new ImageView(this);
    info.setImageResource(id.moto.nav.R.drawable.ic_moto_info);
    info.setColorFilter(mColors.textDim);
    info.setPadding(dp(12), dp(12), dp(12), dp(12));
    info.setContentDescription(MotoI18n.t("More"));
    info.setOnClickListener(v -> sheet(title, body, new String[0], "", () -> {}));
    return info;
  }

  /// Left: World map and the Indonesia islands (tap one for its parts). Right: map look and storage.
  @NonNull
  private View mapsPage()
  {
    LinearLayout page = new LinearLayout(this);
    page.setPadding(0, dp(4), 0, dp(10));

    LinearLayout card = bareCard();
    LinearLayout capRow = new LinearLayout(this);
    capRow.setGravity(Gravity.CENTER_VERTICAL);
    capRow.setMinimumHeight(dp(48));
    mMapsBack = iconButton(id.moto.nav.R.drawable.ic_moto_back, false, v -> {
      renderMaps();
    });
    LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(44), dp(44));
    blp.rightMargin = dp(10);
    capRow.addView(mMapsBack, blp);
    mMapsCaption = caption("");
    capRow.addView(mMapsCaption, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    mUpdateAll = button(MotoI18n.t("Update all"), false, v -> {
      IslandPackManager.get(this).updateAll();
    });
    capRow.addView(mUpdateAll);
    card.addView(capRow);
    mMapsList = column();
    ScrollView scroll = new ScrollView(this);
    scroll.setVerticalScrollBarEnabled(false);
    scroll.setVerticalFadingEdgeEnabled(true);
    scroll.setFadingEdgeLength(dp(40));
    scroll.addView(mMapsList);
    card.addView(scroll, new LinearLayout.LayoutParams(MATCH, 0, 1f));
    page.addView(card, cardParams());

    LinearLayout look = bareCard();
    look.addView(caption(MotoI18n.t("Map look")));
    SharedPreferences lightPrefs = getSharedPreferences("moto", MODE_PRIVATE);
    addSwitchRow(look, MotoI18n.t("Light map"), MotoI18n.t("No 3D buildings, cooler phone"),
                 lightPrefs.getBoolean("light_map", false), on -> lightPrefs.edit().putBoolean("light_map", on).apply());
    SharedPreferences prefs = getSharedPreferences("moto", MODE_PRIVATE);
    addSwitchRow(look, MotoI18n.t("Auto update"), MotoI18n.t("Over Wi-Fi only"), isMapsAutoUpdate(this),
                 on -> prefs.edit().putBoolean(KEY_MAPS_AUTO_UPDATE, on).apply());
    mStorage = (TextView) ((ViewGroup) ((ViewGroup) addSetupRow(look, MotoI18n.t("Storage"), " ", mColors.textDim,
                                                                text("", 16, false, 0)))
                               .getChildAt(0))
                   .getChildAt(1);
    TextView note = text(MotoI18n.t("Maps work offline; nothing is sent while riding."), 14, false, mColors.textDim);
    note.setPadding(0, dp(6), 0, dp(4));
    look.addView(note);
    LinearLayout right = column();
    right.addView(look);
    page.addView(right, cardParams());
    return page;
  }

  @NonNull
  private View storagePage()
  {
    ScrollView scroll = new ScrollView(this);
    scroll.setVerticalScrollBarEnabled(false);
    scroll.setFillViewport(true);
    scroll.setLayoutParams(new android.widget.FrameLayout.LayoutParams(MATCH, MATCH));
    LinearLayout col = column();
    col.setPadding(0, dp(4), 0, dp(12));
    col.addView(storageCard());
    mFoldersCard = bareCard();
    col.addView(mFoldersCard);
    renderFolders();
    refreshStorage();
    scroll.addView(col, new ViewGroup.LayoutParams(MATCH, ViewGroup.LayoutParams.WRAP_CONTENT));
    return scroll;
  }

  private int tileBg()
  {
    return mColors.dark ? 0xFF171E2B : 0xFFEFF2F6;
  }

  @NonNull
  private LinearLayout storageCard()
  {
    LinearLayout card = bareCard();

    LinearLayout head = new LinearLayout(this);
    head.setOrientation(LinearLayout.HORIZONTAL);
    head.setGravity(Gravity.CENTER_VERTICAL);

    LinearLayout headLeft = new LinearLayout(this);
    headLeft.setOrientation(LinearLayout.HORIZONTAL);
    headLeft.setGravity(Gravity.CENTER_VERTICAL);
    TextView cap = caption(MotoI18n.t("Storage"));
    cap.setPadding(0, 0, dp(10), 0);
    headLeft.addView(cap);
    mStorageTotal = text("…", 18, true, mColors.text);
    headLeft.addView(mStorageTotal);
    mStorageFree = text("", 12, true, mColors.textDim);
    mStorageFree.setSingleLine(true);
    mStorageFree.setPadding(dp(10), dp(4), dp(10), dp(4));
    mStorageFree.setBackground(MotoColors.rounded(tileBg(), dp(12)));
    mStorageFree.setVisibility(View.GONE);
    LinearLayout.LayoutParams freeLp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    freeLp.leftMargin = dp(8);
    headLeft.addView(mStorageFree, freeLp);
    head.addView(headLeft, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

    LinearLayout clearPill = new LinearLayout(this);
    clearPill.setOrientation(LinearLayout.HORIZONTAL);
    clearPill.setGravity(Gravity.CENTER_VERTICAL);
    clearPill.setMinimumHeight(dp(48));
    clearPill.setPadding(dp(18), 0, dp(20), 0);
    clearPill.setBackground(MotoColors.rounded(mColors.surfaceHigh, dp(24)));
    ImageView trash = new ImageView(this);
    trash.setImageResource(id.moto.nav.R.drawable.ic_delete);
    trash.setColorFilter(mColors.text);
    LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(dp(16), dp(16));
    trLp.rightMargin = dp(6);
    clearPill.addView(trash, trLp);
    TextView clearLbl = text(MotoI18n.t("Clear temp cache"), 14, true, mColors.text);
    clearLbl.setSingleLine(true);
    clearPill.addView(clearLbl);
    clearPill.setOnClickListener(v -> confirmClearCache());
    head.addView(clearPill, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)));
    card.addView(head);

    LinearLayout bar = new LinearLayout(this);
    bar.setOrientation(LinearLayout.HORIZONTAL);
    bar.setBackground(MotoColors.rounded(mColors.surfaceHigh, dp(4)));
    bar.setClipToOutline(true);
    LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(MATCH, dp(8));
    barLp.setMargins(0, dp(10), 0, dp(10));
    mSegMaps = segmentView(mColors.accent);
    mSegVoices = segmentView(0xFF3DDC84);
    mSegTripsMaint = segmentView(mColors.warn);
    mSegCache = segmentView(0xFF64748B);
    bar.addView(mSegMaps, new LinearLayout.LayoutParams(0, MATCH, 1f));
    bar.addView(mSegVoices, new LinearLayout.LayoutParams(0, MATCH, 0f));
    bar.addView(mSegTripsMaint, new LinearLayout.LayoutParams(0, MATCH, 0f));
    bar.addView(mSegCache, new LinearLayout.LayoutParams(0, MATCH, 0f));
    card.addView(bar, barLp);

    LinearLayout metricsRow = new LinearLayout(this);
    metricsRow.setOrientation(LinearLayout.HORIZONTAL);
    mStorageMaps = metricTile(metricsRow, MotoI18n.t("Maps"), mColors.accent, 0);
    mStorageVoices = metricTile(metricsRow, MotoI18n.t("Voices"), 0xFF3DDC84, 1);
    mStorageTripsMaint = metricTile(metricsRow, MotoI18n.t("Trips & logs"), mColors.warn, 2);
    mStorageCache = metricTile(metricsRow, MotoI18n.t("Temp cache"), 0xFF64748B, 3);
    card.addView(metricsRow);
    return card;
  }

  @NonNull
  private View segmentView(int color)
  {
    View v = new View(this);
    v.setBackgroundColor(color);
    return v;
  }

  @NonNull
  private TextView metricTile(@NonNull LinearLayout row, @NonNull String label, int dotColor, int index)
  {
    LinearLayout tile = new LinearLayout(this);
    tile.setOrientation(LinearLayout.VERTICAL);
    tile.setBackground(MotoColors.rounded(tileBg(), dp(12)));
    tile.setPadding(dp(10), dp(8), dp(10), dp(8));

    LinearLayout top = new LinearLayout(this);
    top.setOrientation(LinearLayout.HORIZONTAL);
    top.setGravity(Gravity.CENTER_VERTICAL);
    View dot = new View(this);
    dot.setBackground(MotoColors.oval(dotColor));
    LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(8), dp(8));
    dotLp.rightMargin = dp(6);
    top.addView(dot, dotLp);
    TextView lbl = text(label, 12, false, mColors.textDim);
    lbl.setSingleLine(false);
    lbl.setMaxLines(2);
    lbl.setEllipsize(TextUtils.TruncateAt.END);
    top.addView(lbl);
    tile.addView(top);

    TextView val = text("…", 15, true, mColors.text);
    val.setSingleLine(true);
    val.setPadding(0, dp(2), 0, 0);
    tile.addView(val);

    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    if (index > 0)
      lp.leftMargin = dp(8);
    row.addView(tile, lp);
    return val;
  }

  private void refreshStorage()
  {
    MotoStorage.request(this, this::applyStorageSnapshot);
  }

  private void applyStorageSnapshot(@NonNull MotoStorage.Snapshot s)
  {
    if (isFinishing() || isDestroyed() || mStorageMaps == null)
      return;
    mSnapshot = s;
    renderFolders();
    long tripsMaint = s.trips + s.maintenance;
    mStorageMaps.setText(MotoStorage.format(s.maps));
    mStorageVoices.setText(MotoStorage.format(s.voices));
    mStorageTripsMaint.setText(MotoStorage.format(tripsMaint));
    mStorageCache.setText(MotoStorage.format(s.cache));
    mStorageTotal.setText(MotoStorage.format(s.total));
    if (mStorageFree != null)
    {
      if (s.freeBytes > 0)
      {
        mStorageFree.setText(String.format(Locale.ENGLISH, "%.1f GB", s.freeBytes / 1e9) + MotoI18n.t(" free"));
        mStorageFree.setVisibility(View.VISIBLE);
      }
      else
      {
        mStorageFree.setVisibility(View.GONE);
      }
    }

    long sum = s.maps + s.voices + tripsMaint + s.cache;
    setSegWeight(mSegMaps, segWeight(s.maps, sum, true));
    setSegWeight(mSegVoices, segWeight(s.voices, sum, false));
    setSegWeight(mSegTripsMaint, segWeight(tripsMaint, sum, false));
    setSegWeight(mSegCache, segWeight(s.cache, sum, false));
  }

  private static float segWeight(long bytes, long sum, boolean fallback)
  {
    if (sum <= 0)
      return fallback ? 1f : 0f;
    if (bytes <= 0)
      return 0f;
    return Math.max(0.03f, (float) bytes / sum);
  }

  private void setSegWeight(@NonNull View seg, float weight)
  {
    LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) seg.getLayoutParams();
    lp.weight = weight;
    seg.setLayoutParams(lp);
  }

  // ------------------------------------------------------- data folders

  @Nullable private LinearLayout mFoldersCard;
  @Nullable private MotoStorage.Snapshot mSnapshot;
  private final java.util.EnumMap<MotoDataFolders.Category, Integer> mMigrating =
      new java.util.EnumMap<>(MotoDataFolders.Category.class);
  @Nullable private MotoDataFolders.Category mPickingFolderCategory;
  @Nullable private android.app.Dialog mFolderDialog;
  private final ActivityResultLauncher<android.net.Uri> mFolderPicker =
      registerForActivityResult(new ActivityResultContracts.OpenDocumentTree(), this::onFolderPicked);

  @NonNull
  private String folderLabel(@NonNull MotoDataFolders.Category cat)
  {
    switch (cat)
    {
    case MAPS: return MotoI18n.t("Maps");
    case VOICES: return MotoI18n.t("Voices");
    case TRIPS: return MotoI18n.t("Trips");
    case PLACES: return MotoI18n.t("Places");
    case PLANS: return MotoI18n.t("Trip plans");
    default: return MotoI18n.t("Maintenance");
    }
  }

  private void requestStorageAccess()
  {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !android.os.Environment.isExternalStorageManager())
    {
      mAwaitingPersistentData = true;
      Intent intent = new Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                 android.net.Uri.parse("package:" + getPackageName()));
      try
      {
        startActivity(intent);
      }
      catch (android.content.ActivityNotFoundException e)
      {
        startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
      }
      return;
    }
    // Before Android 11 the storage permission is granted at install; just refresh.
    onStorageAccessChanged();
  }

  private void onStorageAccessChanged()
  {
    MotoStorage.invalidate();
    refreshStorage();
    renderFolders();
  }

  /// The right-hand card: header with the access button/chip and one row per data category.
  private void renderFolders()
  {
    LinearLayout card = mFoldersCard;
    if (card == null)
      return;
    card.removeAllViews();
    boolean enabled = MotoDataFolders.enabled(this);

    LinearLayout head = new LinearLayout(this);
    head.setOrientation(LinearLayout.HORIZONTAL);
    head.setGravity(Gravity.CENTER_VERTICAL);
    head.setMinimumHeight(dp(44));
    LinearLayout headLeft = column();
    headLeft.setPadding(0, 0, dp(8), 0);
    TextView cap = caption(MotoI18n.t("Data folder locations"));
    cap.setPadding(0, 0, 0, 0);
    cap.setSingleLine(false);
    cap.setMaxLines(2);
    headLeft.addView(cap);
    TextView sub = text(MotoI18n.t("Files stay in internal app storage until you move a category."), 12, false,
                        mColors.textDim);
    sub.setEllipsize(null);
    sub.setPadding(0, dp(2), 0, 0);
    headLeft.addView(sub);
    head.addView(headLeft, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    if (enabled)
    {
      TextView chip = text("\u25CF " + MotoI18n.t("Storage access active"), 12, true,
                           mColors.dark ? 0xFF4ADE80 : 0xFF166534);
      chip.setSingleLine(true);
      chip.setPadding(dp(12), dp(6), dp(12), dp(6));
      chip.setBackground(MotoColors.rounded(mColors.dark ? 0xFF0F291E : 0xFFDCFCE7, dp(20)));
      head.addView(chip);
    }
    else
    {
      TextView allow = button(MotoI18n.t("Allow storage access"), true, v -> requestStorageAccess());
      head.addView(allow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)));
    }
    card.addView(head);
    if (!enabled)
    {
      LinearLayout callout = new LinearLayout(this);
      callout.setOrientation(LinearLayout.HORIZONTAL);
      callout.setGravity(Gravity.CENTER_VERTICAL);
      callout.setBackground(MotoColors.rounded(tileBg(), dp(12)));
      callout.setPadding(dp(12), dp(8), dp(12), dp(8));
      ImageView infoIc = new ImageView(this);
      infoIc.setImageResource(id.moto.nav.R.drawable.ic_moto_info);
      infoIc.setColorFilter(mColors.textDim);
      LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(dp(16), dp(16));
      icLp.rightMargin = dp(8);
      callout.addView(infoIc, icLp);
      TextView hint =
          text(MotoI18n.t("Allow storage access above to move data folders outside the app or to an SD card."), 12,
               false, mColors.textDim);
      hint.setEllipsize(null);
      callout.addView(hint, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
      LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(MATCH, ViewGroup.LayoutParams.WRAP_CONTENT);
      cLp.topMargin = dp(8);
      cLp.bottomMargin = dp(4);
      card.addView(callout, cLp);
    }

    MotoStorage.Snapshot snap = mSnapshot;
    if (snap == null)
    {
      card.addView(text("\u2026", 15, false, mColors.textDim));
      return;
    }
    for (MotoDataFolders.Category cat : MotoDataFolders.Category.values())
    {
      MotoStorage.CategoryInfo info = snap.categories.get(cat);
      if (info == null)
        continue;
      View div = new View(this);
      div.setBackgroundColor(mColors.surfaceHigh);
      card.addView(div, new LinearLayout.LayoutParams(MATCH, Math.max(1, dp(1))));
      card.addView(folderRow(cat, info));
    }
  }

  private int folderIconRes(@NonNull MotoDataFolders.Category cat)
  {
    switch (cat)
    {
    case MAPS: return id.moto.nav.R.drawable.ic_moto_navigate;
    case VOICES: return id.moto.nav.R.drawable.ic_moto_volume;
    case TRIPS: return id.moto.nav.R.drawable.ic_moto_route;
    case PLACES: return id.moto.nav.R.drawable.ic_moto_star;
    case PLANS: return id.moto.nav.R.drawable.ic_moto_flag;
    default: return id.moto.nav.R.drawable.ic_moto_wrench;
    }
  }

  private int folderIconTint(@NonNull MotoDataFolders.Category cat)
  {
    switch (cat)
    {
    case MAPS: return mColors.accent;
    case VOICES: return 0xFF10B981;
    case TRIPS: return 0xFFF59E0B;
    case PLACES: return 0xFF3B82F6;
    case PLANS: return 0xFF8B5CF6;
    default: return 0xFFEC4899;
    }
  }

  @NonNull
  private ImageView folderIconView(@NonNull MotoDataFolders.Category cat)
  {
    ImageView ic = new ImageView(this);
    ic.setImageResource(folderIconRes(cat));
    ic.setColorFilter(folderIconTint(cat));
    ic.setPadding(dp(9), dp(9), dp(9), dp(9));
    ic.setBackground(MotoColors.rounded(mColors.dark ? 0x14FFFFFF : tileBg(), dp(12)));
    return ic;
  }

  @NonNull
  private TextView folderBadge(@NonNull MotoStorage.CategoryInfo info)
  {
    String label;
    int bg;
    int fg;
    if (info.unmounted)
    {
      label = MotoI18n.t("SD UNMOUNTED");
      bg = mColors.dark ? 0x26FF5252 : 0xFFFEE2E2;
      fg = mColors.bad;
    }
    else if (info.custom)
    {
      label = MotoI18n.t("CUSTOM");
      bg = mColors.dark ? 0x2E3B82F6 : 0xFFE0E7FF;
      fg = mColors.dark ? 0xFF93C5FD : 0xFF1E40AF;
    }
    else
    {
      label = MotoI18n.t("INTERNAL");
      bg = mColors.dark ? 0xFF1F252D : 0xFFE2E8F0;
      fg = mColors.dark ? 0xFF94A3B8 : 0xFF475569;
    }
    TextView b = text(label, 11, true, fg);
    b.setSingleLine(true);
    b.setPadding(dp(7), dp(2), dp(7), dp(2));
    b.setBackground(MotoColors.rounded(bg, dp(6)));
    return b;
  }

  @NonNull
  private View folderRow(@NonNull MotoDataFolders.Category cat, @NonNull MotoStorage.CategoryInfo info)
  {
    LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setMinimumHeight(dp(56));
    row.setPadding(0, dp(8), 0, dp(8));

    LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(dp(40), dp(40));
    icLp.rightMargin = dp(12);
    row.addView(folderIconView(cat), icLp);

    LinearLayout left = column();
    LinearLayout titleRow = new LinearLayout(this);
    titleRow.setOrientation(LinearLayout.HORIZONTAL);
    titleRow.setGravity(Gravity.CENTER_VERTICAL);
    TextView t1 = text(folderLabel(cat), 15, true, mColors.text);
    t1.setSingleLine(true);
    titleRow.addView(t1);
    LinearLayout.LayoutParams bLp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    bLp.leftMargin = dp(8);
    titleRow.addView(folderBadge(info), bLp);
    left.addView(titleRow);

    TextView t2 = text(info.displayPath, 12, false, info.unmounted ? mColors.bad : mColors.textDim);
    t2.setTypeface(Typeface.MONOSPACE);
    t2.setSingleLine(false);
    t2.setMaxLines(2);
    t2.setEllipsize(TextUtils.TruncateAt.MIDDLE);
    t2.setPadding(0, dp(2), 0, 0);
    left.addView(t2);

    Integer progress = mMigrating.get(cat);
    if (progress != null)
    {
      TextView st = text(MotoI18n.t("Moving folder\u2026") + " " + progress + "%", 12, true, mColors.accent);
      st.setPadding(0, dp(3), 0, 0);
      left.addView(st);
      android.widget.ProgressBar bar =
          new android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
      bar.setMax(100);
      bar.setProgress(progress);
      left.addView(bar, new LinearLayout.LayoutParams(MATCH, dp(8)));
    }
    else if (info.unmounted)
    {
      TextView st = text("\u26A0 " + MotoI18n.t("SD card folder unreadable \u2014 temporarily using internal app storage"),
                         12, false, mColors.warn);
      st.setEllipsize(null);
      st.setPadding(0, dp(3), 0, 0);
      left.addView(st);
    }
    row.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

    TextView sizeLbl = text(info.unmounted ? "\u2014" : MotoStorage.format(info.size), 14, true,
                            (!info.unmounted && info.size > 0) ? mColors.text : mColors.textDim);
    sizeLbl.setSingleLine(true);
    LinearLayout.LayoutParams sLp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    sLp.leftMargin = dp(8);
    sLp.rightMargin = dp(10);
    row.addView(sizeLbl, sLp);

    TextView act = button(MotoI18n.t("Actions"), false, v -> showDataFolderActionDialog(cat, info));
    act.setPadding(dp(22), 0, dp(22), 0);
    act.setMinWidth(dp(92));
    act.setBackground(MotoColors.rounded(mColors.surfaceHigh, dp(24)));
    act.setEnabled(progress == null);
    act.setAlpha(progress == null ? 1f : 0.4f);
    row.addView(act, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)));
    if (progress == null)
      row.setOnClickListener(v -> showDataFolderActionDialog(cat, info));
    return row;
  }

  private void showDataFolderActionDialog(@NonNull MotoDataFolders.Category cat, @NonNull MotoStorage.CategoryInfo info)
  {
    if (mFolderDialog != null)
      mFolderDialog.dismiss();
    android.app.Dialog dialog = new android.app.Dialog(this);
    mFolderDialog = dialog;
    LinearLayout box = column();
    box.setPadding(dp(22), dp(18), dp(22), dp(20));
    box.setBackground(MotoColors.rounded(mColors.card, dp(26)));

    LinearLayout head = new LinearLayout(this);
    head.setGravity(Gravity.CENTER_VERTICAL);
    LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(dp(40), dp(40));
    icLp.rightMargin = dp(12);
    head.addView(folderIconView(cat), icLp);
    LinearLayout titleCol = new LinearLayout(this);
    titleCol.setOrientation(LinearLayout.HORIZONTAL);
    titleCol.setGravity(Gravity.CENTER_VERTICAL);
    TextView title = text(folderLabel(cat), 20, true, mColors.text);
    title.setSingleLine(true);
    titleCol.addView(title);
    LinearLayout.LayoutParams tbLp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    tbLp.leftMargin = dp(8);
    titleCol.addView(folderBadge(info), tbLp);
    head.addView(titleCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    String badgeText = info.unmounted ? MotoI18n.t("SD Card Unmounted") : MotoStorage.format(info.size);
    TextView badge = text(badgeText, 12, true, info.unmounted ? mColors.bad : mColors.text);
    badge.setSingleLine(true);
    badge.setPadding(dp(10), dp(4), dp(10), dp(4));
    badge.setBackground(MotoColors.rounded(mColors.surfaceHigh, dp(12)));
    LinearLayout.LayoutParams blp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    blp.leftMargin = dp(8);
    head.addView(badge, blp);
    TextView x = text("\u2715", 18, true, mColors.textDim);
    x.setGravity(Gravity.CENTER);
    x.setContentDescription(MotoI18n.t("Close"));
    x.setOnClickListener(v -> dialog.dismiss());
    head.addView(x, new LinearLayout.LayoutParams(dp(44), dp(44)));
    box.addView(head);

    TextView path = text(info.displayPath, 12, false, info.unmounted ? mColors.bad : mColors.textDim);
    path.setTypeface(Typeface.MONOSPACE);
    path.setMaxLines(3);
    path.setPadding(dp(12), dp(8), dp(12), dp(8));
    path.setBackground(MotoColors.rounded(tileBg(), dp(12)));
    LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(MATCH, ViewGroup.LayoutParams.WRAP_CONTENT);
    pLp.topMargin = dp(8);
    pLp.bottomMargin = dp(10);
    box.addView(path, pLp);

    box.addView(caption(MotoI18n.t("Folder contents")));
    LinearLayout list = column();
    list.setPadding(dp(12), dp(6), dp(12), dp(6));
    list.setBackground(MotoColors.rounded(tileBg(), dp(12)));
    list.addView(text("\u2026", 14, false, mColors.textDim));
    LinearLayout.LayoutParams listLp = new LinearLayout.LayoutParams(MATCH, ViewGroup.LayoutParams.WRAP_CONTENT);
    listLp.topMargin = dp(4);
    box.addView(list, listLp);

    LinearLayout acts = new LinearLayout(this);
    acts.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
    acts.setPadding(0, dp(10), 0, 0);
    TextView delete = button(MotoI18n.t("Delete data"), false, v -> confirmDeleteFolderData(cat, dialog));
    delete.setTextColor(mColors.bad);
    delete.setBackground(MotoColors.rounded(mColors.dark ? 0x26FF5252 : 0xFFFEE2E2, dp(24)));
    delete.setVisibility(View.GONE);
    acts.addView(delete, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)));
    boolean enabled = MotoDataFolders.enabled(this);
    if (enabled)
    {
      TextView move = button(MotoI18n.t("Move folder"), true, v -> {
        if (cat == MotoDataFolders.Category.MAPS && IslandPackManager.get(this).anyBusy())
        {
          Toast.makeText(this, MotoI18n.t("Wait for map download to finish"), Toast.LENGTH_SHORT).show();
          return;
        }
        mPickingFolderCategory = cat;
        mFolderPicker.launch(null);
      });
      LinearLayout.LayoutParams mlp =
          new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48));
      mlp.leftMargin = dp(8);
      acts.addView(move, mlp);
    }
    TextView close = button(MotoI18n.t("Close"), false, v -> dialog.dismiss());
    LinearLayout.LayoutParams clp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48));
    clp.leftMargin = dp(8);
    acts.addView(close, clp);
    box.addView(acts);
    if (!enabled)
    {
      TextView note = text(MotoI18n.t("Allow storage access to move this folder."), 12, false, mColors.textDim);
      note.setEllipsize(null);
      note.setPadding(0, dp(6), 0, 0);
      box.addView(note);
    }

    // The whole card scrolls on short screens, so every button stays reachable.
    ScrollView scroll = new ScrollView(this);
    scroll.setVerticalScrollBarEnabled(false);
    scroll.addView(box);
    dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
    dialog.setContentView(scroll);
    android.view.Window w = dialog.getWindow();
    if (w != null)
    {
      w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
      w.setLayout(dp(520), ViewGroup.LayoutParams.WRAP_CONTENT);
    }
    dialog.setOnDismissListener(d -> {
      if (mFolderDialog == dialog)
        mFolderDialog = null;
    });
    dialog.show();

    if (info.unmounted)
    {
      list.removeAllViews();
      TextView msg = text(MotoI18n.t("SD card folder unreadable \u2014 temporarily using internal app storage"), 14,
                          false, mColors.warn);
      msg.setEllipsize(null);
      list.addView(msg);
      return;
    }
    new Thread(() -> {
      java.util.List<MotoDataFolders.Item> items = MotoDataFolders.describeContents(this, cat);
      runOnUiThread(() -> {
        if (isFinishing() || isDestroyed() || !dialog.isShowing())
          return;
        list.removeAllViews();
        if (items.isEmpty())
        {
          list.addView(text(MotoI18n.t("No data stored in this folder yet."), 14, false, mColors.textDim));
        }
        else
        {
          for (int idx = 0; idx < items.size(); idx++)
          {
            MotoDataFolders.Item it = items.get(idx);
            if (idx > 0)
            {
              View div = new View(this);
              div.setBackgroundColor(mColors.surfaceHigh);
              list.addView(div, new LinearLayout.LayoutParams(MATCH, Math.max(1, dp(1))));
            }
            LinearLayout r = new LinearLayout(this);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(0, dp(6), 0, dp(6));
            TextView n = text(it.name, 14, true, mColors.text);
            n.setSingleLine(true);
            r.addView(n, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView m = text(it.meta, 13, false, mColors.textDim);
            m.setSingleLine(true);
            LinearLayout.LayoutParams mlp =
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mlp.leftMargin = dp(8);
            r.addView(m, mlp);
            list.addView(r);
          }
        }
        if (info.size > 0 && !items.isEmpty())
          delete.setVisibility(View.VISIBLE);
      });
    }, "folder-contents").start();
  }

  private void confirmDeleteFolderData(@NonNull MotoDataFolders.Category cat, @NonNull android.app.Dialog parent)
  {
    if (cat == MotoDataFolders.Category.MAPS && IslandPackManager.get(this).anyBusy())
    {
      Toast.makeText(this, MotoI18n.t("Wait for map download to finish"), Toast.LENGTH_SHORT).show();
      return;
    }
    boolean shared = cat.isLive() && MotoDataFolders.isSharedWithOtherApp(this, cat, MotoDataFolders.dir(this, cat));
    sheet(MotoI18n.t("Delete data"),
          shared ? MotoI18n.t("Shared with another RYDNEX app \u2014 unlinks this app without deleting shared files.")
                 : MotoI18n.t("All data in this folder will be deleted. This can't be undone."),
          new String[0],
          MotoI18n.t("Delete data"), () -> {
            parent.dismiss();
            MotoDataFolders.clearCategoryAsync(this, cat, ok -> {
              if (isFinishing() || isDestroyed())
                return;
              Toast.makeText(this, ok ? MotoI18n.t("Data deleted") : MotoI18n.t("Couldn't delete the data"),
                             Toast.LENGTH_SHORT).show();
              MotoStorage.invalidate();
              refreshStorage();
            });
          });
  }

  private void onFolderPicked(@Nullable android.net.Uri uri)
  {
    MotoDataFolders.Category cat = mPickingFolderCategory;
    mPickingFolderCategory = null;
    if (uri == null || cat == null)
      return;
    java.io.File target = MotoDataFolders.resolveTreeUri(this, uri);
    if (target == null || !(target.isDirectory() || target.mkdirs()) || !target.canWrite())
    {
      Toast.makeText(this, MotoI18n.t("Can't use that folder. Pick one on internal storage or an SD card."),
                     Toast.LENGTH_LONG).show();
      return;
    }
    if (mFolderDialog != null)
      mFolderDialog.dismiss();
    mMigrating.put(cat, 0);
    renderFolders();
    MotoDataFolders.moveFolderAsync(this, cat, target, percent -> {
      Integer last = mMigrating.get(cat);
      if (isFinishing() || isDestroyed() || (last != null && last == percent))
        return;
      mMigrating.put(cat, percent);
      renderFolders();
    }, ok -> {
      mMigrating.remove(cat);
      if (isFinishing() || isDestroyed())
        return;
      Toast.makeText(this, ok ? MotoI18n.t("Folder moved") : MotoI18n.t("Couldn't move the folder"),
                     Toast.LENGTH_SHORT).show();
      MotoStorage.invalidate();
      refreshStorage();
      renderFolders();
    });
  }

  private void confirmClearCache()
  {
    sheet(MotoI18n.t("Clear cache"),
          MotoI18n.t("Preview tiles and temporary files will be downloaded again if needed."), new String[0],
          MotoI18n.t("Clear cache"), () -> MotoStorage.clearCache(this, () -> {
            Toast.makeText(this, MotoI18n.t("Cache cleared"), Toast.LENGTH_SHORT).show();
            refreshStorage();
          }));
  }

  private void confirmClearMaintenance()
  {
    sheet(MotoI18n.t("Clear maintenance log"),
          MotoI18n.t("All oil, fuel and service entries will be deleted. Reminder settings are kept."), new String[0],
          MotoI18n.t("Clear maintenance log"), () -> MotoStorage.clearMaintenance(this, () -> {
            Toast.makeText(this, MotoI18n.t("Maintenance log cleared"), Toast.LENGTH_SHORT).show();
            refreshStorage();
          }));
  }

  static final String KEY_MAPS_AUTO_UPDATE = "maps_auto_update";

  static boolean isMapsAutoUpdate(@NonNull Context c)
  {
    return c.getSharedPreferences("moto", MODE_PRIVATE).getBoolean(KEY_MAPS_AUTO_UPDATE, true);
  }

  @NonNull
  private ImageView iconButton(int icon, boolean primary, @NonNull View.OnClickListener onClick)
  {
    ImageView b = new ImageView(this);
    b.setImageResource(icon);
    b.setColorFilter(primary ? mColors.onAccent : mColors.text);
    b.setScaleType(ImageView.ScaleType.CENTER);
    b.setBackground(MotoColors.oval(primary ? mColors.accent : mColors.surfaceHigh));
    b.setOnClickListener(onClick);
    return b;
  }

  @NonNull
  private static String mb(long bytes)
  {
    return Math.max(1, Math.round(bytes / 1048576.0)) + " MB";
  }


  private void renderMaps()
  {
    if (mMapsList == null)
      return;
    IslandPackManager packs = IslandPackManager.get(this);
    List<PackManifest.Region> regions = packs.regions();
    boolean anyUpdate = false;
    for (PackManifest.Region r : regions)
      anyUpdate |= packs.status(r.id).updateAvailable;
    mUpdateAll.setVisibility(anyUpdate ? View.VISIBLE : View.GONE);
    mMapsBack.setVisibility(View.GONE);
    mMapsCaption.setText(MotoI18n.t("Indonesia maps").toUpperCase(Locale.ROOT));
    mMapsList.removeAllViews();

    File world = IslandPackManager.worldBaseFile(this);
    if (!world.isFile())
      IslandPackManager.ensureWorldBase(this);
    ImageView lock = new ImageView(this);
    lock.setImageResource(id.moto.nav.R.drawable.ic_moto_lock);
    lock.setColorFilter(mColors.textDim);
    lock.setScaleType(ImageView.ScaleType.CENTER);
    addSetupRow(mMapsList, MotoI18n.t("World map"),
                MotoI18n.t("Required base map · ") + (world.isFile() ? mb(world.length()) : "—"), mColors.textDim,
                wrap(lock));
    // Installed regions first, then the rest in catalog order.
    for (boolean installed : new boolean[] {true, false})
      for (PackManifest.Region r : regions)
        if (packs.isInstalled(r.id) == installed)
          regionRow(packs, r);

    StatFs fs = new StatFs(packs.mapsDir().getPath());
    mStorage.setText(String.format(Locale.ENGLISH, "%.1f GB", fs.getAvailableBytes() / 1e9) + MotoI18n.t(" free"));
    refreshStorage();
  }

  @NonNull
  private View wrap(@NonNull View v)
  {
    LinearLayout box = new LinearLayout(this);
    box.addView(v, new LinearLayout.LayoutParams(dp(48), dp(48)));
    return box;
  }

  /// One region: Download · size, combined progress with Cancel, Retry, or update + delete once installed.
  private void regionRow(@NonNull IslandPackManager packs, @NonNull PackManifest.Region r)
  {
    IslandPackManager.Status s = packs.status(r.id);
    String sub = r.subtitle();
    int subColor = mColors.textDim;
    View action;
    switch (s.state)
    {
    case NOT_PUBLISHED:
      sub = MotoI18n.t("Coming soon") + " · " + r.subtitle();
      action = text("", 14, false, mColors.textDim);
      break;
    case QUEUED:
    case DOWNLOADING:
    case VERIFYING:
    case WAITING_RIDE:
    case INSTALLING:
    {
      String phase = s.state == IslandPackManager.State.VERIFYING ? MotoI18n.t("Verifying · ")
                   : s.state == IslandPackManager.State.WAITING_RIDE ? MotoI18n.t("Installing after the ride · ")
                   : s.state == IslandPackManager.State.INSTALLING ? MotoI18n.t("Installing · ")
                   : MotoI18n.t("Downloading · ");
      sub = phase + s.percent + "%" + (s.totalBytes > 0 ? " · " + mb(s.doneBytes) + " / " + mb(s.totalBytes) : "");
      subColor = mColors.accent;
      action = button(MotoI18n.t("Cancel"), false, v -> packs.cancel(r.id));
      break;
    }
    case FAILED:
      sub = MotoI18n.t("Failed · ") + (s.error == null ? "" : s.error);
      subColor = mColors.bad;
      action = button(MotoI18n.t("Retry"), true, v -> packs.retry(r.id));
      break;
    case INSTALLED:
    {
      sub = r.provincesShort() + " · " + (s.updateAvailable ? MotoI18n.t("update ready") : mb(installedBytes(packs, r)));
      LinearLayout icons = new LinearLayout(this);
      if (s.updateAvailable)
      {
        icons.addView(iconButton(id.moto.nav.R.drawable.ic_update, true, v -> startDownload(packs, r)),
                      new LinearLayout.LayoutParams(dp(48), dp(48)));
        icons.addView(new View(this), new LinearLayout.LayoutParams(dp(8), 1));
      }
      icons.addView(iconButton(id.moto.nav.R.drawable.ic_delete, false, v -> confirmMapsDelete(packs, r)),
                    new LinearLayout.LayoutParams(dp(48), dp(48)));
      action = icons;
      break;
    }
    default:
      action = button(MotoI18n.t("Download · ") + mb(r.totalDownloadBytes()), false, v -> startDownload(packs, r));
    }
    addSetupRow(mMapsList, r.name, sub, subColor, action);
  }

  private long installedBytes(@NonNull IslandPackManager packs, @NonNull PackManifest.Region r)
  {
    File dir = packs.mapsDir();
    File mf = new File(dir, r.id + ".manifest");
    long total = new File(dir, r.id + ".pmtiles").length()
                 + new File(dir, r.id + ".poi.db").length()
                 + mf.length();
    if (mf.isFile())
    {
      File tilesDir = new File(dir, "valhalla_tiles");
      try (java.io.BufferedReader br = new java.io.BufferedReader(
               new java.io.InputStreamReader(new java.io.FileInputStream(mf),
                                             java.nio.charset.StandardCharsets.UTF_8)))
      {
        String line;
        while ((line = br.readLine()) != null)
        {
          String rel = line.trim();
          if (!rel.isEmpty())
          {
            File tf = new File(tilesDir, rel);
            if (tf.isFile())
              total += tf.length();
          }
        }
        return total;
      }
      catch (IOException ignored)
      {
      }
    }
    PackManifest.Asset v = r.asset(PackManifest.KIND_VALHALLA);
    return total + (v == null ? 0 : v.unpackedSize);
  }

  private void startDownload(@NonNull IslandPackManager packs, @NonNull PackManifest.Region r)
  {
    long need = r.totalDownloadBytes() + r.unpackedBytes();
    if (packs.mapsDir().getUsableSpace() < need + (64L << 20))
    {
      Toast.makeText(this, MotoI18n.t("Not enough storage for this map"), Toast.LENGTH_LONG).show();
      return;
    }
    android.net.ConnectivityManager cm = getSystemService(android.net.ConnectivityManager.class);
    if (cm != null && cm.isActiveNetworkMetered())
      sheet(MotoI18n.t("Use mobile data?"),
            MotoI18n.t("This download is ") + mb(r.totalDownloadBytes()) + MotoI18n.t(" and you are not on Wi-Fi."),
            new String[0], MotoI18n.t("Download"), () -> packs.download(r.id));
    else
      packs.download(r.id);
  }

  private void confirmMapsDelete(@NonNull IslandPackManager packs, @NonNull PackManifest.Region r)
  {
    sheet(MotoI18n.t("Delete ") + r.name + "?",
          MotoI18n.t("Removes the map, places and routing data (") + mb(installedBytes(packs, r))
              + MotoI18n.t("). Places there won't show offline until you download it again."),
          new String[0], MotoI18n.t("Delete"), () -> packs.delete(r.id));
  }

  @NonNull
  private View updateCard()
  {
    LinearLayout card = bareCard();
    card.addView(caption(id.moto.nav.BuildConfig.MOTO_CAR ? "RYDNEX CAR" : "RYDNEX"));
    TextView version = text(MotoUpdater.currentVersion(), 32, true, mColors.text);
    version.setPadding(0, dp(4), 0, 0);
    card.addView(version);
    TextView status = text("", 16, true, mColors.text);
    status.setMaxLines(3);
    status.setPadding(0, dp(4), 0, dp(10));
    card.addView(status);
    LinearLayout actionRow = new LinearLayout(this);
    TextView action = button(MotoI18n.t("Check again"), false, v -> {});
    actionRow.addView(action);
    card.addView(actionRow);
    LinearLayout freeRow = new LinearLayout(this);
    freeRow.setGravity(Gravity.CENTER_VERTICAL);
    freeRow.setPadding(0, dp(6), 0, 0);
    freeRow.addView(
        text(MotoI18n.t("Free, not for sale. Only official builds get updates."), 14, false, mColors.textDim),
        new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    freeRow.addView(
        infoButton((id.moto.nav.BuildConfig.MOTO_CAR ? "RYDNEX CAR " : "RYDNEX ") + MotoUpdater.currentVersion(),
                   MotoI18n.t("RYDNEX is free and not for sale. If you paid for it, ask for a refund and get the ")
                       + "official build from github.com/edgarjuvianno/rydnex. Only official builds "
                       + "receive updates.\n\nAndroid " + Build.VERSION.RELEASE + " · " + Build.MODEL),
        new LinearLayout.LayoutParams(dp(48), dp(48)));
    card.addView(freeRow);
    MotoUpdater.InstallCallback progress = new MotoUpdater.InstallCallback() {
      @Override
      public void onProgress(int percent)
      {
        action.setText(MotoI18n.t("Downloading · ") + percent + "%");
      }

      @Override
      public void onStatus(@NonNull String message, boolean finished)
      {
        status.setText(message);
        styleAction(action, finished ? MotoI18n.t("Check again") : MotoI18n.t("Please wait…"), false);
        action.setEnabled(finished);
        if (finished)
          action.setOnClickListener(v -> checkUpdate(status, action, this));
      }
    };
    action.setOnClickListener(v -> checkUpdate(status, action, progress));
    if (MotoUpdater.isBusy())
    {
      action.setText(MotoI18n.t("Please wait…"));
      action.setEnabled(false);
    }
    else if (getIntent().getBooleanExtra(EXTRA_UPDATE_NOW, false))
      checkUpdate(status, action, progress, true);
    else
      checkUpdate(status, action, progress);
    return card;
  }

  /// Settings opened from the update alert: install the newer version right away.
  static final String EXTRA_UPDATE_NOW = "update_now";
  /// Opened from a feature that is off, such as the music card.
  static final String EXTRA_SETUP = "setup";
  static final String EXTRA_PHONE_LINK = "phone_link";

  private void styleAction(@NonNull TextView action, @NonNull String label, boolean primary)
  {
    action.setText(label);
    action.setTextColor(primary ? mColors.onAccent : mColors.text);
    action.setBackground(MotoColors.rounded(primary ? mColors.accent : mColors.surfaceHigh, dp(24)));
  }

  private void checkUpdate(@NonNull TextView status, @NonNull TextView action,
                           @NonNull MotoUpdater.InstallCallback progress)
  {
    checkUpdate(status, action, progress, false);
  }

  private void checkUpdate(@NonNull TextView status, @NonNull TextView action,
                           @NonNull MotoUpdater.InstallCallback progress, boolean installNow)
  {
    action.setEnabled(false);
    styleAction(action, MotoI18n.t("Checking…"), false);
    MotoUpdater.check((release, error) -> {
      if (isFinishing())
        return;
      action.setEnabled(true);
      if (release == null)
      {
        status.setTextColor(mColors.textDim);
        status.setText(error == null ? MotoI18n.t("Couldn't check for updates") : error);
        styleAction(action, MotoI18n.t("Check again"), false);
        return;
      }
      if (!release.isNewer())
      {
        status.setTextColor(mColors.ok);
        status.setText(
            MotoI18n.t("✓ Up to date · ")
            + new java.text.SimpleDateFormat("HH:mm", java.util.Locale.ENGLISH).format(new java.util.Date()));
        styleAction(action, MotoI18n.t("Check again"), false);
        return;
      }
      String size = release.size > 0 ? " · " + Math.max(1, release.size / (1024 * 1024)) + " MB" : "";
      status.setTextColor(mColors.text);
      status.setText(MotoI18n.t("Update ") + release.version + MotoI18n.t(" is ready") + size);
      styleAction(action, MotoI18n.t("Update now"), true);
      Runnable install = () ->
      {
        if (!BuildConfig.MOTO_ROOTED)
        {
          // No in-app installer in this build: the browser fetches the APK, the system installer installs it.
          status.setTextColor(mColors.text);
          status.setText(MotoI18n.t("Opening in your browser — tap the downloaded file to install it."));
          styleAction(action, MotoI18n.t("Update now"), true);
          action.setEnabled(true);
          startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(release.apkUrl)));
          return;
        }
        action.setEnabled(false);
        styleAction(action, MotoI18n.t("Downloading…"), false);
        MotoUpdater.downloadAndInstall(this, release, progress);
      };
      action.setOnClickListener(v -> install.run());
      if (installNow && BuildConfig.MOTO_ROOTED)
        install.run();
    });
  }

  /// Left: the phone in use and its actions (or pairing). Right: every paired phone and + Pair a phone.
  @NonNull
  private View phoneLinkPage()
  {
    LinearLayout page = new LinearLayout(this);
    page.setPadding(0, dp(4), 0, dp(10));
    mLinkLeft = bareCard();
    mLinkRight = bareCard();
    LinearLayout left = column();
    left.addView(mLinkLeft);
    page.addView(left, cardParams());
    LinearLayout right = column();
    right.addView(mLinkRight);
    page.addView(right, cardParams());
    ScrollView scroll = new ScrollView(this);
    scroll.setVerticalScrollBarEnabled(false);
    scroll.addView(page);
    return scroll;
  }

  /// Rebuilt only when something shown changes; the pairing countdown ticks on its own.
  private void renderPhoneLink()
  {
    if (mLinkLeft == null)
      return;
    MotoLinkServer link = MotoLinkServer.get(this);
    List<MotoLinkServer.Phone> phones = link.getPhones();
    StringBuilder key = new StringBuilder();
    key.append(link.isStarted())
        .append(link.isPairing())
        .append(link.getPhoneInUse())
        .append(link.isLinked())
        .append(link.isVersionMismatch())
        .append(link.getPhoneBattery())
        .append(link.getLinkedSince())
        .append(link.getPairingPin())
        .append(link.getWrongPinPhone())
        .append(link.pinTriesLeft())
        .append(link.getOldLinkPhone())
        .append(link.wasClosedByWrongPins())
        .append(link.getBondingPhone())
        .append(locationOn());
    for (MotoLinkServer.Phone p : phones)
      key.append('/').append(p.name).append(p.app).append(seenShort(p.lastSeen));
    if (!key.toString().equals(mLinkBuiltFor))
    {
      mLinkBuiltFor = key.toString();
      mLinkLeft.removeAllViews();
      mLinkRight.removeAllViews();
      mLinkCountdown = null;
      mBondCountdown = null;
      buildPhoneLink(link, phones);
    }
    if (mLinkCountdown != null)
    {
      long left = (link.pairingRemainingMs() + 999) / 1000;
      mLinkCountdown.setText(
          String.format(Locale.ENGLISH, MotoI18n.t("READY TO PAIR · %d:%02d LEFT"), left / 60, left % 60));
    }
    if (mBondCountdown != null)
    {
      long left = (link.bondingRemainingMs() + 999) / 1000;
      mBondCountdown.setText(String.format(Locale.ENGLISH, MotoI18n.t("Android is asking to pair · 0:%02d"), left));
    }
  }

  private void buildPhoneLink(@NonNull MotoLinkServer link, @NonNull List<MotoLinkServer.Phone> phones)
  {
    LinearLayout l = mLinkLeft;
    if (!link.isStarted())
    {
      l.addView(caption(MotoI18n.t("Phone link")));
      addSetupRow(l, MotoI18n.t("Phone link is off"), MotoI18n.t("Shows phone notifications, calls and weather"),
                  mColors.textDim, button(MotoI18n.t("Turn on"), true, v -> showPage(PAGE_SETUP)));
      mLinkRight.setVisibility(View.GONE);
      return;
    }
    mLinkRight.setVisibility(View.VISIBLE);
    String inUse = link.getPhoneInUse();
    MotoLinkServer.Phone used = inUse == null ? null : link.getPhone(inUse);
    if (link.isPairing())
    {
      mLinkCountdown = caption(MotoI18n.t("Ready to pair"));
      l.addView(mLinkCountdown);
      String pin = link.getPairingPin();
      TextView pinView = text(String.join(" ", pin.split("")), 46, true, mColors.text);
      pinView.setLetterSpacing(0.06f);
      pinView.setBackground(MotoColors.rounded(mColors.surfaceHigh, dp(16)));
      pinView.setPadding(dp(18), dp(8), dp(18), dp(8));
      LinearLayout.LayoutParams pinLp =
          new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
      pinLp.topMargin = dp(8);
      l.addView(pinView, pinLp);
      TextView pinHint = text(MotoI18n.t("Type this PIN in RYDNEX LINK"), 14, false, mColors.textDim);
      pinHint.setPadding(0, dp(6), 0, 0);
      l.addView(pinHint);
      String wrong = link.getWrongPinPhone();
      String old = link.getOldLinkPhone();
      if (wrong != null)
      {
        int left = link.pinTriesLeft();
        warnRow(
            l, wrong + MotoI18n.t(" typed a wrong PIN"),
            left + (left == 1 ? MotoI18n.t(" try") : MotoI18n.t(" tries")) + MotoI18n.t(" left, then pairing closes"));
      }
      else if (old != null)
        warnRow(l, old + MotoI18n.t(" needs a newer RYDNEX LINK"),
                MotoI18n.t("Update RYDNEX LINK to 1.6.0 or later, then pair"));
      else if (link.getBondingPhone() != null)
        // Shown in case Android posts its pairing prompt as a notification instead of a dialog.
        mBondCountdown = warnRow(l, MotoI18n.t("Android is asking to pair"),
                                 MotoI18n.t("Pull down from the top, tap Pair & connect"));
      else
        pairSteps(l);
      l.addView(endButton(button(MotoI18n.t("Cancel"), false, v -> link.closePairing())));
    }
    else if (link.wasClosedByWrongPins())
    {
      l.addView(caption(MotoI18n.t("In use")));
      warnRow(l, MotoI18n.t("Pairing closed"), MotoI18n.t("3 wrong PINs. Open it again for a new PIN"));
      l.addView(endButton(pairButton(MotoI18n.t("Pair a phone"), true, link)));
      locationHint(l);
    }
    else if (used == null)
    {
      l.addView(caption(MotoI18n.t("In use")));
      addSetupRow(
          l, phones.isEmpty() ? MotoI18n.t("No phone paired") : MotoI18n.t("No phone in use"),
          phones.isEmpty() ? MotoI18n.t("Pair one to see its notifications here") : MotoI18n.t("Pick one under Phones"),
          mColors.textDim, text("", 16, false, 0));
      if (phones.isEmpty())
      {
        pairSteps(l);
        l.addView(buttonRow(pairButton(MotoI18n.t("Pair a phone"), true, link)));
        locationHint(l);
      }
    }
    else
    {
      boolean linked = link.isLinked();
      boolean mismatch = link.isVersionMismatch();
      l.addView(caption(MotoI18n.t(linked ? "In use" : "Paired")));
      String app = used.app.isEmpty() ? "" : " · LINK " + used.app;
      int battery = link.getPhoneBattery();
      String state = mismatch          ? MotoI18n.t("Update needed")
                   : linked            ? MotoI18n.t("Connected") + (battery < 0 ? "" : " · " + battery + "%")
                   : used.lastSeen > 0 ? MotoI18n.t("Seen ") + seenLong(used.lastSeen)
                                       : MotoI18n.t("Not seen yet");
      SpannableString sub = new SpannableString("● " + state + app);
      sub.setSpan(new ForegroundColorSpan(mismatch ? mColors.bad
                                          : linked ? mColors.ok
                                                   : mColors.textDim),
                  0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
      View row = addSetupRow(l, used.name, "", mColors.textDim, text("", 16, false, 0));
      TextView subView = (TextView) ((ViewGroup) ((ViewGroup) row).getChildAt(0)).getChildAt(1);
      subView.setText(sub);
      subView.setVisibility(View.VISIBLE);
      if (mismatch)
      {
        TextView why = text(used.name + " speaks protocol v" + link.getPhoneVersion() + ", RYDNEX needs v"
                                + id.moto.link.protocol.Protocol.VERSION + ". Update the older app.",
                            14, false, mColors.textDim);
        why.setPadding(0, 0, 0, dp(6));
        l.addView(why);
      }
      boolean canFind = linked && !mismatch;
      TextView find = button(MotoI18n.t("Find phone"), canFind, v -> {
        if (link.setFindPhone(true))
          startActivity(new Intent(this, id.moto.nav.MotoMainActivity.class)
                            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        else
          Toast.makeText(this, MotoI18n.t("Connect your phone first"), Toast.LENGTH_SHORT).show();
      });
      if (!canFind)
      {
        find.setTextColor(mColors.textDim);
        find.setAlpha(0.55f);
      }
      LinearLayout buttons = new LinearLayout(this);
      buttons.setPadding(0, dp(2), 0, dp(10));
      LinearLayout.LayoutParams wide = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
      wide.rightMargin = dp(8);
      buttons.addView(find, wide);
      buttons.addView(button(MotoI18n.t("Rename"), false, v -> renamePhone(link, used)));
      l.addView(buttons);
      // A divider comes from the row before it only, so add one by hand under the buttons.
      View line = new View(this);
      line.setBackgroundColor(mColors.surfaceHigh);
      l.addView(line, new LinearLayout.LayoutParams(MATCH, dp(1)));
      long since = link.getLinkedSince();
      addSetupRow(l,
                  linked && since > 0 ? MotoI18n.t("Connected since ")
                                            + new SimpleDateFormat("HH:mm", Locale.ENGLISH).format(new Date(since))
                                      : MotoI18n.t("Not connected"),
                  MotoI18n.t("What it sends: set in LINK"), mColors.textDim,
                  button(MotoI18n.t("Forget"), false, v -> forgetPhone(link, used)));
    }

    LinearLayout r = mLinkRight;
    r.addView(caption(MotoI18n.t("Phones · ") + phones.size()));
    for (MotoLinkServer.Phone p : phones)
    {
      boolean isUsed = p.address.equals(inUse);
      String seen = p.lastSeen > 0 ? MotoI18n.t("Seen ") + seenShort(p.lastSeen) : MotoI18n.t("Not seen yet");
      addSetupRow(
          r, p.name, isUsed ? MotoI18n.t("In use") : seen, mColors.textDim,
          isUsed ? text("✓", 18, true, mColors.ok) : button(MotoI18n.t("Use"), false, v -> link.usePhone(p.address)));
    }
    if (!link.isPairing())
    {
      TextView pair = pairButton("+ " + MotoI18n.t("Pair a phone"), false, link);
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, ViewGroup.LayoutParams.WRAP_CONTENT);
      lp.topMargin = dp(8);
      lp.bottomMargin = dp(4);
      r.addView(pair, lp);
      locationHint(r);
    }
  }

  @NonNull
  private View buttonRow(@NonNull View b)
  {
    LinearLayout row = new LinearLayout(this);
    row.setPadding(0, dp(12), 0, dp(4));
    row.addView(b);
    return row;
  }

  /// Phone link permissions granted before the pairing scan existed lack BLUETOOTH_SCAN; asking for it now is
  /// silent because its group is already allowed.
  private void openPairing(@NonNull MotoLinkServer link)
  {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        && checkSelfPermission(android.Manifest.permission.BLUETOOTH_SCAN)
               != android.content.pm.PackageManager.PERMISSION_GRANTED)
      mScanPermission.launch(android.Manifest.permission.BLUETOOTH_SCAN);
    else
      link.openPairing();
  }

  private View endButton(@NonNull View b)
  {
    LinearLayout row = (LinearLayout) buttonRow(b);
    row.setGravity(Gravity.END);
    return row;
  }

  /// Android refuses Bluetooth scans while Location is off, and without a scan its pairing prompt never shows,
  /// so pairing cannot start until Location is on.
  @NonNull
  private TextView pairButton(@NonNull String label, boolean primary, @NonNull MotoLinkServer link)
  {
    TextView b = button(label, primary, v -> openPairing(link));
    if (!locationOn())
    {
      b.setEnabled(false);
      b.setAlpha(0.4f);
    }
    return b;
  }

  /// Under a disabled Pair button: why it is disabled.
  private void locationHint(@NonNull LinearLayout parent)
  {
    if (locationOn())
      return;
    TextView hint =
        text(MotoI18n.t("Turn on Location in Android settings to pair. Without it Android hides the pairing prompt."),
             14, false, mColors.warn);
    hint.setPadding(dp(4), dp(4), dp(4), 0);
    parent.addView(hint);
  }

  private boolean locationOn()
  {
    android.location.LocationManager lm = getSystemService(android.location.LocationManager.class);
    if (lm == null)
      return false;
    if (Build.VERSION.SDK_INT >= 28)
      return lm.isLocationEnabled();
    return lm.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER)
        || lm.isProviderEnabled(android.location.LocationManager.NETWORK_PROVIDER);
  }

  private void pairSteps(@NonNull LinearLayout card)
  {
    String[][] items = {
        {MotoI18n.t("Open RYDNEX LINK, tap Pair"), MotoI18n.t("Pick RYDNEX, then type the PIN")},
        {MotoI18n.t("Tap Pair on both screens"), MotoI18n.t("Android shows the same 6 digits")},
        {MotoI18n.t("Allow the last prompt here"), MotoI18n.t("Android asks once more on this screen")}};
    for (int i = 0; i < items.length; ++i)
    {
      LinearLayout row = new LinearLayout(this);
      row.setGravity(Gravity.CENTER_VERTICAL);
      row.setPadding(0, dp(10), 0, 0);
      TextView num = text(String.valueOf(i + 1), 14, true, mColors.text);
      num.setGravity(Gravity.CENTER);
      num.setBackground(MotoColors.oval(mColors.surfaceHigh));
      LinearLayout.LayoutParams numLp = new LinearLayout.LayoutParams(dp(30), dp(30));
      numLp.rightMargin = dp(14);
      row.addView(num, numLp);
      LinearLayout texts = column();
      texts.addView(text(items[i][0], 16, true, mColors.text));
      texts.addView(text(items[i][1], 14, false, mColors.textDim));
      row.addView(texts);
      card.addView(row);
    }
  }

  private void renamePhone(@NonNull MotoLinkServer link, @NonNull MotoLinkServer.Phone phone)
  {
    android.widget.EditText input = new android.widget.EditText(this);
    input.setSingleLine(true);
    input.setText(phone.name);
    input.setSelectAllOnFocus(true);
    input.setTextSize(TypedValue.COMPLEX_UNIT_SP, MotoUiScale.sp(this, 18));
    input.setTextColor(mColors.text);
    input.setHighlightColor(mColors.dark ? 0xFF5A1A1F : 0xFFF6C4C7);
    input.setBackground(MotoColors.rounded(mColors.surfaceHigh, dp(14)));
    input.setPadding(dp(16), dp(12), dp(16), dp(12));
    input.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
    input.requestFocus();
    sheet(MotoI18n.t("Rename phone"), MotoI18n.t("Shown on the head unit only."), new String[0], input,
          MotoI18n.t("Save"), () -> link.setPhoneAlias(phone.address, input.getText().toString()));
  }

  private void forgetPhone(@NonNull MotoLinkServer link, @NonNull MotoLinkServer.Phone phone)
  {
    sheet(MotoI18n.t("Forget ") + phone.name + "?",
          MotoI18n.t("RYDNEX stops connecting to it. Pair it again to use it."), new String[0], MotoI18n.t("Forget"),
          () -> link.forgetPhone(phone.address));
  }

  /// "today", "yesterday" or "12 Nov".
  @NonNull
  private static String seenShort(long time)
  {
    if (time <= 0)
      return "";
    long days = dayIndex(System.currentTimeMillis()) - dayIndex(time);
    if (days == 0)
      return "today";
    if (days == 1)
      return "yesterday";
    return new SimpleDateFormat("d MMM", MotoI18n.locale()).format(new Date(time));
  }

  @NonNull
  private static String seenLong(long time)
  {
    return seenShort(time) + " " + new SimpleDateFormat("HH:mm", Locale.ENGLISH).format(new Date(time));
  }

  private static long dayIndex(long time)
  {
    return (time + java.util.TimeZone.getDefault().getOffset(time)) / 86_400_000L;
  }

  @NonNull
  private LinearLayout bareCard()
  {
    LinearLayout c = column();
    c.setPadding(dp(14), dp(10), dp(14), dp(10));
    c.setBackground(MotoColors.hudSolidSurface(this, mColors, 20));
    LinearLayout.LayoutParams lp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    lp.setMargins(dp(4), dp(4), dp(4), dp(8));
    c.setLayoutParams(lp);
    return c;
  }

  @NonNull
  private TextView caption(@NonNull String s)
  {
    TextView t = text(s.toUpperCase(Locale.ROOT), 13, true, mColors.textDim);
    t.setLetterSpacing(0.05f);
    t.setPadding(0, dp(2), 0, 0);
    return t;
  }

  private boolean hasAnyInstalledVoice()
  {
    for (MotoVoices.Voice v : MotoVoices.CATALOG)
      if (MotoVoices.isInstalled(this, v))
        return true;
    return false;
  }

  private void renderSetup()
  {
    if (mNeededCard == null)
      return;
    java.util.List<MotoSetup.Item> items = MotoSetup.items(this);
    int total = items.size();
    int done = 0;
    for (MotoSetup.Item item : items)
      if (MotoSetup.isDone(this, item))
        done++;
    mSetupDot.setVisibility(MotoSetup.missingRequired(this) > 0 ? View.VISIBLE : View.GONE);

    mNeededCard.removeAllViews();
    mNeededCard.addView(caption(MotoI18n.t("Needed · ") + done + MotoI18n.t(" of ") + total + MotoI18n.t(" done")));
    LinearLayout bar = new LinearLayout(this);
    bar.setBackground(MotoColors.rounded(mColors.surfaceHigh, dp(3)));
    View fill = new View(this);
    fill.setBackground(MotoColors.rounded(mColors.accent, dp(3)));
    bar.addView(fill, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, done));
    bar.addView(new View(this), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, total - done));
    LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(6));
    barLp.topMargin = dp(6);
    mNeededCard.addView(bar, barLp);
    for (MotoSetup.Item item : items)
    {
      View action;
      if (MotoSetup.isDone(this, item))
        action = text("✓", 16, true, mColors.ok);
      else
      {
        String label = item == MotoSetup.Item.VOICE
                         ? (hasAnyInstalledVoice() ? MotoI18n.t("Use") : MotoI18n.t("Download"))
                     : item == MotoSetup.Item.HOME ? MotoI18n.t("Set")
                                                   : MotoI18n.t("Allow");
        action = button(label, item.required, v -> fixSetup(item));
      }
      addSetupRow(mNeededCard, item.title, item.description, mColors.textDim, action);
    }

    mFeaturesCard.removeAllViews();
    int on = 0;
    for (MotoSetup.Feature f : MotoSetup.availableFeatures())
      if (MotoSetup.isOn(this, f))
        on++;
    mFeaturesCard.addView(caption(MotoI18n.t("Features · ") + (on == 0 ? MotoI18n.t("off") : on + MotoI18n.t(" on"))));
    for (MotoSetup.Feature f : MotoSetup.availableFeatures())
      addFeatureRow(mFeaturesCard, f, f.title, f.needs);
    renderVoiceCommands();
  }

  /// A feature's switch, or its reason and Turn on once Android took the permission away.
  private void addFeatureRow(@NonNull LinearLayout card, @NonNull MotoSetup.Feature f, @NonNull String title,
                             @NonNull String offSub)
  {
    if (MotoSetup.wasRemoved(this, f))
    {
      addSetupRow(card, title, MotoI18n.t("Turned off · ") + f.permission + MotoI18n.t(" was removed"), mColors.warn,
                  button(MotoI18n.t("Turn on"), true, v -> turnOn(f)));
      return;
    }
    boolean isOn = MotoSetup.isOn(this, f);
    SwitchCompat sw = new SwitchCompat(this);
    MotoColors.styleSwitch(sw, mColors);
    sw.setChecked(isOn);
    sw.setScaleX(1.25f);
    sw.setScaleY(1.25f);
    sw.setOnCheckedChangeListener((b, checked) -> toggleFeature(b, f, checked));
    addSetupRow(card, title, isOn ? MotoI18n.t("On · ") + MotoI18n.t(f.permission) + MotoI18n.t(" allowed") : offSub,
                mColors.textDim, sw)
        .setOnClickListener(v -> sw.toggle());
  }

  private void toggleFeature(@NonNull android.widget.CompoundButton sw, @NonNull MotoSetup.Feature f, boolean on)
  {
    if (on)
    {
      // Stays off until Android allows it.
      sw.setOnCheckedChangeListener(null);
      sw.setChecked(false);
      sw.setOnCheckedChangeListener((b, checked) -> toggleFeature(b, f, checked));
      turnOn(f);
    }
    else
      turnOff(f);
  }

  @NonNull
  private TextView button(@NonNull String label, boolean primary, @NonNull View.OnClickListener onClick)
  {
    TextView b = text(label, 16, true, primary ? mColors.onAccent : mColors.text);
    b.setGravity(Gravity.CENTER);
    b.setPadding(dp(18), 0, dp(18), 0);
    b.setMinHeight(dp(48));
    b.setBackground(MotoColors.rounded(primary ? mColors.accent : mColors.surfaceHigh, dp(24)));
    b.setOnClickListener(onClick);
    return b;
  }

  /// A row whose title is amber: something went wrong and the rider should look.
  @NonNull
  private TextView warnRow(@NonNull LinearLayout card, @NonNull String title, @NonNull String sub)
  {
    LinearLayout row = (LinearLayout) addSetupRow(card, title, sub, mColors.textDim, text("", 16, false, 0));
    TextView t = (TextView) ((LinearLayout) row.getChildAt(0)).getChildAt(0);
    t.setTextColor(mColors.warn);
    // Warnings say why in full: let both lines wrap instead of ending in "...".
    t.setSingleLine(false);
    t.setMaxLines(2);
    ((TextView) ((LinearLayout) row.getChildAt(0)).getChildAt(1)).setMaxLines(2);
    return t;
  }

  private void setRowEnabled(@NonNull View row, boolean enabled, @Nullable View.OnClickListener onClick)
  {
    row.setEnabled(enabled);
    row.setAlpha(enabled ? 1.0f : 0.5f);
    row.setOnClickListener(enabled ? onClick : null);
    setChildrenEnabled(row, enabled);
  }

  private void setChildrenEnabled(@NonNull View view, boolean enabled)
  {
    if (view instanceof ViewGroup)
    {
      ViewGroup vg = (ViewGroup) view;
      for (int i = 0; i < vg.getChildCount(); i++)
      {
        View child = vg.getChildAt(i);
        child.setEnabled(enabled);
        setChildrenEnabled(child, enabled);
      }
    }
  }

  private void toggleChildSwitch(@NonNull View row)
  {
    if (row instanceof ViewGroup)
    {
      ViewGroup vg = (ViewGroup) row;
      for (int i = 0; i < vg.getChildCount(); i++)
      {
        View child = vg.getChildAt(i);
        if (child instanceof SwitchCompat)
        {
          ((SwitchCompat) child).toggle();
          return;
        }
      }
    }
  }

  /// A 64 dp row: title and one line under it, the action on the right; rows after the first get a divider.
  @NonNull
  private View addSetupRow(@NonNull LinearLayout card, @NonNull String title, @NonNull String sub, int subColor,
                           @NonNull View action)
  {
    if (card.getChildCount() > 0 && "row".equals(card.getChildAt(card.getChildCount() - 1).getTag()))
    {
      View line = new View(this);
      line.setTag("div");
      line.setBackgroundColor(mColors.surfaceHigh);
      card.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
    }
    LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setMinimumHeight(dp(52));
    row.setTag("row");
    LinearLayout texts = column();
    TextView t = text(title, 18, true, mColors.text);
    t.setSingleLine(true);
    t.setEllipsize(TextUtils.TruncateAt.END);
    texts.addView(t);
    TextView d = text(sub, 14, false, subColor);
    // A removed permission says why in full.
    d.setMaxLines(subColor == mColors.warn ? 2 : 1);
    d.setVisibility(sub.isEmpty() ? View.GONE : View.VISIBLE);
    d.setEllipsize(TextUtils.TruncateAt.END);
    texts.addView(d);
    row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    LinearLayout.LayoutParams lp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    lp.leftMargin = dp(10);
    // Plain text (MotoI18n.t("In use"), "✓") lines up with the label inside buttons, not with their edge.
    boolean plainText =
        action instanceof TextView && !(action instanceof SwitchCompat) && !action.hasOnClickListeners();
    lp.rightMargin = action instanceof SwitchCompat ? dp(8) : plainText ? dp(18) : 0;
    row.addView(action, lp);
    card.addView(row);

    return row;
  }

  private void fixSetup(@NonNull MotoSetup.Item item)
  {
    switch (item)
    {
    case HOME:
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        requestRole(android.app.role.RoleManager.ROLE_HOME);
      else
        startActivity(new Intent(android.provider.Settings.ACTION_HOME_SETTINGS));
      return;
    case VOICE: showPage(PAGE_VOICE); return;
    default:
      if (item == MotoSetup.Item.LOCATION)
        getSharedPreferences("moto", MODE_PRIVATE).edit().putBoolean("location_requested", true).apply();
      String[] perms = MotoSetup.permissionsFor(item);
      if (perms.length > 0)
        mSetupPermissions.launch(perms);
    }
  }

  /// Explains the feature first; Continue opens Android's prompt or settings page, Not now leaves it off.
  private void turnOn(@NonNull MotoSetup.Feature f)
  {
    sheet(f.title, f.explain, f.lines, MotoI18n.t("Continue"), () -> {
      if (MotoSetup.granted(this, f))
      {
        onFeatureAllowed(f);
        renderSetup();
        return;
      }
      mPendingFeature = f;
      switch (f)
      {
      case MUSIC:
        mPendingFeature = null;
        mAwaitingMusic = true;
        startActivity(new Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
        return;
      case INTERCOM:
        if (Build.VERSION.SDK_INT >= 29 && MotoSetup.granted(this, MotoSetup.callLogPermissions()))
        {
          requestRole(android.app.role.RoleManager.ROLE_CALL_REDIRECTION);
          return;
        }
        break;
      case PERSISTENT_DATA:
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !android.os.Environment.isExternalStorageManager())
        {
          mPendingFeature = null;
          mAwaitingPersistentData = true;
          Intent intent = new Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                     android.net.Uri.parse("package:" + getPackageName()));
          startActivity(intent);
          return;
        }
        break;
      default: break;
      }
      mSetupPermissions.launch(MotoSetup.permissionsFor(f));
    });
  }

  private void onFeatureAllowed(@NonNull MotoSetup.Feature f)
  {
    switch (f)
    {
    case INTERCOM:
      if (Build.VERSION.SDK_INT >= 29 && !MotoSetup.granted(this, f))
      {
        mPendingFeature = f;
        requestRole(android.app.role.RoleManager.ROLE_CALL_REDIRECTION);
        return;
      }
      MotoIntercomRedial.setEnabled(this, true);
      return;
    case PHONE_LINK:
      MotoSetup.setWanted(this, f, true);
      MotoLinkServer.get(this).start();
      return;
    case VOICE_COMMANDS: MotoSetup.setWanted(this, f, true); return;
    case PERSISTENT_DATA: MotoSetup.setWanted(this, f, true); return;
    default: MotoSetup.setWanted(this, f, true);
    }
  }

  private void turnOff(@NonNull MotoSetup.Feature f)
  {
    if (f == MotoSetup.Feature.INTERCOM)
      MotoIntercomRedial.setEnabled(this, false);
    else
      MotoSetup.setWanted(this, f, false);
    if (f == MotoSetup.Feature.PHONE_LINK)
      MotoLinkServer.get(this).stop();
    renderSetup();
  }

  /// Android 13+ greys out notification access for sideloaded apps until MotoI18n.t("Allow restricted settings").
  private void restrictedSettingsSheet()
  {
    sheet(MotoI18n.t("Android blocked this for now"),
          MotoI18n.t(
              "Apps installed outside the Play Store need one extra step before notification access can be turned on."),
          new String[] {MotoI18n.t("1  Tap Open app info below"),
                        MotoI18n.t("2  Tap ⋮ in the top corner → Allow restricted settings"),
                        MotoI18n.t("3  Come back and turn Music controls on again")},
          MotoI18n.t("Open app info"),
          ()
              -> startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                          android.net.Uri.parse("package:" + getPackageName()))));
  }

  private void sheet(@NonNull String title, @NonNull String body, @NonNull String[] lines, @NonNull String action,
                     @NonNull Runnable onAction)
  {
    sheet(title, body, lines, null, action, onAction);
  }

  /// With an extra view (such as a text field) under the body.
  private void sheet(@NonNull String title, @NonNull String body, @NonNull String[] lines, @Nullable View extra,
                     @NonNull String action, @NonNull Runnable onAction)
  {
    android.app.Dialog dialog = new android.app.Dialog(this);
    LinearLayout box = column();
    box.setPadding(dp(22), dp(20), dp(22), dp(20));
    box.setBackground(MotoColors.rounded(mColors.card, dp(26)));
    box.addView(text(title, 22, true, mColors.text));
    TextView p = text(body, 16, false, mColors.textDim);
    p.setPadding(0, dp(4), 0, dp(8));
    box.addView(p);
    if (extra != null)
      box.addView(extra);
    for (String line : lines)
    {
      TextView l = text(line, 16, false, mColors.text);
      l.setPadding(0, dp(3), 0, dp(3));
      box.addView(l);
    }
    LinearLayout acts = new LinearLayout(this);
    acts.setGravity(Gravity.END);
    acts.setPadding(0, dp(14), 0, 0);
    // Without an action it only explains: one OK.
    if (!action.isEmpty())
      acts.addView(button(MotoI18n.t("Not now"), false, v -> dialog.dismiss()));
    TextView go = button(action.isEmpty() ? "OK" : action, true, v -> {
      dialog.dismiss();
      onAction.run();
    });
    LinearLayout.LayoutParams lp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    lp.leftMargin = dp(8);
    acts.addView(go, lp);
    box.addView(acts);
    dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
    dialog.setContentView(box);
    android.view.Window w = dialog.getWindow();
    if (w != null)
    {
      w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
      w.setLayout(dp(480), ViewGroup.LayoutParams.WRAP_CONTENT);
      if (extra instanceof android.widget.EditText)
        w.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
    }
    dialog.show();
  }

  private void requestRole(@NonNull String role)
  {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q)
      return;
    Intent intent = Api29Role.createIntent(this, role);
    if (intent == null)
    {
      Toast.makeText(this, MotoI18n.t("Not supported on this phone"), Toast.LENGTH_LONG).show();
      return;
    }
    mSetupRole.launch(intent);
  }

  @androidx.annotation.RequiresApi(29)
  private static final class Api29Role
  {
    @Nullable
    static Intent createIntent(@NonNull Context c, @NonNull String role)
    {
      android.app.role.RoleManager rm = c.getSystemService(android.app.role.RoleManager.class);
      if (rm == null || !rm.isRoleAvailable(role))
        return null;
      return rm.createRequestRoleIntent(role);
    }
  }

  @NonNull
  private View splashCard()
  {
    LinearLayout card = bareCard();
    LinearLayout capRow = new LinearLayout(this);
    capRow.setGravity(Gravity.CENTER_VERTICAL);
    capRow.addView(caption("Splash"), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    capRow.addView(
        infoButton("Splash", MotoI18n.t("Shown when the screen turns on. Tap Light or Dark to pick a picture, such as ")
                                 + "your bike. It's cropped to fill the screen, so keep the lower right "
                                 + "clear for the loading bar."),
        new LinearLayout.LayoutParams(dp(48), dp(48)));
    card.addView(capRow);
    LinearLayout thumbs = new LinearLayout(this);
    mSplashLight = splashThumb(false);
    mSplashDark = splashThumb(true);
    thumbs.addView(splashSlot(MotoI18n.t("Light"), mSplashLight, !mColors.dark),
                   new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    thumbs.addView(new View(this), new LinearLayout.LayoutParams(dp(10), 1));
    thumbs.addView(splashSlot(MotoI18n.t("Dark"), mSplashDark, mColors.dark),
                   new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    card.addView(thumbs);
    mSplashStatus = text("", 14, false, mColors.textDim);
    mSplashStatus.setPadding(0, dp(4), 0, 0);
    card.addView(mSplashStatus);
    LinearLayout buttons = new LinearLayout(this);
    buttons.setPadding(0, dp(8), 0, dp(4));
    LinearLayout.LayoutParams lp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    lp.rightMargin = dp(8);
    buttons.addView(button(MotoI18n.t("Preview"), false, v -> previewSplash()), lp);
    buttons.addView(button(MotoI18n.t("Use default"), false, v -> {
                      MotoSplash.reset(this);
                      mSplashStatus.setText(MotoI18n.t("Back to the default splash."));
                      renderSplashThumbs();
                    }), lp);
    card.addView(buttons);
    renderSplashThumbs();
    return card;
  }

  @NonNull
  private ImageView splashThumb(boolean dark)
  {
    ImageView iv = new ImageView(this);
    iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
    iv.setClipToOutline(true);
    iv.setBackground(MotoColors.rounded(mColors.surfaceHigh, dp(12)));
    iv.setOnClickListener(v -> {
      mPickDark = dark;
      mSplashPicker.launch(new PickVisualMediaRequest.Builder()
                               .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                               .build());
    });
    return iv;
  }

  /// The ring marks the picture showing now, the one for the current theme.
  @NonNull
  private View splashSlot(@NonNull String label, @NonNull ImageView thumb, boolean now)
  {
    LinearLayout col = column();
    android.widget.FrameLayout ring = new android.widget.FrameLayout(this);
    ring.setPadding(dp(5), dp(5), dp(5), dp(5));
    if (now)
    {
      GradientDrawable d = new GradientDrawable();
      d.setCornerRadius(dp(17));
      d.setStroke(dp(3), mColors.accent);
      ring.setBackground(d);
    }
    ring.addView(thumb, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(72)));
    col.addView(ring);
    TextView t = text(now ? label + MotoI18n.t(" · now") : label, 14, true, mColors.text);
    t.setGravity(Gravity.CENTER);
    col.addView(t);
    return col;
  }

  private void renderSplashThumbs()
  {
    for (boolean dark : new boolean[] {false, true})
    {
      ImageView iv = dark ? mSplashDark : mSplashLight;
      android.graphics.Bitmap b = MotoSplash.thumbnail(this, dark);
      if (b == null && MotoSplash.hasCustom(this, !dark))
        b = MotoSplash.thumbnail(this, !dark);
      if (b == null)
      {
        android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
        o.inSampleSize = 8;
        b = android.graphics.BitmapFactory.decodeResource(
            getResources(),
            dark ? id.moto.nav.R.drawable.moto_splash_dark : id.moto.nav.R.drawable.moto_splash_light, o);
      }
      iv.setImageBitmap(b);
    }
  }

  private void previewSplash()
  {
    ViewGroup content = findViewById(android.R.id.content);
    MotoSplashView splash = new MotoSplashView(this);
    splash.setClickable(true);
    splash.setElevation(dp(40));
    content.addView(
        splash, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    splash.start(2000L);
    Runnable close =
        () -> splash.animate().alpha(0f).setDuration(300L).withEndAction(() -> content.removeView(splash)).start();
    splash.setOnClickListener(v -> close.run());
    new Handler(Looper.getMainLooper()).postDelayed(close, 2600L);
  }

  @NonNull
  private View statusCard()
  {
    LinearLayout card = bareCard();
    card.addView(caption(MotoI18n.t("Device")));
    String[] labels = {MotoI18n.t("Battery"),  MotoI18n.t("Batt °C"), MotoI18n.t("Voltage"), "CPU °C",
                       MotoI18n.t("RAM free"), MotoI18n.t("Storage")};
    for (int r = 0; r < 2; r++)
    {
      LinearLayout row = new LinearLayout(this);
      for (int c = 0; c < 3; c++)
      {
        LinearLayout tile = column();
        tile.setPadding(dp(10), dp(8), dp(10), dp(8));
        tile.setBackground(MotoColors.rounded(mColors.surfaceHigh, dp(14)));
        tile.addView(text(labels[r * 3 + c], 14, false, mColors.textDim));
        TextView value = text("—", 20, true, mColors.text);
        value.setSingleLine(true);
        tile.addView(value);
        mTiles[r * 3 + c] = value;
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = c > 0 ? dp(8) : 0;
        row.addView(tile, lp);
      }
      LinearLayout.LayoutParams lp =
          new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
      lp.topMargin = dp(8);
      card.addView(row, lp);
    }
    mStatus = text("", 14, false, mColors.textDim);
    mStatus.setPadding(0, dp(8), 0, dp(4));
    card.addView(mStatus);
    return card;
  }

  private void tile(int index, @NonNull String value, boolean warn)
  {
    mTiles[index].setText(value);
    mTiles[index].setTextColor(warn ? mColors.warn : mColors.text);
  }

  /// A tile turns amber when hot (over 45 °C) or low.
  private void renderStatus()
  {
    Intent b = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
    String state = "";
    if (b != null)
    {
      int level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) * 100
                / Math.max(1, b.getIntExtra(BatteryManager.EXTRA_SCALE, 100));
      float temp = b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f;
      int plugged = b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
      int status = b.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
      state = status == BatteryManager.BATTERY_STATUS_CHARGING ? MotoI18n.t("Charging · ")
            : status == BatteryManager.BATTERY_STATUS_FULL     ? MotoI18n.t("Full · ")
            : plugged != 0                                     ? MotoI18n.t("Plugged, not charging · ")
                                                               : MotoI18n.t("On battery · ");
      tile(0, level + "%", level < 20);
      tile(1, String.format(Locale.ENGLISH, "%.1f°", temp), temp > 45);
      tile(2, String.format(Locale.ENGLISH, "%.2f V", b.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) / 1000f), false);
    }
    float cpu = MotoThermal.cpuTemp();
    if (cpu > 0)
      tile(3, String.format(Locale.ENGLISH, "%.1f°", cpu), cpu > 45);
    ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
    if (am != null)
    {
      ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
      am.getMemoryInfo(mi);
      tile(4, String.format(Locale.ENGLISH, "%.1f GB", mi.availMem / 1e9), mi.lowMemory);
    }
    double free = new StatFs(Environment.getDataDirectory().getPath()).getAvailableBytes() / 1e9;
    tile(5, String.format(Locale.ENGLISH, "%.0f GB", free), free < 2);
    mStatus.setText(state + MotoI18n.t("up ") + SystemClock.elapsedRealtime() / 3_600_000L + " h");
  }

  private interface BoolSink
  {
    void set(boolean value);
  }

  @NonNull
  private LinearLayout column()
  {
    LinearLayout c = new LinearLayout(this);
    c.setOrientation(LinearLayout.VERTICAL);
    return c;
  }

  @NonNull
  private TextView text(@NonNull String s, int sp, boolean bold, int color)
  {
    TextView t = new TextView(this);
    t.setText(s);
    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, MotoUiScale.sp(this, sp));
    t.setTextColor(color);
    t.setEllipsize(TextUtils.TruncateAt.END);
    if (bold)
      t.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
    return t;
  }
}
