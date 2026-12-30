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

package org.catrobat.catroid.ui.dialogs

import android.os.Build
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.badlogic.gdx.scenes.scene2d.actions.SequenceAction
import org.catrobat.catroid.ProjectManager
import org.catrobat.catroid.R
import org.catrobat.catroid.content.Project
import org.catrobat.catroid.content.Scope
import org.catrobat.catroid.content.Sprite
import org.catrobat.catroid.devices.mqtt.MqttManager
import org.catrobat.catroid.formulaeditor.Formula
import org.catrobat.catroid.formulaeditor.FormulaElement
import org.catrobat.catroid.formulaeditor.FormulaElement.ElementType
import org.catrobat.catroid.formulaeditor.Sensors
import org.catrobat.catroid.test.mqtt.FakeMqttClient
import org.catrobat.catroid.test.mqtt.FakeMqttClientFactory
import org.catrobat.catroid.test.mqtt.TEST_CONFIG
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.loadKoinModules
import org.koin.dsl.module
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/**
 * The Compute dialog shows the values of the MQTT sensors. It only reads the state of the
 * connection and never opens one itself.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.P])
class FormulaEditorComputeDialogMqttTest {

    private val client = FakeMqttClient()
    private val clientFactory = FakeMqttClientFactory(client)
    private val manager =
        MqttManager(clientFactory, { it.run() }, { RECEIVED_AT_MILLIS }) { it.run() }
    private lateinit var activity: AppCompatActivity
    private lateinit var scope: Scope
    private val dialogs = mutableListOf<FormulaEditorComputeDialog>()

    @Before
    fun setUp() {
        // TestCatroidApplication stops Koin after each test, so the override stays within this one.
        loadKoinModules(module(override = true) { single { manager } })
        activity = Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        activity.setTheme(R.style.Catroid)
        val project = Project(activity, javaClass.simpleName)
        val sprite = Sprite("sprite")
        project.defaultScene.addSprite(sprite)
        ProjectManager.getInstance().currentProject = project
        ProjectManager.getInstance().currentSprite = sprite
        ProjectManager.getInstance().currentlyEditedScene = project.defaultScene
        scope = Scope(project, sprite, SequenceAction())
    }

    @After
    fun tearDown() {
        dialogs.forEach { it.dismiss() }
        ShadowLooper.shadowMainLooper().idle()
        manager.disconnect()
        ProjectManager.getInstance().resetProjectManager()
    }

    @Test
    fun `shows the start values of the sensors without a connection`() {
        assertEquals(falseString(), showDialogFor(Sensors.MQTT_CONNECTED).result())
        assertEquals("", showDialogFor(Sensors.MQTT_LAST_TOPIC).recomputedResult())
        assertEquals("", showDialogFor(Sensors.MQTT_LAST_MESSAGE).recomputedResult())
        assertEquals("0", showDialogFor(Sensors.MQTT_LAST_MESSAGE_TIME).result())
    }

    @Test
    fun `does not connect when opened for any of the sensors`() {
        showDialogFor(Sensors.MQTT_CONNECTED)
        showDialogFor(Sensors.MQTT_LAST_TOPIC)
        showDialogFor(Sensors.MQTT_LAST_MESSAGE)
        showDialogFor(Sensors.MQTT_LAST_MESSAGE_TIME)

        assertFalse(clientFactory.createCalled)
        assertFalse(client.connectCalled)
        assertFalse(manager.isConnected)
    }

    @Test
    fun `shows the connection as true while connected`() {
        manager.connect(TEST_CONFIG)

        assertEquals(trueString(), showDialogFor(Sensors.MQTT_CONNECTED).result())
    }

    @Test
    fun `shows topic and payload of the received message`() {
        manager.connect(TEST_CONFIG)
        receive(TOPIC, PAYLOAD)

        assertEquals(TOPIC, showDialogFor(Sensors.MQTT_LAST_TOPIC).result())
        assertEquals(PAYLOAD, showDialogFor(Sensors.MQTT_LAST_MESSAGE).result())
    }

    @Test
    fun `shows a new message in the open dialog after a sensor change`() {
        manager.connect(TEST_CONFIG)
        receive(TOPIC, PAYLOAD)
        val dialog = showDialogFor(Sensors.MQTT_LAST_MESSAGE)
        assertEquals(PAYLOAD, dialog.result())

        receive(TOPIC, OTHER_PAYLOAD)
        dialog.onSensorChanged(null)

        assertEquals(OTHER_PAYLOAD, dialog.result())
    }

    @Test
    fun `shows a lost connection as false in the open dialog after a sensor change`() {
        manager.connect(TEST_CONFIG)
        val dialog = showDialogFor(Sensors.MQTT_CONNECTED)
        assertEquals(trueString(), dialog.result())

        client.throwOnConnect = true
        client.dropConnection()
        dialog.onSensorChanged(null)

        assertEquals(falseString(), dialog.result())
    }

    @Test
    fun `shows the time of the received message in Unix seconds`() {
        manager.connect(TEST_CONFIG)
        receive(TOPIC, PAYLOAD)

        val dialog = showDialogFor(Sensors.MQTT_LAST_MESSAGE_TIME)

        assertEquals(RECEIVED_AT_SECONDS, dialog.result().toDouble(), 0.0)
    }

    private fun receive(topic: String, payload: String) {
        client.deliver(topic, payload)
        manager.dispatchPendingMessages()
    }

    private fun showDialogFor(sensor: Sensors): FormulaEditorComputeDialog {
        val dialog = FormulaEditorComputeDialog(activity, scope)
        dialog.setFormula(Formula(FormulaElement(ElementType.SENSOR, sensor.name, null)))
        dialog.show()
        ShadowLooper.shadowMainLooper().idle()
        dialogs.add(dialog)
        return dialog
    }

    private fun FormulaEditorComputeDialog.result(): String {
        ShadowLooper.shadowMainLooper().idle()
        return resultView()?.text.toString()
    }

    /** The view starts out empty, so an empty result only counts if the dialog overwrites a text. */
    private fun FormulaEditorComputeDialog.recomputedResult(): String {
        ShadowLooper.shadowMainLooper().idle()
        resultView()?.text = OUTDATED_TEXT
        onSensorChanged(null)
        return result()
    }

    private fun FormulaEditorComputeDialog.resultView() =
        findViewById<TextView>(R.id.formula_editor_compute_dialog_textview)

    private fun trueString() = activity.getString(R.string.formula_editor_true)

    private fun falseString() = activity.getString(R.string.formula_editor_false)

    private companion object {
        const val TOPIC = "home/kitchen"
        const val PAYLOAD = "hello"
        const val OTHER_PAYLOAD = "bye"
        const val OUTDATED_TEXT = "outdated"
        const val RECEIVED_AT_MILLIS = 1_767_123_456_999L
        const val RECEIVED_AT_SECONDS = 1_767_123_456.0
    }
}
