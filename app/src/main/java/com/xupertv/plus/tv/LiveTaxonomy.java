package com.xupertv.plus.tv;

import android.content.Context;
import java.io.*;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.*;

/** Declarative channel taxonomy with precompiled patterns for fast classification. */
final class LiveTaxonomy {
    private static final Pattern COMBINING_MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern NON_ALNUM_PLUS = Pattern.compile("[^A-Z0-9+]+");
    private static final Pattern MULTI_SPACE = Pattern.compile("\\s+");
    private static final Pattern OPTION_NUM = Pattern.compile("\\b(?:OPCION|OPC|OP) ?(\\d+)\\b");
    private static final Pattern OPTION_STRIP = Pattern.compile("\\b(?:OPCION|OPC|OP) ?\\d+\\b");

    static final class CountryAlias {
        final String token;
        final String code;
        final Pattern explicitPrefix;
        final Pattern leadStrip;
        final Pattern trailStrip;
        CountryAlias(String token, String code) {
            this.token = token;
            this.code = code;
            String quoted = Pattern.quote(token);
            this.explicitPrefix = token.length() <= 3 ? Pattern.compile("^" + quoted + "[\\s:|_-]+.*") : null;
            this.leadStrip = Pattern.compile("^" + quoted + "(?: |$)");
            this.trailStrip = token.length() > 3 ? Pattern.compile("(?:^| )" + quoted + "$") : null;
        }
    }

    static final class CategoryRule {
        final String id;
        final List<String> keywords;
        CategoryRule(String id, List<String> keywords) {
            this.id = id;
            this.keywords = keywords;
        }
    }

    final JSONObject rules;
    final String rulesHash;
    final List<CountryAlias> aliases = new ArrayList<>();
    final Map<String, List<CountryAlias>> aliasesByCountry = new HashMap<>();
    final Set<String> removeTokens = new HashSet<>();
    final List<String> qualityTokens = new ArrayList<>();
    final List<CategoryRule> categoryRules = new ArrayList<>();
    final JSONObject channelAliases;
    final JSONObject overrides;
    final JSONObject displayNames;

    LiveTaxonomy(JSONObject rules) {
        this.rules = rules != null ? rules : new JSONObject();
        this.rulesHash = Integer.toHexString(this.rules.toString().hashCode());
        this.channelAliases = this.rules.optJSONObject("channelAliases");
        this.overrides = this.rules.optJSONObject("overrides");
        this.displayNames = this.rules.optJSONObject("displayNames");

        JSONArray countries = this.rules.optJSONArray("countries");
        if (countries != null) {
            for (int i = 0; i < countries.length(); i++) {
                JSONObject c = countries.optJSONObject(i);
                if (c == null) continue;
                String code = c.optString("code");
                JSONArray names = c.optJSONArray("aliases");
                if (code.isEmpty() || names == null) continue;
                for (int j = 0; j < names.length(); j++) {
                    String tok = text(names.optString(j));
                    if (!tok.isEmpty()) aliases.add(new CountryAlias(tok, code));
                }
            }
        }
        aliases.sort((a, b) -> Integer.compare(b.token.length(), a.token.length()));
        for (CountryAlias a : aliases) {
            aliasesByCountry.computeIfAbsent(a.code, k -> new ArrayList<>()).add(a);
        }

        for (String field : new String[]{"qualityTokens", "technicalTokens"}) {
            JSONArray tokens = this.rules.optJSONArray(field);
            if (tokens == null) continue;
            for (int i = 0; i < tokens.length(); i++) {
                String token = text(tokens.optString(i));
                if (token.isEmpty()) continue;
                removeTokens.add(token);
                if ("qualityTokens".equals(field)) qualityTokens.add(token);
            }
        }

        JSONArray categories = this.rules.optJSONArray("categories");
        if (categories != null) {
            for (int i = 0; i < categories.length(); i++) {
                JSONObject c = categories.optJSONObject(i);
                if (c == null) continue;
                String id = c.optString("id");
                JSONArray keywords = c.optJSONArray("keywords");
                if (id.isEmpty() || keywords == null) continue;
                List<String> kws = new ArrayList<>(keywords.length());
                for (int j = 0; j < keywords.length(); j++) {
                    String kw = text(keywords.optString(j));
                    if (!kw.isEmpty()) kws.add(kw);
                }
                if (!kws.isEmpty()) categoryRules.add(new CategoryRule(id, kws));
            }
        }
    }

    static LiveTaxonomy load(Context context) {
        try (InputStream in = context.getAssets().open("live-taxonomy.v1.json")) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] bytes = new byte[8192];
            int n;
            while ((n = in.read(bytes)) != -1) out.write(bytes, 0, n);
            return new LiveTaxonomy(new JSONObject(out.toString("UTF-8")));
        } catch (Exception e) {
            throw new IllegalStateException("No se pudo cargar la organización de canales.", e);
        }
    }

    static String text(String value) {
        if (value == null || value.isEmpty()) return "";
        String norm = COMBINING_MARKS.matcher(Normalizer.normalize(value, Normalizer.Form.NFD)).replaceAll("");
        String upper = NON_ALNUM_PLUS.matcher(norm.toUpperCase(Locale.ROOT)).replaceAll(" ").trim();
        return MULTI_SPACE.matcher(upper).replaceAll(" ");
    }

    private static boolean containsNormalized(String paddedHaystack, String normalizedWord) {
        return !normalizedWord.isEmpty() && paddedHaystack.contains(" " + normalizedWord + " ");
    }

    static boolean contains(String value, String word) {
        return containsNormalized(" " + text(value) + " ", text(word));
    }

    JSONObject normalize(JSONObject item, String category) throws JSONException {
        String original = item.optString("originalName", item.optString("name"));
        String originalUpper = original.toUpperCase(Locale.ROOT);
        String raw = text(original);
        String group = text(category);
        String paddedRaw = " " + raw + " ";
        String paddedGroup = " " + group + " ";
        String country = "INT";

        CountryAlias explicit = null, grouped = null;
        for (CountryAlias a : aliases) {
            if (a.explicitPrefix != null && a.explicitPrefix.matcher(originalUpper).matches()) {
                explicit = a;
                break;
            }
        }
        if (explicit == null) {
            for (CountryAlias a : aliases) {
                if (a.token.length() > 3 && containsNormalized(paddedRaw, a.token)) {
                    explicit = a;
                    break;
                }
            }
        }
        if (!group.isEmpty()) {
            for (CountryAlias a : aliases) {
                if (containsNormalized(paddedGroup, a.token)) {
                    grouped = a;
                    break;
                }
            }
        }
        if (explicit != null) country = explicit.code;
        else if (grouped != null) country = grouped.code;

        String name = raw;
        List<CountryAlias> countryAliases = aliasesByCountry.get(country);
        if (countryAliases != null) {
            for (CountryAlias a : countryAliases) {
                name = a.leadStrip.matcher(name).replaceFirst("").trim();
                if (a.trailStrip != null) name = a.trailStrip.matcher(name).replaceFirst("").trim();
            }
        }

        String quality = "";
        for (String qt : qualityTokens) {
            if (containsNormalized(paddedRaw, qt)) {
                quality = qt;
                break;
            }
        }
        String option = "";
        Matcher op = OPTION_NUM.matcher(raw);
        if (op.find()) option = op.group(1);
        else if (containsNormalized(paddedRaw, "BACKUP")) option = "backup";

        StringBuilder cleaned = new StringBuilder(name.length());
        for (String word : name.split(" ")) {
            if (!word.isEmpty() && !removeTokens.contains(word)) {
                if (cleaned.length() > 0) cleaned.append(' ');
                cleaned.append(word);
            }
        }
        name = MULTI_SPACE.matcher(OPTION_STRIP.matcher(cleaned.toString()).replaceAll("")).replaceAll(" ").trim();
        if (channelAliases != null) name = channelAliases.optString(name, name);
        if (name.isEmpty()) name = raw.isEmpty() ? "CANAL" : raw;

        String primary = "general";
        String paddedBoth = group.isEmpty() ? paddedRaw : (" " + raw + " " + group + " ");
        outer:
        for (CategoryRule rule : categoryRules) {
            for (String kw : rule.keywords) {
                if (containsNormalized(paddedBoth, kw)) {
                    primary = rule.id;
                    break outer;
                }
            }
        }

        JSONObject override = overrides != null ? overrides.optJSONObject(country + ":" + name) : null;
        if (override != null) {
            name = override.optString("canonicalName", name);
            country = override.optString("countryCode", country);
            primary = override.optString("primaryCategory", primary);
        }
        String display = displayNames == null ? name : displayNames.optString(name, name);
        if (override != null) display = override.optString("displayName", display);

        JSONObject out = new JSONObject();
        for (Iterator<String> keys = item.keys(); keys.hasNext(); ) {
            String k = keys.next();
            out.put(k, item.opt(k));
        }
        return out
            .put("originalName", original)
            .put("providerStreamId", item.optString("id"))
            .put("providerCategoryName", category)
            .put("displayName", display)
            .put("canonicalName", name)
            .put("canonicalKey", country + ":" + name)
            .put("countryCode", country)
            .put("primaryCategory", primary)
            .put("tags", new JSONArray().put(primary))
            .put("quality", quality)
            .put("option", option)
            .put("confidence", explicit != null || grouped != null ? 1 : .5);
    }
}
