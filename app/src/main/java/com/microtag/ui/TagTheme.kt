@file:Suppress("OPT_IN_USAGE", "OPT_IN_USAGE_ERROR")

package com.microtag.ui

import androidx.compose.ui.text.style.LineHeightStyle
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MotionScheme
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.ui.text.font.FontFamily as ComposeFontFamily
import androidx.compose.ui.text.font.FontSynthesis
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.animation.core.snap
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.ParentDataModifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.roundToInt
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.delay
import kotlin.math.hypot
import androidx.compose.ui.geometry.isSpecified
import android.graphics.RuntimeShader
import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.IntSize
import androidx.compose.foundation.layout.fillMaxSize
import kotlin.math.PI
import kotlin.math.sin
import android.content.Context
import android.os.Build
import com.microtag.R
import kotlin.math.max

// ---- Palette (roles: base = page/off, ink = text/on, accent = active) ----

/** Variable font axes; weight always comes from FontWeight. */
data class FlexAxes(
    val width: Float = 100f,      // wdth: 25 (very narrow) to 151 (very wide)
    val roundness: Float = 0f,    // ROND: 0 (sharp terminals) to 100 (fully round)
    val slant: Float = 0f,        // slnt: -10 (leaning) to 0 (upright)
    val opsz: Float = 18f         // opsz: 1 to 144, the size the letterforms are drawn for (small = sturdier)
)

/** Per-role variable font axis tuning. */
data class FlexTuning(
    val body: FlexAxes = FlexAxes(),
    val display: FlexAxes = FlexAxes(),
    val label: FlexAxes = FlexAxes()
)

data class TagPalette(
    val id: String,
    val name: String,
    val base: Color,
    val ink: Color,
    val accent: Color,
    val onAccent: Color,
    /** High-contrast accent tint for small text on [base]. */
    val accentText: Color = accent,
    val surface: Color,
    val pausedPoster: Color,
    val outline: Color,
    val dim: Color,
    val signal: Color = Color(0xFFFF4A2B),
    val paper: Color,
    val paperInk: Color,
    /** Optional secondary and tertiary accents (null on single-accent palettes). */
    val secondary: Color? = null,
    val tertiary: Color? = null,
    val extras: List<Color> = emptyList(),
    /** Optional subtle accent separate from tile fills (e.g. Graphite's orange strip). */
    val highlight: Color? = null
) {
    val isLight: Boolean get() = base.luminance() > 0.5f

    val supporting: List<Color> get() = if (extras.isNotEmpty()) extras else listOfNotNull(secondary, tertiary)
}

object TagPalettes {
    val Lime = TagPalette(
        id = "lime", name = "Lime",
        base = Color(0xFF000000), ink = Color(0xFFF6F6F6),
        accent = Color(0xFFCCFF00), onAccent = Color(0xFF000000),
        surface = Color(0xFF212329), pausedPoster = Color(0xFF101114),
        outline = Color(0xFFC3C9D4), dim = Color(0xFF6E737C),
        paper = Color(0xFFF6F6F6), paperInk = Color(0xFF000000)
    )

    val OldMoney = TagPalette(
        id = "oldmoney", name = "Old money",
        base = Color(0xFF0E1A14), ink = Color(0xFFEDE6D3),
        accent = Color(0xFFC9A24B), onAccent = Color(0xFF0E1A14),
        surface = Color(0xFF1F3128), pausedPoster = Color(0xFF1B2D23),
        outline = Color(0xFFA7A58F), dim = Color(0xFF6E7466),
        signal = Color(0xFFD9825B),
        paper = Color(0xFFEDE6D3), paperInk = Color(0xFF0E1A14),
        secondary = Color(0xFF8C2F39), tertiary = Color(0xFF3E5C7A),
        extras = listOf(Color(0xFF8C2F39), Color(0xFF3E5C7A), Color(0xFF2F4B3C), Color(0xFFEDE6D3))
    )

    /** Monochrome palette with reserved orange highlight. */
    val Graphite = TagPalette(
        id = "graphite", name = "Graphite",
        base = Color(0xFF0C0C0C), ink = Color(0xFFEDEDED),
        accent = Color(0xFFA6A6A6), onAccent = Color(0xFF0C0C0C),
        surface = Color(0xFF232323), pausedPoster = Color(0xFF1A1A1A),
        outline = Color(0xFF8A8A8A), dim = Color(0xFF5E5E5E),
        signal = Color(0xFFE5484D),
        paper = Color(0xFFEDEDED), paperInk = Color(0xFF0C0C0C),
        secondary = Color(0xFF7A7A7A), tertiary = Color(0xFF5C5C5C),
        highlight = Color(0xFFFF6A00)
    )

    /** Baseline Material 3 scheme; overridden on Android 12+ by dynamic system tones. */
    val Material = TagPalette(
        id = "material", name = "Material You",
        base = Color(0xFF1C1B1F), ink = Color(0xFFE6E1E5),
        accent = Color(0xFFD0BCFF), onAccent = Color(0xFF381E72),
        surface = Color(0xFF2B2930), pausedPoster = Color(0xFF322F37),
        outline = Color(0xFF938F99), dim = Color(0xFF7D7983),
        signal = Color(0xFFF2B8B5),
        paper = Color(0xFFE6E1E5), paperInk = Color(0xFF1C1B1F),
        secondary = Color(0xFFCCC2DC), tertiary = Color(0xFFEFB8C8)
    )

    val All = listOf(Lime, OldMoney, Graphite, Material)

    /** Legacy palette ID aliases. */
    private val legacy = mapOf(
        "atelier" to "oldmoney", "rouge" to "oldmoney", "maison" to "oldmoney", "sage" to "oldmoney",
        "signal" to "graphite", "vermilion" to "graphite", "red" to "graphite", "nothing" to "graphite", "verdant" to "lime", "dusk" to "material"
    )

    fun migrate(id: String?): String = legacy[id] ?: id ?: "lime"
    fun byId(id: String?): TagPalette = migrate(id).let { m -> All.firstOrNull { it.id == m } ?: Lime }
}

// ---- Typeface packs (res/font base names; missing weights fall back to Montserrat) ----

data class TypefacePack(
    val id: String,
    val name: String,
    val display: String? = null,
    val body: String? = null,
    val mono: String? = null,
    val flex: FlexTuning? = null
)

object TypefacePacks {
    val Sans = TypefacePack("sans", "Montserrat", mono = "dm_mono")

    val Flex = TypefacePack(
        "flex", "Google Sans Flex",
        display = "google_sans_flex", body = "google_sans_flex", mono = "google_sans_flex",
        flex = FlexTuning(
            body = FlexAxes(width = 100f, roundness = 60f, opsz = 16f),
            display = FlexAxes(width = 110f, roundness = 100f, opsz = 72f),
            label = FlexAxes(width = 90f, roundness = 40f, opsz = 12f)
        )
    )

    val Bodoni = TypefacePack("bodoni", "Bodoni Moda", display = "bodoni_moda", mono = "dm_mono")
    /** ID kept as "didot" for persisted preference compatibility. */
    val Didot = TypefacePack("didot", "Redaction 35", display = "redaction_35", mono = "dm_mono")
    val Playfair = TypefacePack("playfair", "Playfair", display = "playfair_display", mono = "dm_mono")
    val Instrument = TypefacePack("instrument", "Instrument Serif", display = "instrument_serif", mono = "dm_mono")

    val Dot = TypefacePack("dot", "Dot", display = "style", mono = "dm_mono")

    val All = listOf(Sans, Flex, Bodoni, Didot, Playfair, Instrument, Dot)
    fun byId(id: String?): TypefacePack = All.firstOrNull { it.id == id } ?: Sans

    /** Legacy typeface mappings for retired palette IDs. */
    fun legacyFor(oldPaletteId: String?): String = when (oldPaletteId) {
        "atelier" -> "bodoni"
        "rouge" -> "didot"
        "maison" -> "playfair"
        "dusk" -> "instrument"
        "material" -> "flex"
        else -> "sans"
    }
}

enum class Appearance(val id: String, val label: String) {
    Native("native", "Original"),     // each palette as designed
    Light("light", "Light"),          // every palette on a light base
    Dark("dark", "Dark"),             // every palette on a dark base
    System("system", "System");       // follow the phone

    fun next(): Appearance = values()[(ordinal + 1) % values().size]

    companion object {
        fun fromId(id: String?): Appearance = values().firstOrNull { it.id == id } ?: Native
    }
}

private fun contrastRatio(a: Color, b: Color): Float {
    val la = a.luminance()
    val lb = b.luminance()
    return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
}

/** Adjusts [c] toward black or white to meet [min]:1 contrast against [against]. */
private fun fitContrast(c: Color, against: Color, min: Float): Color {
    if (contrastRatio(c, against) >= min) return c
    val target = if (against.luminance() > 0.5f) Color.Black else Color.White
    var out = c
    for (i in 1..14) {
        out = lerp(c, target, i * 0.07f)
        if (contrastRatio(out, against) >= min) break
    }
    return out
}

/** Builds the opposite-brightness variant of a palette while preserving contrast. */
fun TagPalette.inverted(): TagPalette {
    val newBase = ink
    val newInk = base
    val dark = if (newBase.luminance() < newInk.luminance()) newBase else newInk
    val light = if (dark == newBase) newInk else newBase
    val newAccent = fitContrast(accent, newBase, 4.5f)
    return copy(
        base = newBase,
        ink = newInk,
        accent = newAccent,
        onAccent = if (contrastRatio(newAccent, dark) >= contrastRatio(newAccent, light)) dark else light,
        accentText = fitContrast(accentText, newBase, 4.5f),
        surface = lerp(newBase, newInk, 0.06f),
        pausedPoster = lerp(newBase, newInk, 0.09f),
        outline = lerp(newBase, newInk, 0.55f),
        dim = lerp(newBase, newInk, 0.40f),
        signal = fitContrast(signal, newBase, 3f),
        secondary = secondary?.let { fitContrast(it, newBase, 3f) },
        tertiary = tertiary?.let { fitContrast(it, newBase, 3f) },
        extras = extras.map { fitContrast(it, newBase, 2f) },
        highlight = highlight?.let { fitContrast(it, newBase, 3f) },
        paper = light,
        paperInk = dark
    )
}

fun TagPalettes.resolve(p: TagPalette, appearance: Appearance, systemDark: Boolean): TagPalette {
    val wantDark = when (appearance) {
        Appearance.Native -> return p
        Appearance.Light -> false
        Appearance.Dark -> true
        Appearance.System -> systemDark
    }
    return if (wantDark == !p.isLight) p else p.inverted()
}

/** Forces pure black base on dark palettes for OLED displays. */
fun TagPalette.amoled(): TagPalette = if (isLight) this else copy(base = Color.Black)

/** Returns dynamic Material You (light, dark) palettes on Android 12+, or null below. */
private fun systemMaterial(context: Context, baseline: TagPalette): Pair<TagPalette, TagPalette>? {
    if (Build.VERSION.SDK_INT < 31) return null
    fun c(id: Int) = Color(context.getColor(id))
    val dark = baseline.copy(
        base = c(android.R.color.system_neutral1_900), ink = c(android.R.color.system_neutral1_100),
        accent = c(android.R.color.system_accent1_200), onAccent = c(android.R.color.system_accent1_800),
        accentText = c(android.R.color.system_accent1_200),
        surface = c(android.R.color.system_neutral1_800),
        pausedPoster = c(android.R.color.system_neutral1_800),
        outline = c(android.R.color.system_neutral2_400), dim = c(android.R.color.system_neutral2_500),
        secondary = c(android.R.color.system_accent2_200), tertiary = c(android.R.color.system_accent3_200),
        signal = Color(0xFFF2B8B5),
        paper = c(android.R.color.system_neutral1_100), paperInk = c(android.R.color.system_neutral1_900)
    )
    val light = baseline.copy(
        base = c(android.R.color.system_neutral1_10), ink = c(android.R.color.system_neutral1_900),
        accent = c(android.R.color.system_accent1_600), onAccent = c(android.R.color.system_accent1_0),
        accentText = c(android.R.color.system_accent1_600),
        surface = c(android.R.color.system_neutral1_100),
        pausedPoster = c(android.R.color.system_neutral1_200),
        outline = c(android.R.color.system_neutral2_500), dim = c(android.R.color.system_neutral2_400),
        secondary = c(android.R.color.system_accent2_600), tertiary = c(android.R.color.system_accent3_600),
        signal = Color(0xFFB3261E),
        paper = c(android.R.color.system_neutral1_10), paperInk = c(android.R.color.system_neutral1_900)
    )
    return light to dark
}

private fun baselineLight(dark: TagPalette) = dark.copy(
    base = Color(0xFFFFFBFE), ink = Color(0xFF1C1B1F),
    accent = Color(0xFF6750A4), onAccent = Color(0xFFFFFFFF), accentText = Color(0xFF6750A4),
    surface = Color(0xFFF3EDF7), pausedPoster = Color(0xFFE7E0EC),
    outline = Color(0xFF79747E), dim = Color(0xFF938F99),
    secondary = Color(0xFF625B71), tertiary = Color(0xFF7D5260), signal = Color(0xFFB3261E),
    paper = Color(0xFFFFFBFE), paperInk = Color(0xFF1C1B1F)
)

object TagColors {
    private var _basePalette by mutableStateOf(TagPalettes.Lime)
    private var _appearance by mutableStateOf(Appearance.Native)
    private var _systemDark by mutableStateOf(true)
    private var _amoledOn by mutableStateOf(false)
    private var _microOn by mutableStateOf(true)
    private var _materialLight by mutableStateOf(baselineLight(TagPalettes.Material))
    private var _materialDark by mutableStateOf(TagPalettes.Material)
    private var _multicolourOn by mutableStateOf(false)
    private var _pack by mutableStateOf(TypefacePacks.Sans)

    private fun resolve(p: TagPalette, a: Appearance, sysDark: Boolean): TagPalette {
        val base = if (p.id == "material") {
            val dark = when (a) { Appearance.Light -> false; Appearance.Dark -> true; else -> sysDark }
            if (dark) _materialDark else _materialLight
        } else TagPalettes.resolve(p, a, sysDark)
        return if (_amoledOn) base.amoled() else base
    }

    private val _resolved by derivedStateOf { resolve(_basePalette, _appearance, _systemDark) }
    private val palette: TagPalette get() = _resolved

    val Lime: Color get() = palette.accent
    val Accent: Color get() = Lime

    val OnLime: Color get() = palette.onAccent

    val Secondary: Color get() = palette.secondary ?: Lime
    val Tertiary: Color get() = palette.tertiary ?: Lime
    val HasTones: Boolean get() = palette.secondary != null

    val MicroOn: Boolean get() = _microOn
    fun useMicro(on: Boolean) { _microOn = on }

    val AmoledOn: Boolean get() = _amoledOn
    fun useAmoled(on: Boolean) { _amoledOn = on }

    val Multicolour: Boolean get() = _multicolourOn
    fun useMulticolour(on: Boolean) { _multicolourOn = on }

    fun patch(i: Int): Color = if (_multicolourOn) tone(i % 3) else Lime

    fun tone(i: Int): Color = when (i) {
        1 -> Secondary
        2 -> Tertiary
        else -> Lime
    }

    fun onTone(i: Int): Color {
        if (i == 0) return OnLime
        val bg = tone(i)
        val dark = if (palette.base.luminance() < palette.ink.luminance()) palette.base else palette.ink
        val light = if (dark == palette.base) palette.ink else palette.base
        fun contrast(a: Color, b: Color): Float {
            val la = a.luminance(); val lb = b.luminance()
            return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
        }
        return if (contrast(bg, dark) >= contrast(bg, light)) dark else light
    }

    /** Series colour for charts/lists; steps alpha on single-accent palettes. */
    fun series(i: Int, alpha: Float = 1f): Color = if (HasTones) tone(i % 3) else Lime.copy(alpha = alpha)

    val AccentText: Color get() = palette.accentText

    val Black: Color get() = palette.base     // the base: page, off tiles, plates
    val White: Color get() = palette.ink      // ink: text, always-on tiles
    val Base: Color get() = palette.base
    val Ink: Color get() = palette.ink
    val Surface: Color get() = palette.surface
    val PausedPoster: Color get() = palette.pausedPoster
    val Outline: Color get() = palette.outline
    val Steel: Color get() = palette.outline
    val Highlight: Color? get() = palette.highlight

    val Signal: Color get() = palette.signal
    val Dim: Color get() = palette.dim
    val OnSignal: Color
        get() = if (palette.signal.luminance() > 0.4f) Color(0xFF14110F) else Color(0xFFF6F6F6)
    val Extras: List<Color> get() = palette.supporting
    val Name: String get() = palette.name
    val Flex: FlexTuning? get() = _pack.flex
    val BodyBase: String? get() = _pack.body
    val DisplayBase: String? get() = _pack.display
    val MonoBase: String? get() = _pack.mono
    val TypefaceId: String get() = _pack.id
    val Paper: Color get() = palette.paper
    val PaperInk: Color get() = palette.paperInk
    val IsLight: Boolean get() = palette.isLight
    val Id: String get() = palette.id

    fun usePalette(context: Context, id: String) {
        systemMaterial(context, TagPalettes.Material)?.let { (light, dark) ->
            _materialLight = light
            _materialDark = dark
        }
        _basePalette = TagPalettes.byId(id)
    }

    fun useTypeface(context: Context, id: String) {
        _pack = TypefacePacks.byId(id)
        TagFonts.apply(context, _pack)
    }

    fun useAppearance(id: String) { _appearance = Appearance.fromId(id) }
    val AppearanceId: String get() = _appearance.id

    fun setSystemDark(dark: Boolean) { if (_systemDark != dark) _systemDark = dark }

    fun preview(p: TagPalette): TagPalette = resolve(p, _appearance, _systemDark)
}

object TagMotion {
    var enabled by mutableStateOf(true)
    var haptics by mutableStateOf(true)

    /** Material 3 Expressive spring physics: spatial specs may overshoot; effects specs do not. */
    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    val scheme: MotionScheme = MotionScheme.expressive()

    fun <T> fastSpatial(): FiniteAnimationSpec<T> = if (enabled) scheme.fastSpatialSpec() else snap()
    fun <T> spatial(): FiniteAnimationSpec<T> = if (enabled) scheme.defaultSpatialSpec() else snap()
    fun <T> slowSpatial(): FiniteAnimationSpec<T> = if (enabled) scheme.slowSpatialSpec() else snap()
    fun <T> fastEffects(): FiniteAnimationSpec<T> = if (enabled) scheme.fastEffectsSpec() else snap()
    fun <T> effects(): FiniteAnimationSpec<T> = if (enabled) scheme.defaultEffectsSpec() else snap()
    fun <T> slowEffects(): FiniteAnimationSpec<T> = if (enabled) scheme.slowEffectsSpec() else snap()

    /** Non-bouncy spring for container transitions. */
    fun <T> smooth(): FiniteAnimationSpec<T> = if (enabled) spring(dampingRatio = 1f, stiffness = 320f) else snap()
}

// ---- Typography ----

private val MontserratBase = FontFamily(
    Font(R.font.montserrat_light, FontWeight.Light),
    Font(R.font.montserrat_medium, FontWeight.Medium),
    Font(R.font.montserrat_bold, FontWeight.Bold),
    Font(R.font.montserrat_black, FontWeight.Black)
)

/** Body/label family; resolves to the active typeface pack's body face. */
val Montserrat: FontFamily get() = TagFonts.body

/** Centred line-height style for consistent vertical metrics across fonts. */
@Composable
fun Modifier.capLift(drop: Float, size: TextUnit): Modifier {
    val density = LocalDensity.current
    return offset(y = with(density) { (-drop * size.value).sp.toDp() })
}

val TagLines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

object TagFonts {
    private var _bodyFamily by mutableStateOf<ComposeFontFamily>(MontserratBase)
    private var _displayFamily by mutableStateOf<ComposeFontFamily>(MontserratBase)
    private var _monoFamily by mutableStateOf<ComposeFontFamily>(MontserratBase)

    private var _dataFamily by mutableStateOf<ComposeFontFamily>(FontFamily.Monospace)

    var displayBase: String? = null
        private set

    val body: ComposeFontFamily get() = _bodyFamily
    val display: ComposeFontFamily get() = _displayFamily
    val mono: ComposeFontFamily get() = _monoFamily

    val data: ComposeFontFamily get() = _dataFamily

    val NoSynthesis = FontSynthesis.None

    fun apply(context: Context, p: TypefacePack) {
        val flex = p.flex
        fun face(base: String?, axes: FlexAxes?): ComposeFontFamily? = base?.let { b ->
            (if (axes != null) variableFamily(context, b, axes) else null) ?: family(context, b)
        }
        displayBase = p.display
        _bodyFamily = face(p.body, flex?.body) ?: MontserratBase
        _displayFamily = face(p.display, flex?.display) ?: _bodyFamily
        val customMono = face(p.mono, flex?.label)
        _monoFamily = customMono ?: _bodyFamily
        _dataFamily = if (flex != null) FontFamily.Monospace else (customMono ?: FontFamily.Monospace)
    }

    private val dropCache = HashMap<String, Float>()

    /** Vertical offset (in em) of cap height below line-box centre, measured at runtime. */
    fun capDrop(context: Context, base: String?): Float {
        val key = base ?: "montserrat"
        return dropCache.getOrPut(key) {
            runCatching {
                fun res(n: String) = context.resources.getIdentifier(n, "font", context.packageName)
                val id = listOf("${key}_black", "${key}_regular", key).map { res(it) }.firstOrNull { it != 0 }
                    ?: return@runCatching 0f
                val paint = android.graphics.Paint().apply { typeface = context.resources.getFont(id); textSize = 1000f }
                val fm = paint.fontMetrics
                val box = android.graphics.Rect().also { paint.getTextBounds("H", 0, 1, it) }
                val cap = -box.top.toFloat()
                (((-fm.ascent) - fm.descent) / 2f - cap / 2f) / 1000f
            }.getOrDefault(0f)
        }
    }

    fun displayPreview(context: Context, p: TypefacePack): ComposeFontFamily {
        val base = p.display ?: return MontserratBase
        val axes = p.flex?.display
        return (if (axes != null) variableFamily(context, base, axes) else null) ?: family(context, base) ?: MontserratBase
    }

    fun variableFamily(context: Context, base: String, axes: FlexAxes): ComposeFontFamily? {
        val id = context.resources.getIdentifier(base, "font", context.packageName)
        if (id == 0) return null
        fun font(w: FontWeight) = Font(
            id, w,
            variationSettings = FontVariation.Settings(
                FontVariation.weight(w.weight),
                FontVariation.width(axes.width),
                FontVariation.slant(axes.slant),
                FontVariation.Setting("ROND", axes.roundness),
                FontVariation.Setting("opsz", axes.opsz)
            )
        )
        return ComposeFontFamily(
            font(FontWeight.Light), font(FontWeight.Normal), font(FontWeight.Medium), font(FontWeight.Bold), font(FontWeight.Black)
        )
    }

    fun variationString(weight: Int, axes: FlexAxes): String =
        "'wght' $weight, 'wdth' ${axes.width}, 'slnt' ${axes.slant}, 'ROND' ${axes.roundness}, 'opsz' ${axes.opsz}"

    fun typeface(context: Context, base: String?, weights: List<String> = listOf("black", "bold", "regular", "")): android.graphics.Typeface? {
        if (base == null) return null
        for (w in weights) {
            val name = if (w.isEmpty()) base else "${base}_$w"
            val id = context.resources.getIdentifier(name, "font", context.packageName)
            if (id != 0) return androidx.core.content.res.ResourcesCompat.getFont(context, id)
        }
        return null
    }

    fun family(context: Context, base: String): ComposeFontFamily? {
        fun res(name: String) = context.resources.getIdentifier(name, "font", context.packageName)
        val fonts = buildList {
            listOf(
                "light" to FontWeight.Light, "regular" to FontWeight.Normal, "medium" to FontWeight.Medium,
                "bold" to FontWeight.Bold, "black" to FontWeight.Black
            ).forEach { (suffix, weight) ->
                res("${base}_$suffix").takeIf { it != 0 }?.let { add(Font(it, weight)) }
            }
            if (isEmpty()) res(base).takeIf { it != 0 }?.let { add(Font(it, FontWeight.Normal)) }
        }
        return if (fonts.isEmpty()) null else ComposeFontFamily(fonts)
    }
}

/** Text that shrinks to fit without wrapping mid-word. */
@Composable
fun FitText(
    text: AnnotatedString,
    style: TextStyle,
    modifier: Modifier = Modifier,
    minSize: TextUnit = 9.sp,
    contentAlignment: Alignment = Alignment.TopStart
) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier, contentAlignment = contentAlignment) {
        val maxW = if (constraints.hasBoundedWidth) constraints.maxWidth else Int.MAX_VALUE
        val fitted = remember(text, style, maxW) {
            val ratio = if (style.lineHeight.isSpecified && style.fontSize.isSpecified)
                style.lineHeight.value / style.fontSize.value else 0f
            fun at(size: Float) = style.copy(
                fontSize = size.sp,
                lineHeight = if (ratio > 0f) (size * ratio).sp else style.lineHeight
            )
            var size = style.fontSize.value
            while (size > minSize.value) {
                val width = measurer.measure(text = text, style = at(size), softWrap = false).size.width
                if (width <= maxW) break
                size *= 0.96f
            }
            at(size.coerceAtLeast(minSize.value))
        }
        Text(text, style = fitted, softWrap = false, maxLines = text.text.count { it == '\n' } + 1)
    }
}

@Composable
fun TagLabel(
    bold: String,
    light: String? = null,
    color: Color,
    modifier: Modifier = Modifier,
    size: TextUnit = 17.sp,
    align: TextAlign = TextAlign.Start,
    inline: Boolean = false
) {
    FitText(
        text = buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(bold) }
            if (light != null) {
                append(if (inline) " " else "\n")
                withStyle(SpanStyle(fontWeight = FontWeight.Medium)) { append(light) }
            }
        },
        style = TextStyle(
            fontFamily = Montserrat,
            fontSize = size,
            lineHeightStyle = TagLines, lineHeight = size * 1.12f,
            letterSpacing = (-0.2).sp,
            color = color,
            textAlign = align
        ),
        modifier = modifier,
        contentAlignment = when (align) {
            TextAlign.End -> Alignment.CenterEnd
            TextAlign.Center -> Alignment.Center
            else -> Alignment.CenterStart
        }
    )
}

@Composable
fun TagTheme(content: @Composable () -> Unit) {
    val systemDark = isSystemInDarkTheme()
    SideEffect { TagColors.setSystemDark(systemDark) }
    val scheme = if (TagColors.IsLight) {
        lightColorScheme(
            primary = TagColors.Lime,
            onPrimary = TagColors.OnLime,
            background = TagColors.Black,
            onBackground = TagColors.White,
            surface = TagColors.Black,
            onSurface = TagColors.White,
            surfaceContainerHigh = TagColors.Black,
            outline = TagColors.Outline
        )
    } else {
        darkColorScheme(
            primary = TagColors.Lime,
            onPrimary = TagColors.OnLime,
            background = TagColors.Black,
            onBackground = TagColors.White,
            surface = TagColors.Black,
            onSurface = TagColors.White,
            surfaceContainerHigh = TagColors.Black,
            outline = TagColors.Outline
        )
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

// ---- Shapes ----

object TagShapes {
    val Rect = RoundedCornerShape(22.dp)
    val Big = RoundedCornerShape(26.dp)
    val Pill = RoundedCornerShape(percent = 50)
    val Circle = CircleShape
    val CapLeft = RoundedCornerShape(topStartPercent = 50, bottomStartPercent = 50, topEndPercent = 0, bottomEndPercent = 0)
    val CapRight = RoundedCornerShape(topStartPercent = 0, bottomStartPercent = 0, topEndPercent = 50, bottomEndPercent = 50)
    val JoinLeft = RoundedCornerShape(topStart = CornerSize(50), bottomStart = CornerSize(50), topEnd = CornerSize(6.dp), bottomEnd = CornerSize(6.dp))
    val JoinRight = RoundedCornerShape(topStart = CornerSize(6.dp), bottomStart = CornerSize(6.dp), topEnd = CornerSize(50), bottomEnd = CornerSize(50))
}

// ---- Haptics ----

enum class Tick { Press, On, Off, Detent, Confirm, Minor }

fun View.tick(kind: Tick) {
    if (!TagMotion.haptics) return
    performHapticFeedback(
        when (kind) {
            Tick.Press -> HapticFeedbackConstants.CONTEXT_CLICK
            Tick.On -> HapticFeedbackConstants.TOGGLE_ON
            Tick.Off -> HapticFeedbackConstants.TOGGLE_OFF
            Tick.Detent -> HapticFeedbackConstants.SEGMENT_TICK
            Tick.Confirm -> HapticFeedbackConstants.CONFIRM
            // the lightest tick: between the marks of a dial
            Tick.Minor -> if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.SEGMENT_FREQUENT_TICK else HapticFeedbackConstants.CLOCK_TICK
        }
    )
}

// ---- Layout grid ----

val TagGap = 18.dp

data class CellData(
    val col: Float,
    val row: Float,
    val w: Float = 1f,
    val h: Float = 1f,
    val outset: Dp = 0.dp
) : ParentDataModifier {
    override fun Density.modifyParentData(parentData: Any?): Any = this@CellData
}

fun Modifier.cell(col: Float, row: Float, w: Float = 1f, h: Float = 1f, outset: Dp = 0.dp): Modifier =
    this.then(CellData(col, row, w, h, outset))

fun Modifier.cell(col: Int, row: Int, w: Int = 1, h: Int = 1, outset: Dp = 0.dp): Modifier =
    cell(col.toFloat(), row.toFloat(), w.toFloat(), h.toFloat(), outset)

@Composable
fun TagGrid(
    modifier: Modifier = Modifier,
    columns: Int = 4,
    gap: Dp = TagGap,
    content: @Composable () -> Unit
) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val g = gap.roundToPx().toFloat()
        val cell = (constraints.maxWidth - g * (columns - 1)) / columns
        var rows = 0f
        val placed = measurables.map { m ->
            val d = m.parentData as? CellData ?: CellData(0f, 0f)
            rows = max(rows, d.row + d.h)
            val o = d.outset.roundToPx()
            val w = (d.w * cell + (d.w - 1f) * g).roundToInt() + 2 * o
            val h = (d.h * cell + (d.h - 1f) * g).roundToInt() + 2 * o
            Triple(m.measure(Constraints.fixed(w.coerceAtLeast(0), h.coerceAtLeast(0))), d, o)
        }
        val height = if (rows <= 0f) 0 else (rows * cell + (rows - 1f) * g).roundToInt()
        layout(constraints.maxWidth, height) {
            placed.forEach { (p, d, o) ->
                p.place((d.col * (cell + g)).roundToInt() - o, (d.row * (cell + g)).roundToInt() - o)
            }
        }
    }
}

/** Draws a framed tile group with an optional top-edge label tab. */
@Composable
fun TagFrame(
    label: String, color: Color, modifier: Modifier = Modifier, labelBias: Float = 0f, note: String? = null,
    bleed: Dp = 0.dp,
    panelRadius: Dp = 10.dp
) {
    // A panel in the surface colour behind the group says which tiles belong together, and a small tab on its top edge
    val panel = TagColors.Surface
    Box(
        modifier.drawBehind {
            val b = bleed.toPx()
            val r = panelRadius.toPx()
            drawRoundRect(panel, Offset(-b, 0f), Size(size.width + 2 * b, size.height), CornerRadius(if (b > 0f) 0f else r))
        }
    ) {
        Row(
            modifier = Modifier
                .align(BiasAlignment(labelBias, -1f))
                .layout { measurable, constraints ->
                    val p = measurable.measure(constraints.copy(minHeight = 0, maxHeight = androidx.compose.ui.unit.Constraints.Infinity))
                    layout(p.width, 0) { p.place(0, -p.height) }
                }
                .clip(androidx.compose.ui.graphics.RectangleShape)
                .background(tabFill())
                .padding(horizontal = 11.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label.uppercase(),
                style = TextStyle(fontFamily = TagFonts.data, fontWeight = FontWeight.Bold, fontSize = 11.sp, lineHeightStyle = TagLines, lineHeight = 14.sp, letterSpacing = 1.4.sp, color = tabInk())
            )
            if (note != null) Text(
                text = note.uppercase(),
                modifier = Modifier.padding(start = 8.dp),
                style = TextStyle(fontFamily = TagFonts.data, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeightStyle = TagLines, lineHeight = 14.sp, letterSpacing = 1.2.sp, color = tabInk().copy(alpha = 0.6f))
            )
        }
    }
}

// ---- Tile ----

enum class TileState { Off, On, Static, Signal }

val LocalTileTone = compositionLocalOf { 0 }

/** Overrides active accent within [content] when multicolour tiles are enabled (or [always] is true). */
@Composable
fun TileTone(tone: Int, always: Boolean = false, content: @Composable () -> Unit) {
    val effective = if (always || TagColors.Multicolour) tone else 0
    CompositionLocalProvider(LocalTileTone provides effective, content = content)
}

private fun fillOf(state: TileState, tone: Int): Color = when (state) {
    TileState.On -> TagColors.tone(tone)
    TileState.Off -> TagColors.Black
    TileState.Static -> TagColors.White
    TileState.Signal -> TagColors.Signal
}

private fun fgOf(state: TileState, tone: Int): Color = when (state) {
    TileState.Off -> TagColors.White
    TileState.On -> TagColors.onTone(tone)
    TileState.Static -> TagColors.Black
    TileState.Signal -> TagColors.OnSignal
}

private fun edgeOf(state: TileState, tone: Int): Color =
    if (state == TileState.Off) TagColors.Outline else fillOf(state, tone)

object TagEase { val Reveal = CubicBezierEasing(0.2f, 0f, 0f, 1f) }

private const val FLOOD_EDGE = 0.22f

private const val FLOOD_GRAIN_PX = 1f

/** Radial speckled dissolve shader expanding from the touch point. */
private const val FLOOD_AGSL = """
uniform float2 touch;
uniform float reach;
uniform float prog;
uniform float grain;
uniform float band;
layout(color) uniform half4 fromColor;
layout(color) uniform half4 toColor;

float hash(float2 p) {
    float3 p3 = fract(float3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

half4 main(float2 fragCoord) {
    float d = distance(fragCoord, touch) / reach;
    float n = hash(floor(fragCoord / grain));
    float t = prog * (1.0 + band);
    float covered = clamp((t - d) / band, 0.0, 1.0);
    half m = half(step(n, covered));
    return mix(fromColor, toColor, m);
}
"""

/** Interactive tile container with press squish, dissolve fill transition, and staggered entrance. */
@Composable
fun TagTile(
    modifier: Modifier = Modifier,
    shape: Shape = TagShapes.Rect,
    state: TileState,
    onClick: (() -> Unit)? = null,
    /** Hides the top border edge so stacked tiles read as a single joined shape. */
    eraseTopBetweenCaps: Boolean = false,
    content: @Composable BoxScope.(fg: Color) -> Unit
) {
    val view = LocalView.current
    val ctx = LocalContext.current
    val density = LocalDensity.current
    val tone = LocalTileTone.current
    val systemScale = remember {
        Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }
    val animate = TagMotion.enabled && systemScale > 0f

    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val press by animateFloatAsState(
        targetValue = if (pressed && animate) 0.94f else 1f,
        animationSpec = TagMotion.fastSpatial(),
        label = "press"
    )

    var base by remember { mutableStateOf(state) }
    var target by remember { mutableStateOf(state) }
    val reveal = remember { Animatable(1f) }
    var origin by remember { mutableStateOf(Offset.Unspecified) }
    var tileSize by remember { mutableStateOf(IntSize.Zero) }
    LaunchedEffect(state) {
        if (state != target) {
            if (!animate) {
                base = state; target = state; reveal.snapTo(1f)
            } else {
                base = target
                target = state
                reveal.snapTo(0f)
                reveal.animateTo(1f, tween(520, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)))
                base = state
            }
            origin = Offset.Unspecified   // programmatic changes flood from the centre
        }
    }

    val t = reveal.value
    val o = if (origin.isSpecified) origin else Offset(tileSize.width / 2f, tileSize.height / 2f)
    val far = hypot(maxOf(o.x, tileSize.width - o.x), maxOf(o.y, tileSize.height - o.y)).coerceAtLeast(1f)
    val toCentre = hypot(tileSize.width / 2f - o.x, tileSize.height / 2f - o.y)
    val crossAt = (toCentre / far + FLOOD_EDGE * 0.5f) / (1f + FLOOD_EDGE)
    val mix = if (base == target) 1f else ((t - (crossAt - 0.1f)) / 0.2f).coerceIn(0f, 1f)
    val fg = lerp(fgOf(base, tone), fgOf(target, tone), mix)
    val edgeColor = lerp(edgeOf(base, tone), edgeOf(target, tone), mix)

    val shader = remember { RuntimeShader(FLOOD_AGSL) }

    val enter = remember { Animatable(0f) }
    var enterDelay by remember { mutableLongStateOf(-1L) }
    LaunchedEffect(enterDelay) {
        if (enterDelay >= 0) {
            if (!animate) enter.snapTo(1f) else {
                delay(enterDelay)
                enter.animateTo(1f, spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessLow))
            }
        }
    }

    Box(
        modifier = modifier
            .onGloballyPositioned { c ->
                tileSize = c.size
                if (enterDelay < 0) {
                    val pos = c.positionInRoot()
                    enterDelay = ((pos.y + pos.x * 0.35f) / density.density * 0.3f).toLong().coerceIn(0L, 420L)
                }
            }
            .graphicsLayer {
                val e = enter.value
                val s = press * (0.88f + 0.12f * e)
                scaleX = s
                scaleY = s
                alpha = e.coerceIn(0f, 1f)
                translationY = (1f - e) * 36f
            }
            .clip(shape)
            .drawBehind {
                val p = reveal.value
                if (p >= 1f) {
                    drawRect(fillOf(target, tone))
                } else {
                    val origin2 = if (origin.isSpecified) origin else center
                    val far2 = hypot(maxOf(origin2.x, size.width - origin2.x), maxOf(origin2.y, size.height - origin2.y))
                    shader.setFloatUniform("touch", origin2.x, origin2.y)
                    shader.setFloatUniform("reach", far2.coerceAtLeast(1f))
                    shader.setFloatUniform("prog", p)
                    shader.setFloatUniform("grain", FLOOD_GRAIN_PX)
                    shader.setFloatUniform("band", FLOOD_EDGE)
                    shader.setColorUniform("fromColor", fillOf(base, tone).toArgb())
                    shader.setColorUniform("toColor", fillOf(target, tone).toArgb())
                    drawRect(ShaderBrush(shader))
                }
            }
            .drawWithContent {
                drawContent()
                if (eraseTopBetweenCaps) {
                    val r = size.height / 2f
                    drawRect(fillOf(target, tone), Offset(r, 0f), Size((size.width - 2f * r).coerceAtLeast(0f), 2.dp.toPx()))
                }
            }
            .border(2.dp, edgeColor, shape)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    origin = down.position
                }
            }
            .then(
                if (onClick != null) Modifier
                    .semantics {
                        if (state == TileState.On || state == TileState.Off) toggleableState = ToggleableState(state == TileState.On)
                    }
                    .clickable(
                        interactionSource = source,
                        indication = null,
                        role = if (state == TileState.On || state == TileState.Off) Role.Switch else Role.Button
                    ) {
                        view.tick(
                            when (state) {
                                TileState.Off -> Tick.On
                                TileState.On -> Tick.Off
                                TileState.Static, TileState.Signal -> Tick.Press
                            }
                        )
                        onClick()
                    }
                else Modifier
            )
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val v = reveal.value
                    val pop = if (v < 1f) 1f + 0.06f * sin(PI.toFloat() * v) else 1f
                    scaleX = pop
                    scaleY = pop
                }
        ) { content(fg) }
    }
}

@Composable
fun TagIcon(res: Int, tint: Color, modifier: Modifier = Modifier, size: Dp = 26.dp) {
    Icon(painterResource(res), contentDescription = null, tint = tint, modifier = modifier.size(size))
}

@Composable
fun ChevronButton(open: Boolean, tint: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val view = LocalView.current
    val rot by animateFloatAsState(
        if (open) 90f else 0f,
        TagMotion.spatial(),
        label = "chevron"
    )
    Box(
        modifier = modifier
            .size(36.dp)
            .clip(CircleShape)
            .clickable { view.tick(Tick.Press); onClick() },
        contentAlignment = Alignment.Center
    ) {
        TagIcon(R.drawable.ic_chevron_right, tint, Modifier.rotate(rot), size = 20.dp)
    }
}

@Composable
fun TagSwitch(
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    trackOn: Color = TagColors.tone(LocalTileTone.current),
    thumbOn: Color = TagColors.onTone(LocalTileTone.current),
    trackOff: Color = TagColors.White,
    thumbOff: Color = TagColors.Black
) {
    val view = LocalView.current
    val x by animateDpAsState(
        if (checked) 22.dp else 0.dp,
        TagMotion.fastSpatial(),
        label = "thumb"
    )
    val track by animateColorAsState(if (checked) trackOn else trackOff, label = "track")
    val thumb by animateColorAsState(if (checked) thumbOn else thumbOff, label = "thumbColor")
    Box(
        modifier = modifier
            .size(width = 52.dp, height = 30.dp)
            .clip(CircleShape)
            .background(track)
            .clickable {
                view.tick(if (checked) Tick.Off else Tick.On)
                onChange(!checked)
            }
            .padding(4.dp)
    ) {
        Box(
            Modifier
                .offset(x = x)
                .size(22.dp)
                .clip(CircleShape)
                .background(thumb)
        )
    }
}

// ---- Connected button/row groups ----

class PressCornerShape(
    private val tl: Dp, private val tr: Dp, private val br: Dp, private val bl: Dp, private val t: Float
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val full = min(size.width, size.height) / 2f
        fun r(d: Dp): CornerRadius {
            val from = with(density) { d.toPx() }.coerceAtMost(full)
            val v = from + (full - from) * t
            return CornerRadius(v, v)
        }
        return Outline.Rounded(RoundRect(0f, 0f, size.width, size.height, r(tl), r(tr), r(br), r(bl)))
    }
}

@Composable
fun pressMorph(source: InteractionSource): Float {
    val pressed by source.collectIsPressedAsState()
    val t by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = if (TagMotion.enabled) spring(dampingRatio = 0.55f, stiffness = 650f) else snap(),
        label = "pressMorph"
    )
    return t
}

fun connectedShape(index: Int, count: Int): Shape {
    val big = CornerSize(22.dp)
    val small = CornerSize(6.dp)
    val top = if (index == 0) big else small
    val bottom = if (index == count - 1) big else small
    return RoundedCornerShape(topStart = top, topEnd = top, bottomEnd = bottom, bottomStart = bottom)
}
