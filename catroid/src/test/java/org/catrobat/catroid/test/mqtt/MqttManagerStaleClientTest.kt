/*
 * Catroid: An on-device visual programming system for Android devices
 * Copyright (C) 2010-2026 The Catrobat Team
 * (<http://developer.catrobat.org/credits>)
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 *
 * An additional term exception under section 7 of the GNU Affero
 * General Public License, version 3, is available at
 * http://developer.catrobat.org/license_additional_term
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package org.catrobat.catroid.test.mqtt

import org.catrobat.catroid.devices.mqtt.MqttClientFactory
import org.catrobat.catroid.devices.mqtt.MqttManager
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.Executor

class MqttManagerStaleClientTest {

    private val firstClient = FakeMqttClient()
    private val secondClient = FakeMqttClient()

    // Collects the teardown without running it, so the old client outlives its session.
    private val pendingTeardowns = mutableListOf<Runnable>()

    private lateinit var manager: MqttManager

    @Before
    fun setUp() {
        manager = MqttManager(
            SequentialClientFactory(firstClient, secondClient),
            { it.run() },
            teardownExecutor = Executor { pendingTeardowns.add(it) }
        )
    }

    @After
    fun tearDown() {
        // Stops the reconnect a dropped connection has scheduled.
        manager.disconnect()
    }

    private fun startNextSession() {
        manager.connect(TEST_CONFIG)
        manager.disconnect()
        manager.connect(TEST_CONFIG)
    }

    @Test
    fun testMessageOfTheOldClientDoesNotReachTheNewSession() {
        startNextSession()
        val listener = FakeListener()
        manager.register("home/a", listener)

        firstClient.deliver("home/a", "old")
        manager.dispatchPendingMessages()

        assertNull(manager.lastMessage)
        assertEquals(emptyList<Pair<String, String>>(), listener.received)
    }

    @Test
    fun testMessageOfTheNewClientArrivesBeforeTheOldOneIsTornDown() {
        startNextSession()
        val listener = FakeListener()
        manager.register("home/a", listener)
        assertFalse(firstClient.disconnectCalled)

        secondClient.deliver("home/a", "new")
        manager.dispatchPendingMessages()

        assertEquals("new", manager.lastMessage?.payload)
        assertEquals(listOf("home/a" to "new"), listener.received)
    }

    @Test
    fun testLostConnectionOfTheOldClientLeavesTheNewSessionUntouched() {
        startNextSession()
        manager.subscribe(TEST_CONFIG, "home/a")

        firstClient.dropConnection()

        assertEquals(setOf("home/a"), manager.activeSubscriptions)
        assertTrue(manager.isConnected)
    }

    @Test
    fun testClientStillConnectingWhenTheNextSessionOpensIsDiscarded() {
        firstClient.onConnect = {
            manager.disconnect()
            // Reopens the session without connecting: a real second connect() would
            // wait for this one to finish before it creates its client.
            manager.connect(TEST_CONFIG.copy(host = ""))
        }

        assertFalse(manager.connect(TEST_CONFIG))
        pendingTeardowns.forEach { it.run() }

        assertTrue(firstClient.closeCalled)
        assertFalse(manager.isConnected)
        assertTrue(manager.connect(TEST_CONFIG))
        assertTrue(secondClient.connectCalled)
    }

    @Test
    fun testClientGivenUpOnDoesNotDeliverIntoTheSessionItWasMadeFor() {
        firstClient.throwOnConnect = true
        assertFalse(manager.connect(TEST_CONFIG))
        assertTrue(manager.connect(TEST_CONFIG))
        val listener = FakeListener()
        manager.register("home/a", listener)

        // Its CONNACK arrived after the connect had timed out.
        firstClient.deliver("home/a", "late")
        manager.dispatchPendingMessages()

        assertNull(manager.lastMessage)
        assertEquals(emptyList<Pair<String, String>>(), listener.received)

        secondClient.deliver("home/a", "current")
        manager.dispatchPendingMessages()

        assertEquals(listOf("home/a" to "current"), listener.received)
    }

    @Test
    fun testMessageArrivesAfterAReconnectWithinTheSameSession() {
        manager.connect(TEST_CONFIG)
        firstClient.dropConnection()
        assertTrue(manager.reconnectNow())

        secondClient.deliver("home/a", "again")
        manager.dispatchPendingMessages()

        assertEquals("again", manager.lastMessage?.payload)
    }

    private class SequentialClientFactory(vararg clients: FakeMqttClient) : MqttClientFactory {
        private val remaining = clients.toMutableList()

        override fun create(brokerUrl: String, clientId: String): FakeMqttClient =
            remaining.removeAt(0)
    }
}
