package id.moto.link;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class NotifTextTest
{
  @Test
  public void cleanCollapsesBlanksAndDropsControlChars()
  {
    assertEquals("", NotifText.clean(null, 10));
    assertEquals("Raka", NotifText.clean("⁨Raka⁩", 80));
    assertEquals("a b", NotifText.clean("  a \t  b  ", 80));
    assertEquals("a\nb", NotifText.clean("a \n\n  b\r\n", 80));
    assertEquals("ab", NotifText.clean("a\u0007b", 80));
  }

  @Test
  public void cleanKeepsEmojiSequences()
  {
    String family = "👨‍👩‍👧";
    assertEquals(family, NotifText.clean(family, 80));
    assertEquals("👍🏽", NotifText.clean("👍🏽", 80));
  }

  @Test
  public void cleanCutsWithEllipsis()
  {
    assertEquals("abcd", NotifText.clean("abcd", 4));
    assertEquals("abc…", NotifText.clean("abcde", 4));
    assertEquals("ab…", NotifText.clean("ab cde", 4));
    // Never leaves half of a surrogate pair before the ellipsis.
    String cut = NotifText.clean("ab😀cd", 4);
    assertEquals("ab…", cut);
  }

  @Test
  public void messagingTitle()
  {
    assertEquals("Raka", NotifText.messagingTitle("", "Raka", false));
    assertEquals("Raka", NotifText.messagingTitle("Raka", "Raka", true));
    assertEquals("Touring · Raka", NotifText.messagingTitle("Touring", "Raka", true));
    assertEquals("Raka", NotifText.messagingTitle("Touring", "Raka", false));
    assertEquals("Touring", NotifText.messagingTitle("Touring", "", true));
  }

  @Test
  public void burstHoldsAfterFiveInTenSeconds()
  {
    NotifText.Burst b = new NotifText.Burst();
    for (int i = 0; i < NotifText.Burst.MAX; ++i)
      assertTrue(b.allow("wa", i * 100L));
    assertFalse(b.allow("wa", 600L));
    assertFalse(b.allow("wa", 700L));
    assertTrue("other apps are not affected", b.allow("tg", 700L));
    // Still holding even after the window slid, until the summary is taken.
    assertFalse(b.allow("wa", 20_000L));
    assertEquals(3, b.takeHeld("wa"));
    assertEquals(0, b.takeHeld("wa"));
    assertTrue(b.allow("wa", 20_100L));
  }

  @Test
  public void burstWindowSlides()
  {
    NotifText.Burst b = new NotifText.Burst();
    for (int i = 0; i < 20; ++i)
      assertTrue(b.allow("wa", i * 2_000L));
  }
}
