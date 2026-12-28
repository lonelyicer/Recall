package im.ringlo.recall.server

import im.ringlo.recall.Recall
import net.neoforged.neoforge.event.AddServerReloadListenersEvent
import net.neoforged.neoforge.event.OnDatapackSyncEvent
import net.neoforged.neoforge.network.PacketDistributor
import net.neoforged.neoforge.resource.ListenerKey

object RecallServerEvents {
    val LISTENER_KEY: ListenerKey<RecallServerReloadListener> =
        ListenerKey.create(Recall.id("server_content"))

    @JvmStatic
    fun addReloadListener(event: AddServerReloadListenersEvent) {
        event.addRetainedListener(LISTENER_KEY, RecallServerReloadListener())
    }

    @JvmStatic
    fun syncDatapackContent(event: OnDatapackSyncEvent) {
        val listener = event.playerList.server.serverResources.managers().getListener(LISTENER_KEY)
        val payloads = listener.payloads()
        val remaining = payloads.drop(1).toTypedArray()
        event.relevantPlayers.forEach { player ->
            PacketDistributor.sendToPlayer(player, payloads.first(), *remaining)
        }
    }
}
