# JSS BitChat — Modular Production Architecture

**JSS BitChat** is an offline, decentralized Bluetooth Low Energy (BLE) multi-hop mesh communication application built for **JSSATE Bengaluru**. It enables 1-on-1 direct messaging, group mesh channels, role-based departmental broadcasts, Bluetooth voice calls, offline shared study notes, and chunked peer-to-peer file sharing with **zero internet, Wi-Fi, or central server dependencies**.

For the implementation HLD, user-flow diagram, feature code paths, database schema, permissions, limitations, and source map, see [docs/IMPLEMENTATION_DESIGN.md](docs/IMPLEMENTATION_DESIGN.md). This page retains the module dependency graph, protocol details, and packet/state diagrams.

---

## 1. Multi-Module Gradle Dependency Graph

Each layer enforces strict dependency boundaries so pure protocol and routing logic run on the JVM without Android dependencies, while UI screens remain completely decoupled from Android Bluetooth APIs and Room DAOs.

```mermaid
flowchart TB
    APP[":app<br/>(MainActivity, BitChatApplication, MeshForegroundService)"]

    F_CHAT[":feature:chat<br/>(Direct & Group Messaging)"]
    F_ANN[":feature:announcements<br/>(Department Broadcasts)"]
    F_NOTES[":feature:notes<br/>(Shared Study Notes)"]
    F_FILES[":feature:files<br/>(P2P Chunked File Share)"]
    F_MESH[":feature:mesh<br/>(Mesh Control & Diagnostics)"]

    UI[":core:ui<br/>(Material 3 Theme, Gradients, Components)"]
    DOMAIN[":core:domain<br/>(MeshSessionController, CampusMeshRepository)"]

    BLE[":core:bluetooth<br/>(GATT Client/Server, Scanner, Advertiser, BleAdapterMonitor)"]
    DB[":core:database<br/>(Room 2.6.1 BitChatDatabase, DataStore Identity & Profile)"]
    MESH[":core:mesh<br/>(MeshRouter, AckManager, DuplicateCache, Simulation)"]
    PROTO[":core:protocol<br/>(Binary MeshPacket Codec, AppPayloadCodec)"]

    APP --> F_CHAT
    APP --> F_ANN
    APP --> F_NOTES
    APP --> F_FILES
    APP --> F_MESH
    APP --> DOMAIN
    APP --> UI

    F_CHAT --> DOMAIN
    F_CHAT --> UI
    F_ANN --> DOMAIN
    F_ANN --> UI
    F_NOTES --> DOMAIN
    F_NOTES --> UI
    F_FILES --> DOMAIN
    F_FILES --> UI
    F_FILES --> PROTO
    F_MESH --> DOMAIN
    F_MESH --> BLE
    F_MESH --> UI

    DOMAIN --> BLE
    DOMAIN --> DB
    DOMAIN --> MESH
    DOMAIN --> PROTO

    BLE --> MESH
    BLE --> PROTO
    DB --> MESH
    MESH --> PROTO
```

---

## 2. Module Responsibilities

| Module | Type | Responsibility | Key Files |
|---|---|---|---|
| **`:core:protocol`** | Pure JVM | Wire binary packet framing (76B header, 4096B max packet, 4020B payload), validation, ID generation, and typed JSON `AppPayloadCodec` (`PeerPresence`, `DirectText`, `GroupText`, `AnnouncementBroadcast`, `SharedNoteBroadcast`, `FileOffer`, `FileChunk`, `FileTransferDecision`). | `MeshPacket.kt`, `PacketCodec.kt`, `AppPayload.kt`, `AppPayloadCodec.kt` |
| **`:core:mesh`** | Pure JVM | Controlled-flooding router (`MeshRouter`), `DuplicateCache`, `ForwardingQueue`, `AckManager`, `RetryPolicy`, `PacketTransport`, `LocalPeerIdentity`, and deterministic multi-node simulation harness. | `MeshRouter.kt`, `AckManager.kt`, `LocalPeerIdentity.kt`, `MeshSimulationTest.kt` |
| **`:core:bluetooth`** | Android Library | Android BLE Central + Peripheral GATT transport, scan/advertise lifecycle, MTU negotiation, frame fragmentation/reassembly, `BleCapabilities` (including Location service check on Android 8–11), live `BleAdapterMonitor` (`ACTION_STATE_CHANGED`), and typed `BleStartResult`. | `BleConnectionManager.kt`, `BleMeshEngine.kt`, `BleAdapterMonitor.kt`, `BleStartResult.kt` |
| **`:core:database`** | Android Library | Local persistence via **Room 2.6.1** (`BitChatDatabase`, 6 entities, 6 DAOs) and **DataStore** (`DataStoreLocalIdentityStore` for 128-bit random `PeerId`, `UserProfileStore` for campus name/department/role). | `BitChatDatabase.kt`, `PeerEntity.kt`, `MessageEntity.kt`, `DatabaseModule.kt` |
| **`:core:domain`** | Android Library | Application-scoped `MeshSessionController` (Hilt singleton bridging `BleMeshEngine` + Bluetooth OFF recovery), `CampusMeshRepository`, and `VoiceCallManager`/`BluetoothVoiceSession` for call signaling, microphone capture, ADPCM audio, and transport fallback. | `MeshSessionController.kt`, `CampusMeshRepository.kt`, `VoiceCallManager.kt`, `BluetoothVoiceSession.kt` |
| **`:core:ui`** | Android Compose | Material 3 campus theme, vibrant gradients, deterministic peer avatar colors, tag color mappings, and reusable cards. | `Theme.kt`, `Color.kt`, `CampusComponents.kt` |
| **`:feature:mesh`** | Feature Compose | Start/stop foreground BLE mesh, **Turn On Bluetooth** (`ACTION_REQUEST_ENABLE`), Location Services prompt, runtime permissions, profile editor, nearby peer list with signal bars, and live telemetry feed. | `MeshScreen.kt`, `MeshViewModel.kt` |
| **`:feature:chat`** | Feature Compose | 1-on-1 direct & group mesh conversations, search, `All / Unread / Groups / Direct` filters, create group channel dialog, message bubbles with `Queued / Relayed / Delivered / Failed` ACK status. | `ChatScreen.kt`, `ChatViewModel.kt` |
| **`:feature:announcements`** | Feature Compose | Role-tagged campus & departmental broadcasts (`Department`, `Academic`, `Campus Update`, `Emergency`, `Community`) propagated via multi-hop `sendBroadcast`. The same composer opens from the hero-banner campaign icon and bottom-right floating action button. | `AnnouncementsScreen.kt`, `AnnouncementsViewModel.kt` |
| **`:feature:notes`** | Feature Compose | Offline study notes categorized by subject (`ISE / CS`, `AI & ML`, `Mathematics`, `Electronics`, `General`) with full reader modal and BLE broadcast sharing. | `NotesScreen.kt`, `NotesViewModel.kt` |
| **`:feature:files`** | Feature Compose | Android Storage Access Framework document picker (`OpenDocument`), 1.5 KiB Base64 chunking over BLE GATT (up to 64 KiB inline), live progress tracking, and local saving under `filesDir/received/`. | `FilesScreen.kt`, `FilesViewModel.kt` |
| **`:app`** | Android App | `@HiltAndroidApp` entry point, 5-tab Material 3 navigation shell, full-screen call UI and incoming-call notification, adaptive launcher icon, top live status pill, and `MeshForegroundService`. | `MainActivity.kt`, `MeshAlertNotifier.kt`, `BitChatApplication.kt`, `MeshForegroundService.kt` |

---

## 3. Multi-Hop Packet Delivery & End-to-End ACK Sequence

```mermaid
sequenceDiagram
    participant UI as ChatScreen / ViewModel
    participant Repo as CampusMeshRepository
    participant Room as Room BitChatDatabase
    participant Router as MeshRouter (Phone A)
    participant Relay as MeshRouter (Phone B Relay)
    participant Dest as MeshRouter + Repo (Phone C)

    UI->>Repo: sendMessage(conversationId, text)
    Repo->>Room: upsert(MessageEntity, status = QUEUED)
    Repo->>Router: sendDirect(peerC, AppPayload.DirectText)
    Router->>Relay: BLE GATT Write (MeshPacket TTL=5)
    Relay-->>Router: PacketRelayed telemetry
    Repo->>Room: updateDeliveryStatus(RELAYED)
    Note over Relay: Check DuplicateCache,<br/>decrement TTL=4, never echo to Phone A
    Relay->>Dest: BLE GATT Forward (MeshPacket TTL=4)
    Dest->>Dest: Deliver to CampusMeshRepository & save in Room
    Dest->>Relay: Send End-to-End ACK packet
    Relay->>Router: Forward ACK packet
    Router-->>Repo: MeshEvent.EndToEndAckReceived
    Repo->>Room: updateDeliveryStatus(DELIVERED)
    Room-->>UI: Flow emits "Delivered ✓✓"
```

---

## 4. Mesh Lifecycle & Bluetooth Fault-Recovery State Machine

```mermaid
stateDiagram-v2
    [*] --> Stopped
    Stopped --> PermissionRequired: Missing BLE / Location Permissions
    Stopped --> BluetoothDisabled: BluetoothAdapter.isEnabled == false
    Stopped --> LocationServicesDisabled: API < 31 & GPS/Location OFF
    Stopped --> Starting: All preconditions satisfied

    PermissionRequired --> Starting: Permissions granted
    BluetoothDisabled --> Starting: User taps "Turn On Bluetooth"
    LocationServicesDisabled --> Starting: Location enabled

    Starting --> Running: GATT server or BLE scanner active
    Starting --> Failed: Hardware unsupported / GATT & scan both failed

    Running --> BluetoothDisabled: System Bluetooth toggled OFF (BleAdapterMonitor)
    Running --> Stopped: User taps Stop / Notification action
    Failed --> Starting: User taps Try Again
```

---

## 5. Room Database Entity-Relationship Schema (`BitChatDatabase`)

```mermaid
erDiagram
    PEERS {
        string peerId PK
        string displayName
        string department
        string role
        string campus
        boolean isOnline
        int rssi
        int signalBars
        int hopCount
        long lastSeenEpochMs
    }

    CONVERSATIONS {
        string id PK
        string title
        string subtitle
        boolean isGroup
        string peerId
        int memberCount
        int unreadCount
        string lastMessagePreview
        string relaySummary
        long lastActivityEpochMs
    }

    MESSAGES {
        string id PK
        string meshMessageId
        string conversationId
        string senderPeerId
        string senderName
        boolean isFromMe
        string body
        string attachmentName
        long attachmentSizeBytes
        string deliveryStatus
        string relayNote
        long sentAtEpochMs
    }

    ANNOUNCEMENTS {
        string id PK
        string tag
        string title
        string body
        string authorName
        string authorRole
        string authorPeerId
        boolean featured
        long createdAtEpochMs
    }

    SHARED_NOTES {
        string id PK
        string category
        string title
        string description
        string content
        string authorName
        string authorPeerId
        long sizeBytes
        boolean availableOffline
        long createdAtEpochMs
    }

    FILE_TRANSFERS {
        string id PK
        string direction
        string peerId
        string peerName
        string fileName
        string mimeType
        long sizeBytes
        string localPath
        string status
        int progressPercent
        int totalChunks
        int receivedChunks
        long createdAtEpochMs
        long updatedAtEpochMs
    }

    PEERS ||--o{ CONVERSATIONS : "participates in"
    CONVERSATIONS ||--o{ MESSAGES : "contains"
    PEERS ||--o{ ANNOUNCEMENTS : "broadcasts"
    PEERS ||--o{ SHARED_NOTES : "shares"
    PEERS ||--o{ FILE_TRANSFERS : "exchanges"
```

These edges show ID references in row values. The current Room entities do not declare foreign-key constraints or cascade rules.

---

## 6. Binary Wire Protocol & `AppPayload` Specification

### 76-Byte Big-Endian Packet Header (`PacketCodec`)

| Offset | Field | Size | Details |
|---|---|---|---|
| `0..1` | Magic | 2 B | ASCII `"JB"` (`0x4A`, `0x42`) |
| `2` | Version | 1 B | Protocol version `1` |
| `3` | Type | 1 B | `DATA = 1`, `ACK = 2`, `CONTROL = 3` |
| `4` | Flags | 1 B | Reserved (`0x00`) |
| `5` | TTL | 1 B | Hop budget (`0..8`, default `5`) |
| `6..21` | Packet ID | 16 B | Unique per transmission instance (duplicate suppression key) |
| `22..37` | Message ID | 16 B | Logical end-to-end message ID (shared across relays/ACKs) |
| `38..53` | Source ID | 16 B | Origin peer's 128-bit DataStore identity |
| `54..69` | Destination ID | 16 B | Target peer ID or `0000...0000` for broadcast |
| `70..73` | Sequence | 4 B | Unsigned 32-bit sender sequence |
| `74..75` | Payload Length | 2 B | Unsigned 16-bit byte length (`0..4020 B`) |
| `76..` | Payload | N B | UTF-8 JSON `AppPayload` envelope (`<= 4020 B`, max packet `4096 B`) |

### BLE GATT Service & Characteristics (`BleUuids`)

| Role | UUID | Direction / Usage |
|---|---|---|
| Primary Service | `f47b5e2d-4a9e-4c5a-9b3f-8e1d2c3a4b00` | Advertised in 21-byte legacy BLE advertisement packet |
| `RX` Characteristic | `f47b5e2d-4a9e-4c5a-9b3f-8e1d2c3a4b01` | Central → Peripheral frame writes |
| `TX` Characteristic | `f47b5e2d-4a9e-4c5a-9b3f-8e1d2c3a4b02` | Peripheral → Central GATT notifications |
| `CONTROL` Characteristic | `f47b5e2d-4a9e-4c5a-9b3f-8e1d2c3a4b03` | Bidirectional 27-byte `BleHandshake` exchange |
| `CCCD` Descriptor | `00002902-0000-1000-8000-00805f9b34fb` | Enables `TX` and `CONTROL` notifications |

### Typed `AppPayload` Envelopes (`AppPayloadCodec`)

| `kind` | Feature | Payload Limits & Notes |
|---|---|---|
| `"presence"` | Peer identity sync | Shares display name, department, role (`Student/CR/Faculty/Admin`), and campus on connect |
| `"direct"` | 1-on-1 chat payload | Carries `clientMessageId`, sender metadata, and text body. The current application payload is not end-to-end encrypted. |
| `"group"` | Campus channels | Broadcast over mesh tagged with `roomId` and `roomName` |
| `"announcement"` | Departmental broadcasts | Role-tagged alerts (`Department`, `Academic`, `Campus Update`, `Emergency`, `Community`) |
| `"note"` | Shared study notes | Subject-categorized offline notes (`ISE / CS`, `AI & ML`, `Mathematics`, etc.) |
| `"file_offer"` | P2P file transfer start | Announces `transferId`, `fileName`, `mimeType`, `sizeBytes`, `totalChunks` |
| `"file_chunk"` | BLE chunk payload | 1,536 raw bytes Base64-encoded per packet (up to 64 KiB inline over BLE GATT) |
| `"file_ack"` | Transfer confirmation | Accepts/declines or confirms complete chunk reassembly on disk |
| `"call_signal"` | Voice-call control | Carries `callId`, caller identity, L2CAP PSM, and `INVITE / ACCEPT / DECLINE / BUSY / HANGUP` state |
| `"call_audio"` | GATT voice fallback | Compact ADPCM audio frame with call ID, sequence, 8 kHz sample metadata, and Base64 frame data |

### Bluetooth voice calls

- The UI presents a full-screen call page with large **Answer** and **Decline** controls for incoming calls, **Cancel** while dialing, and **Mute**, **Speaker/Earpiece**, and **End call** controls when connected.
- Incoming calls play the device's default ringtone and post a high-priority `CATEGORY_CALL` notification with a full-screen intent so Android can wake the lock screen.
- On Android 14 and later, full-screen intents require `USE_FULL_SCREEN_INTENT` special access. If the OS denies it, Android shows the call notification instead; users can grant access from the notification action or app special-access settings.
- Audio uses a direct BLE L2CAP CoC stream when available. It falls back to ADPCM audio frames routed over BLE GATT mesh CONTROL packets; the call screen identifies the active transport.
- Calls require an active mesh process and a connected peer. BLE relays may carry signaling and GATT audio frames; L2CAP audio is a direct peer link.

---

## 7. Reliability & Concurrency Invariants

- **Foreground Service Safety (`MeshForegroundService`):** Preconditions (`BleCapabilities.evaluatePrecondition`) are verified *before* calling `startForegroundService()`, and `startForegroundCompat()` runs synchronously in `onStartCommand()` while `state.drop(1)` prevents premature `stopSelf()` on initial `Stopped` emission (tested on Android 16 / HyperOS 3.0).
- **Non-Downgrade Delivery Status (`MessageDao`):** `markRelayedIfQueued` only updates `QUEUED -> RELAYED`, and `markFailedIfNotDelivered` never overwrites `DELIVERED` when late relay/timeout events arrive.
- **Fault-Tolerant Collector (`CampusMeshRepository`):** Inbound mesh decoding wraps `handleInboundPayload` in `runCatching` and validates chunk indices and Base64 decoding so corrupted frames never terminate the collector coroutine.
- **Truthful Peer Online State:** Leaving `Running` / `Starting` (e.g., Bluetooth toggled OFF or user stops mesh) triggers `peerDao.markAllOffline()` immediately.
