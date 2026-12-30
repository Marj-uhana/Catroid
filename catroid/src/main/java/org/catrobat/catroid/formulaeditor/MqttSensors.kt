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

@file:JvmName("MqttSensors")

package org.catrobat.catroid.formulaeditor

import androidx.annotation.StringRes
import org.catrobat.catroid.R
import org.catrobat.catroid.devices.mqtt.MqttManager
import org.catrobat.catroid.formulaeditor.common.Conversions
import org.koin.java.KoinJavaComponent.get

private const val MILLIS_PER_SECOND = 1000L

private val nameResIdsBySensor: Map<Sensors, Int> = linkedMapOf(
    Sensors.MQTT_CONNECTED to R.string.formula_editor_sensor_mqtt_connected,
    Sensors.MQTT_LAST_TOPIC to R.string.formula_editor_sensor_mqtt_last_topic,
    Sensors.MQTT_LAST_MESSAGE to R.string.formula_editor_sensor_mqtt_last_message,
    Sensors.MQTT_LAST_MESSAGE_TIME to R.string.formula_editor_sensor_mqtt_last_message_time
)

private val sensorsByNameResId: Map<Int, Sensors> =
    nameResIdsBySensor.entries.associate { (sensor, nameResId) -> nameResId to sensor }

/** The name string resources of the MQTT sensors, in the order in which the formula editor offers them. */
val mqttSensorNameResIds: List<Int> = nameResIdsBySensor.values.toList()

/** Returns the MQTT sensor whose name is the string resource [sensorNameResId], or `null`. */
fun findMqttSensor(@StringRes sensorNameResId: Int): Sensors? = sensorsByNameResId[sensorNameResId]

/**
 * Returns the value of the MQTT sensor [sensor], or `null` if [sensor] is no MQTT sensor.
 * Without a received message, topic and message are empty and the time is 0.
 * The time is in whole Unix seconds.
 */
fun mqttSensorValue(sensor: Sensors): Any? = when (sensor) {
    Sensors.MQTT_CONNECTED -> Conversions.booleanToDouble(mqttManager().isConnected)
    Sensors.MQTT_LAST_TOPIC -> mqttManager().lastMessage?.topic.orEmpty()
    Sensors.MQTT_LAST_MESSAGE -> mqttManager().lastMessage?.payload.orEmpty()
    Sensors.MQTT_LAST_MESSAGE_TIME ->
        mqttManager().lastMessage?.let { (it.receivedAtMillis / MILLIS_PER_SECOND).toDouble() } ?: 0.0
    else -> null
}

private fun mqttManager(): MqttManager = get(MqttManager::class.java)
