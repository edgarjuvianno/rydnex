package id.moto.link.protocol;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;

/// Joins packets made by {@link Framer} back into messages. A packet that doesn't continue the message in progress
/// (wrong sequence number, or a continuation without a FIRST packet) drops the half-built message.
/// One Reassembler per receiving side and connection; it is not thread-safe.
public final class Reassembler
{
  private final ByteArrayOutputStream mBody = new ByteArrayOutputStream();
  private int mSeq = -1;
  private int mDropped;

  /// @return the completed message, or null if more packets are needed or the packet was dropped.
  public Message feed(byte[] packet)
  {
    if (packet == null || packet.length < 1)
      return null;
    int header = packet[0] & 0xFF;
    int seq = header & Framer.SEQ_MASK;
    if ((header & Framer.FIRST) != 0)
    {
      if (mSeq >= 0)
        ++mDropped;
      mBody.reset();
      mSeq = seq;
    }
    else if (mSeq != seq)
    {
      drop();
      return null;
    }
    if (mBody.size() + packet.length - 1 > Protocol.MAX_MESSAGE)
    {
      drop();
      return null;
    }
    mBody.write(packet, 1, packet.length - 1);
    if ((header & Framer.LAST) == 0)
      return null;
    byte[] body = mBody.toByteArray();
    mBody.reset();
    mSeq = -1;
    if (body.length == 0)
    {
      ++mDropped;
      return null;
    }
    return new Message(body[0] & 0xFF, Arrays.copyOfRange(body, 1, body.length));
  }

  /// Forget a half-built message, e.g. after a disconnect.
  public void reset()
  {
    mBody.reset();
    mSeq = -1;
  }

  /// Number of messages lost to framing errors, for logs.
  public int dropped()
  {
    return mDropped;
  }

  private void drop()
  {
    if (mSeq >= 0)
      ++mDropped;
    reset();
  }
}
