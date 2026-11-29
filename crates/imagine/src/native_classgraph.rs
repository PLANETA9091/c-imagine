//! JNI entries for the class-hierarchy index (`dev.cim.bootstrap.NativeClassGraph`).
//!
//! One process-global index, built once from the jar list and then queried in
//! batch: [`Java_dev_cim_bootstrap_NativeClassGraph_classify0`] answers a whole
//! jar's worth of "is this class a subtype of root i" questions in a single
//! crossing. Every entry point fails soft (0 / false / null) and logs; the Java
//! side keeps its own walk as the fallback.
//!
//! Every entry runs under [`guard`]: a Rust panic must never unwind across the
//! `extern "system"` boundary (that aborts the JVM). A panic yields the entry's
//! fail-soft value and a log line instead. A poisoned lock is treated as its
//! inner value, since the index is only ever replaced whole.

use std::panic::{catch_unwind, AssertUnwindSafe};
use std::path::{Path, PathBuf};
use std::sync::{Arc, RwLock};

use jni::objects::{JClass, JIntArray, JObject, JObjectArray, JString};
use jni::sys::{jboolean, jint, jintArray, jobjectArray};
use jni::JNIEnv;

use cim_classgraph::Index;

/// Upper bound on the ancestors returned by one `ancestors0` call. A real hierarchy stays far
/// below this; the cap keeps the JNI local-reference frame bounded.
pub const MAX_ANCESTOR_REFS: usize = 4096;

static INDEX: RwLock<Option<Arc<Index>>> = RwLock::new(None);

fn current() -> Option<Arc<Index>> {
    INDEX.read().unwrap_or_else(|e| e.into_inner()).clone()
}

/// Runs one JNI entry body, converting a panic into `fallback` plus a log line.
fn guard<T>(what: &str, fallback: T, body: impl FnOnce() -> T) -> T {
    match catch_unwind(AssertUnwindSafe(body)) {
        Ok(v) => v,
        Err(_) => {
            eprintln!("{} ERROR: classgraph {what} panicked", cim_core::LOG_PREFIX);
            fallback
        }
    }
}

/// Truncates an ancestor list to [`MAX_ANCESTOR_REFS`] entries.
fn cap_ancestors(mut list: Vec<String>) -> Vec<String> {
    list.truncate(MAX_ANCESTOR_REFS);
    list
}

fn read_strings(env: &mut JNIEnv, arr: &JObjectArray) -> Result<Vec<String>, String> {
    let n = env
        .get_array_length(arr)
        .map_err(|e| format!("array length: {e}"))?;
    let mut out = Vec::with_capacity(n as usize);
    for i in 0..n {
        let obj = env
            .get_object_array_element(arr, i)
            .map_err(|e| format!("element {i}: {e}"))?;
        if obj.is_null() {
            out.push(String::new());
            continue;
        }
        let js = JString::from(obj);
        let s: String = env
            .get_string(&js)
            .map_err(|e| format!("get_string: {e}"))?
            .into();
        out.push(s);
    }
    Ok(out)
}

fn jstr(env: &mut JNIEnv, s: JString) -> Result<String, String> {
    Ok(env
        .get_string(&s)
        .map_err(|e| format!("get_string: {e}"))?
        .into())
}

/// `static native int build0(String[] jars, String cacheDir, String[] mappings);`
/// Builds (or loads from cache) the global index. `mappings` entries are `jar\tmapping`
/// pairs: that jar's obfuscated class names are renamed through the ProGuard mapping file.
/// Returns the class count, or -1.
///
/// # Safety
/// Standard JNI contract; arguments are valid references owned by the caller frame.
#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_dev_cim_bootstrap_NativeClassGraph_build0<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    jars: JObjectArray<'local>,
    cache_dir: JString<'local>,
    mappings: JObjectArray<'local>,
) -> jint {
    let run = guard(
        "build0",
        Err("panic".to_string()),
        AssertUnwindSafe(|| {
            (|| -> Result<usize, String> {
                let paths: Vec<PathBuf> = read_strings(&mut env, &jars)?
                    .into_iter()
                    .map(PathBuf::from)
                    .collect();
                let pairs: Vec<(PathBuf, PathBuf)> = read_strings(&mut env, &mappings)?
                    .into_iter()
                    .filter_map(|entry| {
                        let (jar, map) = entry.split_once('\t')?;
                        Some((PathBuf::from(jar), PathBuf::from(map)))
                    })
                    .collect();
                let cache = jstr(&mut env, cache_dir)?;
                let idx = if cache.is_empty() {
                    cim_classgraph::build_mapped(&paths, &pairs)
                } else {
                    cim_classgraph::load_or_build_mapped(&paths, &pairs, Path::new(&cache))
                };
                let n = idx.len();
                *INDEX.write().unwrap_or_else(|e| e.into_inner()) = Some(Arc::new(idx));
                Ok(n)
            })()
        }),
    );
    match run {
        Ok(n) => {
            eprintln!("{} classgraph: indexed {n} class(es)", cim_core::LOG_PREFIX);
            n as jint
        }
        Err(e) => {
            eprintln!("{} ERROR: classgraph build: {e}", cim_core::LOG_PREFIX);
            -1
        }
    }
}

/// `static native int[] classify0(String[] classes, String[] roots);`
/// Per class: bit i set when it is a proper subtype of roots[i] (at most 32 roots).
/// Returns null when no index is built or the arguments cannot be read.
///
/// # Safety
/// Standard JNI contract.
#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_dev_cim_bootstrap_NativeClassGraph_classify0<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    classes: JObjectArray<'local>,
    roots: JObjectArray<'local>,
) -> jintArray {
    let Some(idx) = current() else {
        return std::ptr::null_mut();
    };
    let run = guard(
        "classify0",
        Err("panic".to_string()),
        AssertUnwindSafe(|| {
            (|| -> Result<Vec<i32>, String> {
                let cls = read_strings(&mut env, &classes)?;
                let rts = read_strings(&mut env, &roots)?;
                let cls_ref: Vec<&str> = cls.iter().map(String::as_str).collect();
                let rts_ref: Vec<&str> = rts.iter().map(String::as_str).collect();
                Ok(idx
                    .classify(&cls_ref, &rts_ref)
                    .into_iter()
                    .map(|m| m as i32)
                    .collect())
            })()
        }),
    );
    match run {
        Ok(mask) => {
            let arr: JIntArray = match env.new_int_array(mask.len() as i32) {
                Ok(a) => a,
                Err(_) => return std::ptr::null_mut(),
            };
            if env.set_int_array_region(&arr, 0, &mask).is_err() {
                return std::ptr::null_mut();
            }
            arr.into_raw()
        }
        Err(e) => {
            eprintln!("{} ERROR: classgraph classify: {e}", cim_core::LOG_PREFIX);
            std::ptr::null_mut()
        }
    }
}

/// `static native boolean isSubclass0(String cls, String target);` (strict, transitive)
///
/// # Safety
/// Standard JNI contract.
#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_dev_cim_bootstrap_NativeClassGraph_isSubclass0<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    cls: JString<'local>,
    target: JString<'local>,
) -> jboolean {
    guard(
        "isSubclass0",
        0,
        AssertUnwindSafe(|| {
            let Some(idx) = current() else { return 0 };
            let (Ok(c), Ok(t)) = (jstr(&mut env, cls), jstr(&mut env, target)) else {
                return 0;
            };
            idx.is_subclass(&c, &t) as jboolean
        }),
    )
}

/// `static native String[] ancestors0(String cls);` Empty array when unknown. At most
/// [`MAX_ANCESTOR_REFS`] names are returned; the element refs live in their own local frame.
///
/// # Safety
/// Standard JNI contract.
#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_dev_cim_bootstrap_NativeClassGraph_ancestors0<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    cls: JString<'local>,
) -> jobjectArray {
    guard(
        "ancestors0",
        std::ptr::null_mut(),
        AssertUnwindSafe(|| {
            let Ok(c) = jstr(&mut env, cls) else {
                return std::ptr::null_mut();
            };
            let list = cap_ancestors(current().map(|i| i.ancestors(&c)).unwrap_or_default());
            let capacity = (list.len() as i32).saturating_add(8);
            let built = env.with_local_frame_returning_local(capacity, |env| {
                let string_class = env.find_class("java/lang/String")?;
                let arr = env.new_object_array(list.len() as i32, string_class, JObject::null())?;
                for (i, s) in list.iter().enumerate() {
                    let js = env.new_string(s)?;
                    env.set_object_array_element(&arr, i as i32, &js)?;
                }
                Ok::<JObject, jni::errors::Error>(arr.into())
            });
            match built {
                Ok(obj) => JObjectArray::from(obj).into_raw(),
                Err(_) => std::ptr::null_mut(),
            }
        }),
    )
}

/// `static native boolean known0(String cls);` true when the class is in the index.
///
/// # Safety
/// Standard JNI contract.
#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_dev_cim_bootstrap_NativeClassGraph_known0<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    cls: JString<'local>,
) -> jboolean {
    guard(
        "known0",
        0,
        AssertUnwindSafe(|| {
            let Some(idx) = current() else { return 0 };
            let Ok(c) = jstr(&mut env, cls) else { return 0 };
            idx.knows(&c) as jboolean
        }),
    )
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn guard_returns_fallback_on_panic() {
        let v: i32 = guard("test", 7, || panic!("boom"));
        assert_eq!(v, 7);
        assert_eq!(guard("test", 7, || 3), 3);
    }

    #[test]
    fn poisoned_index_lock_is_still_readable() {
        let lock = RwLock::new(Some(Arc::new(Index::default())));
        let _ = catch_unwind(AssertUnwindSafe(|| {
            let _g = lock.write().unwrap();
            panic!("poison");
        }));
        assert!(lock.is_poisoned());
        let read = lock.read().unwrap_or_else(|e| e.into_inner()).clone();
        assert!(read.is_some());
    }

    #[test]
    fn ancestors_are_capped() {
        let big: Vec<String> = (0..MAX_ANCESTOR_REFS + 10)
            .map(|i| format!("a/C{i}"))
            .collect();
        let capped = cap_ancestors(big);
        assert_eq!(capped.len(), MAX_ANCESTOR_REFS);
        assert_eq!(capped[0], "a/C0");
        let small = cap_ancestors(vec!["x".into()]);
        assert_eq!(small, vec!["x".to_string()]);
    }
}
