package id.moto.nav.moto;

import android.content.Context;
import android.content.SharedPreferences;
import android.location.Location;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public final class MotoTrips
{
  public interface Listener
  {
    void onTripFinished(@NonNull Trip trip);
  }

  public static final class Trip
  {
    public final long start;
    public final long end;
    public final double meters;
    public final long movingMs;
    public final float maxKmh;
    // A coarse line of the ride for its thumbnail, lat/lon pairs; empty for trips recorded before it was kept.
    @NonNull
    public final double[] path;
    // Seconds from the start for each path point; empty for trips recorded before v2.0.0.
    @NonNull
    public final int[] pathSec;

    Trip(long start, long end, double meters, long movingMs, float maxKmh, @NonNull double[] path,
         @NonNull int[] pathSec)
    {
      this.pathSec = pathSec;
      this.start = start;
      this.end = end;
      this.meters = meters;
      this.movingMs = movingMs;
      this.maxKmh = maxKmh;
      this.path = path;
    }

    public float avgKmh()
    {
      return movingMs <= 0 ? 0f : (float) (meters / (movingMs / 1000.0) * 3.6);
    }

    @NonNull
    JSONObject toJson() throws JSONException
    {
      JSONArray p = new JSONArray();
      for (double v : path)
        p.put(Math.round(v * 1e5));
      JSONArray pt = new JSONArray();
      for (int v : pathSec)
        pt.put(v);
      return new JSONObject()
          .put("s", start)
          .put("e", end)
          .put("m", meters)
          .put("mv", movingMs)
          .put("x", maxKmh)
          .put("p", p)
          .put("pt", pt);
    }

    @NonNull
    static Trip fromJson(@NonNull JSONObject o)
    {
      JSONArray p = o.optJSONArray("p");
      double[] path = new double[p == null ? 0 : p.length()];
      for (int i = 0; i < path.length; i++)
        path[i] = p.optLong(i) / 1e5;
      JSONArray pt = o.optJSONArray("pt");
      int[] pathSec = new int[pt == null || pt.length() * 2 != path.length ? 0 : pt.length()];
      for (int i = 0; i < pathSec.length; i++)
        pathSec[i] = pt.optInt(i);
      return new Trip(o.optLong("s"), o.optLong("e"), o.optDouble("m"), o.optLong("mv"), (float) o.optDouble("x"), path,
                      pathSec);
    }
  }

  private static final String TAG = "MotoTrips";
  private static final String PREFS = "moto_trips";
  private static final String KEY_TRIPS = "trips";
  private static final String KEY_ACTIVE = "active";
  private static final int MAX_TRIPS = 500;
  private static final double MIN_TRIP_METERS = 300;
  private static final long SAVE_EVERY_MS = 30_000L;

  // External storage directory for persistent data that survives uninstall
  private static final String EXTERNAL_TRIPS_DIR = "organicmaps_trips";
  private static final String EXTERNAL_BOOKMARKS_DIR = "organicmaps_bookmarks";

  private static MotoTrips sInstance;

  private final Context mContext;
  private final SharedPreferences mPrefs;
  // Use external files dir for persistent storage (survives reinstall, needs manual cleanup on uninstall)
  private final File mSamplesDir;
  private final MotoTripTracker mTracker = new MotoTripTracker();
  private long mLastSave;
  // The thumbnail line of the ride in progress: points at least mPathStep apart, thinned to stay small.
  private final List<double[]> mPath = new ArrayList<>();
  private double mPathStep = kPathStepM;
  @Nullable
  private double[] mLastFix;
  private static final double kPathStepM = 100;
  private static final int kPathMaxPoints = 64;
  private static final float kPathMaxAccuracyM = 30;
  // Per-second chart data of the ride in progress.
  @Nullable
  private MotoTripSamples.Recorder mSamples;
  // Full track of the ride in progress, for the phone.
  @Nullable
  private MotoTripTrack.Recorder mTrack;
  @Nullable
  private Listener mListener;

  private MotoTrips(@NonNull Context context)
  {
    mContext = context.getApplicationContext();
    mPrefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    // Use external files dir for persistent storage that can survive uninstall
    // On Android 10+, getExternalFilesDir returns a directory on shared/external storage
    // that is removed when the user uninstalls the app, but can be manually backed up
    File extDir = context.getApplicationContext().getExternalFilesDir(null);
    mSamplesDir = extDir != null ? new File(extDir, EXTERNAL_TRIPS_DIR)
                                 : new File(context.getApplicationContext().getFilesDir(), "trips");
    restoreActive();
  }

  @NonNull
  public static synchronized MotoTrips get(@NonNull Context context)
  {
    if (sInstance == null)
      sInstance = new MotoTrips(context);
    return sInstance;
  }

  public boolean isRecording()
  {
    return mTracker.active;
  }

  public void setListener(@Nullable Listener listener)
  {
    mListener = listener;
  }

  public void finishNow()
  {
    if (isRecording())
      finish();
  }

  public double currentMeters()
  {
    return mTracker.active ? mTracker.meters : 0;
  }

  public long currentStart()
  {
    return mTracker.active ? mTracker.start : 0;
  }

  public void onLocation(@NonNull Location loc)
  {
    if (!loc.hasAccuracy())
      return;
    long now = System.currentTimeMillis();
    float speedAccuracy = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && loc.hasSpeedAccuracy()
                            ? loc.getSpeedAccuracyMetersPerSecond()
                            : Float.NaN;
    mTracker.onFix(new MotoTripTracker.Fix(now, loc.getLatitude(), loc.getLongitude(), loc.getAccuracy(),
                                           loc.hasSpeed() ? loc.getSpeed() : 0f, speedAccuracy));
    if (!mTracker.active)
      return;
    if (mSamples == null || mSamples.start() != mTracker.start)
      mSamples = new MotoTripSamples.Recorder(mTracker.start);
    if (mPathStart != mTracker.start)
    {
      clearPath();
      mPathStart = mTracker.start;
    }
    if (loc.getAccuracy() <= kPathMaxAccuracyM)
    {
      addPathPoint(loc.getLatitude(), loc.getLongitude(), (now - mTracker.start) / 1000.0);
      recordTrackPoint(loc, now);
    }
    mSamples.onFix(now, loc.hasSpeed() ? loc.getSpeed() : Float.NaN,
                   loc.hasAltitude() ? (float) loc.getAltitude() : Float.NaN);
    if (now - mLastSave > SAVE_EVERY_MS)
      saveActive();
  }

  private void recordTrackPoint(@NonNull Location loc, long now)
  {
    if (mTrack == null || mTrack.start() != mTracker.start)
      mTrack = new MotoTripTrack.Recorder(mTracker.start);
    float meters = 0;
    if (mTrack.size() > 0)
    {
      float[] d = new float[1];
      Location.distanceBetween(mTrack.lastLat(), mTrack.lastLon(), loc.getLatitude(), loc.getLongitude(), d);
      meters = d[0];
    }
    mTrack.onFix(now, loc.getLatitude(), loc.getLongitude(), loc.hasAltitude() ? (float) loc.getAltitude() : Float.NaN,
                 meters);
  }

  // The full track of a finished trip, or null for trips recorded before 2.7.
  @Nullable
  public MotoTripTrack readTrack(long start)
  {
    File file = trackFile(start);
    if (!file.exists())
      return null;
    try (FileInputStream in = new FileInputStream(file))
    {
      byte[] data = new byte[(int) file.length()];
      int read = 0;
      while (read < data.length)
      {
        int n = in.read(data, read, data.length - read);
        if (n < 0)
          break;
        read += n;
      }
      return MotoTripTrack.decode(data);
    }
    catch (IOException e)
    {
      Log.w(TAG, "Unable to read trip track", e);
      return null;
    }
  }

  @NonNull
  private File trackFile(long start)
  {
    return new File(mSamplesDir, start + ".trk");
  }

  private void writeTrack()
  {
    MotoTripTrack.Recorder track = mTrack;
    if (track == null || track.size() == 0)
      return;
    if (!mSamplesDir.isDirectory() && !mSamplesDir.mkdirs())
      return;
    try (FileOutputStream out = new FileOutputStream(trackFile(track.start())))
    {
      out.write(MotoTripTrack.encode(track.track()));
    }
    catch (IOException e)
    {
      Log.w(TAG, "Unable to save trip track", e);
    }
  }

  // Turning rate about the vertical in rad/s (positive left), for the lean chart.
  public void onYawRate(float radPerSec)
  {
    if (mSamples != null && mTracker.active)
      mSamples.onYawRate(System.currentTimeMillis(), radPerSec);
  }

  // Chart data of a finished trip, or null for trips recorded before charts existed.
  @Nullable
  public MotoTripSamples.Series series(@NonNull Trip trip)
  {
    MotoTripSamples.Raw raw = readSamples(trip.start);
    return raw == null ? null : MotoTripSamples.analyze(raw);
  }

  @Nullable
  private MotoTripSamples.Raw readSamples(long start)
  {
    File file = samplesFile(start);
    if (!file.exists())
      return null;
    try (FileInputStream in = new FileInputStream(file))
    {
      byte[] data = new byte[(int) file.length()];
      int read = 0;
      while (read < data.length)
      {
        int n = in.read(data, read, data.length - read);
        if (n < 0)
          break;
        read += n;
      }
      return MotoTripSamples.decode(data);
    }
    catch (IOException e)
    {
      Log.w(TAG, "Unable to read trip samples", e);
      return null;
    }
  }

  @NonNull
  private File samplesFile(long start)
  {
    return new File(mSamplesDir, start + ".bin");
  }

  private void writeSamples()
  {
    MotoTripSamples.Recorder samples = mSamples;
    if (samples == null)
      return;
    if (!mSamplesDir.isDirectory() && !mSamplesDir.mkdirs())
      return;
    try (FileOutputStream out = new FileOutputStream(samplesFile(samples.start())))
    {
      out.write(MotoTripSamples.encode(samples.raw()));
    }
    catch (IOException e)
    {
      Log.w(TAG, "Unable to save trip samples", e);
    }
  }

  public void tick()
  {
    if (mTracker.shouldFinish(System.currentTimeMillis()))
      finish();
  }

  public void finish()
  {
    if (!mTracker.active)
      return;
    mTracker.stop();
    mPrefs.edit().remove(KEY_ACTIVE).apply();
    if (mTracker.meters < MIN_TRIP_METERS)
    {
      samplesFile(mTracker.start).delete();
      trackFile(mTracker.start).delete();
      mSamples = null;
      mTrack = null;
      clearPath();
      return;
    }
    writeSamples();
    writeTrack();
    mSamples = null;
    mTrack = null;
    Trip finished = snapshot();
    List<Trip> trips = load();
    trips.add(0, finished);
    save(trips);
    clearPath();
    Listener l = mListener;
    if (l != null)
    {
      if (Looper.myLooper() == Looper.getMainLooper())
        l.onTripFinished(finished);
      else
        new Handler(Looper.getMainLooper()).post(() -> l.onTripFinished(finished));
    }
  }

  private long mPathStart;

  private void addPathPoint(double lat, double lon, double sec)
  {
    mLastFix = new double[] {lat, lon, sec};
    if (!mPath.isEmpty())
    {
      double[] last = mPath.get(mPath.size() - 1);
      float[] d = new float[1];
      Location.distanceBetween(last[0], last[1], lat, lon, d);
      if (d[0] < mPathStep)
        return;
    }
    mPath.add(mLastFix);
    if (mPath.size() > kPathMaxPoints)
    {
      // Keep every other point and space new ones twice as far.
      for (int i = mPath.size() - 2; i > 0; i -= 2)
        mPath.remove(i);
      mPathStep *= 2;
    }
  }

  private void clearPath()
  {
    mPath.clear();
    mPathStep = kPathStepM;
    mLastFix = null;
  }

  @NonNull
  private double[] pathArray()
  {
    boolean end = mLastFix != null && !mPath.isEmpty() && mPath.get(mPath.size() - 1) != mLastFix;
    double[] out = new double[(mPath.size() + (end ? 1 : 0)) * 2];
    for (int i = 0; i < mPath.size(); i++)
    {
      out[2 * i] = mPath.get(i)[0];
      out[2 * i + 1] = mPath.get(i)[1];
    }
    if (end)
    {
      out[out.length - 2] = mLastFix[0];
      out[out.length - 1] = mLastFix[1];
    }
    return out;
  }

  @NonNull
  private Trip snapshot()
  {
    double[] path = pathArray();
    int[] sec = new int[path.length / 2];
    for (int i = 0; i < mPath.size() && i < sec.length; i++)
      sec[i] = (int) mPath.get(i)[2];
    if (sec.length > mPath.size() && mLastFix != null)
      sec[sec.length - 1] = (int) mLastFix[2];
    return new Trip(mTracker.start, mTracker.lastMove, mTracker.meters, mTracker.movingMs, mTracker.maxKmh, path, sec);
  }

  @NonNull
  public List<Trip> load()
  {
    List<Trip> result = new ArrayList<>();
    try
    {
      JSONArray arr = new JSONArray(mPrefs.getString(KEY_TRIPS, "[]"));
      for (int i = 0; i < arr.length(); i++)
        result.add(Trip.fromJson(arr.getJSONObject(i)));
    }
    catch (JSONException ignored)
    {}
    return result;
  }

  public void delete(@NonNull Trip trip)
  {
    List<Trip> trips = load();
    trips.removeIf(t -> t.start == trip.start);
    save(trips);
    samplesFile(trip.start).delete();
    trackFile(trip.start).delete();
  }

  private void save(@NonNull List<Trip> trips)
  {
    JSONArray arr = new JSONArray();
    try
    {
      for (int i = 0; i < Math.min(trips.size(), MAX_TRIPS); i++)
        arr.put(trips.get(i).toJson());
      for (int i = MAX_TRIPS; i < trips.size(); i++)
      {
        samplesFile(trips.get(i).start).delete();
        trackFile(trips.get(i).start).delete();
      }
    }
    catch (JSONException ignored)
    {}
    // commit(), not apply(): backup() below copies the prefs file and must see the new content.
    mPrefs.edit().putString(KEY_TRIPS, arr.toString()).commit();
    MotoPersistentData.backup(mContext);
  }

  private void saveActive()
  {
    mLastSave = System.currentTimeMillis();
    writeSamples();
    writeTrack();
    try
    {
      mPrefs.edit().putString(KEY_ACTIVE, snapshot().toJson().toString()).apply();
    }
    catch (JSONException ignored)
    {}
  }

  private void restoreSamples(long start)
  {
    MotoTripSamples.Raw raw = readSamples(start);
    if (raw != null)
      mSamples = new MotoTripSamples.Recorder(start, raw);
    MotoTripTrack track = readTrack(start);
    if (track != null)
      mTrack = new MotoTripTrack.Recorder(start, track);
  }

  private void restoreActive()
  {
    String raw = mPrefs.getString(KEY_ACTIVE, null);
    if (raw == null)
      return;
    try
    {
      Trip t = Trip.fromJson(new JSONObject(raw));
      mTracker.restore(t.start, t.end, t.meters, t.movingMs, t.maxKmh);
      clearPath();
      mPathStart = t.start;
      for (int i = 0; i + 1 < t.path.length; i += 2)
        mPath.add(new double[] {t.path[i], t.path[i + 1], i / 2 < t.pathSec.length ? t.pathSec[i / 2] : 0});
      mPathStep = kPathStepM;
      restoreSamples(t.start);
      tick();
    }
    catch (JSONException e)
    {
      mPrefs.edit().remove(KEY_ACTIVE).apply();
    }
  }
}
