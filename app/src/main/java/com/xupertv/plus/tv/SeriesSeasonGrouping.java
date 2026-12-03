package com.xupertv.plus.tv;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.*;
import org.json.*;

/**
 * Groups multi-season series entries (e.g. "Los Simpson Temporada 1", "Los Simpson T2",
 * "South Park S01"..."South Park S26") into a single clean series card while preserving
 * every sibling season ID so DetailView displays all seasons together.
 */
final class SeriesSeasonGrouping {
    static final class ParsedTitle {
        final String baseTitle;
        final String key;
        final int season;

        ParsedTitle(String baseTitle, String key, int season) {
            this.baseTitle = baseTitle;
            this.key = key;
            this.season = season;
        }
    }

    private static final Pattern SEASON_WORD =
        Pattern.compile(
            "(?i)(?:[\\s\\-–—:|(\\[,/]+)?\\b(?:temporadas?|temp\\.?|seasons?|parte|part)\\s*0*(\\d{1,2})(?:\\s*[-–—a/]\\s*0*\\d{1,2})?\\b(?:\\s*[)\\]])?"
        );
    private static final Pattern SEASON_FINAL =
        Pattern.compile(
            "(?i)(?:[\\s\\-–—:|(\\[,/]+)?\\b(?:temporada|season)\\s+(?:final|completa|unica|única)\\b(?:\\s*[)\\]])?"
        );
    private static final Pattern SEASON_SHORT =
        Pattern.compile(
            "(?i)(?:[\\s\\-–—:|(\\[,/]+)\\b[TS]\\s*0*(\\d{1,2})(?:\\s*[-–—]\\s*[TS]?0*\\d{1,2})?\\b(?:\\s*[)\\]])?(?=\\s*(?:[\\-–—:|(\\[,/]|latino|lat|sub|esp|español|castellano|dual|hd|fhd|uhd|4k|sd|1080p|720p|(?:19|20)\\d{2}|$))"
        );
    private static final Pattern YEAR_BRACKETED =
        Pattern.compile("(?:[\\s\\-–—:|,/]+)?[(\\[]\\s*(?:19\\d{2}|20[0-3]\\d)(?:\\s*[-–—/]\\s*(?:19\\d{2}|20[0-3]\\d)?)?\\s*[)\\]]");
    private static final Pattern YEAR_TRAILING =
        Pattern.compile("(?:[\\s\\-–—:|,/]+)(?:19\\d{2}|20[0-3]\\d)(?:\\s*[-–—/]\\s*(?:19\\d{2}|20[0-3]\\d))?$");
    private static final Pattern QUALITY_LANG_BRACKETED =
        Pattern.compile(
            "(?i)(?:[\\s\\-–—:|,/]+)?[(\\[]\\s*(?:latino|lat|castellano|español|espanol|esp|subtitulad[ao]s?|sub\\.?|subs|dual(?:\\s+audio)?|audio\\s+latino|4k|uhd|fhd|full\\s*hd|hd|sd|1080p|720p|hdr|completa|completo|serie)\\s*[)\\]]"
        );
    private static final Pattern QUALITY_LANG_TRAILING =
        Pattern.compile(
            "(?i)(?:[\\s\\-–—:|,/]+)\\b(?:latino|lat|castellano|español|espanol|esp|subtitulad[ao]s?|sub|subs|dual|4k|uhd|fhd|full\\s*hd|hd|sd|1080p|720p|hdr|completa|completo)\\b$"
        );
    private static final Pattern TRAILING_SEPS = Pattern.compile("[\\s\\-–—:|,/]+$");
    private static final Pattern LEADING_SEPS = Pattern.compile("^[\\s\\-–—:|,/]+");
    private static final Pattern MULTI_SPACE = Pattern.compile("\\s{2,}");
    private static final Pattern EMPTY_BRACKETS = Pattern.compile("\\(\\s*\\)|\\[\\s*\\]");

    static ParsedTitle parse(String rawTitle) {
        String title = rawTitle == null ? "" : rawTitle.trim();
        if (title.isEmpty()) return new ParsedTitle("", "", 0);
        int season = 0;
        String cleaned = title;

        // Strip season markers (Temporada 1, Temp 12, Season 3, T1, S01, Temporada 1-10, etc.)
        for (int pass = 0; pass < 3; pass++) {
            Matcher m = SEASON_WORD.matcher(cleaned);
            if (m.find()) {
                if (season == 0) season = parseIntSafe(m.group(1));
                cleaned = m.replaceFirst(" ");
                continue;
            }
            Matcher ms = SEASON_SHORT.matcher(cleaned);
            if (ms.find()) {
                if (season == 0) season = parseIntSafe(ms.group(1));
                cleaned = ms.replaceFirst(" ");
                continue;
            }
            Matcher mf = SEASON_FINAL.matcher(cleaned);
            if (mf.find()) {
                cleaned = mf.replaceFirst(" ");
                continue;
            }
            break;
        }

        // Strip quality / language tags and release years (e.g. "Los Simpson (1989)", "Los Simpson 2005 LATINO")
        // while protecting pure-year titles like "1899" or "1923".
        for (int pass = 0; pass < 4; pass++) {
            String prev = cleaned;
            String cand = QUALITY_LANG_BRACKETED.matcher(cleaned).replaceAll(" ");
            cand = EMPTY_BRACKETS.matcher(cand).replaceAll(" ");
            cand = MULTI_SPACE.matcher(cand).replaceAll(" ").trim();
            cand = TRAILING_SEPS.matcher(cand).replaceAll("").trim();
            if (cand.length() >= 2) cleaned = cand;

            cand = YEAR_BRACKETED.matcher(cleaned).replaceAll(" ");
            cand = EMPTY_BRACKETS.matcher(cand).replaceAll(" ");
            cand = MULTI_SPACE.matcher(cand).replaceAll(" ").trim();
            cand = TRAILING_SEPS.matcher(cand).replaceAll("").trim();
            if (cand.length() >= 2) cleaned = cand;

            cand = QUALITY_LANG_TRAILING.matcher(cleaned).replaceAll("").trim();
            cand = TRAILING_SEPS.matcher(cand).replaceAll("").trim();
            if (cand.length() >= 2) cleaned = cand;

            cand = YEAR_TRAILING.matcher(cleaned).replaceAll("").trim();
            cand = TRAILING_SEPS.matcher(cand).replaceAll("").trim();
            if (cand.length() >= 2) cleaned = cand;

            if (cleaned.equals(prev)) break;
        }

        cleaned = EMPTY_BRACKETS.matcher(cleaned).replaceAll(" ");
        cleaned = MULTI_SPACE.matcher(cleaned).replaceAll(" ").trim();
        cleaned = LEADING_SEPS.matcher(cleaned).replaceAll("").trim();
        cleaned = TRAILING_SEPS.matcher(cleaned).replaceAll("").trim();
        if (cleaned.length() < 2) {
            cleaned = title;
            season = 0;
        }
        return new ParsedTitle(cleaned, normalizeKey(cleaned), season);
    }

    static int extractSeasonNumber(String rawTitle, int fallback) {
        int found = parse(rawTitle).season;
        return found > 0 ? found : fallback;
    }

    static String normalizeKey(String text) {
        if (text == null) return "";
        String n = Normalizer.normalize(text, Normalizer.Form.NFD)
            .replaceAll("\\p{M}+", "")
            .toLowerCase(Locale.ROOT)
            .replaceAll("[^a-z0-9]+", " ")
            .trim();
        // Unify very common Spanish/English plural variance on flagship animated catalog titles
        if (n.equals("los simpsons") || n.equals("the simpsons")) {
            n = "los simpson";
        }
        return n;
    }

    private static int parseIntSafe(String digits) {
        try {
            int n = Integer.parseInt(digits);
            return (n >= 1 && n <= 99) ? n : 0;
        } catch (Exception ignored) {
            return 0;
        }
    }

    /**
     * Groups a JSONArray of catalog series rows (containing `series_id`, `name`, `cover`, etc.)
     * into one representative row per unique series, registering sibling IDs in `groupsOut`.
     */
    static JSONArray groupCatalogSeries(JSONArray rows, Map<String, Set<String>> groupsOut) throws Exception {
        if (rows == null || rows.length() <= 1) return rows == null ? new JSONArray() : rows;
        LinkedHashMap<String, List<JSONObject>> buckets = new LinkedHashMap<>();
        LinkedHashMap<String, ParsedTitle> parsedMeta = new LinkedHashMap<>();

        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null) continue;
            String id = row.optString("series_id", row.optString("id", ""));
            if (id.isEmpty()) continue;
            ParsedTitle p = parse(row.optString("name", ""));
            String groupKey = p.key.isEmpty() ? ("id:" + id) : p.key;
            buckets.computeIfAbsent(groupKey, k -> new ArrayList<>()).add(row);
            parsedMeta.putIfAbsent(groupKey, p);
        }

        JSONArray out = new JSONArray();
        for (Map.Entry<String, List<JSONObject>> entry : buckets.entrySet()) {
            List<JSONObject> members = entry.getValue();
            if (members.size() == 1) {
                JSONObject only = new JSONObject(members.get(0).toString());
                ParsedTitle p = parse(only.optString("name", ""));
                if (p.baseTitle.length() >= 2 && !p.baseTitle.equals(only.optString("name", ""))) {
                    only.put("name", p.baseTitle);
                }
                out.put(only);
                continue;
            }
            JSONObject best = pickRepresentative(members);
            JSONObject merged = new JSONObject(best.toString());
            ParsedTitle bestParsed = parse(best.optString("name", ""));
            ParsedTitle meta = parsedMeta.get(entry.getKey());
            String cleanName =
                bestParsed.baseTitle.length() >= 2
                    ? bestParsed.baseTitle
                    : (meta != null && meta.baseTitle.length() >= 2 ? meta.baseTitle : merged.optString("name", ""));
            if (cleanName.length() >= 2) {
                merged.put("name", cleanName);
            }
            // Pick best available poster, highest rating, and union of categories across merged seasons/years.
            String poster = merged.optString("cover", merged.optString("poster", ""));
            double maxRating = CatalogIndex.number(merged.optString("rating", "0"));
            Set<String> memberIds = new LinkedHashSet<>();
            Set<String> allCats = new LinkedHashSet<>();
            String primaryId = merged.optString("series_id", merged.optString("id", ""));
            if (!primaryId.isEmpty()) memberIds.add(primaryId);
            for (JSONObject m : members) {
                String mid = m.optString("series_id", m.optString("id", ""));
                if (!mid.isEmpty()) memberIds.add(mid);
                if (poster.isEmpty()) poster = m.optString("cover", m.optString("poster", ""));
                double r = CatalogIndex.number(m.optString("rating", "0"));
                if (r > maxRating) maxRating = r;
                String c1 = m.optString("category_id", m.optString("category", ""));
                if (!c1.isEmpty()) allCats.add(c1);
                String multi = m.optString("categories", "");
                if (!multi.isEmpty()) {
                    for (String part : multi.split(",")) {
                        String trimmed = part.trim();
                        if (!trimmed.isEmpty()) allCats.add(trimmed);
                    }
                }
            }
            if (!poster.isEmpty()) {
                if (merged.has("cover")) merged.put("cover", poster);
                else merged.put("poster", poster);
            }
            if (maxRating > 0) merged.put("rating", String.format(Locale.US, "%.1f", maxRating));
            if (allCats.size() > 1) {
                merged.put("categories", String.join(",", allCats));
            }
            if (groupsOut != null && !primaryId.isEmpty() && memberIds.size() > 1) {
                groupsOut.computeIfAbsent(primaryId, k -> new LinkedHashSet<>()).addAll(memberIds);
            }
            out.put(merged);
        }
        return out;
    }

    private static JSONObject pickRepresentative(List<JSONObject> members) {
        JSONObject best = members.get(0);
        int bestScore = scoreRepresentative(best);
        for (int i = 1; i < members.size(); i++) {
            JSONObject candidate = members.get(i);
            int s = scoreRepresentative(candidate);
            if (s < bestScore) {
                best = candidate;
                bestScore = s;
            }
        }
        return best;
    }

    private static int scoreRepresentative(JSONObject row) {
        ParsedTitle p = parse(row.optString("name", ""));
        // Prefer Season 1 first, then unnumbered (0), then lowest season number.
        int seasonRank = p.season == 1 ? 0 : p.season == 0 ? 1 : (10 + p.season);
        boolean hasPoster = !row.optString("cover", row.optString("poster", "")).isEmpty();
        return seasonRank * 10 + (hasPoster ? 0 : 5);
    }
}
