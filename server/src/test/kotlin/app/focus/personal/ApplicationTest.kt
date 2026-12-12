package app.focus.personal

import app.focus.personal.network.FOCUS_API_KEY_HEADER
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class ApplicationTest {

    @Test
    fun testHealthEndpoint() = testApplication {
        application {
            module()
        }
        val response = client.get("/health")
        assertEquals(HttpStatusCode.OK, response.status)
    }

    @Test
    fun testApiRejectedWithoutApiKey() = testApplication {
        application {
            module(apiKey = "secret")
        }
        val response = client.get("/api/feed/google")
        assertEquals(HttpStatusCode.Unauthorized, response.status)
    }

    @Test
    fun testApiRejectedWithWrongApiKey() = testApplication {
        application {
            module(apiKey = "secret")
        }
        val response = client.get("/api/feed/google") {
            header(FOCUS_API_KEY_HEADER, "wrong")
        }
        assertEquals(HttpStatusCode.Unauthorized, response.status)
    }

    @Test
    fun testHealthNotProtectedByApiKey() = testApplication {
        application {
            module(apiKey = "secret")
        }
        val response = client.get("/health")
        assertEquals(HttpStatusCode.OK, response.status)
    }

    @Test
    fun testMisskeyRejectsNonDomainInstanceHost() = testApplication {
        application {
            module()
        }
        // ポート・パス付き、IP リテラル、localhost はいずれも SSRF 対策で拒否する
        listOf("internal-host:8443/x#", "169.254.169.254", "localhost", "user@misskey.io").forEach { host ->
            val response = client.post("/api/feed/misskey") {
                contentType(ContentType.Application.Json)
                setBody("""{"instanceUrl":"$host","apiToken":null,"query":"test"}""")
            }
            assertEquals(HttpStatusCode.BadRequest, response.status, host)
        }
    }

    @Test
    fun testApiPassesAuthWithCorrectApiKey() = testApplication {
        application {
            module(apiKey = "secret")
        }
        // 実際のフィード取得は外部依存のため、認証を通過すること(401 でないこと)のみ確認する
        val response = client.get("/api/feed/google") {
            header(FOCUS_API_KEY_HEADER, "secret")
        }
        assertNotEquals(HttpStatusCode.Unauthorized, response.status)
    }
}
