#!/usr/bin/env bash
# Turn a clean checkout into the tree of an ESPHome release tag: the core's builds, one per Rust
# target the component names, and their licence texts join the component, and the package's
# component source points at the tag. Stages the result without committing it: the release
# workflow commits and tags it, and `just esphome-check` checks it on a scratch copy
# (openspec/changes/archive/2026-12-24-add-esphome-package/design.md).
#
# Usage: scripts/esphome-release-tree.sh <tag> <builds>
#   <tag>     esphome-<number>
#   <builds>  a folder with <target>/rotisseur_c.o for each target, and Rust-crates.txt, as
#             `just esphome-build` and `just esphome-licences` write them
set -euo pipefail

if [[ $# -ne 2 ]]; then
    echo "usage: $0 <tag> <builds>" >&2
    exit 2
fi
tag=$1
builds=$(cd "$2" && pwd)
if [[ ! $tag =~ ^esphome-[0-9]+$ ]]; then
    echo "$tag: a release tag is esphome-<number>" >&2
    exit 1
fi

cd "$(git rev-parse --show-toplevel)"
component=esphome/components/rotisseur
package=esphome/rotisseur.yaml
if [[ -n $(git status --porcelain --untracked-files=normal) ]]; then
    echo "The tree has changes: a release starts from a clean checkout." >&2
    git status --short >&2
    exit 1
fi

# The targets the component links, read from its RUST_TARGETS table.
targets=$(sed -n '/^RUST_TARGETS = {/,/^}/s/.*: "\([^"]*\)",$/\1/p' "$component/__init__.py" | sort -u)
if [[ -z $targets ]]; then
    echo "$component/__init__.py: no Rust target in RUST_TARGETS" >&2
    exit 1
fi

rm -rf "${component:?}/lib"
for target in $targets; do
    build="$builds/$target/rotisseur_c.o"
    [[ -f $build ]] || { echo "$build: missing" >&2; exit 1; }
    mkdir -p "$component/lib/$target"
    cp "$build" "$component/lib/$target/rotisseur_c.o"
done
[[ -f $builds/Rust-crates.txt ]] || { echo "$builds/Rust-crates.txt: missing" >&2; exit 1; }
cp "$builds/Rust-crates.txt" "$component/lib/Rust-crates.txt"

source_line='  rotisseur_component_source: github://jeje/rotisseur'
if [[ $(grep -cxF "$source_line" "$package") -ne 1 ]]; then
    echo "$package: expected one line '$source_line'" >&2
    exit 1
fi
sed -i.bak "s|^$source_line\$|$source_line@$tag|" "$package"
rm "$package.bak"

# The builds are ignored in a clone; a release tag carries them.
git add --force "$component/lib"
git add "$package"

# Nothing else changes: the builds, and one line of the package.
unexpected=$(git diff --cached --name-only HEAD | grep -vxF "$package" | grep -v "^$component/lib/" || true)
if [[ -n $unexpected ]]; then
    echo "The release changes more than the builds and the package:" >&2
    echo "$unexpected" >&2
    exit 1
fi
changed=$(git diff --cached --numstat HEAD -- "$package" | cut -f1)
if [[ $changed != 1 ]]; then
    echo "$package: expected one changed line, found $changed" >&2
    exit 1
fi
echo "Release tree for $tag staged: $(git diff --cached --name-only HEAD | wc -l | tr -d ' ') files."
