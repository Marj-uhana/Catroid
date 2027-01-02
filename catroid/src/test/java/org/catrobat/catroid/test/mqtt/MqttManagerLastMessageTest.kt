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

import org.catrobat.catroid.devices.mqtt.LastMqttMessage
import org.catrobat.catroid.devices.mqtt.MqttListener
import org.catrobat.catroid.devices.mqtt.MqttManager
import org.catrobat.catroid.devices.mqtt.MqttMultiplayerTransport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class MqttManagerLastMessageTest {

    private lateinit var fakeClient: FakeMqttClient
    private lateinit var manager: MqttManager

    private var now = 1000L

    @Before
    fun setUp() {
        fakeClient = FakeMqttClient()
        manager = MqttManager(FakeMqttClientFactory(fakeClient), { it.run() }, { now }) { it.run() }
        manager.connect(TEST_CONFIG)
    }

    private fun receive(topic: String, payload: String) {
        fakeClient.deliver(topic, payload)
        manager.dispatchPendingMessages()
    }

    @Test
    fun testLastMessageIsNullBeforeAnyMessage() {
        assertNull(manager.lastMessage)
    }

    @Test
    fun testArrivedMessageIsNotRecordedBeforeDispatch() {
        fakeClient.deliver("home/a", "1")

        assertNull(manager.lastMessage)
    }

    @Test
    fun testDispatchedMessageIsRecorded() {
        receive("home/a", "1")

        assertEquals(LastMqttMessage("home/a", "1", 1000L), manager.lastMessage)
    }

    @Test
    fun testReceivedAtIsTheTimeOfDispatch() {
        fakeClient.deliver("home/a", "1")
        now = 5000L
        manager.dispatchPendingMessages()

        assertEquals(5000L, manager.lastMessage?.receivedAtMillis)
    }

    @Test
    fun testNewerMessageReplacesTheOlderOne() {
        receive("home/a", "1")
        now = 2000L
        receive("home/b", "2")

        assertEquals(LastMqttMessage("home/b", "2", 2000L), manager.lastMessage)
    }

    @Test
    fun testLastMessageOfOneDispatchWins() {
        fakeClient.deliver("home/a", "1")
        fakeClient.deliver("home/b", "2")
        fakeClient.deliver("home/c", "3")
        manager.dispatchPendingMessages()

        assertEquals(LastMqttMessage("home/c", "3", 1000L), manager.lastMessage)
    }

    @Test
    fun testPreviouslyReadMessageIsUnchangedByANewerOne() {
        receive("home/a", "1")
        val first = manager.lastMessage
        now = 2000L
        receive("home/b", "2")

        assertEquals(LastMqttMessage("home/a", "1", 1000L), first)
    }

    @Test
    fun testMessageWithoutListenerIsRecorded() {
        receive("nobody/listens", "1")

        assertEquals("nobody/listens", manager.lastMessage?.topic)
    }

    @Test
    fun testMessageIsVisibleWhileTheListenerIsNotified() {
        var seen: LastMqttMessage? = null
        manager.register("home/a", MqttListener { _, _ -> seen = manager.lastMessage })

        receive("home/a", "1")

        assertEquals(LastMqttMessage("home/a", "1", 1000L), seen)
    }

    @Test
    fun testEveryListenerCallSeesItsOwnMessage() {
        val seen = mutableListOf<String?>()
        manager.register("home/a", MqttListener { _, _ -> seen.add(manager.lastMessage?.payload) })

        fakeClient.deliver("home/a", "1")
        fakeClient.deliver("home/a", "2")
        manager.dispatchPendingMessages()

        assertEquals(listOf("1", "2"), seen)
    }

    @Test
    fun testThrowingListenerDoesNotPreventRecording() {
        manager.register("home/a", MqttListener { _, _ -> throw IllegalStateException("listener failed") })

        receive("home/a", "1")

        assertEquals("1", manager.lastMessage?.payload)
    }

    @Test
    fun testEmptyPayloadIsRecorded() {
        receive("home/a", "")

        assertEquals("", manager.lastMessage?.payload)
    }

    @Test
    fun testUmlautsAreKept() {
        receive("home/k\u00fcche", "Gr\u00fc\u00dfe \u00c4\u00d6\u00dc")

        assertEquals(
            LastMqttMessage("home/k\u00fcche", "Gr\u00fc\u00dfe \u00c4\u00d6\u00dc", 1000L),
            manager.lastMessage
        )
    }

    @Test
    fun testMultiplayerMessageDoesNotReplaceTheLastMessage() {
        receive("home/a", "1")
        now = 2000L
        receive("${MqttMultiplayerTransport.TOPIC_ROOT}/room/sender/score", "2")

        assertEquals(LastMqttMessage("home/a", "1", 1000L), manager.lastMessage)
    }

    @Test
    fun testMultiplayerMessageStillReachesItsListener() {
        val listener = FakeListener()
        val topic = "${MqttMultiplayerTransport.TOPIC_ROOT}/room/sender/score"
        manager.register(MqttMultiplayerTransport.roomFilter("room"), listener)

        receive(topic, "2")

        assertEquals(listOf(topic to "2"), listener.received)
    }

    @Test
    fun testTopicSharingOnlyTheTextPrefixWithMultiplayerIsRecorded() {
        receive("${MqttMultiplayerTransport.TOPIC_ROOT}score", "1")

        assertEquals("catrobat/multiplayerscore", manager.lastMessage?.topic)
    }

    @Test
    fun testClearLastMessageResetsIt() {
        receive("home/a", "1")
        assertEquals("1", manager.lastMessage?.payload)

        manager.clearLastMessage()

        assertNull(manager.lastMessage)
    }

    @Test
    fun testClearLastMessageKeepsTheConnection() {
        manager.clearLastMessage()

        assertTrue(manager.isConnected)
    }

    @Test
    fun testMessageAfterClearLastMessageIsRecorded() {
        receive("home/a", "1")
        manager.clearLastMessage()

        receive("home/b", "2")

        assertEquals("2", manager.lastMessage?.payload)
    }

    @Test
    fun testDisconnectResetsTheLastMessage() {
        receive("home/a", "1")
        assertEquals("1", manager.lastMessage?.payload)

        manager.disconnect()

        assertNull(manager.lastMessage)
    }

    @Test
    fun testNewSessionStartsWithoutALastMessage() {
        receive("home/a", "1")
        assertEquals("1", manager.lastMessage?.payload)

        manager.disconnect()
        manager.connect(TEST_CONFIG)

        assertNull(manager.lastMessage)
    }

    @Test
    fun testMessageQueuedBeforeDisconnectIsNotRecordedInTheNextSession() {
        fakeClient.deliver("home/a", "1")

        manager.disconnect()
        manager.connect(TEST_CONFIG)
        manager.dispatchPendingMessages()

        assertNull(manager.lastMessage)
    }

    @Test
    fun testMessageDeliveredAfterDisconnectIsNotRecordedInTheNextSession() {
        manager.disconnect()
        fakeClient.deliver("home/a", "1")

        manager.connect(TEST_CONFIG)
        manager.dispatchPendingMessages()

        assertNull(manager.lastMessage)
    }

    @Test
    fun testDisconnectFromAListenerLeavesNoLastMessage() {
        manager.register("home/a", MqttListener { _, _ -> manager.disconnect() })
        fakeClient.deliver("home/a", "1")
        fakeClient.deliver("home/b", "2")

        manager.dispatchPendingMessages()

        assertNull(manager.lastMessage)
    }

    @Test
    fun testLostConnectionKeepsTheLastMessage() {
        receive("home/a", "1")

        fakeClient.dropConnection()

        assertFalse(manager.isConnected)
        assertEquals(LastMqttMessage("home/a", "1", 1000L), manager.lastMessage)
    }

    @Test
    fun testReconnectKeepsTheLastMessage() {
        receive("home/a", "1")
        fakeClient.dropConnection()

        assertTrue(manager.reconnectNow())

        assertTrue(manager.isConnected)
        assertEquals(LastMqttMessage("home/a", "1", 1000L), manager.lastMessage)
    }
}
