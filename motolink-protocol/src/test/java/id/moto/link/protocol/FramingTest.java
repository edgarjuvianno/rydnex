package id.moto.link.protocol;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Random;
import org.junit.Test;

public class FramingTest
{
  private static Message random(int type, int length, long seed)
  {
    byte[] payload = new byte[length];
    new Random(seed).nextBytes(payload);
    return new Message(type, payload);
  }

  private static Message feedAll(Reassembler r, List<byte[]> packets)
  {
    Message out = null;
    for (int i = 0; i < packets.size(); ++i)
    {
      out = r.feed(packets.get(i));
      if (i < packets.size() - 1)
        assertNull("message completed early at packet " + i, out);
    }
    return out;
  }

  @Test
  public void packetSizeFollowsMtu()
  {
    assertEquals(20, Protocol.packetSize(23));
    assertEquals(20, Protocol.packetSize(10));
    assertEquals(182, Protocol.packetSize(185));
    assertEquals(512, Protocol.packetSize(517));
    assertEquals(512, Protocol.packetSize(1000));
  }

  @Test
  public void smallMessageIsOnePacket()
  {
    Message m = Messages.hello("1.0.0", "Pixel 8");
    List<byte[]> packets = new Framer().encode(m, 512);
    assertEquals(1, packets.size());
    byte[] p = packets.get(0);
    assertEquals(Framer.FIRST | Framer.LAST, p[0] & 0xFF);
    assertEquals(Protocol.HELLO, p[1]);
    assertEquals(m, new Reassembler().feed(p));
  }

  @Test
  public void emptyPayloadRoundTrips()
  {
    Message m = new Message(0x7F, new byte[0]);
    List<byte[]> packets = new Framer().encode(m, 20);
    assertEquals(1, packets.size());
    assertArrayEquals(new byte[] {(byte) (Framer.FIRST | Framer.LAST), 0x7F}, packets.get(0));
    assertEquals(m, new Reassembler().feed(packets.get(0)));
  }

  @Test
  public void largeMessageRoundTripsAtEveryMtu()
  {
    for (int mtu : new int[] {23, 24, 100, 185, 247, 517})
    {
      for (int length : new int[] {0, 1, 18, 19, 20, 511, 512, 513, 5000})
      {
        Message m = random(0x13, length, length * 31L + mtu);
        int size = Protocol.packetSize(mtu);
        List<byte[]> packets = new Framer().encode(m, size);
        int body = length + 1;
        assertEquals((body + size - 2) / (size - 1), packets.size());
        for (byte[] p : packets)
          assertTrue(p.length <= size);
        assertEquals("mtu " + mtu + " length " + length, m, feedAll(new Reassembler(), packets));
      }
    }
  }

  @Test
  public void headerFlagsAndSequence()
  {
    Framer f = new Framer();
    f.encode(new Message(1, new byte[0]), 20);
    List<byte[]> packets = f.encode(random(2, 50, 1), 20);
    assertEquals(3, packets.size());
    assertEquals(Framer.FIRST | 1, packets.get(0)[0] & 0xFF);
    assertEquals(1, packets.get(1)[0] & 0xFF);
    assertEquals(Framer.LAST | 1, packets.get(2)[0] & 0xFF);
  }

  @Test
  public void sequenceWrapsAt64()
  {
    Framer f = new Framer();
    Reassembler r = new Reassembler();
    for (int i = 0; i < 200; ++i)
    {
      Message m = random(3, 30, i);
      List<byte[]> packets = f.encode(m, 20);
      assertEquals(i & Framer.SEQ_MASK, packets.get(0)[0] & Framer.SEQ_MASK);
      assertEquals(m, feedAll(r, packets));
    }
    assertEquals(0, r.dropped());
  }

  @Test
  public void continuationWithoutFirstIsDropped()
  {
    List<byte[]> packets = new Framer().encode(random(4, 50, 2), 20);
    Reassembler r = new Reassembler();
    assertNull(r.feed(packets.get(1)));
    assertNull(r.feed(packets.get(2)));
    Message next = new Message(5, new byte[] {1, 2, 3});
    assertEquals(next, r.feed(Framer.split(9, next, 20).get(0)));
  }

  @Test
  public void lostPacketDropsHalfMessageAndRecovers()
  {
    Framer f = new Framer();
    List<byte[]> first = f.encode(random(6, 50, 3), 20);
    Message second = random(7, 50, 4);
    List<byte[]> secondPackets = f.encode(second, 20);
    Reassembler r = new Reassembler();
    assertNull(r.feed(first.get(0)));
    // first.get(1) lost; the last packet of the first message still has its sequence number.
    assertNull(r.feed(secondPackets.get(0)));
    assertEquals(1, r.dropped());
    assertNull(r.feed(secondPackets.get(1)));
    assertEquals(second, r.feed(secondPackets.get(2)));
  }

  @Test
  public void mismatchedSequenceDropsPartial()
  {
    List<byte[]> a = Framer.split(1, random(8, 50, 5), 20);
    List<byte[]> b = Framer.split(2, random(8, 50, 6), 20);
    Reassembler r = new Reassembler();
    assertNull(r.feed(a.get(0)));
    assertNull(r.feed(b.get(1)));
    assertNull(r.feed(a.get(2)));
    assertEquals(1, r.dropped());
  }

  @Test
  public void resetForgetsPartial()
  {
    List<byte[]> packets = Framer.split(3, random(9, 50, 7), 20);
    Reassembler r = new Reassembler();
    assertNull(r.feed(packets.get(0)));
    r.reset();
    assertNull(r.feed(packets.get(1)));
    assertNull(r.feed(packets.get(2)));
  }

  @Test
  public void oversizedMessageIsDropped()
  {
    Reassembler r = new Reassembler();
    byte[] chunk = new byte[512];
    chunk[0] = (byte) Framer.FIRST;
    assertNull(r.feed(chunk));
    chunk[0] = 0;
    for (int i = 0; i < Protocol.MAX_MESSAGE / 511 + 1; ++i)
      assertNull(r.feed(chunk));
    chunk[0] = (byte) Framer.LAST;
    assertNull(r.feed(chunk));
    assertEquals(1, r.dropped());
  }

  @Test
  public void emptyPacketsAreIgnored()
  {
    Reassembler r = new Reassembler();
    assertNull(r.feed(new byte[0]));
    assertNull(r.feed(null));
    assertNull(r.feed(new byte[] {(byte) (Framer.FIRST | Framer.LAST)}));
  }

  @Test
  public void encoderRejectsBadInput()
  {
    assertThrows(IllegalArgumentException.class, () -> new Framer().encode(new Message(1, new byte[0]), 1));
    assertThrows(IllegalArgumentException.class,
                 () -> new Framer().encode(new Message(1, new byte[Protocol.MAX_MESSAGE]), 512));
    assertThrows(IllegalArgumentException.class, () -> new Message(256, new byte[0]));
  }
}
