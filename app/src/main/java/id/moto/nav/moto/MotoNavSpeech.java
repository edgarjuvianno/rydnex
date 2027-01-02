package id.moto.nav.moto;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/// Rewrites raw Valhalla, Ferrostar, SharpBendScanner, and cockpit warning strings into conversational
/// Google-Maps-style English or Bahasa Indonesia, honoring the selected voice language and "Street names" toggle.
public final class MotoNavSpeech
{
  private static final String PREFS = "moto";
  private static final String KEY_ANNOUNCE_STREETS = "tts_announce_streets";

  private static final String DIST_NUM_PATTERN = "(?:less\\s+than\\s+\\d+|\\d+(?:\\.\\d+)?)";
  private static final String DIST_UNIT_PATTERN = "(kilometers?|kilometres?|km|meters?|metres?|m)";

  private static final Pattern SPLIT_THEN = Pattern.compile("(?i)\\.\\s+Then\\b,?\\s*");
  private static final Pattern LEADING_IN_DIST =
      Pattern.compile("(?i)^In\\s+(" + DIST_NUM_PATTERN + ")\\s+" + DIST_UNIT_PATTERN + ",\\s*(.+)$");
  private static final Pattern TRAILING_FOR_DIST =
      Pattern.compile("(?i)^(.+?)\\s+for\\s+(" + DIST_NUM_PATTERN + ")\\s+" + DIST_UNIT_PATTERN + "$");
  private static final Pattern INLINE_SUB_KM =
      Pattern.compile("(?i)\\b(0\\.\\d+)\\s+(?:kilometers?|kilometres?|km)\\b");
  private static final Pattern HAIRPIN_BEND =
      Pattern.compile("(?i)^Hairpin\\s+turn\\s+ahead\\s+to\\s+the\\s+(left|right)\\s+in\\s+(\\d+)\\s+meters?$");
  private static final Pattern SHARP_BEND =
      Pattern.compile("(?i)^Sharp\\s+turn\\s+ahead\\s+to\\s+the\\s+(left|right)\\s+in\\s+(\\d+)\\s+meters?$");
  private static final Pattern DEPART =
      Pattern.compile("(?i)^(?:Drive|Head|Bike|Ride|Walk|Start|Proceed)\\s+"
                      + "(?:north|south|east|west|northeast|northwest|southeast|southwest)(.*)$");
  private static final Pattern ROUNDABOUT_NUMBERED =
      Pattern.compile("(?i)^(?:Enter|At)\\s+(.+?)\\s*(?:,\\s*|\\s+and\\s+)take\\s+the\\s+(\\d+)(?:st|nd|rd|th)\\s+exit(.*)$");
  private static final Pattern ROUNDABOUT_UNNUMBERED =
      Pattern.compile("(?i)^(?:Enter|At)\\s+(.+?)\\s*(?:,\\s*|\\s+and\\s+)take\\s+the\\s+exit(.*)$");
  private static final Pattern EXIT_ROUNDABOUT =
      Pattern.compile("(?i)^Exit\\s+the\\s+roundabout(.*)$");

  // Arrival & pre-arrival (destination_verbal_alert) templates.
  private static final Pattern ARRIVED_DEST =
      Pattern.compile("(?i)^You\\s+(have\\s+arrived|will\\s+arrive)(?:\\s+at\\s+your\\s+destination)?(?:,\\s*on\\s+the\\s+(left|right))?$");
  private static final Pattern ARRIVED_NTH_DEST =
      Pattern.compile("(?i)^You\\s+(have\\s+arrived|will\\s+arrive)\\s+at\\s+your\\s+(\\d+)(?:st|nd|rd|th)\\s+destination$");
  private static final Pattern REACHED_WAYPOINT =
      Pattern.compile("(?i)^You\\s+(have\\s+reached|will\\s+reach)\\s+a\\s+waypoint$");
  private static final Pattern ARRIVED_NAMED =
      Pattern.compile("(?i)^You\\s+(have\\s+arrived|will\\s+arrive)\\s+at\\s+(.+)$");
  private static final Pattern DEST_ON_SIDE =
      Pattern.compile("(?i)^Your\\s+destination\\s+(is|will\\s+be)\\s+on\\s+the\\s+(left|right)$");
  private static final Pattern NTH_DEST_ON_SIDE =
      Pattern.compile("(?i)^Your\\s+(\\d+)(?:st|nd|rd|th)\\s+destination\\s+(is|will\\s+be)\\s+on\\s+the\\s+(left|right)$");
  private static final Pattern NAMED_ON_SIDE =
      Pattern.compile("(?i)^(.+?)\\s+(is|will\\s+be)\\s+on\\s+the\\s+(left|right)$");

  private static final Pattern BECOMES =
      Pattern.compile("^(.+?)\\s+becomes\\s+(.+)$");
  private static final Pattern FERRY =
      Pattern.compile("(?i)^(?:Take|Enter|Board)\\s+the\\s+ferry(.*)$");
  private static final Pattern TURN_TO_TAKE_RAMP =
      Pattern.compile("(?i)^(?:(Make\\s+a\\s+slight|Turn\\s+slightly|Slight|Make\\s+a\\s+sharp|Turn\\s+sharply|Sharp|Bear|Keep|Turn)\\s+)"
                      + "(left|right)\\s+to\\s+take\\s+the\\s+(?:((?!ramp\\b).+?)\\s+)?ramp(.*)$");
  private static final Pattern STRAIGHT_TO_TAKE_RAMP =
      Pattern.compile("(?i)^(?:Stay|Keep|Continue)\\s+straight\\s+to\\s+take\\s+the\\s+(?:((?!ramp\\b).+?)\\s+)?ramp(.*)$");
  private static final Pattern TAKE_EXIT_NUM =
      Pattern.compile("(?i)^Take\\s+exit\\s+([^\\s,]+)(?:\\s+on\\s+the\\s+(left|right))?(.*)$");
  private static final Pattern TAKE_THE_EXIT_OR_RAMP =
      Pattern.compile("(?i)^Take\\s+the\\s+(?:((?!ramp\\b|exit\\b).+?)\\s+)?(ramp|exit)(?:\\s+on\\s+the\\s+(left|right))?(.*)$");
  private static final Pattern MERGE =
      Pattern.compile("(?i)^Merge(?:\\s+(left|right))?(.*)$");
  private static final Pattern U_TURN =
      Pattern.compile("(?i)^Make\\s+a\\s+(?:(?:left|right)\\s+)?U-turn(.*)$");
  private static final Pattern KEEP_STRAIGHT_FORK =
      Pattern.compile("(?i)^(?:Keep|Stay|Bear)\\s+straight\\s+at\\s+the\\s+fork(.*)$");
  private static final Pattern KEEP_STRAIGHT =
      Pattern.compile("(?i)^(?:Keep|Stay)\\s+straight(.*)$");
  private static final Pattern KEEP_FORK =
      Pattern.compile("(?i)^(?:Bear|Keep)\\s+(left|right)\\s+at\\s+the\\s+fork(.*)$");
  private static final Pattern BEAR_KEEP =
      Pattern.compile("(?i)^(?:Bear|Keep)\\s+(left|right)(.*)$");
  private static final Pattern SLIGHT_TURN =
      Pattern.compile("(?i)^(?:Make\\s+a\\s+slight|Turn\\s+slightly|Slight)\\s+(left|right)(.*)$");
  private static final Pattern SHARP_TURN =
      Pattern.compile("(?i)^(?:Make\\s+a\\s+sharp|Turn\\s+sharply|Sharp)\\s+(left|right)(.*)$");
  private static final Pattern PLAIN_TURN =
      Pattern.compile("(?i)^Turn\\s+(left|right)(.*)$");
  private static final Pattern CONTINUE =
      Pattern.compile("(?i)^(?:Continue(?:\\s+straight)?|Stay)(.*)$");

  // Suffix helper patterns.
  private static final Pattern SUFFIX_ON_SIDE =
      Pattern.compile("(?i)^on\\s+the\\s+(left|right)\\b\\s*(.*)$");
  private static final Pattern SUFFIX_AT_STRUCT =
      Pattern.compile("(?i)^at\\s+the\\s+(fork|roundabout)\\b\\s*(.*)$");
  private static final Pattern SUFFIX_TO_TAKE_EXIT =
      Pattern.compile("(?i)^to\\s+take\\s+exit\\s+([^\\s,]+)\\s*(.*)$");
  private static final Pattern SUFFIX_TOWARD =
      Pattern.compile("(?i)^(.*?)\\s+towards?\\s+(.+)$");
  private static final Pattern SUFFIX_AT_CROSS_THEN =
      Pattern.compile("(?i)^at\\s+(.+?)\\s+(to\\s+stay\\s+on|onto|on|to\\s+take)\\s+(.+)$");

  // Secondary route-number suffixes like "Jl. Raya Padalarang/11" or "Jl. Soekarno-Hatta; 11".
  private static final Pattern ROUTE_REF_SUFFIX =
      Pattern.compile("(?:\\s*/\\s*(?:Nasional\\s+)?\\d+[A-Za-z]?\\b)+|(?:\\s*;\\s*.*)$");
  private static final Pattern TRAILING_ROMAN =
      Pattern.compile("(?<=\\S\\s)\\b(XX|XIX|XVIII|XVII|XVI|XV|XIV|XIII|XII|XI|X|IX|VIII|VII|VI|V|IV|III|II|I)"
                      + "(?=\\s*(?:$|(?i:Blok|Nomor|No\\.?|Raya|Timur|Barat|Utara|Selatan)\\b))(?!\\.)");
  private static final Pattern WORD_JUANDA =
      Pattern.compile("(?i)\\b(?:Dj|J)(?:oe|u)anda\\b");
  private static final Pattern WORD_OEMAR =
      Pattern.compile("(?i)\\bOemar\\b");
  private static final Pattern WORD_ROEM =
      Pattern.compile("(?i)\\bRoem\\b");
  private static final Pattern WORD_INITIAL_DJ =
      Pattern.compile("(?i)\\b(Dj)(?=[aiueo])");
  private static final Pattern WORD_INITIAL_TJ =
      Pattern.compile("(?i)\\b(Tj)(?=[aiueo])");
  private static final Pattern WORD_DUTCH_OE =
      Pattern.compile("(?i)\\b([SBMR])oe(?=[a-z]{2,})");
  private static final Pattern WORD_INITIAL_CI =
      Pattern.compile("\\b([Cc])i([a-zA-Z][a-zA-Z0-9]*)\\b");

  // Warning/banner unit & delay patterns.
  private static final Pattern BANNER_LIMIT_KMH =
      Pattern.compile("(?i)\\b(?:Limit|Batas)\\s+(\\d+)\\s*(?:km/h|km/jam|kilometers?\\s+per\\s+hour|kilometer\\s+per\\s+jam)\\b");
  private static final Pattern BANNER_DELAY =
      Pattern.compile("(?i)(?:\\+\\s*)?(\\d+)\\s*(?:min|minutes?|mnt|menit)\\s+(?:delay|tundaan)\\b");
  private static final Pattern BANNER_KM_AHEAD =
      Pattern.compile("(?i)\\b(\\d+(?:[.,]\\d+)?)\\s*km\\s+(?:ahead|di\\s+depan)\\b");
  private static final Pattern BANNER_M_AHEAD =
      Pattern.compile("(?i)\\b(\\d+)\\s*m\\s+(?:ahead|di\\s+depan)\\b");
  private static final Pattern BANNER_KM =
      Pattern.compile("(?i)\\b(\\d+(?:[.,]\\d+)?)\\s*km\\b(?![/a-zA-Z])");
  private static final Pattern BANNER_M =
      Pattern.compile("(?i)\\b(\\d+)\\s*m\\b(?![/a-zA-Z])");
  private static final Pattern BANNER_MIN =
      Pattern.compile("(?i)\\b(\\d+)\\s*(?:mnt|menit|min|minutes?)\\b");

  private static final Set<String> ENGLISH_CI_PREFIXES = new HashSet<>(Arrays.asList(
      "city", "cities", "citi", "circle", "circles", "cinema", "cinemas", "civic", "circuit", "circuits",
      "citrus", "citizen", "citizens", "citadel", "cider", "cigar", "cigarette", "cinnamon",
      "cipher", "civil", "civilian"));

  private static final Map<String, Integer> ROMAN_VALUES = new HashMap<>();

  static
  {
    String[] romans = {"I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X",
                       "XI", "XII", "XIII", "XIV", "XV", "XVI", "XVII", "XVIII", "XIX", "XX"};
    for (int i = 0; i < romans.length; i++)
      ROMAN_VALUES.put(romans[i], i + 1);
  }

  private MotoNavSpeech() {}

  public static boolean isIndonesianVoice(@Nullable Context context)
  {
    if (context != null)
    {
      MotoVoices.Voice voice = MotoVoices.selected(context);
      if (voice != null)
        return "id".equals(voice.code());
    }
    return MotoI18n.isIndonesian();
  }

  public static boolean shouldAnnounceStreets(@Nullable Context context)
  {
    if (context == null)
      return MotoConfig.TTS.getAnnounceStreets();
    return context.getApplicationContext()
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getBoolean(KEY_ANNOUNCE_STREETS, true);
  }

  @NonNull
  public static String format(@Nullable Context context, @NonNull String raw)
  {
    return format(raw, isIndonesianVoice(context), shouldAnnounceStreets(context));
  }

  @NonNull
  static String format(@NonNull String raw, boolean idLang, boolean announceStreets)
  {
    String trimmed = raw.trim();
    if (trimmed.isEmpty())
      return "";

    // Split compound Valhalla "<A>. Then <B>" instructions with a natural sentence breath pause.
    String[] parts = SPLIT_THEN.split(trimmed);
    if (parts.length > 1)
    {
      List<String> formattedParts = new ArrayList<>(parts.length);
      for (String part : parts)
      {
        String f = formatSingleClause(stripTrailingPeriod(part.trim()), idLang, announceStreets);
        if (!f.isEmpty())
          formattedParts.add(stripTrailingPeriod(f));
      }
      if (formattedParts.isEmpty())
        return "";
      StringBuilder sb = new StringBuilder(formattedParts.get(0));
      for (int i = 1; i < formattedParts.size(); i++)
      {
        String next = formattedParts.get(i);
        sb.append(idLang ? ". Lalu, " : ". Then, ")
          .append(idLang ? lowerFirstId(next) : lowerFirstEn(next));
      }
      return ensurePeriod(sb.toString());
    }

    String single = formatSingleClause(stripTrailingPeriod(trimmed), idLang, announceStreets);
    return single.isEmpty() ? "" : ensurePeriod(single);
  }

  @NonNull
  private static String formatSingleClause(@NonNull String clause, boolean idLang, boolean announceStreets)
  {
    if (clause.isEmpty())
      return "";

    // 1. System & scanner prompts.
    if (clause.equalsIgnoreCase("Rerouting"))
      return idLang ? "Mencari rute baru" : "Rerouting";
    if (clause.equalsIgnoreCase("Route recalculated"))
      return idLang ? "Rute baru ditemukan" : "New route found";

    Matcher hairpin = HAIRPIN_BEND.matcher(clause);
    if (hairpin.matches())
    {
      boolean right = "right".equalsIgnoreCase(hairpin.group(1));
      String meters = hairpin.group(2);
      return idLang
          ? "Hati-hati, tikungan balik tajam ke " + (right ? "kanan " : "kiri ") + meters + " meter lagi"
          : "Caution, hairpin turn to the " + (right ? "right" : "left") + " in " + meters + " meters";
    }

    Matcher bend = SHARP_BEND.matcher(clause);
    if (bend.matches())
    {
      boolean right = "right".equalsIgnoreCase(bend.group(1));
      String meters = bend.group(2);
      return idLang
          ? "Hati-hati, tikungan tajam ke " + (right ? "kanan " : "kiri ") + meters + " meter lagi"
          : "Caution, sharp " + (right ? "right" : "left") + " curve in " + meters + " meters";
    }

    // 2. Leading "In <distance>, <maneuver>".
    Matcher lead = LEADING_IN_DIST.matcher(clause);
    if (lead.matches())
    {
      String dist = formatDistance(lead.group(1), lead.group(2), idLang);
      String rest = formatSingleClause(stripTrailingPeriod(lead.group(3).trim()), idLang, announceStreets);
      if (rest.isEmpty())
        return "";
      rest = stripTrailingPeriod(rest);
      return idLang
          ? capitalizeFirst(dist) + " lagi, " + lowerFirstId(rest)
          : "In " + dist + ", " + lowerFirstEn(rest);
    }

    // 3. Trailing "... for <distance>".
    String trailingDist = null;
    String core = clause;
    Matcher trail = TRAILING_FOR_DIST.matcher(clause);
    if (trail.matches())
    {
      core = trail.group(1).trim();
      trailingDist = formatDistance(trail.group(2), trail.group(3), idLang);
    }

    String rewritten = rewriteManeuver(core, idLang, announceStreets);
    if (rewritten == null)
    {
      // Fallback (e.g. rider warning banners from MotoBar): normalize to voice language, expand units & street names.
      return cleanBannerOrFallback(clause, idLang);
    }
    if (rewritten.isEmpty())
      return "";
    if (trailingDist != null)
      rewritten = rewritten + (idLang ? " sejauh " : " for ") + trailingDist;
    return rewritten;
  }

  /// Returns rewritten maneuver string, "" when intentionally suppressed (e.g. "<A> becomes <B>" with streets off),
  /// or null when {@code core} is not a recognized navigation maneuver template.
  @Nullable
  private static String rewriteManeuver(@NonNull String core, boolean idLang, boolean announceStreets)
  {
    Matcher m;

    // 1. Arrival & pre-arrival (destination_verbal_alert) phrases.
    m = ARRIVED_DEST.matcher(core);
    if (m.matches())
    {
      boolean future = m.group(1).toLowerCase(Locale.ROOT).startsWith("will");
      String side = m.group(2);
      if (future)
      {
        if (side == null)
          return idLang ? "Anda akan tiba di tujuan" : "You'll arrive at your destination";
        boolean right = "right".equalsIgnoreCase(side);
        return idLang
            ? "Anda akan tiba di tujuan di sebelah " + (right ? "kanan" : "kiri")
            : "You'll arrive at your destination on the " + (right ? "right" : "left");
      }
      if (side == null)
        return idLang ? "Anda sudah sampai" : "You've arrived";
      boolean right = "right".equalsIgnoreCase(side);
      return idLang
          ? "Anda sudah sampai. Tujuan berada di sebelah " + (right ? "kanan" : "kiri")
          : "You've arrived. Your destination is on the " + (right ? "right" : "left");
    }

    m = ARRIVED_NTH_DEST.matcher(core);
    if (m.matches())
    {
      boolean future = m.group(1).toLowerCase(Locale.ROOT).startsWith("will");
      int nth = parsePositiveInt(m.group(2), 1);
      if (future)
        return idLang
            ? "Anda akan tiba di pemberhentian ke-" + nth
            : "You'll arrive at your " + ordinalEn(nth) + " stop";
      return idLang
          ? "Anda sudah sampai di pemberhentian ke-" + nth
          : "You've arrived at your " + ordinalEn(nth) + " stop";
    }

    m = REACHED_WAYPOINT.matcher(core);
    if (m.matches())
    {
      boolean future = m.group(1).toLowerCase(Locale.ROOT).startsWith("will");
      return future
          ? (idLang ? "Anda akan tiba di titik singgah" : "You'll reach your stop")
          : (idLang ? "Anda sudah sampai di titik singgah" : "You've reached your stop");
    }

    m = ARRIVED_NAMED.matcher(core);
    if (m.matches())
    {
      boolean future = m.group(1).toLowerCase(Locale.ROOT).startsWith("will");
      String destName = m.group(2).trim();
      if (!announceStreets || destName.isEmpty())
      {
        return future
            ? (idLang ? "Anda akan tiba di tujuan" : "You'll arrive at your destination")
            : (idLang ? "Anda sudah sampai" : "You've arrived");
      }
      String cleaned = cleanStreetName(destName, idLang);
      return future
          ? (idLang ? "Anda akan tiba di " + cleaned : "You'll arrive at " + cleaned)
          : (idLang ? "Anda sudah sampai di " + cleaned : "You've arrived at " + cleaned);
    }

    m = DEST_ON_SIDE.matcher(core);
    if (m.matches())
    {
      boolean future = m.group(1).toLowerCase(Locale.ROOT).startsWith("will");
      boolean right = "right".equalsIgnoreCase(m.group(2));
      if (future)
        return idLang
            ? "Tujuan Anda akan berada di sebelah " + (right ? "kanan" : "kiri")
            : "Your destination will be on the " + (right ? "right" : "left");
      return idLang
          ? "Tujuan Anda berada di sebelah " + (right ? "kanan" : "kiri")
          : "Your destination is on the " + (right ? "right" : "left");
    }

    m = NTH_DEST_ON_SIDE.matcher(core);
    if (m.matches())
    {
      int nth = parsePositiveInt(m.group(1), 1);
      boolean future = m.group(2).toLowerCase(Locale.ROOT).startsWith("will");
      boolean right = "right".equalsIgnoreCase(m.group(3));
      return idLang
          ? "Pemberhentian ke-" + nth + (future ? " akan berada" : " berada")
              + " di sebelah " + (right ? "kanan" : "kiri")
          : "Your " + ordinalEn(nth) + " stop " + (future ? "will be" : "is")
              + " on the " + (right ? "right" : "left");
    }

    // 2. Depart with compass bearing ("Drive northeast on X").
    m = DEPART.matcher(core);
    if (m.matches())
    {
      String tail = m.group(1) == null ? "" : m.group(1).trim();
      if (announceStreets && !tail.isEmpty())
      {
        if (tail.regionMatches(true, 0, "on ", 0, 3))
          tail = "onto " + tail.substring(3);
        String target = formatTargetSuffix(tail, idLang, true);
        return (idLang ? "Mulai" : "Head") + (idLang ? target.replaceFirst("^ ke ", " di ") : target);
      }
      return idLang ? "Mulai perjalanan" : "Head straight";
    }

    // 3. Roundabouts (numbered, unnumbered, enter, exit).
    if (core.equalsIgnoreCase("Enter the roundabout"))
      return idLang ? "Masuk ke bundaran" : "Enter the roundabout";

    m = ROUNDABOUT_NUMBERED.matcher(core);
    if (m.matches())
    {
      String rName = m.group(1).trim();
      int exitNum = parsePositiveInt(m.group(2), 1);
      boolean generic = rName.equalsIgnoreCase("the roundabout") || rName.equalsIgnoreCase("roundabout");
      String whereEn = (!generic && announceStreets) ? "At " + cleanStreetName(rName, false) : "At the roundabout";
      String whereId = (!generic && announceStreets) ? "Di " + cleanStreetName(rName, true) : "Di bundaran";
      String base = idLang
          ? whereId + ", ambil jalan keluar ke-" + exitNum
          : whereEn + ", take the " + ordinalEn(exitNum) + " exit";
      return base + formatTargetSuffix(m.group(3), idLang, announceStreets);
    }

    m = ROUNDABOUT_UNNUMBERED.matcher(core);
    if (m.matches())
    {
      String rName = m.group(1).trim();
      boolean generic = rName.equalsIgnoreCase("the roundabout") || rName.equalsIgnoreCase("roundabout");
      String whereEn = (!generic && announceStreets) ? "At " + cleanStreetName(rName, false) : "At the roundabout";
      String whereId = (!generic && announceStreets) ? "Di " + cleanStreetName(rName, true) : "Di bundaran";
      String base = idLang ? whereId + ", ambil jalan keluar" : whereEn + ", take the exit";
      return base + formatTargetSuffix(m.group(2), idLang, announceStreets);
    }

    m = EXIT_ROUNDABOUT.matcher(core);
    if (m.matches())
    {
      String base = idLang ? "Keluar dari bundaran" : "Exit the roundabout";
      return base + formatTargetSuffix(m.group(1), idLang, announceStreets);
    }

    // 4. Ferry ("Take the ferry...").
    m = FERRY.matcher(core);
    if (m.matches())
    {
      String base = idLang ? "Naik kapal feri" : "Take the ferry";
      return base + formatTargetSuffix(m.group(1), idLang, announceStreets);
    }

    // 5. Turn / Stay straight to take ramp ("Turn right to take the [X] ramp...", "Stay straight to take the [X] ramp...").
    m = TURN_TO_TAKE_RAMP.matcher(core);
    if (m.matches())
    {
      String kind = m.group(1).toLowerCase(Locale.ROOT);
      boolean right = "right".equalsIgnoreCase(m.group(2));
      String turnBase;
      if (kind.contains("slight"))
        turnBase = idLang ? "Agak belok " + (right ? "kanan" : "kiri") : "Slight " + (right ? "right" : "left");
      else if (kind.contains("sharp"))
        turnBase = idLang ? "Belok tajam ke " + (right ? "kanan" : "kiri") : "Sharp " + (right ? "right" : "left");
      else if (kind.startsWith("bear") || kind.startsWith("keep"))
        turnBase = idLang ? "Tetap di " + (right ? "kanan" : "kiri") : "Keep " + (right ? "right" : "left");
      else
        turnBase = idLang ? "Belok " + (right ? "kanan" : "kiri") : "Turn " + (right ? "right" : "left");
      return turnBase + formatToTakeRampClause(m.group(3), m.group(4), idLang, announceStreets);
    }

    m = STRAIGHT_TO_TAKE_RAMP.matcher(core);
    if (m.matches())
    {
      String base = idLang ? "Tetap lurus" : "Keep straight";
      return base + formatToTakeRampClause(m.group(1), m.group(2), idLang, announceStreets);
    }

    // 6. U-turns.
    m = U_TURN.matcher(core);
    if (m.matches())
      return (idLang ? "Putar balik" : "Make a U-turn") + formatTargetSuffix(m.group(1), idLang, announceStreets);

    // 7. Keep straight (at the fork / general) & left/right forks.
    m = KEEP_STRAIGHT_FORK.matcher(core);
    if (m.matches())
    {
      String base = idLang ? "Tetap lurus di percabangan" : "Keep straight at the fork";
      return base + formatTargetSuffix(m.group(1), idLang, announceStreets);
    }

    m = KEEP_FORK.matcher(core);
    if (m.matches())
    {
      boolean right = "right".equalsIgnoreCase(m.group(1));
      String base = idLang
          ? "Tetap di " + (right ? "kanan" : "kiri") + " di percabangan"
          : "Keep " + (right ? "right" : "left") + " at the fork";
      return base + formatTargetSuffix(m.group(2), idLang, announceStreets);
    }

    m = KEEP_STRAIGHT.matcher(core);
    if (m.matches())
    {
      String base = idLang ? "Tetap lurus" : "Keep straight";
      return base + formatTargetSuffix(m.group(1), idLang, announceStreets);
    }

    // 8. Bear / Keep left or right.
    m = BEAR_KEEP.matcher(core);
    if (m.matches())
    {
      boolean right = "right".equalsIgnoreCase(m.group(1));
      String base = idLang ? "Tetap di " + (right ? "kanan" : "kiri") : "Keep " + (right ? "right" : "left");
      return base + formatTargetSuffix(m.group(2), idLang, announceStreets);
    }

    // 9. Slight / Sharp / Plain turns.
    m = SLIGHT_TURN.matcher(core);
    if (m.matches())
    {
      boolean right = "right".equalsIgnoreCase(m.group(1));
      String base = idLang ? "Agak belok " + (right ? "kanan" : "kiri") : "Slight " + (right ? "right" : "left");
      return base + formatTargetSuffix(m.group(2), idLang, announceStreets);
    }

    m = SHARP_TURN.matcher(core);
    if (m.matches())
    {
      boolean right = "right".equalsIgnoreCase(m.group(1));
      String base = idLang
          ? "Belok tajam ke " + (right ? "kanan" : "kiri")
          : "Sharp " + (right ? "right" : "left");
      return base + formatTargetSuffix(m.group(2), idLang, announceStreets);
    }

    m = PLAIN_TURN.matcher(core);
    if (m.matches())
    {
      boolean right = "right".equalsIgnoreCase(m.group(1));
      String base = idLang ? "Belok " + (right ? "kanan" : "kiri") : "Turn " + (right ? "right" : "left");
      return base + formatTargetSuffix(m.group(2), idLang, announceStreets);
    }

    // 10. Numbered highway exit ("Take exit 14B on the left onto X").
    m = TAKE_EXIT_NUM.matcher(core);
    if (m.matches())
    {
      String num = m.group(1);
      String side = m.group(2);
      String base = idLang ? "Ambil pintu keluar " + num : "Take exit " + num;
      if (side != null)
      {
        boolean right = "right".equalsIgnoreCase(side);
        base += idLang ? " di sebelah " + (right ? "kanan" : "kiri") : " on the " + (right ? "right" : "left");
      }
      return base + formatTargetSuffix(m.group(3), idLang, announceStreets);
    }

    // 11. Named or unnamed ramp / exit ("Take the [Pasteur|left|right] exit/ramp [on the left/right]...").
    m = TAKE_THE_EXIT_OR_RAMP.matcher(core);
    if (m.matches())
    {
      String qualifier = m.group(1) == null ? null : m.group(1).trim();
      boolean isRamp = "ramp".equalsIgnoreCase(m.group(2));
      String trailingSide = m.group(3);

      String dirQual = null;
      String namedQual = null;
      if (qualifier != null && !qualifier.isEmpty())
      {
        if ("left".equalsIgnoreCase(qualifier) || "right".equalsIgnoreCase(qualifier))
          dirQual = qualifier;
        else
          namedQual = qualifier;
      }

      String base;
      if (namedQual != null && announceStreets)
      {
        String cleaned = cleanStreetName(namedQual, idLang);
        base = idLang
            ? (isRamp ? "Masuk jalur akses " : "Ambil pintu keluar ") + cleaned
            : "Take the " + cleaned + (isRamp ? " ramp" : " exit");
      }
      else if (dirQual != null && trailingSide == null)
      {
        boolean right = "right".equalsIgnoreCase(dirQual);
        base = idLang
            ? (isRamp ? "Masuk jalur akses sebelah " : "Ambil jalan keluar sebelah ") + (right ? "kanan" : "kiri")
            : "Take the " + (right ? "right" : "left") + (isRamp ? " ramp" : " exit");
      }
      else
      {
        base = idLang
            ? (isRamp ? "Masuk jalur akses" : "Ambil jalan keluar")
            : (isRamp ? "Take the ramp" : "Take the exit");
      }

      if (trailingSide != null)
      {
        boolean right = "right".equalsIgnoreCase(trailingSide);
        base += idLang ? " di sebelah " + (right ? "kanan" : "kiri") : " on the " + (right ? "right" : "left");
      }
      return base + formatTargetSuffix(m.group(4), idLang, announceStreets);
    }

    // 12. Merge.
    m = MERGE.matcher(core);
    if (m.matches())
    {
      String dir = m.group(1);
      String base = idLang ? "Bergabung ke jalur" : "Merge";
      if (dir != null)
      {
        boolean right = "right".equalsIgnoreCase(dir);
        base += idLang ? (right ? " kanan" : " kiri") : (right ? " right" : " left");
      }
      return base + formatTargetSuffix(m.group(2), idLang, announceStreets);
    }

    // 13. Continue / Stay.
    m = CONTINUE.matcher(core);
    if (m.matches())
    {
      String tail = m.group(1) == null ? "" : m.group(1).trim();
      String tailLower = tail.toLowerCase(Locale.ROOT);
      if (tail.isEmpty() || tailLower.startsWith("onto ") || tailLower.startsWith("on ")
          || tailLower.startsWith("to stay on ") || tailLower.startsWith("to take ")
          || tailLower.startsWith("toward ") || tailLower.startsWith("towards "))
      {
        String base = idLang ? "Lurus terus" : (core.toLowerCase(Locale.ROOT).startsWith("continue straight")
                                                    ? "Continue straight"
                                                    : "Continue");
        return base + formatTargetSuffix(m.group(1), idLang, announceStreets);
      }
    }

    // 14. Road name change ("<A> becomes <B>").
    m = BECOMES.matcher(core);
    if (m.matches())
    {
      if (!announceStreets)
        return "";
      String targetStreet = cleanStreetName(m.group(2).trim(), idLang);
      return idLang ? "Lurus terus ke " + targetStreet : "Continue onto " + targetStreet;
    }

    // 15. Named destination on the left/right ("<DEST_NAME> is/will be on the left/right").
    m = NAMED_ON_SIDE.matcher(core);
    if (m.matches())
    {
      String destName = m.group(1).trim();
      boolean future = m.group(2).toLowerCase(Locale.ROOT).startsWith("will");
      boolean right = "right".equalsIgnoreCase(m.group(3));
      if (!announceStreets || destName.isEmpty())
      {
        return idLang
            ? "Tujuan Anda " + (future ? "akan berada" : "berada") + " di sebelah " + (right ? "kanan" : "kiri")
            : "Your destination " + (future ? "will be" : "is") + " on the " + (right ? "right" : "left");
      }
      String cleaned = cleanStreetName(destName, idLang);
      return idLang
          ? cleaned + (future ? " akan berada" : " berada") + " di sebelah " + (right ? "kanan" : "kiri")
          : cleaned + (future ? " will be" : " is") + " on the " + (right ? "right" : "left");
    }

    return null;
  }

  @NonNull
  private static String formatToTakeRampClause(@Nullable String rawRampName, @Nullable String rawTail,
                                               boolean idLang, boolean announceStreets)
  {
    String rampName = rawRampName == null ? "" : rawRampName.trim();
    String rampClause;
    if ("left".equalsIgnoreCase(rampName) || "right".equalsIgnoreCase(rampName))
    {
      boolean right = "right".equalsIgnoreCase(rampName);
      rampClause = idLang
          ? " untuk masuk jalur akses sebelah " + (right ? "kanan" : "kiri")
          : " to take the " + (right ? "right" : "left") + " ramp";
    }
    else if (!rampName.isEmpty() && announceStreets)
    {
      String cleaned = cleanStreetName(rampName, idLang);
      rampClause = idLang ? " untuk masuk jalur akses " + cleaned : " to take the " + cleaned + " ramp";
    }
    else
    {
      rampClause = idLang ? " untuk masuk jalur akses" : " to take the ramp";
    }
    return rampClause + formatTargetSuffix(rawTail, idLang, announceStreets);
  }

  /// Formats trailing target qualifiers ("onto X", "on X", "to stay on X", "to take exit N", "to take X",
  /// "toward Y", "at X [onto/to stay on Y]"), preserving structural/exit cues when streets are off.
  @NonNull
  private static String formatTargetSuffix(@Nullable String rawTail, boolean idLang, boolean announceStreets)
  {
    if (rawTail == null)
      return "";
    String tail = rawTail.trim();
    if (tail.isEmpty())
      return "";

    StringBuilder prefixKeep = new StringBuilder();
    Matcher sidePrefix = SUFFIX_ON_SIDE.matcher(tail);
    if (sidePrefix.matches())
    {
      boolean right = "right".equalsIgnoreCase(sidePrefix.group(1));
      prefixKeep.append(idLang ? " di sebelah " + (right ? "kanan" : "kiri")
                               : " on the " + (right ? "right" : "left"));
      tail = sidePrefix.group(2).trim();
    }
    else
    {
      Matcher structPrefix = SUFFIX_AT_STRUCT.matcher(tail);
      if (structPrefix.matches())
      {
        boolean fork = "fork".equalsIgnoreCase(structPrefix.group(1));
        prefixKeep.append(idLang
                              ? (fork ? " di percabangan" : " di bundaran")
                              : (fork ? " at the fork" : " at the roundabout"));
        tail = structPrefix.group(2).trim();
      }
    }

    // Preserve numbered exit cues ("to take exit 14B...") even when street names are disabled.
    Matcher takeExit = SUFFIX_TO_TAKE_EXIT.matcher(tail);
    if (takeExit.matches())
    {
      String exitNum = takeExit.group(1);
      prefixKeep.append(idLang ? " untuk keluar di pintu " + exitNum : " to take exit " + exitNum);
      tail = takeExit.group(2).trim();
    }

    if (!announceStreets || tail.isEmpty())
      return prefixKeep.toString();

    // Extract optional trailing "toward(s) <dest>".
    String towardPart = null;
    Matcher towardMatcher = SUFFIX_TOWARD.matcher(tail);
    if (towardMatcher.matches())
    {
      tail = towardMatcher.group(1).trim();
      towardPart = cleanStreetName(towardMatcher.group(2).trim(), idLang);
    }
    else if (tail.regionMatches(true, 0, "toward ", 0, 7))
    {
      towardPart = cleanStreetName(tail.substring(7).trim(), idLang);
      tail = "";
    }
    else if (tail.regionMatches(true, 0, "towards ", 0, 8))
    {
      towardPart = cleanStreetName(tail.substring(8).trim(), idLang);
      tail = "";
    }

    StringBuilder out = new StringBuilder(prefixKeep);
    if (!tail.isEmpty())
    {
      // Compound "at <CROSS> (onto|to stay on|on|to take) <STREET>" (e.g. U-turns or named intersections).
      Matcher atCross = SUFFIX_AT_CROSS_THEN.matcher(tail);
      if (atCross.matches())
      {
        String cross = cleanStreetName(atCross.group(1).trim(), idLang);
        String prep = atCross.group(2).toLowerCase(Locale.ROOT);
        String street = cleanStreetName(atCross.group(3).trim(), idLang);
        out.append(idLang ? " di " : " at ").append(cross);
        if (prep.startsWith("to stay"))
          out.append(idLang ? " mengikuti " : " to stay on ").append(street);
        else if (prep.equals("on"))
          out.append(idLang ? " di " : " on ").append(street);
        else
          out.append(idLang ? " ke " : " onto ").append(street);
      }
      else if (tail.regionMatches(true, 0, "to stay on ", 0, 11))
      {
        String s = cleanStreetName(tail.substring(11).trim(), idLang);
        out.append(idLang ? " mengikuti " : " to stay on ").append(s);
      }
      else if (tail.regionMatches(true, 0, "to take ", 0, 8))
      {
        String s = cleanStreetName(tail.substring(8).trim(), idLang);
        out.append(idLang ? " ke " : " to take ").append(s);
      }
      else if (tail.regionMatches(true, 0, "onto ", 0, 5))
      {
        String s = cleanStreetName(tail.substring(5).trim(), idLang);
        out.append(idLang ? " ke " : " onto ").append(s);
      }
      else if (tail.regionMatches(true, 0, "on ", 0, 3))
      {
        String s = cleanStreetName(tail.substring(3).trim(), idLang);
        out.append(idLang ? " di " : " on ").append(s);
      }
      else if (tail.regionMatches(true, 0, "at ", 0, 3))
      {
        String s = cleanStreetName(tail.substring(3).trim(), idLang);
        out.append(idLang ? " di " : " at ").append(s);
      }
      else
      {
        out.append(" ").append(cleanStreetName(tail, idLang));
      }
    }
    if (towardPart != null && !towardPart.isEmpty())
      out.append(idLang ? " ke arah " : " toward ").append(towardPart);
    return out.toString();
  }

  @NonNull
  static String cleanStreetName(@NonNull String rawName, boolean idLang)
  {
    String s = rawName.trim();
    if (s.isEmpty())
      return s;

    // Strip secondary "/11" or "; 11" OSM route-number suffixes, then turn remaining alias slashes into pauses.
    s = ROUTE_REF_SUFFIX.matcher(s).replaceAll("").trim();
    s = s.replaceAll("\\s*/\\s*", ", ");

    // Expand Indonesian road & honorific abbreviations (order matters: K.H. before H., Drs. before Dr., Hj. before H.).
    s = s.replaceAll("(?i)\\b(?:Jln|Jl)\\.?(?=\\s|$|,)", "Jalan");
    s = s.replaceAll("(?i)\\bGg\\.?(?=\\s|$|,)", "Gang");
    s = s.replaceAll("(?i)\\bK\\.?\\s*H\\.(?=\\s|$|,)", "Kiai Haji");
    s = s.replaceAll("(?i)\\bKH(?=\\s+[A-Z])", "Kiai Haji");
    s = s.replaceAll("(?i)\\bDrs\\.(?=\\s|$|,)", "Doktorandus");
    s = s.replaceAll("(?i)\\bDr\\.(?=\\s|$|,)", "Dokter");
    s = s.replaceAll("(?i)\\bProf\\.(?=\\s|$|,)", "Profesor");
    s = s.replaceAll("(?i)\\bIr\\.(?=\\s|$|,)", "Insinyur");
    s = s.replaceAll("(?i)\\bHj\\.(?=\\s|$|,)", "Hajah");
    s = s.replaceAll("(?i)\\bH\\.(?=\\s|$|,)", "Haji");
    s = s.replaceAll("(?i)\\bLetjen\\.?(?=\\s|$|,)", "Letnan Jenderal");
    s = s.replaceAll("(?i)\\bMayjen\\.?(?=\\s|$|,)", "Mayor Jenderal");
    s = s.replaceAll("(?i)\\bBrigjen\\.?(?=\\s|$|,)", "Brigadir Jenderal");
    s = s.replaceAll("(?i)\\bJend\\.?(?=\\s|$|,)", "Jenderal");
    s = s.replaceAll("(?i)\\bKp\\.(?=\\s|$|,)", "Kampung");
    s = s.replaceAll("(?i)\\bKomp\\.(?=\\s|$|,)", "Kompleks");
    s = s.replaceAll("(?i)\\bPerum\\.(?=\\s|$|,)", "Perumahan");
    s = s.replaceAll("(?i)\\bNo\\.?(?=\\s*\\d)", idLang ? "Nomor " : "Number ");

    // Convert trailing Roman numerals I..XX -> 1..20 (guarded by preceding non-space + space).
    Matcher rm = TRAILING_ROMAN.matcher(s);
    if (rm.find())
    {
      StringBuffer sb = new StringBuffer();
      do
      {
        Integer val = ROMAN_VALUES.get(rm.group(1));
        rm.appendReplacement(sb, val != null ? String.valueOf(val) : rm.group(1));
      } while (rm.find());
      rm.appendTail(sb);
      s = sb.toString();
    }

    // For English voices, respell Indonesian proper-name orthography so espeak-ng en_dict pronounces them naturally.
    if (!idLang)
      s = respellIndonesianForEnglish(s);

    return s.replaceAll("\\s{2,}", " ").trim();
  }

  @NonNull
  private static String respellIndonesianForEnglish(@NonNull String s)
  {
    // 1. Prevent Spanish "Hwanda" in en_dict for Juanda / Djuanda.
    s = WORD_JUANDA.matcher(s).replaceAll("Joo-anda");

    // 2. Old Dutch-Indonesian proper-name spellings (Oemar, Roem, Dj-, Tj-, Soe-/Boe-/Moe-/Roe-).
    s = WORD_OEMAR.matcher(s).replaceAll("Umar");
    s = WORD_ROEM.matcher(s).replaceAll("Rum");

    Matcher djm = WORD_INITIAL_DJ.matcher(s);
    if (djm.find())
    {
      StringBuffer sb = new StringBuffer();
      do
      {
        djm.appendReplacement(sb, Character.isUpperCase(djm.group(1).charAt(0)) ? "J" : "j");
      } while (djm.find());
      djm.appendTail(sb);
      s = sb.toString();
    }

    Matcher tjm = WORD_INITIAL_TJ.matcher(s);
    if (tjm.find())
    {
      StringBuffer sb = new StringBuffer();
      do
      {
        tjm.appendReplacement(sb, Character.isUpperCase(tjm.group(1).charAt(0)) ? "Ch" : "ch");
      } while (tjm.find());
      tjm.appendTail(sb);
      s = sb.toString();
    }

    s = WORD_DUTCH_OE.matcher(s).replaceAll("$1u");

    // 3. Word-initial Indonesian "Ci-" -> "Chi-" (excluding English City/Citi/Circle/Cinema/...).
    Matcher cm = WORD_INITIAL_CI.matcher(s);
    if (!cm.find())
      return s;
    StringBuffer sb = new StringBuffer();
    do
    {
      String fullWordLower = ("ci" + cm.group(2)).toLowerCase(Locale.ROOT);
      boolean englishWord = false;
      for (String ex : ENGLISH_CI_PREFIXES)
      {
        if (fullWordLower.equals(ex) || fullWordLower.startsWith(ex))
        {
          englishWord = true;
          break;
        }
      }
      if (englishWord)
      {
        cm.appendReplacement(sb, Matcher.quoteReplacement(cm.group(0)));
      }
      else
      {
        String prefix = Character.isUpperCase(cm.group(1).charAt(0)) ? "Chi" : "chi";
        cm.appendReplacement(sb, Matcher.quoteReplacement(prefix + cm.group(2)));
      }
    } while (cm.find());
    cm.appendTail(sb);
    return sb.toString();
  }

  @NonNull
  private static String cleanBannerOrFallback(@NonNull String text, boolean idLang)
  {
    String s = text.replace(" · ", ", ").replace(" — ", ", ").replace("—", ", ");

    // 1. Normalize MotoBar rider warning phrases to match the active voice language (EN <-> ID).
    s = normalizeWarningPhrases(s, idLang);

    // 2. Expand ~N, speed limits, "+N min delay", "<N> km/m ahead", and standalone units.
    s = s.replaceAll("~(\\d)", (idLang ? "sekitar " : "about ") + "$1");

    Matcher limitM = BANNER_LIMIT_KMH.matcher(s);
    if (limitM.find())
    {
      s = limitM.replaceAll(idLang ? "Batas $1 kilometer per jam" : "Limit $1 kilometers per hour");
    }

    s = s.replaceAll("(?i)\\bkm/h\\b", idLang ? "kilometer per jam" : "kilometers per hour");
    s = s.replaceAll("(?i)\\bkm/jam\\b", idLang ? "kilometer per jam" : "kilometers per hour");

    Matcher delayM = BANNER_DELAY.matcher(s);
    if (delayM.find())
    {
      StringBuffer sb = new StringBuffer();
      do
      {
        int mins = parsePositiveInt(delayM.group(1), 1);
        String rep = idLang ? "tundaan " + mins + " menit"
                            : mins + (mins == 1 ? " minute delay" : " minutes delay");
        delayM.appendReplacement(sb, Matcher.quoteReplacement(rep));
      } while (delayM.find());
      delayM.appendTail(sb);
      s = sb.toString();
    }

    // Strip leading '+' before numbers (e.g. "+5").
    s = s.replaceAll("(?<=^|[\\s,])\\+(\\d+)", "$1");

    // Convert "<N> km ahead / di depan" and "<N> m ahead / di depan".
    Matcher kmAhead = BANNER_KM_AHEAD.matcher(s);
    if (kmAhead.find())
    {
      StringBuffer sb = new StringBuffer();
      do
      {
        String numDot = kmAhead.group(1).replace(',', '.');
        String dist = formatDistance(numDot, "kilometers", idLang) + (idLang ? " di depan" : " ahead");
        kmAhead.appendReplacement(sb, Matcher.quoteReplacement(dist));
      } while (kmAhead.find());
      kmAhead.appendTail(sb);
      s = sb.toString();
    }

    Matcher mAhead = BANNER_M_AHEAD.matcher(s);
    if (mAhead.find())
    {
      StringBuffer sb = new StringBuffer();
      do
      {
        String dist = formatDistance(mAhead.group(1), "meters", idLang) + (idLang ? " di depan" : " ahead");
        mAhead.appendReplacement(sb, Matcher.quoteReplacement(dist));
      } while (mAhead.find());
      mAhead.appendTail(sb);
      s = sb.toString();
    }

    // Convert inline "0.X kilometers".
    Matcher subKm = INLINE_SUB_KM.matcher(s);
    if (subKm.find())
    {
      StringBuffer sb = new StringBuffer();
      do
      {
        subKm.appendReplacement(sb, Matcher.quoteReplacement(formatDistance(subKm.group(1), "kilometers", idLang)));
      } while (subKm.find());
      subKm.appendTail(sb);
      s = sb.toString();
    }

    // Expand standalone "<N> km", "<N> m", and "<N> min/mnt/menit".
    Matcher kmM = BANNER_KM.matcher(s);
    if (kmM.find())
    {
      StringBuffer sb = new StringBuffer();
      do
      {
        String numDot = kmM.group(1).replace(',', '.');
        kmM.appendReplacement(sb, Matcher.quoteReplacement(formatDistance(numDot, "kilometers", idLang)));
      } while (kmM.find());
      kmM.appendTail(sb);
      s = sb.toString();
    }

    Matcher meterM = BANNER_M.matcher(s);
    if (meterM.find())
    {
      StringBuffer sb = new StringBuffer();
      do
      {
        meterM.appendReplacement(sb, Matcher.quoteReplacement(formatDistance(meterM.group(1), "meters", idLang)));
      } while (meterM.find());
      meterM.appendTail(sb);
      s = sb.toString();
    }

    Matcher minM = BANNER_MIN.matcher(s);
    if (minM.find())
    {
      StringBuffer sb = new StringBuffer();
      do
      {
        int mins = parsePositiveInt(minM.group(1), 1);
        String rep = idLang ? mins + " menit" : mins + (mins == 1 ? " minute" : " minutes");
        minM.appendReplacement(sb, Matcher.quoteReplacement(rep));
      } while (minM.find());
      minM.appendTail(sb);
      s = sb.toString();
    }

    if (idLang)
    {
      s = s.replaceAll("(?i)\\bahead\\b", "di depan");
      s = s.replaceAll("(?i)\\bdelay\\b", "tundaan");
    }
    else
    {
      s = s.replaceAll("(?i)\\bdi\\s+depan\\b", "ahead");
      s = s.replaceAll("(?i)\\btundaan\\b", "delay");
    }

    return cleanStreetName(s, idLang);
  }

  @NonNull
  private static String normalizeWarningPhrases(@NonNull String s, boolean idLang)
  {
    if (idLang)
    {
      s = s.replaceAll("(?i)TomTom reports this road is closed ahead,?\\s*slow down and watch for barriers",
                       "TomTom melaporkan jalan ditutup di depan, pelankan laju dan awasi pembatas jalan");
      s = s.replaceAll("(?i)You have been (?:riding|driving) a while\\.\\s*Time for a rest break\\.?",
                       "Anda sudah berkendara cukup lama. Saatnya istirahat sebentar");
      s = s.replaceAll("(?i)Sudah riding cukup lama\\.\\s*Saatnya istirahat sebentar\\.?",
                       "Anda sudah berkendara cukup lama. Saatnya istirahat sebentar");
      s = s.replaceAll("(?i)\\bTime for a rest\\b", "Saatnya istirahat");
      s = s.replaceAll("(?i)\\bOver the speed limit\\b", "Melewati batas kecepatan");
      s = s.replaceAll("(?i)\\b(?:Sharp curve ahead|Kurva tajam di depan)\\b", "Tikungan tajam di depan");
      s = s.replaceAll("(?i)Sunset in (?:~|about )?(\\d+) minutes", "Matahari terbenam sekitar $1 menit lagi");
      s = s.replaceAll("(?i)Prepare clear visor or plan a rest stop",
                       "Siapkan visor bening atau rencanakan titik istirahat");
      s = s.replaceAll("(?i)Check headlights or plan a rest stop",
                       "Periksa lampu utama atau rencanakan titik istirahat");
      s = s.replaceAll("(?i)\\bRoad closed ahead\\b", "Jalan ditutup di depan");
      s = s.replaceAll("(?i)\\bAccident ahead\\b", "Kecelakaan di depan");
      s = s.replaceAll("(?i)\\bLane closed ahead\\b", "Lajur ditutup di depan");
      s = s.replaceAll("(?i)\\bRoad\\s*works ahead\\b", "Ada pekerjaan jalan di depan");
      s = s.replaceAll("(?i)\\bHeavy traffic ahead\\b", "Macet parah di depan");
      s = s.replaceAll("(?i)\\b(?:Traffic jam ahead|Traffic delay ahead)\\b", "Macet di depan");
      s = s.replaceAll("(?i)\\bTraffic ahead\\b", "Ada gangguan lalu lintas di depan");
      s = s.replaceAll("(?i)\\b(?:Traffic data|Data traffic)\\b", "Info lalu lintas");
    }
    else
    {
      s = s.replaceAll("(?i)TomTom melaporkan jalan ditutup di depan,?\\s*pelankan laju dan awasi pembatas jalan",
                       "TomTom reports this road is closed ahead, slow down and watch for barriers");
      s = s.replaceAll("(?i)Sudah riding cukup lama\\.\\s*Saatnya istirahat sebentar\\.?",
                       "You have been riding a while. Time for a rest break");
      s = s.replaceAll("(?i)\\bSaatnya istirahat\\b", "Time for a rest");
      s = s.replaceAll("(?i)\\bMelewati batas kecepatan\\b", "Over the speed limit");
      s = s.replaceAll("(?i)\\b(?:Kurva tajam di depan|Tikungan tajam di depan)\\b", "Sharp curve ahead");
      s = s.replaceAll("(?i)Matahari terbenam (?:~|sekitar )?(\\d+) menit lagi", "Sunset in about $1 minutes");
      s = s.replaceAll("(?i)Siapkan visor bening atau (?:rencanakan )?titik istirahat",
                       "Prepare clear visor or plan a rest stop");
      s = s.replaceAll("(?i)Periksa lampu utama atau rencanakan titik istirahat",
                       "Check headlights or plan a rest stop");
      s = s.replaceAll("(?i)\\bJalan ditutup di depan\\b", "Road closed ahead");
      s = s.replaceAll("(?i)\\bKecelakaan di depan\\b", "Accident ahead");
      s = s.replaceAll("(?i)\\bLajur ditutup di depan\\b", "Lane closed ahead");
      s = s.replaceAll("(?i)\\bAda pekerjaan jalan di depan\\b", "Road works ahead");
      s = s.replaceAll("(?i)\\bMacet parah di depan\\b", "Heavy traffic ahead");
      s = s.replaceAll("(?i)\\bMacet di depan\\b", "Traffic jam ahead");
      s = s.replaceAll("(?i)\\bAda gangguan lalu lintas di depan\\b", "Traffic ahead");
      s = s.replaceAll("(?i)\\bData traffic\\b", "Traffic alert");
    }
    return s;
  }

  @NonNull
  private static String formatDistance(@NonNull String numStr, @NonNull String unitRaw, boolean idLang)
  {
    String cleanNum = numStr.trim().toLowerCase(Locale.ROOT);
    if (cleanNum.startsWith("less than"))
    {
      String digits = cleanNum.replaceFirst("^less\\s+than\\s+", "").trim();
      int val = parsePositiveInt(digits, 10);
      String u = unitRaw.toLowerCase(Locale.ROOT);
      if (u.startsWith("k"))
        return idLang ? "kurang dari " + val + " kilometer"
                      : "less than " + val + (val == 1 ? " kilometer" : " kilometers");
      return idLang ? "kurang dari " + val + " meter"
                    : "less than " + val + (val == 1 ? " meter" : " meters");
    }

    double val;
    try
    {
      val = Double.parseDouble(cleanNum);
    }
    catch (NumberFormatException e)
    {
      return numStr + " " + unitRaw;
    }
    String u = unitRaw.toLowerCase(Locale.ROOT);
    boolean isKm = u.startsWith("k");
    if (isKm && val < 1.0)
    {
      long meters = Math.max(10L, Math.round((val * 1000.0) / 10.0) * 10L);
      return idLang ? meters + " meter" : meters + " meters";
    }
    if (isKm)
    {
      long whole = Math.round(val);
      if (Math.abs(val - whole) < 0.05)
      {
        if (idLang)
          return whole + " kilometer";
        return whole == 1L ? "1 kilometer" : whole + " kilometers";
      }
      String formatted = String.format(Locale.US, "%.1f", val);
      return idLang ? formatted.replace('.', ',') + " kilometer" : formatted + " kilometers";
    }
    long meters = Math.round(val);
    if (idLang)
      return meters + " meter";
    return meters == 1L ? "1 meter" : meters + " meters";
  }

  @NonNull
  private static String ordinalEn(int n)
  {
    int mod100 = n % 100;
    if (mod100 >= 11 && mod100 <= 13)
      return n + "th";
    return switch (n % 10)
    {
      case 1 -> n + "st";
      case 2 -> n + "nd";
      case 3 -> n + "rd";
      default -> n + "th";
    };
  }

  private static int parsePositiveInt(@Nullable String s, int fallback)
  {
    if (s == null)
      return fallback;
    try
    {
      return Math.max(1, Integer.parseInt(s));
    }
    catch (NumberFormatException e)
    {
      return fallback;
    }
  }

  @NonNull
  private static String capitalizeFirst(@NonNull String s)
  {
    if (s.isEmpty() || !Character.isLowerCase(s.charAt(0)))
      return s;
    return Character.toUpperCase(s.charAt(0)) + s.substring(1);
  }

  @NonNull
  private static String lowerFirstEn(@NonNull String s)
  {
    if (s.length() > 1 && Character.isUpperCase(s.charAt(0))
        && (Character.isLowerCase(s.charAt(1)) || s.charAt(1) == '\'' || s.charAt(1) == ' '))
      return Character.toLowerCase(s.charAt(0)) + s.substring(1);
    return s;
  }

  @NonNull
  private static String lowerFirstId(@NonNull String s)
  {
    if (s.startsWith("Anda ") || s.equals("Anda"))
      return s;
    return lowerFirstEn(s);
  }

  @NonNull
  private static String stripTrailingPeriod(@NonNull String s)
  {
    int end = s.length();
    while (end > 0 && s.charAt(end - 1) == '.')
      end--;
    return end == s.length() ? s : s.substring(0, end).trim();
  }

  @NonNull
  private static String ensurePeriod(@NonNull String s)
  {
    if (s.isEmpty())
      return "";
    char last = s.charAt(s.length() - 1);
    return (last == '.' || last == '!' || last == '?') ? s : s + ".";
  }
}
