@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package uk.mahiro.journal.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.Surface
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import kotlinx.coroutines.launch
import uk.mahiro.journal.core.Lang
import uk.mahiro.journal.core.Store
import uk.mahiro.journal.core.Words
import uk.mahiro.journal.core.tr
import uk.mahiro.journal.ui.Btn
import uk.mahiro.journal.ui.BtnKind
import uk.mahiro.journal.ui.Doodle
import uk.mahiro.journal.ui.Glyph
import uk.mahiro.journal.ui.Motion
import uk.mahiro.journal.ui.Segment
import uk.mahiro.journal.ui.T
import uk.mahiro.journal.ui.Type
import uk.mahiro.journal.ui.m

/* The introduction: the language first, what the app is in five short
   pages, and the disclaimer last, which has to be agreed to. Each of the
   five is a stage (a live piece of the app at work, with examples:
   OnboardingStages.kt) over a kicker, a title and a line. The language and
   the disclaimer keep a drawing on one of Material's shapes. */

private class Step(val kicker: String, val title: String, val body: String?, val doodle: String, val shape: RoundedPolygon)

/* The site's points, said of an app where they speak of the site itself and what it keeps (Words.kt has those). */
private val DISCLAIMER_POINTS = listOf(
    "This app is harm-reduction and educational information only, not medical advice and not legal advice",
    "Nothing in this app encourages, promotes or helps anyone to get or use an illegal drug, and it is not a reason to take anything",
    "Many of the substances in this app are controlled by law, including in mainland China, Hong Kong and Taiwan, and you are responsible for following the law where you are",
    "Doses, durations and mix warnings come from public sources such as TripSit and PsychonautWiki, some are AI’s estimates, and any of them can be wrong",
    "Your journal is your own record: it stays on this device, and what you log is your own responsibility",
)

/** A drawing on one of Material's shapes, turned a little as its page is pulled across. */
@Composable
private fun Drawn(step: Step, turn: Float, size: Dp) {
    val path = step.shape.toPath()
    val fill = m.primaryContainer
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            rotate(turn * 40f) { scale(this.size.width, this.size.height, pivot = Offset.Zero) { drawPath(path, fill) } }
        }
        Doodle(step.doodle, size * 0.46f, line = m.onPrimaryContainer)
    }
}

/** The words under the last of the five, with when to call for help on a line of its own in red. In Chinese
 *  they say what the app is for and the law, where the English speaks to someone who will take something anyway. */
@Composable
private fun LastWords() {
    T(
        if (Words.isZh) tr("Oyama Journal is for looking things up and keeping records only, and it doesn’t encourage any non-medical use; in mainland China, taking drugs and misusing narcotic or psychotropic medicines is illegal")
        else tr("Oyama Journal is for information only and is not advice, so start low, test what you have, and don’t use alone"),
        Type.reading, m.onSurfaceVariant, Modifier.padding(top = 12.dp),
    )
    T(tr("If someone is unresponsive or breathing slowly, call emergency services"), Type.reading, m.error, Modifier.padding(top = 8.dp))
}

@Composable
fun Onboarding() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val steps = remember {
        listOf(
            Step(kicker = "Language", title = "Language", body = null, doodle = "person", shape = MaterialShapes.Circle),
            Step(kicker = "Oyama Journal", title = "Know what you take", body = "With Oyama Journal you can look up over 3,000 substances, check combinations and keep a journal, and it’s free and stays on your device", doodle = "molecule", shape = MaterialShapes.Cookie9Sided),
            Step(kicker = "Look it up", title = "Doses and durations", body = "Each route has its doses from light to heavy, and the times its effects start, peak and end", doodle = "lens", shape = MaterialShapes.Pill),
            Step(kicker = "Mix", title = "Check any combination", body = "You can check two or more substances together, alcohol and medicines included, and the most serious risk comes first", doodle = "flask", shape = MaterialShapes.Clover4Leaf),
            Step(kicker = "Journal", title = "Keep a journal", body = "You can log what you take, Oyama Journal warns you before a redose or a risky mix, and you can see your stats", doodle = "notebook", shape = MaterialShapes.Sunny),
            Step(kicker = "Yours", title = "Private by default", body = null, doodle = "lock", shape = MaterialShapes.Cookie6Sided),
            Step(kicker = "Before you start", title = "Please read this", body = null, doodle = "shield", shape = MaterialShapes.Pentagon),
        )
    }
    val last = steps.lastIndex
    val pager = rememberPagerState { steps.size }
    var agreed by rememberSaveable { mutableStateOf(false) }
    val page = pager.currentPage
    val go = { n: Int -> scope.launch { pager.animateScrollToPage(n.coerceIn(0, last), animationSpec = Motion.page()) } }
    BackHandler(enabled = page > 0) { go(page - 1) }

    Column(Modifier.fillMaxSize().background(m.surfaceContainer).windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 24.dp)) {
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth().padding(top = 16.dp), pageSpacing = 24.dp, verticalAlignment = Alignment.Top) { k ->
            val step = steps[k]
            val bare = k == 0 || k == last
            Column(if (bare) Modifier.fillMaxSize().verticalScroll(rememberScrollState()) else Modifier.fillMaxSize()) {
                if (bare) {
                    // The last page has the most to read: its drawing is small.
                    Box(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 24.dp), contentAlignment = Alignment.Center) {
                        Drawn(step, pager.currentPage - k + pager.currentPageOffsetFraction, if (k == last) 96.dp else 176.dp)
                    }
                } else {
                    // The stage takes what height the words leave it, up to a point.
                    val active = page == k
                    Surface(Modifier.weight(1f, fill = false).heightIn(max = 400.dp).fillMaxHeight().fillMaxWidth().padding(bottom = 28.dp), shape = RoundedCornerShape(28.dp), color = m.surface) {
                        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                            when (k) {
                                1 -> WelcomeStage()
                                2 -> DoseStage(active)
                                3 -> MixStage(active)
                                4 -> JournalStage(active)
                                else -> PrivateStage(active)
                            }
                        }
                    }
                }
                if (step.kicker != step.title) T(tr(step.kicker), Type.label, m.primary)
                T(tr(step.title), Type.display, modifier = Modifier.padding(top = 4.dp))
                when (k) {
                    0 -> Column(Modifier.padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        val langs = listOf(Lang.Hans, Lang.Hant, Lang.En)
                        langs.forEachIndexed { n, l ->
                            Segment(n, langs.size, onClick = { scope.launch { speak(context, l) } }, trailing = if (l == Words.lang) ({ Glyph("check", 22.dp, m.primary, stroke = 2.4f) }) else null) { T(l.label) }
                        }
                    }
                    last -> {
                        Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            for (point in DISCLAIMER_POINTS) {
                                Row {
                                    T("•", Type.sm, m.primary, Modifier.width(20.dp))
                                    T(tr(point), Type.sm, modifier = Modifier.weight(1f))
                                }
                            }
                        }
                        Row(
                            Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp).clip(RoundedCornerShape(16.dp)).toggleable(agreed, role = Role.Checkbox) { agreed = it }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(agreed, onCheckedChange = null)
                            Spacer(Modifier.width(12.dp))
                            T(tr("I have read and understood this, and I will follow the law where I am"), Type.bodyStrong, modifier = Modifier.weight(1f))
                        }
                    }
                    last - 1 -> LastWords()
                    else -> if (step.body != null) T(tr(step.body), Type.reading, m.onSurfaceVariant, Modifier.padding(top = 12.dp))
                }
            }
        }
        // Where the reader is among the pages: the dot of the page in view is drawn out long.
        Row(
            Modifier.fillMaxWidth().padding(top = 12.dp).semantics { contentDescription = tr("Step {0} of {1}", page + 1, steps.size) },
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (k in steps.indices) {
                val w by animateDpAsState(if (k == page) 22.dp else 6.dp, Motion.spatialFast(), label = "dot")
                val on by animateFloatAsState(if (k == page) 1f else 0f, Motion.effects(), label = "dot-on")
                Box(Modifier.height(6.dp).width(w).background(androidx.compose.ui.graphics.lerp(m.outlineVariant, m.primary, on), CircleShape))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (page > 0) Btn(tr("Back"), kind = BtnKind.Text) { go(page - 1) }
            Spacer(Modifier.weight(1f))
            if (page == last) Btn(tr("Agree and start"), enabled = agreed) { Store.markOnboarded(true) }
            else Btn(tr("Next")) { go(page + 1) }
        }
    }
}
