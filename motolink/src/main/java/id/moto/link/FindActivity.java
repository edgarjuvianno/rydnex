package id.moto.link;

import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import java.util.Locale;

/// Full screen, over the lock screen, while RYDNEX rings this phone.
public final class FindActivity extends Activity implements FindPhone.Listener
{
  private final Handler mHandler = new Handler(Looper.getMainLooper());
  private TextView mCountdown;
  private LinkTheme mTheme;
  private String mThemeMode;
  private final Runnable mTick = new Runnable() {
    @Override
    public void run()
    {
      long left = Math.max(0, FindPhone.stopsAt() - SystemClock.elapsedRealtime()) / 1000;
      mCountdown.setText(String.format(Locale.ROOT, I18n.t("Ringing at full volume · stops in %d:%02d"), left / 60,
                                       left % 60));
      mHandler.postDelayed(this, 500L);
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
    I18n.init(this);
    if (Build.VERSION.SDK_INT >= 27)
    {
      setShowWhenLocked(true);
      setTurnScreenOn(true);
    }
    else
    {
      getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                           | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
    }
    mThemeMode = LinkTheme.getMode(this);
    mTheme = LinkTheme.of(this);
    int accent = mTheme.accent;
    Window w = getWindow();
    if (w != null)
    {
      w.setStatusBarColor(accent);
      w.setNavigationBarColor(accent);
      WindowInsetsControllerCompat ic = WindowCompat.getInsetsController(w, w.getDecorView());
      ic.setAppearanceLightStatusBars(false);
      ic.setAppearanceLightNavigationBars(false);
    }

    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setGravity(Gravity.CENTER);
    root.setBackgroundColor(accent);
    root.setPadding(dp(28), dp(28), dp(28), dp(28));

    // Bell in two rings, the outer one pulsing outwards as in the design.
    FrameLayout rings = new FrameLayout(this);
    View pulse = new View(this);
    pulse.setBackground(oval(0, dp(2), 0x2EFFFFFF));
    rings.addView(pulse, new FrameLayout.LayoutParams(dp(176), dp(176), Gravity.CENTER));
    View ring = new View(this);
    ring.setBackground(oval(0, dp(3), 0x59FFFFFF));
    rings.addView(ring, new FrameLayout.LayoutParams(dp(140), dp(140), Gravity.CENTER));
    ImageView bell = new ImageView(this);
    bell.setImageResource(R.drawable.ic_bell);
    bell.setPadding(dp(22), dp(22), dp(22), dp(22));
    bell.setBackground(oval(0x2EFFFFFF, 0, 0));
    rings.addView(bell, new FrameLayout.LayoutParams(dp(84), dp(84), Gravity.CENTER));
    root.addView(rings, new LinearLayout.LayoutParams(dp(176), dp(176)));
    if (ValueAnimator.areAnimatorsEnabled())
    {
      ObjectAnimator a = ObjectAnimator.ofPropertyValuesHolder(pulse, PropertyValuesHolder.ofFloat(View.SCALE_X, 0.8f, 1f),
                                                               PropertyValuesHolder.ofFloat(View.SCALE_Y, 0.8f, 1f),
                                                               PropertyValuesHolder.ofFloat(View.ALPHA, 1f, 0f));
      a.setDuration(1600L);
      a.setRepeatCount(ValueAnimator.INFINITE);
      a.start();
    }

    TextView title = new TextView(this);
    title.setText(I18n.t("RYDNEX is looking for this phone"));
    title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30);
    title.setTypeface(Fonts.condensedBold(this));
    title.setTextColor(0xFFFFFFFF);
    title.setGravity(Gravity.CENTER);
    title.setPadding(0, dp(24), 0, dp(8));
    root.addView(title);

    mCountdown = new TextView(this);
    mCountdown.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
    mCountdown.setTextColor(0xD9FFFFFF);
    mCountdown.setGravity(Gravity.CENTER);
    root.addView(mCountdown);

    TextView found = new TextView(this);
    found.setText(I18n.t("Found it"));
    found.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
    found.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
    found.setTextColor(accent);
    found.setGravity(Gravity.CENTER);
    found.setPadding(0, dp(16), 0, dp(16));
    GradientDrawable pill = new GradientDrawable();
    pill.setColor(0xFFFFFFFF);
    pill.setCornerRadius(dp(30));
    found.setBackground(pill);
    found.setOnClickListener(v -> FindPhone.stop(true));
    LinearLayout.LayoutParams foundLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                                      ViewGroup.LayoutParams.WRAP_CONTENT);
    foundLp.topMargin = dp(40);
    root.addView(found, foundLp);

    setContentView(root);
  }

  private static GradientDrawable oval(int fill, int stroke, int strokeColor)
  {
    GradientDrawable d = new GradientDrawable();
    d.setShape(GradientDrawable.OVAL);
    d.setColor(fill);
    if (stroke > 0)
      d.setStroke(stroke, strokeColor);
    return d;
  }

  @Override
  protected void onResume()
  {
    super.onResume();
    if (mTheme != null && (!LinkTheme.getMode(this).equals(mThemeMode) || LinkTheme.isDark(this) != mTheme.dark))
    {
      recreate();
      return;
    }
    if (!FindPhone.isRinging())
    {
      finish();
      return;
    }
    FindPhone.setListener(this);
    mHandler.post(mTick);
  }

  @Override
  protected void onPause()
  {
    super.onPause();
    FindPhone.setListener(null);
    mHandler.removeCallbacks(mTick);
  }

  @Override
  public void onFindStopped()
  {
    finish();
  }
}
