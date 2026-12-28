package id.moto.link;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class WatchTurnNotifierTest
{
  @Test
  public void stepSignatureStaysStableAcrossDistances()
  {
    String sig1 = WatchTurnNotifier.stepSignature("LEFT", 0, "Jl. Asia Afrika");
    String sig2 = WatchTurnNotifier.stepSignature("LEFT", 0, "  jl. asia afrika ");
    assertEquals(sig1, sig2);
    assertEquals("ROUNDABOUT|2|pasteur", WatchTurnNotifier.stepSignature("ROUNDABOUT", 2, "Pasteur"));
  }

  @Test
  public void evaluatesStageThresholdsAndFiltersPlainStraight()
  {
    assertEquals(0, WatchTurnNotifier.evaluateStage(0, false, 120, "STRAIGHT", 0, WatchTurnPrefs.PRESET_250_50));
    assertEquals(1, WatchTurnNotifier.evaluateStage(0, false, 240, "LEFT", 0, WatchTurnPrefs.PRESET_250_50));
    assertEquals(0, WatchTurnNotifier.evaluateStage(1, true, 180, "LEFT", 0, WatchTurnPrefs.PRESET_250_50));
    assertEquals(2, WatchTurnNotifier.evaluateStage(1, true, 45, "LEFT", 0, WatchTurnPrefs.PRESET_250_50));
    assertEquals(0, WatchTurnNotifier.evaluateStage(0, false, 200, "LEFT", 0, WatchTurnPrefs.PRESET_70_ONLY));
    assertEquals(2, WatchTurnNotifier.evaluateStage(0, false, 65, "LEFT", 0, WatchTurnPrefs.PRESET_70_ONLY));
    assertEquals(1, WatchTurnNotifier.evaluateStage(0, false, 380, "RIGHT", 0, WatchTurnPrefs.PRESET_400_70));
    assertEquals(2, WatchTurnNotifier.evaluateStage(1, true, 70, "RIGHT", 0, WatchTurnPrefs.PRESET_400_70));
  }

  @Test
  public void formatsEmojiAndPlainTextTitlesAndBodies()
  {
    assertEquals("250 m · Turn left",
                 WatchTurnNotifier.formatAlertTitle("LEFT", 0, 250, 1, WatchTurnPrefs.ARROW_ICON_ONLY, "Turn left"));
    assertEquals("50 m · TURN RIGHT!",
                 WatchTurnNotifier.formatAlertTitle("RIGHT", 0, 50, 2, WatchTurnPrefs.ARROW_ICON_ONLY, "TURN RIGHT!"));
    assertEquals("30 m · Destination",
                 WatchTurnNotifier.formatAlertTitle("ARRIVE", 0, 30, 1, WatchTurnPrefs.ARROW_ICON_ONLY, "Destination"));
    assertEquals("ARRIVING!",
                 WatchTurnNotifier.formatAlertTitle("ARRIVE", 0, 10, 2, WatchTurnPrefs.ARROW_ICON_ONLY, "ARRIVING!"));

    assertEquals("\u2B05\uFE0F 250 m · Turn left",
                 WatchTurnNotifier.formatAlertTitle("LEFT", 0, 250, 1, WatchTurnPrefs.ARROW_EMOJI, "Turn left"));
    assertEquals("<< 250 m · Turn left",
                 WatchTurnNotifier.formatAlertTitle("LEFT", 0, 250, 1, WatchTurnPrefs.ARROW_TEXT, "Turn left"));
    assertEquals(">> 50 m · TURN RIGHT!",
                 WatchTurnNotifier.formatAlertTitle("RIGHT", 0, 50, 2, WatchTurnPrefs.ARROW_TEXT, "TURN RIGHT!"));
    assertEquals("U-TURN 100 m · U-turn",
                 WatchTurnNotifier.formatAlertTitle("UTURN_LEFT", 0, 100, 1, WatchTurnPrefs.ARROW_TEXT, "U-turn"));
    assertEquals("\uD83D\uDD04 150 m · Exit 2",
                 WatchTurnNotifier.formatAlertTitle("ROUNDABOUT", 2, 150, 1, WatchTurnPrefs.ARROW_EMOJI, "Exit 2"));
    assertEquals("EXIT 2 50 m · EXIT 2 NOW!",
                 WatchTurnNotifier.formatAlertTitle("ROUNDABOUT", 2, 50, 2, WatchTurnPrefs.ARROW_TEXT, "EXIT 2 NOW!"));
    assertEquals("\uD83C\uDFC1 30 m · Destination",
                 WatchTurnNotifier.formatAlertTitle("ARRIVE", 0, 30, 1, WatchTurnPrefs.ARROW_EMOJI, "Destination"));
    assertEquals("\uD83C\uDFC1 ARRIVING!",
                 WatchTurnNotifier.formatAlertTitle("ARRIVE", 0, 10, 2, WatchTurnPrefs.ARROW_EMOJI, "ARRIVING!"));

    assertEquals("Jl. Asia Afrika · 1.2 km (3 min)",
                 WatchTurnNotifier.formatAlertBody("Jl. Asia Afrika", "1.2 km (3 min)", "Turn left"));
    assertEquals("Jl. Asia Afrika",
                 WatchTurnNotifier.formatAlertBody("Jl. Asia Afrika", "", "Turn left"));
    assertEquals("1.2 km (3 min)",
                 WatchTurnNotifier.formatAlertBody("", "1.2 km (3 min)", "Turn left"));
    assertEquals("Turn left",
                 WatchTurnNotifier.formatAlertBody("", "", "Turn left"));
  }

  @Test
  public void resetsStageAcrossConsecutiveIdenticalManeuvers()
  {
    WatchTurnNotifier.resetTestState();
    assertEquals(1, WatchTurnNotifier.evaluateStep("LEFT", 0, 240, "", WatchTurnPrefs.PRESET_250_50));
    assertEquals(0, WatchTurnNotifier.evaluateStep("STRAIGHT", 0, 500, "", WatchTurnPrefs.PRESET_250_50));
    assertEquals(1, WatchTurnNotifier.evaluateStep("LEFT", 0, 240, "", WatchTurnPrefs.PRESET_250_50));

    WatchTurnNotifier.resetTestState();
    assertEquals(2, WatchTurnNotifier.evaluateStep("RIGHT", 0, 15, "", WatchTurnPrefs.PRESET_250_50));
    assertEquals(1, WatchTurnNotifier.evaluateStep("RIGHT", 0, 180, "", WatchTurnPrefs.PRESET_250_50));
    assertEquals(0, WatchTurnNotifier.evaluateStep("RIGHT", 0, 500, "", WatchTurnPrefs.PRESET_250_50));
    WatchTurnNotifier.resetTestState();
  }
}
