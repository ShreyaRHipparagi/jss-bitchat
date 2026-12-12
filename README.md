# JSS BitChat — Offline Campus BLE Mesh App

A decentralized, offline **Bluetooth Low Energy (BLE) multi-hop mesh communication application** for **JSSATE Bengaluru**, built in Kotlin with **Jetpack Compose (Material 3)**, **Hilt**, **Room SQLite**, and a clean **12-module Android architecture**.

- **Architecture & Diagrams:** [ARCHITECTURE.md](ARCHITECTURE.md)
- **Detailed implementation walkthrough (screens → ViewModels → repository → Room/BLE):** [docs/IMPLEMENTATION_DESIGN.md](docs/IMPLEMENTATION_DESIGN.md)
- **HLD, LLD, Mermaid flows, module dependencies & ER diagram:** [ARCHITECTURE.md](ARCHITECTURE.md)
- **Phone Demo & User Guide:** [USER_GUIDE.md](USER_GUIDE.md)
- **Feature Guide with Screenshots (PDF):** [docs/JSS_BitChat_Feature_Guide.pdf](docs/JSS_BitChat_Feature_Guide.pdf)
- **Team Workflow & Contributing:** [CONTRIBUTING.md](CONTRIBUTING.md)
- **Networking Engine Specs:** [docs/networking/engine-guide/README.md](docs/networking/engine-guide/README.md)
- **Download APK:** [GitHub Releases](https://github.com/ShreyaRHipparagi/jss-bitchat/releases)

GitHub renders the Mermaid diagrams directly in the Markdown files. Start with `ARCHITECTURE.md` for the system and database diagrams, then read `docs/IMPLEMENTATION_DESIGN.md` for the detailed per-feature function paths, state changes, data persistence, transport steps, and failure cases. The in-app **Hub → Design** tab links to both documents; opening them from the phone requires Internet access.

<details>
<summary>View Android feature screenshots</summary>

| Chats | Broadcasts |
|---|---|
| ![Chats screen](docs/assets/feature-guide/01-chats.png) | ![Broadcasts screen](docs/assets/feature-guide/02-broadcasts.png) |

| Study notes | File sharing |
|---|---|
| ![Study notes screen](docs/assets/feature-guide/03-notes.png) | ![Files screen](docs/assets/feature-guide/04-files.png) |

| Bluetooth mesh | Call range handling |
|---|---|
| ![Mesh screen](docs/assets/feature-guide/05-mesh.png) | ![Call unavailable screen](docs/assets/feature-guide/06-call-unavailable.png) |

The [PDF feature guide](docs/JSS_BitChat_Feature_Guide.pdf) explains the screens and user flows in more detail.

</details>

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
./gradlew :app:assembleDebug -x :app:stripDebugDebugSymbols

# Install & launch on a connected Android phone
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.jss.bitchat.debug/com.jss.bitchat.MainActivity
```

Run `./gradlew test` to execute the current JVM and Android module unit-test tasks. See the latest GitHub commit/release notes for the verified result associated with a particular APK; test counts can change as the implementation changes.

The strip-task exclusion is needed on the current build host because its installed NDK package is incomplete; install the complete Android NDK configured by the project to use the normal `assembleDebug` task. See [PRODUCTION_PLAN.md](./PRODUCTION_PLAN.md) for the readiness audit and two-phone demo guide.
