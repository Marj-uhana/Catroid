/*
 * Catroid: An on-device visual programming system for Android devices
 * Copyright (C) 2010-2027 The Catrobat Team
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

import org.catrobat.catroid.content.EventWrapper
import org.catrobat.catroid.content.MqttScript
import org.catrobat.catroid.content.Project
import org.catrobat.catroid.content.Scene
import org.catrobat.catroid.content.Sprite
import org.catrobat.catroid.devices.mqtt.MqttManager
import org.catrobat.catroid.devices.mqtt.MqttMultiplayerTransport
import org.catrobat.catroid.devices.mqtt.MqttScriptRegistrar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.spy
import org.mockito.Mockito.times
import org.mockito.Mockito.verify

// Every stage opens its own session, also when the previous stage never disconnected.
class MqttManagerSessionTest {

    private val client = FakeMqttClient()
    private val factory = FakeMqttClientFactory(client)
    private val manager = MqttManager(factory, { it.run() }) { it.run() }

    private fun startStage(): Int {
        val session = manager.openSession()
        assertTrue(manager.connectSession(TEST_CONFIG, session))
        return session
    }

    private fun receive(topic: String, payload: String) {
        client.deliver(topic, payload)
        manager.dispatchPendingMessages()
    }

    @Test
    fun testNextSessionHasNoLastMessage() {
        startStage()
        receive("home/a", "old")

        startStage()

        assertNull(manager.lastMessage)
    }

    @Test
    fun testListenerOfThePreviousSessionIsRemoved() {
        val oldListener = FakeListener()
        val session = startStage()
        manager.register("home/a", oldListener, session)

        startStage()
        receive("home/a", "new")

        assertEquals(emptyList<Pair<String, String>>(), oldListener.received)
    }

    @Test
    fun testQueuedMessageOfThePreviousSessionIsNotDispatched() {
        startStage()
        client.deliver("home/a", "queued")

        val session = startStage()
        val listener = FakeListener()
        manager.register("home/a", listener, session)
        manager.dispatchPendingMessages()

        assertNull(manager.lastMessage)
        assertEquals(emptyList<Pair<String, String>>(), listener.received)
    }

    @Test
    fun testNextSessionConnectsWithItsOwnConfiguration() {
        startStage()

        val session = manager.openSession()
        manager.connectSession(TEST_CONFIG.copy(host = "other-broker"), session)

        assertEquals("tcp://other-broker:1883", factory.lastBrokerUrl)
    }

    @Test
    fun testScriptEventFiresOnceInTheNextSession() {
        val project = spy(Project())
        val scene = Scene("scene", project)
        project.addScene(scene)
        scene.addSprite(Sprite("receiver").apply { addScript(MqttScript("game/start")) })
        repeat(2) {
            MqttScriptRegistrar(manager, TEST_CONFIG, startStage()).registerScriptsOf(project)
        }

        receive("game/start", "GO")

        verify(project, times(1)).fireToAllSprites(any(EventWrapper::class.java))
    }

    @Test
    fun testEndedSessionDoesNotConnectAfterTheStageWasLeft() {
        val session = manager.openSession()
        manager.disconnect()

        assertFalse(manager.connectSession(TEST_CONFIG, session))

        assertFalse(client.connectCalled)
        assertFalse(manager.isConnected)
        assertFalse(manager.publish(TEST_CONFIG, "home/a", "late"))
    }

    @Test
    fun testEndedSessionDoesNotConnectForTheNextSession() {
        val endedSession = manager.openSession()
        manager.openSession()

        assertFalse(manager.connectSession(TEST_CONFIG, endedSession))

        assertFalse(client.connectCalled)
    }

    @Test
    fun testSessionReplacedWhileItConnectsDoesNotStayConnected() {
        val session = manager.openSession()
        client.onConnect = { manager.openSession() }

        assertFalse(manager.connectSession(TEST_CONFIG, session))

        assertFalse(manager.isConnected)
    }

    @Test
    fun testEndedSessionCannotRegisterAListener() {
        val endedSession = manager.openSession()
        startStage()

        manager.register("home/a", FakeListener(), endedSession)

        assertEquals(emptySet<String>(), manager.registeredTopics)
    }

    @Test
    fun testEndedSessionCannotSubscribeInTheNextSession() {
        val endedSession = manager.openSession()
        startStage()

        assertFalse(manager.subscribe(TEST_CONFIG, "home/a", session = endedSession))

        assertEquals(emptyList<String>(), client.subscribedTopics)
        assertEquals(emptySet<String>(), manager.activeSubscriptions)
    }

    @Test
    fun testEndedSessionCannotSubscribeAfterTheStageWasLeft() {
        val session = startStage()
        manager.disconnect()

        assertFalse(manager.subscribe(TEST_CONFIG, "home/a", session = session))

        assertFalse(manager.isConnected)
        assertEquals(emptyList<String>(), client.subscribedTopics)
    }

    @Test
    fun testEndedSessionDoesNotReplaceTheMultiplayerRoomOfTheNextSession() {
        val transport = MqttMultiplayerTransport(manager)
        val endedSession = manager.openSession()
        transport.start(TEST_CONFIG, "new-room", "me", startStage()) { _, _ -> }

        assertFalse(transport.start(TEST_CONFIG, "old-room", "me", endedSession) { _, _ -> })

        assertEquals(setOf(MqttMultiplayerTransport.roomFilter("new-room")), manager.registeredTopics)
    }
}
