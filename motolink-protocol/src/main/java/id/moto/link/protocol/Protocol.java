package id.moto.link.protocol;

import java.util.UUID;

/// Constants of the Moto Link protocol. The head unit (Moto Nav) is the GATT server, the phone is the client.
public final class Protocol
{
  /// Major protocol version. Peers with a different version don't exchange anything but hello.
  public static final int VERSION = 1;
  /// Minor version, sent in hello: what this side understands beyond {@link #VERSION}. Old peers send none (0).
  /// 1: trips ({@link #TRIP}). 2: bike position and ride history ({@link #BIKE_POS}, {@link #TRIPS_REQ}).
  /// 3: online place search and traffic relay ({@link #SEARCH_REQ}, {@link #TRAFFIC_REQ}).
  /// 4: traffic incidents relay ({@link #INCIDENTS_REQ}, {@link #INCIDENTS_RES}).
  /// 6: instant weather request ({@link #WEATHER_REQ}). 7: watch turn-by-turn relay ({@link #NAV_TURN}).
  /// NOTE: MINOR = 5 and opcodes 0x86..0x87 (ROUTE_ETA_REQ/RES) shipped in RYDNEX 2.9.0 / LINK 1.12.0 and were
  /// reverted; NEVER reuse 5 or 0x86..0x87 — the next protocol addition must use MINOR = 6 and opcode >= 0x88.
  public static final int MINOR = 7;

  // The last six bytes spell "\0MotoL" in ASCII.
  public static final UUID SERVICE = UUID.fromString("8d3f0001-6b2a-4e1c-9b7e-004d6f746f4c");
  /// Phone → head unit, write with response.
  public static final UUID TO_HEAD = UUID.fromString("8d3f0002-6b2a-4e1c-9b7e-004d6f746f4c");
  /// Head unit → phone, notify.
  public static final UUID TO_PHONE = UUID.fromString("8d3f0003-6b2a-4e1c-9b7e-004d6f746f4c");
  public static final UUID CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");

  public static final int DEFAULT_MTU = 23;
  public static final int REQUEST_MTU = 517;
  /// ATT caps an attribute value at 512 bytes.
  public static final int MAX_PACKET = 512;
  /// Bigger messages are a bug on the sending side; the receiver drops them.
  /// Increased to 256 KB to accommodate TomTom MVT traffic tile responses (~75 KB).
  public static final int MAX_MESSAGE = 256 * 1024;

  // Message types, see the design page. Peers ignore types they don't know, so new ones keep VERSION.
  public static final int HELLO = 0x01;
  public static final int PING = 0x02;
  public static final int PONG = 0x03;
  /// Head unit → phone: wrong pairing PIN; the link is dropped right after. Older phones ignore it.
  public static final int PAIR_REFUSED = 0x04;
  /// Head unit → phone: RYDNEX forgot this phone; the link is dropped right after. Older phones ignore it.
  public static final int FORGOTTEN = 0x05;
  public static final int NOTIF = 0x10;
  public static final int NOTIF_REMOVED = 0x11;
  /// Head unit → phone: dismiss these forwarded notifications (Clear all). Older phones ignore it.
  public static final int NOTIF_CLEAR = 0x14;
  public static final int ICON_REQ = 0x12;
  public static final int ICON = 0x13;
  public static final int CALL = 0x20;
  public static final int WEATHER = 0x31;
  public static final int BATTERY = 0x40;
  public static final int FIND = 0x50;
  public static final int FIND_STATE = 0x51;
  public static final int PLACE = 0x60;
  public static final int PLACE_ACK = 0x61;
  public static final int TRIP = 0x62;
  public static final int TRIP_ACK = 0x63;
  /// Head unit → phone: where the bike is, every minute while riding and once when the ignition goes off.
  public static final int BIKE_POS = 0x70;
  /// Phone → head unit: send the list of recorded rides.
  public static final int TRIPS_REQ = 0x71;
  public static final int TRIPS_LIST = 0x72;
  /// Phone → head unit: send the track of one ride.
  public static final int TRIP_REQ = 0x73;
  public static final int TRIP_PART = 0x74;
  public static final int TRIP_ERR = 0x75;
  public static final int TRIP_CANCEL = 0x76;
  /// Head unit → phone: online place search request (relayed to TomTom via LINK).
  public static final int SEARCH_REQ = 0x80;
  /// Phone → head unit: online place search response (raw JSON or status error).
  public static final int SEARCH_RES = 0x81;
  /// Head unit → phone: traffic flow request for a coordinate/zoom.
  public static final int TRAFFIC_REQ = 0x82;
  /// Phone → head unit: traffic flow response (raw JSON or status error).
  public static final int TRAFFIC_RES = 0x83;
  /// Head unit → phone: traffic incidents request for a bounding box (relayed to TomTom via LINK).
  public static final int INCIDENTS_REQ = 0x84;
  /// Phone → head unit: traffic incidents response (raw JSON or status error).
  public static final int INCIDENTS_RES = 0x85;
  /// Head unit → phone: instant weather request with ~1.1 km rounded coordinates.
  public static final int WEATHER_REQ = 0x88;
  /// Head unit → phone: compact turn-by-turn maneuver state for watch / companion relay.
  public static final int NAV_TURN = 0x89;

  /// App icons are square PNGs of this size, identified by an {@link #ICON_HASH_BYTES}-byte hash.
  public static final int ICON_SIZE = 64;
  public static final int ICON_HASH_BYTES = 8;
  /// Notification text limits; the phone cuts longer values.
  public static final int MAX_TITLE = 80;
  public static final int MAX_TEXT = 300;

  private Protocol() {}

  /// Largest packet that fits one notification or write for the negotiated ATT MTU.
  public static int packetSize(int mtu)
  {
    return Math.max(DEFAULT_MTU - 3, Math.min(MAX_PACKET, mtu - 3));
  }

  /// A head unit that predates trips would drop them unseen, so the phone sends one only when this holds.
  public static boolean supportsTrips(int minor)
  {
    return minor >= 1;
  }

  /// Bike position and ride history need a head unit that sends them.
  public static boolean supportsRides(int minor)
  {
    return minor >= 2;
  }

  /// Online place search and traffic relay need a head unit that speaks minor 3+.
  public static boolean supportsOnlineData(int minor)
  {
    return minor >= 3;
  }

  /// Instant weather request (0x88) needs a peer speaking minor 6+.
  public static boolean supportsWeatherReq(int minor)
  {
    return minor >= 6;
  }

  /// Watch turn-by-turn relay (0x89) needs a peer speaking minor 7+.
  public static boolean supportsNavTurn(int minor)
  {
    return minor >= 7;
  }

  /// Traffic incidents relay needs a head unit that speaks minor 4+.
  public static boolean supportsIncidents(int minor)
  {
    return minor >= 4;
  }

  public static boolean isCompatible(int version)
  {
    return version == VERSION;
  }

  public static String typeName(int type)
  {
    switch (type)
    {
    case HELLO: return "hello";
    case PING: return "ping";
    case PONG: return "pong";
    case PAIR_REFUSED: return "pair_refused";
    case FORGOTTEN: return "forgotten";
    case NOTIF: return "notif";
    case NOTIF_REMOVED: return "notif_removed";
    case NOTIF_CLEAR: return "notif_clear";
    case ICON_REQ: return "icon_req";
    case ICON: return "icon";
    case CALL: return "call";
    case WEATHER: return "weather";
    case BATTERY: return "battery";
    case FIND: return "find";
    case FIND_STATE: return "find_state";
    case PLACE: return "place";
    case PLACE_ACK: return "place_ack";
    case TRIP: return "trip";
    case TRIP_ACK: return "trip_ack";
    case BIKE_POS: return "bike_pos";
    case TRIPS_REQ: return "trips_req";
    case TRIPS_LIST: return "trips_list";
    case TRIP_REQ: return "trip_req";
    case TRIP_PART: return "trip_part";
    case TRIP_ERR: return "trip_err";
    case TRIP_CANCEL: return "trip_cancel";
    case SEARCH_REQ: return "search_req";
    case SEARCH_RES: return "search_res";
    case TRAFFIC_REQ: return "traffic_req";
    case TRAFFIC_RES: return "traffic_res";
    case INCIDENTS_REQ: return "incidents_req";
    case INCIDENTS_RES: return "incidents_res";
    case WEATHER_REQ: return "weather_req";
    case NAV_TURN: return "nav_turn";
    default: return String.format("0x%02x", type);
    }
  }
}
