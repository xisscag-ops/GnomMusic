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

/// Collapses consecutive duplicate characters and maps Cyrillic + phonetic lookalikes into a compact Latin key.
/// Example: "Кадиллак", "Кадилак", and "Cadillac" all map to "kadilak".
fn phonetic_key(word: &str) -> String {
    let mut latin = String::with_capacity(word.len() * 2);
    for ch in word.chars() {
        match ch {
            'а' => latin.push('a'),
            'б' => latin.push('b'),
            'в' | 'w' => latin.push('v'),
            'г' => latin.push('g'),
            'д' => latin.push('d'),
            'е' | 'ё' | 'э' => latin.push('e'),
            'ж' => latin.push_str("zh"),
            'з' => latin.push('z'),
            'и' | 'й' | 'ы' | 'y' => latin.push('i'),
            'к' | 'c' | 'q' => latin.push('k'),
            'л' => latin.push('l'),
            'м' => latin.push('m'),
            'н' => latin.push('n'),
            'о' => latin.push('o'),
            'п' => latin.push('p'),
            'р' => latin.push('r'),
            'с' => latin.push('s'),
            'т' => latin.push('t'),
            'у' => latin.push('u'),
            'ф' => latin.push('f'),
            'х' => latin.push('h'),
            'ц' => latin.push_str("ts"),
            'ч' => latin.push_str("ch"),
            'ш' | 'щ' => latin.push_str("sh"),
            'ъ' | 'ь' => {}
            'ю' => latin.push_str("yu"),
            'я' => latin.push_str("ya"),
            other => latin.push(other),
        }
    }
    let mut collapsed = String::with_capacity(latin.len());
    let mut prev: Option<char> = None;
    for ch in latin.chars() {
        if !ch.is_alphabetic() || prev != Some(ch) {
            collapsed.push(ch);
            prev = Some(ch);
        }
    }
    collapsed
}

/// Fast Damerau-Levenshtein check (returns true iff edit distance <= max_d).
fn edit_dist_le(a: &[char], b: &[char], max_d: usize) -> bool {
    let n = a.len();
    let m = b.len();
    if n.abs_diff(m) > max_d { return false; }
    if max_d == 0 { return a == b; }
    if n == 0 || m == 0 { return n.max(m) <= max_d; }

    let mut prev2 = vec![0usize; m + 1];
    let mut prev1: Vec<usize> = (0..=m).collect();
    let mut curr = vec![0usize; m + 1];

    for i in 1..=n {
        curr[0] = i;
        let mut row_min = curr[0];
        for j in 1..=m {
            let cost = usize::from(a[i - 1] != b[j - 1]);
            let mut v = (prev1[j] + 1)
                .min(curr[j - 1] + 1)
                .min(prev1[j - 1] + cost);
            if i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1] {
                v = v.min(prev2[j - 2] + 1);
            }
            curr[j] = v;
            if v < row_min { row_min = v; }
        }
        if row_min > max_d { return false; }
        std::mem::swap(&mut prev2, &mut prev1);
        std::mem::swap(&mut prev1, &mut curr);
    }
    prev1[m] <= max_d
}

fn token_fuzzy_matches(q_raw: &str, q_phon: &[char], track_words: &[(String, Vec<char>)]) -> bool {
    let has_alpha = q_raw.chars().any(|c| c.is_alphabetic());
    if !has_alpha {
        return track_words.iter().any(|(tw_raw, _)| tw_raw.contains(q_raw));
    }
    let q_len = q_phon.len();
    let max_d = if q_len >= 7 { 2 } else if q_len >= 4 { 1 } else { 0 };
    for (tw_raw, tw_phon) in track_words {
        if tw_raw.contains(q_raw) { return true; }
        if q_len >= 2 && tw_phon.len() >= q_len {
            if tw_phon.windows(q_len).any(|w| w == q_phon) { return true; }
        }
        if max_d > 0 {
            if edit_dist_le(q_phon, tw_phon, max_d) { return true; }
            // Also allow prefix-typo match for longer target words (e.g. typing first 5 chars with 1 typo)
            if tw_phon.len() > q_len + 1 && edit_dist_le(q_phon, &tw_phon[..q_len], 1) { return true; }
        }
    }
    false
}

#[derive(Default)]
struct Index {
    names: Vec<String>,
    words: Vec<Vec<(String, Vec<char>)>>,
    exact: HashMap<String, i32>,
}

impl Index {
    fn build(rows: &str) -> Self {
        let mut index = Self::default();
        for (i, title) in rows.lines().enumerate() {
            let name = normalize(title);
            if !name.is_empty() { index.exact.entry(name.clone()).or_insert(i as i32); }
            let w: Vec<(String, Vec<char>)> = name
                .split_whitespace()
                .map(|part| {
                    let p: Vec<char> = phonetic_key(part).chars().collect();
                    (part.to_string(), p)
                })
                .collect();
            index.words.push(w);
            index.names.push(name);
        }
        index
    }

    fn search(&self, query: &str) -> Vec<i32> {
        let q = normalize(query);
        if q.is_empty() { return (0..self.names.len() as i32).collect(); }
        let tokens: Vec<(&str, Vec<char>)> = q
            .split_whitespace()
            .map(|w| (w, phonetic_key(w).chars().collect()))
            .collect();
        let mut prefix = Vec::new();
        let mut contains = Vec::new();
        let mut fuzzy = Vec::new();
        for (i, name) in self.names.iter().enumerate() {
            if name.starts_with(&q) {
                prefix.push(i as i32);
            } else if tokens.iter().all(|(word, _)| name.contains(word)) {
                contains.push(i as i32);
            } else if tokens.iter().all(|(raw, phon)| token_fuzzy_matches(raw, phon, &self.words[i])) {
                fuzzy.push(i as i32);
            }
        }
        prefix.extend(contains);
        prefix.extend(fuzzy);
        prefix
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
    #[test] fn typo_tolerant_search() {
        let index = Index::build("MORGENSHTERN - Кадиллак\nMorgenshtern - Cadillac\nКино - Группа крови");
        assert_eq!(index.search("Кадилак"), [0, 1]);
        assert_eq!(index.search("Моргенштерм"), [0, 1]);
        assert_eq!(index.search("група кровы"), [2]);
        assert_eq!(index.search("каддилак"), [0, 1]);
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
