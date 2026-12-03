use crate::crypto::{content_id, md5_hex, normalize_text, xuper_decode, xuper_encode, xuper_sign_o3};
use regex::Regex;
use serde_json::{json, Value};
use std::collections::{HashMap, HashSet};
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};
use uuid::Uuid;

pub const XUPER_APP: &str = "com.android.msandroid";
pub const XUPER_VERSION: &str = "49920";
pub const XUPER_SYSTEM_VERSION: &str = "2024-12-06 10:43:45_33_13_";
const XUPER_HOSTS: &[&str] = &[
    "edastu.udigkkrc.com",
    "brkhzs.udigkkrc.com",
    "osuhk.m3x8o50te.com",
    "oogoy.f30c96w8.com",
];

const BOOTSTRAP_LIVE_JSON: &str = include_str!("../../config/xuper-live-bootstrap.json");

fn now_ms() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .unwrap_or_default()
        .as_millis() as u64
}

fn json_text(v: &Value) -> String {
    match v {
        Value::String(s) => s.clone(),
        Value::Number(n) => n.to_string(),
        _ => String::new(),
    }
}

fn first_str(row: &Value, keys: &[&str]) -> String {
    keys.iter()
        .map(|k| json_text(&row[*k]))
        .find(|s| !s.is_empty())
        .unwrap_or_default()
}

fn pick_image(row: &Value) -> String {
    for list in ["posterList", "imageList"] {
        if let Some(images) = row[list].as_array() {
            let picked = images
                .iter()
                .find(|r| first_str(r, &["fileType", "imageType", "type"]) == "icon")
                .or_else(|| images.iter().find(|r| !json_text(&r["fileUrl"]).is_empty()));
            if let Some(p) = picked {
                let u = json_text(&p["fileUrl"]);
                if !u.is_empty() {
                    return u;
                }
            }
        }
    }
    first_str(row, &["posterUrl", "poster", "icon", "cover", "stream_icon"])
}

fn is_series_asset(raw: &Value) -> bool {
    let pt = json_text(&raw["programType"]).trim().to_lowercase();
    if pt == "teleplay" || pt == "series" || pt == "tv" {
        return true;
    }
    let vol = raw["volumnCount"]
        .as_i64()
        .or_else(|| raw["volumeCount"].as_i64())
        .unwrap_or(0);
    vol > 1
}

fn encode_path_segments(media: &str) -> String {
    media
        .split('/')
        .map(|seg| {
            let mut out = String::new();
            for b in seg.as_bytes() {
                let c = *b as char;
                if c.is_ascii_alphanumeric() || matches!(c, '-' | '_' | '.' | '~') {
                    out.push(c);
                } else {
                    out.push_str(&format!("%{:02X}", b));
                }
            }
            out
        })
        .collect::<Vec<_>>()
        .join("/")
}

#[derive(Default)]
struct SessionState {
    sn: String,
    user_id: String,
    token: String,
}

struct CachedValue {
    data: Value,
    at: Instant,
}

pub struct StreamResolved {
    pub url: String,
    pub headers: HashMap<String, String>,
    pub kind: String,
}

pub struct XuperClient {
    agent: ureq::Agent,
    session: Mutex<SessionState>,
    aliases: Mutex<HashMap<String, String>>,
    episode_parents: Mutex<HashMap<String, String>>,
    category_codes: Mutex<HashMap<String, String>>,
    trees: Mutex<HashMap<String, CachedValue>>,
    catalogs: Mutex<HashMap<String, CachedValue>>,
    slb_cache: Mutex<Option<(Vec<Value>, Instant)>>,
    live_bootstrap: Value,
}

impl XuperClient {
    pub fn new() -> Arc<Self> {
        let agent = ureq::AgentBuilder::new()
            .timeout_connect(Duration::from_secs(7))
            .timeout_read(Duration::from_secs(12))
            .redirects(0)
            .build();

        let bootstrap: Value =
            serde_json::from_str(BOOTSTRAP_LIVE_JSON).unwrap_or_else(|_| json!({"categories":[],"channels":[]}));
        let mut alias_map = HashMap::new();
        if let Some(chans) = bootstrap["channels"].as_array() {
            for ch in chans {
                let raw = json_text(&ch["xuper_id"]);
                let local = json_text(&ch["stream_id"]);
                if !raw.is_empty() && !local.is_empty() {
                    alias_map.insert(local, raw);
                }
            }
        }

        Arc::new(Self {
            agent,
            session: Mutex::new(SessionState::default()),
            aliases: Mutex::new(alias_map),
            episode_parents: Mutex::new(HashMap::new()),
            category_codes: Mutex::new(HashMap::new()),
            trees: Mutex::new(HashMap::new()),
            catalogs: Mutex::new(HashMap::new()),
            slb_cache: Mutex::new(None),
            live_bootstrap: bootstrap,
        })
    }

    pub fn remember(&self, raw_id: &str) -> String {
        let local = content_id(raw_id);
        self.aliases
            .lock()
            .unwrap()
            .entry(local.clone())
            .or_insert_with(|| raw_id.to_string());
        local
    }

    pub fn raw_id(&self, local_or_raw: &str) -> String {
        self.aliases
            .lock()
            .unwrap()
            .get(local_or_raw)
            .cloned()
            .unwrap_or_else(|| local_or_raw.to_string())
    }

    pub fn bootstrap_live(&self) -> Value {
        let categories = self.live_bootstrap["categories"]
            .as_array()
            .cloned()
            .unwrap_or_default();
        let channels: Vec<Value> = self.live_bootstrap["channels"]
            .as_array()
            .map(|arr| {
                arr.iter()
                    .map(|ch| {
                        json!({
                            "kind": "live",
                            "id": json_text(&ch["stream_id"]),
                            "xuper_id": json_text(&ch["xuper_id"]),
                            "name": json_text(&ch["name"]),
                            "poster": json_text(&ch["stream_icon"]),
                            "category": json_text(&ch["category_id"]),
                        })
                    })
                    .collect()
            })
            .unwrap_or_default();
        json!({
            "categories": categories,
            "items": channels,
        })
    }

    fn http_post(&self, path: &str, input: &Value, sn: &str) -> Result<Value, String> {
        let mut payload = input.clone();
        if let Some(map) = payload.as_object_mut() {
            map.insert("apkVersion".into(), json!(XUPER_VERSION));
            map.insert("sysVersion".into(), json!(XUPER_SYSTEM_VERSION));
            map.insert("appId".into(), json!(XUPER_APP));
            map.insert("sn".into(), json!(sn));
            map.insert("loginType".into(), json!("2"));
            map.insert("appLanguage".into(), json!("en"));
            map.insert("hardwareInfo".into(), json!("ranchu"));
            map.insert("model".into(), json!("sdk_gphone64_arm64"));
            map.insert("product".into(), json!("sdk_gphone64_arm64"));
            map.insert("cpu".into(), json!("arm64-v8a"));
            map.insert("B29".into(), json!(""));
            map.insert("reserve1".into(), json!(""));
            map.insert("deviceToken".into(), json!(""));
            map.insert("drmId".into(), json!(""));
            map.insert("sdkVer".into(), json!(33));
        }

        let encoded = xuper_encode(&payload)?;
        let mut last_err = "No se pudo conectar con los servidores de XUPER TV.".to_string();

        for host in XUPER_HOSTS {
            let url = format!("https://{host}/api/portalCore/{path}");
            let trace = Uuid::new_v4().to_string();
            let meta = md5_hex(format!("{trace}213f24ac-14b7-4c03-a209-383ead1b014f").as_bytes());

            let resp = self
                .agent
                .post(&url)
                .set("X-Request-Trace", &trace)
                .set("X-Client-Meta", &meta)
                .set("apk", XUPER_APP)
                .set("apkVer", XUPER_VERSION)
                .set("spkgVer", XUPER_SYSTEM_VERSION)
                .set("User-Agent", "okhttp/3.12.12")
                .set("Content-Type", "application/json;charset=utf-8")
                .send_string(&encoded);

            match resp {
                Ok(r) => {
                    let body = r
                        .into_string()
                        .map_err(|e| format!("Error leyendo respuesta del portal: {e}"))?;
                    let answer: Value = serde_json::from_str(&body)
                        .map_err(|_| "Respuesta JSON inválida del portal.".to_string())?;
                    let code = json_text(&answer["returnCode"]);
                    if !code.is_empty() && code != "0" {
                        return Err(format!("PORTAL:{code}"));
                    }
                    if let Some(data_str) = answer["data"].as_str() {
                        return xuper_decode(data_str);
                    }
                    if answer["data"].is_object() {
                        return Ok(answer["data"].clone());
                    }
                    return Ok(answer);
                }
                Err(e) => {
                    last_err = format!("Error conectando con {host}: {e}");
                }
            }
        }
        Err(last_err)
    }

    fn ensure_session(&self) -> Result<(String, String, String), String> {
        {
            let st = self.session.lock().unwrap();
            if !st.token.is_empty() {
                return Ok((st.sn.clone(), st.user_id.clone(), st.token.clone()));
            }
        }

        let mut fp = json!({
            "board": "goldfish_arm64",
            "brand": "google",
            "cpuAbi": "arm64-v8a",
            "device": "emu64a",
            "diskInfo": "8GB",
            "display": "sdk_gphone64_arm64",
            "fingerprint": "google/sdk_gphone64_arm64/emu64a:14/UE1A.230829.036/11228894:user/release-keys",
            "hardware": "ranchu",
            "host": "abfarm",
            "manufacturer": "Google",
            "ramSize": "4GB",
            "romSize": "8GB",
            "tags": "release-keys",
            "verId": ""
        });
        for key in ["androidId", "cpuId", "serialNumber", "etheMac", "gatewayMac", "wifiMac"] {
            let val: String = Uuid::new_v4()
                .simple()
                .to_string()
                .chars()
                .take(16)
                .collect();
            fp[key] = json!(val);
        }

        let mint = self.http_post("v3/snToken", &fp, "")?;
        let sn_token = json_text(&mint["snToken"]);
        if sn_token.is_empty() {
            return Err("El portal no entregó una sesión anónima.".into());
        }
        let mut sn = json_text(&mint["sn"]);
        if sn.is_empty() {
            sn = md5_hex(format!("{sn_token}ntFT65w6itH!lHCPw7D=@qnsFC5adD28").as_bytes());
        }

        let active = self.http_post(
            "v8/active",
            &json!({
                "snToken": sn_token,
                "authVersion": "",
                "authCode": "",
                "preCode": "",
                "macAddr": "02:00:00:00:00:00",
                "reserve1": "",
                "openNum": 4,
                "channel": "default",
                "matadata": "",
                "signdata": ""
            }),
            &sn,
        )?;

        let token = json_text(&active["userToken"]);
        let user_id = json_text(&active["userId"]);
        if token.is_empty() {
            return Err("El portal no autorizó la sesión anónima.".into());
        }

        let mut st = self.session.lock().unwrap();
        st.sn = sn.clone();
        st.user_id = user_id.clone();
        st.token = token.clone();
        Ok((sn, user_id, token))
    }

    pub fn call(&self, path: &str, body: Value) -> Result<Value, String> {
        for attempt in 0..2 {
            let (sn, user_id, token) = self.ensure_session()?;
            let mut payload = body.clone();
            if let Some(map) = payload.as_object_mut() {
                map.insert("portalCode".into(), json!("masnew"));
                map.insert("userId".into(), json!(user_id));
                map.insert("userToken".into(), json!(token));
            }
            match self.http_post(path, &payload, &sn) {
                Ok(v) => return Ok(v),
                Err(e) if attempt == 0 && (e.contains("aaa100027") || e.contains("aaa100028")) => {
                    let mut st = self.session.lock().unwrap();
                    st.token.clear();
                    st.user_id.clear();
                }
                Err(e) => return Err(e),
            }
        }
        Err("No se pudo renovar la sesión con XUPER TV.".into())
    }

    fn tree_by_code(&self, column_code: &str) -> Result<Vec<Value>, String> {
        {
            let guard = self.trees.lock().unwrap();
            if let Some(hit) = guard.get(column_code) {
                if hit.at.elapsed() < Duration::from_secs(600) {
                    if let Some(arr) = hit.data.as_array() {
                        return Ok(arr.clone());
                    }
                }
            }
        }
        let mut combined = Vec::new();
        let mut seen = HashSet::new();
        let max_pages = if column_code == "masnew_live" { 1 } else { 3 };
        for page in 1..=max_pages {
            let resp = match self.call(
                "getNextColumns",
                json!({
                    "columnCode": column_code,
                    "pageNum": page,
                    "pageSize": 60,
                    "version": ""
                }),
            ) {
                Ok(r) => r,
                Err(e) if page == 1 => return Err(e),
                Err(_) => break,
            };
            let rows = resp["recommendList"].as_array().cloned().unwrap_or_default();
            if rows.is_empty() {
                break;
            }
            let mut added = 0;
            for (idx, row) in rows.iter().enumerate() {
                let cid = json_text(&row["columnId"]).trim().to_string();
                let code = first_str(row, &["code", "columnCode"]).trim().to_string();
                let key = if !cid.is_empty() {
                    cid.clone()
                } else if !code.is_empty() {
                    code.clone()
                } else {
                    format!("p{page}_{idx}_{}", json_text(&row["name"]))
                };
                if seen.insert(key) {
                    if !cid.is_empty() && !code.is_empty() && code != column_code {
                        self.category_codes.lock().unwrap().insert(cid, code);
                    }
                    combined.push(row.clone());
                    added += 1;
                }
            }
            if added == 0 || rows.len() < 60 {
                break;
            }
        }
        self.trees.lock().unwrap().insert(
            column_code.to_string(),
            CachedValue {
                data: Value::Array(combined.clone()),
                at: Instant::now(),
            },
        );
        Ok(combined)
    }

    fn map_item(&self, kind: &str, row: &Value, category: &str) -> Option<Value> {
        let raw_id = if kind == "live" {
            first_str(row, &["channelCode", "contentId"])
        } else {
            first_str(row, &["contentId", "id"])
        };
        if raw_id.is_empty() {
            return None;
        }
        let local_id = self.remember(&raw_id);
        let year_str: String = first_str(row, &["releaseTime", "releaseDate", "year"])
            .chars()
            .take(4)
            .collect();
        Some(json!({
            "kind": kind,
            "id": local_id,
            "xuper_id": raw_id,
            "name": first_str(row, &["name", "title"]),
            "poster": pick_image(row),
            "category": category,
            "year": year_str,
            "rating": first_str(row, &["score", "rating"]),
        }))
    }

    pub fn load_catalog(&self, kind: &str, force: bool) -> Result<Value, String> {
        if !force {
            let guard = self.catalogs.lock().unwrap();
            if let Some(hit) = guard.get(kind) {
                if hit.at.elapsed() < Duration::from_secs(600) {
                    return Ok(hit.data.clone());
                }
            }
        }

        if kind == "live" {
            let boot = self.bootstrap_live();
            if !force && boot["items"].as_array().map(|a| !a.is_empty()).unwrap_or(false) {
                return Ok(boot);
            }
            // Refresh live from portal
            let rows = self.tree_by_code("masnew_live")?;
            let mut categories = Vec::new();
            let mut items = Vec::new();
            let mut seen_ch = HashSet::new();
            for (idx, row) in rows.iter().enumerate() {
                let cid = json_text(&row["columnId"]);
                let cid = if cid.is_empty() {
                    (idx + 1).to_string()
                } else {
                    cid
                };
                let cname = json_text(&row["name"]);
                let label = if cname == "ChannelList" || cname.is_empty() {
                    "Todos".to_string()
                } else {
                    cname
                };
                categories.push(json!({"category_id": cid, "category_name": label}));
                if let Ok(col_num) = cid.parse::<i64>() {
                    for page in 1..=6 {
                        let res = match self.call(
                            "v6/getLiveData",
                            json!({
                                "columnId": col_num,
                                "dataVersion": "",
                                "pageSize": 250,
                                "pageNum": page,
                                "expireTimeStr": ""
                            }),
                        ) {
                            Ok(v) => v,
                            Err(_) => break,
                        };
                        let ch_list = res["channelList"].as_array().cloned().unwrap_or_default();
                        let count = ch_list.len();
                        for ch in ch_list {
                            if let Some(mapped) = self.map_item("live", &ch, &cid) {
                                let id = json_text(&mapped["id"]);
                                if seen_ch.insert(id) {
                                    items.push(mapped);
                                }
                            }
                        }
                        if count < 250 {
                            break;
                        }
                    }
                }
            }
            let out = if items.is_empty() {
                boot
            } else {
                json!({"categories": categories, "items": items})
            };
            self.catalogs.lock().unwrap().insert(
                kind.to_string(),
                CachedValue {
                    data: out.clone(),
                    at: Instant::now(),
                },
            );
            return Ok(out);
        }

        let want_series = kind == "series";
        let root_code = if want_series { "masnew_series" } else { "masnew_movies" };
        let rows = self.tree_by_code(root_code)?;
        let mut categories = Vec::new();
        let mut seen_cat = HashSet::new();
        let mut items: Vec<Value> = Vec::new();
        let mut index_by_id: HashMap<String, usize> = HashMap::new();

        let mut push_row = |row: &Value, fallback_prefix: &str, idx: usize, filter_kind: bool| {
            let assets = row["assetList"].as_array().cloned().unwrap_or_default();
            let filtered: Vec<&Value> = if filter_kind {
                assets
                    .iter()
                    .filter(|a| is_series_asset(a) == want_series)
                    .collect()
            } else {
                assets.iter().collect()
            };
            if filter_kind && filtered.is_empty() {
                return;
            }
            let mut cid = json_text(&row["columnId"]);
            if cid.is_empty() {
                cid = format!("{fallback_prefix}_{}", idx + 1);
            }
            let mut label = json_text(&row["name"]).trim().to_string();
            if label.is_empty() {
                label = match fallback_prefix {
                    "masnew_anime" => "Anime".into(),
                    "masnew_kids" => "Infantil y Animación".into(),
                    "masnew_featured" => "Destacados".into(),
                    _ => "Catálogo".into(),
                };
            }
            if seen_cat.insert(cid.clone()) {
                categories.push(json!({"category_id": cid, "category_name": label}));
            }
            for asset in filtered {
                if let Some(mut mapped) = self.map_item(kind, asset, &cid) {
                    let id = json_text(&mapped["id"]);
                    if let Some(&pos) = index_by_id.get(&id) {
                        let existing_cats = json_text(&items[pos]["categories"]);
                        let tag = format!("|{cid}|");
                        if !existing_cats.contains(&tag) {
                            let next = if existing_cats.is_empty() {
                                format!("|{}|{cid}|", json_text(&items[pos]["category"]))
                            } else {
                                format!("{existing_cats}{cid}|")
                            };
                            items[pos]["categories"] = json!(next);
                        }
                    } else {
                        mapped["categories"] = json!(format!("|{cid}|"));
                        index_by_id.insert(id, items.len());
                        items.push(mapped);
                    }
                }
            }
        };

        for (i, r) in rows.iter().enumerate() {
            push_row(r, root_code, i, false);
        }
        for extra in ["masnew_kids", "masnew_anime", "masnew_featured"] {
            if let Ok(extra_rows) = self.tree_by_code(extra) {
                for (i, r) in extra_rows.iter().enumerate() {
                    push_row(r, extra, i, true);
                }
            }
        }

        let out = json!({"categories": categories, "items": items});
        self.catalogs.lock().unwrap().insert(
            kind.to_string(),
            CachedValue {
                data: out.clone(),
                at: Instant::now(),
            },
        );
        Ok(out)
    }

    pub fn search(&self, query: &str, page: i64) -> Result<Value, String> {
        let q = query.trim();
        if q.is_empty() {
            return Ok(json!({"items": [], "live": []}));
        }
        let norm_q = normalize_text(q);
        // 1. Local Live TV match
        let boot = self.bootstrap_live();
        let live_matches: Vec<Value> = boot["items"]
            .as_array()
            .map(|arr| {
                arr.iter()
                    .filter(|ch| normalize_text(&json_text(&ch["name"])).contains(&norm_q))
                    .take(40)
                    .cloned()
                    .collect()
            })
            .unwrap_or_default();

        // 2. Global cloud search across entire XUPER portal (v3/searchByName)
        let mut resp = self.call(
            "v3/searchByName",
            json!({
                "value": q,
                "type": "1",
                "columnId": "",
                "filter": "",
                "pageNum": page.max(1),
                "pageSize": 50
            }),
        )?;
        let mut raw_assets = extract_search_assets(&resp);
        if raw_assets.is_empty() && page <= 1 {
            if let Ok(alt) = self.call(
                "v3/searchByName",
                json!({
                    "value": q,
                    "type": "0",
                    "columnId": "",
                    "filter": "",
                    "pageNum": 1,
                    "pageSize": 50
                }),
            ) {
                raw_assets = extract_search_assets(&alt);
                if !raw_assets.is_empty() {
                    resp = alt;
                }
            }
        }

        let mut items = Vec::new();
        let mut seen = HashSet::new();
        for asset in raw_assets {
            let cid = first_str(&asset, &["contentId", "id"]);
            if cid.is_empty() || !seen.insert(cid) {
                continue;
            }
            let kind = if is_series_asset(&asset) { "series" } else { "movie" };
            if let Some(mapped) = self.map_item(kind, &asset, "") {
                items.push(mapped);
            }
        }
        let total = resp["totalSize"].as_i64().unwrap_or(items.len() as i64);
        Ok(json!({
            "items": items,
            "live": live_matches,
            "total": total,
            "hasMore": items.len() >= 50
        }))
    }

    pub fn expand_category(&self, kind: &str, category_id: &str, category_name: &str, page: i64) -> Result<Value, String> {
        let want_series = kind == "series";
        let mut raw_assets = Vec::new();
        let mut seen = HashSet::new();
        let col_code = self.category_codes.lock().unwrap().get(category_id).cloned();

        if let Some(code) = col_code {
            if let Ok(sub) = self.call(
                "getNextColumns",
                json!({"columnCode": code, "pageNum": page.max(1), "pageSize": 60, "version": ""}),
            ) {
                if let Some(rows) = sub["recommendList"].as_array() {
                    for r in rows {
                        if let Some(list) = r["assetList"].as_array() {
                            for a in list {
                                if is_series_asset(a) == want_series {
                                    let cid = first_str(a, &["contentId", "id"]);
                                    if !cid.is_empty() && seen.insert(cid) {
                                        raw_assets.push(a.clone());
                                    }
                                }
                            }
                        }
                    }
                }
                if let Some(direct) = sub["assetList"].as_array() {
                    for a in direct {
                        if is_series_asset(a) == want_series {
                            let cid = first_str(a, &["contentId", "id"]);
                            if !cid.is_empty() && seen.insert(cid) {
                                raw_assets.push(a.clone());
                            }
                        }
                    }
                }
            }
        }

        if category_id.bytes().all(|b| b.is_ascii_digit()) && !category_id.is_empty() {
            if let Ok(resp) = self.call(
                "v3/searchByName",
                json!({
                    "value": "",
                    "type": "1",
                    "columnId": category_id,
                    "filter": "",
                    "pageNum": page.max(1),
                    "pageSize": 50
                }),
            ) {
                for a in extract_search_assets(&resp) {
                    if is_series_asset(&a) == want_series {
                        let cid = first_str(&a, &["contentId", "id"]);
                        if !cid.is_empty() && seen.insert(cid) {
                            raw_assets.push(a);
                        }
                    }
                }
            }
        }

        if raw_assets.len() < 12 && !category_name.trim().is_empty() {
            if let Ok(resp) = self.call(
                "v3/searchByName",
                json!({
                    "value": category_name.trim(),
                    "type": "1",
                    "columnId": "",
                    "filter": "",
                    "pageNum": page.max(1),
                    "pageSize": 40
                }),
            ) {
                for a in extract_search_assets(&resp) {
                    if is_series_asset(&a) == want_series {
                        let cid = first_str(&a, &["contentId", "id"]);
                        if !cid.is_empty() && seen.insert(cid) {
                            raw_assets.push(a);
                        }
                    }
                }
            }
        }

        let items: Vec<Value> = raw_assets
            .iter()
            .filter_map(|a| self.map_item(kind, a, category_id))
            .collect();
        Ok(json!({
            "items": items,
            "hasMore": items.len() >= 40
        }))
    }

    fn fetch_item_asset(&self, raw_id: &str, series: bool) -> Result<Value, String> {
        let primary = if series { "0" } else { "1" };
        let fallback = if series { "1" } else { "0" };
        let req = |t: &str| {
            self.call(
                "v4/getItemData",
                json!({
                    "contentId": raw_id,
                    "type": t,
                    "sortType": "0",
                    "language": "en",
                    "macAddr": "02:00:00:00:00:00"
                }),
            )
        };
        if let Ok(resp) = req(primary) {
            if resp["assetData"].is_object() && !resp["assetData"].as_object().unwrap().is_empty() {
                return Ok(resp["assetData"].clone());
            }
        }
        let resp = req(fallback)?;
        Ok(resp["assetData"].clone())
    }

    pub fn detail(&self, kind: &str, id: &str) -> Result<Value, String> {
        let series = kind == "series";
        let raw = self.raw_id(id);
        let asset = self.fetch_item_asset(&raw, series)?;
        let info = json!({
            "id": id,
            "xuper_id": raw,
            "kind": kind,
            "name": first_str(&asset, &["name", "title"]),
            "plot": first_str(&asset, &["description", "synopsis"]),
            "rating": json_text(&asset["score"]),
            "year": first_str(&asset, &["releaseTime", "releaseDate"]).chars().take(4).collect::<String>(),
            "genre": json_text(&asset["categoryName"]),
            "cast": first_str(&asset, &["actors", "actorDisplay"]),
            "poster": pick_image(&asset),
        });

        if !series {
            return Ok(json!({"info": info, "seasons": []}));
        }

        let mut seasons: Vec<Value> = Vec::new();
        let mut loaded = HashSet::new();
        loaded.insert(raw.clone());

        let mut collect_season = |s_asset: &Value, s_num: i64| {
            let parent_cid = first_str(s_asset, &["contentId"]);
            let parent_raw = if parent_cid.is_empty() {
                raw.clone()
            } else {
                parent_cid
            };
            let mut eps = Vec::new();
            if let Some(list) = s_asset["simpleProgramList"].as_array() {
                for (i, ep) in list.iter().enumerate() {
                    let ep_raw = json_text(&ep["contentId"]);
                    if ep_raw.is_empty() {
                        continue;
                    }
                    let ep_id = self.remember(&ep_raw);
                    self.episode_parents
                        .lock()
                        .unwrap()
                        .insert(ep_id.clone(), parent_raw.clone());
                    let ep_num = ep["seriesNumber"].as_i64().unwrap_or((i + 1) as i64);
                    let ep_name = first_str(ep, &["name", "title"]);
                    eps.push(json!({
                        "id": ep_id,
                        "xuper_id": ep_raw,
                        "parent": parent_raw,
                        "season": s_num,
                        "number": ep_num,
                        "title": if ep_name.is_empty() { format!("Episodio {ep_num}") } else { ep_name },
                    }));
                }
            }
            if !eps.is_empty() {
                seasons.push(json!({
                    "season": s_num,
                    "episodes": eps
                }));
            }
        };

        let primary_season = asset["seasonNumber"].as_i64().filter(|&n| n > 0).unwrap_or(1);
        collect_season(&asset, primary_season);

        if let Some(same_list) = asset["sameSeasonSeriesList"].as_array() {
            for (idx, s) in same_list.iter().take(30).enumerate() {
                let sid = json_text(&s["contentId"]);
                if sid.is_empty() || !loaded.insert(sid.clone()) {
                    continue;
                }
                if let Ok(s_asset) = self.fetch_item_asset(&sid, true) {
                    let s_num = s["seasonNumber"]
                        .as_i64()
                        .filter(|&n| n > 0)
                        .or_else(|| s_asset["seasonNumber"].as_i64().filter(|&n| n > 0))
                        .unwrap_or((idx + 2) as i64);
                    collect_season(&s_asset, s_num);
                }
            }
        }
        seasons.sort_by_key(|s| s["season"].as_i64().unwrap_or(1));
        Ok(json!({"info": info, "seasons": seasons}))
    }

    fn slb_cdns(&self) -> Result<Vec<Value>, String> {
        {
            let guard = self.slb_cache.lock().unwrap();
            if let Some((cdns, at)) = guard.as_ref() {
                if at.elapsed() < Duration::from_secs(90) {
                    return Ok(cdns.clone());
                }
            }
        }
        let slb = self.call(
            "v14/getSlbInfo",
            json!({
                "hasPay": "0",
                "userIdentity": "1",
                "type": "merge",
                "appVer": XUPER_VERSION,
                "lang": "es",
                "encMediaSupported": 1,
                "liveCodeList": ["masnew_live"],
                "appParams": "",
                "reserve1": "02:00:00:00:00:00",
                "pipFlag": "0"
            }),
        )?;
        let cdns = slb["cdn_list"].as_array().cloned().unwrap_or_default();
        if !cdns.is_empty() {
            *self.slb_cache.lock().unwrap() = Some((cdns.clone(), Instant::now()));
        }
        Ok(cdns)
    }

    pub fn resolve_stream(&self, kind: &str, id: &str, parent_override: &str, rotate: usize) -> Result<StreamResolved, String> {
        let raw = self.raw_id(id);
        let mut license = String::new();
        let mut media = String::new();

        if kind == "live" {
            let play = self.call(
                "v4/startPlayLive",
                json!({"channelCode": raw, "columnId": 0, "type": "1"}),
            )?;
            let addresses: Vec<Value> = play["liveAddressList"]
                .as_array()
                .cloned()
                .unwrap_or_default()
                .into_iter()
                .filter(|r| !json_text(&r["license"]).is_empty())
                .collect();
            if !addresses.is_empty() {
                let chosen = &addresses[rotate % addresses.len()];
                license = json_text(&chosen["license"]);
                let play_code = json_text(&chosen["playCode"]);
                media = if play_code.is_empty() { raw.clone() } else { play_code };
            }
        } else {
            let parent = if !parent_override.is_empty() {
                parent_override.to_string()
            } else if kind == "series" {
                self.episode_parents
                    .lock()
                    .unwrap()
                    .get(id)
                    .cloned()
                    .unwrap_or_default()
            } else {
                String::new()
            };
            let play = self.call(
                "v10/startPlayVOD",
                json!({
                    "contentId": raw,
                    "seriesContentId": parent,
                    "startTime": 0,
                    "type": "1",
                    "columnId": 0,
                    "authType": ""
                }),
            )?;
            let episode = play["episodeList"]
                .as_array()
                .and_then(|a| a.first())
                .ok_or("El portal no devolvió pistas autorizadas.")?;
            let mut tracks: Vec<Value> = Vec::new();
            if let Some(groups) = episode["totalMovieList"].as_array() {
                for g in groups {
                    if let Some(list) = g["movieList"].as_array() {
                        tracks.extend(list.iter().cloned());
                    }
                }
            }
            tracks.sort_by_key(|t| {
                let codec = json_text(&t["encodeFormat"]).to_lowercase();
                if codec.contains("264") || codec.contains("avc") {
                    0
                } else {
                    1
                }
            });
            for track in tracks {
                if let Some(lics) = track["licenseList"].as_array() {
                    for l in lics {
                        let val = json_text(&l["license"]);
                        if !val.is_empty() {
                            license = val;
                            let ext = if json_text(&track["videoFormat"]).eq_ignore_ascii_case("ts") {
                                "ts"
                            } else {
                                "mp4"
                            };
                            media = format!("{}_media.{ext}", json_text(&track["contentId"]));
                            break;
                        }
                    }
                }
                if !license.is_empty() {
                    break;
                }
            }
        }

        if license.is_empty() || media.is_empty() {
            return Err("El servicio no entregó una pista autorizada para este título.".into());
        }

        let cdns = self.slb_cdns()?;
        let token_re = Regex::new(r"token=([0-9a-fA-F]{32})").unwrap();
        let mut candidates: Vec<(String, String)> = Vec::new();
        let wanted_tag = if kind == "live" { "live" } else { "vod" };

        for cdn in cdns {
            if json_text(&cdn["tag"]) != wanted_tag {
                continue;
            }
            let mut base = json_text(&cdn["main_addr"]);
            if base.is_empty() {
                continue;
            }
            if !base.contains("://") {
                base = format!("https://{base}");
            }
            while base.ends_with('/') {
                base.pop();
            }
            if kind == "live" {
                if let Ok(parsed) = url::Url::parse(&base) {
                    if let Some(host) = parsed.host_str() {
                        let port_str = parsed.port().map(|p| format!(":{p}")).unwrap_or_default();
                        base = format!("http://{host}{port_str}");
                    }
                }
            }
            if let Some(urls) = cdn["url_list"].as_array() {
                for entry in urls {
                    let mut auth = json_text(&entry["url"]);
                    let sign_type = json_text(&entry["sign_type"]);
                    if sign_type != "cfl" && !auth.contains("sign_type=cfl") {
                        continue;
                    }
                    if kind != "live" && json_text(&entry["tag"]) != "free" {
                        continue;
                    }
                    if kind == "live" {
                        let Some(cap) = token_re.captures(&auth) else {
                            continue;
                        };
                        let tok = &cap[1];
                        let moment = now_ms();
                        let sig = xuper_sign_o3(tok, moment);
                        auth.push_str(&format!(
                            "&sign2_method=sign_o3&instance=0&start_moment={moment}&sign2={sig}"
                        ));
                    }
                    let encoded_media = encode_path_segments(&media);
                    let upstream = if kind == "live" {
                        format!("{base}/live/{encoded_media}.m3u8")
                    } else {
                        format!("{base}/vod/{encoded_media}")
                    };
                    candidates.push((upstream, auth));
                }
            }
        }

        if candidates.is_empty() {
            return Err("El servicio no devolvió un servidor de vídeo compatible.".into());
        }

        let (upstream_url, auth) = &candidates[rotate % candidates.len()];
        let mut headers = HashMap::new();
        headers.insert("Content-Auth".into(), auth.clone());
        headers.insert("Content-License".into(), license);
        headers.insert("User-Agent".into(), "Ranger/4.9.4-17294ac0".into());
        headers.insert("App".into(), XUPER_APP.into());
        headers.insert("App-Version".into(), XUPER_VERSION.into());
        if kind == "live" {
            headers.insert("X-Buffer".into(), "0".into());
        }

        Ok(StreamResolved {
            url: upstream_url.clone(),
            headers,
            kind: kind.to_string(),
        })
    }

    pub fn ping(&self) -> Result<u64, String> {
        let start = Instant::now();
        self.call(
            "getNextColumns",
            json!({"columnCode": "masnew_live", "pageNum": 1, "pageSize": 1, "version": ""}),
        )?;
        Ok(start.elapsed().as_millis() as u64)
    }
}

fn extract_search_assets(resp: &Value) -> Vec<Value> {
    let mut out = Vec::new();
    if let Some(groups) = resp["searchItemList"].as_array() {
        for g in groups {
            if let Some(list) = g["itemList"].as_array() {
                out.extend(list.iter().cloned());
            } else if !json_text(&g["contentId"]).is_empty() {
                out.push(g.clone());
            }
        }
    }
    if out.is_empty() {
        for key in ["itemList", "assetList", "dataList"] {
            if let Some(list) = resp[key].as_array() {
                out.extend(list.iter().cloned());
            }
        }
    }
    out
}
