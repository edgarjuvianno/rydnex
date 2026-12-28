package id.moto.link;

import android.app.Activity;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

/// A full-screen page in the RYDNEX LINK v2.0.0 Cockpit look: LinkTheme tokens, 1dp-stroked cards, circular vector back button, and condensed title.
abstract class LinkScreen extends Activity
{
  LinkTheme mTheme;
  boolean mDark;
  int mBg, mCard, mHigh, mText, mDim, mAccent, mOk, mWarn, mStroke;
  LinearLayout mBody;
  private TextView mTitle;
  private TextView mSubtitle;
  private String mThemeMode;

  final int dp(int v)
  {
    return LinkTheme.dp(this, v);
  }

  @Override
  protected void onCreate(Bundle savedInstanceState)
  {
    super.onCreate(savedInstanceState);
    I18n.init(this);
    mThemeMode = LinkTheme.getMode(this);
    mTheme = LinkTheme.of(this);
    mDark = mTheme.dark;
    mBg = mTheme.bg;
    mCard = mTheme.card;
    mHigh = mTheme.subtle;
    mStroke = mTheme.stroke;
    mText = mTheme.text;
    mDim = mTheme.dim;
    mAccent = mTheme.accent;
    mOk = mTheme.ok;
    mWarn = mTheme.warn;
    mTheme.applyWindow(this);

    ScrollView scroll = new ScrollView(this);
    scroll.setFillViewport(true);
    scroll.setBackgroundColor(mBg);
    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setPadding(dp(16), dp(8), dp(16), dp(24));
    scroll.addView(root);
    ViewCompat.setOnApplyWindowInsetsListener(scroll, (v, insets) -> {
      Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
      v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
      return WindowInsetsCompat.CONSUMED;
    });
    LinearLayout top = new LinearLayout(this);
    top.setGravity(Gravity.CENTER_VERTICAL);
    top.setPadding(dp(2), dp(8), 0, dp(12));
    ImageView back = mTheme.backButton(this, () -> LinkTheme.navigateBack(this));
    top.addView(back, new LinearLayout.LayoutParams(dp(42), dp(42)));
    LinearLayout titles = new LinearLayout(this);
    titles.setOrientation(LinearLayout.VERTICAL);
    titles.setPadding(dp(12), 0, 0, 0);
    mTitle = text("", 26, true, mText);
    mTitle.setTypeface(Fonts.condensedBold(this));
    mTitle.setSingleLine(true);
    mTitle.setEllipsize(TextUtils.TruncateAt.END);
    titles.addView(mTitle);
    mSubtitle = text("", 14, false, mDim);
    mSubtitle.setSingleLine(true);
    mSubtitle.setEllipsize(TextUtils.TruncateAt.END);
    mSubtitle.setVisibility(View.GONE);
    titles.addView(mSubtitle);
    top.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    root.addView(top);
    mBody = new LinearLayout(this);
    mBody.setOrientation(LinearLayout.VERTICAL);
    root.addView(mBody, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                      ViewGroup.LayoutParams.WRAP_CONTENT));
    setContentView(scroll);
  }

  @Override
  protected void onResume()
  {
    super.onResume();
    if (mTheme != null && (!LinkTheme.getMode(this).equals(mThemeMode) || LinkTheme.isDark(this) != mDark))
      recreate();
  }

  @Override
  @SuppressWarnings("deprecation")
  public void onBackPressed()
  {
    LinkTheme.navigateBack(this);
  }

  final void setScreenTitle(String title)
  {
    mTitle.setText(title);
  }

  final void setScreenSubtitle(String subtitle)
  {
    if (subtitle == null || subtitle.isEmpty())
    {
      mSubtitle.setVisibility(View.GONE);
      return;
    }
    mSubtitle.setText(subtitle);
    mSubtitle.setVisibility(View.VISIBLE);
  }

  final GradientDrawable rounded(int color, int radius)
  {
    return LinkTheme.rounded(color, 0, 0, radius);
  }

  final TextView text(String s, float sp, boolean bold, int color)
  {
    TextView t = new TextView(this);
    t.setText(s);
    LinkTheme.setTextSize(t, sp);
    t.setTextColor(color);
    if (bold)
      t.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
    return t;
  }

  final TextView pill(String label, boolean primary)
  {
    return mTheme.button(this, label, primary, null);
  }

  final TextView label(String s, int color)
  {
    TextView t = text(s, 12.5f, true, color);
    t.setAllCaps(true);
    t.setLetterSpacing(0.08f);
    return t;
  }

  final LinearLayout card()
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
}
