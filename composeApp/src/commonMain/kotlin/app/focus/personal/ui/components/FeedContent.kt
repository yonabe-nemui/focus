package app.focus.personal.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.focus.personal.model.RssItem
import app.focus.personal.ui.theme.FocusSpacing
import app.focus.personal.viewmodel.FeedUiState
import focus.composeapp.generated.resources.Res
import focus.composeapp.generated.resources.empty_feed
import focus.composeapp.generated.resources.empty_search_results
import org.jetbrains.compose.resources.stringResource

// 末尾からこの件数以内が表示されたら次ページを読み込む
private const val LOAD_MORE_THRESHOLD = 3

/**
 * フィードの状態(読み込み中・空・一覧・エラー)に応じた表示。モバイル単一カラムとマルチカラムの各カラムで共通。
 *
 * @param onLoadMore 末尾付近までスクロールしたときに呼ぶ(多重呼び出しの抑止は ViewModel 側で行う)。
 * @param showLoadingMore 一覧の末尾に追加読み込み中のインジケーターを出すか。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FeedContent(
    uiState: FeedUiState,
    isSearching: Boolean,
    onRetry: () -> Unit,
    onItemClick: (RssItem) -> Unit,
    onOpenInBrowser: (String) -> Unit,
    onAddMuteWord: (String) -> Unit,
    onLoadMore: () -> Unit,
    showLoadingMore: Boolean = false,
) {
    when (uiState) {
        is FeedUiState.Loading -> FeedListSkeleton(modifier = Modifier.fillMaxSize())

        is FeedUiState.Success -> if (uiState.items.isEmpty()) {
            EmptyState(
                icon = if (isSearching) Icons.Default.SearchOff else Icons.Default.Inbox,
                message = stringResource(if (isSearching) Res.string.empty_search_results else Res.string.empty_feed),
            )
        } else {
            val lazyListState = rememberLazyListState()
            val shouldLoadMore by remember {
                derivedStateOf {
                    val layoutInfo = lazyListState.layoutInfo
                    val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index
                        ?: return@derivedStateOf false
                    lastVisible >= layoutInfo.totalItemsCount - LOAD_MORE_THRESHOLD
                }
            }
            LaunchedEffect(shouldLoadMore) {
                if (shouldLoadMore) onLoadMore()
            }
            LazyColumn(
                state = lazyListState,
                modifier = Modifier.fillMaxSize(),
            ) {
                items(uiState.items, key = { it.link }) { item ->
                    FeedItem(
                        item = item,
                        onClick = onItemClick,
                        onOpenInBrowser = { onOpenInBrowser(it.link) },
                        onAddMuteWord = onAddMuteWord,
                        // リフレッシュ時の新着マージ・ミュートによる除外をアニメーションさせる
                        modifier = Modifier.animateItem(),
                    )
                }
                if (showLoadingMore) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(FocusSpacing.lg),
                            contentAlignment = Alignment.Center,
                        ) {
                            LoadingIndicator(modifier = Modifier.size(FocusSpacing.xl))
                        }
                    }
                }
            }
        }

        is FeedUiState.Error -> ErrorState(
            message = feedErrorMessage(uiState),
            onRetry = onRetry,
        )
    }
}
