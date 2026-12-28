package im.ringlo.recall.client.ui.components

import com.mojang.blaze3d.platform.InputConstants
import im.ringlo.recall.client.ui.RecallDraw
import im.ringlo.recall.client.ui.RecallSpring
import im.ringlo.recall.client.ui.UiRect
import im.ringlo.recall.client.ui.components.layout.LayoutBox
import im.ringlo.recall.content.ContentSnapshot
import kotlin.math.roundToInt
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.input.CharacterEvent
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.client.input.PreeditEvent
import net.minecraft.network.chat.Component

class RecallSearchComponent(
    private val font: Font,
    onHit: (ContentSnapshot.MapDefinition, ContentSnapshot.MapNode) -> Unit,
) : BaseComponent("search") {
    private val expansion = RecallSpring(0.22f)
    private val bar = LayoutBox()
    private val hint = Component.translatable("gui.recipebook.search_hint")
    private var pinned = false
    private var waitForExit = false
    private val results =
        add(
            SearchResultsComponent(font) { map, node ->
                dismiss()
                onHit(map, node)
            }
        )
    private val input =
        EditBox(font, 1, font.lineHeight, hint).apply {
            isBordered = false
            setMaxLength(80)
            setTextColor(RecallDraw.TEXT)
            setResponder {
                if (it.isNotEmpty()) pinned = true
                results.search(it)
            }
        }

    override fun layout(box: LayoutBox) {
        super.layout(box)
        input.width = (bounds.width - 30).coerceAtLeast(1)
        input.y = bounds.y + (bounds.height - font.lineHeight + 1) / 2
        results.search(input.value)
        placeBar()
    }

    private fun placeBar() {
        bar.width = bounds.height + ((bounds.width - bounds.height) * expansion.value).roundToInt()
        bar.x = bounds.x + (bounds.width - bar.width) / 2
        bar.y = bounds.y
        bar.height = bounds.height
        if (input.x != bar.x + 21) input.x = bar.x + 21
    }

    override fun frame(seconds: Float) {
        expansion.setTarget(if (input.isFocused) 1f else 0f)
        expansion.tick(seconds)
        placeBar()
        results.place(bar, seconds)
    }

    public override fun hitTest(x: Double, y: Double) =
        bar.contains(x, y) || results.bounds.contains(x, y)

    override fun paint(gui: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        val hovered = hitTest(mouseX.toDouble(), mouseY.toDouble())
        if (!hovered) waitForExit = false
        val active = pinned || hovered && !waitForExit
        if (input.isFocused != active) input.isFocused = active

        gui.nextStratum()
        val alpha = expansion.value
        if (alpha > 0f) {
            val panel =
                UiRect(
                    bar.x + 4f,
                    results.bounds.y + 4f,
                    bar.width - 8f,
                    bar.height + results.bounds.height - 8f,
                )
            RecallDraw.box(gui, panel, pinned, alpha)
            if (results.visible)
                gui.fill(
                    bar.x + 4,
                    bar.y,
                    bar.right - 4,
                    bar.y + 1,
                    RecallDraw.withAlpha(0x30C0C0FF, alpha),
                )
        }
        drawMagnifier(
            gui,
            bar.x + 5,
            bar.y + 5,
            RecallDraw.withAlpha(RecallDraw.ACCENT, 0.55f + 0.45f * alpha),
        )
        if (bar.width < 32) return
        gui.enableScissor(input.x - 1, bar.y + 2, bar.right - 4, bar.bottom - 2)
        if (pinned) input.extractRenderState(gui, mouseX, mouseY, partialTick)
        else gui.text(font, hint, input.x, input.y, RecallDraw.withAlpha(RecallDraw.MUTED, alpha))
        gui.disableScissor()
    }

    private fun drawMagnifier(gui: GuiGraphicsExtractor, x: Int, y: Int, color: Int) {
        gui.fill(x + 2, y, x + 5, y + 1, color)
        gui.fill(x + 2, y + 6, x + 5, y + 7, color)
        gui.fill(x, y + 2, x + 1, y + 5, color)
        gui.fill(x + 6, y + 2, x + 7, y + 5, color)
        gui.fill(x + 1, y + 1, x + 2, y + 2, color)
        gui.fill(x + 5, y + 1, x + 6, y + 2, color)
        gui.fill(x + 1, y + 5, x + 2, y + 6, color)
        gui.fill(x + 5, y + 5, x + 7, y + 6, color)
        for (i in 6..8) gui.fill(x + i - 1, y + i, x + i + 2, y + i + 1, color)
        gui.fill(x + 8, y + 9, x + 10, y + 10, color)
    }

    private fun focusInput() {
        pinned = true
        waitForExit = false
        if (!input.isFocused) input.isFocused = true
    }

    fun dismiss() {
        if (!input.isFocused) return
        input.isFocused = false
        input.value = ""
        pinned = false
        waitForExit = true
    }

    override fun dispose() {
        dismiss()
        super.dispose()
    }

    override fun onMouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean {
        if (event.button() == 0 && bar.contains(event.x(), event.y())) {
            focusInput()
            input.onClick(event, doubleClick)
        }
        return true
    }

    override fun onMouseDragged(event: MouseButtonEvent, dragX: Double, dragY: Double) =
        pinned && input.mouseDragged(event, dragX, dragY)

    override fun onMouseScrolled(
        mouseX: Double,
        mouseY: Double,
        scrollX: Double,
        scrollY: Double,
    ): Boolean {
        results.scroll(mouseX, mouseY, scrollY)
        return true
    }

    override fun onKeyPressed(event: KeyEvent): Boolean {
        if (
            event.key() == InputConstants.KEY_F &&
                event.hasControlDown() &&
                !event.hasAltDown() &&
                !event.hasShiftDown()
        ) {
            focusInput()
            input.moveCursorToEnd(false)
            input.setHighlightPos(0)
            return true
        }
        if (!input.isFocused) return false
        when (event.key()) {
            InputConstants.KEY_ESCAPE -> dismiss()
            InputConstants.KEY_UP -> results.move(-1)
            InputConstants.KEY_DOWN -> results.move(1)
            InputConstants.KEY_RETURN,
            InputConstants.KEY_NUMPADENTER -> results.choose()
            else -> return input.keyPressed(event)
        }
        return true
    }

    override fun onCharTyped(event: CharacterEvent) = input.charTyped(event)

    fun preeditUpdated(event: PreeditEvent?): Boolean {
        if (!input.isFocused) return false
        if (event != null) pinned = true
        return input.preeditUpdated(event)
    }
}
