@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package uk.mahiro.journal.ui

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.border
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import uk.mahiro.journal.core.Entry
import uk.mahiro.journal.core.dataText
import uk.mahiro.journal.core.describe
import uk.mahiro.journal.core.fmtAmount
import uk.mahiro.journal.core.nameOf
import uk.mahiro.journal.core.tr
import uk.mahiro.journal.core.unitText

/* The app's parts, each a Material 3 Expressive component given Oyama's
   words and drawings: buttons that square off under the finger, connected
   toggle groups, segmented lists, outlined fields. */

val Gutter = 16.dp

/* ── buttons ─────────────────────────────────────────────────────────── */

enum class BtnKind { Filled, Tonal, Outlined, Text, Danger }

@Composable
fun Btn(text: String, modifier: Modifier = Modifier, kind: BtnKind = BtnKind.Filled, enabled: Boolean = true, icon: String? = null, height: Dp = ButtonDefaults.MinHeight, onClick: () -> Unit) {
    val shapes = ButtonDefaults.shapesFor(height)
    val padding = ButtonDefaults.contentPaddingFor(height)
    val sized = modifier.heightIn(min = height)
    val content: @Composable RowScope.() -> Unit = {
        if (icon != null) {
            Glyph(icon, ButtonDefaults.iconSizeFor(height), stroke = 2f)
            Spacer(Modifier.width(ButtonDefaults.iconSpacingFor(height)))
        }
        T(text, ButtonDefaults.textStyleFor(height), maxLines = 1)
    }
    when (kind) {
        BtnKind.Filled -> Button(onClick, shapes, sized, enabled, contentPadding = padding, content = content)
        BtnKind.Tonal -> FilledTonalButton(onClick, shapes, sized, enabled, contentPadding = padding, content = content)
        BtnKind.Outlined -> OutlinedButton(onClick, shapes, sized, enabled, contentPadding = padding, content = content)
        BtnKind.Text -> TextButton(onClick, shapes, sized, enabled, contentPadding = padding, content = content)
        BtnKind.Danger -> TextButton(onClick, shapes, sized, enabled, colors = ButtonDefaults.textButtonColors(contentColor = m.error), contentPadding = padding, content = content)
    }
}

/** An icon alone, in a title bar or at the end of a row. */
@Composable
fun IconBtn(icon: String, label: String, modifier: Modifier = Modifier, tint: Color = Color.Unspecified, onClick: () -> Unit) {
    IconButton(onClick, IconButtonDefaults.shapes(), modifier.semantics { contentDescription(label) }) {
        Glyph(icon, 24.dp, if (tint == Color.Unspecified) LocalContentColor.current else tint)
    }
}

private fun androidx.compose.ui.semantics.SemanticsPropertyReceiver.contentDescription(label: String) {
    this[androidx.compose.ui.semantics.SemanticsProperties.ContentDescription] = listOf(label)
}

/** One of a few options: Material's connected button group. Many options run off the side and scroll. */
@Composable
fun <K> Segmented(options: List<Pair<K, String>>, value: K, modifier: Modifier = Modifier, onChange: (K) -> Unit) {
    val fill = options.size <= 4
    Row(
        (if (fill) modifier.fillMaxWidth() else modifier.horizontalScroll(rememberScrollState())),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        options.forEachIndexed { k, (id, label) ->
            ToggleButton(
                checked = id == value,
                onCheckedChange = { if (id != value) onChange(id) },
                modifier = (if (fill) Modifier.weight(1f) else Modifier).semantics { role = Role.RadioButton },
                // On a page or on a block, the ones not chosen are a step apart from what they lie on.
                colors = ToggleButtonDefaults.toggleButtonColors(containerColor = m.surfaceContainerHighest),
                shapes = when {
                    options.size == 1 -> ButtonGroupDefaults.connectedMiddleButtonShapes(shape = CircleShape)
                    k == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    k == options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
            ) { T(label, Type.label, maxLines = 1) }
        }
    }
}

@Composable
fun Chip(text: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    FilterChip(selected = on, onClick = onClick, label = { T(text, Type.label, maxLines = 1) }, modifier = modifier)
}

/** Material's switch; on, its thumb carries the tick. */
@Composable
fun Toggle(checked: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    Switch(
        checked = checked,
        onCheckedChange = onChange,
        modifier = modifier,
        thumbContent = if (checked) ({ Glyph("check", SwitchDefaults.IconSize, stroke = 2.5f) }) else null,
    )
}

/* ── fields ──────────────────────────────────────────────────────────── */

/* A field as the site writes one (.input-base): no box. A hairline under the
   words, and an ink stroke drawn over it from left to right when the field
   is being written in or holds something. Nothing lights up. Several lines
   don't sit on one rule, so a text area keeps a box: a hairline that darkens
   to the text's colour on focus. `bare` leaves the label off the top and
   writes it where the words will go (a field that sits in a row of its own). */
@Composable
fun Field(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    suffix: String? = null,
    supporting: String? = null,
    keyboard: KeyboardOptions = KeyboardOptions.Default,
    singleLine: Boolean = true,
    minLines: Int = 1,
    onDone: (() -> Unit)? = null,
    bare: Boolean = false,
) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val area = !singleLine || minLines > 1
    val run by animateFloatAsState(if (focused || value.isNotEmpty()) 1f else 0f, Motion.ink(), label = "ink")
    val rule = c.inkRuleColor
    val ink = c.inkRunColor
    val edge by animateColorAsState(if (focused) m.onSurface else m.outlineVariant, label = "edge")
    val hint = placeholder ?: if (bare) label else ""
    Column(modifier.fillMaxWidth()) {
        if (!bare) T(label, Type.caption, m.onSurfaceVariant)
        BasicTextField(
            value = value,
            onValueChange = onChange,
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = label }.then(
                if (area) Modifier.padding(top = if (bare) 0.dp else 6.dp).border(1.dp, edge, RoundedCornerShape(12.dp)).padding(12.dp)
                else Modifier.heightIn(min = 44.dp).drawBehind {
                    drawRect(rule, Offset(0f, size.height - 3.dp.toPx()), Size(size.width, 1.dp.toPx()))
                    if (run > 0f) drawRect(ink, Offset(0f, size.height - 3.5.dp.toPx()), Size(size.width * run, 1.5.dp.toPx()))
                }.padding(top = 10.dp, bottom = 8.dp),
            ),
            textStyle = Type.body.copy(color = m.onSurface),
            keyboardOptions = keyboard,
            keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }),
            singleLine = singleLine,
            minLines = minLines,
            interactionSource = source,
            cursorBrush = SolidColor(m.primary),
            decorationBox = { inner ->
                Row(verticalAlignment = if (area) Alignment.Top else Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        if (value.isEmpty() && hint.isNotEmpty()) T(hint, Type.body, c.textMuted, maxLines = if (area) 3 else 1)
                        inner()
                    }
                    if (suffix != null) T(suffix, Type.body, m.onSurfaceVariant, Modifier.padding(start = 8.dp))
                }
            },
        )
        if (supporting != null) T(supporting, Type.caption, m.onSurfaceVariant, Modifier.padding(top = 4.dp))
    }
}

/** Material's search bar, kept in the page: what's typed filters the list under it in place. */
@Composable
fun SearchField(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier, onDone: (() -> Unit)? = null) {
    Surface(modifier.fillMaxWidth().heightIn(min = 56.dp), shape = CircleShape, color = m.surfaceContainerHighest) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Glyph("search", 24.dp, m.onSurfaceVariant)
            Spacer(Modifier.width(16.dp))
            BasicTextField(
                value = value,
                onValueChange = onChange,
                modifier = Modifier.weight(1f),
                textStyle = Type.body.copy(color = m.onSurface),
                cursorBrush = SolidColor(m.primary),
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onDone?.invoke() }),
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (value.isEmpty()) T(placeholder, Type.body, m.onSurfaceVariant, maxLines = 1)
                        inner()
                    }
                },
            )
            AnimatedVisibility(value.isNotEmpty(), enter = fadeIn(Motion.effectsFast()), exit = fadeOut(Motion.effectsFast())) {
                IconBtn("close", tr("Clear"), tint = m.onSurfaceVariant) { onChange("") }
            }
            if (value.isEmpty()) Spacer(Modifier.width(12.dp))
        }
    }
}

/* ── lists ───────────────────────────────────────────────────────────── */

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 20.dp, bottom = 8.dp).heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
        T(text, Type.group, m.onSurfaceVariant, Modifier.weight(1f))
        if (action != null) action()
    }
}

@Composable
fun Footnote(text: String, modifier: Modifier = Modifier) = T(text, Type.caption, m.onSurfaceVariant, modifier)

/** A segment's corners: a group of rows reads as one block, rounded at its two ends and nearly square between. */
fun segmentShape(index: Int, count: Int): Shape {
    val outer = 20.dp
    val inner = 4.dp
    val top = if (index == 0) outer else inner
    val bottom = if (index == count - 1) outer else inner
    return RoundedCornerShape(topStart = top, topEnd = top, bottomEnd = bottom, bottomStart = bottom)
}

@Composable
private fun segmentShapes(index: Int, count: Int): ListItemShapes {
    val base = ListItemDefaults.shapes()
    return remember(index, count, base) { base.copy(shape = segmentShape(index, count)) }
}

/** One row of a group (Material's segmented list): tappable when it leads somewhere. */
@Composable
fun Segment(
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    supporting: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val gap = if (index < count - 1) ListItemDefaults.SegmentedGap else 0.dp
    if (onClick != null) {
        SegmentedListItem(
            onClick = onClick,
            shapes = segmentShapes(index, count),
            modifier = modifier.padding(bottom = gap),
            leadingContent = leading,
            trailingContent = trailing,
            supportingContent = supporting,
            content = content,
        )
    } else {
        Surface(modifier.fillMaxWidth().padding(bottom = gap), shape = segmentShape(index, count), color = m.surface) {
            Row(Modifier.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (leading != null) {
                    leading()
                    Spacer(Modifier.width(12.dp))
                }
                Column(Modifier.weight(1f)) {
                    content()
                    if (supporting != null) CompositionLocalProvider(LocalContentColor provides m.onSurfaceVariant) { supporting() }
                }
                if (trailing != null) {
                    Spacer(Modifier.width(12.dp))
                    trailing()
                }
            }
        }
    }
}

/** A block of the page that isn't rows: a paragraph, a chart. A segment of its own. */
@Composable
fun Block(modifier: Modifier = Modifier, index: Int = 0, count: Int = 1, padding: PaddingValues = PaddingValues(16.dp), content: @Composable ColumnScope.() -> Unit) {
    val gap = if (index < count - 1) ListItemDefaults.SegmentedGap else 0.dp
    Surface(modifier.fillMaxWidth().padding(bottom = gap), shape = segmentShape(index, count), color = m.surface) {
        Column(Modifier.padding(padding), content = content)
    }
}

/** How far a chart reaches past a block's padding, toward its edges: the words keep their inset, the drawing has the width. */
val Bleed = 10.dp

/** Wider than the room given, by [by] on each side, and laid where it would have been: for a chart in a [Block]. */
fun Modifier.bleed(by: Dp = Bleed): Modifier = layout { measurable, constraints ->
    val extra = (by * 2).roundToPx()
    val wide = if (constraints.hasBoundedWidth) constraints.copy(minWidth = constraints.maxWidth + extra, maxWidth = constraints.maxWidth + extra) else constraints
    val p = measurable.measure(wide)
    layout(p.width - extra, p.height) { p.place(-by.roundToPx(), 0) }
}

/** A usual dose of one amount (150 mg) reads as that amount. */
fun bandText(e: Entry): String? = e.primaryBand?.let { if (it.low == it.high) "${fmtAmount(it.low)} ${unitText(it.unit)}" else "${fmtAmount(it.low)}–${fmtAmount(it.high)} ${unitText(it.unit)}" }

/** A substance as a row: its structure, its name, what's said under it, its common dose. */
@Composable
fun SubstanceRow(entry: Entry, index: Int, count: Int, sub: String? = null, band: Boolean = true, trailing: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    val b = if (band) bandText(entry) else null
    Segment(
        index, count,
        onClick = onClick,
        leading = { Molecule(entry.id, 40.dp) },
        trailing = trailing ?: b?.let { { T(it, Type.caption.tabular, m.onSurfaceVariant, maxLines = 1) } },
        supporting = { T(sub ?: entry.says?.let(::dataText) ?: describe(entry.category, entry.chemicalClass), Type.sm, maxLines = 1) },
    ) { T(nameOf(entry), Type.body, maxLines = 2) }
}

/** A settings row: a drawing, a title, a line under it, and where it leads. */
@Composable
fun SettingsRow(index: Int, count: Int, title: String, sub: String? = null, doodle: String? = null, value: String? = null, danger: Boolean = false, trailing: (@Composable () -> Unit)? = null, onClick: (() -> Unit)? = null) {
    Segment(
        index, count,
        onClick = onClick,
        leading = doodle?.let { { Doodle(it, 32.dp) } },
        // What it's set to, then where the row leads: both when there are both.
        trailing = if (value == null) trailing else ({
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                T(value, Type.sm, m.onSurfaceVariant, maxLines = 1)
                trailing?.invoke()
            }
        }),
        supporting = sub?.let { { T(it, Type.sm) } },
    ) { T(title, Type.body, if (danger) m.error else Color.Unspecified) }
}

/** What it is on the left, muted; what's said of it on the right. */
@Composable
fun FactRow(about: String, value: String, sub: String? = null) {
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        T(about, Type.sm, m.onSurfaceVariant, Modifier.weight(0.44f))
        Column(Modifier.weight(0.56f), horizontalAlignment = Alignment.End) {
            T(value, Type.sm.tabular, align = TextAlign.End)
            if (sub != null) T(sub, Type.caption.tabular, m.onSurfaceVariant, align = TextAlign.End)
        }
    }
}

@Composable
fun Facts(rows: List<Triple<String, String, String?>>, modifier: Modifier = Modifier) {
    Column(modifier) {
        rows.forEachIndexed { k, (about, value, sub) ->
            if (k > 0) HorizontalDivider(color = m.outlineVariant)
            FactRow(about, value, sub)
        }
    }
}

/** A row that opens in place to show more: the group's segment grows; nothing floats over anything. */
@Composable
fun Fold(index: Int, count: Int, title: String, hint: String? = null, doodle: String? = null, startOpen: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    var open by rememberSaveable(title) { mutableStateOf(startOpen) }
    val turn by animateFloatAsState(if (open) 180f else 0f, Motion.spatial(), label = "chevron")
    val gap = if (index < count - 1) ListItemDefaults.SegmentedGap else 0.dp
    Surface(Modifier.fillMaxWidth().padding(bottom = gap), shape = segmentShape(index, count), color = m.surface) {
        Column {
            ListItem(
                onClick = { open = !open },
                leadingContent = doodle?.let { { Doodle(it, 32.dp) } },
                trailingContent = { Glyph("chevron-down", 22.dp, m.onSurfaceVariant, Modifier.rotate(turn)) },
                supportingContent = hint?.takeIf { it.isNotEmpty() }?.let { { T(it, Type.sm, maxLines = 2) } },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            ) { T(title, Type.body) }
            Disclosure(open) { Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 20.dp), content = content) }
        }
    }
}

/** What's inside unfolds downward where it stands, and folds back. */
@Composable
fun Disclosure(open: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible = open,
        modifier = modifier,
        enter = expandVertically(Motion.spatial(), expandFrom = Alignment.Top) + fadeIn(Motion.effects()),
        exit = shrinkVertically(Motion.spatialFast(), shrinkTowards = Alignment.Top) + fadeOut(Motion.effectsFast()),
    ) { content() }
}

/** One thing to know before anything else: what it says, and where that's from. */
class Advice(val text: String, val label: String? = null, val source: String? = null, val url: String? = null)

/** The site's advisory sheet (.advisories): a pale sheet with faint slanted stripes, a plain upright
 *  bar down its left in the sheet's colour, the words in the warning's brown. No sign. */
@Composable
fun Advisories(lines: List<Advice>, modifier: Modifier = Modifier, tone: Color = c.warning, sheet: Color = c.sheetCoral) {
    val text = lerp(m.onSurface, tone, 0.5f)
    val ground = sheet.copy(alpha = 0.09f).compositeOver(m.surface)
    // The bar is a plain upright strip: the left corners stay square.
    val shape = RoundedCornerShape(topStart = 0.dp, bottomStart = 0.dp, topEnd = 20.dp, bottomEnd = 20.dp)
    Surface(modifier.fillMaxWidth(), shape = shape, color = ground) {
        Column(
            Modifier
                .drawBehind {
                    val band = 10.dp.toPx() * 1.4142f
                    val stripe = sheet.copy(alpha = 0.05f)
                    // Stripes rising to the right, each as wide as the gap after it.
                    var x = -size.height
                    while (x < size.width) {
                        drawPath(
                            Path().apply {
                                moveTo(x, size.height)
                                lineTo(x + band, size.height)
                                lineTo(x + band + size.height, 0f)
                                lineTo(x + size.height, 0f)
                                close()
                            },
                            stripe,
                        )
                        x += band * 2
                    }
                    drawRect(sheet, Offset.Zero, androidx.compose.ui.geometry.Size(4.dp.toPx(), size.height))
                }
                .padding(start = 20.dp, end = 16.dp, top = 14.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            for (line in lines) {
                Column {
                    if (line.label != null) T(line.label, Type.label, tone)
                    Linked(line.text, Type.sm, text)
                    if (line.source != null) {
                        if (line.url != null) LinkLine(line.source, line.url, Modifier.padding(top = 4.dp)) else T(line.source, Type.caption, m.onSurfaceVariant, Modifier.padding(top = 4.dp))
                    }
                }
            }
        }
    }
}

fun openLink(context: Context, url: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** Where a line is from: each source by name, underlined where it leads somewhere. */
@Composable
fun Cite(items: List<Pair<String, String?>>, modifier: Modifier = Modifier, label: String = tr("Source")) {
    val shown = items.filter { it.first.isNotEmpty() }
    if (shown.isEmpty()) return
    val context = LocalContext.current
    // A chip that leads somewhere is given a finger's height to be pressed in, taller than the word beside it:
    // each row is centred on its middle, so "Source" and the names it introduces stand on one line.
    FlowRow(modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        T(label, Type.caption, m.onSurfaceVariant, Modifier.padding(vertical = 4.dp))
        for ((name, url) in shown) {
            if (url != null) {
                Surface(onClick = { openLink(context, url) }, shape = CircleShape, color = m.surfaceContainerHigh) {
                    T(name, Type.caption.copy(textDecoration = TextDecoration.Underline), m.onSurfaceVariant, Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                }
            } else {
                Surface(shape = CircleShape, color = m.surfaceContainerHigh) {
                    T(name, Type.caption, m.onSurfaceVariant, Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                }
            }
        }
    }
}

/** A link in running text: underlined, and it goes there. */
@Composable
fun LinkLine(text: String, url: String, modifier: Modifier = Modifier, style: TextStyle = Type.caption) {
    val context = LocalContext.current
    Surface(onClick = { openLink(context, url) }, modifier = modifier, color = Color.Transparent, shape = RoundedCornerShape(6.dp)) {
        T(text, style.copy(textDecoration = TextDecoration.Underline), m.onSurfaceVariant)
    }
}

private val ADDRESS = Regex("https?://[^\\s，。；、）)]+|www\\.[^\\s，。；、）)]+")

/** Text from the data, any web address in it a link that goes there. */
@Composable
fun Linked(text: String, style: TextStyle = Type.sm, color: Color = Color.Unspecified, modifier: Modifier = Modifier) {
    val found = remember(text) { ADDRESS.findAll(text).toList() }
    if (found.isEmpty()) return T(text, style, color, modifier)
    val line = m.primary
    val said = remember(text, line) {
        buildAnnotatedString {
            var at = 0
            for (f in found) {
                append(text.substring(at, f.range.first))
                val shown = f.value.trimEnd('.', ',')
                val url = if (shown.startsWith("www.")) "https://$shown" else shown
                withLink(LinkAnnotation.Url(url, TextLinkStyles(SpanStyle(color = line, textDecoration = TextDecoration.Underline)))) { append(shown) }
                at = f.range.first + shown.length
            }
            append(text.substring(at))
        }
    }
    androidx.compose.material3.Text(said, modifier, color = color, style = style)
}

/** A number as it is written ("2.5", "120"), on the Odometer's reels. While a finger carries it, it just follows. */
@Composable
fun RollingNumber(text: String, style: TextStyle, color: Color, instant: Boolean, modifier: Modifier = Modifier) {
    val value = text.toDoubleOrNull()
    if (value == null) T(text, style, color, modifier)
    else Odometer(value, text.substringAfter('.', "").length, style, color, modifier, instant = instant)
}

/** A small filled square of a verdict's or a curve's colour, where a key is needed beside a word. */
@Composable
fun KeySquare(color: Color, modifier: Modifier = Modifier, size: Dp = 10.dp) {
    Box(modifier.size(size).clip(RoundedCornerShape(3.dp)).background(color))
}
