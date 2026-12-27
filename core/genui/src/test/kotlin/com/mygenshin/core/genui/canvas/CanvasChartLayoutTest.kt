package com.mygenshin.core.genui.canvas

import androidx.compose.ui.geometry.Offset
import com.mygenshin.core.model.GenUiBudgetConfig
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CanvasChartLayoutTest {
    private fun scene(layers: String, budget: Int = 240) = expandCanvasScene(
        Json.parseToJsonElement("""{"layers":[$layers]}""").jsonObject,
        JsonObject(emptyMap()), "", GenUiBudgetConfig(maxCanvasPrimitives = budget),
    )

    private fun CanvasNode.text() = (this as CanvasDrawNode).primitive as CanvasTextPrimitive

    @Test
    fun fitCentersViewportAndInvertsTap() {
        val fit = CanvasFit(CanvasViewport(340f, 190f), 1020f, 760f)
        assertEquals(3f, fit.scale, 0f)
        assertEquals(Offset(0f, 95f), fit.origin)
        assertEquals(Offset(122f, 27.5f), fit.toViewport(Offset(366f, 177.5f)))
    }

    @Test
    fun dilutionLabelsShareBarCenterAndKeepHorizontalAnchors() {
        val nodes = scene("""
            {"type":"rect","x":122,"y":20,"width":190,"height":15,"color":"outline","opacity":0.18},
            {"type":"roundRect","x":122,"y":20,"width":168.8,"height":15,"radius":4},
            {"type":"text","x":6,"y":32,"text":"暴击率 +3.3%","fontSize":11},
            {"type":"text","x":296.8,"y":32,"text":"+ 2.84%","fontSize":11}
        """).roots
        assertEquals(0.18f, ((nodes[0] as CanvasDrawNode).primitive as CanvasRectPrimitive).style.alpha, 0f)
        assertEquals(6f, nodes[2].text().x, 0f)
        assertEquals(296.8f, nodes[3].text().x, 0f)
        assertEquals(11f, nodes[3].text().sizeSp, 0f)
        assertEquals(27.5f, nodes[2].text().y, 0f)
        assertEquals(27.5f, nodes[3].text().y, 0f)
    }

    private val stack = """
        {"type":"rect","x":12,"y":26,"width":316,"height":26,"color":"outline"},
        {"type":"rect","x":12,"y":26,"width":113.196,"height":26,"color":"primary"},
        {"type":"text","x":12,"y":76,"text":"A"},
        {"type":"rect","x":125.196,"y":26,"width":202.804,"height":26,"color":"element.cryo"},
        {"type":"text","x":12,"y":98,"text":"B"}
    """

    @Test
    fun stackSharesOneRoundedClipAndCaptionsUseMatchingColors() {
        val result = scene(stack, budget = 5)
        assertFalse(result.truncatedPrimitives)
        assertEquals(5, result.primitiveCount)
        val group = result.roots.first() as CanvasGroupNode
        assertEquals(3, group.children.size)
        assertEquals(CanvasRect(12f, 26f, 328f, 52f, 6f), group.clip)
        assertEquals(listOf("primary", "element.cryo"), result.roots.drop(1).map { it.text().legendColor })
        assertEquals(listOf("A", "B"), result.roots.drop(1).map { it.text().text })
    }

    @Test
    fun incompleteStackDoesNotInventLegend() {
        val result = scene(stack, budget = 4)
        assertTrue(result.truncatedPrimitives)
        assertNull(result.roots[2].text().legendColor)
    }

    @Test
    fun explicitClipClampsRadiiAndKeepsLegendOutside() {
        val result = scene("""
            {"type":"group","clip":{"x":2,"y":4,"width":80,"height":8,"rx":6,"ry":9},
             "layers":[{"type":"rect","width":80,"height":8}]},
            {"type":"text","x":2,"y":25,"text":"A","legendColor":"error","align":"right"}
        """)
        assertEquals(CanvasRect(2f, 4f, 82f, 12f, 6f, 4f), (result.roots.first() as CanvasGroupNode).clip)
        val legend = result.roots.last().text()
        assertEquals("error", legend.legendColor)
        assertEquals(CanvasTextAlign.Right, legend.align)
    }
}
