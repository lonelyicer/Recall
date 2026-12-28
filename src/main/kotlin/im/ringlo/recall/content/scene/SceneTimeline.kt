package im.ringlo.recall.content.scene

import im.ringlo.recall.content.ContentSnapshot
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.round

object SceneTimeline {
    // Deadlines use the first tick at or after the requested time. During playback only
    // consume elapsed ticks, then flush the final partial tick at the end of the scene.
    internal fun tickAt(seconds: Float, roundUp: Boolean = true): Long {
        val ticks = seconds * 20f
        val nearest = round(ticks)
        if (abs(ticks - nearest) <= Math.ulp(ticks)) return nearest.toLong()
        return if (roundUp) ceil(ticks).toLong() else ticks.toLong()
    }

    private val fadingOverlays =
        setOf(
            "overlay/show_text",
            "overlay/show_outline_with_text",
            "overlay/show_controls",
            "caption",
            "tooltip",
        )

    fun fadeDuration(type: net.minecraft.resources.Identifier): Float =
        if (type.namespace == "recall" && type.path in fadingOverlays) .5f else 0f

    fun validateReferences(scene: ContentSnapshot.SceneDefinition) {
        val sections = scene.blocks.mapTo(hashSetOf()) { it.group }.apply { add("main") }
        val entities = hashSetOf<String>()
        val specialElements = hashSetOf<String>()
        scene.steps
            .sortedBy { it.time }
            .filter { it.type.namespace == "recall" }
            .forEach { step ->
                val p = step.parameters
                val action = step.action
                val link = p.get("link")?.asString
                if (p.has("group")) {
                    require(step.group in sections) { "Unknown scene group ${step.group}" }
                }
                when (action) {
                    "world/show_independent_section",
                    "world/show_independent_section_immediately",
                    "world/make_section_independent" -> {
                        require(!link.isNullOrBlank()) { "$action requires a link" }
                        require(sections.add(link)) { "Duplicate scene section link $link" }
                    }
                    "world/create_entity",
                    "world/create_item_entity",
                    "special/create_birb",
                    "special/create_cart" ->
                        if (link != null) {
                            require(entities.add(link)) { "Duplicate entity link $link" }
                            if (action.startsWith("special/")) specialElements.add(link)
                        }
                    "reveal",
                    "hide",
                    "move",
                    "rotate",
                    "world/set_block",
                    "world/set_blocks",
                    "world/show_section",
                    "world/move_section",
                    "world/rotate_section",
                    "world/hide_independent_section",
                    "world/configure_center_of_rotation",
                    "world/configure_stabilization",
                    "world/show_section_and_merge",
                    "world/glue_block_onto" ->
                        require((link ?: step.group) in sections) { "Unknown section link $link" }
                    "world/modify_entity" ->
                        require(link in entities) { "Unknown entity link $link" }
                    "special/change_birb_pose",
                    "special/move_parrot",
                    "special/rotate_parrot",
                    "special/move_cart",
                    "special/rotate_cart" ->
                        require(link in specialElements) { "Unknown special element link $link" }
                    "special/hide_element" ->
                        require(link in specialElements || link in sections) {
                            "Unknown element link $link"
                        }
                    "show_base_plate" -> sections.add("base_plate")
                    "debug/schematic" -> sections.add("debug")
                }
            }
    }
}
