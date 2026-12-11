package com.jss.bitchat.core.domain

import com.google.common.truth.Truth.assertThat
import com.jss.bitchat.core.domain.model.DeliveryStatus
import com.jss.bitchat.core.domain.model.TransferDirection
import com.jss.bitchat.core.domain.model.TransferStatus
import com.jss.bitchat.core.domain.repository.CampusMeshRepository
import org.junit.Test

class CampusModelsTest {

    @Test
    fun `delivery status wire parsing maps known values and defaults safely`() {
        assertThat(DeliveryStatus.fromWire("QUEUED")).isEqualTo(DeliveryStatus.QUEUED)
        assertThat(DeliveryStatus.fromWire("RELAYED")).isEqualTo(DeliveryStatus.RELAYED)
        assertThat(DeliveryStatus.fromWire("DELIVERED")).isEqualTo(DeliveryStatus.DELIVERED)
        assertThat(DeliveryStatus.fromWire("FAILED")).isEqualTo(DeliveryStatus.FAILED)
        assertThat(DeliveryStatus.fromWire("UNKNOWN")).isEqualTo(DeliveryStatus.QUEUED)
    }

    @Test
    fun `transfer enums map cleanly and direct conversation id is deterministic`() {
        assertThat(TransferDirection.fromWire("INCOMING")).isEqualTo(TransferDirection.INCOMING)
        assertThat(TransferStatus.fromWire("COMPLETED")).isEqualTo(TransferStatus.COMPLETED)
        assertThat(CampusMeshRepository.directConversationId("abcd")).isEqualTo("dm-abcd")
    }
}
