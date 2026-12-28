package im.ringlo.recall.server

import im.ringlo.recall.Recall
import im.ringlo.recall.content.ContentCodec
import im.ringlo.recall.content.ContentResources
import im.ringlo.recall.content.ContentSnapshot
import im.ringlo.recall.network.RecallContentPayload
import java.util.concurrent.atomic.AtomicLong
import net.minecraft.server.packs.resources.ResourceManager
import net.minecraft.server.packs.resources.SimplePreparableReloadListener
import net.minecraft.util.profiling.ProfilerFiller

class RecallServerReloadListener :
    SimplePreparableReloadListener<RecallServerReloadListener.Prepared>() {
    class Prepared(val snapshot: ContentSnapshot) {
        val payloads =
            RecallContentPayload.split(
                SESSION_EPOCH,
                snapshot.revision,
                ContentCodec.encodeSnapshot(snapshot),
            )
    }

    private var current = Prepared(ContentSnapshot.empty())

    override fun prepare(
        resourceManager: ResourceManager,
        profiler: ProfilerFiller,
    ): Prepared =
        Prepared(
            ContentResources.load(resourceManager).copy(revision = NEXT_REVISION.incrementAndGet())
        )

    override fun apply(
        prepared: Prepared,
        resourceManager: ResourceManager,
        profiler: ProfilerFiller,
    ) {
        current = prepared
        Recall.LOGGER.info(
            "Loaded {} Recall guides (revision {})",
            prepared.snapshot.guides.size,
            prepared.snapshot.revision,
        )
    }

    fun snapshot(): ContentSnapshot = current.snapshot

    fun payloads(): List<RecallContentPayload> = current.payloads

    companion object {
        private val SESSION_EPOCH = System.nanoTime()
        private val NEXT_REVISION = AtomicLong()
    }
}
