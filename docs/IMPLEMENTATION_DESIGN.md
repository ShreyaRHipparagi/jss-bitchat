# JSS BitChat implementation design

This document describes the current Android implementation. The source code is authoritative when behavior changes. The networking engine guide contains design constraints and test plans; see [the BLE protocol contract](ble-protocol.md) for the implemented GATT service and handshake.

## Contents

- [Scope and high-level design](#scope-and-high-level-design)
- [User flow](#user-flow)
- [Runtime and code flow](#runtime-and-code-flow)
- [Feature flows](#feature-flows)
- [Database design](#database-design)
- [Protocol and transport limits](#protocol-and-transport-limits)
- [Permissions and lifecycle](#permissions-and-lifecycle)
- [Security boundaries and known limits](#security-boundaries-and-known-limits)
- [Source map](#source-map)

## Scope and high-level design

JSS BitChat is an Android application for nearby campus communication. Each installation runs independently. The app has no cloud backend or account server; peers discover one another and exchange application packets over Bluetooth Low Energy (BLE). Text, broadcasts, notes, and GATT call-audio frames use controlled flooding with duplicate suppression and a hop limit. Live voice can use a direct BLE L2CAP connection when available.

```mermaid
flowchart LR
    User[Student or staff member]
    App[Android app<br/>Compose screens + ViewModels]
    Domain[Domain layer<br/>CampusMeshRepository + MeshSessionController]
    Local[(Room + DataStore<br/>on-device state)]
    Service[Foreground mesh service]
    Transport[BLE transport<br/>GATT client/server + framing]
    Router[Mesh router<br/>duplicate cache + TTL + ACK/retry]
    Peer[Nearby BitChat peers]

    User --> App
    App <--> Domain
    Domain <--> Local
    Domain <--> Service
    Service <--> Transport
    Transport <--> Router
    Router <--> Peer
```

The Gradle project has 12 modules: `:app`, six `:core:*` modules, and five `:feature:*` modules. `:core:protocol` and `:core:mesh` are Kotlin/JVM modules and do not depend on Android. Compose feature modules depend on the domain APIs rather than Room DAOs or Android Bluetooth classes. The full module dependency graph and packet sequence are in [ARCHITECTURE.md](../ARCHITECTURE.md).

## User flow

```mermaid
flowchart TD
    Start[Open BitChat] --> Setup{Bluetooth and permissions ready?}
    Setup -- No --> Grant[Enable Bluetooth and grant requested permissions]
    Grant --> Mesh[Open Mesh and tap Start Mesh]
    Setup -- Yes --> Mesh
    Mesh --> Discover[Scan, advertise, connect, and complete BLE handshake]
    Discover --> Ready{Peer link is READY?}
    Ready -- No --> Wait[Move phones closer; check Bluetooth and Android permissions]
    Wait --> Discover
    Ready -- Yes --> Feature{Choose a feature}
    Feature --> Chat[Direct or group chat]
    Feature --> Broadcast[Broadcasts: top banner action or bottom floating action]
    Feature --> Notes[Read cached notes or create and share a note]
    Feature --> Files[Choose a live peer and transfer a file]
    Feature --> Call[Call a peer; allow microphone and notifications]
    Chat --> Local[Store locally and send through mesh]
    Broadcast --> Local
    Notes --> Local
    Files --> Local
    Call --> Local
```

Starting Mesh is a device-level precondition for live peer communication. A peer shown as cached/offline is known to the local database but is not currently reachable. A two-phone demo should start Mesh on both phones and confirm each peer is live before messaging or calling. A third phone can relay eligible mesh packets when all adjacent BLE links are available; it does not make a direct L2CAP audio connection reachable.

## Runtime and code flow

### App startup and peer discovery

1. `BitChatApplication` starts Hilt dependency injection.
2. `MainActivity` hosts the Compose navigation shell and observes app-level state from `AppShellViewModel`.
3. `DataStoreLocalIdentityStore` loads or creates a random 128-bit `PeerId`; `UserProfileStore` loads the local display name, department, role, and campus.
4. The Mesh screen asks `MeshViewModel` to start the session. `MeshSessionController` evaluates Android Bluetooth capabilities and permissions, then launches `MeshForegroundService`.
5. `BleMeshEngine` coordinates scanning, advertising, GATT client/server links, and the peer handshake. A raw GATT connection is not considered ready until the negotiated handshake succeeds.
6. Complete logical packets enter `MeshRouter`; link and mesh events flow back to the domain repository and are reflected as `StateFlow` values in the UI.

### Outgoing and incoming mesh message path

```mermaid
sequenceDiagram
    actor User
    participant Screen as Compose screen
    participant VM as Feature ViewModel
    participant Repo as CampusMeshRepository
    participant DB as Room DAO
    participant Session as MeshSessionController
    participant BLE as BleMeshEngine / GATT
    participant Router as MeshRouter
    participant Remote as Remote repository / Room

    User->>Screen: Compose and send message
    Screen->>VM: sendMessage(conversationId, body)
    VM->>Repo: sendMessage(...)
    Repo->>DB: Read conversation/profile; save local message
    Repo->>Session: sendDirect(peer, AppPayload) or sendBroadcast(AppPayload)
    Session->>Router: Build packet (initial TTL 5)
    Router->>BLE: Send logical packet to ready adjacent link(s)
    BLE-->>Router: Reassembled packet at next phone
    Router->>Router: Validate, deduplicate, deliver locally and/or relay with TTL-1
    Router->>Remote: Deliver payload event
    Remote->>DB: Upsert received feature data
    DB-->>Screen: DAO Flow updates observed UI state
    Remote-->>Router: End-to-end ACK for direct delivery
    Router-->>Session: ACK event updates sender delivery state
    Session-->>Repo: Mesh event
    Repo->>DB: Update QUEUED / RELAYED / DELIVERED / FAILED state
```

Feature screens follow the same UI pattern: Compose observes a `StateFlow` owned by its ViewModel; user actions call ViewModel methods; feature ViewModels call `CampusMeshRepository` or `VoiceCallManager`; repositories validate, persist, and send typed payloads. Database reads are exposed through DAO `Flow`s, so Room changes update the UI without manual refresh.

### Broadcasts

`AnnouncementsScreen` offers the **Create broadcast** action in both the hero banner at the top and the floating action button at the lower-right. Both call `AnnouncementsViewModel.openCreateDialog()`. The form requires a headline and body and accepts a category and featured flag. `AnnouncementsViewModel.publish()` calls `CampusMeshRepository.publishAnnouncement()`, which validates the payload size, writes the local `AnnouncementEntity`, and attempts `sendBroadcast()`.

The local broadcast is not tracked with recipient-by-recipient end-to-end delivery receipts. A successful local save does not prove another device received it. The UI uses the Room-backed announcements flow to show locally authored and received broadcasts.

### Notes and files

- **Notes:** `NotesScreen` → `NotesViewModel` → `CampusMeshRepository.publishSharedNote()`. The repository stores the note locally and sends a `SharedNoteBroadcast`. Incoming note payloads are saved on the receiving phone for offline reading.
- **Files:** Android's Storage Access Framework returns a granted `content://` URI to `FilesViewModel`. It reads the selected bytes, then `CampusMeshRepository.sendFileToPeer()` stores transfer state, sends a `FileOffer`, and sends Base64 chunks sequentially, waiting for a direct end-to-end ACK for the offer and each chunk. Incoming transfers require accept/decline handling; complete files are assembled under the app's private `filesDir/received/` directory and can be previewed/opened.
- Selecting a file while Mesh is stopped records a `WAITING` transfer and shows an offline-queued notice. Current repository code does not automatically resume sending that outgoing transfer when Mesh later starts; start Mesh first and select/send the file again.

### Voice calls and screen-off alerts

`VoiceCallManager` sends call control payloads through `MeshSessionController`. An incoming invite creates an incoming call state, starts the device ringtone, and asks `MeshAlertNotifier` to post a high-priority call notification. The notification's full-screen intent and `MainActivity` lock-screen window flags allow Android to wake/show the call UI when permitted. On Android 14+, full-screen intent access is controlled by Android settings; when it is unavailable, BitChat provides a notification fallback.

After answer, the app prefers direct BLE L2CAP Credit Based Channel audio. If that transport cannot be established, call audio frames use the BLE GATT CONTROL path through the mesh. A third phone can relay mesh traffic but cannot bridge the direct L2CAP audio link. Calls therefore need an active mesh session and a usable peer route for setup; direct audio specifically needs a working direct link.

## Feature flows

| User action | Main code path | Local persistence | Network behavior |
|---|---|---|---|
| Send direct chat | `ChatScreen` → `ChatViewModel` → `CampusMeshRepository.sendMessage()` | `messages`, `conversations` | Direct-addressed `DirectText`; mesh forwarding and end-to-end ACK events |
| Send group message | `ChatScreen` → `ChatViewModel` → `CampusMeshRepository.sendMessage()` | `messages`, `conversations` | `GroupText` sent as broadcast; relay depends on active adjacent links |
| Publish broadcast | `AnnouncementsScreen` → `AnnouncementsViewModel` → `publishAnnouncement()` | `announcements` | `AnnouncementBroadcast` sent as mesh broadcast; no per-recipient receipt |
| Share a study note | `NotesScreen` → `NotesViewModel` → `publishSharedNote()` | `shared_notes` | `SharedNoteBroadcast` sent as mesh broadcast |
| Send a file | `FilesScreen` → `FilesViewModel` → `sendFileToPeer()` | `file_transfers` plus received bytes in private files directory | Direct-addressed offer/chunks with per-packet ACK wait |
| Start/answer call | Mesh/Chat UI → ViewModel → `VoiceCallManager` | Active call state is in memory; call history is not a Room table | Call signals use mesh; audio uses direct L2CAP or GATT CONTROL fallback |

## Database design

Room database name: `jss_bitchat.db`; Room schema version: `1`; schema export is disabled. `BitChatDatabase` has six entities and six DAOs. The DAO query order and message indexes are listed below. The ER diagram shows logical IDs stored in columns: the current entities do not declare Room foreign-key constraints, so deleting a parent row does not cascade automatically.

```mermaid
erDiagram
    PEERS ||--o{ CONVERSATIONS : peerId-logical-reference
    CONVERSATIONS ||--o{ MESSAGES : conversationId-logical-reference
    PEERS ||--o{ ANNOUNCEMENTS : authorPeerId-logical-reference
    PEERS ||--o{ SHARED_NOTES : authorPeerId-logical-reference
    PEERS ||--o{ FILE_TRANSFERS : peerId-logical-reference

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
        string peerId nullable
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
        string attachmentName nullable
        long attachmentSizeBytes nullable
        string deliveryStatus
        string relayNote nullable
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
        string localPath nullable
        string status
        int progressPercent
        int totalChunks
        int receivedChunks
        long createdAtEpochMs
        long updatedAtEpochMs
    }
```

| Table | Purpose | DAO behavior |
|---|---|---|
| `peers` | Known peer profile, online bit, signal metadata, hop count, and last seen time | Sorted live peers first; `markAllOffline()` when the mesh stops |
| `conversations` | Direct and group channel list state | Ordered by activity; stores preview/unread counters; `clearUnread()` |
| `messages` | Local chat history and delivery status | Ordered by conversation/time; indexes `(conversationId, sentAtEpochMs)` and `meshMessageId` |
| `announcements` | Local and received broadcast feed | Featured first, then newest |
| `shared_notes` | Offline note content and author/category metadata | Newest first |
| `file_transfers` | Incoming/outgoing transfer state and progress | Newest updates first; can clear finished records and fail stale transfers |

The identity and editable user profile live outside Room in Preferences DataStore:

- `local_identity` stores the generated 128-bit peer ID as a canonical hex string. It is random and is not derived from a MAC address, Android ID, phone number, or display name.
- `user_profile` stores the display name, department, role, campus, and first-run sample-data flag.

`BitChatDatabase` is created with `fallbackToDestructiveMigration()`. There is no upgrade migration path yet; a schema change that increments the version currently drops and recreates this local database. Treat this as a demo-stage persistence policy, not a production migration strategy.

## Protocol and transport limits

- A v1 logical mesh packet uses a 76-byte binary header and a maximum total size of 4096 bytes, leaving up to 4020 bytes for the encoded application payload.
- New packets start with TTL 5. The router uses duplicate suppression, does not forward to the ingress peer, and decrements TTL on forwarding.
- BLE GATT transports adjacent-phone frames. The BLE framing/reassembly layer adapts to the negotiated link payload; the mesh packet is a separate logical layer.
- File transfer allows a maximum source file size of 64 KiB and chunks 1536 raw bytes at a time before Base64 encoding. Chunk count increases packet count substantially; the limit is not a throughput guarantee.
- Voice audio uses the independent call audio framing and is not persisted as chat messages.

See [docs/ble-protocol.md](ble-protocol.md) for service UUIDs, characteristics, handshake, and GATT setup details.

## Permissions and lifecycle

- Android 12+ requires Nearby Devices Bluetooth scan/connect/advertise runtime permissions as applicable.
- Android 8–11 uses legacy Bluetooth/location permissions; BLE scanning may also require Location Services to be enabled.
- Microphone permission is required for voice calls.
- Notifications are needed for background mesh status and incoming-call alerts. On Android 14+, full-screen call intents may require separate special access.
- The BLE foreground service keeps mesh work eligible in the background, subject to Android and device-vendor battery policies. Bluetooth range and simultaneous GATT connection limits vary by handset.

## Security boundaries and known limits

- The 128-bit peer ID is a stable installation identifier, **not authentication**. The BLE handshake exchanges IDs and capabilities but does not authenticate the other user.
- Application payloads are typed/serialized data; this implementation does not add end-to-end payload encryption or cryptographic signatures. Do not describe chat as encrypted or use the app for sensitive content without a separate security design and implementation.
- BLE proximity is not a delivery guarantee. Relaying requires running BitChat peers and usable adjacent links; calls and files have additional live-link requirements.
- The app is offline-first and has no Internet fallback, remote push service, or central account database.
- Sample content may appear on a fresh installation. Names and cached peers in screenshots are example UI state, not a live directory.

## Source map

| Concern | Source |
|---|---|
| App shell, tabs, call/lock-screen UI | `app/src/main/java/com/jss/bitchat/MainActivity.kt` |
| Mesh foreground service and notifications | `app/src/main/java/com/jss/bitchat/service/` |
| BLE service/handshake/framing | `core/bluetooth/src/main/java/com/jss/bitchat/core/bluetooth/` |
| Packet and application payload definitions | `core/protocol/src/main/java/com/jss/bitchat/core/protocol/` |
| Router, duplicate cache, ACK/retry | `core/mesh/src/main/java/com/jss/bitchat/core/mesh/` |
| Domain persistence/send/receive | `core/domain/src/main/java/com/jss/bitchat/core/domain/repository/CampusMeshRepository.kt` |
| Voice signaling/audio | `core/domain/src/main/java/com/jss/bitchat/core/domain/voice/` |
| Room schema, DAOs, DataStore | `core/database/src/main/java/com/jss/bitchat/core/database/` |
| Feature screens and ViewModels | `feature/{chat,announcements,notes,files,mesh}/src/main/java/` |
