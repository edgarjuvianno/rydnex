package id.moto.nav.engine.map;

import android.os.Handler;
import android.os.Looper;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import id.moto.nav.engine.routing.PolylineCodec;
import id.moto.nav.engine.routing.RouteOption;
import id.moto.nav.engine.routing.ValhallaOfflineRouter;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/// Shared lightweight navigation session state in {@code :nav-engine} so map overlays
/// ({@code MotoTrafficOverlay}, {@code MotoIncidents}) and UI ({@code MotoBar}, {@code MotoPanels})
/// read one source of truth.
public final class NavSessionState
{
  public interface NavigationStateListener
  {
    void onNavigationStateChanged(boolean navigating);
  }

  private static final NavSessionState INSTANCE = new NavSessionState();

  private final Handler mMain = new Handler(Looper.getMainLooper());
  private final CopyOnWriteArrayList<NavigationStateListener> mListeners = new CopyOnWriteArrayList<>();
  private volatile boolean mNavigating;
  @Nullable private volatile double[] mActiveRouteLine;

  private NavSessionState() {}

  @NonNull
  public static NavSessionState get()
  {
    return INSTANCE;
  }

  public boolean isNavigating()
  {
    return mNavigating;
  }

  private void notifyListeners()
  {
    final boolean nav = mNavigating;
    for (NavigationStateListener l : mListeners)
      mMain.post(() -> l.onNavigationStateChanged(nav));
  }

  public void setNavigating(boolean navigating)
  {
    if (mNavigating == navigating)
      return;
    mNavigating = navigating;
    if (!navigating)
      mActiveRouteLine = null;
    notifyListeners();
  }

  /// Active route polyline as flat {@code [lat0, lon0, lat1, lon1, ...]}, or {@code null}.
  @Nullable
  public double[] getActiveRouteLine()
  {
    return mActiveRouteLine;
  }

  public void setActiveRouteLine(@Nullable double[] line)
  {
    double[] next = (line != null && line.length >= 4) ? line : null;
    if (Arrays.equals(mActiveRouteLine, next))
      return;
    mActiveRouteLine = next;
    notifyListeners();
  }

  public void setActiveRoute(@Nullable RouteOption route)
  {
    if (route == null || route.geometryEncoded.isEmpty())
    {
      setActiveRouteLine(null);
      return;
    }
    List<ValhallaOfflineRouter.LatLon> pts = PolylineCodec.decode(route.geometryEncoded, 6);
    if (pts.size() < 2)
    {
      setActiveRouteLine(null);
      return;
    }
    double[] flat = new double[pts.size() * 2];
    for (int i = 0; i < pts.size(); i++)
    {
      flat[i * 2] = pts.get(i).lat;
      flat[i * 2 + 1] = pts.get(i).lon;
    }
    setActiveRouteLine(flat);
  }

  public void addNavigationStateListener(@NonNull NavigationStateListener listener)
  {
    mListeners.addIfAbsent(listener);
  }

  public void removeNavigationStateListener(@NonNull NavigationStateListener listener)
  {
    mListeners.remove(listener);
  }
}
