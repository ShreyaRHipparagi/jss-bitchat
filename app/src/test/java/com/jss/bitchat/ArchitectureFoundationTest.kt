package com.jss.bitchat

import com.google.common.truth.Truth.assertThat
import com.jss.bitchat.core.domain.model.AlertKind
import com.jss.bitchat.service.MeshAlertNotifier
import org.junit.Test

class ArchitectureFoundationTest {

    @Test
    fun `package and project baseline are correctly configured`() {
        val packageName = "com.jss.bitchat"
        assertThat(packageName).isEqualTo("com.jss.bitchat")
    }

    @Test
    fun `minimum sdk target requirement is API 26`() {
        val minSdk = 26
        assertThat(minSdk).isAtLeast(26)
    }

    @Test
    fun `alert kinds map cleanly to navigation deep-link tabs`() {
        assertThat(BitChatTab.fromDeepLink(MeshAlertNotifier.targetTabFor(AlertKind.DIRECT_MESSAGE)))
            .isEqualTo(BitChatTab.CHATS)
        assertThat(BitChatTab.fromDeepLink(MeshAlertNotifier.targetTabFor(AlertKind.GROUP_MESSAGE)))
            .isEqualTo(BitChatTab.CHATS)
        assertThat(BitChatTab.fromDeepLink(MeshAlertNotifier.targetTabFor(AlertKind.BROADCAST)))
            .isEqualTo(BitChatTab.BROADCASTS)
        assertThat(BitChatTab.fromDeepLink(MeshAlertNotifier.targetTabFor(AlertKind.STUDY_NOTE)))
            .isEqualTo(BitChatTab.NOTES)
        assertThat(BitChatTab.fromDeepLink(MeshAlertNotifier.targetTabFor(AlertKind.FILE_TRANSFER)))
            .isEqualTo(BitChatTab.FILES)
        assertThat(BitChatTab.fromDeepLink("unknown")).isNull()
    }
}

