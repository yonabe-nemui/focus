package app.focus.personal.ui.components

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import focus.composeapp.generated.resources.Res
import focus.composeapp.generated.resources.cd_clear
import focus.composeapp.generated.resources.search_placeholder
import org.jetbrains.compose.resources.stringResource

/**
 * SNS ソースの検索欄(M3 SearchBar 風の丸形フィールド)。
 * 入力中は [onQueryChange] で値だけ更新し、IME の検索キーで [onSearch]、クリアボタンで空文字の [onSearch] を呼ぶ。
 *
 * @param compact マルチカラムのカラムヘッダー用に文字とアイコンを小さくする。
 */
@Composable
fun FeedSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: (String) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val textStyle = if (compact) MaterialTheme.typography.bodySmall else LocalTextStyle.current
    val iconModifier = if (compact) Modifier.size(16.dp) else Modifier

    OutlinedTextField(
        value = query,
        onValueChange = { onQueryChange(it.replace("\n", "")) },
        placeholder = { Text(stringResource(Res.string.search_placeholder), style = textStyle) },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = iconModifier) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onSearch("") }) {
                    Icon(
                        Icons.Default.Clear,
                        contentDescription = stringResource(Res.string.cd_clear),
                        modifier = iconModifier,
                    )
                }
            }
        },
        modifier = modifier,
        singleLine = true,
        textStyle = textStyle,
        shape = RoundedCornerShape(percent = 50),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch(query) }),
    )
}
