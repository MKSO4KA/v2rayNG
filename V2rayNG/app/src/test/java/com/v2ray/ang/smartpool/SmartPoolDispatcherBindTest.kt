package com.v2ray.ang.smartpool

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * T9: the pool dispatcher on 10808 listens on loopback by default and on all interfaces when
 * the LAN sharing switch is on. Bind addresses are checked without opening a socket.
 */
class SmartPoolDispatcherBindTest {

    private fun nodes(count: Int): List<ProfileItem> = (1..count).map { i ->
        ProfileItem.create(EConfigType.VLESS).apply {
            remarks = "Node-$i"
            server = "10.0.1.$i"
            serverPort = "443"
        }
    }

    @Test
    fun bindAddressResolvesLoopbackAndWildcard() {
        val loopback = SmartPoolDispatcher.bindAddress(AppConfig.LOOPBACK, SmartPoolConstants.DISPATCHER_PORT)
        assertTrue(loopback.address.isLoopbackAddress, "127.0.0.1 must resolve to a loopback address")
        assertEquals(10808, loopback.port)
        assertFalse(loopback.address.isAnyLocalAddress)

        val lan = SmartPoolDispatcher.bindAddress(AppConfig.ALL_INTERFACES, SmartPoolConstants.DISPATCHER_PORT)
        assertTrue(lan.address.isAnyLocalAddress, "0.0.0.0 must resolve to the wildcard address")
        assertEquals(10808, lan.port)
        assertFalse(lan.address.isLoopbackAddress)
    }

    @Test
    fun dispatcherListensOnLoopbackByDefault() {
        val dispatcher = SmartPoolDispatcher(SmartPoolBalancer(nodes(2)), listenPort = 30108)
        assertEquals(AppConfig.LOOPBACK, dispatcher.listenHost, "LAN sharing must be off by default")
    }

    @Test
    fun dispatcherListensOnAllInterfacesWhenSharingIsOn() {
        val dispatcher = SmartPoolDispatcher(SmartPoolBalancer(nodes(2)), listenPort = 30108, listenHost = AppConfig.ALL_INTERFACES)
        assertEquals("0.0.0.0", dispatcher.listenHost)
        assertTrue(
            SmartPoolDispatcher.bindAddress(dispatcher.listenHost, SmartPoolConstants.DISPATCHER_PORT).address.isAnyLocalAddress,
            "the dispatcher must bind the wildcard address when the switch is on"
        )
    }
}
