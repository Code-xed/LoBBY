package app.localbridge.shared

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RemoteP2pLinksTest {
    private val pairToken = REMOTE_P2P_PAIR_PREFIX + "ab12".repeat(16)
    private val fileToken = REMOTE_P2P_FILE_PREFIX + "CD34".repeat(16)

    @Test
    fun officialAndAppLinksParseToExpectedKinds() {
        assertEquals(RemoteP2pLinkKind.PAIR, parseRemoteP2pLinkKind("lobby://pair?token=abc"))
        assertEquals(RemoteP2pLinkKind.FILE, parseRemoteP2pLinkKind("lobby://file/#token=abc"))
        assertEquals(
            RemoteP2pLinkKind.PAIR,
            parseRemoteP2pLinkKind("https://code-xed.github.io/LoBBY/pair/#token=abc")
        )
        assertEquals(
            RemoteP2pLinkKind.FILE,
            parseRemoteP2pLinkKind("https://code-xed.github.io/LoBBY/file")
        )
        assertEquals(
            RemoteP2pLinkKind.FILE,
            parseRemoteP2pLinkKind("https://code-xed.github.io/LoBBY/file/?token=abc")
        )
        assertEquals(
            RemoteP2pLinkKind.PAIR,
            parseRemoteP2pLinkKind("HTTPS://CODE-XED.GITHUB.IO/LoBBY/pair#token=abc")
        )
    }

    @Test
    fun lookalikeHostsPathsAndSchemesAreRejected() {
        assertNull(parseRemoteP2pLinkKind("lobby://evil?token=abc"))
        assertNull(parseRemoteP2pLinkKind("lobby://pair@evil?token=abc"))
        assertNull(parseRemoteP2pLinkKind("http://code-xed.github.io/LoBBY/pair/#token=abc"))
        assertNull(parseRemoteP2pLinkKind("https://code-xed.github.io.evil/LoBBY/pair/#token=abc"))
        assertNull(parseRemoteP2pLinkKind("https://evil.example/code-xed.github.io/LoBBY/pair"))
        assertNull(parseRemoteP2pLinkKind("https://code-xed.github.io/LoBBY/pairevil"))
        assertNull(parseRemoteP2pLinkKind("https://code-xed.github.io/LoBBY/pairing/#token=abc"))
        assertNull(parseRemoteP2pLinkKind("https://code-xed.github.io/LoBBY/file-extra"))
        assertNull(parseRemoteP2pLinkKind(pairToken))
    }

    @Test
    fun tokensExtractFromRawTextLinksAndMessages() {
        assertEquals(pairToken, extractRemoteP2pToken(pairToken, REMOTE_P2P_PAIR_PREFIX))
        assertEquals(pairToken, extractRemoteP2pToken("  $pairToken\n", REMOTE_P2P_PAIR_PREFIX))
        assertEquals(
            pairToken,
            extractRemoteP2pToken(buildRemoteP2pPairUrl(pairToken), REMOTE_P2P_PAIR_PREFIX)
        )
        assertEquals(
            fileToken,
            extractRemoteP2pToken(buildRemoteP2pFileUrl(fileToken), REMOTE_P2P_FILE_PREFIX)
        )
        assertEquals(
            pairToken,
            extractRemoteP2pToken("lobby://pair?token=${pairToken.replace(":", "%3A")}", REMOTE_P2P_PAIR_PREFIX)
        )
        assertEquals(
            fileToken,
            extractRemoteP2pToken("lobby://file/#token=${fileToken.replace(":", "%3a")}", REMOTE_P2P_FILE_PREFIX)
        )
        assertEquals(
            pairToken,
            extractRemoteP2pToken("Join me: $pairToken thanks", REMOTE_P2P_PAIR_PREFIX)
        )
        assertEquals(pairToken, extractRemoteP2pToken("$pairToken).", REMOTE_P2P_PAIR_PREFIX))
        assertEquals(
            "lobby-pair-v1:abcd",
            extractRemoteP2pToken("lobby-pair-v1:abcd!", REMOTE_P2P_PAIR_PREFIX)
        )
        assertEquals(
            "lobby-pair-v1:ABCD",
            extractRemoteP2pToken("lobby-pair-v1:ABCD", REMOTE_P2P_PAIR_PREFIX)
        )
    }

    @Test
    fun untrustedLinkOriginsDoNotDecodeTokenParameters() {
        val encoded = pairToken.replace(":", "%3A")
        val untrusted = "https://evil.example/pair/#token=$encoded"
        val extracted = extractRemoteP2pToken(untrusted, REMOTE_P2P_PAIR_PREFIX)
        assertFalse(extracted.startsWith(REMOTE_P2P_PAIR_PREFIX))
        assertEquals(untrusted, extracted)
    }

    @Test
    fun oversizedTokensStayOversizedForFfiRejection() {
        val oversized = REMOTE_P2P_PAIR_PREFIX + "a".repeat(8 * 1024 + 100)
        val extracted = extractRemoteP2pToken(oversized, REMOTE_P2P_PAIR_PREFIX)
        assertTrue(extracted.length > REMOTE_P2P_PAIR_PREFIX.length + 8 * 1024)
    }
}
