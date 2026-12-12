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
- [In-depth implementation walkthrough](#in-depth-implementation-walkthrough-btech-semester-5-level)
- [Clickable code-flow index](#clickable-code-flow-index)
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
    Repo->>DB: Read conversation/profile and save local message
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
- **Files:** Android's Storage Access Framework returns a granted `content://` URI to `FilesViewModel`. The picker is enabled only while Mesh is running and a live peer is selected; the repository rechecks both preconditions. It sends a `FileOffer` and waits for an explicit recipient accept/decline decision before sending Base64 chunks sequentially, waiting for a direct end-to-end ACK for the offer and each chunk. Incoming offers stay in `WAITING` until accepted. Complete files are assembled under the app's private `filesDir/received/` directory and can be previewed/opened.
- Outgoing files are not queued while Mesh is stopped or while the target peer is offline. Start Mesh and wait for a live peer before opening the picker.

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
| Send a file | `FilesScreen` → `FilesViewModel` → `sendFileToPeer()` | `file_transfers` plus received bytes in private files directory | Live peer required; receiver explicitly accepts offer; offer/chunks use direct-addressed packets with per-packet ACK wait |
| Start/answer call | Mesh/Chat UI → ViewModel → `VoiceCallManager` | Active call state is in memory; call history is not a Room table | Call signals use mesh; audio uses direct L2CAP or GATT CONTROL fallback |

## Database design

Room database name: `jss_bitchat.db`; Room schema version: `1`; schema export is disabled. `BitChatDatabase` has six entities and six DAOs. The DAO query order and message indexes are listed below. The ER diagram shows logical IDs stored in columns: the current entities do not declare Room foreign-key constraints, so deleting a parent row does not cascade automatically.

```mermaid
erDiagram
    PEERS ||--o{ CONVERSATIONS : "peer reference"
    CONVERSATIONS ||--o{ MESSAGES : "conversation reference"
    PEERS ||--o{ ANNOUNCEMENTS : "author reference"
    PEERS ||--o{ SHARED_NOTES : "author reference"
    PEERS ||--o{ FILE_TRANSFERS : "peer reference"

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
```

Mermaid's ER attribute syntax here lists column names and key markers; it does not encode Kotlin nullability. `ConversationEntity.peerId`, `MessageEntity.attachmentName`, `MessageEntity.attachmentSizeBytes`, `MessageEntity.relayNote`, and `FileTransferEntity.localPath` are nullable in the actual entity classes. Follow the linked Room entities as the source of truth for defaults and nullability.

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

## In-depth implementation walkthrough (BTech semester-5 level)

This section explains what each layer does, what values cross its boundary, and how a user action turns into persistent data and a Bluetooth packet. The links open the actual Kotlin source in GitHub when this document is viewed in the repository.

### Android and library APIs used

| API or library | Where BitChat uses it | What it contributes |
|---|---|---|
| Jetpack Compose + Material 3 | `app` and `feature/*` | Builds screens and dialogs from state; button handlers call ViewModel functions. |
| Android Activity Result API | Mesh permissions and file picker | Requests runtime permissions; `OpenDocument` returns a temporary read grant for the selected `content://` URI. |
| Android Bluetooth LE APIs | `core/bluetooth` | `BluetoothLeScanner`, `BluetoothLeAdvertiser`, `BluetoothGatt`, and `BluetoothGattServer` discover and connect adjacent devices. |
| Android foreground service + notifications | `app` | Keeps an active mesh session visible to the user while BitChat is backgrounded, subject to OS and vendor limits. |
| Android BLE L2CAP CoC sockets | `core/bluetooth`, `core/domain` | Direct duplex audio transport between two call endpoints when the devices support it. |
| `AudioRecord` / `AudioTrack`, `AudioManager`, `RingtoneManager` | `BluetoothVoiceSession` | Captures microphone samples, encodes/decodes voice frames, routes playback, and rings incoming calls. |
| Room + SQLite | `core/database` | Stores peer, conversation, message, broadcast, note, and transfer rows. DAO `Flow`s make saved changes observable. |
| Preferences DataStore | `core/database` | Stores local peer identity and editable profile separately from relational content. |
| Kotlin coroutines and `Flow` | all stateful layers | Makes repository operations suspendable and exposes continuously changing UI state. |
| Hilt | `app`, `core/*`, `feature/*` | Creates and shares repository, controller, database, and ViewModel dependencies. |

### The app shell and dependency injection

1. Android creates [`BitChatApplication`](../app/src/main/java/com/jss/bitchat/BitChatApplication.kt); `@HiltAndroidApp` starts the Hilt component graph.
2. [`MainActivity.onCreate()`](../app/src/main/java/com/jss/bitchat/MainActivity.kt) applies incoming-call window flags, reads any notification deep link, and calls `setContent { JSSBitChatTheme { ... } }`.
3. [`JSSBitChatApp`](../app/src/main/java/com/jss/bitchat/MainActivity.kt) obtains `AppShellViewModel` with `hiltViewModel()`, collects its `uiState` and `activeCall`, and remembers the selected `BitChatTab`.
4. The `Scaffold` top bar opens the Hub, notifications, and profile editor. Its `NavigationBar` switches among Chats, Broadcasts, Notes, Files, and Mesh.
5. The selected feature screen obtains its own Hilt ViewModel. The feature screen observes state with `collectAsStateWithLifecycle()`. It does not call Room or `BluetoothGatt` directly.
6. A user action invokes a ViewModel function. The ViewModel launches suspend work in `viewModelScope`, and the domain repository translates UI-level IDs and strings into database rows and `AppPayload` values.

The root app owns navigation and call-window behavior. Feature modules own feature-specific state. Domain code coordinates features and runtime services. Core modules implement reusable storage, protocol, routing, and Bluetooth behavior. This boundary makes a screen easier to change without embedding radio or SQL work in composables.

### Feature 1: Mesh startup and peer discovery

**What the user sees:** Mesh controls, Bluetooth/permission status, profile, cached peers, live peers, and diagnostics.

**Function path:**

1. [`MeshScreen`](../feature/mesh/src/main/java/com/jss/bitchat/feature/mesh/MeshScreen.kt) collects `MeshViewModel.uiState`. The Start/Stop button calls `MeshViewModel.startMesh()` or `stopMesh()`.
2. [`MeshViewModel.startMesh()`](../feature/mesh/src/main/java/com/jss/bitchat/feature/mesh/MeshViewModel.kt) checks `missingPermissions()` and requests any runtime permissions before launching the session. Bluetooth-off and Android 8–11 location-service cases are represented as state for UI actions.
3. [`MeshSessionController.start()`](../core/domain/src/main/java/com/jss/bitchat/core/domain/service/MeshSessionController.kt) serializes startup with a `Mutex`, evaluates `BleCapabilities`, loads the local `PeerId`, creates `BleMeshEngine`, and updates `MeshSessionState`.
4. [`MeshServiceLauncher`](../core/domain/src/main/java/com/jss/bitchat/core/domain/service/MeshServiceLauncher.kt) bridges the domain module to the Android app service without making the domain depend on `:app`. [`MeshForegroundService`](../app/src/main/java/com/jss/bitchat/service/MeshForegroundService.kt) owns the foreground notification and service lifecycle.
5. [`BleMeshEngine`](../core/bluetooth/src/main/java/com/jss/bitchat/core/bluetooth/BleMeshEngine.kt) starts BLE scanning/advertising and owns the connection manager. [`BleConnectionManager`](../core/bluetooth/src/main/java/com/jss/bitchat/core/bluetooth/BleConnectionManager.kt) discovers the service, negotiates MTU, enables notifications, and runs the [`BleHandshake`](../core/bluetooth/src/main/java/com/jss/bitchat/core/bluetooth/BleHandshake.kt).
6. `LinkEvent.Connected` means the app-level link is ready; the repository upserts peer state through [`PeerDao`](../core/database/src/main/java/com/jss/bitchat/core/database/dao/PeerDao.kt). When Mesh stops, the repository marks peers offline. Cached peer rows remain visible but do not mean a connection is available.

**State transitions:** `Stopped → Starting → Running`; permission, Bluetooth, Location Services, hardware, or GATT failures are represented by explicit non-running states. The UI should not call a cached peer live until a ready link exists.

### Feature 2: Chats, groups, local persistence, and delivery states

**Direct chat steps:**

1. [`ChatScreen`](../feature/chat/src/main/java/com/jss/bitchat/feature/chat/ChatScreen.kt) handles conversation selection, filters, composer input, and send-button clicks.
2. [`ChatViewModel`](../feature/chat/src/main/java/com/jss/bitchat/feature/chat/ChatViewModel.kt) combines repository conversations/messages with the selected thread, search query, and filter into `ChatUiState`. Its `sendMessage()` trims/dispatches the current composer text; `selectConversation()` changes which DAO Flow is observed.
3. [`CampusMeshRepository.sendMessage()`](../core/domain/src/main/java/com/jss/bitchat/core/domain/repository/CampusMeshRepository.kt) rejects blank text, loads the conversation/profile/local peer ID, and creates a client message ID. It chooses `DirectText` when `conversation.peerId` is set, or `GroupText` when `conversation.isGroup` is true.
4. [`AppPayloadCodec.encode()`](../core/protocol/src/main/java/com/jss/bitchat/core/protocol/AppPayloadCodec.kt) serializes the typed payload and checks the 4020-byte logical-payload maximum. Oversize text returns an error before the send.
5. The repository calls [`MeshSessionController.sendDirect()` or `sendBroadcast()`](../core/domain/src/main/java/com/jss/bitchat/core/domain/service/MeshSessionController.kt). It writes the local `MessageEntity` and updates the conversation preview so the local thread is immediately visible.
6. Mesh events update status. A local queue or relay does not prove destination receipt. A destination `EndToEndAckReceived` is what allows the sender's delivery state to become `DELIVERED`; a failed delivery event can mark it `FAILED` without downgrading an already delivered row.

**Group chat:** [`createGroupConversation()`](../core/domain/src/main/java/com/jss/bitchat/core/domain/repository/CampusMeshRepository.kt) creates a local conversation with `isGroup=true` and no single `peerId`. `sendMessage()` then encodes `GroupText` with `roomId` and `roomName` and sends it as a mesh broadcast. The group channel is a local app grouping identifier; it is not a server-managed membership list.

**Receiving a message and updating delivery state:**

1. On Phone A, `ChatScreen` calls `ChatViewModel.sendMessage(body)`. The ViewModel reads the selected conversation ID and launches `CampusMeshRepository.sendMessage()`.
2. The repository trims text, rejects empty input or a missing conversation, reads the profile and local peer ID, assigns a `clientMessageId`, chooses `DirectText` or `GroupText`, and calls `AppPayloadCodec.encode()` to enforce the packet budget.
3. Direct chat calls `MeshSessionController.sendDirect(destinationPeerId, payload)`; groups call `sendBroadcast(payload)`. The repository upserts the outgoing `MessageEntity` and `ConversationEntity` locally with `QUEUED` or `RELAYED` as applicable. `QUEUED` does not promise automatic replay after mesh startup.
4. On Phone B, `CampusMeshRepository`'s event collector receives `MeshEvent.MessageDelivered` and `handleInboundPayload()` decodes the packet. `DirectText` creates/updates the sender's direct conversation, upserts an incoming delivered message, increments unread count unless that conversation is active, and records a popup/notification alert. `GroupText` performs the corresponding update keyed by the payload's `roomId`.
5. The mesh/router ACK path sends a destination end-to-end ACK back through available peers. On Phone A, `MeshEvent.EndToEndAckReceived` updates the matching outgoing row to `DELIVERED`. `PacketRelayed` can move a queued row to `RELAYED`; `MessageDeliveryFailed` marks a non-delivered row `FAILED` and releases any file ACK waiter for that message ID.
6. Room DAO `Flow`s emit the updated rows to `ChatViewModel.uiState`; `ChatScreen` redraws the conversation and status without polling. See [`CampusMeshRepository` event collector and inbound handler](../core/domain/src/main/java/com/jss/bitchat/core/domain/repository/CampusMeshRepository.kt), [`MeshEvent`](../core/mesh/src/main/java/com/jss/bitchat/core/mesh/MeshEvents.kt), and [`MessageDao`](../core/database/src/main/java/com/jss/bitchat/core/database/dao/MessageDao.kt).

An end-to-end ACK means the destination mesh node received the message packet. It does not mean that a human read it. There is no application-layer payload encryption or user authentication in this implementation.

**Offline behavior:** If the mesh engine is stopped, `sendDirect()` has no engine and returns `null`; the message is stored as `QUEUED` with an explanatory relay note. There is no durable outbound replay worker for queued chat messages today. Before a live demo, start Mesh and confirm a peer is ready before claiming a queued message will transmit later.

### Feature 3: Broadcasts

**Two UI entry points:** The campaign icon in the [`GradientHeroBanner`](../feature/announcements/src/main/java/com/jss/bitchat/feature/announcements/AnnouncementsScreen.kt) and the bottom-right `FloatingActionButton` both call `AnnouncementsViewModel.openCreateDialog()`. They intentionally share one callback and one composer.

**Publishing path:**

1. The composer stores draft values in Compose state. The Publish button is enabled only when title and body are nonblank.
2. [`AnnouncementsViewModel.publish()`](../feature/announcements/src/main/java/com/jss/bitchat/feature/announcements/AnnouncementsViewModel.kt) launches `repository.publishAnnouncement(tag, title, body, featured)`.
3. [`publishAnnouncement()`](../core/domain/src/main/java/com/jss/bitchat/core/domain/repository/CampusMeshRepository.kt) trims and validates title/body; reads profile and peer ID; generates an announcement ID; constructs `AppPayload.AnnouncementBroadcast`; and encodes once to enforce packet size.
4. It upserts an [`AnnouncementEntity`](../core/database/src/main/java/com/jss/bitchat/core/database/entity/AnnouncementEntity.kt) through [`AnnouncementDao`](../core/database/src/main/java/com/jss/bitchat/core/database/dao/AnnouncementDao.kt), then calls `MeshSessionController.sendBroadcast()`.
5. A remote phone decodes the typed payload and upserts the announcement into its own Room feed. UI filtering by category is local and does not change the packet.

**Mesh-off behavior:** The screen shows a warning when Mesh is off. The local announcement is still saved on this phone, but `sendBroadcast()` cannot transmit without an active engine. There is no per-recipient broadcast receipt. Start Mesh before a demo and do not treat local feed presence as confirmation that peers received the notice.

### Feature 4: Study notes

**Read path:** [`NotesScreen`](../feature/notes/src/main/java/com/jss/bitchat/feature/notes/NotesScreen.kt) collects the note list, category, and selected note. Tapping a card calls `NotesViewModel.openNote(note)`; the detail dialog can copy the title and note body to the Android clipboard.

**Create/share path:**

1. Header add action calls [`NotesViewModel.openCreateDialog()`](../feature/notes/src/main/java/com/jss/bitchat/feature/notes/NotesViewModel.kt).
2. The form captures category, title, description, and content; `publishNote()` launches repository work.
3. [`CampusMeshRepository.publishSharedNote()`](../core/domain/src/main/java/com/jss/bitchat/core/domain/repository/CampusMeshRepository.kt) validates title/body, derives a short description if needed, calculates UTF-8 byte size, generates an ID, and creates `AppPayload.SharedNoteBroadcast`.
4. The repository upserts [`SharedNoteEntity`](../core/database/src/main/java/com/jss/bitchat/core/database/entity/SharedNoteEntity.kt) through [`SharedNoteDao`](../core/database/src/main/java/com/jss/bitchat/core/database/dao/SharedNoteDao.kt), then attempts a mesh broadcast. Incoming notes use the same DAO, so they remain readable offline on the receiving phone.

**Mesh-off behavior:** A note remains useful locally because it is intentionally cached. When Mesh is off, the UI warns that peers will not receive the note; the current implementation does not keep a separate outbound note queue.

### Feature 5: Files and consent handshake

**UI gating:** [`FilesScreen`](../feature/files/src/main/java/com/jss/bitchat/feature/files/FilesScreen.kt) exposes Android `OpenDocument` only when a peer is selected, Mesh is running, and that peer is live. The UI explains the 64 KiB cap and that offline sends are not queued. [`FilesViewModel.sendPickedFile()`](../feature/files/src/main/java/com/jss/bitchat/feature/files/FilesViewModel.kt) rechecks Mesh and live-peer state before reading the URI, then reads at most `MAX_INLINE_BLE_FILE_BYTES + 1` bytes so oversized files can be rejected without loading an arbitrary file size.

**Offer/accept/chunk sequence:**

```mermaid
sequenceDiagram
    actor Sender
    participant SenderRepo as Sender CampusMeshRepository
    participant SenderDB as Sender file_transfers row
    participant ReceiverRepo as Receiver CampusMeshRepository
    participant ReceiverUI as FilesScreen
    participant ReceiverDB as Receiver Room + filesDir

    Sender->>SenderRepo: sendFileToPeer(livePeer, bytes)
    SenderRepo->>SenderDB: Create WAITING outgoing transfer
    SenderRepo->>ReceiverRepo: FileOffer (mesh direct packet)
    ReceiverRepo->>ReceiverDB: Save incoming WAITING offer
    ReceiverRepo->>ReceiverUI: StateFlow shows Accept / Decline
    ReceiverUI->>ReceiverRepo: acceptTransfer(id)
    ReceiverRepo->>ReceiverDB: Set TRANSFERRING
    ReceiverRepo->>SenderRepo: FileTransferDecision(accepted=true)
    SenderRepo->>SenderRepo: Complete pending decision Deferred
    loop Each 1536-byte source slice
        SenderRepo->>ReceiverRepo: Base64 FileChunk
        ReceiverRepo->>ReceiverDB: Buffer chunk and update progress
        ReceiverRepo->>SenderRepo: Network end-to-end ACK
    end
    ReceiverRepo->>ReceiverDB: Assemble file under filesDir/received
    ReceiverRepo->>SenderRepo: FileTransferDecision(completed=true)
```

**Implementation details:**

1. [`sendFileToPeer()`](../core/domain/src/main/java/com/jss/bitchat/core/domain/repository/CampusMeshRepository.kt) rejects a stopped mesh, non-live target, and source larger than 64 KiB. It creates a `WAITING` outgoing row and registers a `CompletableDeferred<Boolean>` keyed by transfer ID before sending the offer. Registering first prevents a fast Accept response from racing ahead of waiter setup.
2. [`sendDirectAndAwaitAck()`](../core/domain/src/main/java/com/jss/bitchat/core/domain/repository/CampusMeshRepository.kt) tracks the mesh message ID and waits up to 12 seconds for a destination network ACK. The FileOffer delivery ACK means the offer packet arrived; it is not the user's consent.
3. Receiver handling of `AppPayload.FileOffer` upserts an incoming row with `WAITING`. The Files UI displays Accept/Decline. `acceptTransfer()` changes that row to `TRANSFERRING`, sends `FileTransferDecision(accepted=true)`, and attempts assembly in case chunks arrived early. `declineTransfer()` marks `DECLINED`, drops buffered chunks, and sends the negative decision.
4. On sender receipt of `FileTransferDecision`, the repository completes the pending deferred. Only `accepted=true` starts chunk sending. Decline marks the outgoing row `DECLINED`; no response within 60 seconds marks it `FAILED` and no chunks are sent.
5. The sender Base64 encodes each 1536-byte slice and waits for a direct end-to-end packet ACK before sending the next one. A packet failure stops the loop and marks the transfer `FAILED`.
6. The receiver validates chunk index/count and Base64, buffers by transfer ID and chunk index, and can assemble out-of-order chunks. Once all chunks exist after consent, it sanitizes the filename, writes the bytes to private `filesDir/received/`, updates the row to `COMPLETED`, and notifies the sender.

The transfer's binary data is not stored in Room. Received bytes live in the app-private directory; the row stores a path and metadata. If the app process dies mid-transfer, the in-memory chunk map is lost; a resumable transfer protocol is not implemented.

### Feature 6: Voice calls

#### Outgoing call: from tapping the handset to remote ringing

1. The call icon is rendered in [`MeshScreen.PeerCard`](../feature/mesh/src/main/java/com/jss/bitchat/feature/mesh/MeshScreen.kt) or the direct conversation UI in [`ChatScreen`](../feature/chat/src/main/java/com/jss/bitchat/feature/chat/ChatScreen.kt). A group conversation intentionally has no call target.
2. The screen checks `peer.isOnline`. A cached peer takes the unavailable path below. For an online peer, Android `RECORD_AUDIO` permission is requested before the ViewModel call; the user can answer/decline later from the app call surface.
3. [`MeshViewModel.startCall()`](../feature/mesh/src/main/java/com/jss/bitchat/feature/mesh/MeshViewModel.kt) or [`ChatViewModel.startCall()`](../feature/chat/src/main/java/com/jss/bitchat/feature/chat/ChatViewModel.kt) launches `voiceCallManager.startCall(peer)` in `viewModelScope`.
4. [`VoiceCallManager.startCall()`](../core/domain/src/main/java/com/jss/bitchat/core/domain/voice/VoiceCallManager.kt) prevents a second simultaneous call. It reads the local profile, creates a random call ID, asks [`MeshSessionController.openCallAudioServer()`](../core/domain/src/main/java/com/jss/bitchat/core/domain/service/MeshSessionController.kt) for a Bluetooth L2CAP server/PSM, creates `ActiveCallSession(OUTGOING_RINGING)`, starts an outgoing ringtone, and sends `AppPayload.CallSignal(INVITE)` using `sendDirect(PeerId, payload)`.
5. A `null` send result means the mesh engine is unavailable, so the manager ends the call with a “Mesh is not running” state. Otherwise a 30-second ring timeout is scheduled. The network `MessageDelivered` event at the destination is what lets its call manager process the invite; a sender-side local save is not remote ringing.

#### Incoming call: packet to ringing screen

1. [`VoiceCallManager`](../core/domain/src/main/java/com/jss/bitchat/core/domain/voice/VoiceCallManager.kt) collects `MeshSessionController.meshEvents`. On `MeshEvent.MessageDelivered`, it decodes the packet with `AppPayloadCodec`; `CallSignal` dispatches to `handleSignal(source, signal)`.
2. For `INVITE`, if another call is active the receiver sends `BUSY`. Otherwise it saves the caller's L2CAP PSM and publishes an in-memory `ActiveCallSession(INCOMING_RINGING)` to `activeCall: StateFlow`.
3. It invokes [`MeshAlertNotifier.showIncomingCall()`](../app/src/main/java/com/jss/bitchat/service/MeshAlertNotifier.kt), starts [`BluetoothVoiceSession.startRingingTone(incoming=true)`](../core/domain/src/main/java/com/jss/bitchat/core/domain/voice/BluetoothVoiceSession.kt) using Android's ringtone service, and starts a 30-second timeout. The same StateFlow is observed by [`AppShellViewModel`](../app/src/main/java/com/jss/bitchat/AppShellViewModel.kt) and [`MainActivity`](../app/src/main/java/com/jss/bitchat/MainActivity.kt), which displays the full-screen call UI while the app is open.
4. For a background or locked phone, `MeshAlertNotifier` posts a high-priority `CATEGORY_CALL` notification and attempts a full-screen intent. Tapping its intent returns to `MainActivity`; window flags request screen-on/show-when-locked while an incoming call is active. Android 14+ special access, notification permission/channel settings, and vendor battery policy can prevent full-screen display, in which case the regular notification remains the fallback.

#### Answer, audio transport, and hangup

1. The Answer button in `AppCallDialog` checks `RECORD_AUDIO`; if missing it requests permission and resumes answer after the result. The button calls `AppShellViewModel.answerCall()` → `VoiceCallManager.answerCall()`.
2. The receiver sends `CallSignal(ACCEPT)`, changes the state to `CONNECTING_AUDIO`, creates `BluetoothVoiceSession`, and starts audio. It attempts `MeshSessionController.connectCallAudioClient(peerId, callerPsm)` when the caller supplied a usable PSM. The caller has already opened an L2CAP server and accepts the socket in its `l2capAcceptJob`.
3. When the caller's manager decodes the matching `ACCEPT`, `handleSignal()` calls `currentCallAudioStart()`, starts its local audio session, and moves the UI to `ACTIVE`. The call state and displayed transport mode are in memory; there is no call-history Room table.
4. [`BluetoothVoiceSession`](../core/domain/src/main/java/com/jss/bitchat/core/domain/voice/BluetoothVoiceSession.kt) reads microphone PCM using `AudioRecord`, compresses frames with [`AdpcmVoiceCodec`](../core/protocol/src/main/java/com/jss/bitchat/core/protocol/AdpcmVoiceCodec.kt), and plays received PCM with `AudioTrack`. `L2CAP_HD` uses a framed direct Bluetooth socket. If no L2CAP socket is attached, the session queues `CallAudioFrame` data through `MeshSessionController.sendControl()` and receives frames through the same mesh event stream. This GATT fallback may relay between mesh peers; L2CAP audio itself is a direct adjacent-device link and cannot multi-hop.
5. Mute updates the session's capture behavior; speaker toggles `AudioManager` routing. Decline sends `DECLINE`; End sends `HANGUP`. `endCall()` stops ringtone/audio jobs, dismisses the incoming notification when appropriate, closes sockets, changes the StateFlow to `ENDED`, and clears the terminal UI after a short delay. A 30-second timeout sends `HANGUP` and shows “No answer.”

```mermaid
sequenceDiagram
    actor Caller
    participant UIA as MeshScreen or ChatScreen
    participant VMA as Feature ViewModel
    participant CMA as VoiceCallManager A
    participant MeshA as MeshSessionController A
    participant MeshB as MeshSessionController B
    participant CMB as VoiceCallManager B
    participant Notify as Android call notification
    participant UIB as MainActivity call UI
    participant AudioA as BluetoothVoiceSession A
    participant AudioB as BluetoothVoiceSession B

    Caller->>UIA: Tap call icon for live peer
    UIA->>UIA: Check RECORD_AUDIO permission
    UIA->>VMA: startCall(peer)
    VMA->>CMA: launch startCall(peer)
    CMA->>CMA: Create call ID and L2CAP server/PSM
    CMA->>MeshA: sendDirect(CallSignal INVITE)
    MeshA-->>MeshB: BLE mesh delivers invite packet
    MeshB-->>CMB: MessageDelivered event
    CMB->>CMB: Decode, create INCOMING_RINGING state
    CMB->>Notify: Post call notification / full-screen intent
    CMB->>AudioB: Start Android ringtone
    CMB-->>UIB: activeCall StateFlow emits incoming session
    UIB->>CMB: answerCall()
    CMB->>MeshB: sendDirect(CallSignal ACCEPT)
    CMB->>AudioB: Start microphone and playback
    CMB->>MeshB: Connect L2CAP client to caller PSM
    MeshB-->>MeshA: BLE mesh delivers ACCEPT packet
    MeshA-->>CMA: MessageDelivered event
    CMA->>AudioA: Start microphone and playback
    AudioA->>AudioB: Send voice frames by L2CAP or GATT fallback
    AudioB-->>AudioA: Return voice frames over the selected transport
    Caller->>UIA: Tap End call
    UIA->>CMA: hangUp()
    CMA->>MeshA: sendDirect(CallSignal HANGUP)
    CMA->>AudioA: Stop jobs and close socket
    MeshA-->>MeshB: BLE mesh delivers HANGUP
    MeshB-->>CMB: MessageDelivered event and endCall()
    CMB->>AudioB: Stop jobs and close socket
```

#### No range and failure behavior

If `CampusPeer.isOnline` is false, `VoiceCallManager.startCall()` does not send an INVITE. It creates an `ENDED` call with an offline/range explanation; `MainActivity.AppCallDialog` recognizes that state and displays **Peer unavailable** plus **Move closer and wait for this peer to reconnect** for eight seconds. This is the expected path for a cached peer, not proof that a remote handset rang. A peer can also drop after the screen's online check; in that case invite ACK timeout, BLE disconnect, permission denial, Android audio initialization, or L2CAP setup can interrupt setup. GATT audio is the fallback when no L2CAP socket is present, but needs a valid running mesh route. The UI's `ACTIVE` state indicates the call managers accepted the call; it is not an acoustic loopback test or proof that both microphones/speakers are physically working.

### In-app architecture overview versus GitHub diagrams

The **JSS BitChat Hub → Design** tab is a Compose explainer for a short live presentation; it does not execute Mermaid. The full Mermaid HLD, sequence, user-flow, call, file-transfer, and ER diagrams live in this Markdown document and [ARCHITECTURE.md](../ARCHITECTURE.md), where GitHub renders them. The Hub links to the source docs so reviewers can open the detailed implementation from the phone.

## Clickable code-flow index

Each entry expands to the current source files and APIs for that flow. The call chain is shown from the screen action down through the domain and transport layers; read the links in order.

<details>
<summary>App shell and dependency layers</summary>

1. App entry point and tabs: [`BitChatApplication.kt`](../app/src/main/java/com/jss/bitchat/BitChatApplication.kt) → [`MainActivity.kt`](../app/src/main/java/com/jss/bitchat/MainActivity.kt) (`JSSBitChatApp`, `BitChatTab`).
2. App-level profile, mesh, alert, and call state: [`AppShellViewModel.kt`](../app/src/main/java/com/jss/bitchat/AppShellViewModel.kt).
3. Feature-specific state: each `feature/*` ViewModel linked below; screens collect its `StateFlow`.
4. Use-case and data orchestration: [`CampusMeshRepository.kt`](../core/domain/src/main/java/com/jss/bitchat/core/domain/repository/CampusMeshRepository.kt) and [`MeshSessionController.kt`](../core/domain/src/main/java/com/jss/bitchat/core/domain/service/MeshSessionController.kt).
5. Storage: Room entities and DAOs in [`core/database`](../core/database/src/main/java/com/jss/bitchat/core/database/); install identity and editable profile use [`DataStoreLocalIdentityStore.kt`](../core/database/src/main/java/com/jss/bitchat/core/database/DataStoreLocalIdentityStore.kt) and [`UserProfileStore.kt`](../core/database/src/main/java/com/jss/bitchat/core/database/UserProfileStore.kt).
6. Transport and protocol: [`BleMeshEngine.kt`](../core/bluetooth/src/main/java/com/jss/bitchat/core/bluetooth/BleMeshEngine.kt), [`MeshRouter.kt`](../core/mesh/src/main/java/com/jss/bitchat/core/mesh/MeshRouter.kt), [`MeshPacket.kt`](../core/protocol/src/main/java/com/jss/bitchat/core/protocol/MeshPacket.kt), [`PacketCodec.kt`](../core/protocol/src/main/java/com/jss/bitchat/core/protocol/PacketCodec.kt), and [`AppPayload.kt`](../core/protocol/src/main/java/com/jss/bitchat/core/protocol/AppPayload.kt).

</details>

<details>
<summary>Chats — direct messages and group channels</summary>

**UI → state → domain → database/network**

[`ChatScreen.kt`](../feature/chat/src/main/java/com/jss/bitchat/feature/chat/ChatScreen.kt) (`sendMessage`, conversation selection) → [`ChatViewModel.kt`](../feature/chat/src/main/java/com/jss/bitchat/feature/chat/ChatViewModel.kt) (`sendMessage`, `createGroup`) → [`CampusMeshRepository.sendMessage()`](../core/domain/src/main/java/com/jss/bitchat/core/domain/repository/CampusMeshRepository.kt) → [`MessageDao.kt`](../core/database/src/main/java/com/jss/bitchat/core/database/dao/MessageDao.kt) / [`ConversationDao.kt`](../core/database/src/main/java/com/jss/bitchat/core/database/dao/ConversationDao.kt) and [`AppPayload.DirectText` / `GroupText`](../core/protocol/src/main/java/com/jss/bitchat/core/protocol/AppPayload.kt) → [`MeshSessionController.sendDirect()` / `sendBroadcast()`](../core/domain/src/main/java/com/jss/bitchat/core/domain/service/MeshSessionController.kt) → [`MeshRouter.kt`](../core/mesh/src/main/java/com/jss/bitchat/core/mesh/MeshRouter.kt).

Direct messages are addressed to a peer and update delivery state as network events arrive. Group messages are broadcast packets. Neither path implements application-layer encryption today.

</details>

<details>
<summary>Broadcasts — top banner and bottom floating action</summary>

**UI → state → domain → Room + mesh broadcast**

[`AnnouncementsScreen.kt`](../feature/announcements/src/main/java/com/jss/bitchat/feature/announcements/AnnouncementsScreen.kt) (top and floating actions both call `openCreateDialog`) → [`AnnouncementsViewModel.kt`](../feature/announcements/src/main/java/com/jss/bitchat/feature/announcements/AnnouncementsViewModel.kt) (`publish`) → [`CampusMeshRepository.publishAnnouncement()`](../core/domain/src/main/java/com/jss/bitchat/core/domain/repository/CampusMeshRepository.kt) → [`AnnouncementDao.kt`](../core/database/src/main/java/com/jss/bitchat/core/database/dao/AnnouncementDao.kt) / [`AnnouncementEntity.kt`](../core/database/src/main/java/com/jss/bitchat/core/database/entity/AnnouncementEntity.kt) + [`AppPayload.AnnouncementBroadcast`](../core/protocol/src/main/java/com/jss/bitchat/core/protocol/AppPayload.kt) → [`MeshSessionController.sendBroadcast()`](../core/domain/src/main/java/com/jss/bitchat/core/domain/service/MeshSessionController.kt).

The authoring form requires a headline and body. A successful local save is not an end-to-end receipt from any recipient.

</details>

<details>
<summary>Notes — local cache and mesh share</summary>

[`NotesScreen.kt`](../feature/notes/src/main/java/com/jss/bitchat/feature/notes/NotesScreen.kt) (create/read/copy) → [`NotesViewModel.kt`](../feature/notes/src/main/java/com/jss/bitchat/feature/notes/NotesViewModel.kt) (`publishNote`, `openNote`) → [`CampusMeshRepository.publishSharedNote()`](../core/domain/src/main/java/com/jss/bitchat/core/domain/repository/CampusMeshRepository.kt) → [`SharedNoteDao.kt`](../core/database/src/main/java/com/jss/bitchat/core/database/dao/SharedNoteDao.kt) / [`SharedNoteEntity.kt`](../core/database/src/main/java/com/jss/bitchat/core/database/entity/SharedNoteEntity.kt) + [`AppPayload.SharedNoteBroadcast`](../core/protocol/src/main/java/com/jss/bitchat/core/protocol/AppPayload.kt) → [`MeshSessionController.sendBroadcast()`](../core/domain/src/main/java/com/jss/bitchat/core/domain/service/MeshSessionController.kt).

Notes are saved on the authoring device and on receiving devices for offline reading. Sharing requires an active mesh route.

</details>

<details>
<summary>Files — picker, offer, chunks, reassembly</summary>

[`FilesScreen.kt`](../feature/files/src/main/java/com/jss/bitchat/feature/files/FilesScreen.kt) (Android `OpenDocument`, peer choice, receive actions) → [`FilesViewModel.kt`](../feature/files/src/main/java/com/jss/bitchat/feature/files/FilesViewModel.kt) (`sendPickedFile`, `acceptTransfer`, `declineTransfer`) → [`CampusMeshRepository.sendFileToPeer()`](../core/domain/src/main/java/com/jss/bitchat/core/domain/repository/CampusMeshRepository.kt) → [`FileTransferDao.kt`](../core/database/src/main/java/com/jss/bitchat/core/database/dao/FileTransferDao.kt) + [`AppPayload.FileOffer` / `FileChunk` / `FileTransferDecision`](../core/protocol/src/main/java/com/jss/bitchat/core/protocol/AppPayload.kt) → [`AppPayloadCodec.kt`](../core/protocol/src/main/java/com/jss/bitchat/core/protocol/AppPayloadCodec.kt) → mesh direct send and per-packet ACK handling → private received-file assembly in `CampusMeshRepository`.

The sender waits for ACKs while Mesh is running. The picker and ViewModel reject a stopped mesh or offline peer before reading the URI; the repository repeats those checks. Offline file sends are not queued and file bytes are not retained for automatic later resumption.

</details>

<details>
<summary>Mesh — permissions, foreground service, BLE and peer state</summary>

[`MeshScreen.kt`](../feature/mesh/src/main/java/com/jss/bitchat/feature/mesh/MeshScreen.kt) → [`MeshViewModel.kt`](../feature/mesh/src/main/java/com/jss/bitchat/feature/mesh/MeshViewModel.kt) (`startMesh`, `stopMesh`) → [`MeshSessionController.kt`](../core/domain/src/main/java/com/jss/bitchat/core/domain/service/MeshSessionController.kt) (preconditions/session state) → [`MeshForegroundService.kt`](../app/src/main/java/com/jss/bitchat/service/MeshForegroundService.kt) → [`BleMeshEngine.kt`](../core/bluetooth/src/main/java/com/jss/bitchat/core/bluetooth/BleMeshEngine.kt) / GATT connection manager and framing → router link events → repository → [`PeerDao.kt`](../core/database/src/main/java/com/jss/bitchat/core/database/dao/PeerDao.kt) → peer list `StateFlow`.

The link becomes READY only after the app-level BLE handshake succeeds; a remembered peer is not necessarily connected.

</details>

<details>
<summary>Voice calls — call signal, ringtone, lock screen and audio</summary>

[`MeshScreen.kt`](../feature/mesh/src/main/java/com/jss/bitchat/feature/mesh/MeshScreen.kt) or [`ChatScreen.kt`](../feature/chat/src/main/java/com/jss/bitchat/feature/chat/ChatScreen.kt) (call action) → feature ViewModel `startCall()` → [`VoiceCallManager.kt`](../core/domain/src/main/java/com/jss/bitchat/core/domain/voice/VoiceCallManager.kt) → [`AppPayload.CallSignal`](../core/protocol/src/main/java/com/jss/bitchat/core/protocol/AppPayload.kt) sent through `MeshSessionController`.

For incoming calls, `VoiceCallManager` updates active-call state, starts [`BluetoothVoiceSession.startRingingTone()`](../core/domain/src/main/java/com/jss/bitchat/core/domain/voice/BluetoothVoiceSession.kt), and invokes [`MeshAlertNotifier.showIncomingCall()`](../app/src/main/java/com/jss/bitchat/service/MeshAlertNotifier.kt). `MainActivity` handles Answer/Decline and screen-on/lock-screen flags. After Answer, [`BluetoothVoiceSession.kt`](../core/domain/src/main/java/com/jss/bitchat/core/domain/voice/BluetoothVoiceSession.kt) manages microphone/playback and direct L2CAP or GATT audio.

</details>

<details>
<summary>Database — entities, queries and persistence configuration</summary>

[`BitChatDatabase.kt`](../core/database/src/main/java/com/jss/bitchat/core/database/BitChatDatabase.kt) declares six Room entities. [`DatabaseModule.kt`](../core/database/src/main/java/com/jss/bitchat/core/database/di/DatabaseModule.kt) creates `jss_bitchat.db`, configures the current destructive fallback migration behavior, and provides DAOs. Entity links: [`PeerEntity`](../core/database/src/main/java/com/jss/bitchat/core/database/entity/PeerEntity.kt), [`ConversationEntity`](../core/database/src/main/java/com/jss/bitchat/core/database/entity/ConversationEntity.kt), [`MessageEntity`](../core/database/src/main/java/com/jss/bitchat/core/database/entity/MessageEntity.kt), [`AnnouncementEntity`](../core/database/src/main/java/com/jss/bitchat/core/database/entity/AnnouncementEntity.kt), [`SharedNoteEntity`](../core/database/src/main/java/com/jss/bitchat/core/database/entity/SharedNoteEntity.kt), [`FileTransferEntity`](../core/database/src/main/java/com/jss/bitchat/core/database/entity/FileTransferEntity.kt).

These entities store logical ID references and currently declare no Room foreign keys. The random peer ID and user-editable profile use separate Preferences DataStore instances.

</details>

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
