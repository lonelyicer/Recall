package im.ringlo.recall.client.ui.components

import com.mojang.blaze3d.platform.InputConstants
import im.ringlo.recall.client.tooltip.RecallItemIndex
import im.ringlo.recall.client.ui.RecallDraw
import im.ringlo.recall.client.ui.components.layout.LayoutBox
import im.ringlo.recall.client.ui.components.map.MapCanvasComponent
import im.ringlo.recall.client.ui.components.map.MapViewport
import im.ringlo.recall.client.ui.components.navigation.RecallNavigationComponent
import im.ringlo.recall.client.ui.components.navigation.RecallNavigationSession
import im.ringlo.recall.client.ui.components.nodecard.NodeCardComponent
import im.ringlo.recall.client.ui.components.scene.SceneFullscreenComponent
import im.ringlo.recall.client.ui.components.scene.ScenePreviewComponent
import im.ringlo.recall.content.ClientContentStore
import im.ringlo.recall.content.ContentSnapshot
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.client.input.PreeditEvent
import net.minecraft.resources.Identifier

class RecallRoot(font: Font) : BaseComponent("recall-root") {
    private class GuideChange(val id: Identifier, val select: () -> Unit)

    private val session = RecallNavigationSession()
    private var pendingGuide: GuideChange? = null
    private var guideFade = 0f
    private var revision = Long.MIN_VALUE
    private var laidOutWidth = -1
    private var laidOutHeight = -1

    private val viewport = MapViewport()
    private val map =
        add(MapCanvasComponent(font, session, ClientContentStore::snapshot, viewport, ::selectNode))
    private val navigation = add(RecallNavigationComponent(font, session, ::selectMap))
    private val card =
        add(NodeCardComponent(font, session, ClientContentStore::snapshot, viewport, map::nodeRect))
    private val header =
        add(RecallHeaderComponent(font, session, ClientContentStore::snapshot, ::stepGuide))
    private val search = add(RecallSearchComponent(font, ::focusSearchResult))
    private val fullscreen = add(SceneFullscreenComponent())

    fun openItem(item: Identifier) {
        val (definition, node) = RecallItemIndex.find(item) ?: return
        val snapshot = ClientContentStore.snapshot()
        session.selectMap(definition, snapshot)
        invalidateAll()
        layoutIfNeeded(bounds.width, bounds.height)
        viewport.focus(map.nodeRect(node))
        session.selectNode(node)
        node.articleIds.singleOrNull()?.let(snapshot.articles::get)?.let(session::selectArticle)
        invalidateAll()
    }

    fun isItemSubject(item: Identifier): Boolean =
        session.currentNode(ClientContentStore.snapshot())?.item == item

    fun toggleSceneFullscreen(scene: ScenePreviewComponent) {
        if (scene.expanded) fullscreen.close() else fullscreen.open(scene)
    }

    init {
        map.connectCard(card)
        navigation.nodeAt = map::containsNode
    }

    fun layoutIfNeeded(width: Int, height: Int) {
        val snapshot = ClientContentStore.snapshot()
        if (revision != snapshot.revision) {
            revision = snapshot.revision
            pendingGuide = null
            session.install(snapshot)
            laidOutWidth = -1
            laidOutHeight = -1
            navigation.invalidate()
            map.invalidate()
            card.invalidate()
            search.invalidate()
        }
        if (width != laidOutWidth || height != laidOutHeight || isDirty()) {
            layout(LayoutBox(0, 0, width, height))
            laidOutWidth = width
            laidOutHeight = height
        }
    }

    override fun layout(box: LayoutBox) {
        super.layout(box)
        map.layout(LayoutBox(box.x, box.y, box.width, box.height))
        header.layout(LayoutBox(box.x + 16, box.y + 16, (box.width - 32).coerceAtLeast(0), 44))
        val navigationTop =
            if (ClientContentStore.snapshot().guides.size > 1) header.controlsBottom + 6
            else box.y + 24
        navigation.layout(
            LayoutBox(
                box.x + 16,
                navigationTop,
                minOf(168, (box.width - 32).coerceAtLeast(0)),
                (box.bottom - navigationTop - 24).coerceAtLeast(0),
            )
        )
        card.layout(LayoutBox(box.x, box.y, box.width, box.height))
        val searchWidth = minOf(168, (box.width - 16).coerceAtLeast(20))
        search.layout(
            LayoutBox(box.x + (box.width - searchWidth) / 2, box.bottom - 26, searchWidth, 20)
        )
        fullscreen.layout(LayoutBox(box.x, box.y, box.width, box.height))
    }

    override fun extract(gui: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        if (!visible) return
        gui.fill(0, 0, bounds.width, bounds.height, 0xB0101012.toInt())
        val x = mouseX.toDouble()
        val y = mouseY.toDouble()
        val overSearch = search.hitTest(x, y)
        val overHeader = !fullscreen.visible && !overSearch && header.hitTest(x, y)
        // Keep tooltips from the underlying guide out of the controls and the fade.
        children.forEach { child ->
            val covered =
                when (child) {
                    fullscreen -> false
                    search -> fullscreen.visible
                    header -> fullscreen.visible || overSearch
                    else -> fullscreen.visible || overSearch || overHeader || guideFade > 0f
                }
            if (covered) child.extract(gui, -10000, -10000, partialTick)
            else child.extract(gui, mouseX, mouseY, partialTick)
            if (child === header) {
                if (guideFade > 0f) {
                    gui.nextStratum()
                    gui.fill(
                        0,
                        0,
                        bounds.width,
                        bounds.height,
                        RecallDraw.withAlpha(0xFF101012.toInt(), RecallDraw.smoothstep(guideFade)),
                    )
                }
                if (overHeader) header.drawArrows(gui, x, y)
            }
        }
    }

    override fun frame(seconds: Float) {
        val change = pendingGuide
        val step = seconds / FADE_SECONDS
        if (change == null) {
            guideFade = (guideFade - step).coerceAtLeast(0f)
        } else {
            guideFade = (guideFade + step).coerceAtMost(1f)
            if (guideFade == 1f) {
                pendingGuide = null
                change.select()
                invalidateAll()
                layoutIfNeeded(bounds.width, bounds.height)
            }
        }
        super.frame(seconds)
        map.advanceLayout(seconds)
    }

    private fun guideInputBlocked(x: Double, y: Double) =
        (pendingGuide != null || guideFade > 0f) &&
            !fullscreen.visible &&
            !search.hitTest(x, y) &&
            !header.hitTest(x, y)

    override fun mouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean {
        if (!fullscreen.visible && !search.hitTest(event.x(), event.y())) search.dismiss()
        if (guideInputBlocked(event.x(), event.y())) return true
        return super.mouseClicked(event, doubleClick)
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, scrollX: Double, scrollY: Double) =
        guideInputBlocked(mouseX, mouseY) || super.mouseScrolled(mouseX, mouseY, scrollX, scrollY)

    fun preeditUpdated(event: PreeditEvent?): Boolean =
        !fullscreen.visible && search.preeditUpdated(event)

    override fun keyPressed(event: KeyEvent): Boolean {
        if (super.keyPressed(event)) return true
        if (event.key() == InputConstants.KEY_ESCAPE) {
            when {
                session.selectedArticleId != null -> session.collapseArticle()
                session.selectedNodeId != null -> session.clearNode()
                else -> return false
            }
            card.invalidate()
            return true
        }
        return false
    }

    private fun stepGuide(delta: Int) {
        val guides = ClientContentStore.snapshot().guides.values.toList()
        if (guides.size < 2) return
        val from = guides.indexOfFirst { it.id == (pendingGuide?.id ?: session.guideId) }
        if (from < 0) return
        val guide = guides[Math.floorMod(from + delta, guides.size)]
        pendingGuide =
            if (guide.id == session.guideId) null
            else GuideChange(guide.id) { session.selectGuide(guide) }
    }

    private fun selectMap(mapDefinition: ContentSnapshot.MapDefinition) {
        session.selectMap(mapDefinition, ClientContentStore.snapshot())
        invalidateAll()
    }

    private fun invalidateAll() {
        map.invalidate()
        navigation.invalidate()
        header.invalidate()
        card.invalidate()
        search.invalidate()
    }

    private fun selectNode(node: ContentSnapshot.MapNode) {
        session.selectNode(node)
        map.invalidate()
        card.invalidate()
    }

    private fun focusSearchResult(
        mapDefinition: ContentSnapshot.MapDefinition,
        node: ContentSnapshot.MapNode,
    ) {
        val snapshot = ClientContentStore.snapshot()
        val owner = snapshot.guides.values.firstOrNull { mapDefinition.id in it.maps } ?: return
        val change =
            GuideChange(owner.id) {
                session.selectMap(mapDefinition, snapshot)
                map.focusNode(node)
            }
        if (owner.id != session.guideId) {
            pendingGuide = change
        } else {
            pendingGuide = null
            change.select()
            invalidateAll()
        }
    }

    private companion object {
        const val FADE_SECONDS = 0.14f
    }
}
