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

import org.catrobat.catroid.devices.mqtt.MqttManager
import org.catrobat.catroid.formulaeditor.common.Conversions
import org.koin.java.KoinJavaComponent.get

private const val MILLIS_PER_SECOND = 1000L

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
