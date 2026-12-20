package io.github.pringless01.ailesaglik

import io.github.pringless01.ailesaglik.sync.NostrProtocol
import io.github.pringless01.ailesaglik.sync.RelayMessage
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

@RunWith(JUnit4::class)
class NostrProtocolTest {

    @Test
    fun createAndVerifySignedEvent_succeeds() {
        val (privHex, pubHex) = NostrProtocol.generateKeyPair()
        assertThat(privHex).hasLength(64)
        assertThat(pubHex).hasLength(64)

        val event = NostrProtocol.createSignedEvent(
            privateKeyHex = privHex,
            publicKeyHex = pubHex,
            tags = listOf(
                listOf("d", "m:test-123"),
                listOf("t", "as1-abcdef123456")
            ),
            content = "encrypted-payload-base64",
            createdAtSec = 1_750_000_000L
        )

        assertThat(NostrProtocol.verifyEvent(event)).isTrue()
    }

    @Test
    fun verifyEvent_tamperedContent_fails() {
        val (privHex, pubHex) = NostrProtocol.generateKeyPair()
        val event = NostrProtocol.createSignedEvent(
            privateKeyHex = privHex,
            publicKeyHex = pubHex,
            tags = listOf(listOf("t", "as1-test")),
            content = "original-content",
            createdAtSec = 1_750_000_000L
        )

        val tampered = event.copy(content = "tampered-content")
        assertThat(NostrProtocol.verifyEvent(tampered)).isFalse()
    }

    @Test
    fun parseRelayMessages_okAndEoseAndEvent() {
        val (privHex, pubHex) = NostrProtocol.generateKeyPair()
        val event = NostrProtocol.createSignedEvent(
            privateKeyHex = privHex,
            publicKeyHex = pubHex,
            tags = listOf(listOf("t", "as1-topic")),
            content = "payload"
        )

        val okParsed = NostrProtocol.parseRelayMessage("""["OK","${event.id}",true,""]""")
        assertThat(okParsed).isEqualTo(RelayMessage.OkMsg(event.id, true, ""))

        val eoseParsed = NostrProtocol.parseRelayMessage("""["EOSE","sub-1"]""")
        assertThat(eoseParsed).isEqualTo(RelayMessage.EoseMsg("sub-1"))

        val eventJson = NostrProtocol.json.encodeToString(
            io.github.pringless01.ailesaglik.sync.NostrEvent.serializer(),
            event
        )
        val eventParsed = NostrProtocol.parseRelayMessage("""["EVENT","sub-1",$eventJson]""")
        assertThat(eventParsed).isInstanceOf(RelayMessage.EventMsg::class.java)
        val received = (eventParsed as RelayMessage.EventMsg).event
        assertThat(received.id).isEqualTo(event.id)
        assertThat(NostrProtocol.verifyEvent(received)).isTrue()
    }

    @Test
    fun buildSubscribeMessage_multiTopic_includesAllDistinctTopics() {
        val raw = NostrProtocol.buildSubscribeMessage(
            subscriptionId = "live-abc123",
            topicTags = listOf("as1-group-one", "as1-group-two", "as1-group-one"),
            sinceEpochSec = 1_750_000_000L,
            limit = 300
        )

        assertThat(raw).contains(""""REQ","live-abc123"""")
        assertThat(raw).contains(""""#t":["as1-group-one","as1-group-two"]""")
        assertThat(raw).contains(""""since":1750000000""")
        assertThat(raw).contains(""""limit":300""")
    }
}
