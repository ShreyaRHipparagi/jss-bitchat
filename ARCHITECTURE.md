# JSS BitChat — Modular Production Architecture

**JSS BitChat** is an offline, decentralized Bluetooth Low Energy (BLE) multi-hop mesh communication application built for **JSSATE Bengaluru**. It enables 1-on-1 direct messaging, group mesh channels, role-based departmental broadcasts, offline shared study notes, and chunked peer-to-peer file sharing with **zero internet, Wi-Fi, or central server dependencies**.

---

## 1. Multi-Module Gradle Dependency Graph

Each layer enforces strict dependency boundaries so pure protocol and routing logic can be tested on the JVM without Android dependencies, while UI screens remain completely decoupled from Android Bluetooth APIs and Room DAOs.

```text
                         :app
         (BitChatApplication, MainActivity,
        AppShellViewModel, MeshForegroundService)
          /      |          |         |       \
         v       v          v         v        v
  :feature:chat  :feature:announcements  :feature:notes  :feature:files  :feature:mesh
         \        |          |         |        /
          +-------+----------+---------+-------+
                  |                    |
                  v                    v
            :core:domain            :core:ui
        (MeshSessionController,   (Material 3 Theme,
         CampusMeshRepository)     CampusComponents)
         /     |       |     \
        v      v       v      v
 :core:bluetooth  :core:database  :core:mesh  :core:protocol
        \               |            /             ^
         +--------------+-----------+              |
                        |                          |
                        +--------------------------+
```

### Module Responsibilities

| Module | Type | Responsibility | Key Files |
|---|---|---|---|
| **`:core:protocol`** | Pure JVM | Wire binary packet framing (76B header, 4096B max packet, 4020B payload), validation, ID generation, and typed JSON `AppPayloadCodec` (`PeerPresence`, `DirectText`, `GroupText`, `AnnouncementBroadcast`, `SharedNoteBroadcast`, `FileOffer`, `FileChunk`, `FileTransferDecision`). | `MeshPacket.kt`, `PacketCodec.kt`, `AppPayload.kt`, `AppPayloadCodec.kt` |
| **`:core:mesh`** | Pure JVM | Controlled-flooding router (`MeshRouter`), `DuplicateCache`, `ForwardingQueue`, `AckManager`, `RetryPolicy`, `PacketTransport`, `LocalPeerIdentity`, and deterministic multi-node simulation harness. | `MeshRouter.kt`, `AckManager.kt`, `LocalPeerIdentity.kt`, `MeshSimulationTest.kt` |
| **`:core:bluetooth`** | Android Library | Android BLE Central + Peripheral GATT transport, scan/advertise lifecycle, MTU negotiation, frame fragmentation/reassembly, `BleCapabilities` (including Location service check on Android 8–11), live `BleAdapterMonitor` (`ACTION_STATE_CHANGED`), and typed `BleStartResult`. | `BleConnectionManager.kt`, `BleMeshEngine.kt`, `BleAdapterMonitor.kt`, `BleStartResult.kt` |
| **`:core:database`** | Android Library | Local persistence via **Room 2.6.1** (`BitChatDatabase`, 6 entities, 6 DAOs) and **DataStore** (`DataStoreLocalIdentityStore` for 128-bit random `PeerId`, `UserProfileStore` for campus name/department/role). | `BitChatDatabase.kt`, `PeerEntity.kt`, `MessageEntity.kt`, `DatabaseModule.kt` |
| **`:core:domain`** | Android Library | Application-scoped `MeshSessionController` (Hilt singleton bridging `BleMeshEngine` + Bluetooth OFF recovery) and `CampusMeshRepository` (single source of truth wiring inbound `MeshEvent`s ↔ Room DAOs + BLE chunked file reassembly). | `MeshSessionController.kt`, `CampusMeshRepository.kt`, `CampusModels.kt` |
| **`:core:ui`** | Android Compose | Material 3 campus theme (organic forest palette + dark mode) and shared UI primitives (`PeerAvatar`, `SignalBars`, `CampusTagChip`, `SectionCard`). | `Theme.kt`, `Color.kt`, `CampusComponents.kt` |
| **`:feature:mesh`** | Feature Compose | Start/stop foreground BLE mesh, **Turn On Bluetooth** (`ACTION_REQUEST_ENABLE`), Location Services prompt, runtime permissions, profile editor, nearby peer list with signal bars, and live telemetry feed. | `MeshScreen.kt`, `MeshViewModel.kt` |
| **`:feature:chat`** | Feature Compose | 1-on-1 direct & group mesh conversations, search, `All / Unread / Groups / Direct` filters, create group channel dialog, message bubbles with `Queued / Relayed / Delivered ✓✓ / Failed` ACK status. | `ChatScreen.kt`, `ChatViewModel.kt` |
| **`:feature:announcements`** | Feature Compose | Role-tagged campus & departmental broadcasts (`Department`, `Academic`, `Campus Update`, `Emergency`, `Community`) propagated via multi-hop `sendBroadcast`. | `AnnouncementsScreen.kt`, `AnnouncementsViewModel.kt` |
| **`:feature:notes`** | Feature Compose | Offline study notes categorized by subject (`ISE / CS`, `AI & ML`, `Mathematics`, `Electronics`, `General`) with full reader modal and BLE broadcast sharing. | `NotesScreen.kt`, `NotesViewModel.kt` |
| **`:feature:files`** | Feature Compose | Android Storage Access Framework document picker (`OpenDocument`), 1.5 KiB Base64 chunking over BLE GATT (up to 64 KiB inline), live progress tracking, and local saving under `filesDir/received/`. | `FilesScreen.kt`, `FilesViewModel.kt` |
| **`:app`** | Android App | `@HiltAndroidApp` entry point, 5-tab Material 3 navigation shell (`Chats`, `Broadcasts`, `Notes`, `Files`, `Mesh`), top live status pill, and `MeshForegroundService`. | `MainActivity.kt`, `BitChatApplication.kt`, `MeshForegroundService.kt` |

---

## 2. End-to-End Data & Packet Flow

### Outbound Message / Broadcast Flow
1. **UI Layer (`:feature:*`)** invokes a ViewModel action (e.g., `ChatViewModel.sendMessage(text)`).
2. **`CampusMeshRepository` (`:core:domain`)** immediately persists the message into **Room (`MessageDao`)** with `DeliveryStatus.QUEUED` so the UI stays responsive even offline.
3. **`AppPayloadCodec` (`:core:protocol`)** serializes the typed `AppPayload` into UTF-8 JSON bytes (`<= 4020 B`).
4. **`MeshSessionController` → `BleMeshEngine` → `MeshRouter` (`:core:mesh`)** wraps it in a `MeshPacket` (`TTL = 5`, unique 16-byte `packetId` + `messageId`), sends via `BlePacketTransport`, and schedules retries/ACK tracking for direct messages.
5. **`BleConnectionManager` (`:core:bluetooth`)** fragments frames to fit GATT MTU (`FrameFragmenter`) and writes to connected peer characteristics (`GattOperationQueue`).

### Inbound Packet & Delivery ACK Flow
1. **`BleGattServer` / `BleGattClient`** receives BLE bytes → `FrameReassembler` reconstructs the logical frame → `PacketCodec` validates the 76-byte binary header.
2. **`MeshRouter`** checks `DuplicateCache` and decrements TTL once if relaying to other peers (never forwarding back to the ingress peer).
3. If addressed to this device or `PeerId.BROADCAST`:
   - `MeshRouter` emits `MeshEvent.MessageDelivered` (and automatically sends an `ACK` packet for direct `DATA` packets).
   - `CampusMeshRepository` decodes `AppPayload` and upserts into Room (`PeerDao`, `MessageDao`, `AnnouncementDao`, `SharedNoteDao`, or `FileTransferDao`), triggering reactive UI updates via Kotlin `Flow`.
4. When the sender receives `MeshEvent.EndToEndAckReceived`, `MessageDao.updateDeliveryStatusByMeshId(...)` updates the message badge from **Queued / Relayed** → **Delivered ✓✓**.

---

## 3. Room Database Schema (`BitChatDatabase`)

| Table | Primary Key | Purpose |
|---|---|---|
| `peers` | `peerId` (32-char hex) | Discovered & cached campus peers (`displayName`, `department`, `role`, `rssi`, `signalBars`, `hopCount`, `isOnline`) |
| `conversations` | `id` (`dm-<peerId>` or `room-<id>`) | Direct & group chat summaries, `unreadCount`, `relaySummary`, `lastActivityEpochMs` |
| `messages` | `id` (indexed `conversationId`, `meshMessageId`) | Chat messages with `deliveryStatus` (`QUEUED`, `RELAYED`, `DELIVERED`, `FAILED`) & attachment metadata |
| `announcements` | `id` | Role-tagged departmental/emergency broadcasts (`featured`, `tag`, `authorRole`) |
| `shared_notes` | `id` | Categorized offline study notes (`category`, `title`, `content`, `sizeBytes`) |
| `file_transfers` | `id` | Incoming/outgoing BLE chunk transfer progress (`totalChunks`, `receivedChunks`, `localPath`, `status`) |

---

## 4. BLE Reliability & Hardware Precondition Fixes

This codebase resolves the runtime issues identified in the earlier prototype:
1. **Bluetooth OFF Detection (`BleCapabilities` + `BleConnectionManager.startWithResult()`):** Checks `BluetoothAdapter.isEnabled` *before* touching GATT/scanner and surfaces `BleStartResult.BluetoothDisabled` instead of a generic error.
2. **One-Tap Bluetooth Recovery (`MeshScreen.kt`):** Displays an actionable **Turn On Bluetooth** button (`BluetoothAdapter.ACTION_REQUEST_ENABLE`) plus **BT Settings** fallback.
3. **Live Adapter Monitoring (`BleAdapterMonitor.kt`):** Listens to `BluetoothAdapter.ACTION_STATE_CHANGED` so turning Bluetooth OFF mid-session cleanly stops the foreground service and updates UI state immediately.
4. **Android 8–11 Location Services Gate:** Explicitly checks `LocationManagerCompat.isLocationEnabled()` on API 26–30 and offers an **Enable Location** action.
5. **Clean Failure Rollback:** If GATT server and scanner both fail, `BleConnectionManager` cancels `scanJob` and resets `started = false` so retries always start cleanly.

---

## 5. Build, Test & Device Deployment

```bash
# Run all JVM & Android unit tests across all modules
./gradlew test

# Build debug APK
./gradlew assembleDebug

# Install & launch on a connected Android phone via ADB
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.jss.bitchat.debug/com.jss.bitchat.MainActivity
```
