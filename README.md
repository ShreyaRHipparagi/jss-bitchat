# JSS BitChat — Offline Campus BLE Mesh App

A decentralized, offline **Bluetooth Low Energy (BLE) multi-hop mesh communication application** for **JSSATE Bengaluru**, built in Kotlin with **Jetpack Compose (Material 3)**, **Hilt**, **Room SQLite**, and a clean **12-module Android architecture**.

- **Architecture & Diagrams:** [ARCHITECTURE.md](ARCHITECTURE.md)
- **Phone Demo & User Guide:** [USER_GUIDE.md](USER_GUIDE.md)
- **Team Workflow & Contributing:** [CONTRIBUTING.md](CONTRIBUTING.md)
- **Networking Engine Specs:** [docs/networking/engine-guide/README.md](docs/networking/engine-guide/README.md)

---

## High-Level System Overview

```mermaid
flowchart LR
    subgraph PhoneA["Phone A (Sender)"]
        UIA["Material 3 Compose UI<br/>(Chats / Broadcasts / Notes / Files)"]
        REPOA["CampusMeshRepository + Room DB"]
        BLEA["BleMeshEngine<br/>(GATT + Controlled Flooding)"]
        UIA --> REPOA --> BLEA
    end

    subgraph PhoneB["Phone B (Relay Node)"]
        BLEB["MeshRouter<br/>(DuplicateCache + TTL - 1)"]
    end

    subgraph PhoneC["Phone C (Receiver)"]
        BLEC["BleMeshEngine"]
        REPOC["CampusMeshRepository + Room DB"]
        UIC["Material 3 Compose UI"]
        BLEC --> REPOC --> UIC
    end

    BLEA <-->|"BLE GATT (No Wi-Fi / Internet)"| BLEB
    BLEB <-->|"Multi-Hop Relay (TTL <= 5)"| BLEC
```

---

## Features & Use Cases

| Tab / Module | Capabilities |
|---|---|
| **Chats** (`:feature:chat`) | 1-on-1 direct messaging & group mesh channels, search, `All / Unread / Groups / Direct` filters, colorful peer avatars, and end-to-end ACK badges (`Queued` → `Relayed` → `Delivered ✓✓` / `Failed`). |
| **Broadcasts** (`:feature:announcements`) | Role-tagged campus & departmental announcements (`Department`, `Academic`, `Campus Update`, `Emergency`, `Community`) flooded across nearby BLE devices (`TTL = 5`). |
| **Notes** (`:feature:notes`) | Subject-categorized study cheat sheets (`ISE / CS`, `AI & ML`, `Mathematics`, `Electronics`, `General`) persisted offline in Room and shared over BLE mesh. |
| **Files** (`:feature:files`) | Document picker (`OpenDocument`), chunked 1.5 KiB Base64 transfer over BLE GATT (up to 64 KiB inline), live chunk progress bars, accept/decline controls, and local storage in `filesDir/received/`. |
| **Mesh** (`:feature:mesh`) | Foreground BLE service control, one-tap **Turn On Bluetooth** launcher (`ACTION_REQUEST_ENABLE`), Android 8–11 Location Services check, profile editor (`Student / CR / Faculty / Admin`), nearby peer list with signal bars, and privacy-safe telemetry. |

---

## Module Structure

```text
jss-bitchat/
├── app/                     # MainActivity, adaptive icon, NavigationBar, MeshForegroundService
├── core/
│   ├── protocol/            # Pure JVM 76B binary header + typed JSON AppPayloadCodec
│   ├── mesh/                # Pure JVM MeshRouter, AckManager, DuplicateCache, simulation tests
│   ├── bluetooth/           # BLE GATT client/server, scanner/advertiser, BleAdapterMonitor
│   ├── database/            # Room 2.6.1 BitChatDatabase (6 entities/DAOs) + DataStore stores
│   ├── domain/              # MeshSessionController + CampusMeshRepository
│   └── ui/                  # Material 3 theme, vibrant gradients, avatar palettes, components
├── feature/
│   ├── mesh/                # Mesh control, BT-off recovery, peers, profile, telemetry UI
│   ├── chat/                # Direct & group chats UI
│   ├── announcements/       # Departmental broadcasts UI
│   ├── notes/               # Shared study notes UI
│   └── files/               # P2P chunked file transfer UI
├── docs/                    # BLE protocol & networking engine guides
├── ARCHITECTURE.md          # Full Mermaid diagrams & system design
├── USER_GUIDE.md            # Multi-phone testing & usage guide
└── CONTRIBUTING.md          # Branching, ownership & PR checklist
```

---

## Build, Test & Flash APK

### Prerequisites
- JDK 17+
- Android SDK (`compileSdk = 34`, `minSdk = 26`)

### Commands
```bash
# Run all unit tests across all JVM and Android modules
./gradlew test

# Build debug APK (app/build/outputs/apk/debug/app-debug.apk)
./gradlew assembleDebug

# Install & launch on a connected Android phone
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.jss.bitchat.debug/com.jss.bitchat.MainActivity
```

### Verified Test Summary
- `:core:protocol`: 3 suites, 30 tests, 0 failures
- `:core:mesh`: 8 suites, 39 tests, 0 failures
- `:core:bluetooth`: 9 suites, 46 tests, 0 failures
- `:core:database`: 2 suites, 6 tests, 0 failures
- `:core:domain`: 2 suites, 11 tests, 0 failures
- `:app`: 1 suite, 3 tests, 0 failures
- **Total:** **25 suites, 135 unit tests passing (0 failures, 0 errors)**

See [PRODUCTION_PLAN.md](./PRODUCTION_PLAN.md) for the complete production readiness audit, architecture diagrams, team contribution matrix, and two-phone demo guide.
