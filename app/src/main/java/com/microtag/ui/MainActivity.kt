package com.microtag.ui

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import com.microtag.ai.Ai
import com.microtag.core.MicrotagPrefs
import com.microtag.meds.MedScheduler
import com.microtag.rules.RuleEngine
import com.microtag.shizuku.ShizukuBridge

private enum class Screen { Onboarding, Dashboard, Inspect, Priority, Pin, Moments, Rules, Meds, Ai, Settings, Stats, Logs, Search }

/** Screens opened from a dashboard tile that grow out of it. Matches the keys on the tiles. */
private fun containerKey(s: Screen): String? = when (s) {
    Screen.Pin, Screen.Moments, Screen.Rules, Screen.Meds, Screen.Ai -> "screen-${s.name}"
    else -> null
}

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        RuleEngine.init(applicationContext)
        ShizukuBridge.init(applicationContext)
        Ai.init(applicationContext)
        // Keep the next medicine alarm set whenever the app is opened (boot and updates also do this on their own).
        MedScheduler.reschedule(applicationContext)

        // Apply saved look-and-feel before the first frame, so there is no lime flash.
        val settings = TagSettings(applicationContext)
        TagColors.applySettings(applicationContext, settings)
        TagMotion.enabled = !settings.reducedMotion
        TagMotion.haptics = settings.haptics

        setContent {
            TagTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val prefs = remember { MicrotagPrefs(applicationContext) }
                    var screen by remember {
                        mutableStateOf(if (prefs.hasCompletedOnboarding) Screen.Dashboard else Screen.Onboarding)
                    }

                    // Onboarding sits on the accent colour, and so does the top of the dashboard until you scroll.
                    var dashboardLight by remember { mutableStateOf(false) }
                    // The AI screen is reached from the dashboard and from Rules; back goes to whichever opened it.
                    var aiBack by remember { mutableStateOf(Screen.Dashboard) }
                    // Set when Rules was opened from a Logs entry; back then returns to Logs.
                    var rulePrefill by remember { mutableStateOf<RulePrefill?>(null) }
                    val lightBackdrop = when (screen) {
                        Screen.Onboarding -> TagColors.Lime.luminance() > 0.5f
                        Screen.Dashboard -> dashboardLight
                        // Sub-screens sit on the base colour, so a light palette needs dark bar icons.
                        else -> TagColors.IsLight
                    }
                    LaunchedEffect(lightBackdrop) {
                        val clear = AndroidColor.TRANSPARENT
                        val style = if (lightBackdrop) SystemBarStyle.light(clear, clear) else SystemBarStyle.dark(clear)
                        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                    }

                    SharedTransitionLayout {
                    CompositionLocalProvider(LocalSharedScope provides this@SharedTransitionLayout) {
                    AnimatedContent(
                        targetState = screen,
                        transitionSpec = {
                            // Each screen grows out of the thing that opened it, and shrinks back into it.
                            fun origin(screen: Screen) = when (screen) {
                                Screen.Stats -> TransformOrigin(if (TagHand.right) 0.15f else 0.85f, 0.78f)      // the numeral
                                Screen.Settings -> TransformOrigin(if (TagHand.right) 0.9f else 0.1f, 0.82f)   // the floating gear
                                Screen.Search -> TransformOrigin(if (TagHand.right) 0.4f else 0.6f, 0.95f)    // the search pill
                                Screen.Logs -> TransformOrigin(if (TagHand.right) 0.9f else 0.1f, 0.86f)       // the floating menu
                                Screen.Inspect -> TransformOrigin(0.80f, 0.72f)    // the Inspect tiles
                                Screen.Priority -> TransformOrigin(0.30f, 0.30f)   // the button on Inspect
                                Screen.Rules -> TransformOrigin(0.25f, 0.90f)      // the big Rules tile, bottom left
                                Screen.Pin -> TransformOrigin(0.75f, 0.88f)        // the Pin tile, above Meds on the right
                                Screen.Meds -> TransformOrigin(0.75f, 0.94f)       // the Meds tile under it
                                Screen.Ai -> TransformOrigin(0.50f, 0.98f)         // the AI tile, full width
                                Screen.Moments -> TransformOrigin(0.50f, 0.995f)   // the Moments tile at the very foot
                                else -> TransformOrigin.Center
                            }
                            // A tile and its screen share bounds: the geometry is done there, so only fade here.
                            val container = setOf(Screen.Pin, Screen.Moments, Screen.Rules, Screen.Meds, Screen.Ai)
                            if ((initialState == Screen.Dashboard && targetState in container) ||
                                (targetState == Screen.Dashboard && initialState in container)
                            ) {
                                fadeIn(TagMotion.effects()) togetherWith fadeOut(TagMotion.fastEffects())
                            } else if (targetState == Screen.Dashboard) {
                                (fadeIn(TagMotion.effects()) + scaleIn(
                                    initialScale = 0.94f,
                                    animationSpec = TagMotion.spatial()
                                )) togetherWith (fadeOut(TagMotion.fastEffects()) + scaleOut(
                                    targetScale = 0.25f,
                                    transformOrigin = origin(initialState),
                                    animationSpec = TagMotion.fastSpatial()
                                ))
                            } else {
                                (fadeIn(TagMotion.effects()) + scaleIn(
                                    initialScale = 0.25f,
                                    transformOrigin = origin(targetState),
                                    animationSpec = TagMotion.spatial()
                                )) togetherWith fadeOut(TagMotion.fastEffects())
                            }
                        },
                        label = "ScreenSwitch"
                    ) { s ->
                        CompositionLocalProvider(LocalContentScope provides this@AnimatedContent) {
                        Box(Modifier.fillMaxSize().containerBounds(containerKey(s), TagShapes.Big)) {
                        when (s) {
                            Screen.Onboarding -> OnboardingScreen(onFinish = {
                                prefs.hasCompletedOnboarding = true
                                screen = Screen.Dashboard
                            })
                            Screen.Dashboard -> DashboardScreen(
                                prefs = prefs,
                                onOpenInspect = { screen = Screen.Inspect },
                                onOpenPin = { screen = Screen.Pin },
                                onOpenMoments = { screen = Screen.Moments },
                                onOpenRules = { rulePrefill = null; screen = Screen.Rules },
                                onOpenMeds = { screen = Screen.Meds },
                                onOpenAi = { aiBack = Screen.Dashboard; screen = Screen.Ai },
                                onOpenSettings = { screen = Screen.Settings },
                                onOpenStats = { screen = Screen.Stats },
                                onOpenLogs = { SearchJump.clear(); screen = Screen.Logs },
                                onOpenSearch = { screen = Screen.Search },
                                onBackdropChange = { dashboardLight = it }
                            )
                            Screen.Inspect -> InspectScreen(onBack = { screen = Screen.Dashboard }, onOpenPriority = { screen = Screen.Priority })
                            Screen.Priority -> PriorityScreen(onBack = { screen = Screen.Inspect })
                            Screen.Pin -> PinScreen(onBack = { screen = Screen.Dashboard })
                            Screen.Moments -> MomentsScreen(onBack = { screen = Screen.Dashboard })
                            Screen.Rules -> RulesScreen(
                                onBack = { if (rulePrefill != null) { rulePrefill = null; screen = Screen.Logs } else screen = Screen.Dashboard },
                                onOpenAi = { aiBack = Screen.Rules; screen = Screen.Ai },
                                prefill = rulePrefill
                            )
                            Screen.Meds -> MedsScreen(onBack = { screen = Screen.Dashboard })
                            Screen.Ai -> AiSettingsScreen(onBack = { screen = aiBack })
                            Screen.Stats -> StatsScreen(prefs = prefs, onBack = { screen = Screen.Dashboard })
                            Screen.Logs -> LogsScreen(
                                onBack = { screen = Screen.Dashboard },
                                initialApps = SearchJump.logApps,
                                initialQuery = SearchJump.logQuery,
                                onNotThis = { e ->
                                    val label = runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(e.pkg, 0)).toString() }.getOrDefault(e.pkg)
                                    rulePrefill = RulePrefill(e.pkg, label, e.title, e.text, ruleId = e.ruleId)
                                    screen = Screen.Rules
                                },
                                onBuildRule = { e ->
                                    val label = runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(e.pkg, 0)).toString() }.getOrDefault(e.pkg)
                                    rulePrefill = RulePrefill(e.pkg, label, e.title, e.text)
                                    screen = Screen.Rules
                                }
                            )
                            Screen.Search -> SearchScreen(
                                onBack = { screen = Screen.Dashboard },
                                onOpen = { d ->
                                    SearchJump.go(d)
                                    screen = when (d.screen) {
                                        SearchTarget.Dashboard -> Screen.Dashboard
                                        SearchTarget.Settings -> Screen.Settings
                                        SearchTarget.Inspect -> Screen.Inspect
                                        SearchTarget.Pin -> Screen.Pin
                                        SearchTarget.Moments -> Screen.Moments
                                        SearchTarget.Rules -> { rulePrefill = null; Screen.Rules }
                                        SearchTarget.Meds -> Screen.Meds
                                        SearchTarget.Ai -> { aiBack = Screen.Dashboard; Screen.Ai }
                                        SearchTarget.Stats -> Screen.Stats
                                        SearchTarget.Logs -> Screen.Logs
                                    }
                                }
                            )
                            Screen.Settings -> SettingsScreen(
                                onBack = { screen = Screen.Dashboard },
                                // Replaying the intro never clears the saved "done" flag.
                                onReplayIntro = { screen = Screen.Onboarding }
                            )
                        }
                        }
                        }
                    }
                    }
                    }
                }
            }
        }
    }
}
