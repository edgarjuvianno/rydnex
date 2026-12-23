package id.moto.link.protocol;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/// One protocol message: a type byte and its payload (UTF-8 JSON for every type except icon).
public final class Message
{
  public final int type;
  public final byte[] payload;

  public Message(int type, byte[] payload)
  {
    if (type < 0 || type > 0xFF)
      throw new IllegalArgumentException("type " + type);
    this.type = type;
    this.payload = payload;
  }

  public static Message json(int type, String json)
  {
    return new Message(type, json.getBytes(StandardCharsets.UTF_8));
  }

  public String text()
  {
    return new String(payload, StandardCharsets.UTF_8);
  }

  @Override
  public boolean equals(Object o)
  {
    if (!(o instanceof Message))
      return false;
    Message m = (Message) o;
    return m.type == type && Arrays.equals(m.payload, payload);
  }

  @Override
  public int hashCode()
  {
    return type * 31 + Arrays.hashCode(payload);
  }

  @Override
  public String toString()
  {
    return Protocol.typeName(type) + " " + payload.length + "B";
  }
}
