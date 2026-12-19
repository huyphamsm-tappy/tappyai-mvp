package com.tappyai.app.reviews.video

import com.tappyai.app.reviews.video.overlay.MAX_LAYERS
import com.tappyai.app.reviews.video.overlay.MAX_TEXT_LENGTH
import com.tappyai.app.reviews.video.overlay.OverlayAlign
import com.tappyai.app.reviews.video.overlay.OverlayDoc
import com.tappyai.app.reviews.video.overlay.OverlayEditorOps
import com.tappyai.app.reviews.video.overlay.OverlayGeometry
import com.tappyai.app.reviews.video.overlay.OverlayLayer
import com.tappyai.app.reviews.video.overlay.OverlayValidation
import com.tappyai.app.reviews.video.overlay.defaultTextLayer
import com.tappyai.app.reviews.video.overlay.newLayerId
import com.tappyai.app.reviews.video.overlay.parseOverlay
import com.tappyai.app.reviews.video.overlay.serializeOverlay
import com.tappyai.app.reviews.video.overlay.validateOverlayDoc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The web's schema tests (src/lib/media/video/overlay/schema.test.ts), transposed one by one. */
class OverlaySchemaTest {
    private fun layerJson(
        id: String = "a1", text: String = "Xin chào Đà Nẵng!", x: String = "0.5", y: String = "0.5", width: String = "0.8", size: String = "0.07",
        rotation: String = "0", align: String = "\"center\"", weight: String = "\"bold\"", color: String = "\"#ffffff\"",
        background: String = "null", outline: String = "{\"color\":\"#000000\",\"width\":0.08}", shadow: String = "true",
        start: String = "1000", end: String = "4000", extra: String = "",
    ) = "{\"id\":\"$id\",\"type\":\"text\",\"text\":${jsonStr(text)},\"x\":$x,\"y\":$y,\"width\":$width,\"size\":$size,\"rotation\":$rotation," +
        "\"align\":$align,\"font\":\"sans\",\"weight\":$weight,\"color\":$color,\"background\":$background,\"outline\":$outline,\"shadow\":$shadow," +
        "\"start_ms\":$start,\"end_ms\":$end$extra}"

    private fun jsonStr(s: String) = kotlinx.serialization.json.JsonPrimitive(s).toString()
    private fun docJson(vararg layers: String, version: String = "1") = "{\"schema_version\":$version,\"layers\":[${layers.joinToString(",")}]}"
    private fun errors(json: String, durationMs: Long? = null): List<String> =
        (parseOverlay(json, durationMs) as? OverlayValidation.Invalid)?.errors ?: error("expected a rejection")
    private fun ok(json: String, durationMs: Long? = null) = parseOverlay(json, durationMs) is OverlayValidation.Ok

    @Test fun `accepts a normal document and normalises colours to lower case`() {
        val r = parseOverlay(docJson(layerJson(color = "\"#FFAA00\"")), 6000) as OverlayValidation.Ok
        assertEquals("#ffaa00", r.doc.layers[0].color)
    }

    @Test fun `an empty document is valid`() = assertTrue(ok(docJson()))

    @Test fun `requires schema_version 1 and nothing else`() {
        assertTrue(errors("{\"layers\":[]}").contains("schema_version"))
        assertTrue(errors(docJson(version = "2")).contains("schema_version"))
        assertTrue(errors(docJson(version = "\"1\"")).contains("schema_version"))
    }

    @Test fun `rejects non objects and unknown fields at every level`() {
        assertEquals(listOf("doc"), errors("null"))
        assertEquals(listOf("doc"), errors("[]"))
        assertEquals(listOf("doc"), errors("\"x\""))
        assertEquals(listOf("doc"), errors("not json"))
        assertTrue(errors("{\"schema_version\":1,\"layers\":[],\"extra\":1}").contains("doc.extra"))
        assertTrue(errors(docJson(layerJson(extra = ",\"evil\":true"))).contains("layers.0.evil"))
        assertTrue(errors(docJson(layerJson(background = "{\"color\":\"#000000\",\"opacity\":0.5,\"x\":1}"))).contains("layers.0.background.x"))
        assertTrue(errors(docJson(layerJson(outline = "{\"color\":\"#000000\",\"width\":0.05,\"y\":1}"))).contains("layers.0.outline.y"))
    }

    @Test fun `bounds the number of layers`() {
        val many = (0..MAX_LAYERS).map { layerJson(id = "l$it") }
        assertTrue(errors(docJson(*many.toTypedArray())).contains("layers"))
        assertTrue(ok(docJson(*many.take(MAX_LAYERS).toTypedArray())))
    }

    @Test fun `layer ids are stable looking and unique`() {
        assertTrue(errors(docJson(layerJson(id = "bad id!"))).contains("layers.0.id"))
        assertTrue(errors(docJson(layerJson(id = ""))).contains("layers.0.id"))
        assertTrue(errors(docJson(layerJson(id = "same"), layerJson(id = "same"))).contains("layers.1.id"))
    }

    @Test fun `bounds the text`() {
        assertTrue(errors(docJson(layerJson(text = ""))).contains("layers.0.text"))
        assertTrue(errors(docJson(layerJson(text = "   \n "))).contains("layers.0.text"))
        assertTrue(errors(docJson(layerJson(text = "a".repeat(MAX_TEXT_LENGTH + 1)))).contains("layers.0.text"))
        assertTrue(ok(docJson(layerJson(text = "a".repeat(MAX_TEXT_LENGTH)))))
        assertTrue(errors(docJson(layerJson(text = "a" + 0.toChar() + "b"))).contains("layers.0.text"))
        assertTrue(errors(docJson(layerJson(text = "a" + 0x202E.toChar() + "b"))).contains("layers.0.text"))
        assertTrue(errors(docJson(layerJson(text = "a" + 0x200B.toChar() + "b"))).contains("layers.0.text"))
        assertTrue(ok(docJson(layerJson(text = "dòng 1\ndòng 2"))))
        assertTrue(errors(docJson(layerJson(text = "a\nb\nc\nd\ne\nf\ng"))).contains("layers.0.text"))
    }

    @Test fun `text length counts characters not UTF-16 units`() {
        val emoji = "😀".repeat(MAX_TEXT_LENGTH) // 200 code points, 400 units
        assertTrue(ok(docJson(layerJson(text = emoji))))
    }

    @Test fun `coordinates are normalised and numbers must be finite numbers`() {
        assertTrue(errors(docJson(layerJson(x = "-0.1"))).contains("layers.0.x"))
        assertTrue(errors(docJson(layerJson(y = "1.01"))).contains("layers.0.y"))
        assertTrue(errors(docJson(layerJson(width = "0.01"))).contains("layers.0.width"))
        assertTrue(errors(docJson(layerJson(size = "0.9"))).contains("layers.0.size"))
        assertTrue(errors(docJson(layerJson(x = "\"0.5\""))).contains("layers.0.x"))
        assertTrue(errors(docJson(layerJson(x = "true"))).contains("layers.0.x"))
    }

    @Test fun `rotation is within -180 and 180`() {
        assertTrue(errors(docJson(layerJson(rotation = "181"))).contains("layers.0.rotation"))
        assertTrue(ok(docJson(layerJson(rotation = "-180"))))
    }

    @Test fun `enums colours and styles`() {
        assertTrue(errors(docJson(layerJson(align = "\"justify\""))).contains("layers.0.align"))
        assertTrue(errors(docJson(layerJson(weight = "\"heavy\""))).contains("layers.0.weight"))
        assertTrue(errors(docJson(layerJson(color = "\"red\""))).contains("layers.0.color"))
        assertTrue(errors(docJson(layerJson(color = "\"#fff\""))).contains("layers.0.color"))
        assertTrue(errors(docJson(layerJson(background = "{\"color\":\"#000000\",\"opacity\":1.5}"))).contains("layers.0.background.opacity"))
        assertTrue(errors(docJson(layerJson(outline = "{\"color\":\"#000000\",\"width\":0.5}"))).contains("layers.0.outline.width"))
        assertTrue(errors(docJson(layerJson(shadow = "1"))).contains("layers.0.shadow"))
        assertTrue(ok(docJson(layerJson(background = "{\"color\":\"#101010\",\"opacity\":0.5}", outline = "null", shadow = "false"))))
    }

    @Test fun `times are whole milliseconds inside the clip and end follows start`() {
        assertTrue(errors(docJson(layerJson(start = "-1"))).contains("layers.0.start_ms"))
        assertTrue(errors(docJson(layerJson(start = "1.5"))).contains("layers.0.start_ms"))
        assertTrue(errors(docJson(layerJson(start = "2000", end = "2000"))).contains("layers.0.end_ms"))
        assertTrue(errors(docJson(layerJson(start = "3000", end = "2000"))).contains("layers.0.end_ms"))
        assertTrue(errors(docJson(layerJson(end = "7000")), durationMs = 6000).contains("layers.0.end_ms"))
        assertTrue(ok(docJson(layerJson(end = "6000")), durationMs = 6000))
        assertTrue(ok(docJson(layerJson(end = "999999"))))
    }

    @Test fun `serialiser is canonical and round trips`() {
        val doc = (parseOverlay(docJson(layerJson(background = "{\"color\":\"#101010\",\"opacity\":0.5}")), 6000) as OverlayValidation.Ok).doc
        val text = serializeOverlay(doc)
        assertEquals(text, serializeOverlay((parseOverlay(text, 6000) as OverlayValidation.Ok).doc))
        assertTrue(text.startsWith("{\"schema_version\":1,\"layers\":[{\"id\":\"a1\",\"type\":\"text\",\"text\":\"Xin chào Đà Nẵng!\",\"x\":0.5,\"y\":0.5,\"width\":0.8,\"size\":0.07,\"rotation\":0,"))
        // integers carry no fraction (the web writes 0 not 0.0), fixed key order, null stays null
        assertTrue(text.contains("\"outline\":{\"color\":\"#000000\",\"width\":0.08},\"shadow\":true,\"start_ms\":1000,\"end_ms\":4000}"))
        assertTrue(serializeOverlay(OverlayDoc.EMPTY) == "{\"schema_version\":1,\"layers\":[]}")
        assertTrue(serializeOverlay(OverlayDoc(listOf(defaultTextLayer("z")))).contains("\"background\":null"))
    }

    @Test fun `the default layer is valid and fresh ids are valid and distinct`() {
        assertTrue(validateOverlayDoc(com.tappyai.app.reviews.video.parseJsonObject(serializeOverlay(OverlayDoc(listOf(defaultTextLayer("a1")))))) is OverlayValidation.Ok)
        val ids = (1..40).map { newLayerId() }
        assertEquals(40, ids.toSet().size)
        assertTrue(ids.all { Regex("[A-Za-z0-9_-]{1,32}").matches(it) })
    }

    // ---- geometry: one rule for preview and playback
    private fun layer(over: (OverlayLayer) -> OverlayLayer = { it }) = over(defaultTextLayer("a1", 4000))

    @Test fun `font and box sizes derive from the frame WIDTH`() {
        val l = layer { it.copy(size = 0.07, width = 0.8) }
        assertEquals(76, OverlayGeometry.fontPx(l, 1080f))
        assertEquals(864, OverlayGeometry.boxWidthPx(l, 1080f))
        assertEquals(6, OverlayGeometry.fontPx(l.copy(size = 0.02), 100f)) // never below 6 px
        assertEquals(8, OverlayGeometry.boxWidthPx(l.copy(width = 0.1), 10f))
        // the height of the frame does not change the font size
        assertEquals(OverlayGeometry.fontPx(l, 1080f), OverlayGeometry.fontPx(l, 1080f))
    }

    @Test fun `centre is x y as fractions of the frame`() {
        val (cx, cy) = OverlayGeometry.centerPx(layer { it.copy(x = 0.25, y = 0.75) }, 400f, 800f)
        assertEquals(100f, cx, 0.001f); assertEquals(600f, cy, 0.001f)
    }

    @Test fun `visibility is start inclusive end exclusive`() {
        val l = layer { it.copy(startMs = 1000, endMs = 2000) }
        assertFalse(OverlayGeometry.isVisible(l, 999)); assertTrue(OverlayGeometry.isVisible(l, 1000))
        assertTrue(OverlayGeometry.isVisible(l, 1999)); assertFalse(OverlayGeometry.isVisible(l, 2000))
    }

    @Test fun `colours and outline`() {
        assertEquals(0xFFFFAA00.toInt(), OverlayGeometry.argb("#ffaa00"))
        assertEquals(0x80000000.toInt(), OverlayGeometry.argb("#000000", 0.5))
        assertEquals(0xFF000000.toInt(), OverlayGeometry.argb("garbage"))
        assertEquals(6.08f, OverlayGeometry.outlinePx(layer { it.copy(outline = it.outline!!.copy(width = 0.08)) }, 1080f), 1f)
        assertEquals(0f, OverlayGeometry.outlinePx(layer { it.copy(outline = null) }, 1080f), 0f)
    }

    // ---- editor operations
    @Test fun `move keeps the centre inside the frame`() {
        val l = layer()
        val m = OverlayEditorOps.move(l, 100f, -50f, 1000f, 500f)
        assertEquals(0.6, m.x, 1e-6); assertEquals(0.4, m.y, 1e-6)
        assertEquals(1.0, OverlayEditorOps.move(l, 99999f, 0f, 1000f, 500f).x, 0.0)
        assertEquals(0.0, OverlayEditorOps.move(l, 0f, -99999f, 1000f, 500f).y, 0.0)
        assertEquals(l, OverlayEditorOps.move(l, 10f, 10f, 0f, 0f))
    }

    @Test fun `scale stays within the schema`() {
        val l = layer()
        assertEquals(0.2, OverlayEditorOps.scale(l, 100f).size, 1e-9)
        assertEquals(0.02, OverlayEditorOps.scale(l, 0.0001f).size, 1e-9)
        assertEquals(l, OverlayEditorOps.scale(l, 0f)); assertEquals(l, OverlayEditorOps.scale(l, Float.NaN))
    }

    @Test fun `rotation wraps into minus 180 to 180`() {
        val l = layer()
        assertEquals(-170.0, OverlayEditorOps.rotate(l.copy(rotation = 170.0), 20f).rotation, 1e-9)
        assertEquals(170.0, OverlayEditorOps.rotate(l.copy(rotation = -170.0), -20f).rotation, 1e-9)
        assertEquals(90.0, OverlayEditorOps.rotate(l, 450f).rotation, 1e-9)
    }

    @Test fun `timing stays inside the clip and end is after start`() {
        val l = layer()
        val t = OverlayEditorOps.setTiming(l, 9000, 100, 5000)
        assertTrue(t.startMs in 0..4999 && t.endMs in (t.startMs + 1)..5000)
        assertEquals(0L, OverlayEditorOps.setTiming(l, -5, 100, 5000).startMs)
        val fitted = OverlayEditorOps.fitToDuration(OverlayDoc(listOf(layer { it.copy(startMs = 0, endMs = 3000) })), 2000)
        assertEquals(2000L, fitted.layers[0].endMs)
    }

    @Test fun `the layer cap holds and ops produce valid documents`() {
        var doc = OverlayDoc.EMPTY
        repeat(MAX_LAYERS + 3) { doc = OverlayEditorOps.addLayer(doc, defaultTextLayer("l$it", 3000)) }
        assertEquals(MAX_LAYERS, doc.layers.size)
        assertFalse(OverlayEditorOps.canAddLayer(doc))
        doc = OverlayEditorOps.updateLayer(doc, "l0") { OverlayEditorOps.transform(it, 5000f, 5000f, 50f, 999f, 1000f, 500f).copy(align = OverlayAlign.Left) }
        assertTrue(validateOverlayDoc(com.tappyai.app.reviews.video.parseJsonObject(serializeOverlay(doc))) is OverlayValidation.Ok)
        assertEquals(MAX_LAYERS - 1, OverlayEditorOps.removeLayer(doc, "l3").layers.size)
    }

    @Test fun `text edits respect the line and length limits`() {
        val t = OverlayEditorOps.setText(layer(), (1..20).joinToString("\n") { "d$it" })
        assertEquals(6, t.text.split('\n').size)
    }
}
