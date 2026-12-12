package com.jss.bitchat.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderShared
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.jss.bitchat.core.database.LocalUserProfile
import com.jss.bitchat.core.domain.model.DatabaseInspectorSnapshot
import com.jss.bitchat.core.domain.service.MeshSessionState
import com.jss.bitchat.core.ui.components.CampusTagChip
import com.jss.bitchat.core.ui.components.GradientHeroBanner
import com.jss.bitchat.core.ui.components.PeerAvatar
import com.jss.bitchat.core.ui.components.SectionCard
import com.jss.bitchat.core.ui.components.formatByteSize
import com.jss.bitchat.core.ui.components.formatEpochTime
import com.jss.bitchat.core.ui.theme.BroadcastGradient
import com.jss.bitchat.core.ui.theme.CampusSecondary
import com.jss.bitchat.core.ui.theme.CampusTeal
import com.jss.bitchat.core.ui.theme.CampusViolet
import com.jss.bitchat.core.ui.theme.CampusWarmAccent
import com.jss.bitchat.core.ui.theme.LiveGreen
import com.jss.bitchat.core.ui.theme.MeshBrandGradient
import com.jss.bitchat.core.ui.theme.StudyNotesGradient

private enum class HubSection(val label: String) {
    FEATURES("Features"),
    ARCHITECTURE("Design"),
    TEAM("Team"),
    DATABASE("Room DB")
}

private enum class DbTableFilter(val label: String) {
    OVERVIEW("Summary"),
    PEERS("Peers"),
    CHATS("Chats"),
    MESSAGES("Messages"),
    BROADCASTS("Broadcasts"),
    NOTES("Notes"),
    FILES("Files")
}

@Composable
fun BrandFeaturesAndDbDialog(
    profile: LocalUserProfile,
    snapshot: DatabaseInspectorSnapshot,
    meshState: MeshSessionState,
    isBluetoothEnabled: Boolean,
    hasNotificationPermission: Boolean,
    onDismiss: () -> Unit,
    onOpenProfile: () -> Unit
) {
    var activeSection by rememberSaveable { mutableStateOf(HubSection.FEATURES) }
    var dbFilter by rememberSaveable { mutableStateOf(DbTableFilter.OVERVIEW) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.91f),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.background,
            tonalElevation = 6.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MeshBrandGradient),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Hub,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "JSS BitChat Hub",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Guide · Design · Team · DB",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    IconButton(onClick = {
                        onDismiss()
                        onOpenProfile()
                    }) {
                        Icon(Icons.Outlined.Person, contentDescription = "Open Profile")
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, contentDescription = "Close")
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    HubSection.entries.forEach { section ->
                        val isSelected = activeSection == section
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable { activeSection = section }
                                .padding(horizontal = 4.dp, vertical = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = section.label,
                                style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.5.sp),
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                when (activeSection) {
                    HubSection.FEATURES -> FeaturesTabContent(
                        profile = profile,
                        snapshot = snapshot,
                        meshState = meshState,
                        isBluetoothEnabled = isBluetoothEnabled,
                        hasNotificationPermission = hasNotificationPermission
                    )
                    HubSection.ARCHITECTURE -> ArchitectureTabContent()
                    HubSection.TEAM -> TeamOwnershipTabContent()
                    HubSection.DATABASE -> DatabaseInspectorTabContent(
                        snapshot = snapshot,
                        selectedFilter = dbFilter,
                        onSelectFilter = { dbFilter = it }
                    )
                }
            }
        }
    }
}

@Composable
private fun FeaturesTabContent(
    profile: LocalUserProfile,
    snapshot: DatabaseInspectorSnapshot,
    meshState: MeshSessionState,
    isBluetoothEnabled: Boolean,
    hasNotificationPermission: Boolean
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            GradientHeroBanner(
                brush = MeshBrandGradient,
                eyebrow = "JSSATE BENGALURU · OFFLINE CAMPUS CHAT",
                title = "What JSS BitChat Does",
                subtitle = "Chat, broadcast notices, share study notes, and send files over Bluetooth — with zero Wi-Fi or mobile data."
            )
        }

        item {
            SectionCard(accentColor = LiveGreen) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Live App Status", style = MaterialTheme.typography.titleMedium)
                        CampusTagChip(text = "${snapshot.onlinePeers} live peer")
                    }
                    DemoCheckLine("Your Name", "${profile.displayName} (${profile.role} · ${profile.department})")
                    DemoCheckLine(
                        "Bluetooth",
                        if (isBluetoothEnabled) "ON — Ready to connect" else "OFF — Enable in Mesh tab"
                    )
                    DemoCheckLine(
                        "Mesh Service",
                        when (meshState) {
                            is MeshSessionState.Running -> "Running (${meshState.readyPeers.size} connected)"
                            is MeshSessionState.Starting -> "Starting..."
                            else -> "Off — Tap Start Mesh on 2 phones"
                        }
                    )
                    DemoCheckLine(
                        "Offline DB",
                        "${snapshot.messageCount} msgs · ${snapshot.announcementCount} alerts · ${snapshot.sharedNoteCount} notes · ${snapshot.fileTransferCount} files"
                    )
                    DemoCheckLine(
                        "Popups & Bell",
                        if (hasNotificationPermission) "In-app popups + tray alerts ON" else "In-app popups ON (Tap Bell -> Allow for tray)"
                    )
                }
            }
        }

        item {
            SectionCard(accentColor = CampusSecondary) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("2-Minute Demo Walkthrough", style = MaterialTheme.typography.titleMedium)
                    DemoCheckLine("Step 1", "Open Mesh tab on both phones and tap Start Mesh.")
                    DemoCheckLine("Step 2", "Wait 2 seconds for green Mesh · 1 status and live peer card.")
                    DemoCheckLine("Step 3", "Send a Chat (Delivered ✓✓), Broadcast, Note, or File (Preview/Open).")
                    DemoCheckLine("Step 4", "Open Room DB tab here to show everything saved offline.")
                }
            }
        }

        item {
            FeatureHighlightCard(
                icon = Icons.Outlined.Bluetooth,
                accent = MaterialTheme.colorScheme.primary,
                title = "1. Chats & Group Rooms",
                tag = "Delivered ✓✓",
                description = "Chat privately with delivery confirmation ticks, or message department groups across nearby phones (up to 5 hops away)."
            )
        }
        item {
            FeatureHighlightCard(
                icon = Icons.Outlined.Campaign,
                accent = CampusViolet,
                title = "2. Campus Broadcasts",
                tag = "Multi-Hop",
                description = "Send Department, Academic, or Emergency announcements so every nearby student sees them offline."
            )
        }
        item {
            FeatureHighlightCard(
                icon = Icons.Outlined.Description,
                accent = CampusWarmAccent,
                title = "3. Shared Study Notes",
                tag = "Saved Offline",
                description = "Write and share quick subject summaries with one-tap Copy and offline local caching."
            )
        }
        item {
            FeatureHighlightCard(
                icon = Icons.Outlined.FolderShared,
                accent = CampusTeal,
                title = "4. Peer File Transfer",
                tag = "Up to 64 KB",
                description = "Send study documents piece-by-piece (1.5 KB chunks) with progress tracking, built-in Preview, and Open."
            )
        }
        item {
            FeatureHighlightCard(
                icon = Icons.Outlined.NotificationsActive,
                accent = LiveGreen,
                title = "5. Popups, Bell & Profile",
                tag = "Live Alerts",
                description = "Shows instant top popups when messages arrive, keeps an unread feed under the Bell icon, and syncs your profile live."
            )
        }
    }
}

@Composable
private fun ArchitectureTabContent() {
    val uriHandler = LocalUriHandler.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            GradientHeroBanner(
                brush = StudyNotesGradient,
                eyebrow = "IMPLEMENTATION GUIDE",
                title = "How BitChat Works",
                subtitle = "A short in-app map of the 12 Gradle modules. Open the linked GitHub guides for function-by-function flows and rendered Mermaid diagrams."
            )
        }

        item {
            SectionCard(accentColor = CampusSecondary) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "How the Layers Connect",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.fillMaxWidth()
                    )
                    ArchLayerBox("1. Android app + feature modules\nCompose screens collect ViewModel state and forward user actions", MaterialTheme.colorScheme.primaryContainer)
                    Icon(Icons.Outlined.ArrowDownward, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    ArchLayerBox("2. Domain (:core:domain)\nCoordinates use cases, Room writes, mesh session, and call state", CampusSecondary.copy(alpha = 0.14f))
                    Icon(Icons.Outlined.ArrowDownward, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    ArchLayerBox("3. Local data + shared design (:core:database, :core:ui)\nRoom/SQLite content, DataStore identity/profile, Material 3 components", CampusTeal.copy(alpha = 0.14f))
                    Icon(Icons.Outlined.ArrowDownward, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    ArchLayerBox("4. Network (:core:protocol, :core:mesh, :core:bluetooth)\nTyped packets, duplicate-aware routing, and BLE links to nearby peers", CampusViolet.copy(alpha = 0.14f))
                }
            }
        }

        item {
            SectionCard(accentColor = CampusWarmAccent) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("How One Message Travels", style = MaterialTheme.typography.titleMedium)
                    DemoCheckLine("1. UI action", "A screen calls its ViewModel; the ViewModel runs suspend work in viewModelScope.")
                    DemoCheckLine("2. Domain operation", "CampusMeshRepository validates input, creates a typed payload, and updates Room state.")
                    DemoCheckLine("3. Packet + transport", "The protocol encodes a mesh packet; BLE links frame and carry it between ready peers.")
                    DemoCheckLine("4. Remote state", "A receiving app decodes and stores the payload. Delivery state depends on ACKs, not a local save.")
                }
            }
        }

        item {
            FeatureHighlightCard(
                icon = Icons.Outlined.Layers,
                accent = MaterialTheme.colorScheme.primary,
                title = "12 Gradle Modules",
                tag = "Source-linked",
                description = ":app, six :core:* modules, and five :feature:* modules. Feature screens use domain APIs instead of accessing Room or Bluetooth directly."
            )
        }

        item {
            SectionCard(accentColor = CampusTeal) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Continue with the detailed guides", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "GitHub renders the Mermaid diagrams in these Markdown files. The implementation guide links each flow to its Kotlin source.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(onClick = {
                        uriHandler.openUri("https://github.com/ShreyaRHipparagi/jss-bitchat/blob/main/docs/IMPLEMENTATION_DESIGN.md")
                    }) { Text("Open detailed implementation guide") }
                    TextButton(onClick = {
                        uriHandler.openUri("https://github.com/ShreyaRHipparagi/jss-bitchat/blob/main/ARCHITECTURE.md")
                    }) { Text("Open HLD / LLD diagrams") }
                    TextButton(onClick = {
                        uriHandler.openUri("https://github.com/ShreyaRHipparagi/jss-bitchat/blob/main/README.md")
                    }) { Text("Open README and feature map") }
                }
            }
        }
    }
}

@Composable
private fun TeamOwnershipTabContent() {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            GradientHeroBanner(
                brush = BroadcastGradient,
                eyebrow = "DEPT. OF ISE · JSSATE BENGALURU",
                title = "Team & Who Built What",
                subtitle = "Clear breakdown of initial team parts vs. the complete Android redesign and production build by Shreya R Hipparagi."
            )
        }

        item {
            SectionCard(accentColor = LiveGreen) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        PeerAvatar(name = "Shreya R Hipparagi", isOnline = true, size = 46.dp)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Shreya R Hipparagi",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            CampusTagChip(text = "Project Lead · Dev")
                        }
                        Icon(Icons.Outlined.Verified, contentDescription = null, tint = LiveGreen)
                    }
                    Text(
                        text = "Newly Designed & Built by Shreya R Hipparagi:",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "• Designed the full 12-module Android architecture and clean UI navigation.\n" +
                            "• Built the offline BLE mesh engine (5-hop routing, Delivered ✓✓ receipts, and reliable 1.5 KB file transfer).\n" +
                            "• Built the on-device Room SQLite database (6 tables) so chats, notices, notes, and files work offline.\n" +
                            "• Added Notification Bell, Live Popups, My Profile sync, File Preview/Open, and this Hub.\n" +
                            "• Fixed Bluetooth-OFF handling, foreground service crashes, and verified with 135 unit tests + 2 real phones.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            TeamMemberCard(
                name = "Sanjay K",
                roleBadge = "Initial Networking",
                initialPart = "Uploaded the starter standalone Bluetooth prototype and draft notes.",
                integratedFix = "Upgraded by Shreya: Fixed Bluetooth OFF checks, Location handling, background service stability, and two-phone BLE connections."
            )
        }

        item {
            TeamMemberCard(
                name = "Shreya T",
                roleBadge = "Initial Web Mockup",
                initialPart = "Created an early static HTML/CSS/JS campus website design.",
                integratedFix = "Replaced by Shreya R Hipparagi: Built native Android Jetpack Compose screens connected directly to real Bluetooth and offline storage."
            )
        }

        item {
            TeamMemberCard(
                name = "Lohit U",
                roleBadge = "Web Server DB (DataBase-L)",
                initialPart = "Built a Node.js + PostgreSQL server API meant for the web mockup.",
                integratedFix = "Replaced by Shreya: Built an offline Android Room SQLite database (jss_bitchat.db) so the app works without internet or any server."
            )
        }
    }
}

@Composable
private fun TeamMemberCard(
    name: String,
    roleBadge: String,
    initialPart: String,
    integratedFix: String
) {
    SectionCard(accentColor = CampusSecondary) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PeerAvatar(name = name, isOnline = false, size = 38.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    CampusTagChip(text = roleBadge)
                }
            }
            Text(
                text = "Initial Part: $initialPart",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = integratedFix,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun DemoCheckLine(label: String, value: String) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            Icons.Outlined.CheckCircle,
            contentDescription = null,
            tint = LiveGreen,
            modifier = Modifier
                .size(16.dp)
                .padding(top = 2.dp)
        )
        Text(
            text = "$label: $value",
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
private fun FeatureHighlightCard(
    icon: ImageVector,
    accent: Color,
    title: String,
    tag: String,
    description: String
) {
    SectionCard(accentColor = accent) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                CampusTagChip(text = tag)
            }
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ArchLayerBox(label: String, containerColor: Color) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = containerColor
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DatabaseInspectorTabContent(
    snapshot: DatabaseInspectorSnapshot,
    selectedFilter: DbTableFilter,
    onSelectFilter: (DbTableFilter) -> Unit
) {
    val totalRows = snapshot.totalPeers +
        snapshot.conversationCount +
        snapshot.messageCount +
        snapshot.announcementCount +
        snapshot.sharedNoteCount +
        snapshot.fileTransferCount

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionCard(accentColor = CampusTeal) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = snapshot.dbName,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        CampusTagChip(text = "v${snapshot.schemaVersion} · $totalRows rows")
                    }
                    Text(
                        text = "Main DB: ${formatByteSize(snapshot.mainFileBytes)} · WAL: ${formatByteSize(snapshot.walFileBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (snapshot.dbPath.isNotBlank()) {
                        Text(
                            text = snapshot.dbPath,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                DbTableFilter.entries.forEach { item ->
                    FilterChip(
                        selected = selectedFilter == item,
                        onClick = { onSelectFilter(item) },
                        label = { Text(item.label) }
                    )
                }
            }
        }

        when (selectedFilter) {
            DbTableFilter.OVERVIEW -> {
                item {
                    DbCountRow("peers", "${snapshot.totalPeers} rows (${snapshot.onlinePeers} online)", LiveGreen)
                }
                item {
                    DbCountRow("conversations", "${snapshot.conversationCount} rows (${snapshot.unreadCount} unread)", MaterialTheme.colorScheme.primary)
                }
                item {
                    DbCountRow("messages", "${snapshot.messageCount} rows", CampusSecondary)
                }
                item {
                    DbCountRow("announcements", "${snapshot.announcementCount} rows", CampusViolet)
                }
                item {
                    DbCountRow("shared_notes", "${snapshot.sharedNoteCount} rows", CampusWarmAccent)
                }
                item {
                    DbCountRow("file_transfers", "${snapshot.fileTransferCount} rows (${snapshot.completedTransferCount} done)", CampusTeal)
                }
            }

            DbTableFilter.PEERS -> {
                items(snapshot.peers, key = { it.peerId }) { peer ->
                    DbRecordCard(
                        title = "${peer.displayName} (${peer.role})",
                        badge = if (peer.isOnline) "ONLINE" else "OFFLINE",
                        subtitle = "${peer.department} · ${peer.hopCount} hop"
                    )
                }
            }

            DbTableFilter.CHATS -> {
                items(snapshot.conversations, key = { it.id }) { conv ->
                    DbRecordCard(
                        title = conv.title,
                        badge = if (conv.isGroup) "GROUP" else "DIRECT",
                        subtitle = conv.lastMessagePreview
                    )
                }
            }

            DbTableFilter.MESSAGES -> {
                items(snapshot.recentMessages, key = { it.id }) { msg ->
                    DbRecordCard(
                        title = msg.senderName,
                        badge = msg.deliveryStatus.name,
                        subtitle = "${msg.body} (${formatEpochTime(msg.sentAtEpochMs)})"
                    )
                }
            }

            DbTableFilter.BROADCASTS -> {
                items(snapshot.announcements, key = { it.id }) { ann ->
                    DbRecordCard(
                        title = ann.title,
                        badge = ann.tag,
                        subtitle = "${ann.authorName}: ${ann.body}"
                    )
                }
            }

            DbTableFilter.NOTES -> {
                items(snapshot.sharedNotes, key = { it.id }) { note ->
                    DbRecordCard(
                        title = note.title,
                        badge = note.category,
                        subtitle = "${note.authorName} · ${formatByteSize(note.sizeBytes)}"
                    )
                }
            }

            DbTableFilter.FILES -> {
                items(snapshot.fileTransfers, key = { it.id }) { tx ->
                    DbRecordCard(
                        title = tx.fileName,
                        badge = tx.status.name,
                        subtitle = "${tx.peerName} · ${tx.receivedChunks}/${tx.totalChunks} chunks (${tx.progressPercent}%)"
                    )
                }
            }
        }
    }
}

@Composable
private fun DbCountRow(tableName: String, summary: String, accent: Color) {
    SectionCard(accentColor = accent) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = tableName,
                style = MaterialTheme.typography.titleSmall,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.width(8.dp))
            CampusTagChip(text = summary)
        }
    }
}

@Composable
private fun DbRecordCard(title: String, badge: String, subtitle: String) {
    SectionCard {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                CampusTagChip(text = badge)
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
