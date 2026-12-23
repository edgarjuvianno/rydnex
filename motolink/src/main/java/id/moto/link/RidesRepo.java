package id.moto.link;

import android.content.Context;
import android.content.SharedPreferences;
import id.moto.link.protocol.Message;
import id.moto.link.protocol.Protocol;
import id.moto.link.protocol.ProtocolException;
import id.moto.link.protocol.Rides;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/// Rides on RYDNEX: the last list, and each ride downloaded on demand and kept on the phone so it opens offline.
/// Main thread only.
final class RidesRepo
{
  static final int LIST_LIMIT = 30;
  private static final String PREFS = "rides";
  private static RidesRepo sInstance;

  enum Phase
  {
    IDLE,
    LOADING,
    READY,
    INTERRUPTED,
    GONE
  }

  interface Listener
  {
    void onRidesChanged();
  }

  static final class State
  {
    Phase phase = Phase.IDLE;
    int got;
    int total;
  }

  private final Context mContext;
  private final SharedPreferences mPrefs;
  private final Map<Long, State> mStates = new HashMap<>();
  private final Map<Long, List<Rides.TripPart>> mParts = new HashMap<>();
  private final Map<Long, Rides.Track> mTracks = new HashMap<>();
  private final List<Listener> mListeners = new ArrayList<>();
  private Rides.RidesList mList;
  private boolean mListLoading;

  private RidesRepo(Context context)
  {
    mContext = context.getApplicationContext();
    mPrefs = mContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    String saved = mPrefs.getString("list", null);
    if (saved != null)
    {
      try
      {
        mList = Rides.parseTripsList(Message.json(Protocol.TRIPS_LIST, saved));
      }
      catch (ProtocolException ignored)
      {
      }
    }
  }

  static synchronized RidesRepo get(Context context)
  {
    if (sInstance == null)
      sInstance = new RidesRepo(context);
    return sInstance;
  }

  void addListener(Listener l)
  {
    mListeners.add(l);
  }

  void removeListener(Listener l)
  {
    mListeners.remove(l);
  }

  private void changed()
  {
    for (Listener l : new ArrayList<>(mListeners))
      l.onRidesChanged();
  }

  Rides.RidesList list()
  {
    return mList;
  }

  boolean listLoading()
  {
    return mListLoading;
  }

  Rides.Summary summary(long id)
  {
    if (mList != null)
      for (Rides.Summary s : mList.rides)
        if (s.id == id)
          return s;
    return null;
  }

  State state(long id)
  {
    State s = mStates.get(id);
    if (s == null)
    {
      s = new State();
      if (onPhone(id))
        s.phase = Phase.READY;
      mStates.put(id, s);
    }
    return s;
  }

  boolean onPhone(long id)
  {
    return file(id).isFile();
  }

  void requestList()
  {
    if (LinkService.forward(Rides.tripsReq(LIST_LIMIT)))
    {
      mListLoading = true;
      changed();
    }
  }

  /// Starts the download unless the ride is already here or on its way.
  void open(long id)
  {
    State s = state(id);
    if (s.phase == Phase.READY || s.phase == Phase.LOADING)
      return;
    mParts.remove(id);
    if (!LinkService.forward(Rides.tripReq(id)))
    {
      s.phase = Phase.INTERRUPTED;
      changed();
      return;
    }
    s.phase = Phase.LOADING;
    s.got = 0;
    s.total = 0;
    changed();
  }

  void cancel(long id)
  {
    State s = state(id);
    if (s.phase == Phase.LOADING)
      LinkService.forward(Rides.tripCancel(id));
    mParts.remove(id);
    s.phase = onPhone(id) ? Phase.READY : Phase.IDLE;
    changed();
  }

  void onList(Message m)
  {
    try
    {
      mList = Rides.parseTripsList(m);
      mPrefs.edit().putString("list", m.text()).apply();
    }
    catch (ProtocolException ignored)
    {
    }
    mListLoading = false;
    changed();
  }

  void onPart(Rides.TripPart p)
  {
    State s = state(p.id);
    if (s.phase != Phase.LOADING)
      return;
    List<Rides.TripPart> parts = mParts.get(p.id);
    if (parts == null)
    {
      parts = new ArrayList<>();
      mParts.put(p.id, parts);
    }
    parts.add(p);
    s.got = parts.size();
    s.total = p.total;
    if (parts.size() == p.total)
    {
      try
      {
        Rides.Track t = Rides.assemble(parts);
        save(t);
        mTracks.put(p.id, t);
        s.phase = Phase.READY;
      }
      catch (ProtocolException | IOException e)
      {
        s.phase = Phase.INTERRUPTED;
      }
      mParts.remove(p.id);
    }
    changed();
  }

  void onErr(Rides.TripErr e)
  {
    State s = state(e.id);
    s.phase = Rides.ERR_GONE.equals(e.reason) ? Phase.GONE : Phase.INTERRUPTED;
    mParts.remove(e.id);
    changed();
  }

  /// The link dropped: whatever was on its way is interrupted.
  void onLinkLost()
  {
    boolean any = true;
    mListLoading = false;
    for (State s : mStates.values())
    {
      if (s.phase == Phase.LOADING)
      {
        s.phase = Phase.INTERRUPTED;
        any = true;
      }
    }
    mParts.clear();
    if (any)
      changed();
  }

  /// The downloaded ride, or null when it is not on the phone.
  Rides.Track track(long id)
  {
    Rides.Track t = mTracks.get(id);
    if (t == null && onPhone(id))
    {
      try
      {
        t = load(id);
        mTracks.put(id, t);
      }
      catch (IOException | ProtocolException e)
      {
        file(id).delete();
        state(id).phase = Phase.IDLE;
      }
    }
    return t;
  }

  private File file(long id)
  {
    return new File(mContext.getFilesDir(), "rides/" + id + ".trk");
  }

  /// Kept as the same TRIP_PART messages it arrived in.
  private void save(Rides.Track t) throws IOException
  {
    File f = file(t.id);
    f.getParentFile().mkdirs();
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    DataOutputStream out = new DataOutputStream(bytes);
    List<Message> parts = Rides.tripParts(t);
    out.writeInt(parts.size());
    for (Message m : parts)
    {
      out.writeInt(m.payload.length);
      out.write(m.payload);
    }
    try (FileOutputStream fo = new FileOutputStream(f))
    {
      fo.write(bytes.toByteArray());
    }
  }

  private Rides.Track load(long id) throws IOException, ProtocolException
  {
    try (DataInputStream in = new DataInputStream(new FileInputStream(file(id))))
    {
      int n = in.readInt();
      List<Rides.TripPart> parts = new ArrayList<>();
      for (int i = 0; i < n; i++)
      {
        byte[] b = new byte[in.readInt()];
        in.readFully(b);
        parts.add(Rides.parseTripPart(Message.json(Protocol.TRIP_PART, new String(b, StandardCharsets.UTF_8))));
      }
      return Rides.assemble(parts);
    }
  }
}
