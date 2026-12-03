use crate::crypto::{b64_decode_lenient, b64_url_no_pad, decode_sp_payload, decode_sports_payload, sha256_hex};
use chrono::{NaiveDate, NaiveDateTime, NaiveTime};
use rand::RngCore;
use regex::Regex;
use serde_json::{json, Value};
use std::collections::HashMap;
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};

const DEFAULT_HOST: &str = "https://hello-how.pages.dev/";
const REMOTE_CONFIG_URL: &str =
    "https://firebaseremoteconfig.googleapis.com/v1/projects/723237950983/namespaces/firebase:fetch";
const REMOTE_CONFIG_API_KEY: &str = "AIzaSyDzfPo4ElrL-uZViIScGwfBnpJ-pADNJ5U";
const REMOTE_CONFIG_APP_ID: &str = "1:723237950983:android:84dfd1ce9f6664417bfca2";
const REMOTE_CONFIG_PACKAGE: &str = "com.live.geesports";
const DEFAULT_LS_IP_API: &str = "https://ip-api.streamingucms.com/";
const DEFAULT_LS_STRING: &str = "9HY(#b1q6";
const PLAYER_UA: &str =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

const CATEGORY_ORDER: &[&str] = &[
    "Football", "Boxing", "Basketball", "Baseball", "UFC", "Wrestling",
    "Formula 1", "MotoGP", "Tennis", "Cricket", "Hockey", "American Football",
    "Volleyball", "Rugby", "Handball", "Cycling", "Golf", "Badminton",
    "Table Tennis", "Snooker", "Darts", "Motorsports", "Athletics", "Others",
];

fn now_ms() -> i64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .unwrap_or_default()
        .as_millis() as i64
}

fn jstr(v: &Value) -> String {
    match v {
        Value::String(s) => s.trim().to_string(),
        Value::Number(n) => n.to_string(),
        _ => String::new(),
    }
}

fn ensure_trailing_slash(u: &str) -> String {
    let t = u.trim();
    if t.is_empty() {
        return DEFAULT_HOST.to_string();
    }
    if t.ends_with('/') {
        t.to_string()
    } else {
        format!("{t}/")
    }
}

fn resolve_url(base_host: &str, path: &str) -> String {
    let p = path.trim();
    if p.is_empty() {
        return String::new();
    }
    if p.starts_with("http://") || p.starts_with("https://") {
        return p.to_string();
    }
    let base = ensure_trailing_slash(base_host);
    if let Ok(b) = url::Url::parse(&base) {
        if let Ok(joined) = b.join(p.trim_start_matches('/')) {
            return joined.to_string();
        }
    }
    format!("{base}{}", p.trim_start_matches('/'))
}

fn spanish_category(raw: &str) -> String {
    match raw.trim() {
        "Football" => "Fútbol",
        "Boxing" => "Boxeo",
        "Basketball" => "Baloncesto",
        "Baseball" => "Béisbol",
        "Wrestling" => "Lucha Libre",
        "Tennis" => "Tenis",
        "American Football" => "Fútbol Americano",
        "Volleyball" => "Voleibol",
        "Handball" => "Balonmano",
        "Cycling" => "Ciclismo",
        "Table Tennis" => "Tenis de Mesa",
        "Motorsports" => "Automovilismo",
        "Athletics" => "Atletismo",
        "Others" | "" => "Otros",
        other => other,
    }
    .to_string()
}

fn parse_event_date(date_str: &str, time_str: &str) -> i64 {
    let d = date_str.trim();
    let t = time_str.trim();
    if d.is_empty() || t.is_empty() {
        return 0;
    }
    let dparts: Vec<&str> = d.split(|c| c == '/' || c == '-').collect();
    if dparts.len() != 3 {
        return 0;
    }
    let Ok(p0) = dparts[0].trim().parse::<i32>() else { return 0 };
    let Ok(p1) = dparts[1].trim().parse::<u32>() else { return 0 };
    let Ok(p2) = dparts[2].trim().parse::<i32>() else { return 0 };
    let (year, month, day) = if p0 > 1900 {
        (p0, p1, p2 as u32)
    } else {
        (p2, p1, p0 as u32)
    };
    let tparts: Vec<&str> = t.split(':').collect();
    if tparts.len() < 2 {
        return 0;
    }
    let Ok(h) = tparts[0].trim().parse::<u32>() else { return 0 };
    let Ok(m) = tparts[1].trim().parse::<u32>() else { return 0 };
    let s = tparts
        .get(2)
        .and_then(|x| x.trim().parse::<u32>().ok())
        .unwrap_or(0);
    let Some(date) = NaiveDate::from_ymd_opt(year, month, day) else { return 0 };
    let Some(time) = NaiveTime::from_hms_opt(h, m, s) else { return 0 };
    NaiveDateTime::new(date, time).and_utc().timestamp_millis()
}

fn compute_status(start_ms: i64, end_ms: i64, now: i64) -> &'static str {
    if end_ms > 0 && now >= end_ms {
        return "ended";
    }
    if start_ms > 0 && now < start_ms {
        return "upcoming";
    }
    if start_ms > 0 {
        let eff = if end_ms > start_ms {
            end_ms
        } else {
            start_ms + 2 * 3_600_000
        };
        return if now < eff { "live" } else { "ended" };
    }
    "upcoming"
}

fn status_rank(s: &str) -> i32 {
    match s {
        "live" => 0,
        "upcoming" => 1,
        _ => 2,
    }
}

fn canonical_header(name: &str) -> String {
    match name.trim().to_lowercase().as_str() {
        "user-agent" | "useragent" => "User-Agent".into(),
        "referer" | "referrer" => "Referer".into(),
        "origin" => "Origin".into(),
        "cookie" => "Cookie".into(),
        "authorization" => "Authorization".into(),
        _ => name.trim().to_string(),
    }
}

fn url_decode_simple(s: &str) -> String {
    let mut out = Vec::with_capacity(s.len());
    let bytes = s.as_bytes();
    let mut i = 0;
    while i < bytes.len() {
        if bytes[i] == b'%' && i + 2 < bytes.len() {
            if let Ok(hex_str) = std::str::from_utf8(&bytes[i + 1..i + 3]) {
                if let Ok(val) = u8::from_str_radix(hex_str, 16) {
                    out.push(val);
                    i += 3;
                    continue;
                }
            }
        } else if bytes[i] == b'+' {
            out.push(b' ');
            i += 1;
            continue;
        }
        out.push(bytes[i]);
        i += 1;
    }
    String::from_utf8_lossy(&out).to_string()
}

pub fn split_pipe_url(raw: &str) -> (String, HashMap<String, String>) {
    let mut headers = HashMap::new();
    let trimmed = raw.trim();
    let Some(pipe) = trimmed.find('|') else {
        return (trimmed.to_string(), headers);
    };
    let base = trimmed[..pipe].trim().to_string();
    let query = trimmed[pipe + 1..].trim();
    for pair in query.split('&') {
        if let Some(eq) = pair.find('=') {
            let k = url_decode_simple(pair[..eq].trim());
            let v = url_decode_simple(pair[eq + 1..].trim());
            if !k.is_empty() && !v.is_empty() {
                headers.insert(canonical_header(&k), v);
            }
        }
    }
    (base, headers)
}

fn merge_header_val(val: &Value, into: &mut HashMap<String, String>) {
    if let Some(obj) = val.as_object() {
        for (k, v) in obj {
            let sv = jstr(v);
            if !sv.is_empty() {
                into.insert(canonical_header(k), sv);
            }
        }
    } else if let Some(s) = val.as_str() {
        let t = s.trim();
        if t.starts_with('{') {
            if let Ok(v) = serde_json::from_str::<Value>(t) {
                merge_header_val(&v, into);
            }
        }
    }
}

fn parse_drm(raw: &Value) -> Value {
    let api = ["api", "drmlicense", "license_key"]
        .iter()
        .map(|k| jstr(&raw[*k]))
        .find(|s| !s.is_empty())
        .unwrap_or_default();
    if api.is_empty() {
        return Value::Null;
    }
    let scheme_raw = jstr(&raw["scheme"]).to_lowercase();
    let lic_type = jstr(&raw["license_type"]).to_lowercase();

    if api.starts_with('{') {
        if let Ok(jwk) = serde_json::from_str::<Value>(&api) {
            let mut clear_keys = serde_json::Map::new();
            if let Some(arr) = jwk["keys"].as_array() {
                for k in arr {
                    let kid_b64 = jstr(&k["kid"]);
                    let k_b64 = jstr(&k["k"]);
                    if !kid_b64.is_empty() && !k_b64.is_empty() {
                        if let (Ok(kb), Ok(vb)) = (b64_decode_lenient(&kid_b64), b64_decode_lenient(&k_b64)) {
                            clear_keys.insert(hex::encode(kb), json!(hex::encode(vb)));
                        }
                    }
                }
            }
            return json!({
                "scheme": "clearkey",
                "clearKeys": Value::Object(clear_keys),
                "clearKeyJson": api
            });
        }
    }

    if api.starts_with("http://") || api.starts_with("https://") {
        let (lic_url, hdrs) = split_pipe_url(&api);
        let scheme = if scheme_raw == "0" || scheme_raw.contains("clear") || lic_type.contains("clear") || lic_url.to_lowercase().contains("clearkey") {
            "clearkey"
        } else if scheme_raw == "2" || scheme_raw.contains("playready") || lic_type.contains("playready") {
            "playready"
        } else {
            "widevine"
        };
        return json!({
            "scheme": scheme,
            "licenseUrl": lic_url,
            "headers": hdrs
        });
    }

    // Inline hex pairs kid:key
    let mut clear_keys = serde_json::Map::new();
    let mut jwk_keys = Vec::new();
    for chunk in api.split(|c| c == ',' || c == ';' || c == '\n' || c == '\r') {
        let t = chunk.trim();
        if let Some(colon) = t.find(':') {
            let kid = t[..colon].trim().replace('-', "").to_lowercase();
            let key = t[colon + 1..].trim().replace('-', "").to_lowercase();
            if kid.len() >= 16 && key.len() >= 16 && kid.bytes().all(|b| b.is_ascii_hexdigit()) && key.bytes().all(|b| b.is_ascii_hexdigit()) {
                if let (Ok(kb), Ok(vb)) = (hex::decode(&kid), hex::decode(&key)) {
                    clear_keys.insert(kid.clone(), json!(key));
                    jwk_keys.push(json!({
                        "kty": "oct",
                        "kid": b64_url_no_pad(&kb),
                        "k": b64_url_no_pad(&vb)
                    }));
                }
            }
        }
    }
    if !clear_keys.is_empty() {
        let jwk_str = json!({"keys": jwk_keys, "type": "temporary"}).to_string();
        return json!({
            "scheme": "clearkey",
            "clearKeys": Value::Object(clear_keys),
            "clearKeyJson": jwk_str
        });
    }
    Value::Null
}

fn extract_m3u_attr(line: &str, attr: &str) -> String {
    let needle = format!("{attr}=\"");
    if let Some(start) = line.find(&needle) {
        let rest = &line[start + needle.len()..];
        if let Some(end) = rest.find('"') {
            return rest[..end].trim().to_string();
        }
    }
    String::new()
}

fn parse_m3u(content: &str, default_group: &str) -> Vec<Value> {
    let mut out = Vec::new();
    let mut cur_name = String::new();
    let mut cur_logo = String::new();
    let mut cur_group = default_group.to_string();
    let mut cur_headers: HashMap<String, String> = HashMap::new();
    let mut cur_lic_type = String::new();
    let mut cur_lic_key = String::new();

    for raw_line in content.lines() {
        let line = raw_line.trim();
        if line.is_empty() {
            continue;
        }
        if line.starts_with("#EXTINF:") {
            cur_logo = extract_m3u_attr(line, "tvg-logo");
            let grp = extract_m3u_attr(line, "group-title");
            cur_group = if grp.is_empty() { default_group.to_string() } else { grp };
            cur_name = line
                .rfind(',')
                .map(|i| line[i + 1..].trim().to_string())
                .filter(|s| !s.is_empty())
                .unwrap_or_else(|| format!("Canal {}", out.len() + 1));
        } else if let Some(opt) = line.strip_prefix("#EXTVLCOPT:") {
            if let Some(eq) = opt.find('=') {
                let k = opt[..eq].trim().to_lowercase();
                let v = opt[eq + 1..].trim().to_string();
                match k.as_str() {
                    "http-user-agent" => { cur_headers.insert("User-Agent".into(), v); }
                    "http-referrer" | "http-referer" => { cur_headers.insert("Referer".into(), v); }
                    "http-origin" => { cur_headers.insert("Origin".into(), v); }
                    "http-cookie" => { cur_headers.insert("Cookie".into(), v); }
                    _ => {}
                }
            }
        } else if let Some(raw_http) = line.strip_prefix("#EXTHTTP:") {
            let t = raw_http.trim();
            if t.starts_with('{') {
                if let Ok(v) = serde_json::from_str::<Value>(t) {
                    merge_header_val(&v, &mut cur_headers);
                }
            } else if !t.is_empty() {
                cur_headers.insert("Cookie".into(), t.to_string());
            }
        } else if let Some(prop) = line.strip_prefix("#KODIPROP:") {
            if let Some(eq) = prop.find('=') {
                let k = prop[..eq].trim().to_lowercase();
                let v = prop[eq + 1..].trim().to_string();
                if k.contains("license_type") {
                    cur_lic_type = v;
                } else if k.contains("license_key") {
                    cur_lic_key = v;
                }
            }
        } else if !line.starts_with('#') && (line.starts_with("http://") || line.starts_with("https://")) {
            let (base_url, pipe_hdrs) = split_pipe_url(line);
            let mut merged = cur_headers.clone();
            merged.extend(pipe_hdrs);
            let mut raw_obj = json!({
                "name": if cur_name.is_empty() { format!("Canal {}", out.len() + 1) } else { cur_name.clone() },
                "url": base_url,
                "rawUrl": line,
                "headers": merged,
            });
            if !cur_lic_key.is_empty() {
                raw_obj["api"] = json!(cur_lic_key);
                raw_obj["license_type"] = json!(cur_lic_type);
            }
            let name = raw_obj["name"].as_str().unwrap_or("Canal").to_string();
            out.push(json!({
                "id": format!("m3u-{}", out.len()),
                "name": name,
                "logo": cur_logo,
                "group": cur_group,
                "url": base_url,
                "raw": raw_obj
            }));
            cur_name.clear();
            cur_logo.clear();
            cur_headers.clear();
            cur_lic_type.clear();
            cur_lic_key.clear();
        }
    }
    out
}

fn extract_embedded_media(html: &str, page_url: &str) -> Option<String> {
    let re = Regex::new(r#"https?://[^\s"'<>\\]+\.(?:m3u8|mpd)(?:\?[^\s"'<>\\]*)?"#).ok()?;
    if let Some(m) = re.find(html) {
        return Some(m.as_str().replace("\\/", "/"));
    }
    let rel_re = Regex::new(r#"["']([^"']+\.(?:m3u8|mpd)(?:\?[^"']*)?)["']"#).ok()?;
    if let Some(cap) = rel_re.captures(html) {
        let candidate = cap[1].replace("\\/", "/");
        if let Ok(base) = url::Url::parse(page_url) {
            if let Ok(abs) = base.join(&candidate) {
                return Some(abs.to_string());
            }
        }
    }
    None
}

fn read_nested_str(obj: &Value, key_path: &str) -> String {
    let direct = jstr(&obj[key_path]);
    if !direct.is_empty() {
        return direct;
    }
    let mut cur = obj;
    for part in key_path.split('.') {
        cur = &cur[part];
    }
    jstr(cur)
}

pub struct SportsClient {
    agent: ureq::Agent,
    host_cache: Mutex<Option<(String, Instant)>>,
    catalog_cache: Mutex<Option<(Value, Instant)>>,
}

impl SportsClient {
    pub fn new() -> Arc<Self> {
        let agent = ureq::AgentBuilder::new()
            .timeout_connect(Duration::from_secs(9))
            .timeout_read(Duration::from_secs(15))
            .redirects(5)
            .build();
        Arc::new(Self {
            agent,
            host_cache: Mutex::new(None),
            catalog_cache: Mutex::new(None),
        })
    }

    fn http_get(&self, url: &str, headers: Option<&HashMap<String, String>>) -> Result<String, String> {
        let mut req = self
            .agent
            .get(url)
            .set("Cache-Control", "no-cache, no-store")
            .set("Pragma", "no-cache")
            .set("Accept", "*/*");
        let mut has_ua = false;
        if let Some(hdrs) = headers {
            for (k, v) in hdrs {
                if k.eq_ignore_ascii_case("user-agent") {
                    has_ua = true;
                }
                req = req.set(k, v);
            }
        }
        if !has_ua {
            req = req.set("User-Agent", PLAYER_UA);
        }
        req.call()
            .map_err(|e| format!("HTTP error: {e}"))?
            .into_string()
            .map_err(|e| format!("Error leyendo respuesta: {e}"))
    }

    fn resolve_host(&self, force: bool) -> String {
        if !force {
            let guard = self.host_cache.lock().unwrap();
            if let Some((host, at)) = guard.as_ref() {
                if at.elapsed() < Duration::from_secs(900) {
                    return host.clone();
                }
            }
        }
        let mut rnd = [0u8; 16];
        rand::thread_rng().fill_bytes(&mut rnd);
        let instance_id = b64_url_no_pad(&rnd);
        let body = json!({
            "appId": REMOTE_CONFIG_APP_ID,
            "appInstanceId": instance_id,
            "appVersion": "3.9",
            "appBuild": "12",
            "packageName": REMOTE_CONFIG_PACKAGE,
            "sdkVersion": "23.0.1",
            "countryCode": "CO",
            "languageCode": "es-CO",
            "platformVersion": "35",
            "timeZone": "America/Bogota",
            "analyticsUserProperties": {}
        });
        let discovered = self
            .agent
            .post(REMOTE_CONFIG_URL)
            .set("Content-Type", "application/json")
            .set("X-Goog-Api-Key", REMOTE_CONFIG_API_KEY)
            .set("X-Android-Package", REMOTE_CONFIG_PACKAGE)
            .set("User-Agent", "okhttp/4.12.0")
            .send_string(&body.to_string())
            .ok()
            .and_then(|r| r.into_string().ok())
            .and_then(|s| serde_json::from_str::<Value>(&s).ok())
            .and_then(|v| {
                let api = jstr(&v["entries"]["api_url"]);
                if api.starts_with("http://") || api.starts_with("https://") {
                    Some(ensure_trailing_slash(&api))
                } else {
                    None
                }
            });
        let host = discovered.unwrap_or_else(|| DEFAULT_HOST.to_string());
        *self.host_cache.lock().unwrap() = Some((host.clone(), Instant::now()));
        host
    }

    pub fn load_catalog(&self, force: bool) -> Result<Value, String> {
        let now = now_ms();
        if !force {
            let guard = self.catalog_cache.lock().unwrap();
            if let Some((cat, at)) = guard.as_ref() {
                if at.elapsed() < Duration::from_secs(30) {
                    return Ok(Self::refresh_statuses(cat, now));
                }
            }
        }

        let host = self.resolve_host(force);
        let bust = format!("?_t={now}");
        let events_raw = self.http_get(&format!("{}events.txt{bust}", host), None)?;
        let raw_events = decode_sports_payload(&events_raw)?;

        let cat_logos = self
            .http_get(&format!("{}event_cats.txt{bust}", host), None)
            .ok()
            .and_then(|s| decode_sports_payload(&s).ok())
            .unwrap_or_else(|| json!({}));

        let raw_sports = self
            .http_get(&format!("{}sports.txt{bust}", host), None)
            .ok()
            .and_then(|s| decode_sports_payload(&s).ok())
            .unwrap_or_else(|| json!([]));

        let mut events = Vec::new();
        if let Some(arr) = raw_events.as_array() {
            for (idx, row) in arr.iter().enumerate() {
                let ev = if row["event"].is_object() {
                    row["event"].clone()
                } else if let Some(s) = row["event"].as_str() {
                    serde_json::from_str(s).unwrap_or_else(|_| row.clone())
                } else {
                    row.clone()
                };
                if ev.get("visible").and_then(|v| v.as_bool()) == Some(false) {
                    continue;
                }
                let team_a = jstr(&ev["teamAName"]);
                let team_b = jstr(&ev["teamBName"]);
                let event_name = jstr(&ev["eventName"]);
                let title = if !team_a.is_empty() && !team_b.is_empty() && !team_a.eq_ignore_ascii_case(&team_b) {
                    format!("{team_a} vs {team_b}")
                } else if !event_name.is_empty() {
                    event_name.clone()
                } else if !team_a.is_empty() {
                    team_a.clone()
                } else {
                    "Evento deportivo".to_string()
                };
                let mut cat = jstr(&ev["category"]);
                if cat.is_empty() {
                    cat = "Others".to_string();
                }
                let date_str = jstr(&ev["date"]);
                let time_str = jstr(&ev["time"]);
                let end_date_str = jstr(&ev["end_date"]);
                let end_time_str = jstr(&ev["end_time"]);
                let start_ms = parse_event_date(&date_str, &time_str);
                let mut end_ms = if !end_date_str.is_empty() && !end_time_str.is_empty() {
                    parse_event_date(&end_date_str, &end_time_str)
                } else if !end_time_str.is_empty() {
                    parse_event_date(&date_str, &end_time_str)
                } else {
                    0
                };
                if end_ms > 0 && start_ms > 0 && end_ms < start_ms && end_date_str.is_empty() {
                    end_ms += 24 * 3_600_000;
                }
                let status = compute_status(start_ms, end_ms, now);
                let links = resolve_url(&host, &jstr(&ev["links"]));
                let cat_logo = jstr(&cat_logos[&cat]);
                let mut event_logo = resolve_url(&host, &jstr(&ev["eventLogo"]));
                if event_logo.is_empty() && !cat_logo.is_empty() {
                    event_logo = resolve_url(&host, &cat_logo);
                }
                let id = {
                    let raw_id = jstr(&ev["id"]);
                    if raw_id.is_empty() { format!("ev-{idx}") } else { raw_id }
                };
                events.push(json!({
                    "id": id,
                    "title": title,
                    "eventName": if event_name.is_empty() { spanish_category(&cat) } else { event_name },
                    "teamAName": team_a,
                    "teamBName": team_b,
                    "teamAFlag": resolve_url(&host, &jstr(&ev["teamAFlag"])),
                    "teamBFlag": resolve_url(&host, &jstr(&ev["teamBFlag"])),
                    "eventLogo": event_logo,
                    "category": cat,
                    "categoryLabel": spanish_category(&cat),
                    "date": date_str,
                    "time": time_str,
                    "startMs": start_ms,
                    "endMs": end_ms,
                    "status": status,
                    "priority": ev["priority"].as_i64().unwrap_or(-1),
                    "links": links,
                }));
            }
        }
        Self::sort_events(&mut events);

        // Categories summary
        let mut counts: HashMap<String, (usize, usize)> = HashMap::new();
        for ev in &events {
            let cat = jstr(&ev["category"]);
            let entry = counts.entry(cat).or_insert((0, 0));
            entry.0 += 1;
            if ev["status"].as_str() == Some("live") {
                entry.1 += 1;
            }
        }
        let mut cat_keys: Vec<String> = counts.keys().cloned().collect();
        cat_keys.sort_by_key(|k| {
            CATEGORY_ORDER
                .iter()
                .position(|x| x == k)
                .unwrap_or(999)
        });
        let event_categories: Vec<Value> = cat_keys
            .into_iter()
            .map(|k| {
                let (cnt, live_cnt) = counts[&k];
                json!({
                    "key": k,
                    "label": spanish_category(&k),
                    "count": cnt,
                    "liveCount": live_cnt
                })
            })
            .collect();

        // Sports channel groups
        let mut groups = Vec::new();
        if let Some(arr) = raw_sports.as_array() {
            for (idx, row) in arr.iter().enumerate() {
                let cat = if row["cat"].is_object() {
                    row["cat"].clone()
                } else if let Some(s) = row["cat"].as_str() {
                    serde_json::from_str(s).unwrap_or_else(|_| row.clone())
                } else {
                    row.clone()
                };
                if cat.get("visible").and_then(|v| v.as_bool()) == Some(false) {
                    continue;
                }
                let name = jstr(&cat["name"]);
                let api = resolve_url(&host, &jstr(&cat["api"]));
                if name.is_empty() || api.is_empty() {
                    continue;
                }
                let gid = {
                    let i = jstr(&cat["id"]);
                    if i.is_empty() { format!("grp-{idx}") } else { i }
                };
                let gtype = {
                    let t = jstr(&cat["type"]).to_lowercase();
                    if t.is_empty() { "custom".into() } else { t }
                };
                groups.push(json!({
                    "id": gid,
                    "name": name,
                    "logo": resolve_url(&host, &jstr(&cat["logo"])),
                    "type": gtype,
                    "api": api,
                    "orderIndex": cat["order_index"].as_i64().unwrap_or(idx as i64)
                }));
            }
        }
        groups.sort_by_key(|g| g["orderIndex"].as_i64().unwrap_or(0));

        let catalog = json!({
            "host": host,
            "fetchedAt": now,
            "events": events,
            "eventCategories": event_categories,
            "sportsChannels": groups
        });
        *self.catalog_cache.lock().unwrap() = Some((catalog.clone(), Instant::now()));
        Ok(catalog)
    }

    fn sort_events(events: &mut [Value]) {
        events.sort_by(|a, b| {
            let ra = status_rank(a["status"].as_str().unwrap_or("upcoming"));
            let rb = status_rank(b["status"].as_str().unwrap_or("upcoming"));
            if ra != rb {
                return ra.cmp(&rb);
            }
            let pa = if ra < 2 && a["priority"].as_i64() == Some(1) { 1 } else { 0 };
            let pb = if rb < 2 && b["priority"].as_i64() == Some(1) { 1 } else { 0 };
            if pa != pb {
                return pb.cmp(&pa);
            }
            let sa = a["startMs"].as_i64().unwrap_or(0);
            let sb = b["startMs"].as_i64().unwrap_or(0);
            if ra == 0 || ra == 2 {
                sb.cmp(&sa)
            } else {
                let xa = if sa == 0 { i64::MAX } else { sa };
                let xb = if sb == 0 { i64::MAX } else { sb };
                xa.cmp(&xb)
            }
        });
    }

    fn refresh_statuses(catalog: &Value, now: i64) -> Value {
        let mut copy = catalog.clone();
        if let Some(events) = copy["events"].as_array_mut() {
            for ev in events.iter_mut() {
                let s = ev["startMs"].as_i64().unwrap_or(0);
                let e = ev["endMs"].as_i64().unwrap_or(0);
                ev["status"] = json!(compute_status(s, e, now));
            }
            Self::sort_events(events);
        }
        copy
    }

    pub fn load_channels(&self, category: &Value) -> Result<Vec<Value>, String> {
        let api = jstr(&category["api"]);
        if api.is_empty() {
            return Err("Grupo deportivo sin dirección de canales.".into());
        }
        let group_name = {
            let n = jstr(&category["name"]);
            if n.is_empty() { "Deportes".to_string() } else { n }
        };
        let raw = self.http_get(&api, None)?;
        let trimmed = raw.trim_start_matches('\u{feff}').trim();
        if trimmed.starts_with("#EXTM3U") || trimmed.contains("#EXTINF:") {
            return Ok(parse_m3u(trimmed, &group_name));
        }
        let decoded = decode_sports_payload(trimmed)?;
        let host = self.resolve_host(false);
        let list = if let Some(a) = decoded.as_array() {
            a.clone()
        } else {
            ["channels", "data", "links"]
                .iter()
                .find_map(|k| decoded[*k].as_array().cloned())
                .unwrap_or_default()
        };
        let mut out = Vec::new();
        for (i, row) in list.iter().enumerate() {
            let ch = if row["channel"].is_object() {
                row["channel"].clone()
            } else {
                row.clone()
            };
            if ch.get("visible").and_then(|v| v.as_bool()) == Some(false) {
                continue;
            }
            let name = ["name", "title"]
                .iter()
                .map(|k| jstr(&ch[*k]))
                .find(|s| !s.is_empty())
                .unwrap_or_else(|| format!("Canal {}", i + 1));
            let links = resolve_url(&host, &["links", "api"].iter().map(|k| jstr(&ch[*k])).find(|s| !s.is_empty()).unwrap_or_default());
            let direct = ["link", "url"].iter().map(|k| jstr(&ch[*k])).find(|s| !s.is_empty()).unwrap_or_default();
            out.push(json!({
                "id": format!("sch-{i}"),
                "name": name,
                "logo": resolve_url(&host, &["logo", "icon", "tvg-logo"].iter().map(|k| jstr(&ch[*k])).find(|s| !s.is_empty()).unwrap_or_default()),
                "group": group_name,
                "links": links,
                "url": direct,
                "raw": ch
            }));
        }
        Ok(out)
    }

    pub fn resolve_streams(&self, item: &Value) -> Result<Vec<Value>, String> {
        let links_url = jstr(&item["links"]);
        let direct_url = ["url", "link"]
            .iter()
            .map(|k| jstr(&item[*k]))
            .find(|s| !s.is_empty())
            .unwrap_or_default();
        if links_url.is_empty() && !direct_url.is_empty() {
            let raw = if item["raw"].is_object() { &item["raw"] } else { item };
            if let Some(norm) = Self::normalize_stream(raw, 0, &jstr(&item["name"])) {
                return Ok(vec![norm]);
            }
        }
        if links_url.is_empty() {
            return Err("Este evento aún no tiene señales disponibles.".into());
        }
        let raw_text = self.http_get(&links_url, None)?;
        let trimmed = raw_text.trim();
        let mut out = Vec::new();
        if trimmed.starts_with("#EXTM3U") {
            for (i, ch) in parse_m3u(trimmed, "Señal").iter().enumerate() {
                let raw = if ch["raw"].is_object() { &ch["raw"] } else { ch };
                if let Some(norm) = Self::normalize_stream(raw, i, &jstr(&ch["name"])) {
                    out.push(norm);
                }
            }
        } else {
            let decoded = decode_sports_payload(trimmed)?;
            let list = if let Some(a) = decoded.as_array() {
                a.clone()
            } else {
                ["links", "streams", "data", "channels"]
                    .iter()
                    .find_map(|k| decoded[*k].as_array().cloned())
                    .unwrap_or_else(|| vec![decoded])
            };
            for row in list {
                let entry = if row["link"].is_object() { row["link"].clone() } else { row };
                if entry.get("visible").and_then(|v| v.as_bool()) == Some(false) {
                    continue;
                }
                if let Some(norm) = Self::normalize_stream(&entry, out.len(), "") {
                    out.push(norm);
                }
            }
        }
        if out.is_empty() {
            return Err("Aún no hay señales activas para este partido. Intenta unos minutos antes del inicio.".into());
        }
        Ok(out)
    }

    fn normalize_stream(raw: &Value, index: usize, fallback_name: &str) -> Option<Value> {
        let mut name = ["name", "title"]
            .iter()
            .map(|k| jstr(&raw[*k]))
            .find(|s| !s.is_empty())
            .unwrap_or_default();
        if name.is_empty() {
            name = if !fallback_name.is_empty() {
                fallback_name.to_string()
            } else {
                format!("Señal {}", index + 1)
            };
        }
        let url_field = ["link", "url"]
            .iter()
            .map(|k| jstr(&raw[*k]))
            .find(|s| !s.is_empty())
            .unwrap_or_default();
        let playlist = jstr(&raw["playlist"]);
        let channel = jstr(&raw["channel"]);
        let token_api = &raw["tokenApi"];
        if url_field.is_empty() && playlist.is_empty() && token_api.is_null() {
            return None;
        }
        let (base_url, pipe_hdrs) = split_pipe_url(&url_field);
        let mut headers = HashMap::new();
        merge_header_val(&raw["headers"], &mut headers);
        headers.extend(pipe_hdrs);
        let drm = parse_drm(raw);
        let api_val = ["api", "drmlicense"]
            .iter()
            .map(|k| jstr(&raw[*k]))
            .find(|s| !s.is_empty())
            .unwrap_or_default();
        Some(json!({
            "index": index,
            "name": name,
            "url": base_url,
            "rawUrl": url_field,
            "headers": headers,
            "drm": drm,
            "tokenApi": token_api,
            "playlist": playlist,
            "channel": channel,
            "scheme": raw["scheme"],
            "api": api_val
        }))
    }

    pub fn resolve_stream(&self, stream: &Value) -> Result<(String, HashMap<String, String>, Value), String> {
        let raw_url = ["rawUrl", "url", "link"]
            .iter()
            .map(|k| jstr(&stream[*k]))
            .find(|s| !s.is_empty())
            .unwrap_or_default();
        let (mut url, mut headers) = split_pipe_url(&raw_url);
        let mut merged_hdrs = HashMap::new();
        merge_header_val(&stream["headers"], &mut merged_hdrs);
        merged_hdrs.extend(headers);
        headers = merged_hdrs;

        let mut drm = if stream["drm"].is_object() {
            stream["drm"].clone()
        } else {
            parse_drm(stream)
        };

        // 1. Playlist + channel lookup
        let playlist = jstr(&stream["playlist"]);
        let channel_name = jstr(&stream["channel"]);
        if !playlist.is_empty() && !channel_name.is_empty() {
            let m3u = self.http_get(&playlist, Some(&headers))?;
            let entries = parse_m3u(&m3u, "Playlist");
            let target = channel_name.to_lowercase();
            let matched = entries
                .iter()
                .find(|e| jstr(&e["name"]).to_lowercase() == target)
                .or_else(|| entries.iter().find(|e| jstr(&e["name"]).to_lowercase().contains(&target)))
                .ok_or("No se encontró el canal en la lista deportiva.")?;
            let raw_ch = if matched["raw"].is_object() { &matched["raw"] } else { matched };
            let (ch_url, ch_hdrs) = split_pipe_url(&jstr(&raw_ch["url"]));
            url = ch_url;
            merge_header_val(&raw_ch["headers"], &mut headers);
            headers.extend(ch_hdrs);
            let ch_drm = parse_drm(raw_ch);
            if !ch_drm.is_null() {
                drm = ch_drm;
            }
        }

        // 2. tokenApi (ls, json, sp, embed)
        let token_spec = if stream["tokenApi"].is_object() {
            Some(stream["tokenApi"].clone())
        } else if let Some(s) = stream["tokenApi"].as_str() {
            serde_json::from_str::<Value>(s.trim()).ok()
        } else {
            None
        };

        if let Some(spec) = token_spec {
            let ttype = jstr(&spec["type"]).to_lowercase();
            if ttype == "ls" {
                let ip_api = {
                    let s = jstr(&spec["ip_api"]);
                    if s.is_empty() { DEFAULT_LS_IP_API.to_string() } else { s }
                };
                let ip_resp = self.http_get(&ip_api, None)?.trim().to_string();
                let ip = if ip_resp.starts_with('{') {
                    serde_json::from_str::<Value>(&ip_resp)
                        .ok()
                        .map(|o| {
                            let a = jstr(&o["ip"]);
                            if !a.is_empty() { a } else { jstr(&o["query"]) }
                        })
                        .unwrap_or(ip_resp)
                } else {
                    ip_resp
                };
                let default_str = {
                    let s = jstr(&spec["default_string"]);
                    if s.is_empty() { DEFAULT_LS_STRING.to_string() } else { s }
                };
                let mut seg = jstr(&spec["segment"]);
                if seg.is_empty() {
                    let clean = url.split('?').next().unwrap_or(&url);
                    let parts: Vec<&str> = clean.split('/').filter(|p| !p.is_empty()).collect();
                    if parts.len() >= 2 {
                        seg = parts[parts.len() - 2].to_string();
                    } else if let Some(last) = parts.last() {
                        seg = (*last).to_string();
                    }
                }
                let now_sec = (now_ms() / 1000) as u64;
                let exp_sec = now_sec + 77;
                let sig = sha256_hex(format!("{seg}{default_str}{now_sec}{ip}").as_bytes());
                let sep = if url.contains('?') { '&' } else { '?' };
                url = format!("{url}{sep}token={sig}-{exp_sec}-{now_sec}");
            } else if ttype == "json" || ttype == "sp" {
                let api_raw = ["api", "url"]
                    .iter()
                    .map(|k| jstr(&spec[*k]))
                    .find(|s| !s.is_empty())
                    .ok_or("API de token deportiva vacía.")?;
                let (api_url, mut req_hdrs) = split_pipe_url(&api_raw);
                merge_header_val(&spec["headers"], &mut req_hdrs);
                let method = ["request_type", "method"]
                    .iter()
                    .map(|k| jstr(&spec[*k]).to_uppercase())
                    .find(|s| !s.is_empty())
                    .unwrap_or_else(|| "GET".into());
                let raw_body = if !spec["request_body"].is_null() {
                    &spec["request_body"]
                } else {
                    &spec["body"]
                };
                let resp = if method == "POST" || (!raw_body.is_null() && !jstr(raw_body).is_empty()) {
                    let mut req = self.agent.post(&api_url).set("User-Agent", PLAYER_UA);
                    for (k, v) in &req_hdrs {
                        req = req.set(k, v);
                    }
                    if jstr(&spec["request_body_type"]).eq_ignore_ascii_case("json") {
                        req = req.set("Content-Type", "application/json");
                    }
                    let body_str = if raw_body.is_string() {
                        raw_body.as_str().unwrap_or("{}").to_string()
                    } else if raw_body.is_null() {
                        "{}".to_string()
                    } else {
                        raw_body.to_string()
                    };
                    req.send_string(&body_str)
                        .map_err(|e| format!("Token POST error: {e}"))?
                        .into_string()
                        .map_err(|e| e.to_string())?
                } else {
                    self.http_get(&api_url, Some(&req_hdrs))?
                };
                let trimmed = resp.trim();
                let obj = if trimmed.starts_with('{') {
                    serde_json::from_str::<Value>(trimmed).map_err(|e| e.to_string())?
                } else if ttype == "sp" {
                    decode_sp_payload(trimmed)?
                } else {
                    decode_sports_payload(trimmed)?
                };
                let link_key = jstr(&spec["link_key"]);
                let mut link_val = if !link_key.is_empty() {
                    read_nested_str(&obj, &link_key)
                } else {
                    String::new()
                };
                if link_val.is_empty() {
                    for cand in ["playback_url", "url", "link", "stream", "file", "hls", "mpd"] {
                        link_val = read_nested_str(&obj, cand);
                        if !link_val.is_empty() {
                            break;
                        }
                    }
                }
                let (parsed_u, parsed_h) = split_pipe_url(&link_val);
                if !parsed_u.is_empty() {
                    url = parsed_u;
                }
                headers.extend(parsed_h);
                merge_header_val(&obj["headers"], &mut headers);
                let tdrm = parse_drm(&obj);
                if !tdrm.is_null() {
                    drm = tdrm;
                }
            } else if ttype == "embed" {
                let target = ["api", "url"]
                    .iter()
                    .map(|k| jstr(&spec[*k]))
                    .find(|s| !s.is_empty())
                    .unwrap_or_else(|| url.clone());
                let (page_url, page_hdrs) = split_pipe_url(&target);
                let mut eh = headers.clone();
                eh.extend(page_hdrs);
                if let Ok(html) = self.http_get(&page_url, Some(&eh)) {
                    if let Some(extracted) = extract_embedded_media(&html, &page_url) {
                        let (eu, eh2) = split_pipe_url(&extracted);
                        url = eu;
                        headers.extend(eh2);
                        headers.entry("Referer".into()).or_insert_with(|| page_url.clone());
                        if let Ok(pu) = url::Url::parse(&page_url) {
                            let origin = format!("{}://{}", pu.scheme(), pu.host_str().unwrap_or(""));
                            headers.entry("Origin".into()).or_insert(origin);
                        }
                    }
                }
            }
        }

        if url.trim().is_empty() {
            return Err("La señal seleccionada no entregó una dirección reproducible.".into());
        }
        headers
            .entry("User-Agent".into())
            .or_insert_with(|| PLAYER_UA.to_string());
        Ok((url, headers, drm))
    }
}
