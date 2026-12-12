package app.focus.personal.network

import app.focus.personal.model.MisskeyNote
import io.github.aakira.napier.Napier
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class MisskeyClient(private val client: HttpClient) {
    companion object {
        // ドメイン名のみ許可する(ポート・パス・userinfo・IP リテラル・localhost 等は不可)。
        // サーバー経由で任意の宛先へリクエストさせられる(SSRF)のを防ぐため
        private val hostPattern = Regex("^(?=.{1,253}$)(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,63}$")

        /**
         * ユーザー入力のインスタンス URL をホスト名に正規化する。
         * `https://` と末尾の `/` は取り除く。ホスト名として不正なら null。
         */
        fun normalizeInstanceHost(input: String): String? {
            val host = input.trim().removePrefix("https://").trimEnd('/').lowercase()
            return host.takeIf { hostPattern.matches(it) }
        }

        fun isValidInstanceHost(instanceUrl: String): Boolean = hostPattern.matches(instanceUrl)
    }

    suspend fun searchNotes(
        instanceUrl: String,
        query: String,
        limit: Int = 20,
        token: String? = null,
        untilId: String? = null,
    ): List<MisskeyNote> {
        Napier.d("Misskey searchNotes: query=$query untilId=$untilId")
        return postNotes(
            instanceUrl,
            "notes/search",
            buildJsonObject {
                put("query", query)
                put("limit", limit)
                if (token != null) put("i", token)
                if (untilId != null) put("untilId", untilId)
            },
        )
    }

    suspend fun getHomeTimeline(instanceUrl: String, token: String, limit: Int = 20, untilId: String? = null): List<MisskeyNote> {
        Napier.d("Misskey getHomeTimeline: untilId=$untilId")
        return postNotes(
            instanceUrl,
            "notes/timeline",
            buildJsonObject {
                put("limit", limit)
                put("i", token)
                if (untilId != null) put("untilId", untilId)
            },
        )
    }

    // エラー時は Misskey がエラーオブジェクトを返すため、ノート一覧としてデコードする前にステータスを確認する
    private suspend fun postNotes(instanceUrl: String, endpoint: String, requestBody: JsonObject): List<MisskeyNote> {
        require(isValidInstanceHost(instanceUrl)) { "Invalid Misskey instance host" }
        val response = client.post("https://$instanceUrl/api/$endpoint") {
            contentType(ContentType.Application.Json)
            setBody(requestBody)
        }
        if (!response.status.isSuccess()) {
            throw Exception("Misskey $endpoint failed [${response.status}]")
        }
        return response.body()
    }
}
