package com.controleco.app.personal

import android.app.Application
import com.controleco.app.ui.personal.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UpperBodyPlacementTest {
    @Test fun photoFramingKeepsItsAnchorsAcrossScreenSizesAndBothEyeFrames() {
        val context = RuntimeEnvironment.getApplication()
        val pack = context.assets.open("characters/phi/pack.json").bufferedReader().use { org.json.JSONObject(it.readText()) }
        val poses = pack.getJSONArray("poses")
        for (i in 0 until poses.length()) {
            val pose = poses.getJSONObject(i)
            val atlas = ActorAtlas.load(context, "characters/phi/" + pose.getString("atlas"))
            val config = pose.getJSONObject("photo")
            val framing = PhotoFraming(config.getDouble("height").toFloat(), config.getDouble("maxWidth").toFloat(),
                config.getDouble("offsetX").toFloat(), config.getDouble("offsetY").toFloat())
            for (width in listOf(256f, 326f, 416f)) {
                val height = 462f
                val open = atlas.placement(width, height, framing, false)
                val closed = atlas.placement(width, height, framing, true)
                assertEquals(open.top, closed.top)
                assertEquals(open.width, closed.width)
                assertEquals(open.width.toFloat() / open.height, atlas.frameWidth.toFloat() / atlas.image.height, 0.01f)
                assertEquals(height * (1 + framing.offsetY), (open.top + open.height).toFloat(), 1f)
                assertEquals(width * (.5f + framing.offsetX), open.left + open.width / 2f, 1f)
                assertEquals(open.left + atlas.openAnchor * open.width / atlas.frameWidth,
                    closed.left + atlas.closedAnchor * closed.width / atlas.frameWidth, 1f)
                if (i == 1 || i == 4) assertEquals(open, closed)
            }
        }
    }
}
