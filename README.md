# JSS BitChat — Offline Campus BLE Mesh App

A decentralized, offline **Bluetooth Low Energy (BLE) multi-hop mesh communication application** for **JSSATE Bengaluru**, built in Kotlin with **Jetpack Compose (Material 3)**, **Hilt**, **Room SQLite**, and a clean **12-module Android architecture**.

- **Architecture & Diagrams:** [ARCHITECTURE.md](ARCHITECTURE.md)
- **Implementation Design (HLD, LLD, flows & database):** [docs/IMPLEMENTATION_DESIGN.md](docs/IMPLEMENTATION_DESIGN.md)
- **Phone Demo & User Guide:** [USER_GUIDE.md](USER_GUIDE.md)
- **Feature Guide with Screenshots (PDF):** [docs/JSS_BitChat_Feature_Guide.pdf](docs/JSS_BitChat_Feature_Guide.pdf)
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
| **Broadcasts** (`:feature:announcements`) | Role-tagged campus & departmental announcements (`Department`, `Academic`, `Campus Update`, `Emergency`, `Community`) flooded across nearby BLE devices (initial `TTL = 5`). The composer opens from either the top hero-banner campaign icon or the bottom-right floating button. |
| **Notes** (`:feature:notes`) | Subject-categorized study cheat sheets (`ISE / CS`, `AI & ML`, `Mathematics`, `Electronics`, `General`) persisted offline in Room and shared over BLE mesh. |
| **Files** (`:feature:files`) | Document picker (`OpenDocument`), chunked 1.5 KiB Base64 transfer over BLE GATT (up to 64 KiB inline), live chunk progress bars, accept/decline controls, and local storage in `filesDir/received/`. |
| **Mesh** (`:feature:mesh`) | Foreground BLE service control, one-tap **Turn On Bluetooth** launcher (`ACTION_REQUEST_ENABLE`), Android 8–11 Location Services check, profile editor (`Student / CR / Faculty / Admin`), nearby peer list with signal bars, and privacy-safe telemetry. |
| **Voice Calls** (`:core:domain` + `:app`) | Full-screen incoming/outgoing call interface, Answer/Decline/End controls, system ringtone, lock-screen call notification, BLE L2CAP voice streaming with GATT mesh fallback. |

> **Security note:** Peer IDs and the BLE handshake provide addressing and compatibility, not user authentication. Application payloads are not end-to-end encrypted in the current implementation. Do not treat BitChat as a secure messenger for sensitive content.

---

## Module Structure

```text
jss-bitchat/
├── app/                     # MainActivity, call/lock-screen UI, adaptive icon, NavigationBar, MeshForegroundService
├── core/
│   ├── protocol/            # Pure JVM 76B binary header + typed JSON AppPayloadCodec
│   ├── mesh/                # Pure JVM MeshRouter, AckManager, DuplicateCache, simulation tests
│   ├── bluetooth/           # BLE GATT client/server, scanner/advertiser, BleAdapterMonitor
│   ├── database/            # Room 2.6.1 BitChatDatabase (6 entities/DAOs) + DataStore stores
│   ├── domain/              # MeshSessionController, CampusMeshRepository, VoiceCallManager & audio session
│   └── ui/                  # Material 3 theme, vibrant gradients, avatar palettes, components
├── feature/
│   ├── mesh/                # Mesh control, BT-off recovery, peers, profile, telemetry UI
│   ├── chat/                # Direct & group chats UI
│   ├── announcements/       # Departmental broadcasts UI
│   ├── notes/               # Shared study notes UI
│   └── files/               # P2P chunked file transfer UI
├── docs/                    # Implementation design, screenshot guide, BLE protocol & network specs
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
- `:core:protocol`: 4 suites, 33 tests, 0 failures
- `:core:mesh`: 9 suites, 40 tests, 0 failures
- `:core:bluetooth`: 9 suites, 46 tests, 0 failures
- `:core:database`: 2 suites, 6 tests, 0 failures
- `:core:domain`: 3 suites, 12 tests, 0 failures
- `:app`: 1 suite, 3 tests, 0 failures
- **Total:** **28 unique suites, 140 unit tests passing (0 failures, 0 errors)**

Android runs the Android-library and app unit tests in both debug and release variants; the total above counts each suite once.

See [PRODUCTION_PLAN.md](./PRODUCTION_PLAN.md) for the complete production readiness audit, architecture diagrams, team contribution matrix, and two-phone demo guide.
