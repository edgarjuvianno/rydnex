package id.moto.link;

import android.annotation.SuppressLint;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.ViewGroup;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;

/// {@link PlaceLink.Web} for the app: short links are followed with plain HTTP (no cookies, one hop at a time);
/// links without coordinates are loaded in a hidden WebView until Google Maps writes the pin into the address.
/// Call {@link PlaceLink#parse} on a background thread; the WebView itself lives on the main thread inside
/// {@code host}. Debug builds log each URL so new link formats can become test fixtures.
final class PlaceResolver implements PlaceLink.Web
{
  private static final String TAG = "MotoLink";
  private static final int TIMEOUT_MS = 10_000;
  private static final long RENDER_TIMEOUT_MS = 15_000L;
  private static final long POLL_MS = 300L;
  private static final Pattern PIN = Pattern.compile("!3d-?\\d+(?:\\.\\d+)?!4d-?\\d+(?:\\.\\d+)?");

  private final ViewGroup mHost;
  private final Handler mMain = new Handler(Looper.getMainLooper());

  PlaceResolver(ViewGroup host)
  {
    mHost = host;
  }

  @Override
  public String redirect(String url) throws IOException
  {
    if (!url.startsWith("https://") && !url.startsWith("http://"))
      throw new IOException("not a web link");
    HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
    c.setInstanceFollowRedirects(false);
    c.setUseCaches(false);
    c.setConnectTimeout(TIMEOUT_MS);
    c.setReadTimeout(TIMEOUT_MS);
    c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) RYDNEX-LINK");
    try
    {
      int code = c.getResponseCode();
      return code >= 300 && code < 400 ? c.getHeaderField("Location") : null;
    }
    finally
    {
      c.disconnect();
    }
  }

  @Override
  public String render(String url)
  {
    CountDownLatch done = new CountDownLatch(1);
    AtomicReference<String> found = new AtomicReference<>();
    AtomicReference<WebView> view = new AtomicReference<>();
    mMain.post(() -> {
      WebView w = create(url, found, done);
      view.set(w);
      // A detached WebView may not run the page's scripts, so it sits in the layout, 1 px and invisible.
      mHost.addView(w, new ViewGroup.LayoutParams(1, 1));
    });
    try
    {
      done.await(RENDER_TIMEOUT_MS, TimeUnit.MILLISECONDS);
    }
    catch (InterruptedException e)
    {
      Thread.currentThread().interrupt();
    }
    done.countDown(); // Stops the poll after a timeout.
    mMain.post(() -> {
      WebView w = view.get();
      if (w == null)
        return;
      mHost.removeView(w);
      w.stopLoading();
      w.destroy();
    });
    return found.get();
  }

  @SuppressLint("SetJavaScriptEnabled")
  private WebView create(String url, AtomicReference<String> found, CountDownLatch done)
  {
    WebView w = new WebView(mHost.getContext());
    w.setAlpha(0f);
    w.getSettings().setJavaScriptEnabled(true);
    w.getSettings().setDomStorageEnabled(true);
    w.setWebViewClient(new WebViewClient() {
      @Override
      public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest request)
      {
        // Never hand off to the Maps app (intent:// links) or anything else outside the web.
        String scheme = request.getUrl().getScheme();
        return !"https".equals(scheme) && !"http".equals(scheme);
      }
    });
    // Google Maps rewrites the address with history.replaceState, which no callback reports reliably; poll it.
    Runnable poll = new Runnable() {
      @Override
      public void run()
      {
        if (done.getCount() == 0)
          return;
        String current = w.getUrl();
        if (current != null && PIN.matcher(current).find())
        {
          found.set(current);
          done.countDown();
          return;
        }
        mMain.postDelayed(this, POLL_MS);
      }
    };
    w.loadUrl(url);
    mMain.postDelayed(poll, POLL_MS);
    return w;
  }

  @Override
  public void trace(String url)
  {
    if (BuildConfig.DEBUG)
      Log.d(TAG, "Shared link: " + url);
  }
}
