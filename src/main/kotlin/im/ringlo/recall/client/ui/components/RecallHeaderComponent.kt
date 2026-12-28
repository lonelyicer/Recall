package im.ringlo.recall.client.ui.components

import im.ringlo.recall.client.ui.RecallDraw
import im.ringlo.recall.client.ui.UiRect
import im.ringlo.recall.client.ui.components.layout.LayoutBox
import im.ringlo.recall.client.ui.components.navigation.RecallNavigationSession
import im.ringlo.recall.content.ContentSnapshot
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.sign
import net.minecraft.client.ScrollWheelHandler
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.input.MouseButtonEvent

class RecallHeaderComponent(
    private val font: Font,
    private val session: RecallNavigationSession,
    private val snapshot: () -> ContentSnapshot,
    private val onStep: (Int) -> Unit,
) : BaseComponent("header") {
    private val wheel = ScrollWheelHandler()
    private var title = ""
    private var subtitle = ""
    private var previous = LayoutBox()
    private var next = LayoutBox()
    val controlsBottom
        get() = next.bottom

    override fun layout(box: LayoutBox) {
        super.layout(box)
        val guide = session.currentGuide(snapshot())
        val available = (box.width - 48).coerceAtLeast(0)
        title =
            font.plainSubstrByWidth(
                guide?.title ?: "RECALL",
                minOf(195, (available / 1.5f).toInt()),
            )
        subtitle = font.plainSubstrByWidth(guide?.subtitle.orEmpty(), minOf(292, available))
        val textWidth = maxOf(ceil(font.width(title) * 1.5f).toInt(), font.width(subtitle))
        bounds.width = minOf(box.width, if (textWidth == 0) 40 else 48 + textWidth)
        previous = LayoutBox(box.x + 6, box.y - 14, 28, 14)
        next = LayoutBox(box.x + 6, box.y + 40, 28, 14)
    }

    public override fun hitTest(x: Double, y: Double): Boolean =
        snapshot().guides.size > 1 &&
            (bounds.contains(x, y) || previous.contains(x, y) || next.contains(x, y))

    override fun paint(gui: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        gui.nextStratum()
        val guide = session.currentGuide(snapshot())
        RecallDraw.drawItem(
            gui,
            guide?.icon,
            UiRect(bounds.x.toFloat(), bounds.y.toFloat(), 40f, 40f),
        )
        gui.pose().pushMatrix()
        gui.pose().translate(bounds.x + 48f, bounds.y + if (subtitle.isBlank()) 16f else 7f)
        gui.pose().scale(1.5f)
        gui.text(font, title, 0, 0, RecallDraw.TEXT)
        gui.pose().popMatrix()
        if (subtitle.isNotBlank())
            gui.text(font, subtitle, bounds.x + 48, bounds.y + 27, RecallDraw.MUTED)
    }

    fun drawArrows(gui: GuiGraphicsExtractor, mouseX: Double, mouseY: Double) {
        drawArrow(gui, previous, -1, previous.contains(mouseX, mouseY))
        drawArrow(gui, next, 1, next.contains(mouseX, mouseY))
    }

    private fun drawArrow(
        gui: GuiGraphicsExtractor,
        box: LayoutBox,
        direction: Int,
        hovered: Boolean,
    ) {
        val x = box.x + box.width / 2
        val y = box.y + box.height / 2
        val color = if (hovered) RecallDraw.TEXT else RecallDraw.ACCENT
        for (i in -3..3) {
            val left = x + i * 2 - 1
            val top = y + direction * (2 - abs(i)) - 1
            gui.fill(left, top + 1, left + 2, top + 3, 0xAA000000.toInt())
            gui.fill(left, top, left + 2, top + 2, color)
        }
    }

    override fun onMouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean {
        if (event.button() == 0) {
            when {
                previous.contains(event.x(), event.y()) -> onStep(-1)
                next.contains(event.x(), event.y()) -> onStep(1)
            }
        }
        return true
    }

    override fun onMouseScrolled(
        mouseX: Double,
        mouseY: Double,
        scrollX: Double,
        scrollY: Double,
    ): Boolean {
        val steps = wheel.onMouseScroll(0.0, scrollY).y
        if (steps != 0) onStep(-steps.sign)
        return true
    }
}
