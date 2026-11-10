package com.tappyai.app.reviews.video.overlay

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlin.math.abs
import kotlin.math.floor

/**
 * Explore video text overlay, schema v1 — a line-for-line Kotlin mirror of the web validator
 * (`src/lib/media/video/overlay/schema.ts`; contract §3). STATIC text layers over a clip, stored as versioned JSON
 * next to the video; the original file is never touched.
 *
 * Geometry is NORMALISED so one document is the same picture at any size and on every platform: `x`,`y` are the
 * layer's CENTRE as a fraction of the frame, `width` is the wrap width as a fraction of the frame width, `size` is
 * the font size as a fraction of the frame WIDTH (see [OverlayGeometry]). Times are whole milliseconds on the clip's clock.
 *
 * The validator is strict on purpose: unknown fields are refused at every level, every number is finite and bounded,
 * colours are `#rrggbb` only, the text carries no control or direction-changing characters. The result is a NEW object.
 */
const val OVERLAY_SCHEMA_VERSION = 1
const val MAX_LAYERS = 10
const val MAX_TEXT_LENGTH = 200
const val MAX_TEXT_LINES = 6
const val MAX_OVERLAY_BYTES = 32 * 1024

enum class OverlayAlign(val wire: String) { Left("left"), Center("center"), Right("right") }
enum class OverlayWeight(val wire: String) { Normal("normal"), Bold("bold") }

data class OverlayBackground(val color: String, val opacity: Double)

/** [width] is a fraction of the font size. */
data class OverlayOutline(val color: String, val width: Double)

data class OverlayLayer(
    val id: String,
    val text: String,
    val x: Double,
    val y: Double,
    val width: Double,
    val size: Double,
    val rotation: Double,
    val align: OverlayAlign,
    val weight: OverlayWeight,
    val color: String,
    val background: OverlayBackground?,
    val outline: OverlayOutline?,
    val shadow: Boolean,
    val startMs: Long,
    val endMs: Long,
)

data class OverlayDoc(val layers: List<OverlayLayer>) {
    companion object {
        val EMPTY = OverlayDoc(emptyList())
    }
}

sealed interface OverlayValidation {
    data class Ok(val doc: OverlayDoc) : OverlayValidation
    data class Invalid(val errors: List<String>) : OverlayValidation
}

/** A fresh layer in the middle of the frame for the editor's "add text" button (the web's `defaultTextLayer`). */
fun defaultTextLayer(id: String, durationMs: Long = 3000, text: String = "Văn bản"): OverlayLayer = OverlayLayer(
    id = id, text = text, x = 0.5, y = 0.5, width = 0.8, size = 0.07, rotation = 0.0,
    align = OverlayAlign.Center, weight = OverlayWeight.Bold, color = "#ffffff",
    background = null, outline = OverlayOutline("#000000", 0.08), shadow = true,
    startMs = 0, endMs = maxOf(1L, durationMs),
)

private val ID_RE = Regex("[A-Za-z0-9_-]{1,32}")
private val COLOR_RE = Regex("#[0-9a-fA-F]{6}")
private val DOC_KEYS = setOf("schema_version", "layers")
private val LAYER_KEYS = setOf(
    "id", "type", "text", "x", "y", "width", "size", "rotation", "align", "font", "weight", "color",
    "background", "outline", "shadow", "start_ms", "end_ms",
)

/** Control characters (except the newline), and the ones that hide or reorder text: zero-width, direction marks and overrides. Written as numeric ranges so no control character appears in this source. */
internal fun isForbiddenTextChar(c: Char): Boolean {
    val n = c.code
    return n in 0x00..0x09 || n in 0x0B..0x1F || n in 0x7F..0x9F || n in 0x200B..0x200F ||
        n in 0x202A..0x202E || n in 0x2060..0x2064 || n in 0x2066..0x2069 || n == 0xFEFF
}

private fun JsonElement?.asNumber(): Double? {
    val p = this as? JsonPrimitive ?: return null
    if (p.isString) return null
    return p.doubleOrNull?.takeIf { it.isFinite() }
}

private fun inRange(v: JsonElement?, min: Double, max: Double): Double? = v.asNumber()?.takeIf { it in min..max }

private fun JsonElement?.asInt(): Long? {
    val d = asNumber() ?: return null
    return if (d == floor(d) && abs(d) < 9.0e15) d.toLong() else null
}

private fun unknownKeys(obj: JsonObject, allowed: Set<String>, path: String, errors: MutableList<String>) {
    for (k in obj.keys) if (k !in allowed) errors += "$path.$k"
}

private fun checkColor(v: JsonElement?, path: String, errors: MutableList<String>): String {
    val s = (v as? JsonPrimitive)?.takeIf { it.isString }?.content
    if (s == null || !COLOR_RE.matches(s)) { errors += path; return "#000000" }
    return s.lowercase()
}

private fun str(v: JsonElement?): String? = (v as? JsonPrimitive)?.takeIf { it.isString }?.content

/** [durationMs]: the clip's own length when known; a layer may not end after it. */
fun validateOverlayDoc(input: JsonElement?, durationMs: Long? = null): OverlayValidation {
    val root = input as? JsonObject ?: return OverlayValidation.Invalid(listOf("doc"))
    val errors = mutableListOf<String>()
    unknownKeys(root, DOC_KEYS, "doc", errors)
    if (root["schema_version"].asInt() != OVERLAY_SCHEMA_VERSION.toLong()) errors += "schema_version"
    val rawLayers = root["layers"] as? JsonArray
    val layers = mutableListOf<OverlayLayer>()
    if (rawLayers == null || rawLayers.size > MAX_LAYERS) {
        errors += "layers"
    } else {
        val seen = mutableSetOf<String>()
        val maxEnd = durationMs ?: Long.MAX_VALUE
        rawLayers.forEachIndexed { i, raw ->
            val p = "layers.$i"
            val o = raw as? JsonObject
            if (o == null) { errors += p; return@forEachIndexed }
            unknownKeys(o, LAYER_KEYS, p, errors)

            val id = str(o["id"])
            if (id == null || !ID_RE.matches(id) || id in seen) errors += "$p.id" else seen += id
            if (str(o["type"]) != "text") errors += "$p.type"

            val text = str(o["text"])
            if (text == null || text.isBlank() || text.codePointCount(0, text.length) > MAX_TEXT_LENGTH ||
                text.any(::isForbiddenTextChar) || text.split('\n').size > MAX_TEXT_LINES
            ) errors += "$p.text"

            val x = inRange(o["x"], 0.0, 1.0); if (x == null) errors += "$p.x"
            val y = inRange(o["y"], 0.0, 1.0); if (y == null) errors += "$p.y"
            val width = inRange(o["width"], 0.1, 1.0); if (width == null) errors += "$p.width"
            val size = inRange(o["size"], 0.02, 0.2); if (size == null) errors += "$p.size"
            val rotation = inRange(o["rotation"], -180.0, 180.0); if (rotation == null) errors += "$p.rotation"
            val align = OverlayAlign.entries.firstOrNull { it.wire == str(o["align"]) }; if (align == null) errors += "$p.align"
            if (str(o["font"]) != "sans") errors += "$p.font"
            val weight = OverlayWeight.entries.firstOrNull { it.wire == str(o["weight"]) }; if (weight == null) errors += "$p.weight"
            val color = checkColor(o["color"], "$p.color", errors)

            var background: OverlayBackground? = null
            val bgEl = o["background"]
            if (bgEl == null || bgEl !is JsonNull) {
                // JS: `raw.background !== null` — a missing key is `undefined`, which is also not null and then not a record.
                val bg = bgEl as? JsonObject
                if (bg == null) errors += "$p.background" else {
                    unknownKeys(bg, setOf("color", "opacity"), "$p.background", errors)
                    val bc = checkColor(bg["color"], "$p.background.color", errors)
                    val op = inRange(bg["opacity"], 0.0, 1.0)
                    if (op == null) errors += "$p.background.opacity" else background = OverlayBackground(bc, op)
                }
            }
            var outline: OverlayOutline? = null
            val olEl = o["outline"]
            if (olEl == null || olEl !is JsonNull) {
                val ol = olEl as? JsonObject
                if (ol == null) errors += "$p.outline" else {
                    unknownKeys(ol, setOf("color", "width"), "$p.outline", errors)
                    val oc = checkColor(ol["color"], "$p.outline.color", errors)
                    val ow = inRange(ol["width"], 0.0, 0.2)
                    if (ow == null) errors += "$p.outline.width" else outline = OverlayOutline(oc, ow)
                }
            }
            val shadow = (o["shadow"] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull
            if (shadow == null) errors += "$p.shadow"

            val start = o["start_ms"].asInt()
            val startOk = start != null && start >= 0 && start <= maxEnd
            if (!startOk) errors += "$p.start_ms"
            val end = o["end_ms"].asInt()
            val endOk = end != null && end > 0 && end <= maxEnd && (!startOk || end > start!!)
            if (!endOk) errors += "$p.end_ms"

            if (errors.isEmpty() && x != null && y != null && width != null && size != null && rotation != null && align != null &&
                weight != null && shadow != null && start != null && end != null && id != null && text != null
            ) {
                layers += OverlayLayer(id, text, x, y, width, size, rotation, align, weight, color, background, outline, shadow, start, end)
            }
        }
    }
    if (errors.isNotEmpty()) return OverlayValidation.Invalid(errors)
    return OverlayValidation.Ok(OverlayDoc(layers))
}

private val json = Json { ignoreUnknownKeys = false }

fun parseOverlay(text: String, durationMs: Long? = null): OverlayValidation {
    if (text.length > MAX_OVERLAY_BYTES) return OverlayValidation.Invalid(listOf("doc"))
    val parsed = runCatching { json.parseToJsonElement(text) }.getOrNull() ?: return OverlayValidation.Invalid(listOf("doc"))
    return validateOverlayDoc(parsed, durationMs)
}

private fun num(d: Double): String =
    if (d == floor(d) && abs(d) < 1.0e15) d.toLong().toString() else d.toString()

private fun q(s: String): String = JsonPrimitive(s).toString()

/** One canonical text for a valid document: fixed key order (the same one the web writes), integers without a fraction. */
fun serializeOverlay(doc: OverlayDoc): String = buildString {
    append("{\"schema_version\":").append(OVERLAY_SCHEMA_VERSION).append(",\"layers\":[")
    doc.layers.forEachIndexed { i, l ->
        if (i > 0) append(',')
        append("{\"id\":").append(q(l.id))
        append(",\"type\":\"text\",\"text\":").append(q(l.text))
        append(",\"x\":").append(num(l.x)).append(",\"y\":").append(num(l.y))
        append(",\"width\":").append(num(l.width)).append(",\"size\":").append(num(l.size))
        append(",\"rotation\":").append(num(l.rotation))
        append(",\"align\":").append(q(l.align.wire)).append(",\"font\":\"sans\",\"weight\":").append(q(l.weight.wire))
        append(",\"color\":").append(q(l.color))
        append(",\"background\":")
        if (l.background == null) append("null") else append("{\"color\":").append(q(l.background.color)).append(",\"opacity\":").append(num(l.background.opacity)).append('}')
        append(",\"outline\":")
        if (l.outline == null) append("null") else append("{\"color\":").append(q(l.outline.color)).append(",\"width\":").append(num(l.outline.width)).append('}')
        append(",\"shadow\":").append(l.shadow)
        append(",\"start_ms\":").append(l.startMs).append(",\"end_ms\":").append(l.endMs).append('}')
    }
    append("]}")
}

/** The body of `PUT .../overlay`: `{ "version": <loaded version>, "doc": <schema v1> }`. */
fun overlaySaveBody(version: Int, doc: OverlayDoc): String = "{\"version\":$version,\"doc\":${serializeOverlay(doc)}}"

/** A layer id the validator accepts and that two editors of one draft will not share: `t` + 12 hex digits. */
fun newLayerId(random: java.util.Random = java.security.SecureRandom()): String {
    val bytes = ByteArray(6).also { random.nextBytes(it) }
    return "t" + bytes.joinToString("") { "%02x".format(it.toInt() and 0xFF) }
}
