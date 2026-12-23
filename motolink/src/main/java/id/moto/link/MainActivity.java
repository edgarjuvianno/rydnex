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
import android.companion.AssociationInfo;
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
import android.content.res.ColorStateList;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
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
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import id.moto.link.protocol.Forecast;
import id.moto.link.protocol.Messages;
import id.moto.link.protocol.Protocol;
import id.moto.link.protocol.ProtocolException;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/// Status and setup: permissions, pairing with Moto Nav (CompanionDeviceManager + bonding) and the battery
/// exemption.
@SuppressLint("MissingPermission")
public final class MainActivity extends Activity implements LinkState.Listener
{
  private static final String TAG = "MotoLink";
  private static final int REQ_NEARBY = 1;
  private static final int REQ_NOTIFICATIONS = 2;
  private static final int REQ_FIND = 5;
  private static final int REQ_ASSOCIATE = 3;
  private Dialog mPinDialog;
  private Dialog mLastSheet;
  private static final int REQ_LOCATION = 4;
  private static final long BOND_TIMEOUT_MS = 60_000L;

  private final Handler mHandler = new Handler(Looper.getMainLooper());
  private LinkState mState;
  private CompanionDeviceManager mCdm;

  private boolean mDark;
  private int mBg, mCard, mText, mDim, mAccent, mOk, mWarn;

  private TextView mStatusLabel;
  private View mStatusDot;
  private TextView mStatusTitle;
  private TextView mStatusDetail;
  private TextView mConnectNow;
  private TextView mUnitsRow;
  private TextView mPairCancel;
  /// Set when the last pairing attempt failed; cleared by the next Pair.
  private boolean mPairingFailed;
  private long mBondStart;
  private final Runnable mBondTick = new Runnable() {
    @Override
    public void run()
    {
      // The bond broadcast doesn't always reach us (seen on Android 16), so also look at the state itself.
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
  private TextView mUpdateStatus;
  private TextView mUpdateButton;
  static final String EXTRA_ADD_HEAD_UNIT = "add_head_unit";
  private TextView mNotifsDetail;
  private ScrollView mScroll;
  private LinearLayout mRoot;
  /// Scrim and bottom sheet for a place shared from a maps app, on top of the main screen.
  private FrameLayout mShareScrim;
  private LinearLayout mShare;
  /// Bumped per share so a slow lookup can't overwrite a newer one.
  private int mShareSeq;
  private LinearLayout mPlaces;
  private LinearLayout mTrips;
  private LinearLayout mBike;
  private LinearLayout mWeather;
  private LinearLayout mStatusCard;
  private LinearLayout mNotifsCard;
  private LinearLayout mNeededBox;
  private LinearLayout mNeeded;
  private LinearLayout mFeaturesBox;
  private LinearLayout mFeatures;
  private LinearLayout mOnlineBox;
  private EditText mTomTomInput;
  private TextView mTomTomStatus;
  private LinearLayout mUpdateRow;
  /// A feature whose permission is being granted on an Android settings page.
  private Features mAwaiting;
  /// Progress or error of the pairing flow, shown under the Pair step; null when idle.
  private String mPairingNote;

  private AssociationInfo mNewAssociation;
  private BluetoothDevice mBonding;
  private boolean mReceiverRegistered;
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
    return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
  }

  @Override
  protected void onCreate(Bundle savedInstanceState)
  {
    super.onCreate(savedInstanceState);
    getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    I18n.init(this);
    mState = LinkState.get(this);
    mCdm = getSystemService(CompanionDeviceManager.class);
    mDark = getResources().getConfiguration().isNightModeActive();
    mBg = mDark ? 0xFF12161B : 0xFFEFF2F5;
    mCard = mDark ? 0xFF151A21 : 0xFFFFFFFF;
    mText = mDark ? 0xFFF2F4F7 : 0xFF0B0D10;
    mDim = mDark ? 0xFFB4BCC8 : 0xFF4A515B;
    mAccent = mDark ? 0xFFF01826 : 0xFFD8101C;
    mOk = mDark ? 0xFF3DDC84 : 0xFF00702A;
    mWarn = mDark ? 0xFFFFB300 : 0xFF9A5B00;

    ScrollView scroll = new ScrollView(this);
    mScroll = scroll;
    scroll.setBackgroundColor(mBg);
    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    mRoot = root;
    root.setPadding(dp(16), dp(8), dp(16), dp(24));
    scroll.addView(root);

    TextView title = text("RYDNEX LINK", 30, true, mText);
    title.setTypeface(Fonts.condensedBold(this));
    title.setPadding(dp(4), dp(8), 0, dp(8));
    LinearLayout titleRow = new LinearLayout(this);
    titleRow.setOrientation(LinearLayout.HORIZONTAL);
    titleRow.setGravity(Gravity.CENTER_VERTICAL);
    titleRow.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    titleRow.addView(languageToggle());
    root.addView(titleRow);

    LinearLayout status = card();
    LinearLayout statusHead = new LinearLayout(this);
    statusHead.setOrientation(LinearLayout.HORIZONTAL);
    statusHead.setGravity(Gravity.CENTER_VERTICAL);
    mStatusDot = new View(this);
    LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(10), dp(10));
    dotLp.rightMargin = dp(10);
    statusHead.addView(mStatusDot, dotLp);
    mStatusLabel = text("", 13, true, mAccent);
    mStatusLabel.setAllCaps(true);
    mStatusLabel.setLetterSpacing(0.1f);
    statusHead.addView(mStatusLabel);
    status.addView(statusHead);
    mStatusTitle = text("", 30, true, mText);
    mStatusTitle.setTypeface(Fonts.condensedBold(this));
    status.addView(mStatusTitle);
    mStatusDetail = text("", 14, false, mDim);
    status.addView(mStatusDetail);
    mConnectNow = button(I18n.t("Connect now"), true, v -> LinkService.start(this, "manual"));
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                                                                 ViewGroup.LayoutParams.WRAP_CONTENT);
    lp.topMargin = dp(10);
    status.addView(mConnectNow, lp);
    mPairCancel = button(I18n.t("Cancel"), false, v -> cancelPairing());
    LinearLayout.LayoutParams cancelLp =
        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    cancelLp.topMargin = dp(10);
    status.addView(mPairCancel, cancelLp);
    mUnitsRow = text("", 15, true, mText);
    mUnitsRow.setPadding(dp(12), dp(10), dp(12), dp(10));
    mUnitsRow.setBackground(rounded(mDark ? 0xFF1F252D : 0xFFEFF2F5, dp(12)));
    mUnitsRow.setOnClickListener(v -> startActivity(new Intent(this, HeadUnitsActivity.class)));
    LinearLayout.LayoutParams unitsLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                      ViewGroup.LayoutParams.WRAP_CONTENT);
    unitsLp.topMargin = dp(10);
    status.addView(mUnitsRow, unitsLp);
    mStatusCard = status;
    root.addView(status);
    mBike = card();
    root.addView(mBike);
    mTrips = card();
    root.addView(mTrips);
    mWeather = card();
    root.addView(mWeather);

    LinearLayout notifs = card();
    LinearLayout notifsHead = new LinearLayout(this);
    notifsHead.setOrientation(LinearLayout.HORIZONTAL);
    notifsHead.setGravity(Gravity.CENTER_VERTICAL);
    TextView notifsLabel = text(I18n.t("Notifications"), 12, true, mAccent);
    notifsLabel.setAllCaps(true);
    notifsLabel.setLetterSpacing(0.08f);
    notifsHead.addView(notifsLabel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    notifsHead.addView(text("›", 20, false, mDim));
    notifs.addView(notifsHead);
    mNotifsDetail = text("", 16, false, mText);
    notifs.addView(mNotifsDetail);
    notifs.setOnClickListener(v -> startActivity(new Intent(this, NotificationsActivity.class)));
    mNotifsCard = notifs;
    root.addView(notifs);

    mPlaces = card();
    root.addView(mPlaces);
    TextView placesHint = text(I18n.t("To send a place, tap Share in your maps app and pick RYDNEX LINK."), 14, false, mDim);
    placesHint.setPadding(dp(4), dp(2), dp(4), dp(6));
    root.addView(placesHint);

    mNeededBox = new LinearLayout(this);
    mNeededBox.setOrientation(LinearLayout.VERTICAL);
    mNeededBox.addView(sectionLabel(I18n.t("Needed")));
    mNeeded = card();
    mNeededBox.addView(mNeeded);
    root.addView(mNeededBox);

    mFeaturesBox = new LinearLayout(this);
    mFeaturesBox.setOrientation(LinearLayout.VERTICAL);
    mFeaturesBox.addView(sectionLabel(I18n.t("Features · off until you turn them on")));
    mFeatures = card();
    mFeaturesBox.addView(mFeatures);
    root.addView(mFeaturesBox);

    root.addView(sectionLabel(I18n.t("Online data")));
    mOnlineBox = card();
    root.addView(mOnlineBox);
    mUpdateRow = updateRow();

    FrameLayout frame = new FrameLayout(this);
    frame.addView(scroll);
    mShareScrim = new FrameLayout(this);
    mShareScrim.setBackgroundColor(0x99000000);
    mShareScrim.setVisibility(View.GONE);
    mShareScrim.setOnClickListener(v -> hideShare());
    mShare = new LinearLayout(this);
    mShare.setOrientation(LinearLayout.VERTICAL);
    mShare.setClickable(true);
    mShare.setPadding(dp(24), dp(12), dp(24), dp(24));
    GradientDrawable sheet = new GradientDrawable();
    sheet.setColor(mCard);
    sheet.setCornerRadii(new float[] {dp(22), dp(22), dp(22), dp(22), 0, 0, 0, 0});
    mShare.setBackground(sheet);
    mShareScrim.addView(mShare, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                             ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
    frame.addView(mShareScrim);

    // Attach inset listener only after mShare exists.
    scroll.setOnApplyWindowInsetsListener((v, insets) -> {
      Insets bars = insets.getInsets(WindowInsets.Type.systemBars());
      Insets ime = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
          ? insets.getInsets(WindowInsets.Type.ime())
          : Insets.NONE;
      int bottom = Math.max(bars.bottom, ime.bottom);
      v.setPadding(bars.left, bars.top, bars.right, bottom);
      if (mShare != null)
        mShare.setPadding(dp(24), dp(12), dp(24), dp(24) + bottom);
      if (ime.bottom > 0 && mTomTomInput != null && mTomTomInput.hasFocus())
      {
        int target = Math.max(0, mOnlineBox.getTop() - dp(24));
        scroll.post(() -> scroll.smoothScrollTo(0, target));
      }
      return WindowInsets.CONSUMED;
    });

    setContentView(frame);
    if (savedInstanceState == null)
      handleShare(getIntent());
  }

  @Override
  protected void onNewIntent(Intent intent)
  {
    super.onNewIntent(intent);
    if (intent.getBooleanExtra(EXTRA_ADD_HEAD_UNIT, false))
    {
      pair();
      return;
    }
    handleShare(intent);
  }

  // ---- Shared places ----

  /// Share → RYDNEX LINK from a maps app, or a geo: link opened with it.
  private void handleShare(Intent intent)
  {
    String text = sharedText(intent);
    if (text == null)
      return;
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
    // Some apps put the place name in the subject and only the link in the text.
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
    TextView name = text(placeName, 28, true, mText);
    name.setTypeface(Fonts.condensedBold(this));
    name.setPadding(0, dp(6), 0, dp(6));
    mShare.addView(name);
    if (!r.addr.isEmpty())
      mShare.addView(text(r.addr, 15, false, mDim));
    TextView coords = text(String.format(Locale.ROOT, "%.5f, %.5f · %s", r.lat, r.lon,
                                         r.exact ? I18n.t("exact pin") : I18n.t("approximate")),
                           15, false, mDim);
    coords.setTypeface(Fonts.mono(this));
    coords.setPadding(0, dp(8), 0, dp(12));
    mShare.addView(coords);
    MapPreview map = new MapPreview(this, r.lat, r.lon, mDark ? 0xFF1C2A3A : 0xFFC9D3DD, mAccent, mDark);
    LinearLayout.LayoutParams mapLp = fill(0);
    mapLp.height = dp(170);
    mapLp.bottomMargin = dp(14);
    mShare.addView(map, mapLp);

    boolean linked = LinkService.isLinked();
    LinearLayout chip = new LinearLayout(this);
    chip.setOrientation(LinearLayout.HORIZONTAL);
    chip.setGravity(Gravity.CENTER_VERTICAL);
    chip.setPadding(dp(12), dp(6), dp(14), dp(6));
    chip.setBackground(rounded(mDark ? 0xFF1F252D : 0xFFDDE2E8, dp(16)));
    View dot = new View(this);
    dot.setBackground(rounded(linked ? mOk : mWarn, dp(5)));
    LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(10), dp(10));
    dotLp.rightMargin = dp(8);
    chip.addView(dot, dotLp);
    chip.addView(text(linked ? I18n.t("RYDNEX connected") : I18n.t("Sends when RYDNEX connects"), 14, true, mText));
    LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                                                                     ViewGroup.LayoutParams.WRAP_CONTENT);
    chipLp.bottomMargin = dp(14);
    mShare.addView(chip, chipLp);

    mShare.addView(sheetButton(I18n.t("Navigate"), true, v -> sendShared(r, placeName, Messages.Place.NAVIGATE)), fill(0));
    LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.HORIZONTAL);
    LinearLayout.LayoutParams left = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    row.addView(sheetButton(I18n.t("Show on map"), false, v -> sendShared(r, placeName, Messages.Place.SHOW)), left);
    LinearLayout.LayoutParams right = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    right.leftMargin = dp(12);
    row.addView(sheetButton(I18n.t("Save place"), false, v -> sendShared(r, placeName, Messages.Place.SAVE)), right);
    mShare.addView(row, fill(dp(12)));
  }

  private TextView sheetButton(String label, boolean primary, View.OnClickListener onClick)
  {
    TextView b = text(label, primary ? 17 : 16, true, primary ? 0xFFFFFFFF : mText);
    b.setGravity(Gravity.CENTER);
    b.setPadding(dp(16), dp(15), dp(16), dp(15));
    b.setBackground(rounded(primary ? mAccent : (mDark ? 0xFF1F252D : 0xFFDDE2E8), dp(28)));
    b.setOnClickListener(onClick);
    return b;
  }

  private void sendShared(PlaceLink.Result r, String name, String action)
  {
    LinkService.sendPlace(this, new Messages.Place(PlaceQueue.newId(), name, r.addr, r.lat, r.lon, r.exact, action));
    Toast.makeText(this, LinkService.isLinked() ? I18n.t("Sent to RYDNEX") : I18n.t("Sends when RYDNEX connects"), Toast.LENGTH_SHORT)
        .show();
    hideShare();
    render();
  }

  private void openSheet()
  {
    // Cancelling also drops a running fade-out's "hide when done".
    mShareScrim.animate().cancel();
    if (mShareScrim.getVisibility() != View.VISIBLE)
    {
      mShareScrim.setVisibility(View.VISIBLE);
      mShareScrim.setAlpha(0f);
      mShare.setTranslationY(dp(400));
      mShare.animate().translationY(0f).setDuration(220L).start();
    }
    mShareScrim.animate().alpha(1f).setDuration(150L).start();
  }

  /// Clears the sheet and puts back its grab handle and label.
  private void startSheet()
  {
    mShare.removeAllViews();
    View grab = new View(this);
    grab.setBackground(rounded(mDark ? 0xFF1F252D : 0xFFDDE2E8, dp(2)));
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(36), dp(4));
    lp.gravity = Gravity.CENTER_HORIZONTAL;
    lp.bottomMargin = dp(18);
    mShare.addView(grab, lp);
    TextView label = label(I18n.t("Send to RYDNEX"));
    label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
    label.setLetterSpacing(0.1f);
    mShare.addView(label);
  }

  private void hideShare()
  {
    ++mShareSeq; // A lookup still running must not reopen it.
    mShareScrim.animate().alpha(0f).setDuration(150L).withEndAction(() -> mShareScrim.setVisibility(View.GONE))
        .start();
  }

  @Override
  @SuppressWarnings("deprecation")
  public void onBackPressed()
  {
    if (mShareScrim.getVisibility() == View.VISIBLE)
      hideShare();
    else
      super.onBackPressed();
  }

  private TextView label(String s)
  {
    TextView t = text(s, 12, true, mAccent);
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

  @Override
  protected void onResume()
  {
    super.onResume();
    mState.addListener(this);
    mHandler.post(mTick);
    if (mBonding != null)
      registerBondReceiverIfNeeded();
    onBackFromSettings();
    WeatherUpdater.update(this);
    if (mState.isPaired())
      LinkService.start(this, "app");
  }

  @Override
  protected void onPause()
  {
    super.onPause();
    mState.removeListener(this);
    mHandler.removeCallbacks(mTick);
    unregisterBondReceiverIfNeeded();
  }

  @Override
  protected void onDestroy()
  {
    stopBonding();
    super.onDestroy();
  }

  @Override
  public void onLinkStateChanged()
  {
    render();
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
    String label;
    String title = mState.headName();
    StringBuilder detail = new StringBuilder();
    int labelColor = mAccent;
    switch (mState.status())
    {
    case NOT_PAIRED:
      label = I18n.t("Not paired");
      title = I18n.t("No head unit");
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
      }
      else if (mPairingNote == null)
        detail.append(I18n.t("On RYDNEX open Settings → Phone link → Pair a phone, then tap Pair here."));
      break;
    case CONNECTED:
      label = I18n.t("Connected");
      labelColor = mOk;
      int battery = mState.headBattery();
      if (battery >= 0)
        detail.append(I18n.t("Head unit ")).append(battery).append('%').append(mState.headCharging() ? I18n.t(" charging") : "")
            .append(" · ");
      detail.append(I18n.t("since ")).append(hm.format(new Date(mState.connectedSince())));
      if (!mState.headApp().isEmpty())
        detail.append(I18n.t("\nRYDNEX ")).append(mState.headApp());
      break;
    case CONNECTING:
      label = I18n.t("Connecting");
      detail.append(lastSeen(hm));
      break;
    case BLUETOOTH_OFF:
      label = I18n.t("Bluetooth is off");
      detail.append(I18n.t("Turn Bluetooth on to link with RYDNEX."));
      break;
    case REPAIR_NEEDED:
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
    mStatusLabel.setText(label);
    mStatusLabel.setTextColor(labelColor);
    mStatusDot.setBackground(rounded(labelColor, dp(5)));
    mStatusTitle.setText(title);
    if (mPairingNote != null)
      detail.append(detail.length() > 0 ? "\n" : "").append(mPairingNote);
    mStatusDetail.setText(detail);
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
    NotifPrefs prefs = new NotifPrefs(this);
    int allowed = prefs.allowedCount();
    if (!NotifListener.isEnabled(this))
      mNotifsDetail.setText(I18n.t("Off · allow notification access below"));
    else if (!prefs.enabled())
      mNotifsDetail.setText(I18n.t("Off"));
    else if (allowed == 0)
      mNotifsDetail.setText(I18n.t("No apps switched on yet"));
    else
    {
      SpannableStringBuilder sb = new SpannableStringBuilder();
      sb.append(String.valueOf(prefs.sentToday()), new StyleSpan(Typeface.BOLD), 0);
      int dimFrom = sb.length();
      sb.append(I18n.t(" sent today"));
      sb.append(" · ").append(String.valueOf(allowed)).append(allowed == 1 ? I18n.t(" app on") : I18n.t(" apps on"));
      sb.setSpan(new ForegroundColorSpan(mDim), dimFrom, sb.length(), 0);
      mNotifsDetail.setText(sb);
    }
    renderBike();
    renderTrips(hm);
    renderWeather(hm);
    renderPlaces(hm);
    mNotifsCard.setVisibility(Features.isOn(this, Features.FORWARD) ? View.VISIBLE : View.GONE);
    mWeather.setVisibility(Features.isOn(this, Features.WEATHER) ? mWeather.getVisibility() : View.GONE);
    renderSetup();
  }

  private void renderWeather(SimpleDateFormat hm)
  {
    mWeather.removeAllViews();
    Messages.Weather w = null;
    String json = mState.weather();
    try
    {
      w = json == null ? null : Messages.parseWeather(json);
    }
    catch (ProtocolException e)
    {
      Log.w(TAG, "Dropping a broken stored forecast", e);
    }
    boolean busy = WeatherUpdater.isBusy();
    mWeather.setVisibility(w == null && !busy ? View.GONE : View.VISIBLE);
    mWeather.addView(label(I18n.t("Weather")));
    if (w == null)
    {
      TextView loading = text(I18n.t("Getting the weather…"), 17, true, mText);
      loading.setPadding(0, dp(4), 0, 0);
      mWeather.addView(loading);
      return;
    }
    LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setPadding(0, dp(4), 0, dp(4));
    TextView big = text(w.temp + "° " + I18n.t(Forecast.name(w.code)), 30, true, mText);
    big.setTypeface(Fonts.condensedBold(this));
    row.addView(big, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    if (!w.city.isEmpty())
      row.addView(text(w.city, 15, false, mDim));
    mWeather.addView(row);
    String rain = I18n.rainHint(Forecast.rainHint(w));
    if (!rain.isEmpty())
      mWeather.addView(text(rain, 15, true, mDark ? 0xFF5EA2FF : 0xFF1E63C8));
    String updated = busy ? I18n.t("Updating…") : I18n.t("Updated ") + hm.format(new Date(w.time * 1000)) + I18n.t(" for this phone's location");
    TextView when = text(updated, 15, false, mDim);
    when.setPadding(0, dp(4), 0, 0);
    mWeather.addView(when);
  }

  private void renderTrips(SimpleDateFormat hm)
  {
    mTrips.removeAllViews();
    mTrips.setVisibility(mState.isPaired() ? View.VISIBLE : View.GONE);
    TextView label = text(I18n.t("Trips"), 12, true, mAccent);
    label.setAllCaps(true);
    label.setLetterSpacing(0.08f);
    mTrips.addView(label);
    TripQueue queue = new TripQueue(this);
    String last = "";
    for (TripQueue.Entry e : queue.entries())
    {
      if (e.sent)
      {
        if (last.isEmpty())
          last = I18n.t(" Last: ") + e.name + ", " + hm.format(new Date(e.time));
        continue;
      }
      LinkState.HeadUnit unit = mState.unit(e.address);
      LinearLayout row = new LinearLayout(this);
      row.setOrientation(LinearLayout.HORIZONTAL);
      row.setGravity(Gravity.CENTER_VERTICAL);
      row.setPadding(0, dp(8), 0, dp(4));
      LinearLayout texts = new LinearLayout(this);
      texts.setOrientation(LinearLayout.VERTICAL);
      TextView name = text(e.name, 16, true, mText);
      name.setSingleLine(true);
      name.setEllipsize(android.text.TextUtils.TruncateAt.END);
      texts.addView(name);
      texts.addView(text(I18n.t("Waiting for ") + (unit == null ? I18n.t("RYDNEX") : unit.name), 14, false, mWarn));
      row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
      String id = e.id;
      row.addView(button(I18n.t("Cancel"), false, v -> {
        queue.cancel(id);
        render();
      }));
      mTrips.addView(row);
    }
    TextView hint = text(I18n.t("Send a .gpx route to RYDNEX.") + last, 15, false, mDim);
    hint.setPadding(0, dp(4), 0, dp(10));
    mTrips.addView(hint);
    mTrips.addView(button(I18n.t("Send GPX to RYDNEX"), true, v -> startActivity(new Intent(this, SendTripActivity.class))));
    LinkState.HeadUnit unit = mState.unit(mState.address());
    if (unit != null && Protocol.supportsRides(unit.minor))
    {
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                   ViewGroup.LayoutParams.WRAP_CONTENT);
      lp.topMargin = dp(8);
      mTrips.addView(button(I18n.t("Rides on RYDNEX ›"), false, v -> startActivity(new Intent(this, RidesActivity.class))),
                     lp);
    }
  }

  private void renderBike()
  {
    mBike.removeAllViews();
    BikeStore store = BikeStore.get(this);
    BikeStore.Pos pos = store.pos();
    boolean show = mState.isPaired() && Features.isOn(this, Features.BIKE) && pos != null;
    mBike.setVisibility(show ? View.VISIBLE : View.GONE);
    if (!show)
      return;
    long ageMs = Math.max(0, System.currentTimeMillis() - pos.fixTime);
    boolean stale = ageMs > 48L * 3_600_000L;
    LinearLayout head = new LinearLayout(this);
    head.setGravity(Gravity.CENTER_VERTICAL);
    TextView label = text(I18n.t("Bike"), 12, true, mAccent);
    label.setAllCaps(true);
    label.setLetterSpacing(0.08f);
    head.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    if (pos.parked && calendarDayDiff(pos.fixTime, System.currentTimeMillis()) >= 7)
    {
      TextView tag = text(I18n.t("May be outdated"), 11, true, mWarn);
      tag.setGravity(Gravity.CENTER);
      tag.setPadding(dp(8), dp(2), dp(8), dp(2));
      tag.setBackground(rounded((mWarn & 0x00FFFFFF) | 0x33000000, dp(10)));
      head.addView(tag);
    }
    mBike.addView(head);
    String when = new SimpleDateFormat("EEE d MMM · HH:mm", I18n.locale()).format(new Date(pos.fixTime));
    if (!pos.parked)
    {
      mBike.addView(text(ageMs <= 120_000 ? I18n.t("Riding") : I18n.t("Last seen riding ") + ageSuffix(pos.fixTime),
                         16, true, mText));
      mBike.addView(text(when, 13, false, mDim));
      if (stale)
        addStaleLine();
      return;
    }
    mBike.addView(text(ageMs < 60_000 ? I18n.t("Parked just now") : I18n.t("Parked ") + ageSuffix(pos.fixTime),
                       16, true, mText));
    mBike.addView(text(when, 13, false, mDim));
    if (pos.approximate())
    {
      TextView hint = text(I18n.t("GPS was lost ") + (pos.accuracyM > 0 ? pos.accuracyM + " m " : "")
                               + I18n.t("from here: probably indoors."),
                           13, false, mWarn);
      hint.setPadding(0, dp(6), 0, 0);
      mBike.addView(hint);
    }
    if (stale)
      addStaleLine();
    MapPreview map = new MapPreview(this, pos.lat, pos.lon, mDark ? 0xFF1C2A3A : 0xFFC9D3DD, mAccent, mDark);
    LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(150));
    mlp.topMargin = dp(8);
    mBike.addView(map, mlp);
    map.setOnClickListener(v -> InteractiveMap.show(this, I18n.t("Parked bike"), pos.lat, pos.lon, 16, null,
                                                    mAccent, mDark));
    if (store.hasNote())
    {
      LinearLayout row = new LinearLayout(this);
      row.setGravity(Gravity.CENTER_VERTICAL);
      row.setPadding(dp(14), dp(14), dp(14), dp(14));
      row.setMinimumHeight(dp(52));
      row.setBackground(rounded(mDark ? 0xFF1F252D : 0xFFEFF2F5, dp(12)));
      String note = store.note().isEmpty() ? I18n.t("Photo") : store.note();
      TextView t = text(note, 16, false, mText);
      t.setSingleLine(true);
      t.setEllipsize(android.text.TextUtils.TruncateAt.END);
      row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
      row.addView(text("›", 20, false, mDim));
      row.setOnClickListener(v -> startActivity(new Intent(this, BikeNoteActivity.class)));
      LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                    ViewGroup.LayoutParams.WRAP_CONTENT);
      rlp.topMargin = dp(10);
      mBike.addView(row, rlp);
    }
    LinearLayout buttons = new LinearLayout(this);
    buttons.setPadding(0, dp(10), 0, 0);
    TextView walk = button(I18n.t("Walk to bike"), true, v -> walkTo(pos));
    LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    buttons.addView(walk, wlp);
    if (!store.hasNote())
    {
      TextView note = button(I18n.t("Note"), false, v -> startActivity(new Intent(this, BikeNoteActivity.class)));
      LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
      nlp.leftMargin = dp(8);
      buttons.addView(note, nlp);
    }
    mBike.addView(buttons);
  }

  private void addStaleLine()
  {
    TextView line = text(I18n.t("RYDNEX hasn't sent a newer position since then."), 13, false, mDim);
    line.setPadding(0, dp(6), 0, 0);
    mBike.addView(line);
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

  private void renderPlaces(SimpleDateFormat hm)
  {
    mPlaces.removeAllViews();
    TextView label = text(I18n.t("Places"), 12, true, mAccent);
    label.setAllCaps(true);
    label.setLetterSpacing(0.08f);
    mPlaces.addView(label);
    List<PlaceQueue.Entry> entries = new PlaceQueue(this).entries();
    mPlaces.setVisibility(entries.isEmpty() ? View.GONE : View.VISIBLE);
    for (int i = 0; i < Math.min(3, entries.size()); ++i)
    {
      PlaceQueue.Entry e = entries.get(i);
      if (i > 0)
      {
        View div = new View(this);
        div.setBackgroundColor(mDark ? 0xFF1F252D : 0xFFDDE2E8);
        LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                       Math.max(1, dp(1)));
        divLp.setMargins(0, dp(6), 0, dp(2));
        mPlaces.addView(div, divLp);
      }
      LinearLayout row = new LinearLayout(this);
      row.setOrientation(LinearLayout.HORIZONTAL);
      row.setGravity(Gravity.CENTER_VERTICAL);
      row.setPadding(0, dp(8), 0, dp(4));
      LinearLayout texts = new LinearLayout(this);
      texts.setOrientation(LinearLayout.VERTICAL);
      TextView name = text(e.place.name, 16, true, mText);
      name.setSingleLine(true);
      name.setEllipsize(android.text.TextUtils.TruncateAt.END);
      texts.addView(name);
      String action = switch (e.place.action)
      {
        case Messages.Place.NAVIGATE -> I18n.t("Navigate");
        case Messages.Place.SAVE -> I18n.t("Save");
        default -> I18n.t("Show");
      };
      texts.addView(text(action + " · " + (e.sent ? I18n.t("sent ") + hm.format(new Date(e.time)) : I18n.t("waiting for RYDNEX")),
                         14, false, mDim));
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
      mPlaces.addView(row);
    }
  }

  // ---- App update ----

  private LinearLayout updateRow()
  {
    mUpdateButton = button(I18n.t("Check"), false, v -> checkUpdate());
    LinearLayout row = setupRow(
        null, I18n.t("Update"), I18n.t("RYDNEX LINK ") + BuildConfig.VERSION_NAME + I18n.t(" · tap Update to download from GitHub"),
        mDim, mUpdateButton);
    mUpdateStatus = (TextView) ((LinearLayout) row.getChildAt(0)).getChildAt(1);
    return row;
  }

  private void updateStatus(String status)
  {
    mUpdateStatus.setText(status);
  }

  private void checkUpdate()
  {
    updateStatus(I18n.t("Checking…"));
    mUpdateButton.setVisibility(View.GONE);
    LinkUpdater.check((release, error) -> {
      mUpdateButton.setVisibility(View.VISIBLE);
      if (release == null || !release.isNewer())
      {
        updateStatus(error != null ? error : I18n.t("Up to date"));
        return;
      }
      updateStatus(I18n.t("Version ") + release.version + I18n.t(" is available")
                   + (release.size > 0 ? String.format(Locale.ENGLISH, " · %.1f MB", release.size / 1e6) : ""));
      mUpdateButton.setText(I18n.t("Update"));
      mUpdateButton.setOnClickListener(v -> {
        updateStatus(I18n.t("Opening in your browser — tap the downloaded file to install it."));
        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(release.apkUrl)));
      });
    });
  }

  private void renderUnitsRow()
  {
    List<LinkState.HeadUnit> units = mState.units();
    SpannableStringBuilder sb = new SpannableStringBuilder();
    if (units.isEmpty())
    {
      sb.append(I18n.t("Head units"));
      int from = sb.length();
      sb.append(mBonding != null ? I18n.t(" · pairing…") : I18n.t(" · none paired yet"));
      sb.setSpan(new ForegroundColorSpan(mDim), from, sb.length(), 0);
      sb.append("  ›");
      mUnitsRow.setText(sb);
      return;
    }
    sb.append(units.size() == 1 ? I18n.t("1 head unit") : units.size() + I18n.t(" head units"));
    int dimFrom = sb.length();
    String current = mState.address();
    boolean linked = mState.status() == LinkState.Status.CONNECTED;
    for (LinkState.HeadUnit u : units)
      if (!linked || !u.address.equals(current))
      {
        sb.append(" · ").append(u.name).append(u.forgotten ? I18n.t(" forgot this phone")
                                               : u.refused ? I18n.t(" not accepted")
                                                           : I18n.t(" waiting"));
        break;
      }
    sb.setSpan(new ForegroundColorSpan(mDim), dimFrom, sb.length(), 0);
    sb.append("  ›");
    mUnitsRow.setText(sb);
  }

  private static long calendarDayDiff(long from, long to)
  {
    TimeZone tz = TimeZone.getDefault();
    return (to + tz.getOffset(to)) / 86_400_000L - (from + tz.getOffset(from)) / 86_400_000L;
  }

  private static String ageSuffix(long fixTime)
  {
    long now = System.currentTimeMillis();
    long minutes = Math.max(0, now - fixTime) / 60_000L;
    if (minutes < 1)
      return I18n.t("just now");
    if (minutes < 60)
      return String.format(I18n.locale(), I18n.t("%d min ago"), minutes);
    long hours = minutes / 60;
    if (hours < 24)
      return hours == 1 ? I18n.t("1 hour ago") : String.format(I18n.locale(), I18n.t("%d hours ago"), hours);
    long days = calendarDayDiff(fixTime, now);
    if (days < 1)
      days = hours / 24;
    if (days < 7)
      return days == 1 ? I18n.t("1 day ago") : String.format(I18n.locale(), I18n.t("%d days ago"), days);
    if (days < 14)
      return I18n.t("a week ago");
    return String.format(I18n.locale(), I18n.t("%d weeks ago"), days / 7);
  }

  private String lastSeen(SimpleDateFormat hm)
  {
    long seen = mState.lastSeen();
    if (seen == 0)
      return I18n.t("Not seen yet.");
    long min = (System.currentTimeMillis() - seen) / 60_000L;
    String ago = min < 1 ? I18n.t("just now") : min < 60 ? min + I18n.t(" min ago") : min < 2880 ? min / 60 + I18n.t(" h ago") : min / 1440 + I18n.t(" days ago");
    return I18n.t("Last seen ") + hm.format(new Date(seen)) + ", " + ago + ".";
  }

  private TextView sectionLabel(String s)
  {
    TextView t = text(s, 12, true, mAccent);
    t.setAllCaps(true);
    t.setLetterSpacing(0.08f);
    t.setPadding(dp(4), dp(12), 0, dp(4));
    return t;
  }

  private void renderSetup()
  {
    boolean nearby = LinkService.hasPermission(this);
    mNeeded.removeAllViews();
    setupRow(mNeeded, I18n.t("Nearby devices"), nearby ? I18n.t("Allowed") : I18n.t("To connect to RYDNEX"), mDim,
             nearby
                 ? text("✓", 18, true, mOk)
                 : button(I18n.t("Allow"), true,
                          v -> requestPermissions(new String[] {Manifest.permission.BLUETOOTH_CONNECT}, REQ_NEARBY)));
    mRoot.removeView(mNeededBox);
    int featuresIdx = mRoot.indexOfChild(mFeaturesBox);
    int statusIdx = mRoot.indexOfChild(mStatusCard);
    int targetIdx = nearby ? Math.max(0, featuresIdx) : Math.min(mRoot.getChildCount(), statusIdx + 1);
    mRoot.addView(mNeededBox, targetIdx);

    mFeatures.removeAllViews();
    for (Features f : Features.values())
      featureRow(f);
    ViewGroup parent = (ViewGroup) mUpdateRow.getParent();
    if (parent != null)
      parent.removeView(mUpdateRow);
    addDivider(mFeatures);
    mFeatures.addView(mUpdateRow);
    renderOnlineKey();
  }

  private void renderOnlineKey()
  {
    mOnlineBox.removeAllViews();
    TextView explain = text(I18n.t("With your own TomTom API key, LINK fetches traffic and online place "
                                   + "search for RYDNEX over this phone's mobile data. Without a key, online "
                                   + "features stay off. The key is stored only on this phone and is never "
                                   + "sent to the head unit. If the monthly TomTom limit runs out, online "
                                   + "features pause until it resets."), 13, false, mDim);
    explain.setPadding(dp(4), dp(6), dp(4), dp(2));
    mOnlineBox.addView(explain);

    String saved = OnlineData.tomTomKey(this);
    mTomTomInput = new EditText(this);
    mTomTomInput.setSingleLine(true);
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
    inputLp.setMargins(dp(4), dp(4), dp(4), dp(2));
    mOnlineBox.addView(mTomTomInput, inputLp);

    mTomTomStatus = text(tomTomStatusText(saved), 13, false,
                         OnlineData.isBlocked(this) ? mWarn : mDim);
    mTomTomStatus.setPadding(dp(4), dp(2), dp(4), dp(4));
    mOnlineBox.addView(mTomTomStatus);

    LinearLayout row = new LinearLayout(this);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setPadding(dp(4), dp(4), dp(4), dp(8));
    row.addView(button(I18n.t("Save key"), true, v -> {
      String value = mTomTomInput.getText().toString().trim();
      if (value.isEmpty())
      {
        mTomTomStatus.setText(I18n.t("Enter a key first."));
        return;
      }
      OnlineData.setTomTomKey(this, value);
      renderOnlineKey();
    }));
    TextView test = button(I18n.t("Test key"), false, v -> testTomTomKey());
    LinearLayout.LayoutParams testLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                                                                     ViewGroup.LayoutParams.WRAP_CONTENT);
    testLp.leftMargin = dp(8);
    row.addView(test, testLp);
    if (!saved.isEmpty())
    {
      TextView remove = button(I18n.t("Remove key"), false, v -> {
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
      return I18n.t("Limit reached — online features paused until ") + until;
    }
    return saved.isEmpty() ? I18n.t("No key saved — online features off") : I18n.t("Key saved");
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

  private void addDivider(LinearLayout card)
  {
    if (card.getChildCount() == 0)
      return;
    View line = new View(this);
    line.setBackgroundColor(mDark ? 0xFF1F252D : 0xFFE3E7EC);
    card.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
  }

  private LinearLayout setupRow(LinearLayout card, String title, String sub, int subColor, View action)
  {
    if (card != null)
      addDivider(card);
    LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setMinimumHeight(dp(60));
    row.setPadding(0, dp(8), 0, dp(8));
    LinearLayout texts = new LinearLayout(this);
    texts.setOrientation(LinearLayout.VERTICAL);
    texts.setPadding(0, 0, dp(10), 0);
    texts.addView(text(title, 16, true, mText));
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
      setupRow(mFeatures, I18n.t(f.title), I18n.t("Turned off · ") + I18n.t(f.permission) + I18n.t(" was removed"), mWarn,
               button(I18n.t("Turn on"), true, v -> turnOn(f)));
      return;
    }
    boolean on = Features.isOn(this, f);
    Switch sw = toggle();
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
    setupRow(mFeatures, I18n.t(f.title), on ? (f.permission.isEmpty() ? I18n.t("On") : I18n.t("On · ") + I18n.t(f.permission) + I18n.t(" allowed"))
                  : I18n.t(f.needs), mDim, sw)
        .setOnClickListener(v -> sw.toggle());
  }

  private GradientDrawable knob(int fill, int ring)
  {
    GradientDrawable d = new GradientDrawable();
    d.setShape(GradientDrawable.OVAL);
    d.setSize(dp(24), dp(24));
    d.setColor(fill);
    d.setStroke(dp(3), ring);
    return d;
  }

  private Switch toggle()
  {
    int[][] states = {{android.R.attr.state_checked}, {}};
    GradientDrawable track = new GradientDrawable();
    track.setCornerRadius(dp(12));
    track.setSize(dp(44), dp(24));
    StateListDrawable knob = new StateListDrawable();
    knob.addState(new int[] {android.R.attr.state_checked}, knob(0xFFFFFFFF, mAccent));
    knob.addState(new int[0], knob(mDim, mDark ? 0xFF2A313A : 0xFFD3D9E0));
    Switch sw = new Switch(this);
    sw.setTrackDrawable(track);
    sw.setTrackTintList(new ColorStateList(states, new int[] {mAccent, mDark ? 0xFF2A313A : 0xFFD3D9E0}));
    sw.setThumbDrawable(knob);
    sw.setSwitchMinWidth(dp(44));
    sw.setShowText(false);
    return sw;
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
    sheet(I18n.t(f.title), I18n.t(f.explain), I18n.translate(f.lines), I18n.t("Not now"), I18n.t("Continue"), () -> askFor(f));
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
    case STATUS: requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFICATIONS); break;
    default:
      if (!Features.canPost(this))
        requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, REQ_FIND);
      else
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
      sheet(I18n.t("Android blocked this for now"),
            I18n.t("Apps installed outside the Play Store need one extra step before notification access can be turned on."),
            new String[] {I18n.t("1Tap Open app info below"), I18n.t("2Tap ⋮ in the top corner → Allow restricted settings"),
                          I18n.t("3Come back and turn the feature on again")},
            I18n.t("Cancel"), I18n.t("Open app info"),
            ()
                -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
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
    box.setBackground(bg);
    TextView t = text(title, 24, true, mText);
    t.setTypeface(Fonts.condensedBold(this));
    box.addView(t);
    TextView b = text(body, 15, false, mDim);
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
        m.setBackground(rounded(mDark ? 0xFF1F252D : 0xFFDDE2E8, dp(13)));
      LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(dp(26), dp(26));
      mlp.rightMargin = dp(12);
      row.addView(m, mlp);
      row.addView(text(line.substring(1), 15, false, mText),
                  new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
      box.addView(row);
    }
    LinearLayout acts = new LinearLayout(this);
    acts.setPadding(0, dp(16), 0, 0);
    if (cancel != null)
    {
      TextView no = button(cancel, false, v -> dialog.dismiss());
      LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, dp(48), 1f);
      half.rightMargin = dp(10);
      acts.addView(no, half);
    }
    TextView go = button(action, true, v -> {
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

  // ---- Permissions ----

  @Override
  public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults)
  {
    super.onRequestPermissionsResult(requestCode, permissions, grantResults);
    boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
    if (!granted && !shouldShowRequestPermissionRationale(permissions.length > 0 ? permissions[0] : ""))
      startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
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
    Intent detail = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                        .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                                  new ComponentName(this, NotifListener.class).flattenToString());
    try
    {
      startActivity(detail);
    }
    catch (ActivityNotFoundException e)
    {
      startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
    }
  }

  // ---- Pairing: CompanionDeviceManager association, then bonding ----

  private BluetoothAdapter adapter()
  {
    BluetoothManager bm = getSystemService(BluetoothManager.class);
    return bm == null ? null : bm.getAdapter();
  }

  private void pair()
  {
    mPairingFailed = false;
    if (!LinkService.hasPermission(this))
    {
      requestPermissions(new String[] {Manifest.permission.BLUETOOTH_CONNECT}, REQ_NEARBY);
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
    ScanFilter scan = new ScanFilter.Builder().setServiceUuid(new ParcelUuid(Protocol.SERVICE)).build();
    AssociationRequest request = new AssociationRequest.Builder()
                                     .addDeviceFilter(new BluetoothLeDeviceFilter.Builder().setScanFilter(scan).build())
                                     .setSingleDevice(true)
                                     .build();
    CompanionDeviceManager.Callback callback = new CompanionDeviceManager.Callback() {
      @Override
      @SuppressWarnings("deprecation")
      public void onDeviceFound(IntentSender chooser)
      {
        launchChooser(chooser);
      }

      @Override
      public void onAssociationPending(IntentSender chooser)
      {
        launchChooser(chooser);
      }

      @Override
      public void onAssociationCreated(AssociationInfo info)
      {
        mNewAssociation = info;
      }

      @Override
      public void onFailure(CharSequence error)
      {
        pairingFailed(I18n.t("RYDNEX not found. Is it in pairing mode and nearby?") + (error == null ? "" : " (" + error + ")"));
      }
    };
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
      mCdm.associate(request, getMainExecutor(), callback);
    else
      associateLegacy(request, callback);
  }

  @SuppressWarnings("deprecation")
  private void associateLegacy(AssociationRequest request, CompanionDeviceManager.Callback callback)
  {
    mCdm.associate(request, callback, mHandler);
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
    acts.addView(button(I18n.t("Cancel"), false, v -> dialog.dismiss()), half);
    TextView go = button(I18n.t("Pair"), true, v -> {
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
        GradientDrawable c = rounded(mDark ? 0xFF1F252D : 0xFFDDE2E8, dp(14));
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
    AssociationInfo info = mNewAssociation;
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    {
      if (data != null)
      {
        AssociationInfo extra = data.getParcelableExtra(CompanionDeviceManager.EXTRA_ASSOCIATION, AssociationInfo.class);
        if (extra != null)
          info = extra;
      }
      if (info != null && info.getAssociatedDevice() != null && info.getAssociatedDevice().getBleDevice() != null)
        return info.getAssociatedDevice().getBleDevice().getDevice();
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && info != null && info.getDeviceMacAddress() != null)
    {
      BluetoothAdapter adapter = adapter();
      if (adapter != null)
        return adapter.getRemoteLeDevice(info.getDeviceMacAddress().toString().toUpperCase(Locale.ROOT),
                                         BluetoothDevice.ADDRESS_TYPE_RANDOM);
    }
    return null;
  }

  private void registerBondReceiverIfNeeded()
  {
    if (mReceiverRegistered)
      return;
    registerReceiver(mBondReceiver, new IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED),
                     Context.RECEIVER_EXPORTED);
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

  @SuppressWarnings("deprecation")
  private void onBonded(BluetoothDevice device)
  {
    stopBonding();
    String address = device.getAddress();
    Log.i(TAG, "Bonded with the head unit");
    mState.addUnit(address, mNewAssociation == null ? -1 : mNewAssociation.getId());
    mNewAssociation = null;
    try
    {
      mCdm.startObservingDevicePresence(address);
    }
    catch (RuntimeException e)
    {
      Log.w(TAG, "startObservingDevicePresence failed", e);
    }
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

  // ---- Views ----

  private LinearLayout card()
  {
    LinearLayout c = new LinearLayout(this);
    c.setOrientation(LinearLayout.VERTICAL);
    c.setPadding(dp(16), dp(14), dp(16), dp(14));
    c.setBackground(rounded(mCard, dp(18)));
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                 ViewGroup.LayoutParams.WRAP_CONTENT);
    lp.bottomMargin = dp(8);
    c.setLayoutParams(lp);
    return c;
  }

  private View languageToggle()
  {
    LinearLayout bar = new LinearLayout(this);
    bar.setOrientation(LinearLayout.HORIZONTAL);
    bar.setGravity(Gravity.CENTER_VERTICAL);
    bar.setPadding(dp(6), dp(3), dp(3), dp(3));
    GradientDrawable bg = new GradientDrawable();
    bg.setCornerRadius(dp(16));
    bg.setColor(mDark ? 0xFF1E252E : 0xFFF1F2F4);
    bar.setBackground(bg);
    bar.setContentDescription(I18n.t("Language"));
    bar.setOnClickListener(v -> {
      I18n.setIndonesian(this, !I18n.isIndonesian());
      recreate();
    });
    ImageView icon = new ImageView(this);
    icon.setImageResource(R.drawable.ic_translate);
    icon.setColorFilter(mText);
    bar.addView(icon, new LinearLayout.LayoutParams(dp(16), dp(16)));
    boolean id = I18n.isIndonesian();
    bar.addView(languageChip("EN", !id));
    bar.addView(languageChip("ID", id));
    return bar;
  }

  private TextView languageChip(String label, boolean active)
  {
    TextView t = text(label, 12, true, active ? 0xFF14181F : mDim);
    t.setGravity(Gravity.CENTER);
    t.setPadding(dp(9), dp(4), dp(9), dp(4));
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                                                                 ViewGroup.LayoutParams.WRAP_CONTENT);
    lp.leftMargin = dp(3);
    t.setLayoutParams(lp);
    if (active)
    {
      GradientDrawable fill = new GradientDrawable();
      fill.setCornerRadius(dp(12));
      fill.setColor(0xFFFFFFFF);
      t.setBackground(fill);
      t.setElevation(dp(2));
    }
    return t;
  }

  private TextView button(String label, boolean primary, View.OnClickListener onClick)
  {
    TextView b = text(label, 14, true, primary ? 0xFFFFFFFF : mText);
    b.setGravity(Gravity.CENTER);
    b.setPadding(dp(16), dp(9), dp(16), dp(9));
    b.setBackground(rounded(primary ? mAccent : (mDark ? 0xFF1F252D : 0xFFDDE2E8), dp(20)));
    b.setOnClickListener(onClick);
    return b;
  }

  private static GradientDrawable rounded(int color, int radius)
  {
    GradientDrawable d = new GradientDrawable();
    d.setColor(color);
    d.setCornerRadius(radius);
    return d;
  }

  private TextView text(String s, int sp, boolean bold, int color)
  {
    TextView t = new TextView(this);
    t.setText(s);
    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
    t.setTextColor(color);
    if (bold)
      t.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
    return t;
  }
}