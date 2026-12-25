package app.cricfy

import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Every screen, in light and dark, on a normal phone, a 320 dp phone and with text at 200%. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [36])
abstract class Shots(private val name: String, private val q: String, private val font: Float = 1f) : Harness() {
    @Test fun screens() {
        phone(q, font); login(); open()
        see("Green Galaxy"); shot("$name-home")
        for ((n, to, text) in listOf(Triple("money", "money", "You owe"), Triple("friends", "friends", "Meera"), Triple("venues", "venues", "Smash Arena"), Triple("match-next", "match/${data["next"]}", "Green Galaxy"), Triple("match-pay", "match/${data["pay"]}", "Total"), Triple("match-off", "match/${data["off"]}", "Smash"),
            Triple("plan", "plan", "Plan a match"), Triple("edit", "edit/${data["next"]}", "Edit match"), Triple("bill", "bill/${data["over"]}", "Who played"), Triple("review", "review/${data["pay"]}", "To check"), Triple("pay", "pay/${data["owe"]}", "Copy UPI ID"), Triple("venue", "venue/${data["galaxy"]}", "Estimated price"),
            Triple("venue-edit", "venueEdit?id=${data["galaxy"]}", "Edit venue"), Triple("friend", "friend/${data["rahul"]}", "@rahul_7"), Triple("activity", "activity", "is planning a match"), Triple("profile", "profile", "@arjun_11"), Triple("profile-edit", "profileEdit", "Edit profile"), Triple("myqr", "myqr", "arjun_11@okbank"), Triple("reminders", "reminders", "Check my reminders"), Triple("privacy", "privacy", "What we store"), Triple("blocked", "blocked", "Blocked people"))) {
            go(to); see(text); settle(500); shot("$name-$n")
        }
    }
}

// One class each, so that they can run side by side.
class LightShotsTest : Shots("light", "w392dp-h850dp-notnight-xhdpi")
class DarkShotsTest : Shots("dark", "w392dp-h850dp-night-xhdpi")
class SmallShotsTest : Shots("small", "w320dp-h640dp-notnight-xhdpi")
class BigTextShotsTest : Shots("big", "w360dp-h780dp-night-xhdpi", 2f)
