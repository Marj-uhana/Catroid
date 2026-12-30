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

import org.catrobat.catroid.R
import org.catrobat.catroid.formulaeditor.InternFormulaKeyboardAdapter
import org.catrobat.catroid.formulaeditor.InternToExternGenerator
import org.catrobat.catroid.formulaeditor.InternTokenType
import org.catrobat.catroid.formulaeditor.Sensors
import org.catrobat.catroid.formulaeditor.findMqttSensor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

@RunWith(JUnit4::class)
class MqttSensorsTest {

    @Test
    fun `sensors are found by their name`() {
        SENSOR_NAME_RES_IDS.keys.forEach { sensor ->
            assertEquals(sensor, Sensors.getSensorByValue(sensor.name))
        }
    }

    @Test
    fun `sensors are no object sensors`() {
        SENSOR_NAME_RES_IDS.keys.forEach { sensor ->
            assertFalse(sensor.name, sensor.isObjectSensor)
        }
    }

    @Test
    fun `only the connected sensor is boolean`() {
        assertEquals(
            listOf(Sensors.MQTT_CONNECTED),
            SENSOR_NAME_RES_IDS.keys.filter { Sensors.isBoolean(it) }
        )
    }

    @Test
    fun `extern representation uses the sensor name resources`() {
        SENSOR_NAME_RES_IDS.forEach { (sensor, resId) ->
            assertEquals(sensor.name, resId, InternToExternGenerator.getMappedString(sensor.name))
        }
    }

    @Test
    fun `keyboard adapter inserts the sensor of each sensor name resource`() {
        val adapter = InternFormulaKeyboardAdapter()

        SENSOR_NAME_RES_IDS.forEach { (sensor, resId) ->
            val tokens = adapter.createInternTokenListByResourceId(resId, "")

            assertEquals(sensor.name, 1, tokens.size)
            assertEquals(InternTokenType.SENSOR, tokens.single().internTokenType)
            assertEquals(sensor.name, tokens.single().tokenStringValue)
        }
    }

    @Test
    fun `other resources resolve to no MQTT sensor`() {
        listOf(
            R.string.formula_editor_sensor_user_language,
            R.string.formula_editor_nfc_tag_id,
            0
        ).forEach { resId -> assertNull(findMqttSensor(resId)) }
    }

    private companion object {
        val SENSOR_NAME_RES_IDS = mapOf(
            Sensors.MQTT_CONNECTED to R.string.formula_editor_sensor_mqtt_connected,
            Sensors.MQTT_LAST_TOPIC to R.string.formula_editor_sensor_mqtt_last_topic,
            Sensors.MQTT_LAST_MESSAGE to R.string.formula_editor_sensor_mqtt_last_message,
            Sensors.MQTT_LAST_MESSAGE_TIME to
                R.string.formula_editor_sensor_mqtt_last_message_time
        )
    }
}
