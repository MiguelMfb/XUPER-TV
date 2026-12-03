use serde::{Deserialize, Serialize};
use serde_json::Value;
use std::fs;
use std::path::PathBuf;
use std::sync::Mutex;

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct LocalState {
    #[serde(default)]
    pub favorites: Vec<Value>,
    #[serde(default)]
    pub history: Vec<Value>,
}

pub struct StateStore {
    path: PathBuf,
    inner: Mutex<LocalState>,
}

impl StateStore {
    pub fn open() -> Self {
        let dir = data_dir();
        let _ = fs::create_dir_all(&dir);
        let path = dir.join("state.json");
        let loaded = fs::read_to_string(&path)
            .ok()
            .and_then(|s| serde_json::from_str::<LocalState>(&s).ok())
            .unwrap_or_default();
        Self {
            path,
            inner: Mutex::new(loaded),
        }
    }

    pub fn snapshot(&self) -> LocalState {
        self.inner.lock().unwrap().clone()
    }

    fn save_locked(&self, st: &LocalState) {
        if let Ok(json) = serde_json::to_string_pretty(st) {
            let tmp = self.path.with_extension("json.tmp");
            if fs::write(&tmp, &json).is_ok() {
                let _ = fs::rename(&tmp, &self.path);
            } else {
                let _ = fs::write(&self.path, &json);
            }
        }
    }

    pub fn toggle_favorite(&self, item: Value) -> (bool, Vec<Value>) {
        let mut st = self.inner.lock().unwrap();
        let kind = item["kind"].as_str().unwrap_or("");
        let id = item["id"].as_str().unwrap_or("");
        if let Some(pos) = st
            .favorites
            .iter()
            .position(|x| x["kind"].as_str() == Some(kind) && x["id"].as_str() == Some(id))
        {
            st.favorites.remove(pos);
            self.save_locked(&st);
            (false, st.favorites.clone())
        } else {
            st.favorites.insert(0, item);
            if st.favorites.len() > 300 {
                st.favorites.truncate(300);
            }
            self.save_locked(&st);
            (true, st.favorites.clone())
        }
    }

    pub fn record_history(&self, item: Value) -> Vec<Value> {
        let mut st = self.inner.lock().unwrap();
        let kind = item["kind"].as_str().unwrap_or("");
        let id = item["id"].as_str().unwrap_or("");
        st.history
            .retain(|x| !(x["kind"].as_str() == Some(kind) && x["id"].as_str() == Some(id)));
        st.history.insert(0, item);
        if st.history.len() > 80 {
            st.history.truncate(80);
        }
        self.save_locked(&st);
        st.history.clone()
    }
}

fn data_dir() -> PathBuf {
    #[cfg(target_os = "macos")]
    {
        if let Some(home) = std::env::var_os("HOME") {
            return PathBuf::from(home)
                .join("Library")
                .join("Application Support")
                .join("XuperTV");
        }
    }
    if let Some(appdata) = std::env::var_os("APPDATA") {
        return PathBuf::from(appdata).join("XuperTV");
    }
    if let Some(home) = std::env::var_os("HOME") {
        return PathBuf::from(home).join(".local").join("share").join("XuperTV");
    }
    std::env::temp_dir().join("XuperTV")
}
