# gateway-package Specification

## Purpose

How a device gets the gateway: one package that an existing ESPHome configuration imports from a
release tag, which carries the core prebuilt for each supported chip and the licence texts of the
crates it links.

## Requirements

### Requirement: Imported as a package

A device configuration SHALL get the gateway by importing one package from a release tag, next
to its own blocks, which it keeps: its Bluetooth proxy, its credentials and its other components.
The package SHALL declare one probe, with the entities the component's README lists.

#### Scenario: Existing device with a Bluetooth proxy

- **GIVEN** the configuration of an existing device that runs a Bluetooth proxy, with placeholder
  credentials
- **WHEN** it imports the package and is compiled for each supported chip
- **THEN** each build succeeds, with the device's own blocks kept and the probe's entities those
  the component's README lists

### Requirement: Settings through substitutions

The package SHALL take its settings as substitutions that the importing configuration sets, the
probe's address among them, and SHALL look up no secret itself, so that a configuration can set
the address from its own `secrets.yaml`. Without an address, the probe SHALL monitor the device
its driver claims.

#### Scenario: Address from the local secrets

- **GIVEN** a configuration that imports the package and sets the address from its own
  `secrets.yaml`, which holds a synthetic address
- **WHEN** the configuration is validated
- **THEN** the package's probe is configured with that synthetic address

#### Scenario: No address set

- **GIVEN** a configuration that imports the package without setting the address
- **WHEN** the configuration is validated
- **THEN** it is accepted, and the package's probe has no configured address

### Requirement: One release for package, component and core

At a release tag, the package SHALL bring the component from that same tag, so that the package,
the component and the core builds a device uses always come from one release.

#### Scenario: Release tree

- **WHEN** the tree of a release tag is prepared
- **THEN** its package names the component's source at that tag, and its other files are those of
  the merge it was made from, with the core builds added

### Requirement: Core prebuilt per chip

Each release tag SHALL carry the core built for every supported chip, with the checksum of each
build published in the release, so that a device builds its firmware with ESPHome alone, without
a Rust toolchain.

#### Scenario: Build for the device's chip

- **GIVEN** the tree of a release tag
- **WHEN** a configuration importing the package is compiled for a supported chip
- **THEN** the component links the build for that chip, and nothing builds the core

#### Scenario: Checksums

- **WHEN** each build of a release is checked against the checksums the release publishes
- **THEN** each matches, and each equals the build at the release tag

### Requirement: Builds expose only the core's interface

Each core build SHALL export only the functions of the core's C interface, and SHALL define none
of the helpers the chip's framework provides, so that it cannot shadow the framework's own.

#### Scenario: Symbol audit

- **WHEN** the symbols of each core build are listed
- **THEN** every global symbol it defines belongs to the core's C interface, and it defines no
  memory or arithmetic helper

### Requirement: Missing build named

When the component's tree has no core build for the device's chip, as on a branch rather than a
release tag, the configuration SHALL be refused with an error that names the missing build and
the ways to get one: a release tag, or building the core locally.

#### Scenario: Branch without builds

- **GIVEN** a component tree without core builds
- **WHEN** a configuration using it is validated for a supported chip
- **THEN** it is refused with an error that names the missing build, a release tag and the local
  build

### Requirement: Licence texts with the builds

Each release SHALL carry, next to the core builds, the licence text of every crate the core links
into the firmware, as the crates' licences ask, at its tag and among its attachments.

#### Scenario: Licence audit

- **WHEN** the licence file of a release is checked against the crates the core's C interface
  links, as the dependency tree lists them for each supported chip
- **THEN** each crate appears, under its version, before a licence text that covers it
