package app.focus.personal

import app.focus.personal.model.BlueskySession
import app.focus.personal.model.MisskeySettings
import app.focus.personal.network.BlueSkyFeedRequest
import app.focus.personal.network.BlueskyClient
import app.focus.personal.network.BlueskyException
import app.focus.personal.network.ERROR_BLUESKY_SESSION_EXPIRED
import app.focus.personal.network.FOCUS_API_KEY_HEADER
import app.focus.personal.network.FOCUS_ERROR_HEADER
import app.focus.personal.network.FocusJson
import app.focus.personal.network.GoogleRssClient
import app.focus.personal.network.MisskeyClient
import app.focus.personal.network.MisskeyFeedRequest
import app.focus.personal.repository.RssRepository
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.application.log
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.request.path
import io.ktor.server.request.receive
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.routing.RoutingContext
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import kotlinx.coroutines.CancellationException
import okhttp3.Dns
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.UnknownHostException
import java.security.MessageDigest
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation as ClientContentNegotiation

private const val DEFAULT_PORT = 8080

fun main() {
    // Cloud Run 等の PaaS はリッスンすべきポートを PORT 環境変数で指定してくる
    val port = System.getenv("PORT")?.toIntOrNull() ?: DEFAULT_PORT
    val apiKey = System.getenv("FOCUS_API_KEY")?.takeIf { it.isNotBlank() }
    // 設定漏れで /api が無認証公開されるのを防ぐため、キーなしの起動は明示的に許可した場合のみ
    // (ローカル開発用。:server:run は build.gradle.kts で FOCUS_ALLOW_NO_API_KEY=true を渡す)
    check(apiKey != null || System.getenv("FOCUS_ALLOW_NO_API_KEY") == "true") {
        "FOCUS_API_KEY is not set. Set FOCUS_ALLOW_NO_API_KEY=true to run without authentication (local only)."
    }
    embeddedServer(Netty, port = port, host = "0.0.0.0", module = { module(apiKey) })
        .start(wait = true)
}

/** 定数時間で比較する(タイミング差からキーを推測されないように)。 */
private fun isValidApiKey(provided: String?, expected: String): Boolean =
    provided != null && MessageDigest.isEqual(provided.toByteArray(), expected.toByteArray())

/** ループバック・プライベート・リンクローカル(メタデータサーバー含む)等、外部公開されていないアドレスか。 */
private fun InetAddress.isNonPublic(): Boolean {
    if (isLoopbackAddress || isSiteLocalAddress || isLinkLocalAddress || isAnyLocalAddress || isMulticastAddress) {
        return true
    }
    val bytes = address
    return when (this) {
        // 100.64.0.0/10 (CGNAT)
        is Inet4Address -> bytes[0] == 100.toByte() && (bytes[1].toInt() and 0xC0) == 0x40

        // fc00::/7 (ユニークローカル)
        is Inet6Address -> (bytes[0].toInt() and 0xFE) == 0xFC

        else -> false
    }
}

/**
 * 外向きリクエストの名前解決で非公開アドレスを拒否する。
 * 接続直前の解決結果を検査するため、DNS リバインディングで事前チェックを迂回されることもない。
 */
private object PublicOnlyDns : Dns {
    override fun lookup(hostname: String): List<InetAddress> {
        val addresses = Dns.SYSTEM.lookup(hostname)
        if (addresses.any { it.isNonPublic() }) {
            throw UnknownHostException("Non-public address is not allowed: $hostname")
        }
        return addresses
    }
}

/**
 * 失敗時は 500 を返す。例外メッセージには上流 API のレスポンス本文が含まれうるため、
 * クライアントには返さずサーバーログにだけ残す(クライアントはステータスコードしか見ない)。
 */
private suspend inline fun RoutingContext.respondInternalErrorOnFailure(block: () -> Unit) {
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        call.application.log.warn("${call.request.path()} failed", e)
        call.respond(HttpStatusCode.InternalServerError, mapOf("error" to "internal error"))
    }
}

// ミュートワードのフィルタはクライアント側（MuteWordStore）で行うため、サーバーは素通しで返す。
fun Application.module(apiKey: String? = null) {
    install(ContentNegotiation) {
        json(FocusJson)
    }

    // API キーが設定されている場合は /api 配下を保護する
    // （公開 URL で運用するため。/health は監視用に無認証のまま）
    if (apiKey != null) {
        intercept(ApplicationCallPipeline.Plugins) {
            if (call.request.path().startsWith("/api") &&
                !isValidApiKey(call.request.headers[FOCUS_API_KEY_HEADER], apiKey)
            ) {
                call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "unauthorized"))
                finish()
            }
        }
    }

    val httpClient = HttpClient(OkHttp) {
        engine {
            config { dns(PublicOnlyDns) }
        }
        install(ClientContentNegotiation) {
            json(FocusJson)
        }
    }

    val repository = RssRepository(
        database = null,
        googleApi = GoogleRssClient(httpClient),
        blueskyApi = BlueskyClient(httpClient),
        misskeyApi = MisskeyClient(httpClient),
    )

    routing {
        get("/health") {
            call.respond(mapOf("status" to "ok"))
        }
        route("/api") {
            get("/feed/google") {
                call.respond(repository.fetchAllGoogleTopics())
            }
            post("/feed/bluesky") {
                respondInternalErrorOnFailure {
                    val request = call.receive<BlueSkyFeedRequest>()
                    val session = request.accessJwt?.takeIf { it.isNotEmpty() }?.let {
                        BlueskySession(accessJwt = it, refreshJwt = "", handle = "", did = "")
                    }
                    try {
                        call.respond(repository.fetchBlueskyPage(request.query, session, request.cursor))
                    } catch (e: BlueskyException.SessionExpired) {
                        // クライアントがセッションを更新して再試行できるよう、API キー不一致の 401 と区別して返す
                        call.response.header(FOCUS_ERROR_HEADER, ERROR_BLUESKY_SESSION_EXPIRED)
                        call.respond(HttpStatusCode.Unauthorized, mapOf("error" to ERROR_BLUESKY_SESSION_EXPIRED))
                    }
                }
            }
            post("/feed/misskey") {
                respondInternalErrorOnFailure {
                    val request = call.receive<MisskeyFeedRequest>()
                    if (MisskeyClient.isValidInstanceHost(request.instanceUrl)) {
                        val settings = MisskeySettings(instanceUrl = request.instanceUrl, apiToken = request.apiToken)
                        call.respond(repository.fetchMisskeyPage(request.query, settings, request.untilId))
                    } else {
                        call.respond(HttpStatusCode.BadRequest, mapOf("error" to "invalid instance host"))
                    }
                }
            }
        }
    }
}
