package im.ringlo.recall.client.ui.components

import im.ringlo.recall.client.ui.RecallDraw
import im.ringlo.recall.client.ui.RecallSpring
import im.ringlo.recall.client.ui.UiRect
import im.ringlo.recall.client.ui.components.layout.LayoutBox
import im.ringlo.recall.content.ClientContentStore
import im.ringlo.recall.content.ContentSnapshot
import im.ringlo.recall.content.ContentSnapshot.MapDefinition
import im.ringlo.recall.content.ContentSnapshot.MapNode
import kotlin.math.roundToInt
import net.minecraft.client.ScrollWheelHandler
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component

internal class SearchResultsComponent(
    private val font: Font,
    private val onHit: (MapDefinition, MapNode) -> Unit,
) : BaseComponent("search-results") {
    private val expansion = RecallSpring(0.2f)
    private var revision = Long.MIN_VALUE
    private var query = ""
    private var matches: List<Pair<MapDefinition, MapNode>> = emptyList()
    private var selected = 0
    private var first = 0
    private var wheel = ScrollWheelHandler()
    private var rows = MAX_ROWS
    private var dragOffset: Float? = null
    private var lastMouseX = 0
    private var lastMouseY = 0
    private val maxFirst
        get() = (matches.size - rows).coerceAtLeast(0)

    fun search(text: String) {
        val snapshot = ClientContentStore.snapshot()
        val normalized = text.trim().lowercase()
        if (revision == snapshot.revision && normalized == query) return
        revision = snapshot.revision
        query = normalized
        first = 0
        wheel = ScrollWheelHandler()
        selected = 0
        dragOffset = null
        matches =
            if (query.isEmpty()) emptyList()
            else
                buildList {
                    snapshot.guides.values
                        .asSequence()
                        .flatMap { it.maps }
                        .distinct()
                        .mapNotNull(snapshot.maps::get)
                        .forEach { map ->
                            for (node in map.nodes) {
                                if (node.matches(snapshot)) add(map to node)
                            }
                        }
                }
    }

    private fun MapNode.matches(snapshot: ContentSnapshot): Boolean =
        title.contains(query, true) ||
            summary.contains(query, true) ||
            articleIds.any { id ->
                val article = snapshot.articles[id] ?: return@any false
                article.title.contains(query, true) ||
                    article.body.contains(query, true) ||
                    article.tags.any { it.contains(query, true) }
            }

    fun place(bar: LayoutBox, seconds: Float) {
        rows = ((bar.y - 12) / ROW_HEIGHT).coerceIn(1, MAX_ROWS)
        keepSelectionVisible()
        val count = if (query.isEmpty()) 0 else matches.size.coerceIn(1, rows)
        val target = if (count == 0) 0 else count * ROW_HEIGHT + 4
        expansion.setTarget(target.toFloat() / MAX_HEIGHT)
        expansion.tick(seconds)
        val height =
            (expansion.value * MAX_HEIGHT).roundToInt().coerceAtMost(bar.y.coerceAtLeast(0))
        if (
            bounds.x == bar.x &&
                bounds.bottom == bar.y &&
                bounds.width == bar.width &&
                bounds.height == height
        )
            return
        layout(LayoutBox(bar.x, bar.y - height, bar.width, height))
        visible = height > 4 && bar.width > 30
        clip = UiRect(bounds.x + 4f, bounds.y + 4f, bounds.width - 8f, height - 4f)
    }

    private val thumbHeight
        get() = ((bounds.height - 4f) * rows / matches.size).coerceAtLeast(6f)

    private val thumbTravel
        get() = bounds.height - 4f - thumbHeight

    private val thumbTop
        get() = bounds.y + 4f + thumbTravel * first / maxFirst

    private fun indexAt(x: Double, y: Double): Int? {
        if (
            clip?.contains(x.toFloat(), y.toFloat()) != true ||
                maxFirst > 0 && x >= bounds.right - 9
        )
            return null
        val index = first + (y.toInt() - bounds.y - 4) / ROW_HEIGHT
        return index.takeIf { it in matches.indices && it < first + rows }
    }

    override fun paint(gui: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        if (query.isEmpty()) return
        if (mouseX != lastMouseX || mouseY != lastMouseY) {
            lastMouseX = mouseX
            lastMouseY = mouseY
            if (dragOffset == null)
                indexAt(mouseX.toDouble(), mouseY.toDouble())?.let { selected = it }
        }
        if (matches.isEmpty()) {
            gui.text(
                font,
                Component.translatable("screen.recall.search.empty"),
                bounds.x + 9,
                bounds.y + 9,
                RecallDraw.MUTED,
            )
        }
        for (index in first until minOf(matches.size, first + rows)) {
            val (map, node) = matches[index]
            val top = bounds.y + 4 + (index - first) * ROW_HEIGHT
            if (top >= bounds.bottom) break
            val right = bounds.right - if (maxFirst > 0) 9 else 4
            if (index == selected) {
                gui.fill(bounds.x + 4, top, right, top + ROW_HEIGHT, 0x40C0C0FF)
                gui.fill(bounds.x + 4, top, bounds.x + 5, top + ROW_HEIGHT, RecallDraw.ACCENT)
            }
            RecallDraw.drawItem(gui, node.item, UiRect(bounds.x + 7f, top + 2f, 14f, 14f))
            val available = (right - bounds.x - 29).coerceAtLeast(0)
            val mapName = font.plainSubstrByWidth(map.title, available / 3)
            val nameWidth = font.width(mapName)
            val title =
                font.plainSubstrByWidth(node.title, (available - nameWidth - 5).coerceAtLeast(0))
            gui.text(
                font,
                title,
                bounds.x + 24,
                top + 5,
                if (index == selected) RecallDraw.ACCENT else RecallDraw.TEXT,
            )
            gui.text(font, mapName, right - 4 - nameWidth, top + 5, RecallDraw.MUTED)
        }
        if (maxFirst > 0) {
            gui.fill(bounds.right - 6, bounds.y + 4, bounds.right - 4, bounds.bottom, 0x30C0C0FF)
            RecallDraw.rect(
                gui,
                UiRect(bounds.right - 6f, thumbTop, 2f, thumbHeight),
                RecallDraw.ACCENT,
            )
        }
    }

    fun move(delta: Int) {
        if (matches.isEmpty()) return
        selected = (selected + delta).coerceIn(matches.indices)
        keepSelectionVisible()
    }

    private fun keepSelectionVisible() {
        first = first.coerceIn((selected - rows + 1).coerceAtLeast(0), minOf(selected, maxFirst))
    }

    fun choose() {
        val (map, node) = matches.getOrNull(selected) ?: return
        onHit(map, node)
    }

    fun scroll(mouseX: Double, mouseY: Double, delta: Double) {
        if (maxFirst <= 0 || delta == 0.0) return
        val steps = wheel.onMouseScroll(0.0, delta).y
        if (steps == 0) return
        first = (first - steps).coerceIn(0, maxFirst)
        selected = indexAt(mouseX, mouseY) ?: selected.coerceIn(first, first + rows - 1)
    }

    override fun onMouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean {
        if (event.button() != 0) return true
        if (maxFirst > 0 && event.x() >= bounds.right - 9) {
            val y = event.y().toFloat()
            dragOffset =
                if (y in thumbTop..(thumbTop + thumbHeight)) y - thumbTop else thumbHeight / 2f
            drag(y)
        } else {
            indexAt(event.x(), event.y())?.let {
                selected = it
                choose()
            }
        }
        return true
    }

    private fun drag(y: Float) {
        val offset = dragOffset ?: return
        if (thumbTravel <= 0f || maxFirst <= 0) return
        first =
            ((y - bounds.y - 4f - offset) / thumbTravel * maxFirst)
                .roundToInt()
                .coerceIn(0, maxFirst)
        selected = selected.coerceIn(first, first + rows - 1)
    }

    override fun onMouseDragged(event: MouseButtonEvent, dragX: Double, dragY: Double): Boolean {
        drag(event.y().toFloat())
        return true
    }

    override fun onMouseReleased(event: MouseButtonEvent): Boolean {
        dragOffset = null
        return true
    }

    private companion object {
        const val ROW_HEIGHT = 18
        const val MAX_ROWS = 5
        const val MAX_HEIGHT = MAX_ROWS * ROW_HEIGHT + 4
    }
}
