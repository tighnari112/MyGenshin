package com.mygenshin.core.genui.canvas

import com.mygenshin.core.model.GenUiBudgetConfig
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GenUiCanvasEngineTest {

    @Test
    fun `svg path parser resolves absolute and relative commands with adjacent negative numbers`() {
        val d = "m10 20 l5-5 h-10 v-10 C1 2 3 4 5 6 c1 1 2 2 3 3 Q10 20 30 40 q-1-2-3-4 z"
        val result = SvgPathParser.parseCommands(d, maxCommands = 128)

        assertFalse(result.truncated)
        assertEquals(9, result.commandCount)
        val cmds = result.commands
        assertEquals(SvgPathCmd.MoveTo(10f, 20f), cmds[0])
        assertEquals(SvgPathCmd.LineTo(15f, 15f), cmds[1])
        assertEquals(SvgPathCmd.LineTo(5f, 15f), cmds[2])
        assertEquals(SvgPathCmd.LineTo(5f, 5f), cmds[3])
        assertEquals(SvgPathCmd.CubicTo(1f, 2f, 3f, 4f, 5f, 6f), cmds[4])
        assertEquals(SvgPathCmd.CubicTo(6f, 7f, 7f, 8f, 8f, 9f), cmds[5])
        assertEquals(SvgPathCmd.QuadTo(10f, 20f, 30f, 40f), cmds[6])
        assertEquals(SvgPathCmd.QuadTo(29f, 38f, 27f, 36f), cmds[7])
        assertEquals(SvgPathCmd.Close, cmds[8])

        // Repeated coordinate pairs after M/m become implicit L/l and scientific notation works.
        val multi = SvgPathParser.parseCommands("M1e1 -2.5E0 10 10 20 20")
        assertFalse(multi.truncated)
        assertEquals(
            listOf(
                SvgPathCmd.MoveTo(10f, -2.5f),
                SvgPathCmd.LineTo(10f, 10f),
                SvgPathCmd.LineTo(20f, 20f),
            ),
            multi.commands,
        )
    }

    @Test
    fun `svg path parser truncates safely at max command budget and never throws on malformed input`() {
        val longPath = buildString {
            append("M0 0 ")
            for (i in 1..300) append("L$i $i ")
        }
        val truncated = SvgPathParser.parseCommands(longPath, maxCommands = 12)
        assertEquals(12, truncated.commands.size)
        assertEquals(12, truncated.commandCount)
        assertTrue(truncated.truncated)
        assertEquals(SvgPathCmd.MoveTo(0f, 0f), truncated.commands.first())
        assertEquals(SvgPathCmd.LineTo(11f, 11f), truncated.commands.last())

        // Malformed input never throws and drops unsupported commands gracefully.
        val incomplete = SvgPathParser.parseCommands("M 10", maxCommands = 32)
        assertTrue(incomplete.commands.isEmpty())
        assertFalse(incomplete.truncated)

        val unsupported = SvgPathParser.parseCommands("M0 0 A10 10 0 0 1 20 20 L30 30", maxCommands = 32)
        assertEquals(
            listOf(SvgPathCmd.MoveTo(0f, 0f), SvgPathCmd.LineTo(30f, 30f)),
            unsupported.commands,
        )

        val zeroBudget = SvgPathParser.parseCommands("M0 0 L10 10", maxCommands = 0)
        assertTrue(zeroBudget.commands.isEmpty())
        assertTrue(zeroBudget.truncated)
    }

    @Test
    fun `canvas coordinate mapper round-trips data and viewport coordinates with Y flip`() {
        val mapper = CanvasCoordinateMapper(
            domainXMin = 0.0,
            domainXMax = 100.0,
            domainYMin = 0.0,
            domainYMax = 100.0,
            viewportWidth = 320f,
            viewportHeight = 180f,
        )
        // Inner drawable area: 280 x 144 with default paddings (28/12/12/24).
        assertEquals(28f, mapper.mapX(0.0), 0.001f)
        assertEquals(308f, mapper.mapX(100.0), 0.001f)
        assertEquals(168f, mapper.mapX(50.0), 0.001f)

        // Data Y grows upward while Canvas Y grows downward.
        assertEquals(12f, mapper.mapY(100.0), 0.001f)
        assertEquals(156f, mapper.mapY(0.0), 0.001f)
        assertTrue(mapper.mapY(100.0) < mapper.mapY(0.0))

        val dataX = 37.5
        val dataY = 80.25
        assertEquals(dataX, mapper.unmapX(mapper.mapX(dataX)), 1e-4)
        assertEquals(dataY, mapper.unmapY(mapper.mapY(dataY)), 1e-4)
        assertTrue(mapper.unmapY(mapper.mapY(100.0)) > mapper.unmapY(mapper.mapY(0.0)))
    }

    @Test
    fun `hit testing handles circles rectangles slop tolerance and top-most target order`() {
        assertTrue(hitTestCircle(x = 60f, y = 50f, cx = 50f, cy = 50f, radius = 10f))
        assertFalse(hitTestCircle(x = 65f, y = 50f, cx = 50f, cy = 50f, radius = 10f))
        assertFalse(hitTestCircle(x = 64.9f, y = 50f, cx = 50f, cy = 50f, radius = 10f, slop = 4f))
        assertTrue(hitTestCircle(x = 65f, y = 50f, cx = 50f, cy = 50f, radius = 10f, slop = 5f))

        assertTrue(hitTestRect(x = 30f, y = 20f, left = 10f, top = 10f, right = 30f, bottom = 30f))
        assertFalse(hitTestRect(x = 34.9f, y = 20f, left = 10f, top = 10f, right = 30f, bottom = 30f))
        assertTrue(hitTestRect(x = 35f, y = 20f, left = 10f, top = 10f, right = 30f, bottom = 30f, slop = 5f))

        val circleTarget = CanvasHitTarget(
            shape = CanvasCircleHit(cx = 0f, cy = 0f, radius = 5f),
            hitId = "circle",
            tooltip = "圆",
        )
        val rectTarget = CanvasHitTarget(
            shape = CanvasRectHit(CanvasRect(30f, -5f, 35f, 5f)),
            hitId = "rect",
            tooltip = "矩形",
        )
        val targets = listOf(circleTarget, rectTarget)

        // Circle with default 12dp hit slop reaches distance 17.
        assertEquals("circle", findHitTarget(targets, 16f, 0f, slopScale = 1f)?.hitId)
        assertNull(findHitTarget(targets, 17.5f, 0f, slopScale = 1f))
        // Rect target is hit within its expanded slop (left edge 30 - 12 = 18).
        assertEquals("rect", findHitTarget(targets, 18f, 0f, slopScale = 1f)?.hitId)

        // Last-drawn (top-most) target wins when regions overlap.
        val topTarget = CanvasHitTarget(
            shape = CanvasCircleHit(cx = 32f, cy = 0f, radius = 4f),
            hitId = "top",
        )
        assertEquals("top", findHitTarget(listOf(rectTarget, topTarget), 32f, 0f)?.hitId)
    }

    @Test
    fun `forEach template expansion strictly truncates to max canvas primitives budget`() {
        val items = buildJsonArray {
            for (i in 0 until 300) {
                add(buildJsonObject { put("value", i) })
            }
        }
        val dataModel = buildJsonObject { put("items", items) }
        val props = buildJsonObject {
            put("viewport", buildJsonObject {
                put("width", 320)
                put("height", 180)
            })
            put("layers", buildJsonArray {
                add(buildJsonObject {
                    put("type", "group")
                    put("forEach", buildJsonObject { put("path", "/items") })
                    put("layers", buildJsonArray {
                        add(buildJsonObject {
                            put("type", "rect")
                            put("x", buildJsonObject { put("path", "value") })
                            put("y", 10)
                            put("width", 4)
                            put("height", 4)
                            put("fill", "element.pyro")
                        })
                    })
                })
            })
        }

        val tightBudget = GenUiBudgetConfig.DEFAULT.copy(maxCanvasPrimitives = 50)
        val scene = expandCanvasScene(props, dataModel, scopePrefix = "", budget = tightBudget)
        assertEquals(50, scene.primitiveCount)
        assertEquals(50, countDrawNodes(scene.roots))
        assertEquals(50, scene.roots.size)
        assertTrue(scene.truncatedPrimitives)
        assertFalse(scene.truncatedPathCommands)

        // Relative scope item resolution expands `value` against /items/$i.
        val thirdGroup = scene.roots[3] as CanvasGroupNode
        val thirdRect = (thirdGroup.children.single() as CanvasDrawNode).primitive as CanvasRectPrimitive
        assertEquals(3f, thirdRect.x, 0.001f)

        val wideBudget = GenUiBudgetConfig.DEFAULT.copy(maxCanvasPrimitives = 500)
        val fullScene = expandCanvasScene(props, dataModel, scopePrefix = "", budget = wideBudget)
        assertEquals(300, fullScene.primitiveCount)
        assertEquals(300, countDrawNodes(fullScene.roots))
        assertFalse(fullScene.truncatedPrimitives)
    }

    @Test
    fun `canvas path commands and coordinate mapping are enforced during scene expansion`() {
        val longPath = buildString {
            append("M0 0 ")
            for (i in 1..199) append("L$i $i ")
        }
        val props = buildJsonObject {
            put("viewport", buildJsonObject {
                put("width", 320)
                put("height", 180)
            })
            put("coordinateMapping", buildJsonObject {
                put("domainX", buildJsonArray {
                    add(JsonPrimitive(0))
                    add(JsonPrimitive(100))
                })
                put("domainY", buildJsonArray {
                    add(JsonPrimitive(0))
                    add(JsonPrimitive(100))
                })
            })
            put("layers", buildJsonArray {
                add(buildJsonObject {
                    put("type", "path")
                    put("d", longPath)
                    put("stroke", "primary")
                })
                add(buildJsonObject {
                    put("type", "circle")
                    put("dx", 50)
                    put("dy", 100)
                    put("r", 5)
                    put("fill", "element.hydro")
                    put("hitId", "point-1")
                    put("tooltip", "50, 100")
                    put("action", buildJsonObject {
                        put("event", buildJsonObject {
                            put("name", "chart.select")
                            put("context", buildJsonObject {
                                put("value", JsonPrimitive(50))
                            })
                        })
                    })
                })
            })
        }

        val budget = GenUiBudgetConfig.DEFAULT.copy(maxCanvasPathCommands = 20)
        val scene = expandCanvasScene(props, buildJsonObject {}, scopePrefix = "", budget = budget)
        assertTrue(scene.truncatedPathCommands)
        assertEquals(2, scene.primitiveCount)

        val pathNode = scene.roots[0] as CanvasDrawNode
        val pathPrimitive = pathNode.primitive as CanvasPathPrimitive
        assertEquals(20, pathPrimitive.commands.size)

        val circleNode = scene.roots[1] as CanvasDrawNode
        val circle = circleNode.primitive as CanvasCirclePrimitive
        assertEquals(168f, circle.cx, 0.001f)
        assertEquals(12f, circle.cy, 0.001f)
        val interaction = circle.interaction
        assertNotNull(interaction)
        assertEquals("point-1", interaction?.hitId)
        assertEquals("50, 100", interaction?.tooltip)
        assertEquals("chart.select", interaction?.actionName)
        assertEquals(JsonPrimitive(50), interaction?.actionContext?.get("value"))

        assertEquals(1, scene.hitTargets.size)
        val hit = findHitTarget(scene.hitTargets, 180f, 12f, slopScale = 1f)
        assertNotNull(hit)
        assertEquals("point-1", hit?.hitId)
        // 18px away from circle center exceeds radius 5 + 12dp slop.
        assertNull(findHitTarget(scene.hitTargets, 186f, 12f, slopScale = 1f))
    }

    @Test
    fun `canvas style resolves color alias for fill and stroke and radius alias for roundRect`() {
        val props = buildJsonObject {
            put("viewport", buildJsonObject {
                put("width", 340)
                put("height", 176)
            })
            put("layers", buildJsonArray {
                add(buildJsonObject {
                    put("type", "rect")
                    put("x", 96)
                    put("y", 30)
                    put("width", 172)
                    put("height", 14)
                    put("color", "outline")
                })
                add(buildJsonObject {
                    put("type", "roundRect")
                    put("x", 96)
                    put("y", 64)
                    put("width", 120)
                    put("height", 14)
                    put("radius", 7)
                    put("color", "element.anemo")
                })
                add(buildJsonObject {
                    put("type", "line")
                    put("x1", 0)
                    put("y1", 10)
                    put("x2", 100)
                    put("y2", 10)
                    put("color", "primary")
                })
            })
        }

        val scene = expandCanvasScene(props, buildJsonObject {}, scopePrefix = "", budget = GenUiBudgetConfig.DEFAULT)
        assertEquals(3, scene.primitiveCount)

        val track = (scene.roots[0] as CanvasDrawNode).primitive as CanvasRectPrimitive
        assertEquals("outline", track.style.fill)
        assertNull(track.style.stroke)

        val bar = (scene.roots[1] as CanvasDrawNode).primitive as CanvasRectPrimitive
        assertEquals("element.anemo", bar.style.fill)
        assertTrue(bar.rounded)
        assertEquals(7f, bar.rx, 0.001f)
        assertEquals(7f, bar.ry, 0.001f)

        val line = (scene.roots[2] as CanvasDrawNode).primitive as CanvasLinePrimitive
        assertNull(line.style.fill)
        assertEquals("primary", line.style.stroke)
    }

    private fun countDrawNodes(nodes: List<CanvasNode>): Int = nodes.sumOf { node ->
        when (node) {
            is CanvasDrawNode -> 1
            is CanvasGroupNode -> countDrawNodes(node.children)
        }
    }
}
