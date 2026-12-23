package id.moto.link.protocol;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/// Minimal JSON for message payloads. org.json is an Android class, so the pure-Java module carries its own.
/// Values map to Map (insertion-ordered), List, String, Long (integers), Double, Boolean and null.
public final class Json
{
  private static final int MAX_DEPTH = 32;

  private Json() {}

  public static String write(Object value)
  {
    StringBuilder sb = new StringBuilder();
    write(sb, value);
    return sb.toString();
  }

  public static Object parse(String s) throws ProtocolException
  {
    Parser p = new Parser(s);
    p.skipSpace();
    Object v = p.value(0);
    p.skipSpace();
    if (p.mPos != s.length())
      throw p.error("trailing data");
    return v;
  }

  /// Parses a JSON object, failing on any other top-level value.
  @SuppressWarnings("unchecked")
  public static Map<String, Object> parseObject(String s) throws ProtocolException
  {
    Object v = parse(s);
    if (!(v instanceof Map))
      throw new ProtocolException("expected a JSON object");
    return (Map<String, Object>) v;
  }

  public static long getLong(Map<String, Object> o, String key, long fallback)
  {
    Object v = o.get(key);
    return v instanceof Number ? ((Number) v).longValue() : fallback;
  }

  public static int getInt(Map<String, Object> o, String key, int fallback)
  {
    Object v = o.get(key);
    return v instanceof Number ? ((Number) v).intValue() : fallback;
  }

  public static double getDouble(Map<String, Object> o, String key, double fallback)
  {
    Object v = o.get(key);
    return v instanceof Number ? ((Number) v).doubleValue() : fallback;
  }

  public static boolean getBoolean(Map<String, Object> o, String key, boolean fallback)
  {
    Object v = o.get(key);
    return v instanceof Boolean ? (Boolean) v : fallback;
  }

  public static String getString(Map<String, Object> o, String key, String fallback)
  {
    Object v = o.get(key);
    return v instanceof String ? (String) v : fallback;
  }

  private static void write(StringBuilder sb, Object v)
  {
    if (v == null || v instanceof Boolean)
      sb.append(v);
    else if (v instanceof Double || v instanceof Float)
    {
      double d = ((Number) v).doubleValue();
      if (Double.isNaN(d) || Double.isInfinite(d))
        sb.append("null");
      else
        sb.append(d);
    }
    else if (v instanceof Number)
      sb.append(((Number) v).longValue());
    else if (v instanceof CharSequence)
      writeString(sb, v.toString());
    else if (v instanceof Map)
    {
      sb.append('{');
      boolean first = true;
      for (Map.Entry<?, ?> e : ((Map<?, ?>) v).entrySet())
      {
        if (!first)
          sb.append(',');
        first = false;
        writeString(sb, String.valueOf(e.getKey()));
        sb.append(':');
        write(sb, e.getValue());
      }
      sb.append('}');
    }
    else if (v instanceof Iterable)
    {
      sb.append('[');
      boolean first = true;
      for (Object item : (Iterable<?>) v)
      {
        if (!first)
          sb.append(',');
        first = false;
        write(sb, item);
      }
      sb.append(']');
    }
    else
      throw new IllegalArgumentException("not a JSON value: " + v.getClass());
  }

  private static void writeString(StringBuilder sb, String s)
  {
    sb.append('"');
    for (int i = 0; i < s.length(); ++i)
    {
      char c = s.charAt(i);
      switch (c)
      {
      case '"': sb.append("\\\""); break;
      case '\\': sb.append("\\\\"); break;
      case '\n': sb.append("\\n"); break;
      case '\r': sb.append("\\r"); break;
      case '\t': sb.append("\\t"); break;
      default:
        if (c < 0x20)
          sb.append(String.format("\\u%04x", (int) c));
        else
          sb.append(c);
      }
    }
    sb.append('"');
  }

  private static final class Parser
  {
    private final String mText;
    private int mPos;

    Parser(String text)
    {
      mText = text;
    }

    ProtocolException error(String what)
    {
      return new ProtocolException(what + " at " + mPos);
    }

    void skipSpace()
    {
      while (mPos < mText.length())
      {
        char c = mText.charAt(mPos);
        if (c != ' ' && c != '\n' && c != '\r' && c != '\t')
          break;
        ++mPos;
      }
    }

    Object value(int depth) throws ProtocolException
    {
      if (depth > MAX_DEPTH)
        throw error("too deep");
      if (mPos >= mText.length())
        throw error("unexpected end");
      char c = mText.charAt(mPos);
      switch (c)
      {
      case '{': return object(depth);
      case '[': return array(depth);
      case '"': return string();
      case 't': return literal("true", Boolean.TRUE);
      case 'f': return literal("false", Boolean.FALSE);
      case 'n': return literal("null", null);
      default:
        if (c == '-' || (c >= '0' && c <= '9'))
          return number();
        throw error("unexpected '" + c + "'");
      }
    }

    private Object literal(String word, Object v) throws ProtocolException
    {
      if (!mText.startsWith(word, mPos))
        throw error("bad literal");
      mPos += word.length();
      return v;
    }

    private Map<String, Object> object(int depth) throws ProtocolException
    {
      Map<String, Object> map = new LinkedHashMap<>();
      ++mPos;
      skipSpace();
      if (peek() == '}')
      {
        ++mPos;
        return map;
      }
      while (true)
      {
        skipSpace();
        if (peek() != '"')
          throw error("expected key");
        String key = string();
        skipSpace();
        expect(':');
        skipSpace();
        map.put(key, value(depth + 1));
        skipSpace();
        char c = next();
        if (c == '}')
          return map;
        if (c != ',')
          throw error("expected , or }");
      }
    }

    private List<Object> array(int depth) throws ProtocolException
    {
      List<Object> list = new ArrayList<>();
      ++mPos;
      skipSpace();
      if (peek() == ']')
      {
        ++mPos;
        return list;
      }
      while (true)
      {
        skipSpace();
        list.add(value(depth + 1));
        skipSpace();
        char c = next();
        if (c == ']')
          return list;
        if (c != ',')
          throw error("expected , or ]");
      }
    }

    private String string() throws ProtocolException
    {
      expect('"');
      StringBuilder sb = new StringBuilder();
      while (true)
      {
        char c = next();
        if (c == '"')
          return sb.toString();
        if (c != '\\')
        {
          sb.append(c);
          continue;
        }
        char e = next();
        switch (e)
        {
        case '"':
        case '\\':
        case '/': sb.append(e); break;
        case 'b': sb.append('\b'); break;
        case 'f': sb.append('\f'); break;
        case 'n': sb.append('\n'); break;
        case 'r': sb.append('\r'); break;
        case 't': sb.append('\t'); break;
        case 'u':
          if (mPos + 4 > mText.length())
            throw error("bad escape");
          try
          {
            sb.append((char) Integer.parseInt(mText.substring(mPos, mPos + 4), 16));
          }
          catch (NumberFormatException ex)
          {
            throw error("bad escape");
          }
          mPos += 4;
          break;
        default: throw error("bad escape");
        }
      }
    }

    private Object number() throws ProtocolException
    {
      int start = mPos;
      boolean integral = true;
      while (mPos < mText.length())
      {
        char c = mText.charAt(mPos);
        if (c == '.' || c == 'e' || c == 'E')
          integral = false;
        else if (!(c == '-' || c == '+' || (c >= '0' && c <= '9')))
          break;
        ++mPos;
      }
      String s = mText.substring(start, mPos);
      try
      {
        if (integral)
          return Long.parseLong(s);
        return Double.parseDouble(s);
      }
      catch (NumberFormatException e)
      {
        if (integral)
        {
          try
          {
            return Double.parseDouble(s);
          }
          catch (NumberFormatException ignored)
          {
          }
        }
        throw error("bad number");
      }
    }

    private char peek() throws ProtocolException
    {
      if (mPos >= mText.length())
        throw error("unexpected end");
      return mText.charAt(mPos);
    }

    private char next() throws ProtocolException
    {
      char c = peek();
      ++mPos;
      return c;
    }

    private void expect(char c) throws ProtocolException
    {
      if (next() != c)
        throw error("expected " + c);
    }
  }
}
