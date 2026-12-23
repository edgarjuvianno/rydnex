package id.moto.nav.moto;

import androidx.annotation.NonNull;

interface MotoSearchListener
{
  void onResultsUpdate(@NonNull MotoSearchResult[] results, long timestamp);

  void onResultsEnd(long timestamp);
}
