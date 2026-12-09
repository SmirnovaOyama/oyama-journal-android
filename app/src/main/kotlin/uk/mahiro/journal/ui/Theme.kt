@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package uk.mahiro.journal.ui

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import uk.mahiro.journal.gen.DarkPalette
import uk.mahiro.journal.gen.LightPalette
import uk.mahiro.journal.gen.Palette
import uk.mahiro.journal.gen.Tok

/* Material 3 Expressive, in Oyama's colours. The components, shapes and
   spring motion are Material's; every colour is one of the site's tokens,
   read from src/styles/oyama-tokens.css at build time (gen/Tokens.kt) and
   given a Material role here. The terracotta stays the accent whatever the
   wallpaper is: no dynamic colour. Containers are tonal, not raised: no
   shadows, no gradients. The charts, the dose scale, the icons and the
   structures are the site's own drawings and keep its token colours (`c`). */

val LocalPalette = staticCompositionLocalOf { LightPalette }
val LocalDark = staticCompositionLocalOf { false }

/** Oyama's own tokens, for what Material has no role for: dose levels, chart ink, the drawings. */
val c: Palette
    @Composable @ReadOnlyComposable get() = LocalPalette.current

/** Material's roles, filled from the tokens. */
val m: ColorScheme
    @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme

private fun lightScheme(p: Palette) = lightColorScheme(
    primary = p.accent,
    onPrimary = p.onAccent,
    primaryContainer = p.clay100,
    onPrimaryContainer = p.clay800,
    inversePrimary = p.clay300,
    secondary = p.clay700,
    onSecondary = p.onAccent,
    secondaryContainer = p.accentSubtleHover,
    onSecondaryContainer = p.onAccentSubtle,
    tertiary = p.clay500,
    onTertiary = p.onAccent,
    tertiaryContainer = p.accentSubtle,
    onTertiaryContainer = p.onAccentSubtle,
    background = p.bg,
    onBackground = p.text,
    surface = p.bg,
    onSurface = p.text,
    surfaceVariant = p.surfaceHover,
    onSurfaceVariant = p.textMuted,
    surfaceTint = p.accent,
    inverseSurface = p.neutral900,
    inverseOnSurface = p.neutral50,
    error = p.danger,
    onError = p.onDanger,
    errorContainer = p.danger.copy(alpha = 0.1f).compositeOver(p.bg),
    onErrorContainer = lerp(p.danger, p.text, 0.35f),
    outline = p.borderStrong,
    outlineVariant = p.border,
    scrim = p.neutral1000,
    surfaceBright = p.bg,
    surfaceDim = p.surfacePressed,
    surfaceContainerLowest = p.surface,
    surfaceContainerLow = p.bgSubtle,
    surfaceContainer = p.surfaceMuted,
    surfaceContainerHigh = p.surfaceHover,
    surfaceContainerHighest = p.surfacePressed,
)

private fun darkScheme(p: Palette) = darkColorScheme(
    primary = p.accent,
    onPrimary = p.onAccent,
    primaryContainer = p.clay800,
    onPrimaryContainer = p.clay100,
    inversePrimary = p.clay600,
    secondary = p.clay300,
    onSecondary = p.clay950,
    secondaryContainer = p.accentSubtleHover,
    onSecondaryContainer = p.onAccentSubtle,
    tertiary = p.clay400,
    onTertiary = p.clay950,
    tertiaryContainer = p.accentSubtle,
    onTertiaryContainer = p.onAccentSubtle,
    background = p.bg,
    onBackground = p.text,
    surface = p.bg,
    onSurface = p.text,
    surfaceVariant = p.surfaceMuted,
    onSurfaceVariant = p.textMuted,
    surfaceTint = p.accent,
    inverseSurface = p.neutral100,
    inverseOnSurface = p.neutral900,
    error = p.danger,
    onError = p.neutral1000,
    errorContainer = p.danger.copy(alpha = 0.16f).compositeOver(p.bg),
    onErrorContainer = lerp(p.danger, p.text, 0.35f),
    outline = p.borderStrong,
    outlineVariant = p.border,
    scrim = Color.Black,
    surfaceBright = p.surfacePressed,
    surfaceDim = p.bgSubtle,
    surfaceContainerLowest = p.bgSubtle,
    surfaceContainerLow = lerp(p.bg, p.surface, 0.5f),
    surfaceContainer = p.surface,
    surfaceContainerHigh = p.surfaceMuted,
    surfaceContainerHighest = p.surfacePressed,
)

/* Material's type scale on the reader's system face, as the site sets its
   own on theirs. Titles are drawn a little tighter, as the tokens have them. */
private val base = Typography()
val OyamaTypography = Typography(
    displayLarge = base.displayLarge.copy(letterSpacing = (-0.03).em),
    displayMedium = base.displayMedium.copy(letterSpacing = (-0.03).em),
    displaySmall = base.displaySmall.copy(letterSpacing = (-0.02).em),
    headlineLarge = base.headlineLarge.copy(letterSpacing = (-0.02).em),
    headlineMedium = base.headlineMedium.copy(letterSpacing = (-0.02).em),
    headlineSmall = base.headlineSmall.copy(letterSpacing = (-0.01).em),
    bodyLarge = base.bodyLarge.copy(letterSpacing = 0.sp),
    bodyMedium = base.bodyMedium.copy(letterSpacing = 0.sp),
    bodySmall = base.bodySmall.copy(letterSpacing = 0.sp),
)

object Type {
    val display = OyamaTypography.displaySmallEmphasized
    val headline = OyamaTypography.headlineMediumEmphasized
    val titleLg = OyamaTypography.headlineSmallEmphasized
    val titleMd = OyamaTypography.titleLargeEmphasized
    val heading = OyamaTypography.titleMediumEmphasized
    val reading = OyamaTypography.bodyLarge.copy(lineHeight = 26.sp)
    val body = OyamaTypography.bodyLarge
    val bodyStrong = OyamaTypography.bodyLargeEmphasized
    val sm = OyamaTypography.bodyMedium
    val smStrong = OyamaTypography.bodyMediumEmphasized
    val label = OyamaTypography.labelLarge
    val group = OyamaTypography.titleSmallEmphasized
    val caption = OyamaTypography.bodySmall
    val xs = OyamaTypography.bodySmall
    val xsStrong = OyamaTypography.labelMedium

    /** The dose readout: the tokens' light, tight numerals. */
    val number = TextStyle(fontSize = Tok.textReadingSmSize.sp, lineHeight = Tok.textReadingSmSize.sp, fontWeight = FontWeight.Light, letterSpacing = (-0.035).em, fontFeatureSettings = "tnum")
}

val TextStyle.tabular get() = copy(fontFeatureSettings = "tnum")

@Composable
fun OyamaTheme(dark: Boolean, content: @Composable () -> Unit) {
    val palette = if (dark) DarkPalette else LightPalette
    CompositionLocalProvider(LocalPalette provides palette, LocalDark provides dark) {
        MaterialExpressiveTheme(
            colorScheme = if (dark) darkScheme(palette) else lightScheme(palette),
            motionScheme = MotionScheme.expressive(),
            typography = OyamaTypography,
            content = content,
        )
    }
}

/** Motion: Material's springs for what moves and fades; the tokens' curves for a line being drawn. Nothing runs at one speed. */
object Motion {
    @Composable
    fun <T> spatial(): FiniteAnimationSpec<T> = MaterialTheme.motionScheme.defaultSpatialSpec()

    @Composable
    fun <T> spatialFast(): FiniteAnimationSpec<T> = MaterialTheme.motionScheme.fastSpatialSpec()

    @Composable
    fun <T> spatialSlow(): FiniteAnimationSpec<T> = MaterialTheme.motionScheme.slowSpatialSpec()

    @Composable
    fun <T> effects(): FiniteAnimationSpec<T> = MaterialTheme.motionScheme.defaultEffectsSpec()

    @Composable
    fun <T> effectsFast(): FiniteAnimationSpec<T> = MaterialTheme.motionScheme.fastEffectsSpec()

    /** A whole page moving: a spring that lands without overshooting, so no edge shows behind it. */
    fun <T> page(): FiniteAnimationSpec<T> = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 380f)

    /** lib/spring.ts: critically damped, for a reading that glides to its new value. */
    fun <T> settle(): FiniteAnimationSpec<T> = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Tok.springOmega * Tok.springOmega)

    /** A line being drawn: under a field, a chart's curve. */
    fun <T> ink(ms: Int = Tok.durationInk, delay: Int = 0): FiniteAnimationSpec<T> = tween(ms, delay, Tok.easeInk)

    fun <T> standard(ms: Int = Tok.durationBase, delay: Int = 0): FiniteAnimationSpec<T> = tween(ms, delay, Tok.easeStandard)

    fun <T> out(ms: Int = Tok.durationSlow, delay: Int = 0): FiniteAnimationSpec<T> = tween(ms, delay, Tok.easeOut)
}

/** Text in a Material type style; its colour is the content colour of whatever it sits in unless one is given. */
@Composable
fun T(
    text: String,
    style: TextStyle = Type.body,
    color: Color = Color.Unspecified,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    align: TextAlign? = null,
) {
    Text(
        text = text,
        modifier = modifier,
        color = color,
        style = style,
        textAlign = align,
        overflow = if (maxLines == Int.MAX_VALUE) TextOverflow.Clip else TextOverflow.Ellipsis,
        maxLines = maxLines,
    )
}
