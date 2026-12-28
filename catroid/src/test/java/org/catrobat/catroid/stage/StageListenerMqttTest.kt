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

package org.catrobat.catroid.stage

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Graphics
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.OrthographicCamera
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.badlogic.gdx.scenes.scene2d.Stage
import org.catrobat.catroid.content.Project
import org.catrobat.catroid.content.Scene
import org.catrobat.catroid.content.Sprite
import org.catrobat.catroid.devices.mqtt.MqttManager
import org.catrobat.catroid.embroidery.EmbroideryPatternManager
import org.catrobat.catroid.test.mqtt.FakeMqttClient
import org.catrobat.catroid.test.mqtt.FakeMqttClientFactory
import org.catrobat.catroid.test.mqtt.TEST_CONFIG
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4
import org.mockito.Mockito.mock
import java.lang.ref.WeakReference

@RunWith(JUnit4::class)
class StageListenerMqttTest {

    private val stageListener = StageListener()
    private val fakeClient = FakeMqttClient()
    private val mqttManager =
        MqttManager(FakeMqttClientFactory(fakeClient), { it.run() }, { 1000L }) { it.run() }

    private val previousGl20: GL20? = Gdx.gl20
    private val previousGraphics: Graphics? = Gdx.graphics

    @Before
    fun setUp() {
        Gdx.gl20 = mock(GL20::class.java)
        Gdx.graphics = mock(Graphics::class.java)

        setField("project", mock(Project::class.java))
        setField("scene", mock(Scene::class.java))
        setField("stage", mock(Stage::class.java))
        setField("batch", mock(Batch::class.java))
        setField("camera", mock(OrthographicCamera::class.java))
        setField("sprites", mutableListOf<Sprite>())
        setField("mqttManager", mqttManager)
        stageListener.shapeRenderer = mock(ShapeRenderer::class.java)
        stageListener.cameraPositioner = mock(CameraPositioner::class.java)
        stageListener.embroideryPatternManager = mock(EmbroideryPatternManager::class.java)
        StageActivity.activeStageActivity = WeakReference(mock(StageActivity::class.java))
        mqttManager.connect(TEST_CONFIG)
    }

    @After
    fun tearDown() {
        mqttManager.disconnect()
        Gdx.gl20 = previousGl20
        Gdx.graphics = previousGraphics
        StageActivity.activeStageActivity = null
    }

    @Test
    fun `rendering a running stage records an arrived message`() {
        stageListener.setPaused(false)
        fakeClient.deliver("home/a", "1")

        stageListener.render()

        assertEquals("1", mqttManager.lastMessage?.payload)
    }

    @Test
    fun `a paused stage records an arrived message only once it runs again`() {
        stageListener.setPaused(true)
        fakeClient.deliver("home/a", "1")

        stageListener.render()
        assertNull(mqttManager.lastMessage)

        stageListener.setPaused(false)
        stageListener.render()
        assertEquals("1", mqttManager.lastMessage?.payload)
    }

    @Test
    fun `restarting the stage clears the last message and keeps the connection`() {
        stageListener.setPaused(false)
        fakeClient.deliver("home/a", "1")
        stageListener.render()
        assertEquals("1", mqttManager.lastMessage?.payload)
        setField("reloadProject", true)

        stageListener.render()

        assertNull(mqttManager.lastMessage)
        assertTrue(mqttManager.isConnected)
    }

    @Test
    fun `restarting a stage without an MQTT manager does not fail`() {
        setField("mqttManager", null)
        setField("reloadProject", true)

        stageListener.render()
    }

    private fun setField(name: String, value: Any?) {
        StageListener::class.java.getDeclaredField(name).apply {
            isAccessible = true
            set(stageListener, value)
        }
    }
}
