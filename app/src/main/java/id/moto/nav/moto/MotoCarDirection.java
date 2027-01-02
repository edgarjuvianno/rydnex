package id.moto.nav.moto;

import androidx.annotation.DrawableRes;
import id.moto.nav.R;

/// Turn kinds the cockpit HUD draws; mapped from Ferrostar maneuver type + modifier.
enum MotoCarDirection
{
  NoTurn(R.drawable.ic_turn_straight),
  GoStraight(R.drawable.ic_turn_straight),
  TurnRight(R.drawable.ic_turn_right),
  TurnSharpRight(R.drawable.ic_turn_right_sharp),
  TurnSlightRight(R.drawable.ic_turn_right_slight),
  TurnLeft(R.drawable.ic_turn_left),
  TurnSharpLeft(R.drawable.ic_turn_left_sharp),
  TurnSlightLeft(R.drawable.ic_turn_left_slight),
  UTurnLeft(R.drawable.ic_turn_uleft),
  UTurnRight(R.drawable.ic_turn_uright),
  EnterRoundAbout(R.drawable.ic_turn_round),
  LeaveRoundAbout(R.drawable.ic_turn_round),
  StayOnRoundAbout(R.drawable.ic_turn_round),
  ReachedYourDestination(R.drawable.ic_turn_finish);

  @DrawableRes private final int mRes;

  MotoCarDirection(@DrawableRes int res)
  {
    mRes = res;
  }

  @DrawableRes
  int getTurnRes(int exitNum)
  {
    if (this == EnterRoundAbout || this == LeaveRoundAbout || this == StayOnRoundAbout)
    {
      switch (exitNum)
      {
      case 1: return R.drawable.ic_roundabout_exit_1;
      case 2: return R.drawable.ic_roundabout_exit_2;
      case 3: return R.drawable.ic_roundabout_exit_3;
      case 4: return R.drawable.ic_roundabout_exit_4;
      case 5: return R.drawable.ic_roundabout_exit_5;
      case 6: return R.drawable.ic_roundabout_exit_6;
      case 7: return R.drawable.ic_roundabout_exit_7;
      case 8: return R.drawable.ic_roundabout_exit_8;
      case 9: return R.drawable.ic_roundabout_exit_9;
      case 10: return R.drawable.ic_roundabout_exit_10;
      case 11: return R.drawable.ic_roundabout_exit_11;
      case 12: return R.drawable.ic_roundabout_exit_12;
      default: return R.drawable.ic_turn_round;
      }
    }
    return mRes;
  }

  /// Ferrostar ManeuverType + ManeuverModifier names (see NavSnapshot).
  static MotoCarDirection from(String type, String modifier)
  {
    String t = type == null ? "" : type;
    String mod = modifier == null ? "" : modifier;
    if ("ARRIVE".equals(t))
      return ReachedYourDestination;
    if ("NEW_NAME".equals(t) || "NOTIFICATION".equals(t))
      return GoStraight;
    if ("CONTINUE".equals(t)
        && (mod.isEmpty() || "STRAIGHT".equals(mod) || "SLIGHT_LEFT".equals(mod) || "SLIGHT_RIGHT".equals(mod)))
      return GoStraight;
    boolean round = "ROUNDABOUT".equals(t) || "ROTARY".equals(t) || "ROUNDABOUT_TURN".equals(t);
    if (round)
      return EnterRoundAbout;
    if ("EXIT_ROUNDABOUT".equals(t) || "EXIT_ROTARY".equals(t))
      return LeaveRoundAbout;
    switch (mod)
    {
    case "LEFT": return TurnLeft;
    case "RIGHT": return TurnRight;
    case "SHARP_LEFT": return TurnSharpLeft;
    case "SHARP_RIGHT": return TurnSharpRight;
    case "SLIGHT_LEFT": return TurnSlightLeft;
    case "SLIGHT_RIGHT": return TurnSlightRight;
    case "U_TURN": return UTurnLeft;
    case "STRAIGHT": return GoStraight;
    default: return NoTurn;
    }
  }
}
