package com.v2ray.ang.ui.main

import com.v2ray.ang.dto.TestServiceMessage
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.dto.entities.ServerAffiliationInfo
import com.v2ray.ang.dto.entities.SubscriptionCache
import com.v2ray.ang.enums.EConfigType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * Group cache of the main screen (upstream `15811812`): a cache hit is returned instead of being
 * thrown away, and moving a profile keeps the cached order of its group while dropping the cached
 * All group, whose order is the concatenation of the subscription lists.
 */
class MainGroupManagerCacheTest {

    private class FakeDataSource(
        private val groups: Map<String, List<String>>
    ) : MainDataSource {
        var decoded = 0
        var encodedOrder: List<String>? = null

        override val mainServiceEvent: Flow<MainServiceEvent> = emptyFlow()
        override fun getSelectedSubscriptionId(): String = ""
        override fun setSelectedSubscriptionId(id: String) {}
        override fun getSelectServer(): String? = null
        override fun setSelectServer(guid: String) {}
        override fun getConfirmRemove(): Boolean = false
        override fun getDoubleColumnDisplay(): Boolean = false
        override fun isGroupAllDisplayEnabled(): Boolean = false
        override fun getString(resId: Int): String = ""
        override fun getString(resId: Int, vararg formatArgs: Any): String = ""
        override fun getSubscriptions(): List<SubscriptionCache> = emptyList()
        override fun getServerGuidList(groupId: String): List<String> = groups[groupId].orEmpty()
        override fun decodeServerConfig(guid: String): ProfileItem? {
            decoded++
            return ProfileItem.create(EConfigType.VLESS).apply { remarks = guid }
        }

        override fun decodeAffiliationInfo(guid: String): ServerAffiliationInfo? = null
        override fun encodeServerList(guids: List<String>, groupId: String) { encodedOrder = guids }
        override fun removeServer(guid: String) {}
        override fun removeAllServer(): Int = 0
        override fun removeInvalidServerByGuid(guid: String): Int = 0
        override fun removeInvalidServersInGroup(groupId: String): Int = 0
        override fun clearAllTestDelayResults(guids: List<String>) {}
        override fun sortByTestResultsForSub(subId: String) {}
        override fun getSubsList(): List<String> = emptyList()
        override suspend fun importBatchConfig(server: String?, subscriptionId: String, updateUI: Boolean): Pair<Int, Int> = Pair(0, 0)
        override fun shareNonCustomConfigsToClipboard(guids: List<String>): Int = 0
        override fun share2QRCode(guid: String): android.graphics.Bitmap? = null
        override fun share2Clipboard(guid: String): Boolean = false
        override fun sendMsg2Service(msgId: Int, content: String) {}
        override fun sendMsg2TestService(msg: TestServiceMessage, requestId: String?) {}
        override fun cancelAllPing() {}
        override fun testCurrentServerRealPing(requestId: String) {}
        override fun syncSubscriptions() {}
        override fun initAssets() {}
        override fun close() {}
    }

    private val scope = CoroutineScope(Dispatchers.Unconfined + SupervisorJob())

    @AfterEach
    fun tearDown() {
        scope.cancel()
    }

    private fun manager(dataSource: FakeDataSource) = MainGroupManager(
        dataSource = dataSource,
        scope = scope,
        ioDispatcher = Dispatchers.Unconfined,
        preloadDispatcher = Dispatchers.Unconfined
    )

    @Test
    fun cachedGroupIsReturnedWithoutDecodingItAgain() = runBlocking {
        val dataSource = FakeDataSource(mapOf("sub1" to listOf("g1", "g2")))
        val groupManager = manager(dataSource)

        val first = groupManager.loadGroup("sub1")
        val second = groupManager.loadGroup("sub1")

        assertEquals(listOf("g1", "g2"), first.map { it.guid })
        assertEquals(first, second)
        assertEquals(2, dataSource.decoded)
    }

    @Test
    fun forceRefreshRebuildsTheCachedGroup() = runBlocking {
        val dataSource = FakeDataSource(mapOf("sub1" to listOf("g1", "g2")))
        val groupManager = manager(dataSource)

        groupManager.loadGroup("sub1")
        groupManager.loadGroup("sub1", forceRefresh = true)

        assertEquals(4, dataSource.decoded)
    }

    @Test
    fun movedOrderIsAppliedToTheCachedGroup() = runBlocking {
        val dataSource = FakeDataSource(mapOf("sub1" to listOf("g1", "g2"), "" to listOf("g1", "g2")))
        val groupManager = manager(dataSource)
        groupManager.loadGroup("sub1")
        groupManager.loadGroup("")

        groupManager.applyMovedOrder("sub1", listOf("g2", "g1"))

        assertEquals(listOf("g2", "g1"), groupManager.getCachedServers("sub1")?.map { it.guid })
    }

    @Test
    fun movedOrderDropsTheCachedAllGroup() = runBlocking {
        val dataSource = FakeDataSource(mapOf("sub1" to listOf("g1", "g2"), "" to listOf("g1", "g2")))
        val groupManager = manager(dataSource)
        groupManager.loadGroup("sub1")
        groupManager.loadGroup("")

        groupManager.applyMovedOrder("sub1", listOf("g2", "g1"))

        assertNull(groupManager.getCachedServers(""))
    }

    @Test
    fun movedOrderKeepsAnUncachedGroupUncached() = runBlocking {
        val dataSource = FakeDataSource(mapOf("sub1" to listOf("g1", "g2"), "" to listOf("g1", "g2")))
        val groupManager = manager(dataSource)
        groupManager.loadGroup("")

        groupManager.applyMovedOrder("sub1", listOf("g2", "g1"))

        assertNull(groupManager.getCachedServers("sub1"))
        // The order of the All group follows the subscription lists, so its cache is dropped too.
        assertNull(groupManager.getCachedServers(""))
    }
}
