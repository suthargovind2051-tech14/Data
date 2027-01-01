package com.keval.vids.wear

import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.tiles.renderer.TileRenderer
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The tile as the watch draws it; pictures go to build/watch-screens. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = FakeWatch::class, qualifiers = "w225dp-h225dp-small-notlong-round-watch-xhdpi")
class TileTest {
    @get:Rule val rule = androidx.test.ext.junit.rules.ActivityScenarioRule(ComponentActivity::class.java)

    private fun draw(name: String, g: Glance, liked: Boolean, mix: Boolean) = rule.scenario.onActivity { a ->
        val box = FrameLayout(a); a.setContentView(box, FrameLayout.LayoutParams(450, 450))
        fun icon(r: Int) = ResourceBuilders.ImageResource.Builder().setAndroidResourceByResId(ResourceBuilders.AndroidImageResourceByResId.Builder().setResourceId(r).build()).build()
        val res = ResourceBuilders.Resources.Builder().setVersion("1").addIdToImageMapping(MusicTile.PLAY_ICON, icon(R.drawable.ic_play)).addIdToImageMapping(MusicTile.PAUSE_ICON, icon(R.drawable.ic_pause)).addIdToImageMapping(MusicTile.COVER_ICON, icon(R.drawable.tile_round)).build()
        val f = TileRenderer(a, { it.run() }, { }).inflateAsync(LayoutElementBuilders.Layout.Builder().setRoot(MusicTile.tile(a.packageName, g, liked, mix)).build(), res, box)
        until("drawn") { f.isDone }; f.get(); org.robolectric.shadows.ShadowLooper.idleMainLooper()
        assertTrue(box.childCount > 0)
        box.captureRoboImage("build/watch-screens/$name.png")
    }

    @Test fun theTile() {
        draw("70-tile", Glance(song(2), false, ""), true, true)
        draw("71-tile-playing", Glance(film(0), true, "On Living room TV"), true, false)
        draw("72-tile-empty", Glance(null, false, ""), false, false)
    }
}
