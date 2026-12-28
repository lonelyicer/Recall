package im.ringlo.recall.content

import java.util.concurrent.atomic.AtomicReference

object ClientContentStore {
    private data class State(
        val epoch: Long? = null,
        val snapshot: ContentSnapshot = ContentSnapshot.empty(),
    )

    private val current = AtomicReference(State())

    fun snapshot(): ContentSnapshot = current.get().snapshot

    fun connectionEpoch(): Long = current.get().epoch ?: 0L

    fun installIfNew(incomingEpoch: Long, snapshot: ContentSnapshot) {
        // Server epochs are opaque. Only revisions within the current connection are ordered.
        current.updateAndGet { previous ->
            if (
                previous.epoch == null ||
                    previous.epoch == incomingEpoch &&
                        snapshot.revision > previous.snapshot.revision
            )
                State(incomingEpoch, snapshot)
            else previous
        }
    }

    fun install(connectionEpoch: Long, snapshot: ContentSnapshot) {
        current.set(State(connectionEpoch, snapshot))
    }

    fun clear() {
        current.set(State())
    }
}
