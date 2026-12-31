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
import org.catrobat.catroid.content.Project
import org.catrobat.catroid.content.Scene
import org.catrobat.catroid.content.Script
import org.catrobat.catroid.content.Sprite
import org.catrobat.catroid.content.StartScript
import org.catrobat.catroid.content.WhenConditionScript
import org.catrobat.catroid.content.bricks.Brick
import org.catrobat.catroid.content.bricks.WaitUntilBrick
import org.catrobat.catroid.formulaeditor.Formula
import org.catrobat.catroid.formulaeditor.FormulaElement
import org.catrobat.catroid.formulaeditor.FormulaElement.ElementType
import org.catrobat.catroid.formulaeditor.Functions
import org.catrobat.catroid.formulaeditor.Sensors
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MqttSensorsResourcesTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val project = Project(context, "MqttSensorsResources")

    @Test
    fun `each MQTT sensor in a brick formula makes the project connect`() {
        listOf(
            Sensors.MQTT_CONNECTED,
            Sensors.MQTT_LAST_TOPIC,
            Sensors.MQTT_LAST_MESSAGE,
            Sensors.MQTT_LAST_MESSAGE_TIME
        ).forEach { sensor ->
            val project = Project(context, sensor.name)
            project.defaultScene.addSprite(spriteWith(scriptWaitingFor(sensor(sensor))))

            assertTrue(sensor.name, requiresConnection(project))
        }
    }

    @Test
    fun `MQTT sensor nested in a function makes the project connect`() {
        val joined = FormulaElement(
            ElementType.FUNCTION,
            Functions.JOIN.name,
            null,
            FormulaElement(ElementType.STRING, "message: ", null),
            sensor(Sensors.MQTT_LAST_MESSAGE)
        )
        project.defaultScene.addSprite(spriteWith(scriptWaitingFor(joined)))

        assertTrue(requiresConnection(project))
    }

    @Test
    fun `MQTT sensor in a when condition becomes true script makes the project connect`() {
        val script = WhenConditionScript(Formula(sensor(Sensors.MQTT_CONNECTED)))
        project.defaultScene.addSprite(spriteWith(script))

        assertTrue(requiresConnection(project))
    }

    @Test
    fun `MQTT sensor in a commented out brick does not make the project connect`() {
        val script = scriptWaitingFor(sensor(Sensors.MQTT_CONNECTED))
        script.brickList.single().isCommentedOut = true
        project.defaultScene.addSprite(spriteWith(script))

        assertFalse(requiresConnection(project))
    }

    @Test
    fun `MQTT sensor in a second scene makes the project connect`() {
        val secondScene = Scene("second scene", project)
        secondScene.addSprite(spriteWith(scriptWaitingFor(sensor(Sensors.MQTT_LAST_TOPIC))))
        project.addScene(secondScene)

        assertTrue(requiresConnection(project))
    }

    @Test
    fun `formula without MQTT sensors does not make the project connect`() {
        project.defaultScene.addSprite(spriteWith(scriptWaitingFor(sensor(Sensors.LOUDNESS))))

        assertFalse(requiresConnection(project))
    }

    private fun sensor(sensor: Sensors) = FormulaElement(ElementType.SENSOR, sensor.name, null)

    private fun scriptWaitingFor(condition: FormulaElement) =
        StartScript().apply { addBrick(WaitUntilBrick(Formula(condition))) }

    private fun spriteWith(script: Script) = Sprite("sprite").apply { addScript(script) }

    private fun requiresConnection(project: Project) =
        Brick.MQTT_CONNECTION in project.requiredResources
}
