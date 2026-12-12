package app.focus.personal.viewmodel

import app.focus.personal.model.BlueskySession
import app.focus.personal.model.MisskeySettings
import app.focus.personal.model.PagedFeedResponse
import app.focus.personal.model.RssItem
import app.focus.personal.network.BlueskyException
import app.focus.personal.repository.FeedRepository
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class FeedViewModelTest {

    private val session = BlueskySession(accessJwt = "old", refreshJwt = "refresh", handle = "user.bsky.social", did = "did:plc:test")
    private val refreshed = session.copy(accessJwt = "new")
    private val item = RssItem(title = "post", link = "https://bsky.app/post/1")

    /** BlueSky の取得結果を呼び出し順に返す FeedRepository。 */
    private class FakeRepository(private val session: BlueskySession, private val refreshed: BlueskySession) : FeedRepository {
        val blueskyResults = ArrayDeque<() -> PagedFeedResponse>()
        val fetchedWith = mutableListOf<String?>()
        var refreshCount = 0

        override suspend fun fetchBlueskyPage(query: String, session: BlueskySession?, cursor: String?): PagedFeedResponse {
            fetchedWith += session?.accessJwt
            return blueskyResults.removeFirst()()
        }

        override suspend fun refreshBlueskySession(refreshJwt: String): BlueskySession {
            refreshCount++
            return refreshed
        }

        override fun getSavedBlueskySession(): BlueskySession = session
        override suspend fun fetchAllGoogleTopics(): List<RssItem> = emptyList()
        override suspend fun loginBluesky(handle: String, appPassword: String, authCode: String?): BlueskySession = session
        override fun saveBlueskySession(session: BlueskySession) = Unit
        override fun clearBlueskySession() = Unit
        override suspend fun fetchMisskeyPage(query: String, settings: MisskeySettings, untilId: String?): List<RssItem> = emptyList()
        override fun getSavedMisskeySettings(): MisskeySettings? = null
        override fun saveMisskeySettings(settings: MisskeySettings) = Unit
        override fun clearMisskeySettings() = Unit
        override suspend fun fetchMuteWords(): List<String> = emptyList()
        override suspend fun addMuteWord(word: String) = Unit
        override suspend fun deleteMuteWord(word: String) = Unit
        override fun getPreference(key: String): String? = null
        override fun setPreference(key: String, value: String) = Unit
    }

    private fun TestScope.openBlueskyTab(repository: FakeRepository): FeedViewModel {
        val viewModel = FeedViewModel(repository, this, StandardTestDispatcher(testScheduler))
        advanceUntilIdle() // init の Google 読み込みを済ませる
        viewModel.setSource(FeedSource.BLUESKY)
        advanceUntilIdle()
        return viewModel
    }

    @Test
    fun expiredSessionIsRefreshedAndRetriedOnce() = runTest {
        val repository = FakeRepository(session, refreshed).apply {
            blueskyResults += { throw BlueskyException.SessionExpired() }
            blueskyResults += { PagedFeedResponse(listOf(item)) }
        }

        val viewModel = openBlueskyTab(repository)

        assertEquals(1, repository.refreshCount)
        assertEquals(listOf<String?>("old", "new"), repository.fetchedWith)
        assertEquals(refreshed, viewModel.blueskySession.value)
        assertEquals(FeedUiState.Success(listOf(item)), viewModel.uiState.value)
    }

    @Test
    fun otherFailuresDoNotRefreshSession() = runTest {
        val repository = FakeRepository(session, refreshed).apply {
            blueskyResults += { throw BlueskyException.Http("500 Internal Server Error", "") }
        }

        val viewModel = openBlueskyTab(repository)

        assertEquals(0, repository.refreshCount)
        assertEquals(session, viewModel.blueskySession.value)
        assertIs<FeedUiState.Error>(viewModel.uiState.value)
    }
}
