# Spec Delta

## Purpose

Lets a person follow a probe through a gateway on the local network: finding the gateway, reaching
its web server, keeping its password, and choosing which of its probes the app follows.

## ADDED Requirements

### Requirement: Gateway reached from the app

The list of probes SHALL offer, next to pairing a probe, to follow a probe through a gateway, and
the first-run wizard's welcome SHALL offer it too, so that a person with only a gateway never has
to pair a probe over Bluetooth first.

#### Scenario: From the list

- **GIVEN** the list of probes
- **WHEN** the person taps "Follow through a gateway"
- **THEN** the gateway screen shows

#### Scenario: From the first-run wizard

- **GIVEN** the first-run wizard's welcome, with no probe saved
- **WHEN** the person taps "Follow through a gateway"
- **THEN** the gateway screen shows, without the Bluetooth steps of the wizard

### Requirement: Local network permission

The app SHALL ask for the local network permission with the Nearby devices permissions, and SHALL
neither browse the local network nor connect to a gateway without it. Refused, the gateway screen
SHALL say why the app needs it and lead to the app's settings.

#### Scenario: Permission refused

- **GIVEN** the local network permission refused
- **WHEN** the gateway screen shows
- **THEN** it explains that Rotisseur needs it to reach a gateway and offers to open the app's
  settings, and the app neither browses nor connects

### Requirement: Gateways found on the local network

While the gateway screen shows, the app SHALL browse the local network for ESPHome devices and list
each under the name it gives, once its web server has answered. A device that did not answer SHALL
be asked again while it is announced. A device found without a web server SHALL be listed apart,
saying that its web server is off.

#### Scenario: Gateway and device without a web server

- **GIVEN** two ESPHome devices announced on the local network, one whose web server answers with
  an event stream, and one without a web server, on a deterministic clock
- **WHEN** the gateway screen shows
- **THEN** the first is listed under the name its stream gives, and the second under its name with
  "Web server off"

#### Scenario: Gateway that did not answer at first

- **GIVEN** a gateway announced on the local network, whose web server did not answer the first
  time, on a deterministic clock
- **WHEN** 5 seconds pass and its web server answers
- **THEN** it is listed, without leaving the screen

#### Scenario: Nothing found

- **GIVEN** no ESPHome device on the local network, on a deterministic clock
- **WHEN** the gateway screen has shown for 15 seconds
- **THEN** it says that no gateway was found, and offers to type an address

### Requirement: Gateway by its address

The person SHALL be able to type a gateway's address, a host name or an IP address, with a port
when it is not 80. The app SHALL accept only an address on the local network.

#### Scenario: Local address typed

- **GIVEN** a gateway answering on a private IPv4 address
- **WHEN** the person types that address
- **THEN** the app connects to it, as to a gateway found on the local network

#### Scenario: Address outside the local network

- **WHEN** the person types a public IP address, or a name that resolves only to one
- **THEN** the app does not connect, and says that a gateway must be on the local network

### Requirement: Local network only

The app SHALL connect only to addresses on the local network: private and shared IPv4 ranges,
link-local addresses, and IPv6 unique-local addresses, whatever address it was given or a name
resolves to. Plain HTTP SHALL reach those addresses only.

#### Scenario: Saved gateway whose name now resolves outside

- **GIVEN** a probe saved through a gateway named by a host name
- **WHEN** that name resolves only to a public address
- **THEN** the app does not connect, and the link reads the gateway unreachable

### Requirement: Password of a gateway

When a gateway's web server asks for a password with digest authentication, the app SHALL ask for
its user name and password, the user name prefilled with `rotisseur`, as the gateway's README sets
it, and connect with them. A password the web server refuses SHALL be asked again, saying so.

#### Scenario: Password accepted

- **GIVEN** a web server that asks for digest authentication with user `rotisseur` and a test
  password
- **WHEN** the person enters that password
- **THEN** the app opens the gateway's event stream

#### Scenario: Password refused

- **GIVEN** a web server that asks for digest authentication
- **WHEN** the person enters another password
- **THEN** the app asks again, saying that the gateway refused the password, and keeps nothing

### Requirement: Basic authentication refused

The app SHALL NOT send a password to a web server that asks for basic authentication, which would
carry it in clear on the local network. It SHALL say that the gateway must ask for digest
authentication, with the line its configuration needs.

#### Scenario: Web server set to basic authentication

- **GIVEN** a web server that asks for basic authentication
- **WHEN** the app connects to it
- **THEN** it asks for no password, sends none, and says to add `type: digest` to the web server's
  `auth` block

### Requirement: Gateway without a password

The app SHALL follow a gateway whose web server asks for no password, and SHALL say, when the
person chooses one of its probes, that anyone on the local network can read its values.

#### Scenario: Open web server

- **GIVEN** a web server that asks for no password
- **WHEN** its probes are listed
- **THEN** the screen says that anyone on the local network can read this gateway, and the person
  can choose a probe all the same

### Requirement: Password kept encrypted

The app SHALL keep a gateway's password only encrypted, with a key that the phone's keystore holds
and never gives out, and SHALL leave it out of the app's backups. A password it can no longer read
SHALL be asked again before connecting. Forgetting the last probe of a gateway SHALL erase it.

#### Scenario: Stored password

- **GIVEN** a probe saved through a gateway with a test password
- **WHEN** the app's stored files are read
- **THEN** the password appears in none of them in clear

#### Scenario: Password the app can no longer read

- **GIVEN** a probe saved through a gateway whose stored password cannot be decrypted
- **WHEN** the person opens the probe
- **THEN** the app asks for the password again before connecting

#### Scenario: Last probe of a gateway forgotten

- **GIVEN** a single probe saved through a gateway with a password
- **WHEN** the person forgets it
- **THEN** the gateway's password is erased

### Requirement: Probes of a gateway chosen

Once a gateway's stream is open, the app SHALL list the probes that the core finds on it as they
come, each under its device's name, or the gateway's name for the probe on the gateway's own
device, with its probe type as its driver names it, and SHALL let the person choose one.

#### Scenario: Two probes on one gateway

- **GIVEN** the states that a gateway named "Rotisseur gateway" sends when a client connects, one
  probe on its own device and one on a device named "Second probe"
- **WHEN** the gateway's probes are listed
- **THEN** two probes are listed, "Rotisseur gateway" and "Second probe", each with its driver's
  probe type, and either can be chosen

#### Scenario: Probe already saved

- **GIVEN** the probe on a device named "Second probe" already saved through this gateway
- **WHEN** the gateway's probes are listed
- **THEN** it is shown as already in the list of probes, and choosing it saves nothing twice

### Requirement: Probes the app cannot follow

When the core's listing names a probe that the app cannot follow, the app SHALL say why and how to
fix it: the gateway must be updated when it publishes no driver, the app must be updated when it
lacks the probe's driver. When the listing completes with no probe at all, the app SHALL say so.

#### Scenario: Gateway too old

- **GIVEN** a gateway that publishes a probe's states with no driver entity
- **WHEN** the core's listing completes
- **THEN** the app says to update the gateway to the latest Rotisseur release, and lists no
  probe to choose

#### Scenario: Driver the app does not have

- **GIVEN** a gateway whose driver entity carries the key `unknown-probe`
- **WHEN** the gateway's probes are listed
- **THEN** that probe is shown as one this version of Rotisseur cannot follow, with the advice to
  update the app, and cannot be chosen

#### Scenario: Device with no probe

- **GIVEN** an ESPHome device whose stream carries no entity of a probe
- **WHEN** the core's listing completes
- **THEN** the app says that this device follows no probe

### Requirement: Gateway probe saved

A probe chosen on a gateway SHALL join the list of probes as an entry of its own, apart from any
Bluetooth entry of the same probe, keeping its driver key, its device, the gateway's address and,
for a gateway found on the local network, the name it is announced under, so that a new address
does not lose it.

#### Scenario: Gateway back at another address

- **GIVEN** a probe saved through a gateway found on the local network
- **WHEN** the gateway is announced again under the same name at another address, and the person
  opens the probe
- **THEN** the app follows it at the new address

#### Scenario: Same probe over Bluetooth and through a gateway

- **GIVEN** a probe saved over Bluetooth
- **WHEN** the person chooses the same type of probe on a gateway
- **THEN** both entries are in the list, and each is followed only from its own source

### Requirement: Notifications asked for with a gateway probe

Once a probe chosen on a gateway is saved, the app SHALL ask for the notification permission when
the phone asks for one and the person has neither granted nor refused it before, so that the alerts
of a cook can show. The answer SHALL NOT hold the person back: granted or refused, the list of
probes follows.

#### Scenario: First probe followed through a gateway

- **GIVEN** a phone on which the app has never asked for notifications
- **WHEN** the person chooses a probe on a gateway
- **THEN** the probe is saved, Android asks for notifications, and the list of probes follows
  whatever the answer

#### Scenario: Notifications refused before

- **GIVEN** a person who refused notifications while pairing a probe over Bluetooth
- **WHEN** they choose a probe on a gateway
- **THEN** the app does not ask again, and the cook screen says that notifications are off

### Requirement: Gateway probes in the list

The list of probes SHALL show each probe saved through a gateway under its name, with "Through"
and the gateway's name in place of its presence, and the time it was last followed. The person
SHALL be able to forget it after confirming, as any saved probe.

#### Scenario: Gateway probe row

- **GIVEN** a probe on a device named "Second probe", saved through a gateway named "Rotisseur
  gateway", last followed at time T, on a deterministic clock
- **WHEN** the list shows at T + 2 h
- **THEN** its row reads "Second probe", "Through Rotisseur gateway", and its last-followed time,
  with no nearby state

#### Scenario: List with only gateway probes

- **GIVEN** one probe saved through a gateway, and none over Bluetooth
- **WHEN** the app starts
- **THEN** the list shows that probe, not the first-run wizard
