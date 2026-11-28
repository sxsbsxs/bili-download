package com.sxsbsxs.bilivdl.ui

import kotlin.math.hypot

internal data class DanmakuMotionPoint(
    val x: Float,
    val y: Float
)

internal data class SpecialDanmakuMotion(
    val text: String,
    val startX: Float,
    val startY: Float,
    val endX: Float,
    val endY: Float,
    val alphaFrom: Float,
    val alphaTo: Float,
    val durationMs: Long,
    val translationDurationMs: Long,
    val delayMs: Long,
    val rotationZ: Float,
    val rotationY: Float,
    val noStroke: Boolean,
    val quadraticEaseOut: Boolean,
    val pathPoints: List<DanmakuMotionPoint>
)

internal object SpecialDanmakuMotionParser {
    private val svgPointPattern = Regex(
        """([ML])\s*(-?(?:\d+(?:\.\d*)?|\.\d+))\s*,\s*(-?(?:\d+(?:\.\d*)?|\.\d+))""",
        RegexOption.IGNORE_CASE
    )

    /** Parse Bilibili's advanced danmaku array without interpreting unsupported font data. */
    fun parse(raw: String): SpecialDanmakuMotion? = runCatching {
        val json = org.json.JSONArray(raw)
        val values = List(json.length()) { index -> json.optString(index) }
        parseValues(values)
    }.getOrNull()

    fun parseValues(values: List<String>): SpecialDanmakuMotion? {
        if (values.size < 5 || values[4].isBlank()) return null
        fun value(index: Int): String = values.getOrNull(index).orEmpty()
        fun float(index: Int, default: Float): Float = value(index).toFloatOrNull() ?: default

        val alphaParts = value(2).ifBlank { "1" }.split('-', limit = 2)
        val alphaFrom = (alphaParts.firstOrNull()?.toFloatOrNull() ?: 1f).coerceIn(0f, 1f)
        val alphaTo = (alphaParts.getOrNull(1)?.toFloatOrNull() ?: alphaFrom).coerceIn(0f, 1f)
        val durationMs = ((float(3, 5f) * 1000f).toLong()).coerceIn(250L, 60_000L)
        val startX = float(0, 0.5f)
        val startY = float(1, 0.5f)
        val endX = float(7, startX)
        val endY = float(8, startY)
        val translationDuration = value(9).toLongOrNull()
            ?.takeIf { it > 0L } ?: durationMs
        val delay = value(10).toLongOrNull()?.coerceAtLeast(0L) ?: 0L
        val path = value(14).takeIf { it.isNotBlank() }?.let(::parseSvgLinePath).orEmpty()

        return SpecialDanmakuMotion(
            text = value(4),
            startX = startX,
            startY = startY,
            endX = endX,
            endY = endY,
            alphaFrom = alphaFrom,
            alphaTo = alphaTo,
            durationMs = durationMs,
            translationDurationMs = translationDuration,
            delayMs = delay,
            rotationZ = float(5, 0f),
            rotationY = float(6, 0f),
            noStroke = value(11).equals("true", ignoreCase = true),
            quadraticEaseOut = value(13) == "0",
            pathPoints = path
        )
    }

    /**
     * Bilibili's special path is an SVG-like M/L polyline. Curves and other SVG
     * commands are rejected instead of being silently interpreted incorrectly.
     */
    fun parseSvgLinePath(raw: String): List<DanmakuMotionPoint> {
        val source = raw.trim()
        if (source.isEmpty()) return emptyList()
        val matches = svgPointPattern.findAll(source).toList()
        if (matches.size < 2 || !matches.first().groupValues[1].equals("M", true)) {
            return emptyList()
        }
        if (matches.drop(1).any { !it.groupValues[1].equals("L", true) }) return emptyList()
        val residue = svgPointPattern.replace(source, "")
            .filterNot { it.isWhitespace() || it == ',' || it == ';' }
        if (residue.isNotEmpty()) return emptyList()

        return matches.mapNotNull { match ->
            val x = match.groupValues[2].toFloatOrNull()
            val y = match.groupValues[3].toFloatOrNull()
            if (x == null || y == null || !x.isFinite() || !y.isFinite()) null
            else DanmakuMotionPoint(x, y)
        }.takeIf { it.size == matches.size }.orEmpty()
    }

    fun easedProgress(progress: Float, quadraticEaseOut: Boolean): Float {
        val t = progress.coerceIn(0f, 1f)
        return if (quadraticEaseOut) 1f - (1f - t) * (1f - t) else t
    }

    /** Interpolate along a polyline with time apportioned by each segment's length. */
    fun positionAt(motion: SpecialDanmakuMotion, progress: Float): DanmakuMotionPoint {
        val points = motion.pathPoints.takeIf { it.size >= 2 }
            ?: listOf(
                DanmakuMotionPoint(motion.startX, motion.startY),
                DanmakuMotionPoint(motion.endX, motion.endY)
            )
        val t = progress.coerceIn(0f, 1f)
        val lengths = points.zipWithNext { a, b -> hypot(b.x - a.x, b.y - a.y) }
        val totalLength = lengths.sum()
        if (totalLength <= 0f) return points.first()

        val distance = totalLength * t
        var traversed = 0f
        for (index in lengths.indices) {
            val segmentLength = lengths[index]
            val start = points[index]
            val end = points[index + 1]
            if (distance <= traversed + segmentLength || index == lengths.lastIndex) {
                val local = if (segmentLength <= 0f) 0f
                    else ((distance - traversed) / segmentLength).coerceIn(0f, 1f)
                return DanmakuMotionPoint(
                    start.x + (end.x - start.x) * local,
                    start.y + (end.y - start.y) * local
                )
            }
            traversed += segmentLength
        }
        return points.last()
    }
}
