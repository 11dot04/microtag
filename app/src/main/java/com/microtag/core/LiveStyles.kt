package com.microtag.core

import android.app.Notification
import android.os.Build
import android.text.SpannableString
import android.text.Spanned
import android.util.Log

/** One line of a MetricStyle card: a short value and what it is. */
data class MetricSpec(val label: String, val value: String, val tone: Int = Tone.NONE)

/** Android 17's semantic colours. The numbers are the platform's SEMANTIC_STYLE_* values. */
object Tone {
    const val NONE = 0
    const val INFO = 1
    const val SAFE = 2
    const val CAUTION = 3
    const val DANGER = 4
}

/**
 * The Android 17 notification APIs, reached by reflection so a missing or renamed method costs a colour, never the build
 * or the capsule. Everything here does nothing below API 37.
 */
object LiveStyles {
    private const val TAG = "MicrotagLive"
    val supported: Boolean get() = Build.VERSION.SDK_INT >= 37

    /** [text] in a semantic colour, or unchanged where that is not available. */
    fun tinted(text: CharSequence, tone: Int): CharSequence {
        if (!supported || tone == Tone.NONE || text.isEmpty()) return text
        return try {
            val span = Notification::class.java
                .getMethod("createSemanticStyleAnnotation", Int::class.javaPrimitiveType)
                .invoke(null, tone)
            SpannableString(text).apply { setSpan(span, 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
        } catch (e: Exception) {
            Log.w(TAG, "semantic colour unavailable: ${e.message}")
            text
        }
    }

    fun tintSegment(segment: Any, tone: Int) {
        if (!supported || tone == Tone.NONE) return
        runCatching { segment.javaClass.getMethod("setSemanticStyle", Int::class.javaPrimitiveType).invoke(segment, tone) }
            .onFailure { Log.w(TAG, "segment colour not set: ${it.message}") }
    }

    /** Puts up to three [metrics] on the card as a MetricStyle. False when it could not, so the plain card stays. */
    fun applyMetrics(builder: Notification.Builder, metrics: List<MetricSpec>): Boolean {
        if (!supported || metrics.isEmpty()) return false
        return try {
            val styleCls = Class.forName("android.app.Notification\$MetricStyle")
            val metricCls = Class.forName("android.app.Notification\$Metric")
            val valueCls = Class.forName("android.app.Notification\$Metric\$MetricValue")
            val textCls = Class.forName("android.app.Notification\$Metric\$FixedText")
            val style = styleCls.getConstructor().newInstance()
            val metric = metricCls.getConstructor(valueCls, CharSequence::class.java, Int::class.javaPrimitiveType)
            val fixed = textCls.getConstructor(CharSequence::class.java)
            val add = styleCls.getMethod("addMetric", metricCls)
            metrics.take(3).forEach { add.invoke(style, metric.newInstance(fixed.newInstance(it.value), it.label, it.tone)) }
            builder.setStyle(style as Notification.Style)
            true
        } catch (e: Exception) {
            Log.w(TAG, "MetricStyle unavailable: ${e.message}")
            false
        }
    }
}
