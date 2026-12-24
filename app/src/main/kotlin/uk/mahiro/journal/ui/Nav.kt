@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package uk.mahiro.journal.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.ui.NavDisplay
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable
import uk.mahiro.journal.core.JournalJson
import uk.mahiro.journal.core.tr
import uk.mahiro.journal.gen.Tok

/* Getting about. The five places are Material's navigation bar; a page
   opened from one slides in over it from the side and the bar steps away,
   so the page has the whole screen. Back is the system's: the page follows
   the finger (predictive back) and can be let go of. Changing place is not
   a journey: one page fades through to the other. Navigation 3 holds the
   stack, which is plain state here. */

/** A page, with what it was opened with. Each can be written down and read back (`Nav.Saver`). */
@Serializable
sealed interface Screen {
    @Serializable data object Journal : Screen
    @Serializable data object Search : Screen
    @Serializable data class Mix(val ids: List<String> = emptyList()) : Screen
    @Serializable data object Saved : Screen
    @Serializable data object Settings : Screen
    @Serializable data class Substance(val id: String) : Screen
    @Serializable data class Kind(val id: String) : Screen
    @Serializable data class Session(val id: String) : Screen
    /** One substance's history in the journal. */
    @Serializable data class History(val id: String) : Screen
    /** A product of several ingredients: `initial` is a kept one's id, or known:<id>. */
    @Serializable data class Product(val initial: String? = null, val join: Boolean = false) : Screen
    /** A dose to log or change. `join`: opened from inside a session, to add to it. */
    @Serializable data class Log(val substance: String? = null, val edit: String? = null, val route: String? = null, val dose: Double? = null, val unit: String? = null, val join: Boolean = false) : Screen
    @Serializable data object Emergency : Screen
    /** A substance's structure on a page of its own: in space, or flat. */
    @Serializable data class Structure(val id: String) : Screen
    @Serializable data class SettingsPage(val which: String) : Screen
    /** A unit of the reader's own, kept (`id`) or new, for a substance where one is already known. */
    @Serializable data class OwnUnit(val id: String? = null, val substance: String? = null, val name: String? = null, val route: String? = null) : Screen
    /** Something the catalogue doesn't have, described by the reader: by its name, or new. */
    @Serializable data class OwnSubstance(val name: String?) : Screen
    /** One of Safer use's topics, or with none named, the list of them. */
    @Serializable data class Guide(val which: String? = null) : Screen
}

enum class Tab(val screen: Screen, val label: String, val doodle: String) {
    Journal(Screen.Journal, "Journal", "notebook"),
    Search(Screen.Search, "Search", "lens"),
    Mix(Screen.Mix(), "Mix", "flask"),
    Saved(Screen.Saved, "Saved", "heart"),
    Settings(Screen.Settings, "Settings", "gear"),
}

enum class Move { Tab, Push, Pop }

/** One page on the stack. Numbered, so the same substance opened twice is two pages. */
@Serializable
data class Dest(val n: Int, val screen: Screen)

class Nav private constructor(val start: Tab, private var next: Int, pages: List<Dest>) {
    constructor(start: Tab = Tab.Search) : this(start, 1, listOf(Dest(0, start.screen)))

    val stack = pages.toMutableStateList()
    var move by mutableStateOf(Move.Tab)
        private set

    val tab: Tab get() = Tab.entries.firstOrNull { it.screen::class == stack.first().screen::class } ?: Tab.Search

    fun push(screen: Screen) {
        move = Move.Push
        stack.add(Dest(next++, screen))
    }

    fun pop() {
        if (stack.size < 2) return
        move = Move.Pop
        stack.removeAt(stack.lastIndex)
    }

    /** A place's own page. From deeper in the same place, that is the way back. */
    fun go(to: Tab) {
        if (to == tab) {
            if (stack.size > 1) {
                move = Move.Pop
                stack.removeRange(1, stack.size)
            }
            return
        }
        move = Move.Tab
        if (stack.size > 1) stack.removeRange(1, stack.size)
        stack[0] = Dest(next++, to.screen)
    }

    /** A place, opened showing something in particular: the mix checker with a pair already in it. */
    fun show(screen: Screen) {
        move = Move.Tab
        if (stack.size > 1) stack.removeRange(1, stack.size)
        stack[0] = Dest(next++, screen)
    }

    /** What is kept of it. */
    @Serializable
    private class Kept(val start: Tab, val next: Int, val stack: List<Dest>)

    companion object {
        /** Where the reader is, kept while the activity is made again: the phone turned, the theme changed, the app cleared away
         *  behind others. The pages keep their numbers, since what's typed on one is filed under it. What can't be read back
         *  (a page an update did away with) is let go, and the app opens as it does the first time. */
        val Saver = Saver<Nav, String>(
            save = { JournalJson.encodeToString(Kept(it.start, it.next, it.stack.toList())) },
            restore = { kept ->
                runCatching { JournalJson.decodeFromString<Kept>(kept) }.getOrNull()
                    ?.takeIf { it.stack.isNotEmpty() }
                    ?.let { Nav(it.start, it.next, it.stack) }
            },
        )
    }
}

val LocalNav = staticCompositionLocalOf<Nav> { error("no Nav") }

private fun forward(): ContentTransform =
    (slideInHorizontally(Motion.page()) { it } + fadeIn(Motion.out(Tok.durationQuick))) togetherWith
        (slideOutHorizontally(Motion.page()) { -it / 4 } + fadeOut(Motion.standard(Tok.durationPage)))

private fun backward(): ContentTransform =
    (slideInHorizontally(Motion.page()) { -it / 4 } + fadeIn(Motion.out(Tok.durationBase))) togetherWith
        (slideOutHorizontally(Motion.page()) { it } + scaleOut(Motion.page(), targetScale = 0.94f))

/** Material's fade-through, for one place to another: the old one goes, the new one comes up to size where it stands. */
private fun through(): ContentTransform =
    (fadeIn(Motion.out(Tok.durationBase, delay = Tok.durationInstant)) + scaleIn(Motion.out(Tok.durationSlow, delay = Tok.durationInstant), initialScale = 0.97f)) togetherWith
        fadeOut(Motion.standard(Tok.durationInstant))

@Composable
fun AppShell(nav: Nav, screen: @Composable (Screen) -> Unit) {
    CompositionLocalProvider(LocalNav provides nav) {
        Scaffold(
            containerColor = m.surfaceContainer,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                AnimatedVisibility(
                    visible = nav.stack.size == 1,
                    enter = expandVertically(Motion.spatial(), expandFrom = Alignment.Top) + fadeIn(Motion.effects()),
                    exit = shrinkVertically(Motion.spatialFast(), shrinkTowards = Alignment.Top) + fadeOut(Motion.effectsFast()),
                ) {
                    ShortNavigationBar(containerColor = m.surfaceContainer) {
                        for (tab in Tab.entries) {
                            ShortNavigationBarItem(
                                selected = nav.tab == tab,
                                onClick = { nav.go(tab) },
                                icon = { Doodle(tab.doodle, 26.dp, line = LocalContentColor.current) },
                                label = { Text(tr(tab.label), maxLines = 1) },
                            )
                        }
                    }
                }
            },
        ) { inner ->
            // Back from another place's own page leads to the place the app opened on before it leaves the app.
            BackHandler(enabled = nav.stack.size == 1 && nav.tab != nav.start) { nav.go(nav.start) }
            Box(Modifier.fillMaxSize().padding(inner).consumeWindowInsets(inner)) {
                NavDisplay(
                    backStack = nav.stack,
                    onBack = { nav.pop() },
                    transitionSpec = { if (nav.move == Move.Tab) through() else forward() },
                    popTransitionSpec = { if (nav.move == Move.Tab) through() else backward() },
                    predictivePopTransitionSpec = { backward() },
                    entryProvider = { dest -> NavEntry(dest) { Surface(Modifier.fillMaxSize(), color = m.surfaceContainer) { screen(it.screen) } } },
                )
            }
        }
    }
}

/** A page: Material's flexible title bar, which folds away as the page scrolls, over one scrolling column. */
@Composable
fun Page(
    title: String,
    back: Boolean = false,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
    fab: (@Composable () -> Unit)? = null,
    state: LazyListState = rememberLazyListState(),
    pinned: (@Composable () -> Unit)? = null,
    /** What the page is showing, when that can change under the same title (a tab of its own, an answer): each new one fades in where it stands. */
    arrive: Any? = null,
    content: LazyListScope.() -> Unit,
) {
    val nav = LocalNav.current
    // A page at its top stays at its top when something arrives above what it
    // shows (a chart, once its data is read). A list holds on to the row it
    // was showing instead, which would open the page already scrolled past it.
    Snapshot.withoutReadObservation {
        if (state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset == 0) state.requestScrollToItem(0)
    }
    val behavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val colors = TopAppBarDefaults.topAppBarColors(containerColor = m.surfaceContainer, scrolledContainerColor = m.surfaceContainer)
    val heading: @Composable () -> Unit = { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) }
    val under: (@Composable () -> Unit)? = subtitle?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } }
    Scaffold(
        modifier = Modifier.nestedScroll(behavior.nestedScrollConnection),
        containerColor = m.surfaceContainer,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            Column {
                if (back) {
                    MediumFlexibleTopAppBar(
                        title = heading,
                        subtitle = under,
                        navigationIcon = { IconBtn("arrow-left", tr("Back"), onClick = nav::pop) },
                        actions = actions,
                        colors = colors,
                        scrollBehavior = behavior,
                    )
                } else {
                    TabTitle(title, subtitle, actions, behavior)
                }
                if (pinned != null) Surface(color = m.surfaceContainer) { pinned() }
            }
        },
        floatingActionButton = { fab?.invoke() },
    ) { inner ->
        LazyColumn(
            state = state,
            modifier = Modifier.fillMaxSize().consumeWindowInsets(inner).arrives(arrive),
            contentPadding = PaddingValues(
                start = Gutter,
                end = Gutter,
                top = inner.calculateTopPadding() + 4.dp,
                bottom = inner.calculateBottomPadding() + (if (fab != null) 96.dp else 24.dp),
            ),
            content = content,
        )
    }
}

/* The title of a tab's own page. Material's large bar keeps a row above its
   title for a back button and actions, which such a page has none of, so the
   title would hang under an empty band. This one keeps a little air above
   it and shrinks where it stands as the page scrolls, the line under it
   fading away. */
@Composable
private fun TabTitle(title: String, subtitle: String?, actions: @Composable RowScope.() -> Unit, behavior: TopAppBarScrollBehavior) {
    val big = MaterialTheme.typography.displaySmall
    val small = MaterialTheme.typography.titleLarge
    val to = small.fontSize.value / big.fontSize.value
    Surface(color = m.surfaceContainer) {
        Layout(
            content = {
                Text(title, Modifier.semantics { heading() }, m.onSurface, style = big, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle ?: "", color = m.onSurfaceVariant, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically, content = actions)
            },
            modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).clipToBounds(),
        ) { (name, under, tools), constraints ->
            val side = Gutter.roundToPx()
            val loose = constraints.copy(minWidth = 0, minHeight = 0)
            val t = tools.measure(loose)
            val wide = (constraints.maxWidth - 2 * side - t.width).coerceAtLeast(0)
            val n = name.measure(loose.copy(maxWidth = wide))
            val u = under.measure(loose.copy(maxWidth = (constraints.maxWidth - 2 * side).coerceAtLeast(0)))
            val line = if (subtitle == null) 0 else u.height
            val top = 30.dp.roundToPx()
            val open = top + n.height + line + 14.dp.roundToPx()
            val shut = 56.dp.roundToPx()
            val limit = (shut - open).toFloat().coerceAtMost(0f)
            if (behavior.state.heightOffsetLimit != limit) behavior.state.heightOffsetLimit = limit
            val f = if (limit == 0f) 0f else (behavior.state.heightOffset / limit).coerceIn(0f, 1f)
            val scale = 1f + (to - 1f) * f
            val y = top + ((shut - n.height * to) / 2f - top) * f
            layout(constraints.maxWidth, (open + behavior.state.heightOffset).roundToInt().coerceIn(shut.coerceAtMost(open), open)) {
                n.placeWithLayer(side, y.roundToInt()) {
                    scaleX = scale; scaleY = scale
                    transformOrigin = TransformOrigin(0f, 0f)
                }
                if (subtitle != null) u.placeWithLayer(side, (y + n.height * scale).roundToInt()) { alpha = (1f - f * 2.5f).coerceIn(0f, 1f) }
                t.place(constraints.maxWidth - side - t.width, ((shut - t.height) / 2f).roundToInt().coerceAtLeast(0))
            }
        }
    }
}

/** Space between a page's sections. */
@Composable
fun Gap(height: Dp) = Spacer(Modifier.height(height))
