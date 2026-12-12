package app.focus.personal.network

import app.focus.personal.model.BlueskySearchResponse
import app.focus.personal.model.BlueskySession
import app.focus.personal.model.BlueskyTimelineResponse
import io.github.aakira.napier.Napier
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class BlueskyClient(private val client: HttpClient) {
    private val baseUrl = "https://bsky.social/xrpc"
    private val publicApiUrl = "https://public.api.bsky.app/xrpc"

    suspend fun createSession(handle: String, appPassword: String, authCode: String? = null): BlueskySession {
        val response: HttpResponse = client.post("$baseUrl/com.atproto.server.createSession") {
            contentType(ContentType.Application.Json)
            val bodyMap = mutableMapOf("identifier" to handle, "password" to appPassword)
            if (authCode != null) {
                bodyMap["authFactorToken"] = authCode
            }
            setBody(bodyMap)
        }

        // レスポンスボディは accessJwt/refreshJwt を含むためログに出さない
        val responseBody = response.body<String>()
        Napier.d("BlueSky createSession status: ${response.status}")

        if (response.status == HttpStatusCode.OK) {
            return FocusJson.decodeFromString<BlueskySession>(responseBody)
        }
        if (response.status == HttpStatusCode.TooManyRequests ||
            responseBody.contains("RateLimitExceeded", ignoreCase = true)
        ) {
            throw BlueskyException.RateLimited()
        }
        if (response.status == HttpStatusCode.Unauthorized) {
            val is2fa = responseBody.contains("AuthFactor", ignoreCase = true) ||
                responseBody.contains("sign in code", ignoreCase = true) ||
                responseBody.contains("sign on code", ignoreCase = true)
            when {
                is2fa && authCode == null -> throw BlueskyException.AuthFactorRequired()
                is2fa -> throw BlueskyException.AuthFactorInvalid()
                else -> throw BlueskyException.Unauthorized(responseBody)
            }
        }
        throw BlueskyException.Http(response.status.toString(), responseBody)
    }

    suspend fun refreshSession(refreshJwt: String): BlueskySession {
        val response: HttpResponse = client.post("$baseUrl/com.atproto.server.refreshSession") {
            header("Authorization", "Bearer $refreshJwt")
        }

        if (response.status == HttpStatusCode.OK) {
            return response.body()
        } else {
            val errorBody = response.body<String>()
            throw Exception("Session refresh failed: $errorBody")
        }
    }

    /** アカウントに設定された BlueSky 公式ミュートワード(対象種別は区別せず本文に適用する)。 */
    suspend fun getMutedWords(session: BlueskySession): List<String> {
        val response = client.get("$baseUrl/app.bsky.actor.getPreferences") {
            header("Authorization", "Bearer ${session.accessJwt}")
        }
        // 失敗時にエラー本文を「ミュートワードなし」と解釈してキャッシュしないよう、先にステータスを確認する
        response.throwIfFailed("getPreferences")
        val prefs = FocusJson.parseToJsonElement(response.body<String>()).jsonObject["preferences"]?.jsonArray
            ?: return emptyList()
        val mutedWordsPref = prefs.firstOrNull {
            it.jsonObject["\$type"]?.jsonPrimitive?.content == "app.bsky.actor.defs#mutedWordsPref"
        } ?: return emptyList()
        return mutedWordsPref.jsonObject["items"]?.jsonArray
            ?.mapNotNull { it.jsonObject["value"]?.jsonPrimitive?.content }
            .orEmpty()
    }

    suspend fun getTimeline(session: BlueskySession, limit: Int = 50, cursor: String? = null): BlueskyTimelineResponse {
        val response = client.get("$baseUrl/app.bsky.feed.getTimeline") {
            header("Authorization", "Bearer ${session.accessJwt}")
            parameter("limit", limit)
            if (cursor != null) parameter("cursor", cursor)
        }
        Napier.d("getTimeline: status=${response.status}")
        response.throwIfFailed("getTimeline")
        val result = response.body<BlueskyTimelineResponse>()
        Napier.d("getTimeline: got ${result.feed.size} posts")
        return result
    }

    suspend fun searchPosts(
        query: String,
        sort: String = "latest",
        session: BlueskySession? = null,
        cursor: String? = null,
    ): BlueskySearchResponse {
        val url = if (session != null) baseUrl else publicApiUrl
        val response = client.get("$url/app.bsky.feed.searchPosts") {
            parameter("q", query)
            parameter("sort", sort)
            if (session != null) {
                header("Authorization", "Bearer ${session.accessJwt}")
            }
            if (cursor != null) parameter("cursor", cursor)
        }
        response.throwIfFailed("searchPosts")
        return response.body()
    }

    /**
     * 認証付き API の失敗を例外にする。トークンの期限切れ・無効は [BlueskyException.SessionExpired] にして、
     * 呼び出し側がセッション更新で回復できるものとそれ以外を区別できるようにする。
     * (期限切れは HTTP 400 + `ExpiredToken`、無効なトークンは 401 で返る)
     */
    private suspend fun HttpResponse.throwIfFailed(label: String) {
        if (status == HttpStatusCode.OK) return
        val errorBody = body<String>()
        if (status == HttpStatusCode.Unauthorized ||
            errorBody.contains("ExpiredToken") ||
            errorBody.contains("InvalidToken")
        ) {
            throw BlueskyException.SessionExpired()
        }
        throw BlueskyException.Http(status.toString(), errorBody)
    }
}
