package `in`.evorez.browser.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.evorez.browser.design.EmptyState
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoSheet
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.design.GroupBreak
import `in`.evorez.browser.design.GroupedItem
import `in`.evorez.browser.design.LEADING_INSET
import `in`.evorez.browser.design.LEADING_SIZE
import `in`.evorez.browser.design.ListRow
import `in`.evorez.browser.design.ScreenScaffold
import `in`.evorez.browser.design.listPadding
import `in`.evorez.browser.model.SavedArticle
import `in`.evorez.browser.navigation.UrlDisplay
import `in`.evorez.browser.ui.Screen
import `in`.evorez.browser.ui.SiteBadge
import `in`.evorez.browser.ui.app
import `in`.evorez.browser.ui.formatRelative
import kotlinx.coroutines.launch

@Composable
fun ReadingListScreen() {
    val scope = app
    val repository = scope.container.articles
    val articles by repository.all.collectAsStateWithLifecycle(emptyList())
    var actionsFor by remember { mutableStateOf<SavedArticle?>(null) }

    ScreenScaffold("Reading list", onBack = { scope.nav.back() }) {
        if (articles.isEmpty()) {
            EmptyState(Glyphs.Reader, "Nothing saved", "Save an article from reader view to read it offline.")
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f), state = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }, contentPadding = listPadding()) {
            items(articles.size, key = { articles[it].id }) { index ->
                val article = articles[index]
                GroupedItem(index, articles.size, separatorInset = LEADING_INSET) {
                    ListRow(
                        title = article.title,
                        subtitle = "${UrlDisplay.hostLabel(article.url)}  ·  ${formatRelative(article.savedAt)}" +
                            if (article.excerpt.isNotBlank()) "\n${article.excerpt}" else "",
                        onClick = { scope.nav.open(Screen.Reader(article.id)) },
                        onLongClick = { actionsFor = article },
                        leading = { SiteBadge(article.url, article.title, size = LEADING_SIZE) },
                        trailing = {
                            if (!article.read) {
                                Box(
                                    Modifier.size(9.dp).clip(CircleShape).background(Evo.colors.accent)
                                        .semantics { contentDescription = "Unread" },
                                )
                            }
                        },
                    )
                }
            }
        }
    }

    actionsFor?.let { article ->
        EvoSheet(article.title, onDismiss = { actionsFor = null }) { dismiss ->
            fun run(action: () -> Unit) {
                action()
                dismiss()
            }
            ListRow(if (article.read) "Mark as unread" else "Mark as read", glyph = Glyphs.Check, onClick = {
                run { scope.container.scope.launch { repository.save(article.copy(read = !article.read)) } }
            })
            ListRow("Open original page", glyph = Glyphs.Globe, onClick = {
                run {
                    scope.vm.load(article.url)
                    scope.nav.home()
                }
            })
            GroupBreak(12.dp)
            ListRow("Delete", glyph = Glyphs.Trash, glyphTint = Evo.colors.danger, titleColor = Evo.colors.danger, onClick = {
                run { scope.container.scope.launch { scope.container.offlineArticles.delete(article) } }
            })
        }
    }
}
