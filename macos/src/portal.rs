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
    "mptec.dhkrxuzcy.com",
    "ftmrmy.jdfey0cd.com",
    "fuxok.nguvmqhpk.com",
    "eajmnp.hcgv1dt8.com",
    "hinumz.a878kkoyc.com",
    "krdwvd.swcaw7qx.com",
];

const BROWSE_VOWEL_SHARDS: &[&str] = &["a", "e", "o", "i", "u"];
const BROWSE_DIGIT_SHARDS: &[&str] = &["1", "2", "3", "0", "4", "5", "6", "7", "8", "9"];

const GENRE_CATALOG: &[(&str, &str)] = &[
    ("Action", "Acción"),
    ("Comedy", "Comedia"),
    ("Drama", "Drama"),
    ("Horror", "Terror"),
    ("Thriller", "Suspenso"),
    ("Science Fiction", "Ciencia Ficción"),
    ("Animation", "Animación"),
    ("Adventure", "Aventura"),
    ("Romance", "Romance"),
    ("Crime", "Crimen"),
    ("Fantasy", "Fantasía"),
    ("Family", "Familiar"),
    ("Mystery", "Misterio"),
    ("Documentary", "Documental"),
    ("War", "Guerra"),
    ("Western", "Western"),
    ("Musical", "Musical"),
    ("Sport", "Deportes"),
];

fn canonical_genre_for_label(label: &str) -> Option<&'static str> {
    let norm = normalize_text(label);
    if norm.is_empty() {
        return None;
    }
    let checks: &[(&str, &[&str])] = &[
        ("Action", &["accion", "action"]),
        ("Comedy", &["comedia", "comedy"]),
        ("Drama", &["drama"]),
        ("Horror", &["terror", "horror", "miedo"]),
        ("Thriller", &["suspenso", "thriller", "suspense"]),
        ("Science Fiction", &["ciencia ficcion", "sci fi", "scifi", "science fiction", "ficcion"]),
        ("Animation", &["animacion", "animation", "anime", "caricatura"]),
        ("Adventure", &["aventura", "adventure"]),
        ("Romance", &["romance", "romantica", "amor"]),
        ("Crime", &["crimen", "crime", "policial", "mafia"]),
        ("Fantasy", &["fantasia", "fantasy"]),
        ("Family", &["familiar", "family", "infantil", "kids", "ninos"]),
        ("Mystery", &["misterio", "mystery"]),
        ("Documentary", &["documental", "documentary"]),
        ("War", &["guerra", "war", "belica"]),
        ("Western", &["western", "oeste"]),
        ("Musical", &["musical", "musica", "music"]),
        ("Sport", &["deporte", "deportes", "sport", "sports"]),
    ];
    for (tag, kws) in checks {
        if kws.iter().any(|k| norm.contains(k)) {
            return Some(*tag);
        }
    }
    None
}

fn item_matches_genre(tags: &str, genre: &str) -> bool {
    if genre.is_empty() {
        return true;
    }
    let norm_tags = normalize_text(tags);
    let norm_genre = normalize_text(genre);
    if norm_tags.contains(&norm_genre) {
        return true;
    }
    if let Some(canon) = canonical_genre_for_label(genre) {
        let nc = normalize_text(canon);
        if norm_tags.contains(&nc) {
            return true;
        }
        if canon == "Science Fiction" && (norm_tags.contains("sci") || norm_tags.contains("ficcion")) {
            return true;
        }
        if canon == "Horror" && norm_tags.contains("terror") {
            return true;
        }
        if canon == "Action" && norm_tags.contains("accion") {
            return true;
        }
        if canon == "Comedy" && norm_tags.contains("comedia") {
            return true;
        }
        if canon == "Animation" && norm_tags.contains("anim") {
            return true;
        }
    }
    false
}

fn extract_year_from_label(label: &str) -> Option<String> {
    let trimmed = label.trim();
    if trimmed.len() == 4 && trimmed.bytes().all(|b| b.is_ascii_digit()) {
        return Some(trimmed.to_string());
    }
    for tok in trimmed.split(|c: char| !c.is_ascii_digit()) {
        if tok.len() == 4 && (tok.starts_with("20") || tok.starts_with("19")) {
            return Some(tok.to_string());
        }
    }
    None
}

fn clean_category_keyword(label: &str) -> String {
    let stop = [
        "pelicula", "peliculas", "movie", "movies", "serie", "series", "de", "del", "la", "las",
        "el", "los", "en", "y", "para", "coleccion", "todos", "todas", "catalogo", "all", "free",
        "teatrales",
    ];
    let norm = normalize_text(label);
    norm.split_whitespace()
        .filter(|w| w.len() >= 3 && !stop.contains(w))
        .next()
        .unwrap_or("")
        .to_string()
}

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
        let tags = first_str(row, &["tags", "categoryName"]);
        Some(json!({
            "kind": kind,
            "id": local_id,
            "xuper_id": raw_id,
            "name": first_str(row, &["name", "title"]),
            "poster": pick_image(row),
            "category": category,
            "year": year_str,
            "rating": first_str(row, &["score", "rating"]),
            "tags": tags,
        }))
    }

    fn portal_search_page(
        &self,
        kind: &str,
        value: &str,
        page: i64,
        page_size: i64,
    ) -> Result<(Vec<Value>, i64), String> {
        let filter = match kind {
            "movie" => "movie",
            "series" => "teleplay",
            _ => "",
        };
        let resp = self.call(
            "v3/searchByName",
            json!({
                "value": value,
                "type": "1",
                "columnId": "",
                "filter": filter,
                "pageNum": page.max(1),
                "pageSize": page_size.clamp(10, 100)
            }),
        )?;
        let assets = extract_search_assets(&resp);
        let total = resp["totalSize"].as_i64().unwrap_or(assets.len() as i64);
        Ok((assets, total))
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
        let mut categories = Vec::new();
        let mut seen_cat = HashSet::new();
        let mut items: Vec<Value> = Vec::new();
        let mut index_by_id: HashMap<String, usize> = HashMap::new();

        // Warm session once so parallel root & deep catalog fetches share one valid token
        let _ = self.ensure_session();

        let all_roots = [
            root_code,
            "masnew_explorar",
            "masnew_free",
            "masnew_kids",
            "masnew_anime",
            "masnew_featured",
        ];

        // Fetch curated roots + initial 5 pages of the full XUPER database in parallel!
        let (root_results, seed_pages) = std::thread::scope(|s| {
            let root_handles: Vec<_> = all_roots
                .iter()
                .map(|&code| s.spawn(move || (code, self.tree_by_code(code))))
                .collect();
            let seed_specs: &[(&str, i64)] = &[("a", 1), ("e", 1), ("o", 1), ("i", 1), ("u", 1)];
            let seed_handles: Vec<_> = seed_specs
                .iter()
                .map(|&(val, pg)| s.spawn(move || self.portal_search_page(kind, val, pg, 100)))
                .collect();

            let rr: Vec<_> = root_handles
                .into_iter()
                .filter_map(|h| h.join().ok())
                .collect();
            let sr: Vec<_> = seed_handles
                .into_iter()
                .filter_map(|h| h.join().ok())
                .collect();
            (rr, sr)
        });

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
                    "masnew_explorar" => "Explorar".into(),
                    "masnew_free" => "Gratis".into(),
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

        for (code, res) in root_results {
            if let Ok(rows) = res {
                let filter_kind = code != root_code;
                for (i, r) in rows.iter().enumerate() {
                    push_row(r, code, i, filter_kind);
                }
            }
        }

        // Build lookup from curated category genre/year to category_id so deep portal titles join matching chips too
        let cat_matchers: Vec<(String, Option<&'static str>, Option<String>)> = categories
            .iter()
            .map(|c| {
                let cid = json_text(&c["category_id"]);
                let cname = json_text(&c["category_name"]);
                (
                    cid,
                    canonical_genre_for_label(&cname),
                    extract_year_from_label(&cname),
                )
            })
            .collect();

        let mut portal_total: i64 = 0;
        for res in seed_pages {
            if let Ok((assets, total)) = res {
                if total > portal_total {
                    portal_total = total;
                }
                for asset in assets {
                    if is_series_asset(&asset) != want_series {
                        continue;
                    }
                    if let Some(mut mapped) = self.map_item(kind, &asset, "") {
                        let id = json_text(&mapped["id"]);
                        let tags_str = json_text(&mapped["tags"]);
                        let yr_str = json_text(&mapped["year"]);
                        let mut matched_cats = String::from("|");
                        for (cid, g_opt, y_opt) in &cat_matchers {
                            let g_hit = g_opt.map(|g| item_matches_genre(&tags_str, g)).unwrap_or(false);
                            let y_hit = y_opt.as_ref().map(|y| y == &yr_str).unwrap_or(false);
                            if g_hit || y_hit {
                                matched_cats.push_str(cid);
                                matched_cats.push('|');
                            }
                        }
                        if let Some(&pos) = index_by_id.get(&id) {
                            if json_text(&items[pos]["tags"]).is_empty() && !tags_str.is_empty() {
                                items[pos]["tags"] = json!(tags_str);
                            }
                            if matched_cats.len() > 1 {
                                let cur = json_text(&items[pos]["categories"]);
                                let mut merged = if cur.is_empty() { "|".to_string() } else { cur };
                                for part in matched_cats.split('|').filter(|s| !s.is_empty()) {
                                    let tok = format!("|{part}|");
                                    if !merged.contains(&tok) {
                                        merged.push_str(part);
                                        merged.push('|');
                                    }
                                }
                                items[pos]["categories"] = json!(merged);
                            }
                        } else {
                            if matched_cats.len() > 1 {
                                mapped["categories"] = json!(matched_cats);
                            }
                            index_by_id.insert(id, items.len());
                            items.push(mapped);
                        }
                    }
                }
            }
        }

        let genres: Vec<Value> = GENRE_CATALOG
            .iter()
            .map(|(tag, label)| json!({"id": tag, "label": label}))
            .collect();

        let out = json!({
            "categories": categories,
            "genres": genres,
            "items": items,
            "portalTotal": portal_total.max(items.len() as i64),
            "nextCursor": 5,
            "hasMore": portal_total > items.len() as i64
        });
        self.catalogs.lock().unwrap().insert(
            kind.to_string(),
            CachedValue {
                data: out.clone(),
                at: Instant::now(),
            },
        );
        Ok(out)
    }

    /// Streams unlimited paginated pages across the entire XUPER movie/series database
    /// (~25,000+ movies and ~15,000+ series) with optional letter, genre, or year filters.
    pub fn browse_page(
        &self,
        kind: &str,
        cursor: usize,
        letter: &str,
        genre: &str,
        year: &str,
    ) -> Result<Value, String> {
        let want_series = kind == "series";
        let _ = self.ensure_session();
        let letter_trim = letter.trim().to_lowercase();
        let genre_trim = genre.trim();
        let year_trim = year.trim();

        let mut items = Vec::new();
        let mut seen = HashSet::new();
        let mut portal_total: i64 = 0;

        // Case 1: Specific letter or "#" (numbers)
        if !letter_trim.is_empty() {
            if letter_trim == "#" {
                let shard_idx = cursor % BROWSE_DIGIT_SHARDS.len();
                let page_num = (cursor / BROWSE_DIGIT_SHARDS.len()) as i64 + 1;
                let batch_cursors: Vec<usize> = (0..3).map(|i| cursor + i).collect();
                let results = std::thread::scope(|s| {
                    let handles: Vec<_> = batch_cursors
                        .iter()
                        .map(|&c| {
                            let val = BROWSE_DIGIT_SHARDS[c % BROWSE_DIGIT_SHARDS.len()];
                            let pg = (c / BROWSE_DIGIT_SHARDS.len()) as i64 + 1;
                            s.spawn(move || self.portal_search_page(kind, val, pg, 100))
                        })
                        .collect();
                    handles.into_iter().filter_map(|h| h.join().ok()).collect::<Vec<_>>()
                });
                let mut any_non_empty = false;
                for res in results {
                    if let Ok((assets, total)) = res {
                        portal_total = portal_total.max(total);
                        if !assets.is_empty() {
                            any_non_empty = true;
                        }
                        for asset in assets {
                            if is_series_asset(&asset) != want_series {
                                continue;
                            }
                            if let Some(mapped) = self.map_item(kind, &asset, "") {
                                let id = json_text(&mapped["id"]);
                                if !seen.insert(id) {
                                    continue;
                                }
                                if !genre_trim.is_empty() && !item_matches_genre(&json_text(&mapped["tags"]), genre_trim) {
                                    continue;
                                }
                                if !year_trim.is_empty() && json_text(&mapped["year"]) != year_trim {
                                    continue;
                                }
                                items.push(mapped);
                            }
                        }
                    }
                }
                let _ = (shard_idx, page_num);
                return Ok(json!({
                    "items": items,
                    "nextCursor": cursor + 3,
                    "hasMore": any_non_empty && cursor < 120,
                    "portalTotal": portal_total
                }));
            } else {
                let page_num = (cursor as i64) + 1;
                let (assets, total) = self.portal_search_page(kind, &letter_trim, page_num, 100)?;
                let raw_count = assets.len();
                portal_total = total;
                for asset in assets {
                    if is_series_asset(&asset) != want_series {
                        continue;
                    }
                    if let Some(mapped) = self.map_item(kind, &asset, "") {
                        let id = json_text(&mapped["id"]);
                        if !seen.insert(id) {
                            continue;
                        }
                        if !genre_trim.is_empty() && !item_matches_genre(&json_text(&mapped["tags"]), genre_trim) {
                            continue;
                        }
                        if !year_trim.is_empty() && json_text(&mapped["year"]) != year_trim {
                            continue;
                        }
                        items.push(mapped);
                    }
                }
                let has_more = raw_count >= 90 && (page_num * 100) < total;
                return Ok(json!({
                    "items": items,
                    "nextCursor": cursor + 1,
                    "hasMore": has_more,
                    "portalTotal": portal_total
                }));
            }
        }

        // Case 2: Full database streaming across round-robin vowel shards (a, e, o, i, u)
        // Fetch 3 pages in parallel per round; if filtering by genre/year and few matches, scan up to 2 rounds.
        let filtered_mode = !genre_trim.is_empty() || !year_trim.is_empty();
        let max_rounds = if filtered_mode { 2 } else { 1 };
        let mut cur = cursor;
        let mut any_raw = false;

        for _ in 0..max_rounds {
            let batch_specs: Vec<(&str, i64)> = (0..3)
                .map(|offset| {
                    let c = cur + offset;
                    let shard_idx = c % BROWSE_VOWEL_SHARDS.len();
                    let page_num = (c / BROWSE_VOWEL_SHARDS.len()) as i64 + 1;
                    // Once shorter vowel shards pass their typical depth, redirect to the deepest shards ("a"/"e")
                    let (val, pg) = if shard_idx == 4 && page_num > 48 {
                        ("a", page_num + 120)
                    } else if shard_idx == 3 && page_num > 92 {
                        ("e", page_num + 80)
                    } else {
                        (BROWSE_VOWEL_SHARDS[shard_idx], page_num)
                    };
                    (val, pg)
                })
                .collect();
            cur += 3;

            let results = std::thread::scope(|s| {
                let handles: Vec<_> = batch_specs
                    .iter()
                    .map(|&(val, pg)| s.spawn(move || self.portal_search_page(kind, val, pg, 100)))
                    .collect();
                handles.into_iter().filter_map(|h| h.join().ok()).collect::<Vec<_>>()
            });

            for res in results {
                if let Ok((assets, total)) = res {
                    portal_total = portal_total.max(total);
                    if !assets.is_empty() {
                        any_raw = true;
                    }
                    for asset in assets {
                        if is_series_asset(&asset) != want_series {
                            continue;
                        }
                        if let Some(mapped) = self.map_item(kind, &asset, "") {
                            let id = json_text(&mapped["id"]);
                            if !seen.insert(id) {
                                continue;
                            }
                            if !genre_trim.is_empty() && !item_matches_genre(&json_text(&mapped["tags"]), genre_trim) {
                                continue;
                            }
                            if !year_trim.is_empty() && json_text(&mapped["year"]) != year_trim {
                                continue;
                            }
                            items.push(mapped);
                        }
                    }
                }
            }
            if !any_raw || items.len() >= 24 {
                break;
            }
        }

        Ok(json!({
            "items": items,
            "nextCursor": cur,
            "hasMore": any_raw && cur < 900,
            "portalTotal": portal_total
        }))
    }

    pub fn search(&self, query: &str, page: i64, filter: &str) -> Result<Value, String> {
        let q = query.trim();
        if q.is_empty() {
            return Ok(json!({"items": [], "live": [], "total": 0, "hasMore": false}));
        }
        let norm_q = normalize_text(q);
        // 1. Local Live TV match (only on page 1 when filter allows live)
        let live_matches: Vec<Value> = if page <= 1 && filter.is_empty() {
            let boot = self.bootstrap_live();
            boot["items"]
                .as_array()
                .map(|arr| {
                    arr.iter()
                        .filter(|ch| normalize_text(&json_text(&ch["name"])).contains(&norm_q))
                        .take(60)
                        .cloned()
                        .collect()
                })
                .unwrap_or_default()
        } else {
            Vec::new()
        };

        let portal_filter = match filter {
            "movie" => "movie",
            "series" | "teleplay" => "teleplay",
            _ => "",
        };

        // 2. Global cloud search across entire XUPER portal (v3/searchByName, 100 items/page)
        let mut resp = self.call(
            "v3/searchByName",
            json!({
                "value": q,
                "type": "1",
                "columnId": "",
                "filter": portal_filter,
                "pageNum": page.max(1),
                "pageSize": 100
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
                    "filter": portal_filter,
                    "pageNum": 1,
                    "pageSize": 100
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
        let p = page.max(1);
        Ok(json!({
            "items": items,
            "live": live_matches,
            "total": total,
            "page": p,
            "hasMore": (p * 100) < total && !items.is_empty()
        }))
    }

    pub fn expand_category(&self, kind: &str, category_id: &str, category_name: &str, page: i64) -> Result<Value, String> {
        let p = page.max(1) as usize;
        let norm_name = normalize_text(category_name);

        // 1. "All" / "Todos" / "Free.Movies" -> stream directly from the full XUPER database!
        if norm_name == "all" || norm_name == "todos" || norm_name.contains("free movies") || norm_name == "gratis" {
            return self.browse_page(kind, (p - 1) * 3, "", "", "");
        }

        // 2. Genre or Year category -> scan full XUPER database filtered by that genre/year!
        let genre_match = canonical_genre_for_label(category_name).unwrap_or("");
        let year_match = extract_year_from_label(category_name).unwrap_or_default();
        if !genre_match.is_empty() || !year_match.is_empty() {
            return self.browse_page(kind, (p - 1) * 3, "", genre_match, &year_match);
        }

        // 3. Curated brand/theme category (e.g. Marvel, Disney, Netflix, HBO) -> sub-columns + keyword search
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

        let kw = clean_category_keyword(category_name);
        let mut total: i64 = raw_assets.len() as i64;
        if !kw.is_empty() {
            if let Ok((found, tot)) = self.portal_search_page(kind, &kw, page.max(1), 100) {
                total = total.max(tot);
                for a in found {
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
            "portalTotal": total,
            "hasMore": (page.max(1) * 100) < total && !items.is_empty()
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

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn genre_and_year_helpers_work() {
        assert_eq!(canonical_genre_for_label("Acción"), Some("Action"));
        assert_eq!(canonical_genre_for_label("Ciencia Ficción"), Some("Science Fiction"));
        assert_eq!(canonical_genre_for_label("Terror"), Some("Horror"));
        assert!(item_matches_genre("Drama,Mystery,Thriller", "Suspenso"));
        assert!(item_matches_genre("Animation,Musical", "Animación"));
        assert_eq!(extract_year_from_label("2026 Peliculas teatrales"), Some("2026".to_string()));
        assert_eq!(extract_year_from_label("2025"), Some("2025".to_string()));
        assert_eq!(clean_category_keyword("Colección de Marvel"), "marvel");
    }
}
