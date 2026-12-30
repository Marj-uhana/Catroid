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

package org.catrobat.catroid.uiespresso.formulaeditor

import android.preference.PreferenceManager
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.contrib.RecyclerViewActions.scrollTo
import androidx.test.espresso.matcher.ViewMatchers.hasDescendant
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import org.catrobat.catroid.R
import org.catrobat.catroid.content.bricks.ChangeSizeByNBrick
import org.catrobat.catroid.test.utils.TestUtils
import org.catrobat.catroid.testsuites.annotations.Cat
import org.catrobat.catroid.testsuites.annotations.Level
import org.catrobat.catroid.ui.SpriteActivity
import org.catrobat.catroid.ui.recyclerview.viewholder.ViewHolder
import org.catrobat.catroid.ui.settingsfragments.SettingsFragment
import org.catrobat.catroid.uiespresso.content.brick.utils.BrickDataInteractionWrapper.onBrickAtPosition
import org.catrobat.catroid.uiespresso.content.brick.utils.BrickTestUtils
import org.catrobat.catroid.uiespresso.formulaeditor.utils.FormulaEditorCategoryListWrapper.onCategoryList
import org.catrobat.catroid.uiespresso.formulaeditor.utils.FormulaEditorWrapper
import org.catrobat.catroid.uiespresso.formulaeditor.utils.FormulaEditorWrapper.onFormulaEditor
import org.catrobat.catroid.uiespresso.util.UiTestUtils
import org.catrobat.catroid.uiespresso.util.matchers.FormulaEditorCategoryListMatchers.isFunctionListView
import org.catrobat.catroid.uiespresso.util.rules.FragmentActivityTestRule
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(Cat.AppUi::class, Level.Smoke::class)
class FormulaEditorMqttSensorListTest {
    @Rule
    @JvmField
    var baseActivityTestRule = FragmentActivityTestRule<SpriteActivity>(
        SpriteActivity::class.java,
        SpriteActivity.EXTRA_FRAGMENT_POSITION,
        SpriteActivity.FRAGMENT_SCRIPTS
    )

    private val projectName = "FormulaEditorMqttSensorListTest"
    private val sharedPreferences = PreferenceManager
        .getDefaultSharedPreferences(ApplicationProvider.getApplicationContext())

    // null means that the setting was not stored before the test
    private var initialMqttSetting: Boolean? = null

    private val mqttHeader = str(R.string.formula_editor_device_mqtt)
    private val mqttSensorNames = listOf(
        str(R.string.formula_editor_sensor_mqtt_connected),
        str(R.string.formula_editor_sensor_mqtt_last_topic),
        str(R.string.formula_editor_sensor_mqtt_last_message),
        str(R.string.formula_editor_sensor_mqtt_last_message_time)
    )

    @Before
    fun setUp() {
        val key = SettingsFragment.SETTINGS_SHOW_MQTT_BRICKS
        initialMqttSetting =
            if (sharedPreferences.contains(key)) sharedPreferences.getBoolean(key, false) else null

        val script = BrickTestUtils.createEmptyCastProjectAndGetStartScript(projectName)
        script.addBrick(ChangeSizeByNBrick(0.0))
    }

    @After
    fun tearDown() {
        val editor = sharedPreferences.edit()
        initialMqttSetting?.let { editor.putBoolean(SettingsFragment.SETTINGS_SHOW_MQTT_BRICKS, it) }
            ?: editor.remove(SettingsFragment.SETTINGS_SHOW_MQTT_BRICKS)
        editor.commit()

        // The activity saves the project when it is paused, so finish it before deleting
        baseActivityTestRule.finishActivity()
        TestUtils.deleteProjects(projectName)
    }

    @Test
    fun testMqttSensorsAreListedAndSelectableIfSettingIsEnabled() {
        openDeviceSensorList(showMqtt = true)

        val entries = sensorListEntries()
        val sectionStart = entries.indexOfFirst { it.header == mqttHeader }
        assertTrue("MQTT header is missing", sectionStart >= 0)
        assertEquals(
            mqttSensorNames,
            entries.drop(sectionStart).take(mqttSensorNames.size).map { it.title }
        )

        (listOf(mqttHeader) + mqttSensorNames).forEach { text ->
            onView(isFunctionListView())
                .perform(scrollTo<ViewHolder>(hasDescendant(withText(text))))
            onView(withText(text)).check(matches(isDisplayed()))
        }

        val selectedSensor = str(R.string.formula_editor_sensor_mqtt_last_message)
        onCategoryList().performSelect(selectedSensor)

        onFormulaEditor().checkShows("$selectedSensor ")
    }

    @Test
    fun testMqttSensorsAreNotListedIfSettingIsDisabled() {
        openDeviceSensorList(showMqtt = false)

        val entries = sensorListEntries()

        // Guard against passing on a list without any sensors
        assertTrue(entries.any { it.title == str(R.string.formula_editor_sensor_date_year) })
        assertFalse("MQTT header is listed", entries.any { it.header == mqttHeader })
        assertEquals(emptyList<String>(), entries.map { it.title }.filter { it in mqttSensorNames })
    }

    private fun openDeviceSensorList(showMqtt: Boolean) {
        sharedPreferences.edit()
            .putBoolean(SettingsFragment.SETTINGS_SHOW_MQTT_BRICKS, showMqtt)
            .commit()
        baseActivityTestRule.launchActivity()

        onBrickAtPosition(1).onChildView(withId(R.id.brick_change_size_by_edit_text))
            .perform(click())
        onFormulaEditor()
            .performOpenCategory(FormulaEditorWrapper.Category.DEVICE)
    }

    /**
     * Reads every entry of the list from its adapter, because the RecyclerView only holds
     * views for the rows which are currently on screen.
     */
    private fun sensorListEntries(): List<Entry> {
        val entries = mutableListOf<Entry>()
        onView(isFunctionListView()).check { view, noViewFoundException ->
            noViewFoundException?.let { throw it }
            val recyclerView = view as RecyclerView
            @Suppress("UNCHECKED_CAST")
            val adapter = recyclerView.adapter as RecyclerView.Adapter<ViewHolder>
            for (position in 0 until adapter.itemCount) {
                val holder = adapter.createViewHolder(recyclerView, adapter.getItemViewType(position))
                adapter.bindViewHolder(holder, position)
                val headline = holder.itemView.findViewById<TextView>(R.id.headline)
                entries.add(Entry(headline?.text?.toString(), holder.title.text.toString()))
            }
        }
        return entries
    }

    private data class Entry(val header: String?, val title: String)

    private fun str(resId: Int): String = UiTestUtils.getResourcesString(resId) ?: ""
}
