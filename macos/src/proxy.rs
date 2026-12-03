use crate::portal::XuperClient;
use crate::sports::SportsClient;
use crate::state::StateStore;
use crate::ui::INDEX_HTML;
use regex::Regex;
use serde_json::{json, Value};
use std::collections::HashMap;
use std::io::Read;
use std::sync::{Arc, Mutex};
use std::time::Duration;
use tiny_http::{Header, Method, Request, Response, Server, StatusCode};
use uuid::Uuid;

#[derive(Clone)]
struct ProxyTarget {
    url: String,
    headers: HashMap<String, String>,
}

pub struct LocalServer {
    port: u16,
    portal: Arc<XuperClient>,
    sports: Arc<SportsClient>,
    state: Arc<StateStore>,
    targets: Mutex<HashMap<String, ProxyTarget>>,
    http: ureq::Agent,
}

impl LocalServer {
    pub fn start() -> Result<(u16, Arc<Self>), String> {
        let server = Server::http("127.0.0.1:0").map_err(|e| format!("No se pudo iniciar el servidor local: {e}"))?;
        let port = server
            .server_addr()
            .to_ip()
            .map(|a| a.port())
            .ok_or("Puerto local inválido")?;

        let http = ureq::AgentBuilder::new()
            .timeout_connect(Duration::from_secs(12))
            .timeout_read(Duration::from_secs(25))
            .redirects(6)
            .build();

        let app = Arc::new(Self {
            port,
            portal: XuperClient::new(),
            sports: SportsClient::new(),
            state: Arc::new(StateStore::open()),
            targets: Mutex::new(HashMap::new()),
            http,
        });

        let server = Arc::new(server);
        // Spawn lightweight worker threads to handle concurrent API + HLS/DASH/VOD proxy requests
        for i in 0..16 {
            let srv = Arc::clone(&server);
            let ctx = Arc::clone(&app);
            std::thread::Builder::new()
                .name(format!("xuper-http-{i}"))
                .spawn(move || {
                    for req in srv.incoming_requests() {
                        ctx.handle(req);
                    }
                })
                .ok();
        }

        Ok((port, app))
    }

    fn register_target(&self, url: String, headers: HashMap<String, String>) -> String {
        let key = Uuid::new_v4().simple().to_string();
        let lower = url.to_lowercase();
        let path_part = lower.split('?').next().unwrap_or("");
        let suffix = if path_part.ends_with(".m3u8") {
            "index.m3u8"
        } else if path_part.ends_with(".mpd") {
            "manifest.mpd"
        } else if path_part.ends_with(".ts") {
            "segment.ts"
        } else if path_part.ends_with(".mp4") {
            "video.mp4"
        } else {
            "stream"
        };
        {
            let mut map = self.targets.lock().unwrap();
            if map.len() > 4096 {
                map.clear();
            }
            map.insert(key.clone(), ProxyTarget { url, headers });
        }
        format!("http://127.0.0.1:{}/proxy/{key}/{suffix}", self.port)
    }

    fn register_license(&self, url: String, headers: HashMap<String, String>) -> String {
        let key = Uuid::new_v4().simple().to_string();
        {
            let mut map = self.targets.lock().unwrap();
            map.insert(key.clone(), ProxyTarget { url, headers });
        }
        format!("http://127.0.0.1:{}/proxy-license/{key}", self.port)
    }

    fn handle(&self, mut req: Request) {
        let full_url = req.url().to_string();
        let (path, query_str) = match full_url.split_once('?') {
            Some((p, q)) => (p, q),
            None => (full_url.as_str(), ""),
        };

        if *req.method() == Method::Options {
            let resp = Response::empty(StatusCode(204))
                .with_header(Header::from_bytes("Access-Control-Allow-Origin", "*").unwrap())
                .with_header(Header::from_bytes("Access-Control-Allow-Methods", "GET, POST, HEAD, OPTIONS").unwrap())
                .with_header(Header::from_bytes("Access-Control-Allow-Headers", "*").unwrap());
            let _ = req.respond(resp);
            return;
        }

        if path == "/" || path == "/index.html" {
            let resp = Response::from_string(INDEX_HTML)
                .with_header(Header::from_bytes("Content-Type", "text/html; charset=utf-8").unwrap())
                .with_header(Header::from_bytes("Cache-Control", "no-store").unwrap());
            let _ = req.respond(resp);
            return;
        }

        if let Some(rest) = path.strip_prefix("/proxy/") {
            self.handle_proxy(req, rest, query_str);
            return;
        }

        if let Some(key) = path.strip_prefix("/proxy-license/") {
            self.handle_license_proxy(req, key);
            return;
        }

        let params = parse_query(query_str);
        let result: Result<Value, String> = match (req.method(), path) {
            (&Method::Get, "/api/bootstrap") => {
                let st = self.state.snapshot();
                let live = self.portal.bootstrap_live();
                Ok(json!({
                    "app": "XUPER TV",
                    "platform": "macOS",
                    "version": env!("CARGO_PKG_VERSION"),
                    "live": live,
                    "favorites": st.favorites,
                    "history": st.history
                }))
            }
            (&Method::Get, "/api/ping") => self.portal.ping().map(|ms| json!({"ms": ms})),
            (&Method::Get, "/api/catalog") => {
                let kind = params.get("kind").map(String::as_str).unwrap_or("live");
                let force = params.get("force").map(String::as_str) == Some("1");
                self.portal.load_catalog(kind, force)
            }
            (&Method::Get, "/api/catalog/page") => {
                let kind = params.get("kind").map(String::as_str).unwrap_or("movie");
                let cursor = params.get("cursor").and_then(|s| s.parse().ok()).unwrap_or(0);
                let letter = params.get("letter").map(String::as_str).unwrap_or("");
                let genre = params.get("genre").map(String::as_str).unwrap_or("");
                let year = params.get("year").map(String::as_str).unwrap_or("");
                self.portal.browse_page(kind, cursor, letter, genre, year)
            }
            (&Method::Get, "/api/category") => {
                let kind = params.get("kind").map(String::as_str).unwrap_or("movie");
                let id = params.get("id").map(String::as_str).unwrap_or("");
                let name = params.get("name").map(String::as_str).unwrap_or("");
                let page = params.get("page").and_then(|s| s.parse().ok()).unwrap_or(1);
                self.portal.expand_category(kind, id, name, page)
            }
            (&Method::Get, "/api/search") => {
                let q = params.get("q").map(String::as_str).unwrap_or("");
                let page = params.get("page").and_then(|s| s.parse().ok()).unwrap_or(1);
                let filter = params.get("filter").map(String::as_str).unwrap_or("");
                self.portal.search(q, page, filter)
            }
            (&Method::Get, "/api/detail") => {
                let kind = params.get("kind").map(String::as_str).unwrap_or("movie");
                let id = params.get("id").map(String::as_str).unwrap_or("");
                self.portal.detail(kind, id)
            }
            (&Method::Get, "/api/play") => {
                let kind = params.get("kind").map(String::as_str).unwrap_or("live");
                let id = params.get("id").map(String::as_str).unwrap_or("");
                let parent = params.get("parent").map(String::as_str).unwrap_or("");
                let rotate = params.get("rotate").and_then(|s| s.parse().ok()).unwrap_or(0);
                self.portal.resolve_stream(kind, id, parent, rotate).map(|res| {
                    let proxied = self.register_target(res.url.clone(), res.headers);
                    let mime = if res.kind == "live" || res.url.to_lowercase().contains(".m3u8") {
                        "application/vnd.apple.mpegurl"
                    } else {
                        "video/mp4"
                    };
                    json!({
                        "url": proxied,
                        "kind": res.kind,
                        "mime": mime
                    })
                })
            }
            (&Method::Get, "/api/sports/catalog") => {
                let force = params.get("force").map(String::as_str) == Some("1");
                self.sports.load_catalog(force)
            }
            (&Method::Post, "/api/sports/channels") => {
                read_json_body(&mut req).and_then(|body| {
                    self.sports.load_channels(&body).map(|channels| json!({"channels": channels}))
                })
            }
            (&Method::Post, "/api/sports/streams") => {
                read_json_body(&mut req).and_then(|body| {
                    self.sports.resolve_streams(&body).map(|streams| json!({"streams": streams}))
                })
            }
            (&Method::Post, "/api/sports/play") => {
                read_json_body(&mut req).and_then(|body| {
                    self.sports.resolve_stream(&body).map(|(url, headers, mut drm)| {
                        let proxied = self.register_target(url.clone(), headers);
                        let lower = url.to_lowercase();
                        let is_dash = lower.contains(".mpd") || lower.contains("format=mpd") || !drm.is_null();
                        let mime = if is_dash {
                            "application/dash+xml"
                        } else if lower.contains(".m3u8") || lower.contains("m3u") {
                            "application/vnd.apple.mpegurl"
                        } else if lower.contains(".mp4") {
                            "video/mp4"
                        } else {
                            "application/vnd.apple.mpegurl"
                        };
                        if let Some(lic_url) = drm.get("licenseUrl").and_then(|v| v.as_str()).map(String::from) {
                            if !lic_url.is_empty() {
                                let mut lic_hdrs = HashMap::new();
                                if let Some(obj) = drm.get("headers").and_then(|v| v.as_object()) {
                                    for (k, v) in obj {
                                        if let Some(sv) = v.as_str() {
                                            lic_hdrs.insert(k.clone(), sv.to_string());
                                        }
                                    }
                                }
                                drm["proxyLicenseUrl"] = json!(self.register_license(lic_url, lic_hdrs));
                            }
                        }
                        json!({
                            "url": proxied,
                            "mime": mime,
                            "drm": drm,
                            "name": body["name"].as_str().unwrap_or("Señal")
                        })
                    })
                })
            }
            (&Method::Post, "/api/state/favorite") => {
                read_json_body(&mut req).map(|item| {
                    let (saved, list) = self.state.toggle_favorite(item);
                    json!({"favorite": saved, "favorites": list})
                })
            }
            (&Method::Post, "/api/state/history") => {
                read_json_body(&mut req).map(|item| {
                    let list = self.state.record_history(item);
                    json!({"history": list})
                })
            }
            (&Method::Post, "/api/open-external") => {
                read_json_body(&mut req).and_then(|body| {
                    let stream_url = body["url"].as_str().unwrap_or("");
                    if !stream_url.starts_with("http://127.0.0.1:") {
                        return Err("URL local inválida.".into());
                    }
                    launch_external_player(stream_url).map(|player| json!({"player": player}))
                })
            }
            _ => Err("Ruta no encontrada".into()),
        };

        match result {
            Ok(data) => send_json(req, 200, &json!({"ok": true, "data": data})),
            Err(msg) => send_json(req, 500, &json!({"ok": false, "error": msg})),
        }
    }

    fn handle_proxy(&self, req: Request, rest: &str, query_str: &str) {
        let mut parts = rest.splitn(2, '/');
        let key = parts.next().unwrap_or("");
        let subpath = parts.next().unwrap_or("");

        let target = { self.targets.lock().unwrap().get(key).cloned() };
        let Some(target) = target else {
            let _ = req.respond(Response::empty(StatusCode(404)));
            return;
        };

        let is_registered_leaf = matches!(subpath, "" | "index.m3u8" | "manifest.mpd" | "segment.ts" | "video.mp4" | "stream");
        let upstream_url = if is_registered_leaf {
            target.url.clone()
        } else if let Ok(base) = url::Url::parse(&target.url) {
            let rel = if query_str.is_empty() {
                subpath.to_string()
            } else {
                format!("{subpath}?{query_str}")
            };
            base.join(&rel).map(|u| u.to_string()).unwrap_or_else(|_| target.url.clone())
        } else {
            target.url.clone()
        };

        let range_hdr = req
            .headers()
            .iter()
            .find(|h| h.field.equiv("Range"))
            .map(|h| h.value.as_str().to_string());

        let is_head = *req.method() == Method::Head;
        let mut up_req = if is_head {
            self.http.head(&upstream_url)
        } else {
            self.http.get(&upstream_url)
        };
        up_req = up_req.set("Accept-Encoding", "identity");
        for (k, v) in &target.headers {
            up_req = up_req.set(k, v);
        }
        if let Some(r) = &range_hdr {
            up_req = up_req.set("Range", r);
        }

        let up_resp = match up_req.call() {
            Ok(r) => r,
            Err(ureq::Error::Status(code, _)) => {
                let resp = Response::empty(StatusCode(code))
                    .with_header(Header::from_bytes("Access-Control-Allow-Origin", "*").unwrap());
                let _ = req.respond(resp);
                return;
            }
            Err(_) => {
                let resp = Response::empty(StatusCode(502))
                    .with_header(Header::from_bytes("Access-Control-Allow-Origin", "*").unwrap());
                let _ = req.respond(resp);
                return;
            }
        };

        let status = up_resp.status();
        let final_url = up_resp.get_url().to_string();
        let content_type = up_resp
            .header("Content-Type")
            .unwrap_or("application/octet-stream")
            .to_string();
        let content_range = up_resp.header("Content-Range").map(String::from);
        let content_len = up_resp
            .header("Content-Length")
            .and_then(|s| s.parse::<usize>().ok());

        let lower_ct = content_type.to_lowercase();
        let lower_url = final_url.to_lowercase();
        let is_hls = lower_ct.contains("mpegurl")
            || lower_ct.contains("m3u8")
            || lower_url.split('?').next().unwrap_or("").ends_with(".m3u8");
        let is_dash = lower_ct.contains("dash+xml")
            || lower_url.split('?').next().unwrap_or("").ends_with(".mpd");

        if is_hls && !is_head {
            let mut text = String::new();
            if up_resp.into_reader().take(4 * 1024 * 1024).read_to_string(&mut text).is_ok() {
                let rewritten = self.rewrite_hls(&text, &final_url, &target.headers);
                let resp = Response::from_string(rewritten)
                    .with_status_code(StatusCode(status))
                    .with_header(Header::from_bytes("Content-Type", "application/vnd.apple.mpegurl").unwrap())
                    .with_header(Header::from_bytes("Cache-Control", "no-store").unwrap())
                    .with_header(Header::from_bytes("Access-Control-Allow-Origin", "*").unwrap());
                let _ = req.respond(resp);
            } else {
                let _ = req.respond(Response::empty(StatusCode(502)));
            }
            return;
        }

        if is_dash && !is_head {
            let mut text = String::new();
            if up_resp.into_reader().take(4 * 1024 * 1024).read_to_string(&mut text).is_ok() {
                let rewritten = self.rewrite_dash(&text, &final_url, &target.headers);
                let resp = Response::from_string(rewritten)
                    .with_status_code(StatusCode(status))
                    .with_header(Header::from_bytes("Content-Type", "application/dash+xml").unwrap())
                    .with_header(Header::from_bytes("Cache-Control", "no-store").unwrap())
                    .with_header(Header::from_bytes("Access-Control-Allow-Origin", "*").unwrap());
                let _ = req.respond(resp);
            } else {
                let _ = req.respond(Response::empty(StatusCode(502)));
            }
            return;
        }

        let reader = up_resp.into_reader();
        let mut resp = Response::new(
            StatusCode(status),
            vec![
                Header::from_bytes("Content-Type", content_type.as_bytes()).unwrap(),
                Header::from_bytes("Accept-Ranges", "bytes").unwrap(),
                Header::from_bytes("Cache-Control", "no-store").unwrap(),
                Header::from_bytes("Access-Control-Allow-Origin", "*").unwrap(),
            ],
            reader,
            content_len,
            None,
        );
        if let Some(cr) = content_range {
            if let Ok(h) = Header::from_bytes("Content-Range", cr.as_bytes()) {
                resp.add_header(h);
            }
        }
        let _ = req.respond(resp);
    }

    fn handle_license_proxy(&self, mut req: Request, key: &str) {
        let target = { self.targets.lock().unwrap().get(key).cloned() };
        let Some(target) = target else {
            let _ = req.respond(Response::empty(StatusCode(404)));
            return;
        };
        let mut body = Vec::new();
        let _ = req.as_reader().take(1024 * 1024).read_to_end(&mut body);
        let mut up = if *req.method() == Method::Post {
            self.http.post(&target.url)
        } else {
            self.http.get(&target.url)
        };
        for (k, v) in &target.headers {
            up = up.set(k, v);
        }
        if let Some(ct) = req.headers().iter().find(|h| h.field.equiv("Content-Type")) {
            up = up.set("Content-Type", ct.value.as_str());
        }
        let res = if *req.method() == Method::Post {
            up.send_bytes(&body)
        } else {
            up.call()
        };
        match res {
            Ok(r) => {
                let st = r.status();
                let ct = r.header("Content-Type").unwrap_or("application/octet-stream").to_string();
                let mut out = Vec::new();
                let _ = r.into_reader().read_to_end(&mut out);
                let resp = Response::from_data(out)
                    .with_status_code(StatusCode(st))
                    .with_header(Header::from_bytes("Content-Type", ct.as_bytes()).unwrap())
                    .with_header(Header::from_bytes("Access-Control-Allow-Origin", "*").unwrap());
                let _ = req.respond(resp);
            }
            Err(_) => {
                let resp = Response::empty(StatusCode(502))
                    .with_header(Header::from_bytes("Access-Control-Allow-Origin", "*").unwrap());
                let _ = req.respond(resp);
            }
        }
    }

    fn rewrite_hls(&self, text: &str, base_url: &str, headers: &HashMap<String, String>) -> String {
        let Ok(base) = url::Url::parse(base_url) else {
            return text.to_string();
        };
        let uri_re = Regex::new(r#"URI="([^"]+)""#).unwrap();
        let mut out = String::with_capacity(text.len() + 512);
        for raw_line in text.lines() {
            let line = raw_line.trim();
            if !line.is_empty() && !line.starts_with('#') {
                let abs = base.join(line).map(|u| u.to_string()).unwrap_or_else(|_| line.to_string());
                let proxied = self.register_target(abs, headers.clone());
                out.push_str(&proxied);
            } else if line.contains("URI=\"") {
                let replaced = uri_re.replace_all(line, |caps: &regex::Captures| {
                    let u = &caps[1];
                    let abs = base.join(u).map(|x| x.to_string()).unwrap_or_else(|_| u.to_string());
                    let proxied = self.register_target(abs, headers.clone());
                    format!("URI=\"{proxied}\"")
                });
                out.push_str(&replaced);
            } else {
                out.push_str(raw_line);
            }
            out.push('\n');
        }
        out
    }

    fn rewrite_dash(&self, text: &str, base_url: &str, headers: &HashMap<String, String>) -> String {
        let base_re = Regex::new(r"<BaseURL>([^<]+)</BaseURL>").unwrap();
        let Ok(parsed_base) = url::Url::parse(base_url) else {
            return text.to_string();
        };
        if base_re.is_match(text) {
            base_re
                .replace_all(text, |caps: &regex::Captures| {
                    let raw = caps[1].trim();
                    let abs = parsed_base.join(raw).map(|u| u.to_string()).unwrap_or_else(|_| raw.to_string());
                    let key = Uuid::new_v4().simple().to_string();
                    self.targets.lock().unwrap().insert(
                        key.clone(),
                        ProxyTarget {
                            url: abs,
                            headers: headers.clone(),
                        },
                    );
                    format!("<BaseURL>http://127.0.0.1:{}/proxy/{key}/</BaseURL>", self.port)
                })
                .to_string()
        } else {
            // Relative segment templates resolve cleanly against the manifest's proxy directory
            text.to_string()
        }
    }
}

fn send_json(req: Request, status: u16, value: &Value) {
    let body = serde_json::to_string(value).unwrap_or_else(|_| "{}".into());
    let resp = Response::from_string(body)
        .with_status_code(StatusCode(status))
        .with_header(Header::from_bytes("Content-Type", "application/json; charset=utf-8").unwrap())
        .with_header(Header::from_bytes("Cache-Control", "no-store").unwrap())
        .with_header(Header::from_bytes("Access-Control-Allow-Origin", "*").unwrap());
    let _ = req.respond(resp);
}

fn read_json_body(req: &mut Request) -> Result<Value, String> {
    let mut s = String::new();
    req.as_reader()
        .take(2 * 1024 * 1024)
        .read_to_string(&mut s)
        .map_err(|e| format!("Error leyendo cuerpo: {e}"))?;
    if s.trim().is_empty() {
        return Ok(json!({}));
    }
    serde_json::from_str(&s).map_err(|e| format!("JSON inválido: {e}"))
}

fn parse_query(q: &str) -> HashMap<String, String> {
    let mut map = HashMap::new();
    for pair in q.split('&') {
        if pair.is_empty() {
            continue;
        }
        let (k, v) = match pair.split_once('=') {
            Some((k, v)) => (k, v),
            None => (pair, ""),
        };
        map.insert(pct_decode(k), pct_decode(v));
    }
    map
}

fn pct_decode(s: &str) -> String {
    let mut out = Vec::with_capacity(s.len());
    let bytes = s.as_bytes();
    let mut i = 0;
    while i < bytes.len() {
        if bytes[i] == b'%' && i + 2 < bytes.len() {
            if let Ok(h) = std::str::from_utf8(&bytes[i + 1..i + 3]) {
                if let Ok(b) = u8::from_str_radix(h, 16) {
                    out.push(b);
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

fn launch_external_player(url: &str) -> Result<String, String> {
    #[cfg(target_os = "macos")]
    {
        let cli_candidates = [
            ("IINA", "/Applications/IINA.app/Contents/MacOS/iina-cli"),
            ("VLC", "/Applications/VLC.app/Contents/MacOS/VLC"),
            ("mpv", "/opt/homebrew/bin/mpv"),
            ("mpv", "/usr/local/bin/mpv"),
            ("mpv", "mpv"),
            ("ffplay", "/opt/homebrew/bin/ffplay"),
            ("ffplay", "/usr/local/bin/ffplay"),
            ("ffplay", "ffplay"),
        ];
        for (name, bin) in cli_candidates {
            if std::process::Command::new(bin).arg(url).spawn().is_ok() {
                return Ok(name.to_string());
            }
        }
        let app_candidates = [
            ("IINA", "/Applications/IINA.app"),
            ("VLC", "/Applications/VLC.app"),
            ("QuickTime Player", "/System/Applications/QuickTime Player.app"),
            ("QuickTime Player", "/Applications/QuickTime Player.app"),
        ];
        for (name, app_path) in app_candidates {
            if std::path::Path::new(app_path).exists()
                && std::process::Command::new("open")
                    .arg("-a")
                    .arg(app_path)
                    .arg(url)
                    .spawn()
                    .is_ok()
            {
                return Ok(name.to_string());
            }
        }
        return Err("No se encontró IINA, VLC, mpv ni QuickTime Player en este Mac.".into());
    }

    #[cfg(not(target_os = "macos"))]
    {
        let candidates = [("mpv", "mpv"), ("VLC", "vlc"), ("ffplay", "ffplay")];
        for (name, bin) in candidates {
            if std::process::Command::new(bin).arg(url).spawn().is_ok() {
                return Ok(name.to_string());
            }
        }
        Err("No se encontró IINA, VLC ni mpv instalado.".into())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    #[ignore]
    fn live_end_to_end_smoke_test() {
        let (port, _srv) = LocalServer::start().expect("server start");
        let base = format!("http://127.0.0.1:{port}");
        let agent = ureq::AgentBuilder::new()
            .timeout_connect(Duration::from_secs(10))
            .timeout_read(Duration::from_secs(20))
            .build();

        let get_json = |u: &str| -> Value {
            let txt = match agent.get(u).call() {
                Ok(r) => r.into_string().unwrap(),
                Err(ureq::Error::Status(_, r)) => r.into_string().unwrap(),
                Err(e) => panic!("network err for {u}: {e}"),
            };
            serde_json::from_str(&txt).unwrap_or_else(|_| json!({"raw": txt}))
        };

        // 1. Bootstrap live channels
        let boot = get_json(&format!("{base}/api/bootstrap"));
        assert_eq!(boot["ok"], true);
        let live_items = boot["data"]["live"]["items"].as_array().unwrap();
        println!("BOOTSTRAP_LIVE_COUNT={}", live_items.len());
        assert!(live_items.len() > 500);

        // 2. Portal ping (real anonymous activation)
        let ping = get_json(&format!("{base}/api/ping"));
        println!("PORTAL_PING={}", ping);
        assert_eq!(ping["ok"], true);

        // 3. Real Movies catalog (unlocked: curated + parallel initial pages + 23,000+ portalTotal)
        let movies = get_json(&format!("{base}/api/catalog?kind=movie"));
        let mcount = movies["data"]["items"].as_array().map(|a| a.len()).unwrap_or(0);
        let ptotal = movies["data"]["portalTotal"].as_i64().unwrap_or(0);
        let has_more = movies["data"]["hasMore"].as_bool().unwrap_or(false);
        println!("MOVIES_COUNT={mcount} PORTAL_TOTAL={ptotal} HAS_MORE={has_more}");
        assert_eq!(movies["ok"], true);
        assert!(mcount > 500, "expected >500 initial movies, got {mcount}");
        assert!(ptotal > 15000, "expected >15000 total movies in portal, got {ptotal}");
        assert!(has_more);

        // 3b. Paginated full movie stream (/api/catalog/page) + letter + genre
        let page2 = get_json(&format!("{base}/api/catalog/page?kind=movie&cursor=5"));
        let p2_count = page2["data"]["items"].as_array().map(|a| a.len()).unwrap_or(0);
        println!("MOVIES_PAGE2_COUNT={p2_count} NEXT_CURSOR={}", page2["data"]["nextCursor"]);
        assert_eq!(page2["ok"], true);
        assert!(p2_count >= 100, "expected >=100 movies on page2, got {p2_count}");

        let letter_m = get_json(&format!("{base}/api/catalog/page?kind=movie&cursor=0&letter=m"));
        let lm_count = letter_m["data"]["items"].as_array().map(|a| a.len()).unwrap_or(0);
        println!("MOVIES_LETTER_M={lm_count} TOTAL={}", letter_m["data"]["portalTotal"]);
        assert_eq!(letter_m["ok"], true);
        assert!(lm_count >= 50);

        let horror = get_json(&format!("{base}/api/catalog/page?kind=movie&cursor=0&genre=Horror"));
        let h_count = horror["data"]["items"].as_array().map(|a| a.len()).unwrap_or(0);
        println!("MOVIES_GENRE_HORROR={h_count}");
        assert_eq!(horror["ok"], true);
        assert!(h_count >= 10);

        // 4. Real Live TV stream authorization + local proxy HLS rewrite
        let first_id = live_items[0]["id"].as_str().unwrap();
        let play = get_json(&format!("{base}/api/play?kind=live&id={first_id}"));
        println!("LIVE_PLAY={}", play);
        assert_eq!(play["ok"], true);
        let proxied_url = play["data"]["url"].as_str().unwrap();
        let m3u8 = agent.get(proxied_url).call().unwrap().into_string().unwrap();
        println!("PROXIED_M3U8_PREFIX={}", m3u8.lines().take(5).collect::<Vec<_>>().join(" | "));
        assert!(m3u8.contains("#EXTM3U"));
        assert!(m3u8.contains("http://127.0.0.1:"));

        // 5. Real Partidos (GeeSports) catalog
        let sports = get_json(&format!("{base}/api/sports/catalog"));
        assert_eq!(sports["ok"], true);
        let ev_count = sports["data"]["events"].as_array().map(|a| a.len()).unwrap_or(0);
        let grp_count = sports["data"]["sportsChannels"].as_array().map(|a| a.len()).unwrap_or(0);
        println!("SPORTS_EVENTS={ev_count} SPORTS_GROUPS={grp_count}");
        assert!(ev_count > 0 || grp_count > 0);
    }
}
