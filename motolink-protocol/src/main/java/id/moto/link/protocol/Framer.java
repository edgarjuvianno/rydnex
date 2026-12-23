package id.moto.link.protocol;

import java.util.ArrayList;
import java.util.List;

/// Splits messages into packets. Each packet starts with one header byte:
/// bit 7 FIRST, bit 6 LAST, bits 0-5 the message sequence number (mod 64).
/// The message body is [type u8][payload], spread over the packets in order.
/// One Framer per sending side and connection; it is not thread-safe.
public final class Framer
{
  public static final int FIRST = 0x80;
  public static final int LAST = 0x40;
  public static final int SEQ_MASK = 0x3F;

  private int mSeq;

  /// @param packetSize the full packet size including the header, see {@link Protocol#packetSize}.
  public List<byte[]> encode(Message message, int packetSize)
  {
    int seq = mSeq;
    mSeq = (mSeq + 1) & SEQ_MASK;
    return split(seq, message, packetSize);
  }

  static List<byte[]> split(int seq, Message message, int packetSize)
  {
    if (packetSize < 2)
      throw new IllegalArgumentException("packetSize " + packetSize);
    int bodyLength = 1 + message.payload.length;
    if (bodyLength > Protocol.MAX_MESSAGE)
      throw new IllegalArgumentException("message too long: " + bodyLength);
    int chunk = packetSize - 1;
    int count = (bodyLength + chunk - 1) / chunk;
    List<byte[]> packets = new ArrayList<>(count);
    for (int i = 0, from = 0; i < count; ++i, from += chunk)
    {
      int n = Math.min(chunk, bodyLength - from);
      byte[] p = new byte[n + 1];
      int header = seq & SEQ_MASK;
      if (i == 0)
        header |= FIRST;
      if (i == count - 1)
        header |= LAST;
      p[0] = (byte) header;
      for (int j = 0; j < n; ++j)
      {
        int at = from + j;
        p[1 + j] = at == 0 ? (byte) message.type : message.payload[at - 1];
      }
      packets.add(p);
    }
    return packets;
  }
}
