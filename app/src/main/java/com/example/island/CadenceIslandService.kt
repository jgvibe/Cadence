package com.example.island

import com.sameerasw.island.sdk.BriefCardPayload
import com.sameerasw.island.sdk.HostInfo
import com.sameerasw.island.sdk.IslandHostHandle
import com.sameerasw.island.sdk.IslandPayload
import com.sameerasw.island.sdk.IslandProviderService

class CadenceIslandService : IslandProviderService() {
    override fun onHostAttached(host: IslandHostHandle, info: HostInfo) {
        host.publish(
            IslandPayload(
                briefCards = listOf(
                    BriefCardPayload(
                        key = "cadence_poc",
                        title = "Hello World",
                    ),
                ),
            ),
        )
    }
}
