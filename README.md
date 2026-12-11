# JSS BitChat — Offline Campus BLE Mesh App

A decentralized, offline **Bluetooth Low Energy (BLE) multi-hop mesh communication application** for **JSSATE Bengaluru**, built in Kotlin with **Jetpack Compose (Material 3)**, **Hilt**, **Room SQLite**, and a clean **12-module Android architecture**.

See [ARCHITECTURE.md](ARCHITECTURE.md) for the full modular dependency graph, packet lifecycle, Room schema, and BLE fault-handling design.

---

## Features & Use Cases

- **Offline BLE Mesh Engine (`:core:protocol`, `:core:mesh`, `:core:bluetooth`):**
  - 76-byte binary framing, MTU fragmentation & reassembly, controlled flooding (`TTL = 5`), duplicate suppression (`DuplicateCache`), bounded queues, and end-to-end ACK retries.
  - Explicit hardware precondition checks (`BleStartResult`): detects Bluetooth OFF, missing runtime permissions, or Android 8–11 Location Services OFF, and monitors `BluetoothAdapter.ACTION_STATE_CHANGED` live.
- **1-on-1 Direct & Group Chats (`:feature:chat`):**
  - Searchable conversations with `All / Unread / Groups / Direct` filters, channel creation, relay path indicators, and delivery ACK badges (`Queued` → `Relayed` → `Delivered ✓✓` / `Failed`).
- **Role-Based Departmental Broadcasts (`:feature:announcements`):**
  - Campus-wide & departmental announcements (`Department`, `Academic`, `Campus Update`, `Emergency`, `Community`) propagated over multi-hop BLE broadcast (`sendBroadcast`).
- **Shared Offline Study Notes (`:feature:notes`):**
  - Subject-categorized notes (`ISE / CS`, `AI & ML`, `Mathematics`, `Electronics`, `General`) cached offline in Room and shareable over BLE mesh.
- **Peer-to-Peer File Sharing (`:feature:files`):**
  - Document picker (`OpenDocument`), chunked 1.5 KiB Base64 transfer over BLE mesh (up to 64 KiB inline), live progress bars, accept/decline controls, and local storage in `filesDir/received/`.
- **Mesh Dashboard & Profile (`:feature:mesh`):**
  - One-tap foreground service control, **"Turn On Bluetooth"** launcher when BT is off, profile editor (`Student` / `CR` / `Faculty` / `Admin`), nearby peer list with signal bars, and privacy-safe engine telemetry.

---

## Module Structure

```text
jss-bitchat/
├── app/                     # MainActivity, NavigationBar, BitChatApplication, MeshForegroundService
├── core/
│   ├── protocol/            # Pure JVM wire codec + typed JSON AppPayloadCodec
│   ├── mesh/                # Pure JVM MeshRouter, AckManager, DuplicateCache, simulation tests
│   ├── bluetooth/           # Android BLE GATT client/server, scanner/advertiser, BleAdapterMonitor
│   ├── database/            # Room 2.6.1 BitChatDatabase (6 entities/DAOs) + DataStore stores
│   ├── domain/              # MeshSessionController + CampusMeshRepository
│   └── ui/                  # Material 3 theme & reusable campus Compose components
├── feature/
│   ├── mesh/                # Mesh control, BT-off recovery, peers, profile, telemetry UI
│   ├── chat/                # Direct & group chats UI
│   ├── announcements/       # Departmental broadcasts UI
│   ├── notes/               # Shared study notes UI
│   └── files/               # P2P chunked file transfer UI
├── docs/                    # BLE protocol & networking engine guides
├── ARCHITECTURE.md          # Detailed system design & layer contracts
└── README.md
```

---

## Build & Test

### Prerequisites
- JDK 17+
- Android SDK (`compileSdk = 34`, `minSdk = 26`)

### Commands
```bash
# Run all 115 unit tests across 22 suites
./gradlew test

# Build debug APK (app/build/outputs/apk/debug/app-debug.apk)
./gradlew assembleDebug

# Install and launch on a connected Android phone
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.jss.bitchat.debug/com.jss.bitchat.MainActivity
```

### Verified Test Coverage (Latest Run)
- `:core:protocol`: 2 suites, 25 tests, 0 failures
- `:core:mesh`: 8 suites, 39 tests, 0 failures
- `:core:bluetooth`: 8 suites, 41 tests, 0 failures
- `:core:database`: 2 suites, 6 tests, 0 failures
- `:core:domain`: 1 suite, 2 tests, 0 failures
- `:app`: 1 suite, 2 tests, 0 failures
- **Total:** **22 suites, 115 unit tests passing (0 failures, 0 errors)**

---

## Pushing to a New GitHub Repository (`ShreyaRHipparagi/jss-bitchat`)

1. Create an empty repository named **`jss-bitchat`** on GitHub under `ShreyaRHipparagi` (without README/gitignore/license):  
   https://github.com/new
2. Push from this directory:
   ```bash
   git push -u origin main
   ```
