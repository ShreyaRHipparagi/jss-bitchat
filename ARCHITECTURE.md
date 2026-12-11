# JSS BitChat — Modular Production Architecture

**JSS BitChat** is an offline, decentralized Bluetooth Low Energy (BLE) multi-hop mesh communication application built for **JSSATE Bengaluru**. It enables 1-on-1 direct messaging, group mesh channels, role-based departmental broadcasts, offline shared study notes, and chunked peer-to-peer file sharing with **zero internet, Wi-Fi, or central server dependencies**.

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
| **`:core:domain`** | Android Library | Application-scoped `MeshSessionController` (Hilt singleton bridging `BleMeshEngine` + Bluetooth OFF recovery) and `CampusMeshRepository` (single source of truth wiring inbound `MeshEvent`s to Room DAOs + BLE chunked file reassembly). | `MeshSessionController.kt`, `CampusMeshRepository.kt`, `CampusModels.kt` |
| **`:core:ui`** | Android Compose | Material 3 campus theme, vibrant gradients, deterministic peer avatar colors, tag color mappings, and reusable cards. | `Theme.kt`, `Color.kt`, `CampusComponents.kt` |
| **`:feature:mesh`** | Feature Compose | Start/stop foreground BLE mesh, **Turn On Bluetooth** (`ACTION_REQUEST_ENABLE`), Location Services prompt, runtime permissions, profile editor, nearby peer list with signal bars, and live telemetry feed. | `MeshScreen.kt`, `MeshViewModel.kt` |
| **`:feature:chat`** | Feature Compose | 1-on-1 direct & group mesh conversations, search, `All / Unread / Groups / Direct` filters, create group channel dialog, message bubbles with `Queued / Relayed / Delivered / Failed` ACK status. | `ChatScreen.kt`, `ChatViewModel.kt` |
| **`:feature:announcements`** | Feature Compose | Role-tagged campus & departmental broadcasts (`Department`, `Academic`, `Campus Update`, `Emergency`, `Community`) propagated via multi-hop `sendBroadcast`. | `AnnouncementsScreen.kt`, `AnnouncementsViewModel.kt` |
| **`:feature:notes`** | Feature Compose | Offline study notes categorized by subject (`ISE / CS`, `AI & ML`, `Mathematics`, `Electronics`, `General`) with full reader modal and BLE broadcast sharing. | `NotesScreen.kt`, `NotesViewModel.kt` |
| **`:feature:files`** | Feature Compose | Android Storage Access Framework document picker (`OpenDocument`), 1.5 KiB Base64 chunking over BLE GATT (up to 64 KiB inline), live progress tracking, and local saving under `filesDir/received/`. | `FilesScreen.kt`, `FilesViewModel.kt` |
| **`:app`** | Android App | `@HiltAndroidApp` entry point, 5-tab Material 3 navigation shell, adaptive launcher icon, top live status pill, and `MeshForegroundService`. | `MainActivity.kt`, `BitChatApplication.kt`, `MeshForegroundService.kt` |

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
