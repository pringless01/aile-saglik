package com.example.myapplication

import com.example.myapplication.sync.NostrProtocol
import com.example.myapplication.sync.RelayMessage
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
            com.example.myapplication.sync.NostrEvent.serializer(),
            event
        )
        val eventParsed = NostrProtocol.parseRelayMessage("""["EVENT","sub-1",$eventJson]""")
        assertThat(eventParsed).isInstanceOf(RelayMessage.EventMsg::class.java)
        val received = (eventParsed as RelayMessage.EventMsg).event
        assertThat(received.id).isEqualTo(event.id)
        assertThat(NostrProtocol.verifyEvent(received)).isTrue()
    }
}
