//! Architecture check: the shared crates depend on no driver, so that adding a probe never
//! changes them. Drivers live under `core/drivers/`; only `rotisseur-core` gathers them, and the
//! bindings reach them through it.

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
/// Crates that reach the drivers through `rotisseur-core`'s registry, never one directly.
const REACH_DRIVERS_THROUGH_CORE: [&str; 1] = ["rotisseur-uniffi"];

/// Normal and build dependencies between workspace crates, and the driver crates among them.
struct Workspace {
    dependencies: BTreeMap<String, Vec<String>>,
    drivers: BTreeSet<String>,
}

fn workspace() -> Workspace {
    let output = Command::new(env!("CARGO"))
        .args(["metadata", "--format-version", "1", "--no-deps", "--offline"])
        .current_dir(env!("CARGO_MANIFEST_DIR"))
        .output()
        .unwrap();
    assert!(output.status.success(), "{}", String::from_utf8_lossy(&output.stderr));
    let metadata: Value = serde_json::from_slice(&output.stdout).unwrap();
    let drivers_dir = Path::new(metadata["workspace_root"].as_str().unwrap()).join("drivers");

    // Dev-dependencies only reach tests.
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
    Workspace { dependencies, drivers }
}

#[test]
fn shared_crates_depend_on_no_driver() {
    let Workspace { dependencies, drivers } = workspace();
    for crate_name in dependencies.keys() {
        if drivers.contains(crate_name)
            || MAY_DEPEND_ON_DRIVERS.contains(&crate_name.as_str())
            || REACH_DRIVERS_THROUGH_CORE.contains(&crate_name.as_str())
        {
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

// Scenario "Dependencies of the bindings" (core-bindings).
#[test]
fn bindings_reach_drivers_through_the_core_only() {
    let Workspace { dependencies, drivers } = workspace();
    for crate_name in REACH_DRIVERS_THROUGH_CORE {
        let direct = &dependencies[crate_name];
        assert!(
            direct.iter().any(|d| d == "rotisseur-core"),
            "{crate_name} does not depend on rotisseur-core: {direct:?}"
        );
        let found: Vec<&String> = direct.iter().filter(|d| drivers.contains(*d)).collect();
        assert!(found.is_empty(), "{crate_name} names drivers {found:?} directly");
    }
}
