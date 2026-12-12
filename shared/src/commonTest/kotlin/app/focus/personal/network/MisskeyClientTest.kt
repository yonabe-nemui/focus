package app.focus.personal.network

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MisskeyClientTest {

    @Test
    fun normalizeAcceptsDomainAndStripsSchemeAndSlash() {
        assertEquals("misskey.io", MisskeyClient.normalizeInstanceHost("misskey.io"))
        assertEquals("misskey.io", MisskeyClient.normalizeInstanceHost(" https://Misskey.io/ "))
        assertEquals("sub.example-host.jp", MisskeyClient.normalizeInstanceHost("sub.example-host.jp"))
    }

    @Test
    fun normalizeRejectsNonDomainInput() {
        listOf(
            "",
            "localhost",
            "169.254.169.254",
            "misskey.io:8443",
            "misskey.io/api",
            "user@misskey.io",
            "misskey.io#",
            "http://misskey.io",
            "-bad.example.com",
        ).forEach { input ->
            assertNull(MisskeyClient.normalizeInstanceHost(input), input)
        }
    }
}
