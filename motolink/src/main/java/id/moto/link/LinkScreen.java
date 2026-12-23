package id.moto.link;

import android.app.Activity;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/// A full-screen page in the LINK look: dark or light cards, a back pill and a condensed title.
abstract class LinkScreen extends Activity
{
  boolean mDark;
  int mBg, mCard, mHigh, mText, mDim, mAccent, mOk, mWarn;
  LinearLayout mBody;
  private TextView mTitle;

  final int dp(int v)
  {
    return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
  }

  @Override
  protected void onCreate(Bundle savedInstanceState)
  {
    super.onCreate(savedInstanceState);
    I18n.init(this);
    mDark = getResources().getConfiguration().isNightModeActive();
    mBg = mDark ? 0xFF12161B : 0xFFEFF2F5;
    mCard = mDark ? 0xFF151A21 : 0xFFFFFFFF;
    mHigh = mDark ? 0xFF1F252D : 0xFFDDE2E8;
    mText = mDark ? 0xFFF2F4F7 : 0xFF0B0D10;
    mDim = mDark ? 0xFFB4BCC8 : 0xFF4A515B;
    mAccent = mDark ? 0xFFF01826 : 0xFFD8101C;
    mOk = mDark ? 0xFF3DDC84 : 0xFF00702A;
    mWarn = mDark ? 0xFFFFB300 : 0xFF9A5B00;

    ScrollView scroll = new ScrollView(this);
    scroll.setFillViewport(true);
    scroll.setBackgroundColor(mBg);
    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setPadding(dp(16), dp(8), dp(16), dp(24));
    scroll.addView(root);
    scroll.setOnApplyWindowInsetsListener((v, insets) -> {
      Insets bars = insets.getInsets(WindowInsets.Type.systemBars());
      v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
      return WindowInsets.CONSUMED;
    });
    LinearLayout top = new LinearLayout(this);
    top.setGravity(Gravity.CENTER_VERTICAL);
    top.setPadding(dp(2), dp(8), 0, dp(10));
    TextView back = pill("‹", false);
    back.setOnClickListener(v -> finish());
    top.addView(back);
    mTitle = text("", 26, true, mText);
    mTitle.setTypeface(Fonts.condensedBold(this));
    mTitle.setPadding(dp(12), 0, 0, 0);
    top.addView(mTitle);
    root.addView(top);
    mBody = new LinearLayout(this);
    mBody.setOrientation(LinearLayout.VERTICAL);
    root.addView(mBody, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                      ViewGroup.LayoutParams.WRAP_CONTENT));
    setContentView(scroll);
  }

  final void setScreenTitle(String title)
  {
    mTitle.setText(title);
  }

  final GradientDrawable rounded(int color, int radius)
  {
    GradientDrawable d = new GradientDrawable();
    d.setColor(color);
    d.setCornerRadius(radius);
    return d;
  }

  final TextView text(String s, int sp, boolean bold, int color)
  {
    TextView t = new TextView(this);
    t.setText(s);
    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
    t.setTextColor(color);
    if (bold)
      t.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
    return t;
  }

  final TextView pill(String label, boolean primary)
  {
    TextView t = text(label, 15, true, primary ? 0xFFFFFFFF : mText);
    t.setGravity(Gravity.CENTER);
    t.setPadding(dp(16), dp(8), dp(16), dp(8));
    t.setBackground(rounded(primary ? mAccent : mHigh, dp(24)));
    return t;
  }

  final TextView label(String s, int color)
  {
    TextView t = text(s, 12, true, color);
    t.setAllCaps(true);
    t.setLetterSpacing(0.08f);
    return t;
  }

  final LinearLayout card()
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
}
