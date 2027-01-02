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
package org.catrobat.catroid.test.content.project

import org.catrobat.catroid.ProjectManager
import org.catrobat.catroid.content.MqttScript
import org.catrobat.catroid.content.Project
import org.catrobat.catroid.content.Script
import org.catrobat.catroid.content.Sprite
import org.catrobat.catroid.content.StartScript
import org.catrobat.catroid.content.bricks.SetVariableBrick
import org.catrobat.catroid.content.bricks.WaitUntilBrick
import org.catrobat.catroid.content.eventids.EventId
import org.catrobat.catroid.devices.mqtt.MqttManager
import org.catrobat.catroid.devices.mqtt.MqttMessageQueue
import org.catrobat.catroid.devices.mqtt.MqttScriptRegistrar
import org.catrobat.catroid.formulaeditor.Formula
import org.catrobat.catroid.formulaeditor.FormulaElement
import org.catrobat.catroid.formulaeditor.FormulaElement.ElementType
import org.catrobat.catroid.formulaeditor.Functions
import org.catrobat.catroid.formulaeditor.Operators
import org.catrobat.catroid.formulaeditor.Sensors
import org.catrobat.catroid.formulaeditor.UserVariable
import org.catrobat.catroid.stage.StageActivity
import org.catrobat.catroid.stage.StageListener
import org.catrobat.catroid.test.MockUtil
import org.catrobat.catroid.test.mqtt.FakeListener
import org.catrobat.catroid.test.mqtt.FakeMqttClient
import org.catrobat.catroid.test.mqtt.FakeMqttClientFactory
import org.catrobat.catroid.test.mqtt.TEST_CONFIG
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module

@RunWith(JUnit4::class)
class MqttMessageToFormulaTest {

    private val client = FakeMqttClient()
    private val manager =
        MqttManager(FakeMqttClientFactory(client), { it.run() }, { RECEIVED_AT_MILLIS }) { it.run() }
    private lateinit var project: Project
    private var previousStageListener: StageListener? = null

    @Before
    fun setUp() {
        stopKoin()
        startKoin { modules(module { single { manager } }) }
        previousStageListener = StageActivity.stageListener
        StageActivity.stageListener = null

        project = Project(MockUtil.mockContextForProject(), "Project")
        ProjectManager.getInstance().currentProject = project
        ProjectManager.getInstance().currentlyEditedScene = project.defaultScene
        manager.connect(TEST_CONFIG)
    }

    @After
    fun tearDown() {
        manager.disconnect()
        stopKoin()
        StageActivity.stageListener = previousStageListener
        ProjectManager.getInstance().currentProject = null
        ProjectManager.getInstance().resetProjectManager()
    }

    @Test
    fun `receive script sets variables from message, topic and time`() {
        val message = variable("message")
        val topic = variable("topic")
        val time = variable("time")
        addSprite(
            "receiver",
            receiveScript(
                KITCHEN,
                setVariable(message, joinedMessage()),
                setVariable(topic, sensor(Sensors.MQTT_LAST_TOPIC)),
                setVariable(time, sensor(Sensors.MQTT_LAST_MESSAGE_TIME))
            )
        )
        startStage()

        receive(KITCHEN, "hello")

        assertEquals("message: hello", message.value)
        assertEquals(KITCHEN, topic.value)
        assertEquals(RECEIVED_AT_SECONDS, time.value)
    }

    @Test
    fun `numeric payload is a number in the arithmetic of the receive script`() {
        val sum = variable("sum")
        val lastMessagePlusOne = FormulaElement(
            ElementType.OPERATOR,
            Operators.PLUS.name,
            null,
            sensor(Sensors.MQTT_LAST_MESSAGE),
            FormulaElement(ElementType.NUMBER, "1", null)
        )
        addSprite("receiver", receiveScript(KITCHEN, setVariable(sum, lastMessagePlusOne)))
        startStage()

        receive(KITCHEN, "41.5")

        assertEquals(42.5, sum.value)
    }

    @Test
    fun `a later message updates the variable`() {
        val message = variable("message")
        addSprite(
            "receiver",
            receiveScript(KITCHEN, setVariable(message, sensor(Sensors.MQTT_LAST_MESSAGE)))
        )
        startStage()
        receive(KITCHEN, "first")
        assertEquals("first", message.value)

        receive(KITCHEN, "second")

        assertEquals("second", message.value)
    }

    @Test
    fun `wildcard receive script reads the concrete topic`() {
        val topic = variable("topic")
        addSprite(
            "receiver",
            receiveScript("home/#", setVariable(topic, sensor(Sensors.MQTT_LAST_TOPIC)))
        )
        startStage()

        receive("home/kitchen/light", "on")

        assertEquals("home/kitchen/light", topic.value)
    }

    @Test
    fun `script of another sprite reads a message of a topic it does not listen on`() {
        val seen = variable("seen")
        val otherReceived = variable("otherReceived")
        addSprite("receiver", receiveScript(KITCHEN))
        addSprite(
            "watcher",
            StartScript().apply {
                addBrick(WaitUntilBrick(Formula(sensor(Sensors.MQTT_LAST_MESSAGE_TIME))))
                addBrick(setVariable(seen, joinedMessage()))
            }
        )
        addSprite(
            "bystander",
            receiveScript(
                "home/garage",
                setVariable(otherReceived, sensor(Sensors.MQTT_LAST_MESSAGE))
            )
        )
        startStage()
        renderFrames()
        assertEquals(UNSET, seen.value)

        receive(KITCHEN, "hello")

        assertEquals("message: hello", seen.value)
        assertEquals(UNSET, otherReceived.value)
    }

    @Test
    fun `empty payload runs the receive script with empty text, topic and time`() {
        val payload = variable("payload")
        val message = variable("message")
        val topic = variable("topic")
        val time = variable("time")
        addSprite(
            "receiver",
            receiveScript(
                KITCHEN,
                setVariable(message, sensor(Sensors.MQTT_LAST_MESSAGE)),
                setVariable(topic, sensor(Sensors.MQTT_LAST_TOPIC)),
                setVariable(time, sensor(Sensors.MQTT_LAST_MESSAGE_TIME))
            ).apply { payloadVariable = payload }
        )
        startStage()

        receive(KITCHEN, "")

        assertEquals("", payload.value)
        assertEquals("", message.value)
        assertEquals(KITCHEN, topic.value)
        assertEquals(RECEIVED_AT_SECONDS, time.value)
    }

    @Test
    fun `empty payload replaces the previous message`() {
        val payload = variable("payload")
        val message = variable("message")
        addSprite(
            "receiver",
            receiveScript(KITCHEN, setVariable(message, sensor(Sensors.MQTT_LAST_MESSAGE)))
                .apply { payloadVariable = payload }
        )
        startStage()
        receive(KITCHEN, "first")
        assertEquals("first", message.value)

        receive(KITCHEN, "")

        assertEquals("", payload.value)
        assertEquals("", message.value)
    }

    @Test
    fun `umlauts, emoji and a multi byte topic arrive unchanged`() {
        val multiByteTopic = "haus/k\u00fcche/\u6e29\u5ea6/\uD83C\uDF21"
        val text = "Gr\u00fc\u00dfe \uD83D\uDE00"
        val payload = variable("payload")
        val boundTopic = variable("boundTopic")
        val message = variable("message")
        val topic = variable("topic")
        val length = variable("length")
        addSprite(
            "receiver",
            receiveScript(
                multiByteTopic,
                setVariable(message, sensor(Sensors.MQTT_LAST_MESSAGE)),
                setVariable(topic, sensor(Sensors.MQTT_LAST_TOPIC)),
                setVariable(length, lengthOfMessage())
            ).apply {
                payloadVariable = payload
                topicVariable = boundTopic
            }
        )
        startStage()

        receive(multiByteTopic, text)

        assertEquals(text, payload.value)
        assertEquals(text, message.value)
        assertEquals(multiByteTopic, boundTopic.value)
        assertEquals(multiByteTopic, topic.value)
        // Like for every string, an emoji outside the BMP counts twice.
        assertEquals(8.0, length.value)
    }

    @Test
    fun `bytes which are no UTF-8 become replacement characters`() {
        val message = variable("message")
        addSprite(
            "receiver",
            receiveScript(KITCHEN, setVariable(message, sensor(Sensors.MQTT_LAST_MESSAGE)))
        )
        startStage()

        client.deliverBytes(KITCHEN, byteArrayOf(0x61, 0xFF.toByte(), 0x62, 0x80.toByte()))
        renderFrames()

        assertEquals("a\uFFFDb\uFFFD", message.value)
    }

    @Test
    fun `payload of one megabyte arrives complete`() {
        val text = "0123456789abcdef".repeat(ONE_MEGABYTE / 16)
        val message = variable("message")
        val length = variable("length")
        addSprite(
            "receiver",
            receiveScript(
                KITCHEN,
                setVariable(message, sensor(Sensors.MQTT_LAST_MESSAGE)),
                setVariable(length, lengthOfMessage())
            )
        )
        startStage()

        receive(KITCHEN, text)

        assertEquals(ONE_MEGABYTE.toDouble(), length.value)
        assertTrue("payload was changed", message.value == text)
    }

    @Test
    fun `more messages in one frame than the queue holds leave the newest one`() {
        val payload = variable("payload")
        val message = variable("message")
        val topic = variable("topic")
        addSprite(
            "receiver",
            receiveScript(
                "home/#",
                setVariable(message, sensor(Sensors.MQTT_LAST_MESSAGE)),
                setVariable(topic, sensor(Sensors.MQTT_LAST_TOPIC))
            ).apply { payloadVariable = payload }
        )
        startStage()
        val dispatched = FakeListener()
        manager.register("home/#", dispatched)
        val count = MqttMessageQueue.DEFAULT_CAPACITY + 50

        repeat(count) { client.deliver("home/$it", "$it") }
        renderFrames()

        assertEquals((50 until count).map { "home/$it" to "$it" }, dispatched.received)
        assertEquals("149", payload.value)
        assertEquals(149.0, message.value)
        assertEquals("home/149", topic.value)
    }

    @Test
    fun `the last of many messages over several frames wins`() {
        val message = variable("message")
        addSprite(
            "receiver",
            receiveScript(KITCHEN, setVariable(message, joinedMessage()))
        )
        startStage()

        repeat(20) { frame ->
            repeat(30) { client.deliver(KITCHEN, "$frame-$it") }
            renderFrame()
        }
        renderFrames()

        assertEquals("message: 19-29", message.value)
    }

    @Test
    fun `two messages of one topic in one frame leave the newer one`() {
        val payload = variable("payload")
        val message = variable("message")
        addSprite(
            "receiver",
            receiveScript(KITCHEN, setVariable(message, sensor(Sensors.MQTT_LAST_MESSAGE)))
                .apply { payloadVariable = payload }
        )
        startStage()

        client.deliver(KITCHEN, "older")
        client.deliver(KITCHEN, "newer")
        renderFrames()

        assertEquals("newer", payload.value)
        assertEquals("newer", message.value)
    }

    @Test
    fun `scripts of two topics in one frame keep their payload and read the newest message`() {
        val kitchenPayload = variable("kitchenPayload")
        val kitchenSensor = variable("kitchenSensor")
        val garagePayload = variable("garagePayload")
        val garageSensor = variable("garageSensor")
        addSprite(
            "kitchen",
            receiveScript(KITCHEN, setVariable(kitchenSensor, sensor(Sensors.MQTT_LAST_MESSAGE)))
                .apply { payloadVariable = kitchenPayload }
        )
        addSprite(
            "garage",
            receiveScript(GARAGE, setVariable(garageSensor, sensor(Sensors.MQTT_LAST_MESSAGE)))
                .apply { payloadVariable = garagePayload }
        )
        startStage()

        client.deliver(KITCHEN, "warm")
        client.deliver(GARAGE, "open")
        renderFrames()

        assertEquals("warm", kitchenPayload.value)
        assertEquals("open", garagePayload.value)
        assertEquals("open", kitchenSensor.value)
        assertEquals("open", garageSensor.value)
    }

    private fun variable(name: String) =
        UserVariable(name, UNSET).also { project.addUserVariable(it) }

    private fun addSprite(name: String, script: Script) {
        val sprite = Sprite(name)
        sprite.addScript(script)
        project.defaultScene.addSprite(sprite)
    }

    private fun receiveScript(topic: String, vararg bricks: SetVariableBrick) =
        MqttScript(topic).apply { bricks.forEach { addBrick(it) } }

    private fun setVariable(variable: UserVariable, formula: FormulaElement) =
        SetVariableBrick(Formula(formula), variable)

    private fun sensor(sensor: Sensors) = FormulaElement(ElementType.SENSOR, sensor.name, null)

    private fun joinedMessage() = FormulaElement(
        ElementType.FUNCTION,
        Functions.JOIN.name,
        null,
        FormulaElement(ElementType.STRING, "message: ", null),
        sensor(Sensors.MQTT_LAST_MESSAGE)
    )

    private fun lengthOfMessage() = FormulaElement(
        ElementType.FUNCTION,
        Functions.LENGTH.name,
        null,
        sensor(Sensors.MQTT_LAST_MESSAGE),
        null
    )

    // The order of a stage start: subscribe the scripts, then create and start the threads.
    private fun startStage() {
        MqttScriptRegistrar(manager, TEST_CONFIG).registerScriptsOf(project)
        project.defaultScene.spriteList.forEach { it.initializeEventThreads(EventId.START) }
    }

    // What the render thread does in each frame.
    private fun renderFrame() {
        manager.dispatchPendingMessages()
        project.defaultScene.spriteList.forEach { it.look.act(FRAME_SECONDS) }
    }

    private fun receive(topic: String, payload: String) {
        client.deliver(topic, payload)
        renderFrames()
    }

    // A script executes one brick per frame.
    private fun renderFrames() = repeat(FRAMES_PER_SCRIPT) { renderFrame() }

    private companion object {
        const val KITCHEN = "home/kitchen"
        const val GARAGE = "home/garage"
        const val UNSET = "unset"
        const val RECEIVED_AT_MILLIS = 1_767_000_000_999L
        const val RECEIVED_AT_SECONDS = 1_767_000_000.0
        const val FRAME_SECONDS = 1f
        const val FRAMES_PER_SCRIPT = 5
        const val ONE_MEGABYTE = 1024 * 1024
    }
}
