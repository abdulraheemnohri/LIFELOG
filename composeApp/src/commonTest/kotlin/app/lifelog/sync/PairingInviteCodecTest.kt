package app.lifelog.sync

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PairingInviteCodecTest {
    private val token = "AbCdEf0123456789_-abcd"

    @Test
    fun roundTripValidInvite() {
        val invite = PairingInvite(300_000L, token)
        assertEquals(invite, PairingInviteCodec.parse(PairingInviteCodec.encode(invite), 1L))
    }

    @Test
    fun rejectsExpiredInvite() {
        val payload = PairingInviteCodec.encode(PairingInvite(100L, token))
        assertNull(PairingInviteCodec.parse(payload, 100L))
    }

    @Test
    fun rejectsUnknownVersionAndMalformedToken() {
        assertNull(PairingInviteCodec.parse("LIFELOG-PAIR:2:300000:$token", 1L))
        assertNull(PairingInviteCodec.parse("LIFELOG-PAIR:1:300000:short", 1L))
        assertNull(PairingInviteCodec.parse("LIFELOG-PAIR:1:300000:AbCdEf0123456789_-abçd", 1L))
    }

    @Test
    fun rejectsInvitationWithMoreThanFiveMinutesRemaining() {
        val payload = PairingInviteCodec.encode(PairingInvite(600_001L, token))
        assertNull(PairingInviteCodec.parse(payload, 1L))
    }
}
