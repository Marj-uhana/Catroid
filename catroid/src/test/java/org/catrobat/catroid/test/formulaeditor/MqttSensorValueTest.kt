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

package org.catrobat.catroid.test.formulaeditor

import com.badlogic.gdx.scenes.scene2d.actions.SequenceAction
import org.catrobat.catroid.ProjectManager
import org.catrobat.catroid.content.Project
import org.catrobat.catroid.content.Scope
import org.catrobat.catroid.content.Sprite
import org.catrobat.catroid.devices.mqtt.MqttManager
import org.catrobat.catroid.formulaeditor.Formula
import org.catrobat.catroid.formulaeditor.FormulaElement
import org.catrobat.catroid.formulaeditor.InterpretationException
import org.catrobat.catroid.formulaeditor.Operators
import org.catrobat.catroid.formulaeditor.SensorHandler
import org.catrobat.catroid.formulaeditor.Sensors
import org.catrobat.catroid.test.MockUtil
import org.catrobat.catroid.test.mqtt.CapturingScheduler
import org.catrobat.catroid.test.mqtt.FakeMqttClient
import org.catrobat.catroid.test.mqtt.FakeMqttClientFactory
import org.catrobat.catroid.test.mqtt.TEST_CONFIG
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module

@RunWith(JUnit4::class)
class MqttSensorValueTest {

    private val client = FakeMqttClient()
    private var now = RECEIVED_AT_MILLIS
    private val scheduler = CapturingScheduler()
    private val manager =
        MqttManager(FakeMqttClientFactory(client), { it.run() }, { now }, scheduler) { it.run() }
    private lateinit var scope: Scope

    @Before
    fun setUp() {
        stopKoin()
        startKoin { modules(module { single { manager } }) }

        val project = Project(MockUtil.mockContextForProject(), "Project")
        val sprite = Sprite("sprite")
        project.defaultScene.addSprite(sprite)
        ProjectManager.getInstance().currentProject = project
        ProjectManager.getInstance().currentlyEditedScene = project.defaultScene
        scope = Scope(project, sprite, SequenceAction())
    }

    @After
    fun tearDown() {
        manager.disconnect()
        stopKoin()
        ProjectManager.getInstance().currentProject = null
        ProjectManager.getInstance().resetProjectManager()
    }

    @Test
    fun `message sensors have their start values before any message`() {
        manager.connect(TEST_CONFIG)

        assertLastMessage("", "", NO_TIME)
    }

    @Test
    fun `connected sensor is 0 without a connection`() {
        assertEquals(DISCONNECTED, sensorValue(Sensors.MQTT_CONNECTED))
    }

    @Test
    fun `connected sensor is 1 after connecting`() {
        manager.connect(TEST_CONFIG)

        assertEquals(CONNECTED, sensorValue(Sensors.MQTT_CONNECTED))
    }

    @Test
    fun `lost connection keeps the last message`() {
        connectAndReceive(PAYLOAD)
        client.throwOnConnect = true

        client.dropConnection()

        assertEquals(DISCONNECTED, sensorValue(Sensors.MQTT_CONNECTED))
        assertLastMessage(TOPIC, PAYLOAD, RECEIVED_AT_SECONDS)
    }

    @Test
    fun `connected sensor follows a lost and restored connection`() {
        connectAndReceive(PAYLOAD)
        now = LATER_MILLIS

        client.dropConnection()

        assertEquals(DISCONNECTED, sensorValue(Sensors.MQTT_CONNECTED))
        assertLastMessage(TOPIC, PAYLOAD, RECEIVED_AT_SECONDS)

        scheduler.tasks.single().run()

        assertEquals(CONNECTED, sensorValue(Sensors.MQTT_CONNECTED))
        assertLastMessage(TOPIC, PAYLOAD, RECEIVED_AT_SECONDS)
    }

    @Test
    fun `disconnect restores the start values`() {
        connectAndReceive(PAYLOAD)

        manager.disconnect()

        assertEquals(DISCONNECTED, sensorValue(Sensors.MQTT_CONNECTED))
        assertLastMessage("", "", NO_TIME)
    }

    @Test
    fun `dispatched message sets topic, payload and whole unix seconds`() {
        connectAndReceive(PAYLOAD)

        assertLastMessage(TOPIC, PAYLOAD, RECEIVED_AT_SECONDS)
    }

    @Test
    fun `second message replaces topic, payload and time`() {
        connectAndReceive(PAYLOAD)
        now = LATER_MILLIS

        receive(OTHER_TOPIC, OTHER_PAYLOAD)

        assertLastMessage(OTHER_TOPIC, OTHER_PAYLOAD, LATER_SECONDS)
    }

    @Test
    fun `message which is not dispatched yet does not change the sensors`() {
        manager.connect(TEST_CONFIG)
        client.deliver(TOPIC, PAYLOAD)

        assertLastMessage("", "", NO_TIME)

        manager.dispatchPendingMessages()
        now = LATER_MILLIS
        client.deliver(OTHER_TOPIC, OTHER_PAYLOAD)

        assertLastMessage(TOPIC, PAYLOAD, RECEIVED_AT_SECONDS)
    }

    @Test
    fun `empty payload gives an empty message with topic and time`() {
        connectAndReceive("")

        assertLastMessage(TOPIC, "", RECEIVED_AT_SECONDS)
    }

    @Test
    fun `payload with umlauts is kept`() {
        connectAndReceive(UMLAUTS)

        assertEquals(UMLAUTS, sensorValue(Sensors.MQTT_LAST_MESSAGE))
        assertEquals(UMLAUTS, lastMessageFormula().interpretString(scope))
    }

    @Test
    fun `number payload is a string sensor value`() {
        connectAndReceive("42")

        assertEquals("42", sensorValue(Sensors.MQTT_LAST_MESSAGE))
        assertEquals("42", lastMessageFormula().interpretObject(scope))
        assertEquals("42", lastMessageFormula().interpretString(scope))
    }

    @Test
    fun `number payload can be used in arithmetic`() {
        connectAndReceive("42")

        val sum = lastMessageComparison(Operators.PLUS, number("1"))

        assertEquals(43.0, sum.interpretDouble(scope), DELTA)
    }

    @Test
    fun `number payload equals the same number`() {
        connectAndReceive("42")

        assertTrue(lastMessageComparison(Operators.EQUAL, number("42")).interpretBoolean(scope))
        assertFalse(lastMessageComparison(Operators.EQUAL, number("43")).interpretBoolean(scope))
    }

    @Test
    fun `decimal payload can be used as a number`() {
        connectAndReceive("21.5")

        assertEquals(21.5, lastMessageFormula().interpretDouble(scope), DELTA)
        assertTrue(
            lastMessageComparison(Operators.GREATER_THAN, number("21")).interpretBoolean(scope)
        )
    }

    @Test
    fun `text payload can be compared with a string`() {
        connectAndReceive("on")

        assertTrue(lastMessageComparison(Operators.EQUAL, string("on")).interpretBoolean(scope))
        assertFalse(lastMessageComparison(Operators.EQUAL, string("off")).interpretBoolean(scope))
    }

    @Test
    fun `text payload is no number`() {
        connectAndReceive("on")

        assertNoNumber(lastMessageFormula())
        assertNoNumber(lastMessageComparison(Operators.PLUS, number("1")))
    }

    @Test
    fun `empty message is no number`() {
        manager.connect(TEST_CONFIG)

        assertNoNumber(lastMessageFormula())
        assertNoNumber(lastMessageComparison(Operators.PLUS, number("1")))
    }

    @Test
    fun `time sensor can be used in a formula`() {
        connectAndReceive(PAYLOAD)

        val time = Formula(sensorElement(Sensors.MQTT_LAST_MESSAGE_TIME))

        assertEquals(RECEIVED_AT_SECONDS, time.interpretDouble(scope), DELTA)
    }

    @Test
    fun `connected sensor works as a formula condition`() {
        val condition = Formula(sensorElement(Sensors.MQTT_CONNECTED))

        assertFalse(condition.interpretBoolean(scope))

        manager.connect(TEST_CONFIG)

        assertTrue(condition.interpretBoolean(scope))
    }

    @Test
    fun `formula condition follows a lost and restored connection`() {
        val condition = Formula(sensorElement(Sensors.MQTT_CONNECTED))
        manager.connect(TEST_CONFIG)
        assertTrue(condition.interpretBoolean(scope))

        client.dropConnection()

        assertFalse(condition.interpretBoolean(scope))

        scheduler.tasks.single().run()

        assertTrue(condition.interpretBoolean(scope))
    }

    private fun connectAndReceive(payload: String) {
        manager.connect(TEST_CONFIG)
        receive(TOPIC, payload)
    }

    private fun receive(topic: String, payload: String) {
        client.deliver(topic, payload)
        manager.dispatchPendingMessages()
    }

    private fun sensorValue(sensor: Sensors) = SensorHandler.getSensorValue(sensor)

    private fun assertLastMessage(topic: String, payload: String, seconds: Double) {
        assertEquals(topic, sensorValue(Sensors.MQTT_LAST_TOPIC))
        assertEquals(payload, sensorValue(Sensors.MQTT_LAST_MESSAGE))
        assertEquals(seconds, sensorValue(Sensors.MQTT_LAST_MESSAGE_TIME))
    }

    private fun assertNoNumber(formula: Formula) {
        assertThrows(InterpretationException::class.java) { formula.interpretDouble(scope) }
    }

    private fun sensorElement(sensor: Sensors) =
        FormulaElement(FormulaElement.ElementType.SENSOR, sensor.name, null)

    private fun number(value: String) =
        FormulaElement(FormulaElement.ElementType.NUMBER, value, null)

    private fun string(value: String) =
        FormulaElement(FormulaElement.ElementType.STRING, value, null)

    private fun lastMessageFormula() = Formula(sensorElement(Sensors.MQTT_LAST_MESSAGE))

    private fun lastMessageComparison(operator: Operators, right: FormulaElement) = Formula(
        FormulaElement(
            FormulaElement.ElementType.OPERATOR,
            operator.name,
            null,
            sensorElement(Sensors.MQTT_LAST_MESSAGE),
            right
        )
    )

    private companion object {
        const val TOPIC = "home/kitchen"
        const val OTHER_TOPIC = "home/garage"
        const val PAYLOAD = "hello"
        const val OTHER_PAYLOAD = "bye"
        const val UMLAUTS = "Gr\u00fc\u00dfe \u00c4\u00d6\u00dc"
        const val RECEIVED_AT_MILLIS = 1_767_000_000_999L
        const val RECEIVED_AT_SECONDS = 1_767_000_000.0
        const val LATER_MILLIS = 1_767_000_060_001L
        const val LATER_SECONDS = 1_767_000_060.0
        const val NO_TIME = 0.0
        const val CONNECTED = 1.0
        const val DISCONNECTED = 0.0
        const val DELTA = 0.0
    }
}
