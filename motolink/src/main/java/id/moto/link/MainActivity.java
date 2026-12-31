package id.moto.link;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Dialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanResult;
import android.companion.AssociationRequest;
import android.companion.BluetoothLeDeviceFilter;
import android.companion.CompanionDeviceManager;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.IntentSender;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelUuid;
import android.os.Parcelable;
import android.provider.Settings;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.RequiresApi;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import id.moto.link.protocol.Forecast;
import id.moto.link.protocol.Messages;
import id.moto.link.protocol.Protocol;
import id.moto.link.protocol.ProtocolException;
import id.moto.link.protocol.Rides;
import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/// Option A 3-Tab Companion (`Bike` · `Rides` · `Settings`): BLE/CDM pairing, parked-bike radar/map,
/// live relay bento, rides list, and settings.
@SuppressLint("MissingPermission")
public final class MainActivity extends Activity implements LinkState.Listener, RidesRepo.Listener
{
  private static final String TAG = "MotoLink";
  private static final String STATE_TAB = "tab";
  private static final int REQ_NEARBY = 1;
  private static final int REQ_NOTIFICATIONS = 2;
  private static final int REQ_FIND = 5;
  private static final int REQ_ASSOCIATE = 3;
  private static final int REQ_LOCATION = 4;
  private static final int REQ_WATCH_NOTIF = 6;
  private static final int REQ_WATCH_TEST = 7;
  private static final long BOND_TIMEOUT_MS = 60_000L;
  static final String EXTRA_ADD_HEAD_UNIT = "add_head_unit";

  private Dialog mPinDialog;
  private Dialog mLastSheet;
  private final Handler mHandler = new Handler(Looper.getMainLooper());
  private LinkState mState;
  private RidesRepo mRidesRepo;
  private CompanionDeviceManager mCdm;
  private LinkTheme mTheme;
  private String mThemeMode;
  private boolean mDark;
  private int mBg, mCard, mText, mDim, mAccent, mOk, mWarn, mStroke, mSubtle;

  private int mTab;
  private boolean mResumed;
  private boolean mAskedRides;

  private ScrollView mScroll;
  private LinearLayout mRoot;
  private LinearLayout mTabBike;
  private LinearLayout mTabRides;
  private LinearLayout mTabSettings;
  private LinearLayout mBottomBar;
  private final ImageView[] mNavIcons = new ImageView[3];
  private final TextView[] mNavLabels = new TextView[3];

  // Tab 0 (Bike) views
  private LinearLayout mStatusCard;
  private View mStatusDot;
  private TextView mStatusLabel;
  private TextView mAppVerBadge;
  private TextView mStatusTitle;
  private TextView mStatusDetail;
  private LinearLayout mBatteryBadge;
  private TextView mBatteryVal;
  private TextView mBatterySub;
  private TextView mConnectNow;
  private TextView mPairCancel;
  private LinearLayout mUnitsBar;
  private TextView mUnitsText;
  private TextView mUnitsAction;
  private LinearLayout mNearbyWarnCard;
  private LinearLayout mBikeCard;
  private TextView mBikeOutdatedTag;
  private TextView mBikeStatusText;
  private TextView mBikeWhenText;
  private TextView mBikeHintText;
  private TextView mBikeStaleText;
  private FrameLayout mBikeMapFrame;
  private FrameLayout mBikeMapHost;
  private TextView mBikeMapPill;
  private MapPreview mBikeMap;
  private MapPreview mShareMap;
  private double mBikeMapLat = Double.NaN;
  private double mBikeMapLon = Double.NaN;
  private LinearLayout mBikeNoteBar;
  private ImageView mBikeNoteIcon;
  private TextView mBikeNoteText;
  private ImageView mBikeNoteThumb;
  private long mThumbMod = -1L;
  private LinearLayout mBikeButtonsRow;
  private TextView mBikeWalkBtn;
  private LinearLayout mBikeNoteBtn;
  private ImageView mBikeNoteBtnIcon;
  private TextView mBikeNoteBtnLabel;
  private LinearLayout mQueuedGpxStrip;
  private LinearLayout mBentoGrid;
  private LinearLayout mPlacesCard;

  // Tab 2 (Settings) views
  private LinearLayout mHeadUnitsCard;
  private LinearLayout mFeaturesCard;
  private LinearLayout mWatchCard;
  private LinearLayout mOnlineBox;
  private EditText mTomTomInput;
  private TextView mTomTomStatus;
  private LinearLayout mUpdateCard;
  private TextView mUpdateStatus;
  private TextView mUpdateButton;

  // Share bottom sheet
  private FrameLayout mShareScrim;
  private LinearLayout mShare;
  private int mShareSeq;
  private @androidx.annotation.Nullable Object mBackCallback;
  private boolean mBackRegistered;
  private @androidx.annotation.Nullable String mSendingPlaceId;
  private @androidx.annotation.Nullable String mSendingPlaceAction;
  private @androidx.annotation.Nullable LinearLayout mShareActionsHost;
  private @androidx.annotation.Nullable PlaceLink.Result mShareResult;
  private @androidx.annotation.Nullable String mSharePlaceName;
  private final Runnable mPlaceSendTimeout = () -> {
    if (isFinishing() || isDestroyed())
      return;
    if (mSendingPlaceId != null)
    {
      mSendingPlaceId = null;
      mSendingPlaceAction = null;
      Toast.makeText(this, I18n.t("Sends when RYDNEX connects"), Toast.LENGTH_SHORT).show();
      hideShare();
      render();
    }
  };

  // Pairing & permissions
  private boolean mPairingFailed;
  private long mBondStart;
  private Features mAwaiting;
  private String mPairingNote;
  private int mNewAssociationId = -1;
  private @androidx.annotation.Nullable BluetoothDevice mNewAssociationDevice;
  private BluetoothDevice mBonding;
  private boolean mReceiverRegistered;

  private final Runnable mBondTick = new Runnable() {
    @Override
    public void run()
    {
      BluetoothDevice bonding = mBonding;
      if (bonding != null && bonding.getBondState() == BluetoothDevice.BOND_BONDED)
      {
        onBonded(bonding);
        return;
      }
      render();
      if (mBonding != null)
        mHandler.postDelayed(this, 1000);
    }
  };

  private final Runnable mBondTimeout = ()
      -> pairingFailed(
          I18n.t("RYDNEX didn't answer Android's pairing prompt in time. Open Pair a phone on RYDNEX again, then try."));

  private final Runnable mTick = new Runnable() {
    @Override
    public void run()
    {
      render();
      mHandler.postDelayed(this, 30_000L);
    }
  };

  private final BroadcastReceiver mBondReceiver = new BroadcastReceiver() {
    @Override
    @SuppressWarnings("deprecation")
    public void onReceive(Context context, Intent intent)
    {
      BluetoothDevice device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
      BluetoothDevice bonding = mBonding;
      if (device == null || bonding == null || !device.getAddress().equalsIgnoreCase(bonding.getAddress()))
        return;
      int state = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.ERROR);
      int previous = intent.getIntExtra(BluetoothDevice.EXTRA_PREVIOUS_BOND_STATE, BluetoothDevice.ERROR);
      if (state == BluetoothDevice.BOND_BONDED)
        onBonded(bonding);
      else if (state == BluetoothDevice.BOND_NONE && previous == BluetoothDevice.BOND_BONDING)
        pairingFailed(I18n.t("Pairing was cancelled or the codes didn't match. Try again."));
    }
  };

  private int dp(int v)
  {
    return LinkTheme.dp(this, v);
  }

  @Override
  protected void onCreate(Bundle savedInstanceState)
  {
    super.onCreate(savedInstanceState);
    getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    I18n.init(this);
    mState = LinkState.get(this);
    mRidesRepo = RidesRepo.get(this);
    mCdm = getSystemService(CompanionDeviceManager.class);
    mThemeMode = LinkTheme.getMode(this);
    mTheme = LinkTheme.of(this);
    mDark = mTheme.dark;
    mBg = mTheme.bg;
    mCard = mTheme.card;
    mSubtle = mTheme.subtle;
    mStroke = mTheme.stroke;
    mText = mTheme.text;
    mDim = mTheme.dim;
    mAccent = mTheme.accent;
    mOk = mTheme.ok;
    mWarn = mTheme.warn;
    mTheme.applyWindow(this, mCard);

    mTab = savedInstanceState != null ? savedInstanceState.getInt(STATE_TAB, 0) : 0;
    if (mTab < 0 || mTab > 2)
      mTab = 0;

    LinearLayout chrome = new LinearLayout(this);
    chrome.setOrientation(LinearLayout.VERTICAL);
    chrome.setBackgroundColor(mBg);

    LinearLayout topBar = buildTopBar();
    chrome.addView(topBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                         ViewGroup.LayoutParams.WRAP_CONTENT));

    ScrollView scroll = new ScrollView(this);
    scroll.setFillViewport(true);
    mScroll = scroll;
    LinearLayout bodyHost = new LinearLayout(this);
    bodyHost.setOrientation(LinearLayout.VERTICAL);
    bodyHost.setPadding(dp(16), dp(8), dp(16), dp(24));
    mRoot = bodyHost;
    scroll.addView(bodyHost);

    mTabBike = new LinearLayout(this);
    mTabBike.setOrientation(LinearLayout.VERTICAL);
    buildBikeTab();
    bodyHost.addView(mTabBike, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                             ViewGroup.LayoutParams.WRAP_CONTENT));

    mTabRides = new LinearLayout(this);
    mTabRides.setOrientation(LinearLayout.VERTICAL);
    bodyHost.addView(mTabRides, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                              ViewGroup.LayoutParams.WRAP_CONTENT));

    mTabSettings = new LinearLayout(this);
    mTabSettings.setOrientation(LinearLayout.VERTICAL);
    buildSettingsTab();
    bodyHost.addView(mTabSettings, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                 ViewGroup.LayoutParams.WRAP_CONTENT));

    chrome.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

    View navDivider = new View(this);
    navDivider.setBackgroundColor(mStroke);
    chrome.addView(navDivider, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));

    mBottomBar = buildBottomBar();
    chrome.addView(mBottomBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                           ViewGroup.LayoutParams.WRAP_CONTENT));

    FrameLayout frame = new FrameLayout(this);
    frame.addView(chrome, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                       ViewGroup.LayoutParams.MATCH_PARENT));

    mShareScrim = new FrameLayout(this);
    mShareScrim.setBackgroundColor(0x99000000);
    mShareScrim.setVisibility(View.GONE);
    mShareScrim.setOnClickListener(v -> dismissShareSheet());
    mShare = new LinearLayout(this);
    mShare.setOrientation(LinearLayout.VERTICAL);
    mShare.setClickable(true);
    mShare.setPadding(dp(24), dp(12), dp(24), dp(24));
    GradientDrawable sheet = new GradientDrawable();
    sheet.setColor(mCard);
    sheet.setCornerRadii(new float[] {dp(22), dp(22), dp(22), dp(22), 0, 0, 0, 0});
    sheet.setStroke(Math.max(1, dp(1)), mStroke);
    mShare.setBackground(sheet);
    mShareScrim.addView(mShare, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                             ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
    frame.addView(mShareScrim);

    ViewCompat.setOnApplyWindowInsetsListener(chrome, (v, insets) -> {
      Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
      Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
      v.setPadding(bars.left, bars.top, bars.right, 0);
      mBottomBar.setPadding(0, dp(4), 0, bars.bottom + dp(4));
      int sheetBottom = Math.max(bars.bottom, ime.bottom);
      if (mShare != null)
        mShare.setPadding(dp(24), dp(12), dp(24), dp(24) + sheetBottom);
      if (ime.bottom > 0 && mTomTomInput != null && mTomTomInput.hasFocus())
      {
        int target = Math.max(0, mOnlineBox.getTop() - dp(24));
        scroll.post(() -> scroll.smoothScrollTo(0, target));
      }
      return WindowInsetsCompat.CONSUMED;
    });

    setContentView(frame);
    selectTab(mTab);

    if (savedInstanceState == null)
    {
      if (getIntent().getBooleanExtra(EXTRA_ADD_HEAD_UNIT, false))
        pair();
      else
        handleShare(getIntent());
    }
  }

  private LinearLayout buildTopBar()
  {
    LinearLayout top = new LinearLayout(this);
    top.setOrientation(LinearLayout.HORIZONTAL);
    top.setGravity(Gravity.CENTER_VERTICAL);
    top.setPadding(dp(16), dp(10), dp(16), dp(8));

    TextView mark = text("R", 15, true, 0xFFFFFFFF);
    mark.setGravity(Gravity.CENTER);
    mark.setBackground(LinkTheme.rounded(mAccent, 0, 0, dp(8)));
    LinearLayout.LayoutParams markLp = new LinearLayout.LayoutParams(dp(28), dp(28));
    markLp.rightMargin = dp(10);
    top.addView(mark, markLp);

    SpannableStringBuilder brand = new SpannableStringBuilder();
    brand.append("RYDNEX ");
    int linkStart = brand.length();
    brand.append("LINK");
    brand.setSpan(new ForegroundColorSpan(mAccent), linkStart, brand.length(), 0);
    TextView title = new TextView(this);
    title.setText(brand);
    title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
    title.setTypeface(Fonts.condensedBold(this));
    title.setTextColor(mText);
    title.setSingleLine(true);
    top.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

    top.addView(languageToggle());
    return top;
  }

  private LinearLayout buildBottomBar()
  {
    LinearLayout bar = new LinearLayout(this);
    bar.setOrientation(LinearLayout.HORIZONTAL);
    bar.setBackgroundColor(mCard);
    bar.setPadding(0, dp(4), 0, dp(4));

    String[] names = {I18n.t("Bike"), I18n.t("Rides"), I18n.t("Settings")};
    for (int i = 0; i < 3; i++)
    {
      final int idx = i;
      LinearLayout item = new LinearLayout(this);
      item.setOrientation(LinearLayout.VERTICAL);
      item.setGravity(Gravity.CENTER);
      item.setMinimumHeight(dp(54));
      item.setPadding(dp(4), dp(4), dp(4), dp(4));

      ImageView iv = new ImageView(this);
      iv.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
      item.addView(iv, new LinearLayout.LayoutParams(dp(24), dp(24)));
      mNavIcons[i] = iv;

      TextView tv = text(names[i], 12.5f, true, mDim);
      tv.setGravity(Gravity.CENTER);
      tv.setSingleLine(true);
      tv.setEllipsize(TextUtils.TruncateAt.END);
      tv.setPadding(0, dp(3), 0, 0);
      item.addView(tv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                                                     ViewGroup.LayoutParams.WRAP_CONTENT));
      mNavLabels[i] = tv;

      item.setOnClickListener(v -> selectTab(idx));
      bar.addView(item, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    }
    return bar;
  }

  private void selectTab(int tab)
  {
    mTab = tab;
    mTabBike.setVisibility(tab == 0 ? View.VISIBLE : View.GONE);
    mTabRides.setVisibility(tab == 1 ? View.VISIBLE : View.GONE);
    mTabSettings.setVisibility(tab == 2 ? View.VISIBLE : View.GONE);

    for (int i = 0; i < 3; i++)
    {
      boolean active = i == tab;
      int c = active ? mAccent : mDim;
      mNavIcons[i].setImageDrawable(LinkTheme.tabIcon(this, i, c));
      mNavLabels[i].setTextColor(c);
      mNavLabels[i].setTypeface(Typeface.create(Typeface.DEFAULT, active ? Typeface.BOLD : Typeface.NORMAL));
    }
    if (mScroll != null)
      mScroll.scrollTo(0, 0);
    if (tab == 1 && LinkService.isLinked() && !mAskedRides)
    {
      mAskedRides = true;
      mRidesRepo.requestList();
    }
    syncBackCallback();
    render();
  }

  private void buildBikeTab()
  {
    // 1. Hero Head-Unit Connection Card
    mStatusCard = card();
    LinearLayout statusHead = new LinearLayout(this);
    statusHead.setOrientation(LinearLayout.HORIZONTAL);
    statusHead.setGravity(Gravity.CENTER_VERTICAL);
    mStatusDot = new View(this);
    LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(9), dp(9));
    dotLp.rightMargin = dp(8);
    statusHead.addView(mStatusDot, dotLp);
    mStatusLabel = text("", 12, true, mAccent);
    mStatusLabel.setAllCaps(true);
    mStatusLabel.setLetterSpacing(0.08f);
    mStatusLabel.setSingleLine(true);
    mStatusLabel.setEllipsize(TextUtils.TruncateAt.END);
    statusHead.addView(mStatusLabel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    mAppVerBadge = text("", 11, true, mDim);
    mAppVerBadge.setPadding(dp(7), dp(2), dp(7), dp(2));
    mAppVerBadge.setBackground(mTheme.recessedBg(this, 6));
    mAppVerBadge.setVisibility(View.GONE);
    statusHead.addView(mAppVerBadge);
    mStatusCard.addView(statusHead);

    LinearLayout heroMid = new LinearLayout(this);
    heroMid.setOrientation(LinearLayout.HORIZONTAL);
    heroMid.setGravity(Gravity.CENTER_VERTICAL);
    heroMid.setPadding(0, dp(6), 0, 0);
    LinearLayout heroTitles = new LinearLayout(this);
    heroTitles.setOrientation(LinearLayout.VERTICAL);
    mStatusTitle = text("", 26, true, mText);
    mStatusTitle.setTypeface(Fonts.condensedBold(this));
    mStatusTitle.setSingleLine(true);
    mStatusTitle.setEllipsize(TextUtils.TruncateAt.END);
    heroTitles.addView(mStatusTitle);
    mStatusDetail = text("", 14, false, mDim);
    mStatusDetail.setPadding(0, dp(2), 0, 0);
    heroTitles.addView(mStatusDetail);
    heroMid.addView(heroTitles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

    mBatteryBadge = new LinearLayout(this);
    mBatteryBadge.setOrientation(LinearLayout.VERTICAL);
    mBatteryBadge.setGravity(Gravity.CENTER);
    mBatteryBadge.setPadding(dp(10), dp(6), dp(10), dp(6));
    mBatteryBadge.setBackground(mTheme.recessedBg(this, 10));
    mBatteryBadge.setVisibility(View.GONE);
    mBatteryVal = text("", 13, true, mText);
    mBatterySub = text("", 10, false, mDim);
    mBatteryBadge.addView(mBatteryVal);
    mBatteryBadge.addView(mBatterySub);
    LinearLayout.LayoutParams batLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                                                                     ViewGroup.LayoutParams.WRAP_CONTENT);
    batLp.leftMargin = dp(10);
    heroMid.addView(mBatteryBadge, batLp);
    mStatusCard.addView(heroMid);

    mConnectNow = mTheme.button(this, I18n.t("Connect now"), true, () -> LinkService.start(this, "manual"));
    LinearLayout.LayoutParams connLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                      ViewGroup.LayoutParams.WRAP_CONTENT);
    connLp.topMargin = dp(12);
    mStatusCard.addView(mConnectNow, connLp);

    mPairCancel = mTheme.button(this, I18n.t("Cancel"), false, this::cancelPairing);
    LinearLayout.LayoutParams cancelLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                        ViewGroup.LayoutParams.WRAP_CONTENT);
    cancelLp.topMargin = dp(10);
    mStatusCard.addView(mPairCancel, cancelLp);

    mUnitsBar = new LinearLayout(this);
    mUnitsBar.setOrientation(LinearLayout.HORIZONTAL);
    mUnitsBar.setGravity(Gravity.CENTER_VERTICAL);
    mUnitsBar.setPadding(dp(12), dp(9), dp(12), dp(9));
    mUnitsBar.setBackground(mTheme.recessedBg(this, 12));
    mUnitsText = text("", 13, false, mDim);
    mUnitsText.setSingleLine(true);
    mUnitsText.setEllipsize(TextUtils.TruncateAt.END);
    mUnitsBar.addView(mUnitsText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    mUnitsAction = text("", 13, true, mAccent);
    mUnitsAction.setSingleLine(true);
    LinearLayout.LayoutParams uaLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                                                                    ViewGroup.LayoutParams.WRAP_CONTENT);
    uaLp.leftMargin = dp(8);
    mUnitsBar.addView(mUnitsAction, uaLp);
    mUnitsBar.setOnClickListener(v -> startActivity(new Intent(this, HeadUnitsActivity.class)));
    LinearLayout.LayoutParams unitsLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                      ViewGroup.LayoutParams.WRAP_CONTENT);
    unitsLp.topMargin = dp(12);
    mStatusCard.addView(mUnitsBar, unitsLp);
    mTabBike.addView(mStatusCard);

    // Nearby devices warning card
    mNearbyWarnCard = card();
    mNearbyWarnCard.setBackground(LinkTheme.rounded(mCard, Math.max(1, dp(1)), mWarn, dp(18)));
    LinearLayout nwRow = new LinearLayout(this);
    nwRow.setOrientation(LinearLayout.HORIZONTAL);
    nwRow.setGravity(Gravity.CENTER_VERTICAL);
    LinearLayout nwTexts = new LinearLayout(this);
    nwTexts.setOrientation(LinearLayout.VERTICAL);
    nwTexts.addView(text(I18n.t("Nearby devices"), 15, true, mText));
    nwTexts.addView(text(I18n.t("To connect to RYDNEX"), 13, false, mDim));
    nwRow.addView(nwTexts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    nwRow.addView(mTheme.button(this, I18n.t("Allow"), true,
                                () -> requestPermissions(new String[] {Manifest.permission.BLUETOOTH_CONNECT}, REQ_NEARBY)));
    mNearbyWarnCard.addView(nwRow);
    mTabBike.addView(mNearbyWarnCard);

    // 2. Parked Bike Card (built ONCE to avoid MapLibre SurfaceView/TextureView detach races)
    mBikeCard = card();
    buildBikeCardViews();
    mTabBike.addView(mBikeCard);

    // Queued GPX strip
    mQueuedGpxStrip = card();
    mQueuedGpxStrip.setVisibility(View.GONE);
    mTabBike.addView(mQueuedGpxStrip);

    // 3. 2x2 Companion Relay Bento Grid
    mBentoGrid = new LinearLayout(this);
    mBentoGrid.setOrientation(LinearLayout.VERTICAL);
    mTabBike.addView(mBentoGrid);

    // 4. Recent Shared Places Card
    mPlacesCard = card();
    mTabBike.addView(mPlacesCard);
  }

  private void buildBikeCardViews()
  {
    LinearLayout head = new LinearLayout(this);
    head.setGravity(Gravity.CENTER_VERTICAL);
    head.addView(label(I18n.t("Parked bike")), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    mBikeOutdatedTag = text(I18n.t("May be outdated"), 11, true, mWarn);
    mBikeOutdatedTag.setPadding(dp(8), dp(2), dp(8), dp(2));
    mBikeOutdatedTag.setBackground(rounded((mWarn & 0x00FFFFFF) | 0x26000000, dp(8)));
    mBikeOutdatedTag.setVisibility(View.GONE);
    head.addView(mBikeOutdatedTag);
    mBikeCard.addView(head);

    mBikeStatusText = text("", 19, true, mText);
    mBikeStatusText.setPadding(0, dp(4), 0, 0);
    mBikeCard.addView(mBikeStatusText);

    mBikeWhenText = text("", 14, false, mDim);
    mBikeCard.addView(mBikeWhenText);

    mBikeHintText = text("", 14, false, mWarn);
    mBikeHintText.setPadding(0, dp(6), 0, 0);
    mBikeHintText.setVisibility(View.GONE);
    mBikeCard.addView(mBikeHintText);

    mBikeStaleText = text(I18n.t("RYDNEX hasn't sent a newer position since then."), 14, false, mDim);
    mBikeStaleText.setPadding(0, dp(6), 0, 0);
    mBikeStaleText.setVisibility(View.GONE);
    mBikeCard.addView(mBikeStaleText);

    mBikeMapFrame = new FrameLayout(this);
    mBikeMapHost = new FrameLayout(this);
    mBikeMapFrame.addView(mBikeMapHost, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                    ViewGroup.LayoutParams.MATCH_PARENT));

    mBikeMapPill = text("", 12, true, mText);
    mBikeMapPill.setSingleLine(true);
    mBikeMapPill.setEllipsize(TextUtils.TruncateAt.END);
    mBikeMapPill.setPadding(dp(10), dp(5), dp(10), dp(5));
    mBikeMapPill.setBackground(LinkTheme.rounded(mCard, Math.max(1, dp(1)), mStroke, dp(10)));
    FrameLayout.LayoutParams pillLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                                                                  ViewGroup.LayoutParams.WRAP_CONTENT,
                                                                  Gravity.BOTTOM | Gravity.START);
    pillLp.setMargins(dp(8), 0, dp(8), dp(8));
    mBikeMapFrame.addView(mBikeMapPill, pillLp);

    LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(136));
    mlp.topMargin = dp(10);
    mBikeCard.addView(mBikeMapFrame, mlp);

    mBikeNoteBar = new LinearLayout(this);
    mBikeNoteBar.setOrientation(LinearLayout.HORIZONTAL);
    mBikeNoteBar.setGravity(Gravity.CENTER_VERTICAL);
    mBikeNoteBar.setMinimumHeight(dp(52));
    mBikeNoteBar.setPadding(dp(12), dp(8), dp(12), dp(8));
    mBikeNoteBar.setBackground(mTheme.recessedBg(this, 14));
    mBikeNoteBar.setOnClickListener(v -> startActivity(new Intent(this, BikeNoteActivity.class)));

    mBikeNoteIcon = new ImageView(this);
    mBikeNoteIcon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
    LinearLayout.LayoutParams niLp = new LinearLayout.LayoutParams(dp(30), dp(20));
    niLp.rightMargin = dp(10);
    mBikeNoteBar.addView(mBikeNoteIcon, niLp);

    mBikeNoteText = text("", 15, false, mText);
    mBikeNoteText.setMaxLines(2);
    mBikeNoteText.setEllipsize(TextUtils.TruncateAt.END);
    mBikeNoteBar.addView(mBikeNoteText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

    mBikeNoteThumb = new ImageView(this);
    mBikeNoteThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
    mBikeNoteThumb.setClipToOutline(true);
    mBikeNoteThumb.setBackground(LinkTheme.rounded(mSubtle, 0, 0, dp(8)));
    LinearLayout.LayoutParams thLp = new LinearLayout.LayoutParams(dp(38), dp(38));
    thLp.leftMargin = dp(8);
    mBikeNoteBar.addView(mBikeNoteThumb, thLp);

    TextView nbChev = text("›", 20, false, mDim);
    nbChev.setPadding(dp(8), 0, 0, 0);
    mBikeNoteBar.addView(nbChev);

    LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                   ViewGroup.LayoutParams.WRAP_CONTENT);
    barLp.topMargin = dp(10);
    mBikeCard.addView(mBikeNoteBar, barLp);

    mBikeButtonsRow = new LinearLayout(this);
    mBikeButtonsRow.setOrientation(LinearLayout.HORIZONTAL);
    mBikeButtonsRow.setPadding(0, dp(10), 0, 0);
    mBikeWalkBtn = mTheme.button(this, I18n.t("Walk to bike"), true, null);
    mBikeWalkBtn.setMinHeight(dp(50));
    mBikeButtonsRow.addView(mBikeWalkBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

    mBikeNoteBtn = new LinearLayout(this);
    mBikeNoteBtn.setOrientation(LinearLayout.HORIZONTAL);
    mBikeNoteBtn.setGravity(Gravity.CENTER);
    mBikeNoteBtn.setMinimumHeight(dp(50));
    mBikeNoteBtn.setPadding(dp(12), dp(10), dp(12), dp(10));
    mBikeNoteBtn.setOnClickListener(v -> startActivity(new Intent(this, BikeNoteActivity.class)));
    mBikeNoteBtnIcon = new ImageView(this);
    mBikeNoteBtnIcon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
    mBikeNoteBtn.addView(mBikeNoteBtnIcon, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(20)));
    mBikeNoteBtnLabel = text("", 15.5f, true, mText);
    mBikeNoteBtnLabel.setSingleLine(true);
    mBikeNoteBtnLabel.setEllipsize(TextUtils.TruncateAt.END);
    mBikeNoteBtnLabel.setPadding(dp(8), 0, 0, 0);
    mBikeNoteBtn.addView(mBikeNoteBtnLabel);

    LinearLayout.LayoutParams nbLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
    nbLp.leftMargin = dp(10);
    mBikeButtonsRow.addView(mBikeNoteBtn, nbLp);
    mBikeCard.addView(mBikeButtonsRow);
  }

  private void buildSettingsTab()
  {
    TextView header = text(I18n.t("Settings & Relay"), 22, true, mText);
    header.setTypeface(Fonts.condensedBold(this));
    header.setPadding(dp(2), dp(2), dp(2), dp(12));
    mTabSettings.addView(header);

    // 1. Appearance Card
    LinearLayout appCard = card();
    appCard.addView(label(I18n.t("Appearance")));
    LinearLayout themeRow = new LinearLayout(this);
    themeRow.setOrientation(LinearLayout.HORIZONTAL);
    themeRow.setGravity(Gravity.CENTER_VERTICAL);
    themeRow.setPadding(0, dp(8), 0, 0);
    themeRow.addView(text(I18n.t("Theme"), 16, true, mText),
                     new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    LinearLayout seg = new LinearLayout(this);
    seg.setOrientation(LinearLayout.HORIZONTAL);
    seg.setPadding(dp(3), dp(3), dp(3), dp(3));
    seg.setBackground(mTheme.recessedBg(this, 12));
    String cur = LinkTheme.getMode(this);
    seg.addView(themePill(I18n.t("Auto"), LinkTheme.MODE_AUTO, cur));
    seg.addView(themePill(I18n.t("Light"), LinkTheme.MODE_LIGHT, cur));
    seg.addView(themePill(I18n.t("Dark"), LinkTheme.MODE_DARK, cur));
    themeRow.addView(seg);
    appCard.addView(themeRow);
    mTabSettings.addView(appCard);

    // 2. Head Units Card
    mHeadUnitsCard = card();
    mTabSettings.addView(mHeadUnitsCard);

    // 3. Features Card
    mFeaturesCard = card();
    mTabSettings.addView(mFeaturesCard);

    // 4. Watch Turn Alerts Card
    mWatchCard = card();
    mTabSettings.addView(mWatchCard);

    // 5. Live Traffic Card
    mOnlineBox = card();
    mTabSettings.addView(mOnlineBox);

    // 5. App Update Card
    mUpdateCard = card();
    mUpdateButton = mTheme.button(this, I18n.t("Check"), false, this::checkUpdate);
    LinearLayout uRow = setupRow(
        null, "RYDNEX LINK v" + BuildConfig.VERSION_NAME,
        I18n.t("Tap Check to look for updates on GitHub"),
        mDim, mUpdateButton);
    mUpdateStatus = (TextView) ((LinearLayout) uRow.getChildAt(0)).getChildAt(1);
    mUpdateCard.addView(uRow);
    mTabSettings.addView(mUpdateCard);
  }

  private TextView themePill(String label, String mode, String current)
  {
    boolean active = mode.equals(current);
    TextView t = text(label, 12, true, active ? 0xFFFFFFFF : mDim);
    t.setPadding(dp(11), dp(6), dp(11), dp(6));
    t.setBackground(active ? LinkTheme.rounded(mAccent, 0, 0, dp(9)) : null);
    t.setOnClickListener(v -> {
      if (!mode.equals(LinkTheme.getMode(this)))
      {
        LinkTheme.setMode(this, mode);
        recreate();
      }
    });
    return t;
  }

  @Override
  protected void onSaveInstanceState(Bundle outState)
  {
    super.onSaveInstanceState(outState);
    outState.putInt(STATE_TAB, mTab);
  }

  @Override
  protected void onStart()
  {
    super.onStart();
    mRidesRepo.addListener(this);
    if (mBikeMap != null)
      mBikeMap.onStart();
    if (mShareMap != null)
      mShareMap.onStart();
    if (LinkService.isLinked() && (!mAskedRides || mTab == 1))
    {
      mAskedRides = true;
      mRidesRepo.requestList();
    }
  }

  @Override
  protected void onResume()
  {
    super.onResume();
    if (mTheme != null && (!LinkTheme.getMode(this).equals(mThemeMode) || LinkTheme.isDark(this) != mDark))
    {
      recreate();
      return;
    }
    mResumed = true;
    if (mBikeMap != null)
      mBikeMap.onResume();
    if (mShareMap != null)
      mShareMap.onResume();
    mState.addListener(this);
    checkPendingPlaceSend();
    onBackFromSettings();
    WeatherUpdater.update(this);
    mHandler.post(mTick);
    render();
  }

  @Override
  protected void onPause()
  {
    mResumed = false;
    if (mBikeMap != null)
      mBikeMap.onPause();
    if (mShareMap != null)
      mShareMap.onPause();
    super.onPause();
    mState.removeListener(this);
    mHandler.removeCallbacks(mTick);
  }

  @Override
  protected void onStop()
  {
    if (mBikeMap != null)
      mBikeMap.onStop();
    if (mShareMap != null)
      mShareMap.onStop();
    mRidesRepo.removeListener(this);
    super.onStop();
  }

  @Override
  public void onLowMemory()
  {
    super.onLowMemory();
    if (mBikeMap != null)
      mBikeMap.onLowMemory();
    if (mShareMap != null)
      mShareMap.onLowMemory();
  }

  @Override
  protected void onDestroy()
  {
    unregisterBackCallback();
    unregisterBondReceiverIfNeeded();
    mHandler.removeCallbacksAndMessages(null);
    if (mPinDialog != null)
      mPinDialog.dismiss();
    if (mLastSheet != null)
      mLastSheet.dismiss();
    if (mBikeMap != null)
    {
      mBikeMap.onDestroy();
      mBikeMap = null;
    }
    destroyShareMap();
    super.onDestroy();
  }

  @Override
  public void onLinkStateChanged()
  {
    if (isFinishing() || isDestroyed())
      return;
    checkPendingPlaceSend();
    render();
  }

  @Override
  public void onRidesChanged()
  {
    render();
  }

  @Override
  protected void onNewIntent(Intent intent)
  {
    super.onNewIntent(intent);
    if (intent.getBooleanExtra(EXTRA_ADD_HEAD_UNIT, false))
    {
      selectTab(0);
      pair();
      return;
    }
    handleShare(intent);
  }

  private void clearInFlightPlaceWithToast()
  {
    if (mSendingPlaceId != null)
    {
      mHandler.removeCallbacks(mPlaceSendTimeout);
      mSendingPlaceId = null;
      mSendingPlaceAction = null;
      Toast.makeText(this, I18n.t("Previous item continues sending in background"), Toast.LENGTH_SHORT).show();
    }
  }

  private void dismissShareSheet()
  {
    clearInFlightPlaceWithToast();
    hideShare();
  }

  private boolean handleBack()
  {
    if (mShareScrim.getVisibility() == View.VISIBLE)
    {
      dismissShareSheet();
      return true;
    }
    if (mTab != 0)
    {
      selectTab(0);
      return true;
    }
    return false;
  }

  private void syncBackCallback()
  {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU)
      return;
    boolean want = mTab != 0 || (mShareScrim != null && mShareScrim.getVisibility() == View.VISIBLE);
    if (want && !mBackRegistered)
    {
      mBackCallback = Api33Back.register(this, this::handleBack, mBackCallback);
      mBackRegistered = true;
    }
    else if (!want && mBackRegistered)
    {
      unregisterBackCallback();
    }
  }

  private void unregisterBackCallback()
  {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && mBackRegistered && mBackCallback != null)
    {
      Api33Back.unregister(this, mBackCallback);
      mBackRegistered = false;
    }
  }

  @Override
  @SuppressWarnings("deprecation")
  public void onBackPressed()
  {
    if (!handleBack())
      super.onBackPressed();
  }

  // ---- Shared places ----

  private void handleShare(Intent intent)
  {
    String text = sharedText(intent);
    if (text == null)
      return;
    clearInFlightPlaceWithToast();
    int seq = ++mShareSeq;
    startSheet();
    TextView finding = text(I18n.t("Finding the location…"), 18, true, mText);
    finding.setPadding(0, dp(6), 0, dp(4));
    mShare.addView(finding);
    openSheet();
    PlaceResolver resolver = new PlaceResolver(mRoot);
    new Thread(() -> {
      PlaceLink.Result r = null;
      try
      {
        r = PlaceLink.parse(text, resolver);
      }
      catch (IOException | RuntimeException e)
      {
        Log.w(TAG, "Couldn't open the shared link", e);
      }
      PlaceLink.Result found = r;
      runOnUiThread(() -> {
        if (!isDestroyed() && seq == mShareSeq)
          showShared(found);
      });
    }, "share").start();
  }

  private static String sharedText(Intent intent)
  {
    if (intent == null)
      return null;
    if (Intent.ACTION_VIEW.equals(intent.getAction()))
      return intent.getData() == null ? null : intent.getData().toString();
    if (!Intent.ACTION_SEND.equals(intent.getAction()))
      return null;
    CharSequence text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
    String subject = intent.getStringExtra(Intent.EXTRA_SUBJECT);
    if (text == null)
      return subject;
    return subject != null && !text.toString().contains(subject) ? subject + "\n" + text : text.toString();
  }

  private void showShared(PlaceLink.Result r)
  {
    startSheet();
    if (r == null)
    {
      TextView fail = text(I18n.t("Couldn't find a location in this link"), 20, true, mText);
      fail.setTypeface(Fonts.condensedBold(this));
      fail.setPadding(0, dp(6), 0, dp(14));
      mShare.addView(fail);
      mShare.addView(sheetButton(I18n.t("Close"), false, v -> hideShare()), fill(0));
      return;
    }
    String placeName = r.name.isEmpty() ? I18n.t("Shared place") : r.name;
    TextView name = text(placeName, 26, true, mText);
    name.setTypeface(Fonts.condensedBold(this));
    name.setPadding(0, dp(6), 0, dp(6));
    mShare.addView(name);
    if (!r.addr.isEmpty())
      mShare.addView(text(r.addr, 15, false, mDim));
    TextView coords = text(String.format(Locale.ROOT, "%.5f, %.5f · %s", r.lat, r.lon,
                                         r.exact ? I18n.t("exact pin") : I18n.t("approximate")),
                           14, false, mDim);
    coords.setTypeface(Fonts.mono(this));
    coords.setPadding(0, dp(8), 0, dp(12));
    mShare.addView(coords);
    MapPreview map = new MapPreview(this, r.lat, r.lon, mSubtle, mAccent, mDark);
    LinearLayout.LayoutParams mapLp = fill(0);
    mapLp.height = dp(170);
    mapLp.bottomMargin = dp(14);
    mShare.addView(map, mapLp);
    mShareMap = map;
    if (mResumed)
    {
      mShareMap.onStart();
      mShareMap.onResume();
    }

    boolean linked = LinkService.isLinked();
    LinearLayout chip = new LinearLayout(this);
    chip.setOrientation(LinearLayout.HORIZONTAL);
    chip.setGravity(Gravity.CENTER_VERTICAL);
    chip.setPadding(dp(12), dp(6), dp(14), dp(6));
    chip.setBackground(mTheme.recessedBg(this, 16));
    View dot = new View(this);
    dot.setBackground(rounded(linked ? mOk : mWarn, dp(5)));
    LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(10), dp(10));
    dotLp.rightMargin = dp(8);
    chip.addView(dot, dotLp);
    chip.addView(text(linked ? I18n.t("RYDNEX connected") : I18n.t("Sends when RYDNEX connects"), 13, true, mText));
    LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                                                                     ViewGroup.LayoutParams.WRAP_CONTENT);
    chipLp.bottomMargin = dp(14);
    mShare.addView(chip, chipLp);

    mShareResult = r;
    mSharePlaceName = placeName;
    LinearLayout actionsHost = new LinearLayout(this);
    actionsHost.setOrientation(LinearLayout.VERTICAL);
    mShareActionsHost = actionsHost;
    mShare.addView(actionsHost, fill(0));
    populateShareActionButtons();
  }

  private void populateShareActionButtons()
  {
    LinearLayout host = mShareActionsHost;
    PlaceLink.Result r = mShareResult;
    String placeName = mSharePlaceName;
    if (host == null || r == null || placeName == null)
      return;
    host.removeAllViews();
    host.addView(sheetButton(I18n.t("Navigate"), true, v -> sendShared(r, placeName, Messages.Place.NAVIGATE)), fill(0));
    LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.HORIZONTAL);
    LinearLayout.LayoutParams left = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    row.addView(sheetButton(I18n.t("Show on map"), false, v -> sendShared(r, placeName, Messages.Place.SHOW)), left);
    LinearLayout.LayoutParams right = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    right.leftMargin = dp(12);
    row.addView(sheetButton(I18n.t("Save place"), false, v -> sendShared(r, placeName, Messages.Place.SAVE)), right);
    host.addView(row, fill(dp(12)));
  }

  private void showShareInFlight(String action)
  {
    LinearLayout host = mShareActionsHost;
    if (host == null)
      return;
    host.removeAllViews();
    LinearLayout box = new LinearLayout(this);
    box.setOrientation(LinearLayout.HORIZONTAL);
    box.setGravity(Gravity.CENTER_VERTICAL);
    box.setMinimumHeight(dp(56));
    box.setPadding(dp(16), dp(16), dp(16), dp(16));
    box.setBackground(mTheme.recessedBg(this, 16));

    android.widget.ProgressBar spinner = new android.widget.ProgressBar(this);
    spinner.setIndeterminate(true);
    spinner.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(mAccent));
    LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(dp(24), dp(24));
    spLp.rightMargin = dp(14);
    box.addView(spinner, spLp);

    String statusText;
    if (Messages.Place.NAVIGATE.equals(action))
      statusText = I18n.t("Calculating route on RYDNEX…");
    else if (Messages.Place.SAVE.equals(action))
      statusText = I18n.t("Saving place on RYDNEX…");
    else
      statusText = I18n.t("Showing on RYDNEX map…");

    TextView status = text(statusText, 15, true, mText);
    box.addView(status, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    host.addView(box, fill(0));
  }

  private void checkPendingPlaceSend()
  {
    String sendingId = mSendingPlaceId;
    if (sendingId == null)
      return;
    Messages.Ack ack = mState.lastPlaceAck(sendingId);
    if (ack != null)
    {
      String action = mSendingPlaceAction;
      mHandler.removeCallbacks(mPlaceSendTimeout);
      mSendingPlaceId = null;
      mSendingPlaceAction = null;
      if (ack.ok)
      {
        String doneMsg;
        if (Messages.Place.NAVIGATE.equals(action))
          doneMsg = I18n.t("Route ready on RYDNEX ✓");
        else if (Messages.Place.SAVE.equals(action))
          doneMsg = I18n.t("Saved on RYDNEX ✓");
        else
          doneMsg = I18n.t("Shown on RYDNEX map ✓");
        Toast.makeText(this, doneMsg, Toast.LENGTH_SHORT).show();
        hideShare();
      }
      else
      {
        populateShareActionButtons();
        String errMsg = "no_gps".equals(ack.error)
            ? I18n.t("RYDNEX is waiting for a GPS fix")
            : I18n.t("RYDNEX couldn't calculate a route (check offline map)");
        Toast.makeText(this, errMsg, Toast.LENGTH_LONG).show();
      }
      return;
    }
    if (!LinkService.isLinked())
    {
      mHandler.removeCallbacks(mPlaceSendTimeout);
      mSendingPlaceId = null;
      mSendingPlaceAction = null;
      Toast.makeText(this, I18n.t("Sends when RYDNEX connects"), Toast.LENGTH_SHORT).show();
      hideShare();
    }
  }

  private TextView sheetButton(String label, boolean primary, View.OnClickListener onClick)
  {
    TextView b = mTheme.button(this, label, primary, null);
    b.setTextSize(TypedValue.COMPLEX_UNIT_SP, primary ? 16 : 15);
    b.setPadding(dp(16), dp(14), dp(16), dp(14));
    b.setOnClickListener(onClick);
    return b;
  }

  private void sendShared(PlaceLink.Result r, String name, String action)
  {
    String id = PlaceQueue.newId();
    Messages.Place place = new Messages.Place(id, name, r.addr, r.lat, r.lon, r.exact, action);
    if (!LinkService.isLinked())
    {
      LinkService.sendPlace(this, place);
      Toast.makeText(this, I18n.t("Sends when RYDNEX connects"), Toast.LENGTH_SHORT).show();
      hideShare();
      render();
      return;
    }
    mSendingPlaceId = id;
    mSendingPlaceAction = action;
    showShareInFlight(action);
    mHandler.removeCallbacks(mPlaceSendTimeout);
    mHandler.postDelayed(mPlaceSendTimeout, 15_000L);
    LinkService.sendPlace(this, place);
    render();
  }

  private void openSheet()
  {
    mShareScrim.animate().cancel();
    if (mShareScrim.getVisibility() != View.VISIBLE)
    {
      mShareScrim.setVisibility(View.VISIBLE);
      mShareScrim.setAlpha(0f);
      mShare.setTranslationY(dp(400));
      mShare.animate().translationY(0f).setDuration(220L).start();
    }
    syncBackCallback();
    mShareScrim.animate().alpha(1f).setDuration(150L).start();
  }

  private void destroyShareMap()
  {
    if (mShareMap != null)
    {
      mShareMap.onPause();
      mShareMap.onStop();
      mShareMap.onDestroy();
      mShareMap = null;
    }
  }

  private void startSheet()
  {
    mHandler.removeCallbacks(mPlaceSendTimeout);
    mSendingPlaceId = null;
    mSendingPlaceAction = null;
    mShareActionsHost = null;
    destroyShareMap();
    mShare.removeAllViews();
    View grab = new View(this);
    grab.setBackground(rounded(mStroke, dp(2)));
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(36), dp(4));
    lp.gravity = Gravity.CENTER_HORIZONTAL;
    lp.bottomMargin = dp(18);
    mShare.addView(grab, lp);
    TextView label = label(I18n.t("Send to RYDNEX"));
    label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
    label.setLetterSpacing(0.1f);
    mShare.addView(label);
  }

  private void hideShare()
  {
    ++mShareSeq;
    mHandler.removeCallbacks(mPlaceSendTimeout);
    mSendingPlaceId = null;
    mSendingPlaceAction = null;
    mShareActionsHost = null;
    mShareScrim.animate().alpha(0f).setDuration(150L).withEndAction(() -> {
      if (isFinishing() || isDestroyed())
        return;
      mShareScrim.setVisibility(View.GONE);
      destroyShareMap();
      syncBackCallback();
    }).start();
  }

  // ---- Rendering ----

  private boolean isForgotten()
  {
    LinkState.HeadUnit u = mState.unit(mState.address());
    return u != null && u.forgotten;
  }

  private void render()
  {
    showPinRefusal();
    SimpleDateFormat hm = new SimpleDateFormat("HH:mm", I18n.locale());
    if (mTab == 0)
      renderBikeTab(hm);
    else if (mTab == 1)
      renderRidesTab();
    else
      renderSettingsTab();
  }

  private void renderBikeTab(SimpleDateFormat hm)
  {
    String label;
    String title = mState.headName();
    StringBuilder detail = new StringBuilder();
    int labelColor = mAccent;
    boolean warnBorder = false;

    switch (mState.status())
    {
    case NOT_PAIRED:
      label = I18n.t("Not paired");
      title = I18n.t("Pair your Head Unit");
      if (mBonding != null)
      {
        long left = Math.max(0, mBondStart + BOND_TIMEOUT_MS - System.currentTimeMillis()) / 1000;
        label = String.format(Locale.ENGLISH, I18n.t("Pairing · %d:%02d"), left / 60, left % 60);
        title = I18n.t("Pairing with RYDNEX");
        detail.append(I18n.t("PIN typed ✓\nOn RYDNEX, tap Pair when Android asks."));
      }
      else if (mPairingFailed)
      {
        label = I18n.t("Pairing didn't finish");
        labelColor = mWarn;
        warnBorder = true;
      }
      else if (mPairingNote == null)
        detail.append(I18n.t("On RYDNEX open Settings → Phone link → Pair a phone, then tap Pair here."));
      break;
    case CONNECTED:
      label = I18n.t("Connected · Encrypted BLE");
      labelColor = mOk;
      detail.append(I18n.t("since ")).append(hm.format(new Date(mState.connectedSince())));
      break;
    case CONNECTING:
      label = I18n.t("Connecting");
      detail.append(lastSeen(hm));
      break;
    case BLUETOOTH_OFF:
      label = I18n.t("Bluetooth is off");
      labelColor = mWarn;
      warnBorder = true;
      detail.append(I18n.t("Turn Bluetooth on to link with RYDNEX."));
      break;
    case REPAIR_NEEDED:
      warnBorder = true;
      if (isForgotten())
      {
        label = I18n.t("Forgotten");
        detail.append(I18n.t("RYDNEX removed this phone. On RYDNEX open Settings → Phone link → Pair a phone, then tap ")
                      + I18n.t("Pair here."));
        break;
      }
      label = I18n.t("Not accepted");
      detail.append(I18n.t("RYDNEX uses another phone. On RYDNEX open Settings → Phone link, tap Use next to ")
                    + I18n.t("this phone, then Connect now. If that doesn't help, pair again."));
      break;
    case UPDATE_NEEDED:
      label = I18n.t("Update needed");
      detail.append(I18n.t("RYDNEX speaks protocol v")).append(mState.headVersion()).append(I18n.t(", this app v"))
          .append(Protocol.VERSION).append(I18n.t(". Update the older one."));
      break;
    default:
      label = I18n.t("Waiting");
      detail.append(lastSeen(hm)).append(I18n.t("\nConnects by itself when the bike is on."));
    }

    mStatusCard.setBackground(warnBorder ? LinkTheme.rounded(mCard, Math.max(1, dp(1)), mWarn, dp(18))
                                         : mTheme.cardBg(this));
    mStatusLabel.setText(label);
    mStatusLabel.setTextColor(labelColor);
    mStatusDot.setBackground(rounded(labelColor, dp(5)));
    mStatusTitle.setText(title);
    if (mPairingNote != null)
      detail.append(detail.length() > 0 ? "\n" : "").append(mPairingNote);
    mStatusDetail.setText(detail);

    if (!mState.headApp().isEmpty() && mState.isPaired())
    {
      mAppVerBadge.setText("v" + mState.headApp());
      mAppVerBadge.setVisibility(View.VISIBLE);
    }
    else
      mAppVerBadge.setVisibility(View.GONE);

    if (mState.status() == LinkState.Status.CONNECTED && mState.headBattery() >= 0)
    {
      mBatteryVal.setText("\u26A1 " + mState.headBattery() + "%");
      mBatterySub.setText(mState.headCharging() ? I18n.t("Charging") : I18n.t("Battery"));
      mBatteryBadge.setVisibility(View.VISIBLE);
    }
    else
      mBatteryBadge.setVisibility(View.GONE);

    LinkState.Status s = mState.status();
    boolean pairing = s == LinkState.Status.NOT_PAIRED || (s == LinkState.Status.REPAIR_NEEDED && isForgotten());
    mConnectNow.setText(pairing ? mPairingFailed ? I18n.t("Try again") : I18n.t("Pair with RYDNEX") : I18n.t("Connect now"));
    mConnectNow.setOnClickListener(pairing ? v -> pair() : v -> LinkService.start(this, "manual"));
    mConnectNow.setVisibility(mBonding == null
                                      && (pairing || s == LinkState.Status.WAITING
                                          || s == LinkState.Status.BLUETOOTH_OFF
                                          || s == LinkState.Status.REPAIR_NEEDED)
                                  ? View.VISIBLE
                                  : View.GONE);
    mPairCancel.setVisibility(mBonding != null ? View.VISIBLE : View.GONE);
    renderUnitsRow();

    mNearbyWarnCard.setVisibility(LinkService.hasPermission(this) ? View.GONE : View.VISIBLE);

    renderBikeCard();
    renderQueuedGpx(hm);
    renderBentoGrid(hm);
    renderPlaces(hm);
  }

  private void renderUnitsRow()
  {
    List<LinkState.HeadUnit> units = mState.units();
    if (units.isEmpty())
    {
      mUnitsBar.setVisibility(View.GONE);
      return;
    }
    mUnitsBar.setVisibility(View.VISIBLE);
    StringBuilder names = new StringBuilder();
    for (int i = 0; i < units.size(); i++)
    {
      if (i > 0)
        names.append(" · ");
      names.append(units.get(i).name);
    }
    SpannableStringBuilder sb = new SpannableStringBuilder();
    String prefix = I18n.t("Paired head units") + ": ";
    sb.append(prefix);
    sb.setSpan(new ForegroundColorSpan(mDim), 0, prefix.length(), 0);
    int namesStart = sb.length();
    sb.append(names);
    sb.setSpan(new ForegroundColorSpan(mText), namesStart, sb.length(), 0);
    sb.setSpan(new StyleSpan(Typeface.BOLD), namesStart, sb.length(), 0);
    mUnitsText.setText(sb);
    mUnitsAction.setText(units.size() > 1 ? I18n.t("Switch ›") : I18n.t("Manage") + " ›");
  }

  private void renderBikeCard()
  {
    BikeStore store = BikeStore.get(this);
    BikeStore.Pos pos = store.pos();
    boolean show = mState.isPaired() && Features.isOn(this, Features.BIKE) && pos != null;
    mBikeCard.setVisibility(show ? View.VISIBLE : View.GONE);
    if (!show)
      return;

    long ageMs = Math.max(0, System.currentTimeMillis() - pos.fixTime);
    boolean stale = ageMs > 48L * 3_600_000L;
    mBikeOutdatedTag.setVisibility(
        pos.parked && calendarDayDiff(pos.fixTime, System.currentTimeMillis()) >= 7 ? View.VISIBLE : View.GONE);
    mBikeStaleText.setVisibility(stale ? View.VISIBLE : View.GONE);

    String when = new SimpleDateFormat("EEE d MMM · HH:mm", I18n.locale()).format(new Date(pos.fixTime));
    if (!pos.parked)
    {
      mBikeStatusText.setText(ageMs <= 120_000 ? I18n.t("Riding")
                                               : I18n.t("Last seen riding ") + ageSuffix(pos.fixTime));
      mBikeWhenText.setText(when);
      mBikeHintText.setVisibility(View.GONE);
      mBikeMapFrame.setVisibility(View.GONE);
      mBikeNoteBar.setVisibility(View.GONE);
      mBikeButtonsRow.setVisibility(View.GONE);
      return;
    }

    String ageStr = ageMs < 60_000 ? I18n.t("Parked just now") : I18n.t("Parked ") + ageSuffix(pos.fixTime);
    mBikeStatusText.setText(ageStr);
    mBikeWhenText.setText(when);

    if (pos.approximate())
    {
      mBikeHintText.setText(I18n.t("GPS was lost ") + (pos.accuracyM > 0 ? pos.accuracyM + " m " : "")
                                + I18n.t("from here: probably indoors."));
      mBikeHintText.setVisibility(View.VISIBLE);
    }
    else
    {
      mBikeHintText.setVisibility(View.GONE);
    }

    mBikeMapFrame.setVisibility(View.VISIBLE);
    mBikeButtonsRow.setVisibility(View.VISIBLE);

    if (mBikeMap == null || Math.abs(mBikeMapLat - pos.lat) >= 1e-6 || Math.abs(mBikeMapLon - pos.lon) >= 1e-6)
    {
      if (mBikeMap != null)
      {
        mBikeMap.onPause();
        mBikeMap.onStop();
        mBikeMap.onDestroy();
        mBikeMapHost.removeAllViews();
      }
      mBikeMap = new MapPreview(this, pos.lat, pos.lon, mSubtle, mAccent, mDark);
      mBikeMapLat = pos.lat;
      mBikeMapLon = pos.lon;
      mBikeMapHost.addView(mBikeMap, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                 ViewGroup.LayoutParams.MATCH_PARENT));
      if (mResumed)
      {
        mBikeMap.onStart();
        mBikeMap.onResume();
      }
    }
    final String mapSub = ageStr + " · " + when;
    mBikeMap.setOnClickListener(
        v -> InteractiveMap.showBike(this, I18n.t("Parked bike"), mapSub, pos.lat, pos.lon, mAccent));

    boolean hasText = !store.note().isEmpty();
    boolean hasPhoto = store.hasPhoto();
    boolean saved = hasText || hasPhoto;
    String pillSnippet = hasText ? store.note() : new SimpleDateFormat("HH:mm", I18n.locale()).format(new Date(pos.fixTime));
    mBikeMapPill.setText(I18n.t("Parked · ") + pillSnippet);

    mBikeNoteBar.setVisibility(saved ? View.VISIBLE : View.GONE);
    if (saved)
    {
      mBikeNoteIcon.setImageDrawable(LinkTheme.noteIcon(this, hasText, hasPhoto, mAccent));
      mBikeNoteText.setText(hasText ? store.note() : I18n.t("Parking photo saved"));
      if (hasPhoto)
      {
        File pf = store.photo();
        long mod = pf.lastModified();
        if (mThumbMod != mod)
        {
          mThumbMod = mod;
          mBikeNoteThumb.setImageBitmap(decodeThumb(pf, dp(38)));
        }
        mBikeNoteThumb.setVisibility(View.VISIBLE);
      }
      else
      {
        mBikeNoteThumb.setVisibility(View.GONE);
      }
    }

    mBikeWalkBtn.setOnClickListener(v -> walkTo(pos));
    String btnLbl = hasText && hasPhoto ? I18n.t("Note & photo")
                    : hasPhoto          ? I18n.t("Photo")
                    : hasText           ? I18n.t("Note")
                                        : I18n.t("Add note");
    mBikeNoteBtnLabel.setText(btnLbl);
    mBikeNoteBtnIcon.setImageDrawable(LinkTheme.noteIcon(this, hasText, hasPhoto, saved ? mAccent : mText));
    mBikeNoteBtn.setBackground(saved ? LinkTheme.rounded(mSubtle, Math.round(LinkTheme.dp(this, 1.5f)), mAccent, dp(14))
                                     : LinkTheme.rounded(mSubtle, Math.max(1, dp(1)), mStroke, dp(14)));
  }

  private static Bitmap decodeThumb(File file, int targetPx)
  {
    BitmapFactory.Options o = new BitmapFactory.Options();
    o.inJustDecodeBounds = true;
    BitmapFactory.decodeFile(file.getPath(), o);
    int sample = 1;
    while (o.outWidth / (sample * 2) >= targetPx && o.outHeight / (sample * 2) >= targetPx)
      sample *= 2;
    o.inJustDecodeBounds = false;
    o.inSampleSize = sample;
    return BitmapFactory.decodeFile(file.getPath(), o);
  }

  private void walkTo(BikeStore.Pos pos)
  {
    Uri nav = Uri.parse("google.navigation:q=" + pos.lat + "," + pos.lon + "&mode=w");
    Uri geo = Uri.parse("geo:" + pos.lat + "," + pos.lon + "?q=" + pos.lat + "," + pos.lon + "(RYDNEX)");
    try
    {
      startActivity(new Intent(Intent.ACTION_VIEW, nav));
    }
    catch (ActivityNotFoundException e)
    {
      try
      {
        startActivity(new Intent(Intent.ACTION_VIEW, geo));
      }
      catch (ActivityNotFoundException ignored)
      {
      }
    }
  }

  private void renderQueuedGpx(SimpleDateFormat hm)
  {
    mQueuedGpxStrip.removeAllViews();
    TripQueue queue = new TripQueue(this);
    boolean hasPending = false;
    for (TripQueue.Entry e : queue.entries())
    {
      if (e.sent)
        continue;
      hasPending = true;
      LinkState.HeadUnit unit = mState.unit(e.address);
      LinearLayout row = new LinearLayout(this);
      row.setOrientation(LinearLayout.HORIZONTAL);
      row.setGravity(Gravity.CENTER_VERTICAL);
      LinearLayout texts = new LinearLayout(this);
      texts.setOrientation(LinearLayout.VERTICAL);
      TextView name = text(e.name, 15, true, mText);
      name.setSingleLine(true);
      name.setEllipsize(TextUtils.TruncateAt.END);
      texts.addView(name);
      TextView sub = text(I18n.t("Waiting for ") + (unit == null ? I18n.t("RYDNEX") : unit.name)
                              + " · " + hm.format(new Date(e.time)),
                          12, false, mWarn);
      sub.setSingleLine(true);
      sub.setEllipsize(TextUtils.TruncateAt.END);
      texts.addView(sub);
      row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
      String id = e.id;
      row.addView(mTheme.button(this, I18n.t("Cancel"), false, () -> {
        queue.cancel(id);
        render();
      }));
      mQueuedGpxStrip.addView(row);
    }
    mQueuedGpxStrip.setVisibility(hasPending ? View.VISIBLE : View.GONE);
  }

  private void renderBentoGrid(SimpleDateFormat hm)
  {
    mBentoGrid.removeAllViews();

    // 1. Notifications
    NotifPrefs np = new NotifPrefs(this);
    boolean notifOn = Features.isOn(this, Features.FORWARD);
    String nTitle;
    String nSub;
    if (!notifOn)
    {
      nTitle = I18n.t("Off");
      nSub = I18n.t("Tap to turn on");
    }
    else if (!NotifListener.isEnabled(this))
    {
      nTitle = I18n.t("Off");
      nSub = I18n.t("Notification access needed");
    }
    else
    {
      int allowed = np.allowedCount();
      nTitle = allowed + (allowed == 1 ? I18n.t(" app on") : I18n.t(" apps on"));
      nSub = np.sentToday() + I18n.t(" sent today");
    }
    LinearLayout cNotifs = bentoCard(I18n.t("Notifications"), nTitle, nSub, notifOn ? mText : mDim, -1, () -> {
      if (Features.isOn(this, Features.FORWARD))
        startActivity(new Intent(this, NotificationsActivity.class));
      else
        turnOn(Features.FORWARD);
    });

    // 2. Live Relay (Weather + TomTom Traffic)
    boolean weatherOn = Features.isOn(this, Features.WEATHER);
    String wTitle = I18n.t("Weather off");
    if (weatherOn)
    {
      Messages.Weather w = null;
      String json = mState.weather();
      try
      {
        w = json == null ? null : Messages.parseWeather(json);
      }
      catch (ProtocolException ignored)
      {
      }
      wTitle = w != null ? w.temp + "° " + I18n.t(Forecast.name(w.code))
                         : (WeatherUpdater.isBusy() ? I18n.t("Updating…") : I18n.t("Weather"));
    }
    String ttKey = OnlineData.tomTomKey(this);
    boolean ttActive = !ttKey.isEmpty() && !OnlineData.isBlocked(this);
    boolean watchActive = WatchTurnPrefs.isActive(this);
    String wSub;
    if (ttActive && watchActive)
      wSub = I18n.t("TomTom ✓ · Watch ✓");
    else if (watchActive)
      wSub = I18n.t("Watch alerts ✓");
    else if (ttActive)
      wSub = "TomTom Traffic \u2713";
    else
      wSub = weatherOn ? I18n.t("Traffic off") : I18n.t("Tap to turn on");
    LinearLayout cRelay = bentoCard(I18n.t("Live relay"), wTitle, wSub, weatherOn ? mText : mDim,
                                    (weatherOn || ttActive || watchActive) ? mOk : mDim, () -> {
      if (!weatherOn)
        turnOn(Features.WEATHER);
      else
        selectTab(2);
    });

    // 3. Send Trip
    TripQueue tq = new TripQueue(this);
    String lastTrip = I18n.t("Share from Maps or .gpx");
    for (TripQueue.Entry e : tq.entries())
    {
      lastTrip = e.name + " · " + hm.format(new Date(e.time));
      break;
    }
    LinearLayout cTrip = bentoCard(I18n.t("Send trip"), I18n.t("Send GPX / Place"), lastTrip, mText, -1,
                                   () -> startActivity(new Intent(this, SendTripActivity.class)));

    // 4. Bike Rides
    Rides.RidesList rlist = mRidesRepo.list();
    String rTitle = rlist != null ? RidesActivity.km(rlist.week.meters) : I18n.t("Rides");
    String rSub = rlist != null
                      ? (rlist.week.count > 0 ? rlist.week.count + " " + I18n.t("this week")
                                              : rlist.all.count + (rlist.all.count == 1 ? I18n.t(" ride") : I18n.t(" rides")))
                      : I18n.t("Tap to open");
    LinearLayout cRides = bentoCard(I18n.t("Bike rides"), rTitle, rSub, mText, -1, () -> selectTab(1));

    LinearLayout row1 = new LinearLayout(this);
    row1.setOrientation(LinearLayout.HORIZONTAL);
    LinearLayout.LayoutParams left1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    left1.rightMargin = dp(6);
    row1.addView(cNotifs, left1);
    LinearLayout.LayoutParams right1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    right1.leftMargin = dp(6);
    row1.addView(cRelay, right1);
    LinearLayout.LayoutParams row1Lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                     ViewGroup.LayoutParams.WRAP_CONTENT);
    row1Lp.bottomMargin = dp(12);
    mBentoGrid.addView(row1, row1Lp);

    LinearLayout row2 = new LinearLayout(this);
    row2.setOrientation(LinearLayout.HORIZONTAL);
    LinearLayout.LayoutParams left2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    left2.rightMargin = dp(6);
    row2.addView(cTrip, left2);
    LinearLayout.LayoutParams right2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    right2.leftMargin = dp(6);
    row2.addView(cRides, right2);
    LinearLayout.LayoutParams row2Lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                     ViewGroup.LayoutParams.WRAP_CONTENT);
    row2Lp.bottomMargin = dp(12);
    mBentoGrid.addView(row2, row2Lp);
  }

  private LinearLayout bentoCard(String header, String value, String sub, int valueColor, int dotColor,
                                 Runnable onClick)
  {
    LinearLayout c = new LinearLayout(this);
    c.setOrientation(LinearLayout.VERTICAL);
    c.setPadding(dp(14), dp(12), dp(14), dp(12));
    c.setBackground(mTheme.pressableCardBg(this));
    c.setMinimumHeight(dp(96));

    LinearLayout headRow = new LinearLayout(this);
    headRow.setOrientation(LinearLayout.HORIZONTAL);
    headRow.setGravity(Gravity.CENTER_VERTICAL);
    TextView h = text(header, 12.5f, true, mAccent);
    h.setAllCaps(true);
    h.setLetterSpacing(0.06f);
    h.setSingleLine(true);
    h.setEllipsize(TextUtils.TruncateAt.END);
    headRow.addView(h, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    if (dotColor != -1)
    {
      View dot = new View(this);
      dot.setBackground(rounded(dotColor, dp(4)));
      LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(dp(8), dp(8));
      dLp.rightMargin = dp(4);
      headRow.addView(dot, dLp);
    }
    TextView chev = text("›", 16, false, mDim);
    chev.setPadding(dp(4), 0, 0, 0);
    headRow.addView(chev);
    c.addView(headRow);

    TextView v = text(value, 19, true, valueColor);
    v.setSingleLine(true);
    v.setEllipsize(TextUtils.TruncateAt.END);
    v.setPadding(0, dp(4), 0, dp(2));
    c.addView(v);

    TextView s = text(sub, 13, false, mDim);
    s.setSingleLine(true);
    s.setEllipsize(TextUtils.TruncateAt.END);
    c.addView(s);

    c.setOnClickListener(view -> onClick.run());
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    lp.bottomMargin = 0;
    c.setLayoutParams(lp);
    return c;
  }

  private void renderPlaces(SimpleDateFormat hm)
  {
    mPlacesCard.removeAllViews();
    List<PlaceQueue.Entry> entries = new PlaceQueue(this).entries();
    mPlacesCard.setVisibility(entries.isEmpty() ? View.GONE : View.VISIBLE);
    if (entries.isEmpty())
      return;
    mPlacesCard.addView(label(I18n.t("Places")));
    for (int i = 0; i < Math.min(3, entries.size()); ++i)
    {
      PlaceQueue.Entry e = entries.get(i);
      if (i > 0)
      {
        View div = new View(this);
        div.setBackgroundColor(mStroke);
        LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                       Math.max(1, dp(1)));
        divLp.setMargins(0, dp(6), 0, dp(2));
        mPlacesCard.addView(div, divLp);
      }
      LinearLayout row = new LinearLayout(this);
      row.setOrientation(LinearLayout.HORIZONTAL);
      row.setGravity(Gravity.CENTER_VERTICAL);
      row.setPadding(0, dp(8), 0, dp(4));
      LinearLayout texts = new LinearLayout(this);
      texts.setOrientation(LinearLayout.VERTICAL);
      TextView name = text(e.place.name, 15, true, mText);
      name.setSingleLine(true);
      name.setEllipsize(TextUtils.TruncateAt.END);
      texts.addView(name);
      String action = switch (e.place.action)
      {
        case Messages.Place.NAVIGATE -> I18n.t("Navigate");
        case Messages.Place.SAVE -> I18n.t("Save");
        default -> I18n.t("Show");
      };
      texts.addView(text(action + " · " + (e.sent ? I18n.t("sent ") + hm.format(new Date(e.time)) : I18n.t("waiting for RYDNEX")),
                         13, false, mDim));
      row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
      View dot = new View(this);
      dot.setBackground(rounded(e.sent ? mOk : mWarn, dp(5)));
      row.addView(dot, new LinearLayout.LayoutParams(dp(10), dp(10)));
      PlaceLink.Result again = new PlaceLink.Result(e.place.name, e.place.addr, e.place.lat, e.place.lon,
                                                    e.place.exact);
      row.setOnClickListener(v -> {
        ++mShareSeq;
        showShared(again);
        openSheet();
      });
      mPlacesCard.addView(row);
    }
  }

  // ---- Tab 1 (Rides) ----

  private void renderRidesTab()
  {
    mTabRides.removeAllViews();

    LinearLayout topRow = new LinearLayout(this);
    topRow.setOrientation(LinearLayout.HORIZONTAL);
    topRow.setGravity(Gravity.CENTER_VERTICAL);
    topRow.setPadding(dp(2), dp(2), dp(2), dp(12));
    LinearLayout titleCol = new LinearLayout(this);
    titleCol.setOrientation(LinearLayout.VERTICAL);
    TextView ridesTitle = text(I18n.t("Rides on RYDNEX"), 22, true, mText);
    ridesTitle.setTypeface(Fonts.condensedBold(this));
    ridesTitle.setSingleLine(true);
    ridesTitle.setEllipsize(TextUtils.TruncateAt.END);
    titleCol.addView(ridesTitle);
    if (!LinkService.isLinked())
    {
      TextView offSub = text(I18n.t("Not connected: showing the last list."), 13, false, mWarn);
      offSub.setSingleLine(true);
      offSub.setEllipsize(TextUtils.TruncateAt.END);
      titleCol.addView(offSub);
    }
    topRow.addView(titleCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

    TextView gpxBtn = mTheme.button(this, "+ GPX", true,
                                    () -> startActivity(new Intent(this, SendTripActivity.class)));
    gpxBtn.setMinHeight(dp(40));
    gpxBtn.setPadding(dp(14), dp(6), dp(14), dp(6));
    topRow.addView(gpxBtn);
    mTabRides.addView(topRow);

    Rides.RidesList list = mRidesRepo.list();
    if (list == null)
    {
      LinearLayout empty = card();
      empty.addView(text(mRidesRepo.listLoading() ? I18n.t("Loading rides…")
                         : LinkService.isLinked() ? I18n.t("No rides yet.")
                                                  : I18n.t("Connect to RYDNEX to see its rides."),
                         15, true, mDim));
      LinearLayout.LayoutParams actLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                                                                     ViewGroup.LayoutParams.WRAP_CONTENT);
      actLp.topMargin = dp(10);
      if (LinkService.isLinked())
        empty.addView(mTheme.button(this, I18n.t("Refresh"), false, () -> mRidesRepo.requestList()), actLp);
      else
        empty.addView(mTheme.button(this, I18n.t("Connect now"), true, () -> LinkService.start(this, "manual")), actLp);
      mTabRides.addView(empty);
      return;
    }

    LinearLayout totals = new LinearLayout(this);
    totals.addView(rideTotalCard(I18n.t("Week"), list.week, 0));
    totals.addView(rideTotalCard(I18n.t("Month"), list.month, dp(10)));
    totals.addView(rideTotalCard(I18n.t("All time"), list.all, dp(10)));
    LinearLayout.LayoutParams totalsLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                       ViewGroup.LayoutParams.WRAP_CONTENT);
    totalsLp.bottomMargin = dp(12);
    mTabRides.addView(totals, totalsLp);

    if (list.rides.isEmpty())
    {
      LinearLayout empty = card();
      empty.addView(text(I18n.t("No rides yet."), 15, false, mDim));
      mTabRides.addView(empty);
      return;
    }

    SimpleDateFormat day = new SimpleDateFormat("EEE d MMM · HH:mm", I18n.locale());
    for (Rides.Summary s : list.rides)
    {
      LinearLayout c = card();
      c.setOrientation(LinearLayout.HORIZONTAL);
      c.setGravity(Gravity.CENTER_VERTICAL);
      c.setPadding(dp(12), dp(12), dp(14), dp(12));
      c.setBackground(mTheme.pressableCardBg(this));

      boolean onPhone = mRidesRepo.onPhone(s.id);
      Rides.Track tr = onPhone ? mRidesRepo.track(s.id) : null;
      LinkRadarView radar = new LinkRadarView(this, tr != null ? tr.lat : null, tr != null ? tr.lon : null, mTheme);
      LinearLayout.LayoutParams radarLp = new LinearLayout.LayoutParams(dp(60), dp(50));
      radarLp.rightMargin = dp(12);
      c.addView(radar, radarLp);

      LinearLayout info = new LinearLayout(this);
      info.setOrientation(LinearLayout.VERTICAL);
      LinearLayout head = new LinearLayout(this);
      head.setGravity(Gravity.CENTER_VERTICAL);
      TextView when = text(day.format(new Date(s.id * 1000)), 15, true, mText);
      when.setSingleLine(true);
      when.setEllipsize(TextUtils.TruncateAt.END);
      head.addView(when, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

      TextView statusPill = text(onPhone ? I18n.t("On phone") : "BLE \u2193", 11, true, onPhone ? mOk : mDim);
      statusPill.setSingleLine(true);
      statusPill.setPadding(dp(7), dp(2), dp(7), dp(2));
      statusPill.setBackground(mTheme.recessedBg(this, 6));
      LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                                                                       ViewGroup.LayoutParams.WRAP_CONTENT);
      pillLp.leftMargin = dp(8);
      head.addView(statusPill, pillLp);
      info.addView(head);

      SpannableStringBuilder stats = new SpannableStringBuilder();
      String distDur = RidesActivity.km(s.meters) + " · " + RidesActivity.duration(s.movingMs);
      stats.append(distDur, new StyleSpan(Typeface.BOLD), 0);
      stats.setSpan(new ForegroundColorSpan(mText), 0, distDur.length(), 0);
      int avgStart = stats.length();
      stats.append(" · " + Math.round(s.avgKmh) + " km/h · ");
      stats.setSpan(new ForegroundColorSpan(mDim), avgStart, stats.length(), 0);
      int maxStart = stats.length();
      stats.append(Math.round(s.maxKmh) + " km/h", new StyleSpan(Typeface.BOLD), 0);
      stats.setSpan(new ForegroundColorSpan(mAccent), maxStart, stats.length(), 0);
      TextView statsView = text("", 14, false, mDim);
      statsView.setText(stats);
      statsView.setSingleLine(true);
      statsView.setEllipsize(TextUtils.TruncateAt.END);
      statsView.setPadding(0, dp(4), 0, 0);
      info.addView(statsView);

      c.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
      c.setOnClickListener(v -> startActivity(new Intent(this, RideDetailActivity.class).putExtra("id", s.id)));
      mTabRides.addView(c);
    }
  }

  private View rideTotalCard(String lbl, Rides.Totals t, int leftMargin)
  {
    LinearLayout c = card();
    c.setPadding(dp(12), dp(10), dp(12), dp(10));
    TextView lblView = text(lbl, 12.5f, true, mDim);
    lblView.setSingleLine(true);
    lblView.setEllipsize(TextUtils.TruncateAt.END);
    c.addView(lblView);
    TextView val = text(RidesActivity.km(t.meters), 19, true, mText);
    val.setSingleLine(true);
    val.setEllipsize(TextUtils.TruncateAt.END);
    c.addView(val);
    TextView cnt = text(t.count + (t.count == 1 ? I18n.t(" ride") : I18n.t(" rides")), 13, false, mDim);
    cnt.setSingleLine(true);
    cnt.setEllipsize(TextUtils.TruncateAt.END);
    c.addView(cnt);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    lp.leftMargin = leftMargin;
    lp.bottomMargin = 0;
    c.setLayoutParams(lp);
    return c;
  }

  // ---- Tab 2 (Settings) ----

  private void renderSettingsTab()
  {
    // Head units summary card
    mHeadUnitsCard.removeAllViews();
    mHeadUnitsCard.addView(label(I18n.t("Head units")));
    List<LinkState.HeadUnit> units = mState.units();
    String sub = units.isEmpty() ? I18n.t("No head unit paired yet.")
                                 : mState.headName() + " · "
                                       + (units.size() == 1 ? I18n.t("1 paired head unit")
                                                            : units.size() + " " + I18n.t("Paired head units"));
    mHeadUnitsCard.addView(setupRow(null, mState.headName(), sub, mDim,
                                    mTheme.button(this, I18n.t("Manage"), false,
                                                  () -> startActivity(new Intent(this, HeadUnitsActivity.class)))));

    // Features card (Nearby devices + 5 Features)
    mFeaturesCard.removeAllViews();
    mFeaturesCard.addView(label(I18n.t("Features")));
    boolean nearby = LinkService.hasPermission(this);
    setupRow(mFeaturesCard, I18n.t("Nearby devices"), nearby ? I18n.t("Allowed") : I18n.t("To connect to RYDNEX"), mDim,
             nearby ? text("✓", 18, true, mOk)
                    : mTheme.button(this, I18n.t("Allow"), true,
                                    () -> requestPermissions(new String[] {Manifest.permission.BLUETOOTH_CONNECT},
                                                             REQ_NEARBY)));
    for (Features f : Features.values())
      featureRow(f);

    renderWatchCard();

    if (mTomTomInput == null || !mTomTomInput.hasFocus())
      renderOnlineKey();
  }

  private void renderWatchCard()
  {
    mWatchCard.removeAllViews();
    boolean active = WatchTurnPrefs.isActive(this);

    LinearLayout head = new LinearLayout(this);
    head.setOrientation(LinearLayout.HORIZONTAL);
    head.setGravity(Gravity.CENTER_VERTICAL);
    head.setMinimumHeight(dp(48));
    LinearLayout headText = new LinearLayout(this);
    headText.setOrientation(LinearLayout.VERTICAL);
    headText.addView(label("SMARTWATCH"));
    TextView watchTitle = text(I18n.t("Smartwatch turn alerts"), 17, true, mText);
    watchTitle.setPadding(0, dp(2), 0, 0);
    headText.addView(watchTitle);
    head.addView(headText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    Switch master = mTheme.toggle(this);
    master.setChecked(active);
    master.setOnCheckedChangeListener((b, checked) -> {
      if (checked)
      {
        if (Build.VERSION.SDK_INT >= 33 && !Features.canPost(this))
        {
          b.setChecked(false);
          requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, REQ_WATCH_NOTIF);
          return;
        }
        WatchTurnPrefs.setEnabled(this, true);
      }
      else
      {
        WatchTurnPrefs.setEnabled(this, false);
        WatchTurnNotifier.onDisabled(this);
      }
      render();
    });
    head.setOnClickListener(v -> master.toggle());
    head.addView(master);
    mWatchCard.addView(head);

    TextView hint = text(I18n.t("Mirrors active RYDNEX turn-by-turn cues to your smartwatch. Turn on RYDNEX LINK in Huawei Health, Zepp, Mi Fitness, or Garmin Connect (Wear OS mirrors automatically)."),
                         13.5f, false, mDim);
    hint.setPadding(0, dp(4), 0, active ? dp(10) : dp(12));
    mWatchCard.addView(hint);

    if (active)
    {
      TextView timingLbl = text(I18n.t("Alert timing"), 13, true, mText);
      timingLbl.setPadding(0, dp(8), 0, dp(6));
      mWatchCard.addView(timingLbl);

      String curPreset = WatchTurnPrefs.preset(this);
      String[][] presets = {
          {WatchTurnPrefs.PRESET_250_50, I18n.t("Standard (250 m + 50 m)")},
          {WatchTurnPrefs.PRESET_400_70, I18n.t("Touring (400 m + 70 m)")},
          {WatchTurnPrefs.PRESET_70_ONLY, I18n.t("Compact (70 m only)")}
      };
      for (String[] pr : presets)
      {
        boolean sel = pr[0].equals(curPreset);
        TextView opt = text(pr[1], 14, sel, sel ? 0xFFFFFFFF : mText);
        opt.setMaxLines(2);
        opt.setEllipsize(TextUtils.TruncateAt.END);
        opt.setGravity(Gravity.CENTER_VERTICAL);
        opt.setMinHeight(dp(48));
        opt.setPadding(dp(14), dp(10), dp(14), dp(10));
        opt.setBackground(sel ? LinkTheme.rounded(mAccent, 0, 0, dp(12))
                              : LinkTheme.rounded(mSubtle, Math.max(1, dp(1)), mStroke, dp(12)));
        opt.setOnClickListener(v -> {
          WatchTurnPrefs.setPreset(this, pr[0]);
          render();
        });
        LinearLayout.LayoutParams oLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                      ViewGroup.LayoutParams.WRAP_CONTENT);
        oLp.bottomMargin = dp(8);
        mWatchCard.addView(opt, oLp);
      }

      TextView arrowLbl = text(I18n.t("Watch display"), 13, true, mText);
      arrowLbl.setPadding(0, dp(4), 0, dp(2));
      mWatchCard.addView(arrowLbl);

      TextView arrowSub = text(I18n.t("Wear OS uses vector icon; Huawei/Zepp adds emoji arrow"), 12.5f, false, mDim);
      arrowSub.setPadding(0, 0, 0, dp(8));
      mWatchCard.addView(arrowSub);

      String curArrow = WatchTurnPrefs.arrowMode(this);
      String[][] arrowModes = {
          {WatchTurnPrefs.ARROW_ICON_ONLY, "Wear OS"},
          {WatchTurnPrefs.ARROW_EMOJI, "Huawei / Zepp"},
          {WatchTurnPrefs.ARROW_TEXT, "ASCII"}
      };
      LinearLayout arrowRow = new LinearLayout(this);
      arrowRow.setOrientation(LinearLayout.HORIZONTAL);
      for (int i = 0; i < arrowModes.length; i++)
      {
        final String mode = arrowModes[i][0];
        TextView pill = watchPill(arrowModes[i][1], mode.equals(curArrow), () -> {
          WatchTurnPrefs.setArrowMode(this, mode);
          render();
        });
        LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        if (i < arrowModes.length - 1)
          aLp.rightMargin = dp(6);
        arrowRow.addView(pill, aLp);
      }
      LinearLayout.LayoutParams arrowRowLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                         ViewGroup.LayoutParams.WRAP_CONTENT);
      arrowRowLp.bottomMargin = dp(16);
      mWatchCard.addView(arrowRow, arrowRowLp);
    }

    addDivider(mWatchCard);
    LinearLayout foot = new LinearLayout(this);
    foot.setOrientation(LinearLayout.HORIZONTAL);
    foot.setGravity(Gravity.CENTER_VERTICAL);
    foot.setPadding(0, dp(12), 0, 0);
    TextView footTxt = text(I18n.t("No sound · Auto-clears 6s after turn"), 12.5f, false, mDim);
    foot.addView(footTxt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    TextView testBtn = mTheme.button(this, I18n.t("Test Watch"), false, () -> {
      if (Build.VERSION.SDK_INT >= 33 && !Features.canPost(this))
      {
        requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, REQ_WATCH_TEST);
        return;
      }
      WatchTurnNotifier.sendTestAlert(this);
    });
    testBtn.setMinHeight(dp(48));
    LinearLayout.LayoutParams tbLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                                                                   ViewGroup.LayoutParams.WRAP_CONTENT);
    tbLp.leftMargin = dp(10);
    foot.addView(testBtn, tbLp);
    mWatchCard.addView(foot);
  }

  private TextView watchPill(String label, boolean active, Runnable onClick)
  {
    TextView t = text(label, 13, true, active ? 0xFFFFFFFF : mText);
    t.setMaxLines(2);
    t.setEllipsize(TextUtils.TruncateAt.END);
    t.setGravity(Gravity.CENTER);
    t.setMinHeight(dp(48));
    t.setPadding(dp(10), dp(8), dp(10), dp(8));
    t.setBackground(active ? LinkTheme.rounded(mAccent, 0, 0, dp(12))
                           : LinkTheme.rounded(mSubtle, Math.max(1, dp(1)), mStroke, dp(12)));
    t.setOnClickListener(v -> onClick.run());
    return t;
  }

  private void renderOnlineKey()
  {
    mOnlineBox.removeAllViews();
    String saved = OnlineData.tomTomKey(this);

    LinearLayout headerRow = new LinearLayout(this);
    headerRow.setOrientation(LinearLayout.HORIZONTAL);
    headerRow.setGravity(Gravity.CENTER_VERTICAL);
    headerRow.addView(label(I18n.t("Live traffic")),
                      new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    mTomTomStatus = text(tomTomStatusText(saved), 12.5f, true, OnlineData.isBlocked(this) ? mWarn : mDim);
    mTomTomStatus.setSingleLine(true);
    mTomTomStatus.setEllipsize(TextUtils.TruncateAt.END);
    headerRow.addView(mTomTomStatus);
    mOnlineBox.addView(headerRow);

    TextView explain = text(I18n.t("With your own TomTom API key, LINK fetches live traffic flow and road incidents for RYDNEX over this phone's mobile data. Without a key, live traffic stays off. The key is stored only on this phone and is never sent to the head unit. If the monthly TomTom limit runs out, live traffic pauses until it resets."),
                            14, false, mDim);
    explain.setPadding(0, dp(6), 0, dp(6));
    mOnlineBox.addView(explain);

    mTomTomInput = new EditText(this);
    mTomTomInput.setSingleLine(true);
    LinkTheme.setTextSize(mTomTomInput, 16);
    mTomTomInput.setTextColor(mText);
    mTomTomInput.setHintTextColor(mDim);
    mTomTomInput.setPadding(dp(12), dp(10), dp(12), dp(10));
    mTomTomInput.setBackground(mTheme.recessedBg(this, 10));
    mTomTomInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
    mTomTomInput.setHint(saved.isEmpty() ? I18n.t("TomTom API key")
                                         : "••••" + saved.substring(Math.max(0, saved.length() - 4)));
    mTomTomInput.setOnFocusChangeListener((v, hasFocus) -> {
      if (hasFocus && mScroll != null)
      {
        int target = Math.max(0, mOnlineBox.getTop() - dp(24));
        mScroll.postDelayed(() -> mScroll.smoothScrollTo(0, target), 180L);
      }
    });
    LinearLayout.LayoutParams inputLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                      ViewGroup.LayoutParams.WRAP_CONTENT);
    inputLp.setMargins(0, dp(4), 0, dp(8));
    mOnlineBox.addView(mTomTomInput, inputLp);

    LinearLayout row = new LinearLayout(this);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.addView(mTheme.button(this, I18n.t("Save key"), true, () -> {
      String value = mTomTomInput.getText().toString().trim();
      if (value.isEmpty())
      {
        mTomTomStatus.setText(I18n.t("Enter a key first."));
        return;
      }
      OnlineData.setTomTomKey(this, value);
      renderOnlineKey();
    }));
    TextView test = mTheme.button(this, I18n.t("Test key"), false, this::testTomTomKey);
    LinearLayout.LayoutParams testLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                                                                     ViewGroup.LayoutParams.WRAP_CONTENT);
    testLp.leftMargin = dp(8);
    row.addView(test, testLp);
    if (!saved.isEmpty())
    {
      TextView remove = mTheme.button(this, I18n.t("Remove key"), false, () -> {
        OnlineData.setTomTomKey(this, "");
        renderOnlineKey();
      });
      LinearLayout.LayoutParams removeLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                                                                         ViewGroup.LayoutParams.WRAP_CONTENT);
      removeLp.leftMargin = dp(8);
      row.addView(remove, removeLp);
    }
    mOnlineBox.addView(row);
  }

  private String tomTomStatusText(String saved)
  {
    if (OnlineData.isBlocked(this))
    {
      String until = new SimpleDateFormat("EEE HH:mm", I18n.locale())
          .format(new Date(OnlineData.blockedUntil(this)));
      return I18n.t("Limit reached — live traffic paused until ") + until;
    }
    return saved.isEmpty() ? I18n.t("No key saved — live traffic off") : I18n.t("Key saved");
  }

  private void testTomTomKey()
  {
    String candidate = mTomTomInput.getText().toString();
    mTomTomStatus.setText(I18n.t("Testing…"));
    new Thread(() -> {
      OnlineData.TestResult result = OnlineData.testKey(this, candidate);
      runOnUiThread(() -> {
        if (isFinishing() || isDestroyed())
          return;
        String saved = OnlineData.tomTomKey(this);
        mTomTomStatus.setTextColor(result == OnlineData.TestResult.OK ? mOk
            : result == OnlineData.TestResult.QUOTA ? mWarn : mDim);
        mTomTomStatus.setText(switch (result)
        {
          case OK -> I18n.t("Key works ✓");
          case QUOTA -> tomTomStatusText(saved);
          case REJECTED -> I18n.t("Key rejected — check the key.");
          case NO_KEY -> I18n.t("No key saved — online features off");
          case ERROR -> I18n.t("Couldn't reach TomTom — check mobile data.");
        });
      });
    }, "tomtom-test").start();
  }

  // ---- App update ----

  private void updateStatus(String status)
  {
    mUpdateStatus.setText(status);
  }

  private void checkUpdate()
  {
    mUpdateButton.setEnabled(false);
    updateStatus(I18n.t("Checking…"));
    LinkUpdater.check((release, error) -> {
      if (isFinishing() || isDestroyed())
        return;
      mUpdateButton.setEnabled(true);
      if (release == null)
      {
        updateStatus(error != null ? error : I18n.t("Couldn't reach GitHub"));
        return;
      }
      if (!release.isNewer())
      {
        updateStatus(I18n.t("Up to date") + " (" + release.version + ")");
        return;
      }
      updateStatus(I18n.t("Update available: ") + release.version);
      mUpdateButton.setText(I18n.t("Update"));
      mUpdateButton.setBackground(LinkTheme.rounded(mAccent, 0, 0, dp(14)));
      mUpdateButton.setTextColor(0xFFFFFFFF);
      mUpdateButton.setOnClickListener(v -> {
        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(release.apkUrl)));
        updateStatus(I18n.t("Opening in your browser — tap the downloaded file to install it."));
      });
    });
  }

  // ---- Setup rows & permissions ----

  private void addDivider(LinearLayout card)
  {
    if (card.getChildCount() == 0)
      return;
    View line = new View(this);
    line.setBackgroundColor(mStroke);
    card.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
  }

  private LinearLayout setupRow(LinearLayout card, String title, String sub, int subColor, View action)
  {
    if (card != null)
      addDivider(card);
    LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setMinimumHeight(dp(58));
    row.setPadding(0, dp(8), 0, dp(8));
    LinearLayout texts = new LinearLayout(this);
    texts.setOrientation(LinearLayout.VERTICAL);
    texts.setPadding(0, 0, dp(10), 0);
    texts.addView(text(title, 15, true, mText));
    texts.addView(text(sub, 13, false, subColor));
    row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    row.addView(action);
    if (card != null)
      card.addView(row);
    return row;
  }

  private void featureRow(Features f)
  {
    if (Features.wasRemoved(this, f))
    {
      setupRow(mFeaturesCard, I18n.t(f.title), I18n.t("Turned off · ") + I18n.t(f.permission) + I18n.t(" was removed"),
               mWarn, mTheme.button(this, I18n.t("Turn on"), true, () -> turnOn(f)));
      return;
    }
    boolean on = Features.isOn(this, f);
    Switch sw = mTheme.toggle(this);
    sw.setChecked(on);
    sw.setOnCheckedChangeListener((b, checked) -> {
      if (checked)
      {
        b.setChecked(false);
        turnOn(f);
      }
      else
      {
        Features.setWanted(this, f, false);
        if (f == Features.BIKE)
          BikeStore.get(this).clearAll();
        render();
      }
    });
    setupRow(mFeaturesCard, I18n.t(f.title),
             on ? (f.permission.isEmpty() ? I18n.t("On") : I18n.t("On · ") + I18n.t(f.permission) + I18n.t(" allowed"))
                : I18n.t(f.needs),
             mDim, sw)
        .setOnClickListener(v -> sw.toggle());
  }

  private void turnOn(Features f)
  {
    if (Features.granted(this, f))
    {
      Features.setWanted(this, f, true);
      if (f == Features.WEATHER)
        WeatherUpdater.update(this);
      render();
      return;
    }
    sheet(I18n.t(f.title), I18n.t(f.explain), I18n.translate(f.lines), I18n.t("Not now"), I18n.t("Continue"),
          () -> askFor(f));
  }

  private void askFor(Features f)
  {
    switch (f)
    {
    case FORWARD:
      mAwaiting = f;
      openListenerSettings();
      break;
    case WEATHER: requestPermissions(new String[] {Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_LOCATION); break;
    case STATUS:
      if (Build.VERSION.SDK_INT >= 33)
        requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFICATIONS);
      break;
    default:
      if (Build.VERSION.SDK_INT >= 33 && !Features.canPost(this))
        requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, REQ_FIND);
      else if (Build.VERSION.SDK_INT >= 34)
      {
        mAwaiting = f;
        startActivity(
            new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:" + getPackageName())));
      }
    }
  }

  private void onBackFromSettings()
  {
    Features f = mAwaiting;
    mAwaiting = null;
    if (f == null)
      return;
    if (Features.granted(this, f))
      Features.setWanted(this, f, true);
    else if (f == Features.FORWARD && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
      showRestrictedSettingsSheet();
  }

  private void showRestrictedSettingsSheet()
  {
    sheet(I18n.t("Android blocked this for now"),
          I18n.t("Apps installed outside the Play Store need one extra step before notification access can be turned on."),
          new String[] {I18n.t("1Tap Open app info below"), I18n.t("2Tap ⋮ in the top corner → Allow restricted settings"),
                        I18n.t("3Come back and turn the feature on again")},
          I18n.t("Cancel"), I18n.t("Open app info"),
          () -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                         Uri.parse("package:" + getPackageName()))));
  }

  private void sheet(String title, String body, String[] lines, String cancel, String action, Runnable onAction)
  {
    Dialog dialog = new Dialog(this);
    LinearLayout box = new LinearLayout(this);
    box.setOrientation(LinearLayout.VERTICAL);
    box.setPadding(dp(24), dp(22), dp(24), dp(24));
    GradientDrawable bg = new GradientDrawable();
    bg.setColor(mCard);
    bg.setCornerRadii(new float[] {dp(22), dp(22), dp(22), dp(22), 0, 0, 0, 0});
    bg.setStroke(Math.max(1, dp(1)), mStroke);
    box.setBackground(bg);
    TextView t = text(title, 22, true, mText);
    t.setTypeface(Fonts.condensedBold(this));
    box.addView(t);
    TextView b = text(body, 14, false, mDim);
    b.setPadding(0, dp(6), 0, dp(10));
    box.addView(b);
    for (String line : lines)
    {
      LinearLayout row = new LinearLayout(this);
      row.setGravity(Gravity.CENTER_VERTICAL);
      row.setPadding(0, dp(5), 0, dp(5));
      char mark = line.charAt(0);
      boolean step = Character.isDigit(mark);
      TextView m = text(String.valueOf(mark), step ? 13 : 16, true, step ? mText : mark == '✕' ? mAccent : mOk);
      m.setGravity(Gravity.CENTER);
      if (step)
        m.setBackground(rounded(mSubtle, dp(13)));
      LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(dp(26), dp(26));
      mlp.rightMargin = dp(12);
      row.addView(m, mlp);
      row.addView(text(line.substring(1), 14, false, mText),
                  new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
      box.addView(row);
    }
    LinearLayout acts = new LinearLayout(this);
    acts.setPadding(0, dp(16), 0, 0);
    if (cancel != null)
    {
      TextView no = mTheme.button(this, cancel, false, dialog::dismiss);
      LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, dp(48), 1f);
      half.rightMargin = dp(10);
      acts.addView(no, half);
    }
    TextView go = mTheme.button(this, action, true, () -> {
      dialog.dismiss();
      onAction.run();
    });
    acts.addView(go, new LinearLayout.LayoutParams(0, dp(48), 1f));
    box.addView(acts);
    dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
    dialog.setContentView(box);
    Window w = dialog.getWindow();
    if (w != null)
    {
      w.setBackgroundDrawable(new ColorDrawable(0));
      w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
      w.setGravity(Gravity.BOTTOM);
    }
    mLastSheet = dialog;
    dialog.setOnDismissListener(d -> {
      if (mPinDialog == dialog)
        mPinDialog = null;
    });
    dialog.show();
  }

  @Override
  public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults)
  {
    super.onRequestPermissionsResult(requestCode, permissions, grantResults);
    boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
    if (!granted && !shouldShowRequestPermissionRationale(permissions.length > 0 ? permissions[0] : ""))
      startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
    if (requestCode == REQ_WATCH_NOTIF || requestCode == REQ_WATCH_TEST)
    {
      if (granted)
      {
        if (requestCode == REQ_WATCH_NOTIF)
          WatchTurnPrefs.setEnabled(this, true);
        else
          WatchTurnNotifier.sendTestAlert(this);
      }
      render();
      return;
    }
    if (granted && requestCode == REQ_NEARBY && mState.isPaired())
      LinkService.start(this, "permission");
    Features f = requestCode == REQ_LOCATION      ? Features.WEATHER
               : requestCode == REQ_NOTIFICATIONS ? Features.STATUS
               : requestCode == REQ_FIND          ? Features.FIND
                                                  : null;
    if (granted && f != null)
    {
      if (Features.granted(this, f))
        Features.setWanted(this, f, true);
      else if (f == Features.FIND)
      {
        askFor(f);
        return;
      }
      if (f == Features.WEATHER)
        WeatherUpdater.update(this);
    }
    render();
  }

  @SuppressLint("BatteryLife")
  private void openListenerSettings()
  {
    if (Build.VERSION.SDK_INT >= 30)
    {
      Intent detail = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                          .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                                    new ComponentName(this, NotifListener.class).flattenToString());
      try
      {
        startActivity(detail);
        return;
      }
      catch (ActivityNotFoundException ignored)
      {
      }
    }
    startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
  }

  // ---- Pairing: CompanionDeviceManager association, then bonding ----

  private BluetoothAdapter adapter()
  {
    BluetoothManager bm = getSystemService(BluetoothManager.class);
    return bm == null ? null : bm.getAdapter();
  }

  private boolean hasPairPermission()
  {
    if (Build.VERSION.SDK_INT >= 31)
      return LinkService.hasPermission(this);
    return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
  }

  private void pair()
  {
    mPairingFailed = false;
    if (!hasPairPermission())
    {
      String perm = Build.VERSION.SDK_INT >= 31 ? Manifest.permission.BLUETOOTH_CONNECT
                                                : Manifest.permission.ACCESS_FINE_LOCATION;
      requestPermissions(new String[] {perm}, REQ_NEARBY);
      return;
    }
    if (mCdm == null)
    {
      pairingFailed(I18n.t("Couldn't open the pairing dialog."));
      return;
    }
    BluetoothAdapter adapter = adapter();
    if (adapter == null || !adapter.isEnabled())
    {
      setPairingNote(I18n.t("Turn Bluetooth on first."));
      startActivity(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE));
      return;
    }
    setPairingNote(I18n.t("Looking for RYDNEX…"));
    mNewAssociationId = -1;
    mNewAssociationDevice = null;
    ScanFilter scan = new ScanFilter.Builder().setServiceUuid(new ParcelUuid(Protocol.SERVICE)).build();
    AssociationRequest request = new AssociationRequest.Builder()
                                     .addDeviceFilter(new BluetoothLeDeviceFilter.Builder().setScanFilter(scan).build())
                                     .setSingleDevice(true)
                                     .build();
    if (Build.VERSION.SDK_INT >= 33)
    {
      Api33Cdm.associate(this, mCdm, request, this::launchChooser, (id, dev) -> {
        mNewAssociationId = id;
        mNewAssociationDevice = dev;
      }, this::onAssociateFailure);
    }
    else
    {
      associateLegacy(request);
    }
  }

  private void onAssociateFailure(CharSequence error)
  {
    pairingFailed(I18n.t("RYDNEX not found. Is it in pairing mode and nearby?")
                  + (error == null ? "" : " (" + error + ")"));
  }

  @SuppressWarnings("deprecation")
  private void associateLegacy(AssociationRequest request)
  {
    mCdm.associate(request, new CompanionDeviceManager.Callback() {
      @Override
      public void onDeviceFound(IntentSender chooser)
      {
        launchChooser(chooser);
      }

      @Override
      public void onFailure(CharSequence error)
      {
        onAssociateFailure(error);
      }
    }, mHandler);
  }

  private void launchChooser(IntentSender chooser)
  {
    try
    {
      startIntentSenderForResult(chooser, REQ_ASSOCIATE, null, 0, 0, 0);
    }
    catch (IntentSender.SendIntentException e)
    {
      pairingFailed(I18n.t("Couldn't open the pairing dialog."));
    }
  }

  @Override
  protected void onActivityResult(int requestCode, int resultCode, Intent data)
  {
    super.onActivityResult(requestCode, resultCode, data);
    if (requestCode != REQ_ASSOCIATE)
      return;
    if (resultCode != RESULT_OK)
    {
      cancelPairing();
      return;
    }
    BluetoothDevice device = associatedDevice(data);
    if (device == null)
    {
      pairingFailed(I18n.t("Couldn't read the selected device."));
      return;
    }
    pinSheet(null, pin -> {
      mState.setPairingPin(pin);
      bond(device);
    }, this::cancelPairing);
  }

  private void pinSheet(String error, java.util.function.Consumer<String> onPin, Runnable onCancel)
  {
    if (mPinDialog != null)
      mPinDialog.dismiss();
    Dialog dialog = new Dialog(this);
    LinearLayout box = new LinearLayout(this);
    box.setOrientation(LinearLayout.VERTICAL);
    box.setPadding(dp(24), dp(22), dp(24), dp(24));
    GradientDrawable bg = new GradientDrawable();
    bg.setColor(mCard);
    bg.setCornerRadii(new float[] {dp(22), dp(22), dp(22), dp(22), 0, 0, 0, 0});
    bg.setStroke(Math.max(1, dp(1)), mStroke);
    box.setBackground(bg);
    TextView t = text(I18n.t("Type the PIN from RYDNEX"), 24, true, mText);
    t.setTypeface(Fonts.condensedBold(this));
    box.addView(t);
    TextView b = text(error != null ? error : I18n.t("On the head unit: Settings → Phone link → + Pair a phone."), 15,
                      error != null, error != null ? mWarn : mDim);
    b.setPadding(0, dp(6), 0, dp(14));
    box.addView(b);
    EditText input = new EditText(this);
    input.setInputType(InputType.TYPE_CLASS_NUMBER
                       | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
    input.setFilters(new android.text.InputFilter[] {new android.text.InputFilter.LengthFilter(4)});
    input.setCursorVisible(false);
    input.setAlpha(0f);
    LinearLayout boxes = new LinearLayout(this);
    boxes.setGravity(Gravity.CENTER);
    TextView[] cells = new TextView[4];
    for (int i = 0; i < cells.length; i++)
    {
      cells[i] = text("", 28, true, mText);
      cells[i].setGravity(Gravity.CENTER);
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(56), dp(64));
      lp.setMargins(dp(6), 0, dp(6), 0);
      boxes.addView(cells[i], lp);
    }
    boxes.setOnClickListener(v -> showKeyboard(input));
    FrameLayout field = new FrameLayout(this);
    field.addView(input, new FrameLayout.LayoutParams(dp(1), dp(1)));
    field.addView(boxes, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(64)));
    box.addView(field);
    LinearLayout acts = new LinearLayout(this);
    acts.setPadding(0, dp(18), 0, 0);
    LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, dp(48), 1f);
    half.rightMargin = dp(10);
    boolean[] done = {false};
    acts.addView(mTheme.button(this, I18n.t("Cancel"), false, dialog::dismiss), half);
    TextView go = mTheme.button(this, I18n.t("Pair"), true, () -> {
      done[0] = true;
      dialog.dismiss();
      onPin.accept(input.getText().toString());
    });
    acts.addView(go, new LinearLayout.LayoutParams(0, dp(48), 1f));
    box.addView(acts);
    Runnable paint = () ->
    {
      String d = input.getText().toString();
      for (int i = 0; i < cells.length; i++)
      {
        cells[i].setText(i < d.length() ? String.valueOf(d.charAt(i)) : "");
        GradientDrawable c = rounded(mSubtle, dp(14));
        if (i == Math.min(d.length(), 3) || (error != null && d.isEmpty()))
          c.setStroke(dp(2), error != null && d.isEmpty() ? mWarn : mAccent);
        cells[i].setBackground(c);
      }
      go.setEnabled(d.length() == 4);
      go.setAlpha(d.length() == 4 ? 1f : 0.4f);
    };
    input.addTextChangedListener(new android.text.TextWatcher() {
      @Override
      public void beforeTextChanged(CharSequence c, int start, int count, int after)
      {}

      @Override
      public void onTextChanged(CharSequence c, int start, int before, int count)
      {}

      @Override
      public void afterTextChanged(android.text.Editable e)
      {
        paint.run();
      }
    });
    paint.run();
    dialog.setOnDismissListener(d -> {
      if (mPinDialog == dialog)
        mPinDialog = null;
      if (!done[0])
        onCancel.run();
    });
    dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
    dialog.setContentView(box);
    Window w = dialog.getWindow();
    if (w != null)
    {
      w.setBackgroundDrawable(new ColorDrawable(0));
      w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
      w.setGravity(Gravity.BOTTOM);
      w.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
    }
    mPinDialog = dialog;
    dialog.show();
    input.requestFocus();
  }

  private void showKeyboard(View v)
  {
    v.requestFocus();
    android.view.inputmethod.InputMethodManager imm =
        getSystemService(android.view.inputmethod.InputMethodManager.class);
    if (imm != null)
      imm.showSoftInput(v, 0);
  }

  private void showPinRefusal()
  {
    if (mPinDialog != null || !mState.isAwaitingPin())
      return;
    String address = mState.address();
    if (address == null)
      return;
    Runnable forget = () ->
    {
      LinkState.HeadUnit u = mState.unit(address);
      if (u != null)
        HeadUnitsActivity.forget(this, u);
      else
        mState.removeUnit(address);
    };
    if (mState.pinRefusal() > 0)
    {
      pinSheet(I18n.t("Wrong PIN. Check the head unit and try again."), pin -> {
        mState.setPairingPin(pin);
        LinkService.start(this, "pin", address);
      }, forget);
      return;
    }
    sheet(I18n.t("Pairing closed on RYDNEX"), I18n.t("Too many wrong PINs. On the head unit, tap + Pair a phone again for a new PIN."),
          new String[0], null, I18n.t("OK"), forget);
    mPinDialog = mLastSheet;
  }

  @SuppressWarnings("deprecation")
  private BluetoothDevice associatedDevice(Intent data)
  {
    Parcelable p = data == null ? null : data.getParcelableExtra(CompanionDeviceManager.EXTRA_DEVICE);
    if (p instanceof ScanResult)
      return ((ScanResult) p).getDevice();
    if (p instanceof BluetoothDevice)
      return (BluetoothDevice) p;
    if (Build.VERSION.SDK_INT >= 33)
    {
      BluetoothDevice d = Api33Cdm.associatedDevice(data, adapter(), mNewAssociationDevice);
      if (d != null)
        return d;
    }
    return mNewAssociationDevice;
  }

  private void registerBondReceiverIfNeeded()
  {
    if (mReceiverRegistered)
      return;
    IntentFilter filter = new IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED);
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
      registerReceiver(mBondReceiver, filter, Context.RECEIVER_EXPORTED);
    else
      registerReceiver(mBondReceiver, filter);
    mReceiverRegistered = true;
  }

  private void unregisterBondReceiverIfNeeded()
  {
    if (!mReceiverRegistered)
      return;
    try
    {
      unregisterReceiver(mBondReceiver);
    }
    catch (IllegalArgumentException ignored)
    {
    }
    mReceiverRegistered = false;
  }

  private void bond(BluetoothDevice device)
  {
    stopBonding();
    mBonding = device;
    if (device.getBondState() == BluetoothDevice.BOND_BONDED)
    {
      onBonded(device);
      return;
    }
    registerBondReceiverIfNeeded();
    mHandler.postDelayed(mBondTimeout, BOND_TIMEOUT_MS);
    mBondStart = System.currentTimeMillis();
    mPairingNote = null;
    mHandler.removeCallbacks(mBondTick);
    mBondTick.run();
    if (!device.createBond())
    {
      int state = device.getBondState();
      if (state == BluetoothDevice.BOND_BONDED)
        onBonded(device);
      else if (state != BluetoothDevice.BOND_BONDING)
        pairingFailed(I18n.t("Bluetooth refused to pair. Try again."));
    }
  }

  private void onBonded(BluetoothDevice device)
  {
    stopBonding();
    String address = device.getAddress();
    Log.i(TAG, "Bonded with the head unit");
    mState.addUnit(address, mNewAssociationId);
    mNewAssociationId = -1;
    mNewAssociationDevice = null;
    if (Build.VERSION.SDK_INT >= 31 && mCdm != null)
      Api31Cdm.observe(mCdm, address);
    mPairingNote = null;
    LinkService.stop(this);
    LinkService.start(this, "pairing", address);
    render();
  }

  private void pairingFailed(String why)
  {
    Log.w(TAG, "Pairing failed: " + why);
    mPairingFailed = true;
    mState.setPairingPin("");
    BluetoothDevice device = mBonding;
    stopBonding();
    if (device == null || device.getBondState() != BluetoothDevice.BOND_BONDED)
      setPairingNote(why);
  }

  private void cancelPairing()
  {
    stopBonding();
    mState.setPairingPin("");
    mPairingNote = null;
    render();
  }

  private void stopBonding()
  {
    mHandler.removeCallbacks(mBondTimeout);
    mHandler.removeCallbacks(mBondTick);
    unregisterBondReceiverIfNeeded();
    mBonding = null;
  }

  private void setPairingNote(String note)
  {
    mPairingNote = note;
    render();
  }

  // ---- Helpers ----

  private static long calendarDayDiff(long from, long to)
  {
    TimeZone tz = TimeZone.getDefault();
    return (to + tz.getOffset(to)) / 86_400_000L - (from + tz.getOffset(from)) / 86_400_000L;
  }

  private static String ageSuffix(long fixTime)
  {
    long min = Math.max(0, (System.currentTimeMillis() - fixTime) / 60_000L);
    if (min < 60)
      return min + " " + I18n.t("min ago");
    long hr = min / 60;
    if (hr < 24)
      return hr + " " + I18n.t("h ago");
    return (hr / 24) + " " + I18n.t("d ago");
  }

  private String lastSeen(SimpleDateFormat hm)
  {
    long seen = mState.lastSeen();
    if (seen <= 0)
      return I18n.t("Not seen yet");
    long days = calendarDayDiff(seen, System.currentTimeMillis());
    String day = days == 0 ? I18n.t("today") : days == 1 ? I18n.t("yesterday")
                                                        : new SimpleDateFormat("d MMM", I18n.locale()).format(new Date(seen));
    return I18n.t("Last seen ") + day + " " + hm.format(new Date(seen));
  }

  private LinearLayout card()
  {
    LinearLayout c = new LinearLayout(this);
    c.setOrientation(LinearLayout.VERTICAL);
    c.setPadding(dp(16), dp(14), dp(16), dp(14));
    c.setBackground(mTheme.cardBg(this));
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                 ViewGroup.LayoutParams.WRAP_CONTENT);
    lp.bottomMargin = dp(12);
    c.setLayoutParams(lp);
    return c;
  }

  private View languageToggle()
  {
    LinearLayout pill = new LinearLayout(this);
    pill.setOrientation(LinearLayout.HORIZONTAL);
    pill.setPadding(dp(3), dp(3), dp(3), dp(3));
    pill.setBackground(LinkTheme.rounded(mCard, Math.max(1, dp(1)), mStroke, dp(16)));
    boolean id = I18n.isIndonesian();
    TextView en = languageChip("EN", !id);
    en.setOnClickListener(v -> {
      if (I18n.isIndonesian())
      {
        I18n.setIndonesian(this, false);
        recreate();
      }
    });
    TextView ind = languageChip("ID", id);
    ind.setOnClickListener(v -> {
      if (!I18n.isIndonesian())
      {
        I18n.setIndonesian(this, true);
        recreate();
      }
    });
    pill.addView(en);
    pill.addView(ind);
    return pill;
  }

  private TextView languageChip(String lbl, boolean active)
  {
    TextView t = text(lbl, 11, true, active ? 0xFFFFFFFF : mDim);
    t.setPadding(dp(10), dp(4), dp(10), dp(4));
    t.setBackground(active ? LinkTheme.rounded(mAccent, 0, 0, dp(13)) : null);
    return t;
  }

  private TextView sectionLabel(String s, boolean first)
  {
    TextView t = text(s, 11, true, mAccent);
    t.setAllCaps(true);
    t.setLetterSpacing(0.08f);
    t.setPadding(dp(4), first ? dp(2) : dp(4), 0, dp(6));
    return t;
  }

  private TextView label(String s)
  {
    TextView t = text(s, 12.5f, true, mAccent);
    t.setAllCaps(true);
    t.setLetterSpacing(0.08f);
    return t;
  }

  private LinearLayout.LayoutParams fill(int top)
  {
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                 ViewGroup.LayoutParams.WRAP_CONTENT);
    lp.topMargin = top;
    return lp;
  }

  private static GradientDrawable rounded(int color, int radius)
  {
    return LinkTheme.rounded(color, 0, 0, radius);
  }

  private TextView text(String s, float sp, boolean bold, int color)
  {
    TextView t = new TextView(this);
    t.setText(s);
    LinkTheme.setTextSize(t, sp);
    t.setTextColor(color);
    if (bold)
      t.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
    return t;
  }

  @RequiresApi(31)
  private static final class Api31Cdm
  {
    @SuppressWarnings("deprecation")
    static void observe(CompanionDeviceManager cdm, String address)
    {
      try
      {
        cdm.startObservingDevicePresence(address);
      }
      catch (RuntimeException e)
      {
        Log.w(TAG, "startObservingDevicePresence failed", e);
      }
    }
  }

  @RequiresApi(33)
  private static final class Api33Back
  {
    static Object register(Activity a, Runnable onBack, @androidx.annotation.Nullable Object existing)
    {
      android.window.OnBackInvokedCallback cb = existing instanceof android.window.OnBackInvokedCallback
                                                    ? (android.window.OnBackInvokedCallback) existing
                                                    : onBack::run;
      a.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
          android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb);
      return cb;
    }

    static void unregister(Activity a, Object cb)
    {
      if (cb instanceof android.window.OnBackInvokedCallback)
        a.getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback((android.window.OnBackInvokedCallback) cb);
    }
  }

  @RequiresApi(33)
  private static final class Api33Cdm
  {
    interface AssocSink
    {
      void onCreated(int id, @androidx.annotation.Nullable BluetoothDevice device);
    }

    static void associate(Activity a, CompanionDeviceManager cdm, AssociationRequest request,
                          java.util.function.Consumer<IntentSender> onChooser, AssocSink onCreated,
                          java.util.function.Consumer<CharSequence> onFail)
    {
      cdm.associate(request, a.getMainExecutor(), new CompanionDeviceManager.Callback() {
        @Override
        public void onAssociationPending(IntentSender chooser)
        {
          onChooser.accept(chooser);
        }

        @Override
        public void onAssociationCreated(android.companion.AssociationInfo info)
        {
          BluetoothDevice dev = null;
          if (Build.VERSION.SDK_INT >= 34 && info.getAssociatedDevice() != null
              && info.getAssociatedDevice().getBleDevice() != null)
            dev = info.getAssociatedDevice().getBleDevice().getDevice();
          onCreated.onCreated(info.getId(), dev);
        }

        @Override
        public void onFailure(CharSequence error)
        {
          onFail.accept(error);
        }
      });
    }

    @SuppressWarnings("deprecation")
    static @androidx.annotation.Nullable BluetoothDevice associatedDevice(
        Intent data, @androidx.annotation.Nullable BluetoothAdapter adapter,
        @androidx.annotation.Nullable BluetoothDevice fallback)
    {
      if (Build.VERSION.SDK_INT >= 34 && data != null)
      {
        android.companion.AssociationInfo extra =
            data.getParcelableExtra(CompanionDeviceManager.EXTRA_ASSOCIATION,
                                    android.companion.AssociationInfo.class);
        if (extra != null)
        {
          if (extra.getAssociatedDevice() != null && extra.getAssociatedDevice().getBleDevice() != null)
            return extra.getAssociatedDevice().getBleDevice().getDevice();
          if (adapter != null && extra.getDeviceMacAddress() != null)
            return adapter.getRemoteLeDevice(extra.getDeviceMacAddress().toString().toUpperCase(Locale.ROOT),
                                             BluetoothDevice.ADDRESS_TYPE_RANDOM);
        }
      }
      return fallback;
    }
  }
}
