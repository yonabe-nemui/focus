package app.focus.personal.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.Headers
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertIsNot

class FocusApiClientTest {

    private fun clientResponding(headers: Headers) = FocusApiClient(
        client = HttpClient(
            MockEngine { _ -> respond(content = "{}", status = HttpStatusCode.Unauthorized, headers = headers) },
        ) {
            install(ContentNegotiation) { json(FocusJson) }
        },
        baseUrl = "https://focus.example.com",
    )

    @Test
    fun sessionExpiredHeaderBecomesSessionExpired() = runTest {
        val api = clientResponding(headersOf(FOCUS_ERROR_HEADER, ERROR_BLUESKY_SESSION_EXPIRED))

        assertFailsWith<BlueskyException.SessionExpired> {
            api.fetchBlueskyPage(accessJwt = "token", query = "", cursor = null)
        }
    }

    @Test
    fun apiKeyRejectionIsNotSessionExpired() = runTest {
        val api = clientResponding(headersOf())

        val error = assertFailsWith<Exception> {
            api.fetchBlueskyPage(accessJwt = "token", query = "", cursor = null)
        }
        assertIsNot<BlueskyException.SessionExpired>(error)
    }
}
