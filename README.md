<div align="center">

# 🟢 JSS BitChat

### Offline campus communication over Bluetooth LE mesh

**A native Android app for nearby campus chat, broadcasts, study notes, file sharing, and voice calls — built by the JSSATE Bengaluru ISE team.**

[![Kotlin](https://img.shields.io/badge/Kotlin-2.0-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Android](https://img.shields.io/badge/Android-API%2026%2B-3DDC84?logo=android&logoColor=white)](https://developer.android.com/)
[![Jetpack Compose](https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4?logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![Transport](https://img.shields.io/badge/Transport-Bluetooth%20LE-0082FC?logo=bluetooth&logoColor=white)](docs/ble-protocol.md)
[![Storage](https://img.shields.io/badge/Storage-Room%20%2B%20DataStore-6C5CE7)](docs/IMPLEMENTATION_DESIGN.md#database-design)
[![Demo APK](https://img.shields.io/github/v/release/ShreyaRHipparagi/jss-bitchat?include_prereleases&label=Demo%20APK)](https://github.com/ShreyaRHipparagi/jss-bitchat/releases/tag/v1.0.0-demo)

[📱 Screenshots](#-screenshots) · [🧭 Features](#-features) · [🏗️ Architecture](#-architecture-at-a-glance) · [📚 Code walkthrough](docs/IMPLEMENTATION_DESIGN.md) · [⬇️ APK releases](https://github.com/ShreyaRHipparagi/jss-bitchat/releases)

</div>

> **Demo scope:** BitChat uses local Bluetooth links; it has no cloud relay or Internet fallback. Live peer features require both phones to run Mesh and discover one another. Application payloads are not end-to-end encrypted.

- **Architecture & Diagrams:** [ARCHITECTURE.md](ARCHITECTURE.md)
- **Detailed implementation walkthrough (screens → ViewModels → repository → Room/BLE):** [docs/IMPLEMENTATION_DESIGN.md](docs/IMPLEMENTATION_DESIGN.md)
- **HLD, LLD, Mermaid flows, module dependencies & ER diagram:** [ARCHITECTURE.md](ARCHITECTURE.md)
- **Phone Demo & User Guide:** [USER_GUIDE.md](USER_GUIDE.md)
- **Simple Feature Code Flow & Team PPT Guide:** [TEAM_PPT_GUIDE.md](TEAM_PPT_GUIDE.md)
- **Architecture & Feature Comparison Report:** [COMPARISON_REPORT.md](COMPARISON_REPORT.md)
- **Feature Guide with Screenshots (PDF):** [docs/JSS_BitChat_Feature_Guide.pdf](docs/JSS_BitChat_Feature_Guide.pdf)
- **Team Workflow & Contributing:** [CONTRIBUTING.md](CONTRIBUTING.md)
- **Networking Engine Specs:** [docs/networking/engine-guide/README.md](docs/networking/engine-guide/README.md)
- **Download APK:** [GitHub Releases](https://github.com/ShreyaRHipparagi/jss-bitchat/releases)

GitHub renders the Mermaid diagrams directly in the Markdown files. Start with `ARCHITECTURE.md` for module, packet, lifecycle, and database diagrams. Then open [`docs/IMPLEMENTATION_DESIGN.md`](docs/IMPLEMENTATION_DESIGN.md) for **feature-by-feature function paths**: user tap → Compose screen → ViewModel method → repository/use-case → Room and protocol payload → BLE transport → receiving phone → resulting UI state. The guide includes the complete call invite, ringing, answer, audio, and hang-up path, plus file consent, persistence, permissions, and failure states. The in-app **Hub → Design** tab links to the detailed guides; opening them from the phone requires Internet access.

## 📱 Screenshots

| Chats | Broadcasts |
|---|---|
| ![Chats screen](docs/assets/feature-guide/01-chats.png) | ![Broadcasts screen](docs/assets/feature-guide/02-broadcasts.png) |

| Study notes | File sharing |
|---|---|
| ![Study notes screen](docs/assets/feature-guide/03-notes.png) | ![Files screen](docs/assets/feature-guide/04-files.png) |

| Bluetooth mesh | Call range handling |
|---|---|
| ![Mesh screen](docs/assets/feature-guide/05-mesh.png) | ![Call unavailable screen](docs/assets/feature-guide/06-call-unavailable.png) |

The [illustrated PDF guide](docs/JSS_BitChat_Feature_Guide.pdf) explains the screens and demo steps.

---

## 🏗️ Architecture at a glance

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

    classDef ui fill:#E8F1FF,stroke:#3973C6,color:#142D4E,stroke-width:2px
    classDef domain fill:#E8F8F0,stroke:#24865A,color:#123B29,stroke-width:2px
    classDef radio fill:#EEE9FF,stroke:#7650C8,color:#2B1E4C,stroke-width:2px
    class UIA,UIC ui
    class REPOA,REPOC domain
    class BLEA,BLEB,BLEC radio
```

## 🧭 Features

| Experience | What it does |
|---|---|
| 💬 **Chats** · `:feature:chat` | Direct messages and group channels, search, filters, and delivery state (`Queued` → `Relayed` → `Delivered` / `Failed`). A network ACK indicates destination delivery; local persistence alone does not. |
| 📣 **Broadcasts** · `:feature:announcements` | Role-tagged campus notices over mesh. Open the same composer from the top campaign icon or bottom-right floating button. |
| 📝 **Study notes** · `:feature:notes` | Category-filtered notes saved locally for offline reading and shared as mesh broadcasts when Mesh is running. |
| 📁 **Files** · `:feature:files` | Live-peer-only transfers up to 64 KiB with receiver Accept/Decline, chunk progress, preview/open, and app-private received-file storage. |
| 📡 **Mesh** · `:feature:mesh` | Bluetooth permissions and state, foreground service, peer discovery/connection status, local profile, and diagnostics. A cached peer is not necessarily reachable. |
| 📞 **Voice calls** · `:core:domain` + `:app` | Invite/accept/decline/hang-up signaling, ringtone and call notifications, direct BLE L2CAP audio with GATT mesh audio fallback. L2CAP itself cannot multi-hop. |

### 🔎 Follow a feature through the source

| Feature | Screen → ViewModel → implementation |
|---|---|
| Chat | [`ChatScreen`](feature/chat/src/main/java/com/jss/bitchat/feature/chat/ChatScreen.kt) → [`ChatViewModel`](feature/chat/src/main/java/com/jss/bitchat/feature/chat/ChatViewModel.kt) → [`CampusMeshRepository.sendMessage()`](core/domain/src/main/java/com/jss/bitchat/core/domain/repository/CampusMeshRepository.kt) → [`AppPayload`](core/protocol/src/main/java/com/jss/bitchat/core/protocol/AppPayload.kt) → `MeshSessionController` / mesh router → destination event handler + Room → ACK updates sender row. |
| Broadcast | [`AnnouncementsScreen`](feature/announcements/src/main/java/com/jss/bitchat/feature/announcements/AnnouncementsScreen.kt) → [`AnnouncementsViewModel.publish()`](feature/announcements/src/main/java/com/jss/bitchat/feature/announcements/AnnouncementsViewModel.kt) → `CampusMeshRepository.publishAnnouncement()` → Room `AnnouncementDao` + `AnnouncementBroadcast` → mesh broadcast → receiving repository and feed. |
| Notes | [`NotesScreen`](feature/notes/src/main/java/com/jss/bitchat/feature/notes/NotesScreen.kt) → [`NotesViewModel.publishNote()`](feature/notes/src/main/java/com/jss/bitchat/feature/notes/NotesViewModel.kt) → `CampusMeshRepository.publishSharedNote()` → Room `SharedNoteDao` + `SharedNoteBroadcast` → mesh broadcast → receiver's offline note list. |
| Files | [`FilesScreen`](feature/files/src/main/java/com/jss/bitchat/feature/files/FilesScreen.kt) → [`FilesViewModel.sendPickedFile()`](feature/files/src/main/java/com/jss/bitchat/feature/files/FilesViewModel.kt) → `CampusMeshRepository.sendFileToPeer()` → `FileOffer` → user consent → sequential `FileChunk`/ACKs → private received file. |
| Mesh | [`MeshScreen`](feature/mesh/src/main/java/com/jss/bitchat/feature/mesh/MeshScreen.kt) → [`MeshViewModel.startMesh()`](feature/mesh/src/main/java/com/jss/bitchat/feature/mesh/MeshViewModel.kt) → [`MeshSessionController`](core/domain/src/main/java/com/jss/bitchat/core/domain/service/MeshSessionController.kt) → [`MeshForegroundService`](app/src/main/java/com/jss/bitchat/service/MeshForegroundService.kt) → [`BleMeshEngine`](core/bluetooth/src/main/java/com/jss/bitchat/core/bluetooth/BleMeshEngine.kt) → handshake-ready peer state. |
| Calls | Mesh/Chat call button → feature `startCall(peer)` → [`VoiceCallManager`](core/domain/src/main/java/com/jss/bitchat/core/domain/voice/VoiceCallManager.kt) → INVITE/ACCEPT via BLE mesh → [`MainActivity` call UI](app/src/main/java/com/jss/bitchat/MainActivity.kt) + ringtone notification → [`BluetoothVoiceSession`](core/domain/src/main/java/com/jss/bitchat/core/domain/voice/BluetoothVoiceSession.kt) → L2CAP or GATT audio. |

The detailed walkthrough expands each arrow into function responsibilities, data/state transitions, permissions, ACK semantics, receiver behavior, and failure cases. Begin at [Chat and messages](docs/IMPLEMENTATION_DESIGN.md#feature-2-chats-groups-local-persistence-and-delivery-states), [files](docs/IMPLEMENTATION_DESIGN.md#feature-5-files-and-consent-handshake), or [voice calls end to end](docs/IMPLEMENTATION_DESIGN.md#feature-6-voice-calls).

---

## 🧩 Module structure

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

## 🛠️ Build, test & install

### Prerequisites
- JDK 17+
- Android SDK (`compileSdk = 34`, `minSdk = 26`)

### macOS / Linux
```bash
# Run all unit tests across all JVM and Android modules
./gradlew test

# Build debug APK (app/build/outputs/apk/debug/app-debug.apk)
./gradlew assembleDebug

# Install & launch on a connected Android phone
adb devices
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.jss.bitchat.debug/com.jss.bitchat.MainActivity
```

### Windows (PowerShell / Command Prompt)
```powershell
# Run all unit tests across all JVM and Android modules
.\gradlew.bat test

# Build debug APK (app\build\outputs\apk\debug\app-debug.apk)
.\gradlew.bat assembleDebug

# Install & launch on a connected Android phone
adb devices
adb install -r app\build\outputs\apk\debug\app-debug.apk
adb shell am start -n com.jss.bitchat.debug/com.jss.bitchat.MainActivity
```

Run `./gradlew test` (macOS/Linux) or `.\gradlew.bat test` (Windows) to execute the current JVM and Android module unit-test tasks (currently **28 suites, 143 unit tests** passing). See [PRODUCTION_PLAN.md](./PRODUCTION_PLAN.md) for the readiness audit and two-phone demo guide.
