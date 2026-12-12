package app.focus.personal.network

import kotlinx.serialization.json.Json

/** アプリ・サーバー共通の JSON 設定。各 API のレスポンスは使う項目だけを定義するため、未知のキーは無視する。 */
val FocusJson: Json = Json { ignoreUnknownKeys = true }
