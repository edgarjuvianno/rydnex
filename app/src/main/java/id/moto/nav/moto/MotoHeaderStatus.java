package id.moto.nav.moto;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Typeface;
import android.os.BatteryManager;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import id.moto.nav.R;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/// The right end of every screen header: RYDNEX battery, phone battery and signal, then the time with the date.
/// Polls while attached, since screens are short-lived and a few reads every 15 s cost nothing.
final class MotoHeaderStatus extends LinearLayout
{
  private static final long kTickMs = 15_000L;

  private final MotoColors mColors;
  private final ImageView mBatteryIcon;
  private final TextView mBatteryText;
  private final ImageView mPhoneIcon;
  private final TextView mPhoneText;
  private final MotoSignalDrawable mSignal = new MotoSignalDrawable();
  private final ImageView mSignalIcon;
  private final TextView mSignalText;
  private final ImageView mOilIcon;
  private final TextView mClock;
  private final TextView mDate;
  private final Runnable mTick = this::tick;

  MotoHeaderStatus(@NonNull Context context, @NonNull MotoColors colors)
  {
    super(context);
    mColors = colors;
    setOrientation(HORIZONTAL);
    setGravity(Gravity.CENTER_VERTICAL);
    mBatteryIcon = icon(R.drawable.ic_moto_battery);
    mBatteryText = text(16, true);
    mPhoneIcon = icon(R.drawable.ic_moto_phone);
    mPhoneText = text(16, true);
    addView(mBatteryIcon, iconParams(0));
    addView(mBatteryText);
    addView(mPhoneIcon, iconParams(dp(12)));
    addView(mPhoneText);
    mSignalIcon = new ImageView(context);
    mSignalIcon.setImageDrawable(mSignal);
    LayoutParams signalLp = new LayoutParams(dp(19), dp(16));
    signalLp.leftMargin = dp(12);
    signalLp.rightMargin = dp(3);
    addView(mSignalIcon, signalLp);
    mSignalText = text(16, true);
    addView(mSignalText);
    // Oil reminder marker next to the battery/signal row: amber when the
    // change is due soon, red when overdue, hidden otherwise.
    mOilIcon = icon(R.drawable.ic_moto_engine);
    mOilIcon.setContentDescription(MotoI18n.t("Maintenance"));
    mOilIcon.setOnClickListener(v -> {
      if (getContext() instanceof MotoMaintenanceActivity)
        return;
      getContext().startActivity(new Intent(getContext(), MotoMaintenanceActivity.class));
    });
    addView(mOilIcon, iconParams(dp(12)));
    mClock = text(22, true);
    mClock.setTextColor(colors.text);
    LayoutParams clp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
    clp.leftMargin = dp(16);
    addView(mClock, clp);
    mDate = text(15, false);
    LayoutParams dlp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
    dlp.leftMargin = dp(6);
    addView(mDate, dlp);
  }

  @Override
  protected void onAttachedToWindow()
  {
    super.onAttachedToWindow();
    tick();
  }

  @Override
  protected void onDetachedFromWindow()
  {
    removeCallbacks(mTick);
    super.onDetachedFromWindow();
  }

  private void tick()
  {
    Date now = new Date();
    mClock.setText(new SimpleDateFormat("HH:mm", Locale.ENGLISH).format(now));
    mDate.setText(new SimpleDateFormat("EEE d MMM", MotoI18n.locale()).format(now));

    Intent b = getContext().registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
    int level = b == null ? -1 : b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
    int scale = b == null ? -1 : b.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
    int pct = level >= 0 && scale > 0 ? Math.round(100f * level / scale) : -1;
    boolean plugged = b != null && b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
    boolean low = pct >= 0 && pct <= 20 && !plugged;
    mBatteryIcon.setImageResource(plugged ? R.drawable.ic_moto_bolt : R.drawable.ic_moto_battery);
    mBatteryIcon.setColorFilter(plugged ? mColors.ok : low ? mColors.bad : mColors.textDim);
    mBatteryText.setTextColor(low ? mColors.bad : mColors.textDim);
    mBatteryText.setText(pct >= 0 ? pct + "%" : "--");

    // Same colours as the home status line.
    MotoLinkServer link = MotoLinkServer.get(getContext());
    boolean connected = link.isLinked();
    int phone = link.getPhoneBattery();
    boolean phoneLow = connected && phone >= 0 && phone <= 20 && !link.isPhoneCharging();
    int dim = (mColors.textDim & 0x00FFFFFF) | 0x55000000;
    mPhoneIcon.setColorFilter(!connected         ? dim
                              : link.isFinding() ? mColors.accent
                              : phoneLow         ? mColors.bad
                                                 : mColors.ok);
    mPhoneText.setTextColor(phoneLow ? mColors.bad : mColors.textDim);
    mPhoneText.setText(connected && phone >= 0 ? phone + "%" : "");
    mPhoneText.setVisibility(connected && phone >= 0 ? VISIBLE : GONE);
    // No phone, no phone icon or signal.
    mPhoneIcon.setVisibility(connected ? VISIBLE : GONE);
    int signal = connected ? link.getPhoneSignal() : -1;
    mSignal.set(signal, MotoSignalDrawable.colorFor(mColors, signal));
    mSignalIcon.setVisibility(signal >= 0 ? VISIBLE : GONE);
    mSignalText.setText(link.getPhoneNet());
    mSignalText.setVisibility(signal >= 0 && !link.getPhoneNet().isEmpty() ? VISIBLE : GONE);

    MotoMaintenanceLog.OilInfo oil = MotoMaintenanceLog.cachedOilInfo(getContext());
    boolean oilDue = oil.kind == MotoMaintenanceLog.OilKind.DUE_SOON;
    boolean oilOverdue = oil.kind == MotoMaintenanceLog.OilKind.OVERDUE;
    mOilIcon.setVisibility(oilDue || oilOverdue ? VISIBLE : GONE);
    mOilIcon.setColorFilter(oilOverdue ? mColors.bad : mColors.warn);

    removeCallbacks(mTick);
    postDelayed(mTick, kTickMs);
  }

  @NonNull
  private ImageView icon(int res)
  {
    ImageView v = new ImageView(getContext());
    v.setImageResource(res);
    return v;
  }

  @NonNull
  private LayoutParams iconParams(int left)
  {
    LayoutParams lp = new LayoutParams(dp(19), dp(19));
    lp.leftMargin = left;
    lp.rightMargin = dp(3);
    return lp;
  }

  @NonNull
  private TextView text(int sp, boolean bold)
  {
    TextView t = new TextView(getContext());
    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, MotoUiScale.sp(getContext(), sp));
    t.setTypeface(Typeface.create("sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
    t.setTextColor(mColors.textDim);
    t.setSingleLine(true);
    t.setIncludeFontPadding(false);
    return t;
  }

  private int dp(float v)
  {
    return MotoUiScale.dp(getContext(), v);
  }
}
