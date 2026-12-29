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

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.badlogic.gdx.scenes.scene2d.actions.SequenceAction
import org.catrobat.catroid.ProjectManager
import org.catrobat.catroid.common.Constants.CODE_XML_FILE_NAME
import org.catrobat.catroid.common.FlavoredConstants
import org.catrobat.catroid.content.Project
import org.catrobat.catroid.content.Scope
import org.catrobat.catroid.content.Sprite
import org.catrobat.catroid.content.StartScript
import org.catrobat.catroid.content.bricks.Brick.BrickField
import org.catrobat.catroid.content.bricks.FormulaBrick
import org.catrobat.catroid.content.bricks.SayBubbleBrick
import org.catrobat.catroid.content.bricks.SetVariableBrick
import org.catrobat.catroid.content.bricks.WaitUntilBrick
import org.catrobat.catroid.devices.mqtt.MqttManager
import org.catrobat.catroid.formulaeditor.Formula
import org.catrobat.catroid.formulaeditor.FormulaElement
import org.catrobat.catroid.formulaeditor.FormulaElement.ElementType
import org.catrobat.catroid.formulaeditor.Functions
import org.catrobat.catroid.formulaeditor.InternTokenType
import org.catrobat.catroid.formulaeditor.Sensors
import org.catrobat.catroid.formulaeditor.UserVariable
import org.catrobat.catroid.io.XstreamSerializer
import org.catrobat.catroid.test.mqtt.FakeMqttClient
import org.catrobat.catroid.test.mqtt.FakeMqttClientFactory
import org.catrobat.catroid.test.mqtt.TEST_CONFIG
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.loadKoinModules
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
class MqttSensorsProjectTest {

    private val projectManager: ProjectManager get() = ProjectManager.getInstance()
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val directory = File(FlavoredConstants.DEFAULT_ROOT_DIRECTORY, PROJECT_NAME)
    private val client = FakeMqttClient()
    private val manager =
        MqttManager(FakeMqttClientFactory(client), { it.run() }, { RECEIVED_AT_MILLIS }) { it.run() }

    @Before
    fun setUp() {
        directory.deleteRecursively()
        loadKoinModules(module(override = true) { single { manager } })
    }

    @After
    fun tearDown() {
        manager.disconnect()
        projectManager.currentProject = null
        projectManager.resetProjectManager()
        projectManager.startScene = null
        directory.deleteRecursively()
    }

    @Test
    fun `loaded project keeps the MQTT sensors in all formulas`() {
        val saved = createProject()
        save(saved)

        val loaded = load()

        assertNotSame(saved, loaded)
        assertEquals(EXPECTED_FORMULAS, describeFormulas(loaded))
    }

    @Test
    fun `code xml stores the sensors by their enum names`() {
        save(createProject())

        val xml = File(directory, CODE_XML_FILE_NAME).readText()

        listOf("MQTT_CONNECTED", "MQTT_LAST_TOPIC", "MQTT_LAST_MESSAGE", "MQTT_LAST_MESSAGE_TIME")
            .forEach { name ->
                val element = Regex("<type>SENSOR</type>\\s*<value>$name</value>")
                assertTrue(name, element.containsMatchIn(xml))
            }
    }

    @Test
    fun `saving a loaded project again keeps the MQTT sensors`() {
        save(createProject())
        val firstLoad = load()
        assertTrue(File(directory, CODE_XML_FILE_NAME).delete())
        save(firstLoad)

        val secondLoad = load()

        assertNotSame(firstLoad, secondLoad)
        assertEquals(EXPECTED_FORMULAS, describeFormulas(secondLoad))
    }

    @Test
    fun `loaded formulas evaluate the MQTT connection and last message`() {
        save(createProject())
        val loaded = load()
        val sprite = loaded.defaultScene.getSprite(SPRITE_NAME)
        val scope = Scope(loaded, sprite, SequenceAction())
        val (connected, topic, message, time) = formulas(loaded)
        assertFalse(connected.interpretBoolean(scope))

        manager.connect(TEST_CONFIG)
        client.deliver("home/kitchen", "hello")
        manager.dispatchPendingMessages()

        assertTrue(connected.interpretBoolean(scope))
        assertEquals("home/kitchen", topic.interpretString(scope))
        assertEquals("message: hello", message.interpretString(scope))
        assertEquals(1_767_000_000.0, time.interpretDouble(scope), 0.0)
    }

    @Test
    @Config(qualifiers = "en")
    fun `loaded formulas show the English sensor names`() {
        save(createProject())

        val (connected, topic, message, time) =
            formulas(load()).map { it.getTrimmedFormulaString(context).trim() }

        assertEquals("mqtt connected", connected)
        assertEquals("last mqtt topic", topic)
        assertTrue(message, message.contains("last mqtt message"))
        assertEquals("last mqtt message time", time)
    }

    private fun createProject(): Project {
        val project = Project(context, PROJECT_NAME)
        project.directory = directory.apply { mkdirs() }
        val variable = UserVariable("variable")
        project.addUserVariable(variable)

        val script = StartScript()
        script.addBrick(WaitUntilBrick(Formula(sensor(Sensors.MQTT_CONNECTED))))
        script.addBrick(SetVariableBrick(Formula(sensor(Sensors.MQTT_LAST_TOPIC)), variable))
        script.addBrick(SayBubbleBrick().apply {
            setFormulaWithBrickField(BrickField.STRING, Formula(joinedMessage()))
        })
        script.addBrick(
            SetVariableBrick(Formula(sensor(Sensors.MQTT_LAST_MESSAGE_TIME)), variable)
        )

        val sprite = Sprite(SPRITE_NAME)
        sprite.addScript(script)
        project.defaultScene.addSprite(sprite)
        return project
    }

    private fun sensor(sensor: Sensors) = FormulaElement(ElementType.SENSOR, sensor.name, null)

    private fun joinedMessage() = FormulaElement(
        ElementType.FUNCTION,
        Functions.JOIN.name,
        null,
        FormulaElement(ElementType.STRING, "message: ", null),
        sensor(Sensors.MQTT_LAST_MESSAGE)
    )

    private fun save(project: Project) =
        assertTrue(XstreamSerializer.getInstance().saveProject(project))

    private fun load(): Project {
        projectManager.loadProject(directory)
        return projectManager.currentProject
    }

    private fun formulas(project: Project): List<Formula> {
        val script = project.defaultScene.getSprite(SPRITE_NAME).scriptList.single()
        val (wait, setTopic, say, setTime) = script.brickList.map { it as FormulaBrick }
        return listOf(
            wait.getFormulaWithBrickField(BrickField.IF_CONDITION),
            setTopic.getFormulaWithBrickField(BrickField.VARIABLE),
            say.getFormulaWithBrickField(BrickField.STRING),
            setTime.getFormulaWithBrickField(BrickField.VARIABLE)
        )
    }

    private fun describeFormulas(project: Project) = formulas(project).map { formula ->
        formula.formulaTree.internTokenList
            .filter { it.internTokenType in VALUE_TOKENS }
            .joinToString { "${it.internTokenType} ${it.tokenStringValue}" }
    }

    private companion object {
        const val PROJECT_NAME = "MqttSensorsProject"
        const val SPRITE_NAME = "sprite"
        const val RECEIVED_AT_MILLIS = 1_767_000_000_999L
        val VALUE_TOKENS = setOf(
            InternTokenType.FUNCTION_NAME,
            InternTokenType.STRING,
            InternTokenType.SENSOR
        )
        val EXPECTED_FORMULAS = listOf(
            "SENSOR MQTT_CONNECTED",
            "SENSOR MQTT_LAST_TOPIC",
            "FUNCTION_NAME JOIN, STRING message: , SENSOR MQTT_LAST_MESSAGE",
            "SENSOR MQTT_LAST_MESSAGE_TIME"
        )
    }
}
