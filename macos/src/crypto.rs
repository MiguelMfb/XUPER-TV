use aes::Aes128;
use base64::{engine::general_purpose, Engine as _};
use cbc::Decryptor as CbcDecryptor;
use cipher::{block_padding::Pkcs7, BlockDecryptMut, BlockEncryptMut, KeyInit, KeyIvInit};
use des::TdesEde3;
use ecb::{Decryptor as EcbDecryptor, Encryptor as EcbEncryptor};
use md5::{Digest as Md5Digest, Md5};
use serde_json::Value;
use sha2::Sha256;
use unicode_normalization::{char::is_combining_mark, UnicodeNormalization};

const XUPER_3DES_KEY_HEX: &str = "db5ddfdb869cff5e1beffe1cd37fdadb4f7fdfcdde69dd5b";
const GEESPORTS_CERT_SHA256: &str = "NBTVCpw3n8eXFlfdwycU/iZZN7ZwE6hyMmoIqVpQsvE=";

pub fn md5_hex(input: &[u8]) -> String {
    let mut h = Md5::new();
    h.update(input);
    hex::encode(h.finalize())
}

pub fn sha256_hex(input: &[u8]) -> String {
    let mut h = Sha256::new();
    h.update(input);
    hex::encode(h.finalize())
}

pub fn xuper_encode(value: &Value) -> Result<String, String> {
    let key = hex::decode(XUPER_3DES_KEY_HEX).map_err(|e| e.to_string())?;
    let plain = serde_json::to_vec(value).map_err(|e| e.to_string())?;
    let mut buf = vec![0u8; plain.len() + 16];
    buf[..plain.len()].copy_from_slice(&plain);
    let ct = EcbEncryptor::<TdesEde3>::new_from_slice(&key)
        .map_err(|e| e.to_string())?
        .encrypt_padded_mut::<Pkcs7>(&mut buf, plain.len())
        .map_err(|_| "Error cifrando solicitud".to_string())?;
    let b64 = general_purpose::STANDARD.encode(ct);
    Ok(hex::encode(b64.as_bytes()))
}

pub fn xuper_decode(hex_str: &str) -> Result<Value, String> {
    let key = hex::decode(XUPER_3DES_KEY_HEX).map_err(|e| e.to_string())?;
    let b64_bytes = hex::decode(hex_str.trim()).map_err(|_| "Respuesta cifrada inválida (hex)".to_string())?;
    let b64_str = std::str::from_utf8(&b64_bytes).map_err(|_| "Respuesta cifrada inválida (utf8)".to_string())?;
    let mut ct = general_purpose::STANDARD
        .decode(b64_str.trim())
        .map_err(|_| "Respuesta cifrada inválida (base64)".to_string())?;
    let pt = EcbDecryptor::<TdesEde3>::new_from_slice(&key)
        .map_err(|e| e.to_string())?
        .decrypt_padded_mut::<Pkcs7>(&mut ct)
        .map_err(|_| "Respuesta cifrada inválida (3DES)".to_string())?;
    serde_json::from_slice(pt).map_err(|_| "JSON descifrado inválido".to_string())
}

/// Bit-exact port of XuperStreams.sign (sign_o3 custom MD5) for Live TV CDN authorization.
pub fn xuper_sign_o3(token: &str, moment: u64) -> String {
    let salt: [u8; 21] = [
        115, 97, 108, 116, 51, 51, 51, 51, 61, 52, 152, 13, 10, 21, 50, 201, 195, 130, 23, 8, 192,
    ];
    let msg = format!("token={token}&sign2_method=sign_o3&instance=0&start_moment={moment}");
    let msg_bytes = msg.as_bytes();
    let size = msg_bytes.len() + salt.len();
    let padded_len = ((size + 9 + 63) / 64) * 64;
    let mut bytes = vec![0u8; padded_len];
    bytes[..msg_bytes.len()].copy_from_slice(msg_bytes);
    bytes[msg_bytes.len()..size].copy_from_slice(&salt);
    bytes[size] = 0x80;
    let bit_len = (size as u64).wrapping_mul(8);
    bytes[padded_len - 8..padded_len].copy_from_slice(&bit_len.to_le_bytes());

    let mut k = [0u32; 64];
    for i in 0..64 {
        let v = (((i + 1) as f64).sin().abs() * 4294967296.0) as u64;
        k[i] = v as u32;
    }
    k[42] = 0xd46f3085;
    k[45] = 0xe6bd99e5;
    k[54] = 0xffecc47d;
    k[62] = 0x2da7d2bb;

    let shifts: [u32; 16] = [7, 12, 17, 22, 5, 9, 14, 20, 4, 11, 16, 23, 6, 10, 15, 21];
    let round: [usize; 16] = [10, 11, 12, 13, 14, 15, 6, 7, 8, 9, 0, 1, 2, 3, 4, 5];
    let mut state: [u32; 4] = [0x67452301, 0xefcdab89, 0x98badcfe, 0x10325476];

    for chunk in bytes.chunks_exact(64) {
        let mut words = [0u32; 16];
        for j in 0..16 {
            words[j] = u32::from_le_bytes([
                chunk[j * 4],
                chunk[j * 4 + 1],
                chunk[j * 4 + 2],
                chunk[j * 4 + 3],
            ]);
        }
        let (mut a, mut b, mut c, mut d) = (state[0], state[1], state[2], state[3]);
        for i in 0..64 {
            let (f, g) = if i < 16 {
                ((b & c) | (!b & d), round[i])
            } else if i < 32 {
                ((d & b) | (!d & c), (5 * i + 1) % 16)
            } else if i < 48 {
                (b ^ c ^ d, (3 * i + 5) % 16)
            } else {
                (c ^ (b | !d), (7 * i) % 16)
            };
            let sum = f.wrapping_add(a).wrapping_add(k[i]).wrapping_add(words[g]);
            a = d;
            d = c;
            c = b;
            b = b.wrapping_add(sum.rotate_left(shifts[(i / 16) * 4 + (i % 4)]));
        }
        state[0] = state[0].wrapping_add(a);
        state[1] = state[1].wrapping_add(b);
        state[2] = state[2].wrapping_add(c);
        state[3] = state[3].wrapping_add(d);
    }

    let mut out = [0u8; 16];
    for (idx, val) in state.iter().enumerate() {
        out[idx * 4..(idx + 1) * 4].copy_from_slice(&val.to_le_bytes());
    }
    hex::encode(out)
}

pub fn content_id(value: &str) -> String {
    if !value.is_empty() && value.bytes().all(|b| b.is_ascii_digit()) {
        return value.to_owned();
    }
    let hash = value
        .as_bytes()
        .iter()
        .fold(14_695_981_039_346_656_037u64, |h, b| {
            (h ^ u64::from(*b)).wrapping_mul(1_099_511_628_211)
        });
    (4_503_599_627_370_496u64 + (hash & ((1u64 << 51) - 1))).to_string()
}

pub fn normalize_text(value: &str) -> String {
    value
        .nfkd()
        .filter(|c| !is_combining_mark(*c))
        .flat_map(char::to_lowercase)
        .collect()
}

/* =========================== GEESPORTS CRYPTO =========================== */

pub fn swap_pairs(s: &str) -> String {
    let chars: Vec<char> = s.chars().collect();
    let mut out = String::with_capacity(s.len());
    let mut i = 0;
    while i < chars.len() {
        if i + 1 < chars.len() {
            out.push(chars[i + 1]);
            out.push(chars[i]);
        } else {
            out.push(chars[i]);
        }
        i += 2;
    }
    out
}

pub fn reverse_str(s: &str) -> String {
    s.chars().rev().collect()
}

pub fn b64_decode_lenient(input: &str) -> Result<Vec<u8>, String> {
    let mut cleaned: String = input
        .chars()
        .filter(|c| !c.is_whitespace())
        .map(|c| match c {
            '-' => '+',
            '_' => '/',
            other => other,
        })
        .collect();
    match cleaned.len() % 4 {
        2 => cleaned.push_str("=="),
        3 => cleaned.push('='),
        1 => {
            cleaned.pop();
        }
        _ => {}
    }
    general_purpose::STANDARD
        .decode(cleaned.as_bytes())
        .map_err(|e| format!("Base64 inválido: {e}"))
}

pub fn b64_url_no_pad(bytes: &[u8]) -> String {
    general_purpose::URL_SAFE_NO_PAD.encode(bytes)
}

pub fn derive_geesports_key() -> [u8; 16] {
    let transformed = swap_pairs(&reverse_str(GEESPORTS_CERT_SHA256));
    let encoded = general_purpose::STANDARD.encode(transformed.as_bytes());
    let mut key = [0u8; 16];
    let src = encoded.as_bytes();
    let len = src.len().min(16);
    key[..len].copy_from_slice(&src[..len]);
    key
}

pub fn aes_128_cbc_decrypt(cipher_bytes: &[u8], key: &[u8; 16], iv: &[u8; 16]) -> Result<String, String> {
    let mut buf = cipher_bytes.to_vec();
    let pt = CbcDecryptor::<Aes128>::new(key.into(), iv.into())
        .decrypt_padded_mut::<Pkcs7>(&mut buf)
        .map_err(|_| "Error descifrando AES-128-CBC".to_string())?;
    String::from_utf8(pt.to_vec()).map_err(|e| e.to_string())
}

pub fn decode_sports_payload(raw_text: &str) -> Result<Value, String> {
    let text = raw_text.trim();
    if text.is_empty() {
        return Err("Respuesta vacía del servicio deportivo.".into());
    }
    if text.starts_with('{') || text.starts_with('[') {
        return serde_json::from_str(text).map_err(|e| e.to_string());
    }

    let native_key = derive_geesports_key();

    // Attempt 1: b64 -> utf8 -> swapPairs -> reverse -> b64 -> AES(NATIVE_KEY, "bkmlmKnk9i5Khs9n")
    if let Ok(s1_bytes) = b64_decode_lenient(text) {
        if let Ok(s1) = String::from_utf8(s1_bytes) {
            if let Ok(c1) = b64_decode_lenient(&reverse_str(&swap_pairs(&s1))) {
                if let Ok(plain1) = aes_128_cbc_decrypt(&c1, &native_key, b"bkmlmKnk9i5Khs9n") {
                    let t = plain1.trim();
                    if t.starts_with('{') || t.starts_with('[') {
                        if let Ok(val) = serde_json::from_str::<Value>(t) {
                            return Ok(val);
                        }
                    }
                }
            }
        }
    }

    // Attempt 2: b64 -> AES(NATIVE_KEY, "9Kkmbnli5hKsNm9k") -> swapPairs -> reverse -> b64 -> utf8
    if let Ok(c2) = b64_decode_lenient(text) {
        if let Ok(d2) = aes_128_cbc_decrypt(&c2, &native_key, b"9Kkmbnli5hKsNm9k") {
            if let Ok(p2_bytes) = b64_decode_lenient(&reverse_str(&swap_pairs(&d2))) {
                if let Ok(plain2) = String::from_utf8(p2_bytes) {
                    let t = plain2.trim();
                    if t.starts_with('{') || t.starts_with('[') {
                        if let Ok(val) = serde_json::from_str::<Value>(t) {
                            return Ok(val);
                        }
                    }
                }
            }
        }
    }

    // Attempt 3: b64 -> AES("l9K5bT5xC1wP7pK1", "k5K4nN7oU8hL6l19")
    if let Ok(c3) = b64_decode_lenient(text) {
        if let Ok(plain3) = aes_128_cbc_decrypt(&c3, b"l9K5bT5xC1wP7pK1", b"k5K4nN7oU8hL6l19") {
            let t = plain3.trim();
            if t.starts_with('{') || t.starts_with('[') {
                if let Ok(val) = serde_json::from_str::<Value>(t) {
                    return Ok(val);
                }
            }
        }
    }

    Err("No se pudo descifrar el catálogo deportivo.".into())
}

pub fn decode_sp_payload(raw_text: &str) -> Result<Value, String> {
    let reversed = reverse_str(raw_text.trim());
    let decoded_bytes = b64_decode_lenient(&reversed)?;
    let decoded = String::from_utf8(decoded_bytes).map_err(|e| e.to_string())?;
    let sep = decoded.find('|').ok_or("Formato SP inválido.")?;
    let rot: i32 = decoded[..sep].trim().parse().map_err(|_| "Rotación SP inválida.")?;
    let shifted = &decoded[sep + 1..];
    let mut out = String::with_capacity(shifted.len());
    for ch in shifted.chars() {
        if ch.is_ascii_lowercase() {
            let idx = ((ch as i32 - 'a' as i32 - rot).rem_euclid(26)) as u8;
            out.push((b'a' + idx) as char);
        } else if ch.is_ascii_uppercase() {
            let idx = ((ch as i32 - 'A' as i32 - rot).rem_euclid(26)) as u8;
            out.push((b'A' + idx) as char);
        } else {
            out.push(ch);
        }
    }
    serde_json::from_str(&out).map_err(|e| format!("JSON SP inválido: {e}"))
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    #[test]
    fn xuper_3des_roundtrip() {
        let payload = json!({"portalCode": "masnew", "apkVersion": "49920"});
        let encoded = xuper_encode(&payload).unwrap();
        let decoded = xuper_decode(&encoded).unwrap();
        assert_eq!(decoded, payload);
    }

    #[test]
    fn xuper_sign_o3_produces_32_hex_chars() {
        let sig = xuper_sign_o3("0123456789abcdef0123456789abcdef", 1700000000000);
        assert_eq!(sig.len(), 32);
        assert!(sig.bytes().all(|b| b.is_ascii_hexdigit()));
    }

    #[test]
    fn geesports_key_derivation_and_sp_decode() {
        let k = derive_geesports_key();
        assert_eq!(k.len(), 16);
        let orig = r#"{"url":"https://live.example/test.m3u8"}"#;
        let shifted: String = orig
            .chars()
            .map(|c| {
                if c.is_ascii_lowercase() {
                    (b'a' + ((c as u8 - b'a' + 3) % 26)) as char
                } else {
                    c
                }
            })
            .collect();
        let wrapped = format!("3|{shifted}");
        let b64 = general_purpose::STANDARD.encode(wrapped.as_bytes());
        let raw = reverse_str(&b64);
        let decoded = decode_sp_payload(&raw).unwrap();
        assert_eq!(decoded["url"], "https://live.example/test.m3u8");
    }
}
