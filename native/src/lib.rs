use serde_json::{json, Value};
use std::collections::HashSet;
use unicode_normalization::{UnicodeNormalization, char::is_combining_mark};

fn text(value: &Value) -> String {
    match value { Value::String(s) => s.clone(), Value::Number(n) => n.to_string(), _ => String::new() }
}
fn first(row: &Value, keys: &[&str]) -> String {
    keys.iter().map(|key| text(&row[*key])).find(|s| !s.is_empty()).unwrap_or_default()
}
fn image(row: &Value) -> String {
    for list in ["posterList", "imageList"] {
        if let Some(images) = row[list].as_array() {
            let picked = images.iter().find(|r| first(r, &["fileType","imageType","type"]) == "icon")
                .or_else(|| images.iter().find(|r| !text(&r["fileUrl"]).is_empty()));
            if let Some(picked) = picked { let url = text(&picked["fileUrl"]); if !url.is_empty() { return url; } }
        }
    }
    first(row, &["posterUrl", "poster", "icon", "cover"])
}
pub fn content_id(value: &str) -> String {
    if !value.is_empty() && value.bytes().all(|b| b.is_ascii_digit()) { return value.to_owned(); }
    let hash = value.as_bytes().iter().fold(14_695_981_039_346_656_037u64, |h,b| (h ^ u64::from(*b)).wrapping_mul(1_099_511_628_211));
    (4_503_599_627_370_496u64 + (hash & ((1u64 << 51)-1))).to_string()
}
pub fn map_assets(kind: &str, payload: &str, category: &str) -> Result<String, String> {
    if payload.len() > 16 * 1024 * 1024 { return Err("Página de catálogo demasiado grande".into()); }
    if !["movie", "series", "live"].contains(&kind) { return Err("Tipo de catálogo inválido".into()); }
    let input: Value = serde_json::from_str(payload).map_err(|_| "Página de catálogo inválida")?;
    let rows = input.as_array().ok_or("Se esperaba una lista de títulos")?;
    let mut seen = HashSet::with_capacity(rows.len());
    let mut out = Vec::with_capacity(rows.len());
    for row in rows {
        let id = first(row, if kind == "live" { &["channelCode", "contentId"] } else { &["contentId", "id"] });
        if id.is_empty() || id.len()>256 || !seen.insert(id.clone()) { continue; }
        let poster = image(row);
        let mut item = json!({"name":first(row, &["name","title"]),"category_id":category,
            "container_extension":"mp4", "year":first(row, &["releaseTime","releaseDate","year"]).chars().take(4).collect::<String>(),
            "rating":first(row, &["score","rating"])});
        item["xuper_id"] = Value::String(id.clone());
        item[if kind == "series" { "series_id" } else { "stream_id" }] = Value::String(content_id(&id));
        item[if kind == "series" { "cover" } else { "stream_icon" }] = Value::String(poster);
        out.push(item);
    }
    serde_json::to_string(&out).map_err(|_| "No se pudo preparar el catálogo".into())
}
pub fn normalize(value: &str) -> String {
    value.nfkd().filter(|c| !is_combining_mark(*c)).flat_map(char::to_lowercase).collect()
}

// JNI exchanges UTF-16 so supplementary Unicode characters remain intact.
use jni_sys::{JNIEnv, jclass, jstring, jchar};
unsafe fn from_java(env: *mut JNIEnv, input: jstring) -> String {
    if input.is_null() { return String::new(); }
    let length = ((**env).GetStringLength.unwrap())(env, input);
    let chars = ((**env).GetStringChars.unwrap())(env, input, std::ptr::null_mut());
    if chars.is_null() { return String::new(); }
    let result = String::from_utf16_lossy(std::slice::from_raw_parts(chars, length as usize));
    ((**env).ReleaseStringChars.unwrap())(env, input, chars);
    result
}
unsafe fn to_java(env: *mut JNIEnv, value: &str) -> jstring {
    let utf16: Vec<jchar> = value.encode_utf16().collect();
    ((**env).NewString.unwrap())(env, utf16.as_ptr(), utf16.len() as i32)
}
#[no_mangle]
pub unsafe extern "system" fn Java_com_xupertv_plus_tv_NativeCore_mapAssets(env: *mut JNIEnv, _: jclass, kind: jstring, payload: jstring, category: jstring) -> jstring {
    match map_assets(&from_java(env,kind), &from_java(env,payload), &from_java(env,category)) {
        Ok(value) => to_java(env,&value),
        Err(_) => {
            let class = ((**env).FindClass.unwrap())(env, b"java/lang/IllegalArgumentException\0".as_ptr().cast());
            if !class.is_null() { ((**env).ThrowNew.unwrap())(env,class,b"Invalid catalog page\0".as_ptr().cast()); }
            std::ptr::null_mut()
        }
    }
}
#[no_mangle]
pub unsafe extern "system" fn Java_com_xupertv_plus_tv_NativeCore_normalize(env: *mut JNIEnv, _: jclass, value: jstring) -> jstring {
    to_java(env,&normalize(&from_java(env,value)))
}
#[no_mangle]
pub unsafe extern "system" fn Java_com_xupertv_plus_tv_NativeCore_contentId(env: *mut JNIEnv, _: jclass, value: jstring) -> jstring {
    to_java(env,&content_id(&from_java(env,value)))
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::{json, Value};
    #[test]
    fn maps_portal_movie_and_preserves_numeric_identity() {
        let got: Value = serde_json::from_str(&map_assets("movie", r#"[{"contentId":79123,"name":"El viaje","poster":"https://img/a.jpg"}]"#, "14").unwrap()).unwrap();
        assert_eq!(got[0]["stream_id"], "79123");
        assert_eq!(got[0]["name"], "El viaje");
        assert_eq!(got[0]["category_id"], "14");
    }
    #[test]
    fn maps_live_channel_codes_without_using_display_order() {
        let got: Value = serde_json::from_str(&map_assets("live", r#"[{"channelCode":"90820","name":"Canal Uno","icon":"https://img/live.png"}]"#, "6").unwrap()).unwrap();
        assert_eq!(got[0]["stream_id"], "90820");
        assert_eq!(got[0]["stream_icon"], "https://img/live.png");
    }
    #[test]
    fn maps_real_opaque_portal_ids_to_stable_local_library_ids() {
        let got: Value = serde_json::from_str(&map_assets("movie", r#"[{"contentId":"94E86BA06F934CBE800870E2A1E327D0","name":"La brújula dorada"}]"#, "7").unwrap()).unwrap();
        assert_eq!(got[0]["stream_id"], "4690323598811397");
        assert_eq!(got[0]["xuper_id"], "94E86BA06F934CBE800870E2A1E327D0");
    }
    #[test]
    fn deduplicates_and_skips_records_without_an_identity() {
        let got: Value = serde_json::from_str(&map_assets("series", r#"[{"contentId":"4","name":"Serie"},{"contentId":"4","name":"Duplicada"},{"name":"Sin ID"}]"#, "2").unwrap()).unwrap();
        assert_eq!(got.as_array().unwrap().len(), 1);
        assert_eq!(got[0]["series_id"], "4");
    }
    #[test]
    fn refuses_malformed_and_non_array_catalogs() {
        assert!(map_assets("movie", "{", "1").is_err());
        assert!(map_assets("movie", "{}", "1").is_err());
    }
    #[test]
    fn folds_accents_for_spanish_search_and_preserves_other_scripts() {
        assert_eq!(normalize("ACCIÓN · Niño 東京"), "accion · nino 東京");
    }
    #[test]
    fn handles_a_large_page_without_retaining_unused_plot_fields() {
        let payload = Value::Array((1..=5000).map(|id| json!({"contentId":id,"name":format!("Title {id}"),"plot":"x".repeat(1000)})).collect());
        let got = map_assets("movie", &payload.to_string(), "8").unwrap();
        assert_eq!(serde_json::from_str::<Value>(&got).unwrap().as_array().unwrap().len(), 5000);
        assert!(got.len() < 1_200_000);
    }
}
