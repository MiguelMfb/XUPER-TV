package com.xupertv.plus.tv;

import android.content.ContentValues;
import android.database.Cursor;
import java.util.*;
import org.json.*;

/** Bounded SQL pages of canonical channels; raw provider rows remain unchanged for EPG/playback. */
final class LiveCatalogIndex {
    final CatalogIndex index;
    final LiveTaxonomy taxonomy;
    private volatile String lastRefreshOwner = "";
    private volatile String lastRefreshKey = "";

    LiveCatalogIndex(CatalogIndex index, LiveTaxonomy taxonomy) {
        this.index = index;
        this.taxonomy = taxonomy;
        index.db.execSQL("CREATE TABLE IF NOT EXISTS live_identity(owner TEXT,id TEXT,canonical TEXT,country TEXT,editorial TEXT,display TEXT,quality TEXT,option TEXT,PRIMARY KEY(owner,id))");
        index.db.execSQL("CREATE INDEX IF NOT EXISTS live_canonical ON live_identity(owner,canonical)");
        index.db.execSQL("CREATE INDEX IF NOT EXISTS live_editorial ON live_identity(owner,country,editorial)");
        index.db.execSQL("CREATE TABLE IF NOT EXISTS live_classification(owner TEXT PRIMARY KEY,stamp TEXT)");
    }

    synchronized void refresh(String owner, Map<String, String> categories) throws Exception {
        synchronized (index) {
            StringBuilder stamp = new StringBuilder(taxonomy.rulesHash).append('|').append(new TreeMap<>(categories));
            try (Cursor c = index.db.rawQuery("SELECT path,modified,bytes FROM sources WHERE owner=? AND kind IN ('live','public-fast') ORDER BY kind", new String[]{owner})) {
                while (c.moveToNext()) stamp.append(c.getString(0)).append(':').append(c.getLong(1)).append(':').append(c.getLong(2));
            }
            String key = String.valueOf(stamp.toString().hashCode());
            if (owner.equals(lastRefreshOwner) && key.equals(lastRefreshKey)) return;
            try (Cursor c = index.db.rawQuery("SELECT stamp FROM live_classification WHERE owner=?", new String[]{owner})) {
                if (c.moveToFirst() && key.equals(c.getString(0))) {
                    lastRefreshOwner = owner;
                    lastRefreshKey = key;
                    return;
                }
            }
            index.db.beginTransactionNonExclusive();
            try {
                index.db.delete("live_identity", "owner=?", new String[]{owner});
                JSONObject reusable = new JSONObject();
                ContentValues v = new ContentValues();
                try (Cursor c = index.db.rawQuery("SELECT id,name,category FROM titles WHERE owner=? AND kind='live'", new String[]{owner})) {
                    while (c.moveToNext()) {
                        String id = c.getString(0);
                        reusable.put("id", id).put("name", c.getString(1));
                        JSONObject item = taxonomy.normalize(reusable, categories.getOrDefault(c.getString(2), ""));
                        v.clear();
                        v.put("owner", owner);
                        v.put("id", id);
                        v.put("canonical", item.optString("canonicalKey"));
                        v.put("country", item.optString("countryCode"));
                        v.put("editorial", item.optString("primaryCategory"));
                        v.put("display", item.optString("displayName"));
                        v.put("quality", item.optString("quality"));
                        v.put("option", item.optString("option"));
                        index.db.insertOrThrow("live_identity", null, v);
                    }
                }
                ContentValues marker = new ContentValues();
                marker.put("owner", owner);
                marker.put("stamp", key);
                index.db.insertWithOnConflict("live_classification", null, marker, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE);
                index.db.setTransactionSuccessful();
                lastRefreshOwner = owner;
                lastRefreshKey = key;
            } finally {
                index.db.endTransaction();
            }
        }
    }

    static final class Query {
        String sql;
        final List<String> args = new ArrayList<>();
    }

    Query eligible(String owner, JSONObject policy, boolean includeAdult) {
        Query q = new Query();
        q.sql = "FROM titles t JOIN live_identity l ON l.owner=t.owner AND l.id=t.id WHERE t.owner=? AND t.kind='live'";
        q.args.add(owner);
        boolean blockAdult = policy != null && policy.optBoolean("enabled") && policy.optBoolean("blockAdult", true);
        if (!includeAdult || blockAdult) q.sql += " AND l.editorial!='adult'";
        if (policy != null && policy.optBoolean("enabled")) {
            exclude(q, "t.id", policy.optJSONArray("blockedChannels"));
            JSONObject categories = policy.optJSONObject("blockedCategories");
            exclude(q, "t.category", categories == null ? null : categories.optJSONArray("live"));
        }
        return q;
    }

    void exclude(Query q, String column, JSONArray ids) {
        if (ids == null) return;
        int limit = Math.min(ids.length(), 400);
        for (int i = 0; i < limit; i++) {
            q.sql += " AND " + column + "!=?";
            q.args.add(ids.optString(i));
        }
    }

    JSONArray page(String owner, String country, String editorial, String search, int offset, int limit, JSONObject policy) throws Exception {
        Query q = eligible(owner, policy, "adult".equals(editorial));
        if (!country.isEmpty()) {
            q.sql += " AND l.country=?";
            q.args.add(country);
        }
        if (!editorial.isEmpty()) {
            q.sql += " AND l.editorial=?";
            q.args.add(editorial);
        }
        for (String word : LiveTaxonomy.text(search).split(" ")) {
            if (!word.isEmpty()) {
                q.sql += " AND (instr(UPPER(l.display),?)>0 OR instr(UPPER(t.search),?)>0)";
                q.args.add(word);
                q.args.add(word);
            }
        }
        q.args.add(String.valueOf(Math.min(128, Math.max(1, limit))));
        q.args.add(String.valueOf(Math.max(0, offset)));
        JSONArray out = new JSONArray();
        String sql = "WITH eligible AS (SELECT t.*,l.canonical,l.country,l.editorial,l.display,l.quality,l.option " + q.sql + "), picks AS (SELECT canonical,MIN(position) AS pos FROM eligible GROUP BY canonical) SELECT e.kind,e.id,e.name,e.poster,e.category,e.extension,e.canonical,e.country,e.editorial,e.display,e.quality,e.option FROM eligible e JOIN picks p ON e.canonical=p.canonical AND e.position=p.pos ORDER BY e.position,e.canonical LIMIT ? OFFSET ?";
        try (Cursor c = index.db.rawQuery(sql, q.args.toArray(new String[0]))) {
            while (c.moveToNext()) out.put(row(c));
        }
        return out;
    }

    JSONArray sources(String owner, String canonical, JSONObject policy) throws Exception {
        Query q = eligible(owner, policy, true);
        q.sql += " AND l.canonical=?";
        q.args.add(canonical);
        JSONArray out = new JSONArray();
        try (Cursor c = index.db.rawQuery("SELECT t.kind,t.id,t.name,t.poster,t.category,t.extension,l.canonical,l.country,l.editorial,l.display,l.quality,l.option " + q.sql + " ORDER BY CASE WHEN l.option='' THEN 0 ELSE 1 END, CASE l.quality WHEN '4K' THEN 4 WHEN 'UHD' THEN 4 WHEN 'FHD' THEN 3 WHEN 'HD' THEN 2 ELSE 1 END DESC,t.position LIMIT 32", q.args.toArray(new String[0]))) {
            while (c.moveToNext()) out.put(row(c));
        }
        return out;
    }

    JSONObject options(String owner, JSONObject policy) throws Exception {
        boolean allowAdultCategory = policy == null || !policy.optBoolean("enabled") || !policy.optBoolean("blockAdult", true);
        Query qCountries = eligible(owner, policy, false);
        Query qCategories = eligible(owner, policy, allowAdultCategory);
        JSONArray countries = new JSONArray(), categories = new JSONArray();
        try (Cursor c = index.db.rawQuery("SELECT l.country,COUNT(DISTINCT l.canonical) " + qCountries.sql + " GROUP BY l.country ORDER BY COUNT(DISTINCT l.canonical) DESC", qCountries.args.toArray(new String[0]))) {
            while (c.moveToNext()) countries.put(new JSONObject().put("id", c.getString(0)).put("count", c.getInt(1)));
        }
        try (Cursor c = index.db.rawQuery("SELECT l.editorial,COUNT(DISTINCT l.canonical) " + qCategories.sql + " GROUP BY l.editorial ORDER BY COUNT(DISTINCT l.canonical) DESC", qCategories.args.toArray(new String[0]))) {
            while (c.moveToNext()) categories.put(new JSONObject().put("id", c.getString(0)).put("count", c.getInt(1)));
        }
        return new JSONObject().put("countries", countries).put("categories", categories);
    }

    JSONObject row(Cursor c) throws Exception {
        return new JSONObject()
            .put("kind", c.getString(0))
            .put("id", c.getString(1))
            .put("originalName", c.getString(2))
            .put("name", c.getString(9))
            .put("poster", c.getString(3))
            .put("category", c.getString(4))
            .put("extension", c.getString(5))
            .put("canonicalKey", c.getString(6))
            .put("countryCode", c.getString(7))
            .put("primaryCategory", c.getString(8))
            .put("quality", c.getString(10))
            .put("option", c.getString(11));
    }
}
