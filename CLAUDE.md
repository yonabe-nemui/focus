# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

このファイルは、リポジトリ内のコードを扱う際に Claude Code (claude.ai/code) へ提供するガイダンスです。

## プロジェクト概要

**Focus** は Kotlin Multiplatform 製のニュース集約アプリ。Google News・BlueSky・Misskey からコンテンツを取得する。コアコンセプトは「見たくないものは見ない」——2系統のミュートワードでクライアント側フィルタリングを行う:

- **BlueSky 公式ミュートワード**: アカウントに設定済みのミュートワードを取得し、BlueSky フィードに適用（BlueSky API はサーバー側でミュートワードを適用しないため）
- **ローカルミュートワード**: アプリ内設定画面で管理し、全ソースのフィードに適用。ローカル DB（`MuteWordEntity`）に永続化（DB のない Web はメモリ保持でセッション内のみ有効）

リファクタリング・改善の計画は `REFACTORING_PLAN.md` を参照。

## ビルド・実行コマンド

```bash
# Android（Android アプリモジュールは androidApp。composeApp ではない）
.\gradlew.bat :androidApp:assembleDebug

# Desktop (JVM)
.\gradlew.bat :composeApp:run

# サーバー
.\gradlew.bat :server:run

# Web (JS)
.\gradlew.bat :composeApp:jsBrowserDevelopmentRun
```

iOS: `iosApp/` を Xcode で開く。

**注意**: wasmJs ターゲットは使っていない（導入時点で SQLDelight が未対応だったため）。Web は JS ターゲットのみ。

## Lint

```bash
# ktlint（全モジュール。ルールは .editorconfig）
.\gradlew.bat ktlintCheck
# ktlint の自動修正
.\gradlew.bat ktlintFormat

# Android Lint（composeApp・shared の Android 向けコードも対象）
.\gradlew.bat :androidApp:lintDebug
```

## テスト実行

```bash
# shared のテスト（commonTest + jvmTest を JVM で実行。最速でカバレッジも広い）
.\gradlew.bat :shared:jvmTest

# shared の全ターゲットテスト
.\gradlew.bat :shared:allTests

# サーバーの JVM テスト
.\gradlew.bat :server:test

# 単一クラス・単一メソッドだけ実行
.\gradlew.bat :shared:jvmTest --tests "app.focus.personal.repository.RssRepositoryTest"
.\gradlew.bat :server:test --tests "app.focus.personal.ApplicationTest.testHealthEndpoint"
```

macOS / Linux では `.\gradlew.bat` を `./gradlew` に読み替える。

テストの場所:
- `shared/src/commonTest/` — DateUtils（日付パース）・RelativeTime（相対時刻表示）
- `shared/src/jvmTest/` — RssRepository（インメモリ SQLite + Ktor MockEngine）・PreferenceStore
- `server/src/test/` — Ktor エンドポイントテスト（`/health` と `X-Api-Key` 認証）

## アーキテクチャ

**モジュール構成:**
- `shared/` — MVVM ビジネスロジック: ViewModel・Repository・ネットワーククライアント・SQLDelight DB・データモデル
- `composeApp/` — Android・iOS・Desktop・Web で共有する Compose Multiplatform UI
- `androidApp/` — Android エントリーポイント（DI セットアップ・OkHttp HttpClient 初期化）
- `server/` — Ktor Netty サーバー（ポート 8080）

**データフロー:** `UI (composeApp)` → `FeedViewModel (shared)` → `FeedRepository (shared, interface)` → ネットワーククライアント + SQLDelight DB

`FeedRepository` の実装は2つあり、プラットフォームで使い分ける:
- `RssRepository` — 各ソースへ直接アクセス（iOS・Desktop・Web で使用）
- `ServerRssRepository` — 自前 Ktor サーバー経由でアクセス（Android で使用。`FocusApiClient` でサーバーの `/api/feed/*` を叩く）

両者の共通処理（BlueSky ログイン・セッション/Misskey 設定・ミュートワード・ユーザー設定）は `BaseFeedRepository` にあり、永続化は `SessionStore` / `MuteWordStore` / `PreferenceStore` に分かれる。どの Store も `database == null`（Web・サーバー）を想定している。BlueSky ログインとトークン更新は `ServerRssRepository` でもサーバーを経由せず、端末から直接行う。

**サーバー (`server/`)** は shared の `RssRepository` を `database = null` で再利用する薄いプロキシ。ローカルミュートワードはクライアント側で適用するため、サーバーは結果をそのまま返す。環境変数は `PORT`（既定 8080）と `FOCUS_API_KEY`（`/api` 配下で `X-Api-Key` ヘッダーを要求。ヘッダー名は shared の `FOCUS_API_KEY_HEADER`）。`FOCUS_API_KEY` が未設定なら起動しない。キーなしで起動できるのは `FOCUS_ALLOW_NO_API_KEY=true` のときだけで、`:server:run` はこれを自動で付ける。SSRF 対策として、Misskey の `instanceUrl` はドメイン名だけを受け付ける（`MisskeyClient.isValidInstanceHost`）。サーバーからの外向き通信は、OkHttp の DNS（`PublicOnlyDns`）でプライベート IP に解決される宛先を拒否する。Cloud Run へのデプロイは `server/DEPLOY.md` を参照。

**Android の接続先**は `~/.gradle/gradle.properties`（リポジトリ側には書かない）の `focus.android.serverUrl` / `focus.android.serverUrl.release` / `focus.android.serverApiKey` から BuildConfig に入る。`resolveServerConfig()` と `DebugMenuHost` はビルドタイプ別ソースセット（`androidApp/src/debug/` と `src/release/`）で実装が異なる。debug は画面左下の DEBUG チップでローカル / Cloud Run を切り替え、release は no-op。

**FeedViewModel の状態:** モバイルの単一カラム（`uiState`・`currentSource`）と、Desktop・タブレットのマルチカラム（`columnStates`）は別々の StateFlow だが、取得済みアイテムとページネーションカーソル（`cachedItems` / `paginationCursor`）は両方で共有する。BlueSky の取得で `BlueskyException.SessionExpired`（トークンの期限切れ・無効）が起きたときだけ、`fetchBlueskyPageWithRetry` が refreshJwt でトークンを更新して1回だけ再試行する。それ以外のエラーはそのまま UI に出す。サーバー経由のときは、サーバーが 401 に `X-Focus-Error: bluesky-session-expired` を付けて返す。これで API キー不一致の 401 と区別し、`FocusApiClient` が `SessionExpired` に変換する。各ソースの取得失敗は空リストにせず例外として返す。例外は Google ニュースだけで、トピックごとに失敗を握りつぶし、取得できた分を返す。

**ネットワーククライアント** (`shared/src/commonMain/kotlin/.../network/`):
- `GoogleRssClient` — Google News RSS (XML)
- `BlueskyClient` — BlueSky XRPC API（セッション・投稿検索・ミュートワード設定）
- `MisskeyClient` — Misskey API（ノート検索・ホームタイムライン）
- `FocusApiClient` — 自前 Ktor サーバーの REST API クライアント（ServerRssRepository が使用）

**プラットフォーム別 HTTP エンジン**（各エントリーポイントで注入）:
- Android/Desktop/JVM: OkHttp
- iOS: Darwin
- Web: デフォルト JS エンジン

**DI はフレームワーク不使用** — 各エントリーポイント（`MainActivity.kt`（Android）・`MainViewController.kt`（iOS）・`composeApp/src/jvmMain/.../main.kt`（Desktop）・`composeApp/src/webMain/.../main.kt`（Web））が shared の `createFeedViewModel()` に DB・HTTP エンジン・接続先を渡して組み立てる。Web は DB なし。`DriverFactory` は `expect/actual` でプラットフォーム別 DB ドライバーを返す。UI のルートは全プラットフォーム共通の `App`（Desktop は `isDesktop = true` で常時マルチカラム・記事は外部ブラウザ）。

**全ソースの正規化:** 各クライアントは独自モデル（`BlueskyPost`, `MisskeyNote` 等）を `toRssItem()` で `RssItem` に変換して統一フィードとして扱う。

## 実装上の注意事項

- **スターインポート禁止** — `import package.*` は使わない
- **文字列のハードコーディング禁止** — 表示文字列はリソースに定義する。共通 UI は `composeApp/src/commonMain/composeResources/values/strings.xml`（`Res.string.*`）、Android 専用（デバッグメニュー等）は `androidApp/src/main/res/values/strings.xml`。shared には文字列を持たせず、エラーは `FeedErrorKind` などの種別で返して UI 層で文言にする
- **プラットフォーム別 UI** — `MyWebView`・`BindBackHandler`・`Clipboard`・`DynamicColor` は composeApp の `expect/actual`。追加・変更時は androidMain / iosMain / jvmMain / webMain の4つすべてに実装する
- **SQLDelight の Boolean** — ネイティブ Boolean ではなく `INTEGER`（Long）で保存（`0L`/`1L`）
- **開発中の DB マイグレーション** — スキーマ変更時はアプリをアンインストールして DB をリセット（Desktop は `~/.focus/focus.db` を削除）。本番運用時は `.sqm` によるマイグレーションが必要
- **Ktor ContentNegotiation** — 全プラットフォームで JSON 設定を適用する（シリアライズに必須）
- **マルチモジュール依存** — 依存をモジュール間で公開したい場合は `api` を使う、または各モジュールで `implementation` を重複宣言する
- **BlueSky 2FA フロー** — 2FA 有効アカウントの初回ログインは HTTP 401 (`AuthFactorTokenRequired`) が返る。トークン入力を促してリトライする

## デザインガイドライン

### デザインシステム
- Material 3（Material 3 Expressive ガイドラインに準拠）
- ターゲット: 読書体験に集中できる SNS / ニュースリーダー

### 情報密度
- Twitter / X 系の高密度レイアウト
- カードではなく、薄い HorizontalDivider（alpha 低め）でアイテムを区切る
- エレベーションは使わず、完全フラットなデザイン
- 不要な余白は最小限に

### タイポグラフィ
- 本文: 15〜16sp、行間 1.5〜1.6
- タイトルと本文で明確な階層を作る（サイズ + ウェイトの差）
- 役割: bodyLarge（本文）、titleMedium（タイトル）、labelSmall（メタ情報）

### カラー & ダークモード
- ダークモードのベース: #121212〜#1A1A1A（純黒は使わない）
- OLED モード（#000）はユーザー設定でオプション提供
- コントラスト比は最低でも WCAG AA を満たす

### コンポーネント設計
- デザイントークンは `ui/theme/` に集約（Color, Type, Spacing, Shape）
- 共通コンポーネント: FeedItem, ArticleHeader, SectionDivider など
- 画面はトークンと共通コンポーネントを組み合わせて構成

### 参考実装
- Jetpack Compose Samples: Jetnews
- Tivi（Chris Banes）

## 技術スタック

| レイヤー | ライブラリ |
|---|---|
| UI | Compose Multiplatform (Material 3) |
| ネットワーク | Ktor HTTP Client |
| データベース | SQLDelight |
| JSON | kotlinx-serialization |
| XML/RDF | xmlutil |
| 日時 | kotlinx-datetime |
| ログ | Napier |
| 状態管理 | Kotlin Coroutines / StateFlow |