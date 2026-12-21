package dev.ricketymajor.spindle.playback

import dev.ricketymajor.spindle.library.Album
import kotlin.random.Random

/** SPEC 5.5 / E4: draw an album at random (uniform); after giving one back, no more draws until something is chosen by hand. */
class Shelf(private val random: Random, returned: Boolean) {
    var returned = returned
        private set

    fun draw(albums: List<Album>): Album? = if (returned) null else albums.randomOrNull(random)

    fun giveBack() {
        returned = true
    }

    fun chosenByHand() {
        returned = false
    }
}
