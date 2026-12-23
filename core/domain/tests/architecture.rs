//! Architecture check: every crate of the workspace has a role, and its role fixes which crates of
//! the workspace it may depend on. `rotisseur-domain` depends on none, so that adding a probe never
//! changes the model, the driver contract or the shared rules. Drivers live under `core/drivers/`
//! and depend on the domain only; only `rotisseur-core` gathers them, and the bindings reach them
//! through it. The C ABI reaches them through the core too, and is the one crate with `unsafe`
//! code: its lints are the workspace's but for `unsafe_code`.
//!
//! A crate this test does not list fails it: a crate is added only for a boundary that Cargo or
//! this test checks (`docs/ARCHITECTURE.md`, "Crates: module first").

#![expect(
    clippy::indexing_slicing,
    clippy::unwrap_used,
    reason = "test code: a failure stops the test, which is how a test fails"
)]

use std::collections::BTreeMap;
use std::path::{Path, PathBuf};
use std::process::Command;

use serde_json::Value;

/// What a crate is for, which fixes what it may depend on.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum Role {
    /// Below every driver: the model, the driver contract and the shared rules.
    Domain,
    /// One probe type, under `core/drivers/`.
    Driver,
    /// The registry: the one shipped crate that knows every driver.
    Core,
    /// The bindings for clients in other languages, with the standard library and UniFFI.
    Bindings,
    /// The C ABI for firmware, such as the ESPHome component: the one crate with `unsafe` code.
    CAbi,
    /// The recorded fixtures, for tests only.
    TestKit,
}

impl Role {
    /// The roles of the workspace crates a crate of this role may depend on, outside its tests.
    fn may_depend_on(self) -> &'static [Role] {
        match self {
            Role::Domain => &[],
            Role::Driver => &[Role::Domain],
            Role::Core | Role::TestKit => &[Role::Domain, Role::Driver],
            Role::Bindings | Role::CAbi => &[Role::Core],
        }
    }
}

/// Every crate of the workspace but the drivers, with its role. Drivers are found by their path.
const CRATES: [(&str, Role); 5] = [
    ("rotisseur-domain", Role::Domain),
    ("rotisseur-core", Role::Core),
    ("rotisseur-uniffi", Role::Bindings),
    ("rotisseur-c", Role::CAbi),
    ("rotisseur-testkit", Role::TestKit),
];

/// A crate of the workspace: its role, and its normal and build dependencies, in the workspace or
/// not. Dev-dependencies only reach tests.
struct Crate {
    role: Role,
    dependencies: Vec<String>,
    manifest: PathBuf,
}

fn workspace() -> BTreeMap<String, Crate> {
    let output = Command::new(env!("CARGO"))
        .args(["metadata", "--format-version", "1", "--no-deps", "--offline"])
        .current_dir(env!("CARGO_MANIFEST_DIR"))
        .output()
        .unwrap();
    assert!(output.status.success(), "{}", String::from_utf8_lossy(&output.stderr));
    let metadata: Value = serde_json::from_slice(&output.stdout).unwrap();
    let drivers_dir = Path::new(metadata["workspace_root"].as_str().unwrap()).join("drivers");

    let mut crates = BTreeMap::new();
    let mut unlisted = Vec::new();
    for package in metadata["packages"].as_array().unwrap() {
        let name = package["name"].as_str().unwrap().to_owned();
        let manifest = PathBuf::from(package["manifest_path"].as_str().unwrap());
        let role = if manifest.starts_with(&drivers_dir) {
            Some(Role::Driver)
        } else {
            CRATES.iter().find(|(listed, _)| *listed == name).map(|&(_, role)| role)
        };
        let Some(role) = role else {
            unlisted.push(name);
            continue;
        };
        let dependencies = package["dependencies"]
            .as_array()
            .unwrap()
            .iter()
            .filter(|d| d["kind"].as_str() != Some("dev"))
            .map(|d| d["name"].as_str().unwrap().to_owned())
            .collect();
        crates.insert(name, Crate { role, dependencies, manifest });
    }
    assert!(
        unlisted.is_empty(),
        "crates with no role in this test: {unlisted:?}. A crate is added only for a boundary \
         that Cargo or this test checks: see \"Crates: module first\" in docs/ARCHITECTURE.md"
    );
    for (listed, _) in CRATES {
        assert!(crates.contains_key(listed), "{listed} is listed here but not in the workspace");
    }
    assert_eq!(crates["rotisseur-thermomix-sensor"].role, Role::Driver);
    crates
}

#[test]
fn every_crate_has_a_role() {
    workspace();
}

// Scenarios "Architecture check" (probe-model, link-state): the model and the link state are
// modules of `rotisseur-domain`, which depends on no crate of the workspace, so on no driver.
#[test]
fn crates_depend_only_on_what_their_role_allows() {
    let crates = workspace();
    for (name, krate) in &crates {
        for dependency in &krate.dependencies {
            if let Some(used) = crates.get(dependency) {
                assert!(
                    krate.role.may_depend_on().contains(&used.role),
                    "{name} ({:?}) depends on {dependency} ({:?})",
                    krate.role,
                    used.role
                );
            }
        }
    }
}

// Scenario "Dependencies of the bindings" (core-bindings).
#[test]
fn bindings_reach_drivers_through_the_core_only() {
    let crates = workspace();
    let bindings = |c: &&Crate| matches!(c.role, Role::Bindings | Role::CAbi);
    for (name, bindings) in crates.iter().filter(|(_, c)| bindings(c)) {
        let direct = &bindings.dependencies;
        assert!(
            direct.iter().any(|d| d == "rotisseur-core"),
            "{name} does not depend on rotisseur-core: {direct:?}"
        );
        let found: Vec<&String> = direct
            .iter()
            .filter(|d| crates.get(*d).is_some_and(|c| c.role == Role::Driver))
            .collect();
        assert!(found.is_empty(), "{name} names drivers {found:?} directly");
    }
}

/// UniFFI brings the standard library and the MPL licence: the bindings keep them to themselves.
#[test]
fn only_the_bindings_use_uniffi() {
    for (name, krate) in &workspace() {
        if krate.role != Role::Bindings {
            assert!(!krate.dependencies.iter().any(|d| d == "uniffi"), "{name} depends on uniffi");
        }
    }
}

fn manifest(path: &Path) -> toml::Table {
    std::fs::read_to_string(path).unwrap().parse().unwrap()
}

/// Every crate takes the workspace's lints; the C ABI restates them, since a crate cannot relax a
/// lint the workspace forbids, and differs only by allowing `unsafe` code.
#[test]
fn only_the_c_abi_allows_unsafe_code() {
    let crates = workspace();
    let root = crates["rotisseur-domain"].manifest.parent().unwrap().parent().unwrap();
    let workspace_lints = manifest(&root.join("Cargo.toml"))["workspace"]["lints"].clone();
    for (name, krate) in &crates {
        let lints = manifest(&krate.manifest).get("lints").cloned();
        if krate.role == Role::CAbi {
            let mut lints = lints.unwrap();
            let rust = lints["rust"].as_table_mut().unwrap();
            assert_eq!(rust.get("unsafe_code").and_then(toml::Value::as_str), Some("allow"));
            rust.insert("unsafe_code".to_owned(), "forbid".into());
            assert_eq!(lints, workspace_lints, "{name}: the workspace's lints but `unsafe_code`");
        } else {
            let expected: toml::Table = "workspace = true".parse().unwrap();
            assert_eq!(
                lints,
                Some(toml::Value::Table(expected)),
                "{name} takes the workspace's lints"
            );
        }
    }
}
