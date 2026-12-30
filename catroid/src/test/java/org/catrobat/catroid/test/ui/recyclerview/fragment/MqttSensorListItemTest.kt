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

package org.catrobat.catroid.test.ui.recyclerview.fragment

import android.app.Activity
import android.os.Build
import android.preference.PreferenceManager
import org.catrobat.catroid.ProjectManager
import org.catrobat.catroid.R
import org.catrobat.catroid.content.Project
import org.catrobat.catroid.ui.recyclerview.adapter.CategoryListRVAdapter
import org.catrobat.catroid.ui.recyclerview.adapter.CategoryListRVAdapter.CategoryListItem
import org.catrobat.catroid.ui.recyclerview.fragment.CategoryListItems
import org.catrobat.catroid.ui.settingsfragments.SettingsFragment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.java.KoinJavaComponent
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.P])
class MqttSensorListItemTest {
    private lateinit var activity: Activity

    @Before
    fun setUp() {
        activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val project = Project(activity, javaClass.simpleName)
        val projectManager = KoinJavaComponent.get(ProjectManager::class.java)
        projectManager.currentProject = project
        projectManager.currentlyEditedScene = project.defaultScene
    }

    @Test
    fun `sensor list offers one MQTT section with the four sensors when the setting is on`() {
        setSetting(SettingsFragment.SETTINGS_SHOW_MQTT_BRICKS, true)
        val items = sensorItems()

        assertEquals(1, items.count { it.header == MQTT_HEADER })
        val start = items.indexOfFirst { it.header == MQTT_HEADER }
        val section = items.subList(start, start + MQTT_SENSOR_NAME_RES_IDS.size)

        assertEquals(MQTT_SENSOR_NAME_RES_IDS, section.map { it.nameResId })
        assertTrue(section.drop(1).all { it.header == null })
        assertTrue(section.all { it.type == CategoryListRVAdapter.DEFAULT })
        assertTrue(items.getOrNull(start + section.size)?.header != null)
        assertEquals(
            MQTT_SENSOR_NAME_RES_IDS,
            items.map { it.nameResId }.filter { it in MQTT_SENSOR_NAME_RES_IDS }
        )
    }

    @Test
    fun `MQTT section directly follows the NFC section`() {
        setSetting(SettingsFragment.SETTINGS_SHOW_MQTT_BRICKS, true)
        setSetting(SettingsFragment.SETTINGS_SHOW_NFC_BRICKS, true)
        val items = sensorItems()

        val nfcStart = items.indexOfFirst { it.header == activity.getString(R.string.formula_editor_device_nfc) }
        val nfcSection = items.subList(nfcStart, nfcStart + NFC_SENSOR_NAME_RES_IDS.size)
        val following = items[nfcStart + NFC_SENSOR_NAME_RES_IDS.size]

        assertEquals(NFC_SENSOR_NAME_RES_IDS, nfcSection.map { it.nameResId })
        assertNull(nfcSection.last().header)
        assertEquals(MQTT_HEADER, following.header)
        assertEquals(MQTT_SENSOR_NAME_RES_IDS.first(), following.nameResId)
    }

    @Test
    fun `sensor list offers no MQTT sensor when the setting is off`() {
        setSetting(SettingsFragment.SETTINGS_SHOW_MQTT_BRICKS, false)

        assertNoMqttSensors()
    }

    @Test
    fun `sensor list offers no MQTT sensor by default`() {
        assertNoMqttSensors()
    }

    private fun assertNoMqttSensors() {
        val items = sensorItems()

        assertTrue(items.none { it.nameResId in MQTT_SENSOR_NAME_RES_IDS })
        assertTrue(items.none { it.header == MQTT_HEADER })
    }

    private fun setSetting(key: String, enabled: Boolean) {
        PreferenceManager.getDefaultSharedPreferences(activity.applicationContext).edit()
            .putBoolean(key, enabled)
            .commit()
    }

    private fun sensorItems(): List<CategoryListItem> = CategoryListItems().getSensorItems(activity)

    private companion object {
        const val MQTT_HEADER = "MQTT"
        val MQTT_SENSOR_NAME_RES_IDS = listOf(
            R.string.formula_editor_sensor_mqtt_connected,
            R.string.formula_editor_sensor_mqtt_last_topic,
            R.string.formula_editor_sensor_mqtt_last_message,
            R.string.formula_editor_sensor_mqtt_last_message_time
        )
        val NFC_SENSOR_NAME_RES_IDS = listOf(
            R.string.formula_editor_nfc_tag_id,
            R.string.formula_editor_nfc_tag_message
        )
    }
}
