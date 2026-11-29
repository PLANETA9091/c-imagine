//! Index build must survive unreadable members among many jars (threaded path).
mod support;
use cim_classgraph::build;
use std::path::PathBuf;
use support::{class_file, jar};

#[test]
fn garbage_jars_among_valid_ones_do_not_lose_classes() {
    let dir = std::env::temp_dir().join(format!("cim-classgraph-robust-{}", std::process::id()));
    let _ = std::fs::remove_dir_all(&dir);
    std::fs::create_dir_all(&dir).unwrap();
    let mut paths: Vec<PathBuf> = Vec::new();
    for i in 0..8 {
        let p = dir.join(format!("bad{i}.jar"));
        std::fs::write(&p, b"not a zip archive").unwrap();
        paths.push(p);
        let good = dir.join(format!("good{i}.jar"));
        let bytes = jar(&[(
            &format!("pkg/G{i}.class"),
            class_file(
                &format!("pkg/G{i}"),
                Some("java/lang/Object"),
                &[],
                0x21,
                false,
            ),
        )]);
        std::fs::write(&good, bytes).unwrap();
        paths.push(good);
    }
    let idx = build(&paths);
    for i in 0..8 {
        assert!(idx.knows(&format!("pkg/G{i}")), "class G{i} lost");
    }
    assert_eq!(idx.len(), 8);
    let _ = std::fs::remove_dir_all(&dir);
}
