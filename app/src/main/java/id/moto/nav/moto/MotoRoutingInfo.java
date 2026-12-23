package id.moto.nav.moto;

import androidx.annotation.Nullable;

/// Snapshot of the active route's progress (HUD + panels read this; filled from Ferrostar's NavSnapshot).
final class MotoRoutingInfo
{
  int totalTimeInSeconds;
  double completionPercent;
  MotoDistance distToTurn = new MotoDistance(0);
  MotoDistance distToTarget = new MotoDistance(0);
  @Nullable MotoCarDirection carDirection;
  int exitNum;
  @Nullable String nextStreet;
  double speedLimitMps;
}
