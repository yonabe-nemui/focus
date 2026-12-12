package app.focus.personal.network

import app.focus.personal.model.PagedFeedResponse
import app.focus.personal.model.RssItem
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.Serializable

// accessJwt が null の場合は未ログイン（サーバー側はセッションなしで検索のみ行う）
@Serializable
data class BlueSkyFeedRequest(val accessJwt: String?, val query: String, val cursor: String? = null)

@Serializable
data class MisskeyFeedRequest(val instanceUrl: String, val apiToken: String?, val query: String, val untilId: String? = null)

/** サーバーの /api 配下を保護する簡易認証ヘッダー名（サーバー側と共有） */
const val FOCUS_API_KEY_HEADER = "X-Api-Key"

/**
 * サーバーがエラーの種別を伝えるレスポンスヘッダー(サーバー側と共有)。
 * API キー不一致と同じ 401 でも、BlueSky セッション切れ([ERROR_BLUESKY_SESSION_EXPIRED])なら
 * クライアントはセッションを更新して再試行できる。
 */
const val FOCUS_ERROR_HEADER = "X-Focus-Error"
const val ERROR_BLUESKY_SESSION_EXPIRED = "bluesky-session-expired"

class FocusApiClient(private val client: HttpClient, private val baseUrl: String, private val apiKey: String? = null) {
    private fun HttpRequestBuilder.applyApiKey() {
        apiKey?.let { header(FOCUS_API_KEY_HEADER, it) }
    }

    // 401(API キー不一致)等を JSON のデコード失敗ではなく HTTP エラーとして扱う
    private suspend inline fun <reified T> HttpResponse.bodyOrThrow(label: String): T {
        if (headers[FOCUS_ERROR_HEADER] == ERROR_BLUESKY_SESSION_EXPIRED) throw BlueskyException.SessionExpired()
        if (!status.isSuccess()) throw Exception("$label error: $status")
        return body()
    }

    private suspend inline fun <reified T> postJson(path: String, payload: T): HttpResponse = client.post("$baseUrl$path") {
        applyApiKey()
        contentType(ContentType.Application.Json)
        setBody(payload)
    }

    suspend fun fetchGoogleFeed(): List<RssItem> = client.get("$baseUrl/api/feed/google") { applyApiKey() }.bodyOrThrow("Google feed")

    suspend fun fetchBlueskyPage(accessJwt: String?, query: String, cursor: String?): PagedFeedResponse =
        postJson("/api/feed/bluesky", BlueSkyFeedRequest(accessJwt = accessJwt, query = query, cursor = cursor))
            .bodyOrThrow("BlueSky feed")

    suspend fun fetchMisskeyPage(instanceUrl: String, apiToken: String?, query: String, untilId: String?): List<RssItem> = postJson(
        "/api/feed/misskey",
        MisskeyFeedRequest(instanceUrl = instanceUrl, apiToken = apiToken, query = query, untilId = untilId),
    ).bodyOrThrow("Misskey feed")
}
