//! Architecture check: the shared crates depend on no driver, so that adding a probe never
//! changes them. Drivers live under `core/drivers/`; only `rotisseur-core` gathers them.

#![expect(
    clippy::indexing_slicing,
    clippy::unwrap_used,
    reason = "test code: a failure stops the test, which is how a test fails"
)]

use std::collections::{BTreeMap, BTreeSet};
use std::path::Path;
use std::process::Command;

use serde_json::Value;

const MAY_DEPEND_ON_DRIVERS: [&str; 2] = ["rotisseur-core", "rotisseur-testkit"];

#[test]
fn shared_crates_depend_on_no_driver() {
    let output = Command::new(env!("CARGO"))
        .args(["metadata", "--format-version", "1", "--no-deps", "--offline"])
        .current_dir(env!("CARGO_MANIFEST_DIR"))
        .output()
        .unwrap();
    assert!(output.status.success(), "{}", String::from_utf8_lossy(&output.stderr));
    let metadata: Value = serde_json::from_slice(&output.stdout).unwrap();
    let drivers_dir = Path::new(metadata["workspace_root"].as_str().unwrap()).join("drivers");

    // Normal and build dependencies between workspace crates; dev-dependencies only reach tests.
    let mut dependencies: BTreeMap<String, Vec<String>> = BTreeMap::new();
    let mut drivers = BTreeSet::new();
    for package in metadata["packages"].as_array().unwrap() {
        let name = package["name"].as_str().unwrap().to_owned();
        if Path::new(package["manifest_path"].as_str().unwrap()).starts_with(&drivers_dir) {
            drivers.insert(name.clone());
        }
        let used = package["dependencies"]
            .as_array()
            .unwrap()
            .iter()
            .filter(|d| d["kind"].as_str() != Some("dev"))
            .map(|d| d["name"].as_str().unwrap().to_owned());
        dependencies.insert(name, used.collect());
    }
    assert!(drivers.contains("rotisseur-thermomix-sensor"), "drivers found: {drivers:?}");
    assert!(dependencies.contains_key("rotisseur-model"));

    for crate_name in dependencies.keys() {
        if drivers.contains(crate_name) || MAY_DEPEND_ON_DRIVERS.contains(&crate_name.as_str()) {
            continue;
        }
        let mut reached = BTreeSet::new();
        let mut stack = vec![crate_name.clone()];
        while let Some(current) = stack.pop() {
            for dependency in dependencies.get(&current).into_iter().flatten() {
                if reached.insert(dependency.clone()) {
                    stack.push(dependency.clone());
                }
            }
        }
        let found: Vec<&String> = reached.intersection(&drivers).collect();
        assert!(found.is_empty(), "{crate_name} depends on drivers {found:?}");
    }
}
