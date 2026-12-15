//! CPU-only library work. No polling threads or audio buffers cross JNI.
use std::collections::{HashMap, HashSet};

fn normalize(text: &str) -> String {
    let mut out = String::with_capacity(text.len());
    for word in text.split_whitespace() {
        let lower = word.to_lowercase();
        let token = lower.trim_matches(|c: char| !c.is_alphanumeric());
        if token.starts_with("http") || token.contains("muzmo") ||
            [".ru",".com",".net",".org",".su",".fm",".me",".xyz"].iter().any(|e| token.ends_with(e)) { continue; }
        let stem = token.strip_suffix(".mp3").unwrap_or(token);
        for part in stem.split(|c: char| !c.is_alphanumeric()).filter(|v| !v.is_empty()) {
            if !out.is_empty() { out.push(' '); }
            out.extend(part.chars().map(|c| if c == 'ё' { 'е' } else { c }));
        }
    }
    out
}

#[derive(Default)]
struct Index {
    names: Vec<String>,
    exact: HashMap<String, i32>,
}

impl Index {
    fn build(rows: &str) -> Self {
        let mut index = Self::default();
        for (i, title) in rows.lines().enumerate() {
            let name = normalize(title);
            if !name.is_empty() { index.exact.entry(name.clone()).or_insert(i as i32); }
            index.names.push(name);
        }
        index
    }

    fn search(&self, query: &str) -> Vec<i32> {
        let q = normalize(query);
        let tokens: Vec<_> = q.split_whitespace().collect();
        let mut result = Vec::new();
        let mut partial = Vec::new();
        for (i, name) in self.names.iter().enumerate() {
            if name.starts_with(&q) { result.push(i as i32); }
            else if tokens.iter().all(|word| name.contains(word)) { partial.push(i as i32); }
        }
        result.extend(partial);
        result
    }

    fn match_list(&self, list: &str) -> Vec<i32> {
        list.lines().map(|s| self.exact.get(&normalize(s)).copied().unwrap_or(-1)).collect()
    }
}

// Return source offsets, leaving the original library order intact.
fn unique(existing: &str, incoming: &str) -> Vec<i32> {
    let mut seen: HashSet<_> = existing.lines().collect();
    incoming.lines().enumerate().filter(|(_, key)| !key.is_empty() && seen.insert(*key))
        .map(|(i, _)| i as i32).collect()
}

fn shuffle(count: usize, first: usize, mut seed: u64) -> Vec<i32> {
    let mut order: Vec<_> = (0..count as i32).collect();
    if first < count { order.swap(0, first); }
    for i in (2..count).rev() {
        seed = seed.wrapping_mul(6364136223846793005).wrapping_add(1);
        order.swap(i, 1 + ((seed >> 32) as usize % i));
    }
    order
}

#[cfg(target_os = "android")]
mod android {
    use super::*;
    use jni::{JNIEnv, objects::{JClass, JString}, sys::{jintArray,jstring}};
    use std::sync::{OnceLock, RwLock};
    static INDEX: OnceLock<RwLock<Index>> = OnceLock::new();

    fn text(env: &mut JNIEnv, value: &JString) -> String {
        env.get_string(value).map(Into::into).unwrap_or_default()
    }

    #[no_mangle]
    pub extern "system" fn Java_com_musicgnom_app_Engine_normalize(mut env: JNIEnv, _: JClass, title: JString) -> jstring {
        let name = normalize(&text(&mut env, &title));
        env.new_string(name).map(|s| s.into_raw()).unwrap_or_default()
    }

    #[no_mangle]
    pub extern "system" fn Java_com_musicgnom_app_Engine_run(mut env: JNIEnv, _: JClass, op: i32,
        value: JString, other: JString, count: i32, first: i32, seed: i64) -> jintArray {
        let index = INDEX.get_or_init(Default::default);
        let input = text(&mut env, &value);
        let result = match op {
            0 => { let next = Index::build(&input); *index.write().unwrap() = next; vec![] }
            1 => index.read().unwrap().search(&input),
            2 => index.read().unwrap().match_list(&input),
            3 => unique(&input, &text(&mut env, &other)),
            4 => shuffle(count.max(0) as usize, first as usize, seed as u64),
            _ => vec![],
        };
        let Ok(array) = env.new_int_array(result.len() as i32) else { return std::ptr::null_mut() };
        if !result.is_empty() && env.set_int_array_region(&array, 0, &result).is_err() { return std::ptr::null_mut(); }
        array.into_raw()
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test] fn search_and_import() {
        let index = Index::build("КИНО — Группа крови (muzmo.ru)\nАртём - Ёлка.mp3\nКрови");
        assert_eq!(index.search("крови"), [2,0]);
        assert_eq!(index.search("гр кино"), [0]);
        assert_eq!(index.match_list("Артем Елка\nunknown"), [1,-1]);
        assert_eq!(unique("x\ny", "y\nz\nz\nb"), [1,3]);
    }
    #[test] fn no_repeats() {
        for n in 1..100 {
            let mut queue = shuffle(n, n-1, 21);
            assert_eq!(queue[0], (n-1) as i32);
            queue.sort(); assert_eq!(queue, (0..n as i32).collect::<Vec<_>>());
        }
    }
    #[test] fn large_library() {
        let data = (0..50000).map(|i| format!("Artist - Track {}\n", i)).collect::<String>();
        let index = Index::build(&data);
        assert_eq!(index.search("track 49999"), [49999]);
        assert_eq!(index.match_list(&data).len(), 50000);
    }
}
