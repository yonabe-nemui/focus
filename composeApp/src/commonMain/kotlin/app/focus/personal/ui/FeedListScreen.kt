package app.focus.personal.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import app.focus.personal.model.RssItem
import app.focus.personal.ui.components.FeedContent
import app.focus.personal.ui.components.FeedSearchField
import app.focus.personal.ui.components.sourceDisplayName
import app.focus.personal.ui.theme.FocusSpacing
import app.focus.personal.viewmodel.FeedSource
import app.focus.personal.viewmodel.FeedViewModel
import focus.composeapp.generated.resources.Res
import focus.composeapp.generated.resources.cd_settings
import focus.composeapp.generated.resources.screen_title_feed
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FeedListScreen(
    viewModel: FeedViewModel,
    onItemClick: (RssItem) -> Unit,
    onNavigateToSettings: () -> Unit,
    onOpenInBrowser: (String) -> Unit,
) {
    val uiState by viewModel.uiState.collectAsState()
    val isRefreshing by viewModel.isRefreshing.collectAsState()
    val isLoadingMore by viewModel.isLoadingMore.collectAsState()
    val currentSource by viewModel.currentSource.collectAsState()
    val blueskySession by viewModel.blueskySession.collectAsState()
    val is2faRequired by viewModel.is2faRequired.collectAsState()
    val misskeySettings by viewModel.misskeySettings.collectAsState()
    val searchQueries by viewModel.searchQueries.collectAsState()

    // スクロールでアプリバーを退避し、読書領域を最大化する
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            Column {
                TopAppBar(
                    title = { Text(stringResource(Res.string.screen_title_feed)) },
                    actions = {
                        IconButton(onClick = onNavigateToSettings) {
                            Icon(Icons.Default.Settings, contentDescription = stringResource(Res.string.cd_settings))
                        }
                    },
                    scrollBehavior = scrollBehavior,
                )
                PrimaryTabRow(selectedTabIndex = currentSource.ordinal) {
                    FeedSource.entries.forEach { source ->
                        Tab(
                            selected = currentSource == source,
                            onClick = { viewModel.setSource(source) },
                            text = { Text(sourceDisplayName(source)) },
                        )
                    }
                }
            }
        },
    ) { paddingValues ->
        if (currentSource == FeedSource.BLUESKY && blueskySession == null) {
            BlueskyLoginScreen(
                is2faRequired = is2faRequired,
                uiState = uiState,
                onLogin = { handle, password, code -> viewModel.loginBluesky(handle, password, code) },
                modifier = Modifier.padding(paddingValues),
            )
        } else if (currentSource == FeedSource.MISSKEY && misskeySettings == null) {
            MisskeySettingsScreen(
                uiState = uiState,
                onSave = { instanceUrl, token -> viewModel.saveMisskeySettings(instanceUrl, token) },
                modifier = Modifier.padding(paddingValues),
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
            ) {
                val query = searchQueries[currentSource].orEmpty()
                if (currentSource.isSns) {
                    FeedSearchField(
                        query = query,
                        onQueryChange = { viewModel.setSearchQuery(currentSource, it) },
                        onSearch = { viewModel.search(currentSource, it) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = FocusSpacing.sm, vertical = FocusSpacing.xs),
                    )
                }
                val pullToRefreshState = rememberPullToRefreshState()
                PullToRefreshBox(
                    isRefreshing = isRefreshing,
                    onRefresh = { viewModel.refresh() },
                    state = pullToRefreshState,
                    modifier = Modifier.weight(1f),
                    indicator = {
                        PullToRefreshDefaults.LoadingIndicator(
                            state = pullToRefreshState,
                            isRefreshing = isRefreshing,
                            modifier = Modifier.align(Alignment.TopCenter),
                        )
                    },
                ) {
                    FeedContent(
                        uiState = uiState,
                        isSearching = query.isNotBlank(),
                        onRetry = { viewModel.loadCurrentSource() },
                        onItemClick = onItemClick,
                        onOpenInBrowser = onOpenInBrowser,
                        onAddMuteWord = { viewModel.addMuteWord(it) },
                        onLoadMore = { viewModel.loadMore() },
                        showLoadingMore = isLoadingMore,
                    )
                }
            }
        }
    }
}
