package im.ringlo.recall.client.ui.components.map

import im.ringlo.recall.client.ui.RecallDraw
import im.ringlo.recall.client.ui.UiRect
import im.ringlo.recall.client.ui.components.BaseComponent
import im.ringlo.recall.client.ui.components.layout.LayoutBox
import im.ringlo.recall.client.ui.components.navigation.RecallNavigationSession
import im.ringlo.recall.client.ui.components.nodecard.NodeCardComponent
import im.ringlo.recall.content.ContentSnapshot
import net.minecraft.ChatFormatting
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier

class MapCanvasComponent(
    private val font: Font,
    private val session: RecallNavigationSession,
    private val snapshot: () -> ContentSnapshot,
    private val viewport: MapViewport,
    private val onNode: (ContentSnapshot.MapNode) -> Unit,
) : BaseComponent("map-canvas") {
    private data class Focus(val mapId: Identifier, val node: ContentSnapshot.MapNode)

    private class Transition(
        val outgoing: ContentSnapshot.MapDefinition,
        val rects: Map<Identifier, UiRect>,
        val origin: MapViewport.Camera,
        val pivot: UiRect?,
        val reverse: Boolean,
    ) {
        private var elapsed = 0f
        private var panStart = origin
        private var panTarget = pivot
        private var panTime = 0f
        val progress
            get() = RecallDraw.smoothstep(elapsed / DURATION)

        fun advance(viewport: MapViewport, target: UiRect?, seconds: Float): Boolean {
            // A new search can redirect the camera without restarting the layer fade.
            if (panTarget != target) {
                panStart = viewport.camera()
                panTarget = target
                panTime = 0f
            }
            elapsed += seconds
            panTime += seconds
            viewport.transitionFrom(panStart, target, RecallDraw.smoothstep(panTime / DURATION))
            return panTime >= DURATION
        }

        private companion object {
            const val DURATION = 0.34f
        }
    }

    private var currentMap: ContentSnapshot.MapDefinition? = null
    private var currentGuideId: Identifier? = null
    private var transition: Transition? = null
    private var engine: MapLayoutEngine? = null
    private var hasFrame = false
    private var panning = false
    private var pendingFocus: Focus? = null
    private var card: NodeCardComponent? = null

    fun connectCard(component: NodeCardComponent) {
        card = component
    }

    override fun layout(box: LayoutBox) {
        super.layout(box)
        viewport.resize(box.width, box.height)
        val content = snapshot()
        val map = session.currentMap(content)
        val previous = currentMap
        val switchingGuide = currentGuideId != session.guideId
        currentGuideId = session.guideId
        // A second navigation or content reload can supersede a search before it lands.
        val focus = pendingFocus
        if (
            focus != null &&
                (map?.id != focus.mapId || map !== previous && focus.node !in map.nodes)
        )
            pendingFocus = null
        if (map != previous) {
            val nextEngine = map?.let(::MapLayoutEngine)
            if (map?.id != previous?.id) {
                transition =
                    if (hasFrame && !switchingGuide && previous != null && map != null) {
                        val order = session.currentGuide(content)?.maps.orEmpty()
                        val from = order.indexOf(previous.id)
                        val to = order.indexOf(map.id)
                        Transition(
                            previous,
                            previous.nodes.associate { it.id to nodeRect(it) },
                            viewport.camera(),
                            pendingFocus?.node?.let { nextEngine?.rect(it) },
                            to in 0..<from,
                        )
                    } else {
                        viewport.fit()
                        null
                    }
            }
            currentMap = map
            engine = nextEngine
            panning = false
        }
    }

    override fun frame(seconds: Float) {
        hasFrame = true
        val motion = transition
        val node = pendingFocus?.node
        if (motion != null) {
            if (!motion.advance(viewport, node?.let(::nodeRect), seconds)) return
            transition = null
        } else if (node != null) {
            viewport.focus(nodeRect(node))
        }
        if (node != null) {
            pendingFocus = null
            onNode(node)
        }
    }

    fun advanceLayout(seconds: Float) {
        engine?.frame(
            seconds,
            {
                pendingFocus?.node?.id == it ||
                    card?.pinned(it) == true ||
                    session.selectedNodeId == it
            },
            card?.obstacle(),
        )
    }

    override fun paint(gui: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        val map = currentMap ?: return
        val motion = transition
        viewport.push(gui)
        try {
            if (motion != null) drawLayer(gui, motion.outgoing, false, mouseX, mouseY)
            drawLayer(gui, map, true, mouseX, mouseY)
        } finally {
            viewport.pop(gui)
        }
    }

    private fun drawLayer(
        gui: GuiGraphicsExtractor,
        map: ContentSnapshot.MapDefinition,
        entering: Boolean,
        mouseX: Int,
        mouseY: Int,
    ) {
        val motion = transition
        val progress = motion?.progress ?: 1f
        val alpha = if (entering) progress else 1f - progress
        if (alpha <= 0.01f) return
        val visuals =
            if (!entering && motion != null) {
                motion.rects.mapValues { (_, rect) -> flight(rect, progress, false) }
            } else {
                map.nodes.associate { node ->
                    node.id to (card?.visualRect(node.id) ?: flight(nodeRect(node), progress, true))
                }
            }
        map.edges.forEach { edge ->
            val from = visuals[edge.from] ?: return@forEach
            val to = visuals[edge.to] ?: return@forEach
            val active =
                entering &&
                    (card?.visualRect(edge.from) != null || card?.visualRect(edge.to) != null)
            RecallDraw.drawLine(
                gui,
                from.centerX,
                from.centerY,
                to.centerX,
                to.centerY,
                RecallDraw.withAlpha(
                    if (active) RecallDraw.CONNECTION_ACTIVE else RecallDraw.CONNECTION,
                    alpha,
                ),
            )
        }
        map.nodes.forEach { node ->
            if (entering && card?.visualRect(node.id) != null) return@forEach
            val rect = visuals[node.id] ?: return@forEach
            val hovered =
                entering &&
                    transition == null &&
                    rect.contains(
                        viewport.worldX(mouseX.toDouble()),
                        viewport.worldY(mouseY.toDouble()),
                    )
            RecallDraw.box(gui, rect, hovered, alpha)
            RecallDraw.drawItem(
                gui,
                node.item,
                UiRect(rect.centerX - 12f, rect.centerY - 12f, 24f, 24f),
                alpha,
            )
            val title =
                Component.literal(node.title.ifBlank { node.id.path })
                    .withStyle(ChatFormatting.BOLD)
            RecallDraw.text(
                gui,
                font,
                title,
                rect.centerX - font.width(title) / 2f,
                rect.bottom + 7f,
                RecallDraw.withAlpha(RecallDraw.TEXT, alpha),
            )
            if (hovered)
                gui.setTooltipForNextFrame(font, RecallDraw.itemStack(node.item), mouseX, mouseY)
        }
    }

    private fun flight(rect: UiRect, progress: Float, entering: Boolean): UiRect {
        val motion = transition ?: return rect
        if (progress >= 1f) return rect
        val reverse = motion.reverse
        val distance =
            if (reverse) {
                if (entering) 1.7f - 0.7f * progress else 1f - 0.78f * progress
            } else {
                if (entering) 0.22f + 0.78f * progress else 1f + 0.7f * progress
            }
        val scale =
            if (entering) 0.55f + 0.45f * progress
            else if (reverse) 1f - 0.45f * progress else 1f - 0.25f * progress
        val pivotX = if (entering) motion.pivot?.centerX ?: 360f else motion.origin.centerX
        val pivotY = if (entering) motion.pivot?.centerY ?: 250f else motion.origin.centerY
        return UiRect(
            pivotX + (rect.centerX - pivotX) * distance - rect.width * scale / 2f,
            pivotY + (rect.centerY - pivotY) * distance - rect.height * scale / 2f,
            rect.width * scale,
            rect.height * scale,
        )
    }

    fun nodeRect(node: ContentSnapshot.MapNode): UiRect =
        engine?.rect(node) ?: UiRect(node.x + 18f, node.y + 1f, 28f, 28f)

    fun containsNode(screenX: Double, screenY: Double): Boolean =
        transition == null &&
            currentMap?.nodes?.any {
                card?.visualRect(it.id) == null &&
                    nodeRect(it).contains(viewport.worldX(screenX), viewport.worldY(screenY))
            } == true

    fun focusNode(node: ContentSnapshot.MapNode) {
        pendingFocus = Focus(session.mapId ?: return, node)
    }

    override fun onMouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean {
        if (transition != null) return true
        if (event.button() != 0 && event.button() != 2) return false
        val x = viewport.worldX(event.x())
        val y = viewport.worldY(event.y())
        val node =
            currentMap?.nodes?.firstOrNull {
                card?.visualRect(it.id) == null && nodeRect(it).contains(x, y)
            }
        if (event.button() == 0 && node != null) onNode(node)
        else if (event.button() == 0 && doubleClick) session.clearNode() else panning = true
        return true
    }

    override fun onMouseDragged(event: MouseButtonEvent, dragX: Double, dragY: Double): Boolean {
        if (!panning) return false
        viewport.pan(dragX.toFloat(), dragY.toFloat())
        return true
    }

    override fun onMouseReleased(event: MouseButtonEvent): Boolean {
        panning = false
        return true
    }

    override fun onMouseScrolled(
        mouseX: Double,
        mouseY: Double,
        scrollX: Double,
        scrollY: Double,
    ): Boolean {
        if (transition == null) viewport.zoom(mouseX, mouseY, scrollY)
        return true
    }
}
