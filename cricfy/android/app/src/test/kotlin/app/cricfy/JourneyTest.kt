package app.cricfy

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.graphics.Bitmap
import android.net.Uri
import android.provider.Settings
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import app.cricfy.core.IST
import app.cricfy.core.fmtDate
import app.cricfy.notify.Backup
import app.cricfy.notify.backups
import app.cricfy.notify.nextAlarm
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/** Another person on another phone: talks to the server directly. */
class Other(private val base: String, user: String) {
    private val http = OkHttpClient(); private var token: String? = null; val id: String
    init { val j = call("POST", "auth/login", buildJsonObject { put("username", user); put("password", "cover-drive-77"); put("device_name", "other") }); token = j["token"]!!.jsonPrimitive.content; id = j["me"]!!.jsonObject["id"]!!.jsonPrimitive.content }
    fun call(m: String, p: String, b: JsonObject? = null): JsonObject = raw(m, p, b).let { (s, t) -> check(s in 200..299) { "$m $p $s $t" }; Json.parseToJsonElement(t).jsonObject }
    fun raw(m: String, p: String, b: JsonObject? = null): Pair<Int, String> = http.newCall(Request.Builder().url("$base/v1/$p").apply { token?.let { header("Authorization", "Bearer $it") }; if (m != "GET") header("Idempotency-Key", UUID.randomUUID().toString()) }
        .method(m, if (m == "GET") null else (b ?: JsonObject(emptyMap())).toString().toRequestBody("application/json".toMediaType())).build()).execute().use { it.code to it.body.string() }
    fun match(id: String) = call("GET", "matches/$id")
    fun vote(id: String, v: String) = call("PUT", "matches/$id/vote", buildJsonObject { put("vote", v) })
}

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [36], qualifiers = "w392dp-h850dp-notnight-xhdpi")
abstract class Journey(port: Int = 8787) : Harness(port) {
    fun picture(): Uri { val f = File(app.cacheDir, "r-${UUID.randomUUID()}.png"); Bitmap.createBitmap(900, 2400, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF2A9D60.toInt()) }.compress(Bitmap.CompressFormat.PNG, 90, f.outputStream()); return Uri.fromFile(f) }
    fun shown(): List<Notification> = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications
    fun str(j: JsonObject, k: String) = j[k]?.jsonPrimitive?.contentOrNull
}

/** Tests 1, 2, 3, 6 and 58, and the empty screens of a new account. */
class NewPersonTest : Journey() {
    @Test fun signUpAndBack() {
        val me = "t" + System.nanoTime().toString().takeLast(9)
        open(); see("Plan the match."); settle(2500); shot("new-welcome")
        tap("Create account"); see("Connect to your group"); type("Server address", "http://localhost:1"); tap("Connect"); see("offline"); type("Server address", server!!); tap("Connect")
        see("Who are you?"); tap("Next"); see("Enter your name"); see("Use 3 to 20 letters")
        type("Name", "Tara Bose"); type("Username", "arjun_11"); see("That username is taken"); shot("new-step1"); type("Username", me); see("@$me is free")
        tap("Next"); see("A few details"); type("Age", "17"); type("Mobile number", "5876543210"); tap("Next"); see("You need to be 18"); see("Enter a 10-digit"); shot("new-step2")
        type("Age", "24"); type("Mobile number", "+91 98765 43210"); assertTrue(has("9876543210")); tap("Next")
        see("Getting paid"); type("UPI ID", "tara"); type("Password", "short"); tap("Create account"); see("Check your UPI ID"); see("Use at least 8")
        // Going back keeps what was typed.
        tap("Back"); assertTrue(has("9876543210")); tap("Next"); type("UPI ID", "tara@okbank"); shot("new-step3"); type("Password", "long-hop-55"); tap("Create account")
        see("Your recovery code"); shot("new-code"); val code = texts().first { Regex("[A-Z0-9]{4}(-[A-Z0-9]{4}){2}").matches(it) }; tap("I've saved it")
        see("No matches yet"); shot("empty-home"); go("money"); see("All settled"); shot("empty-money"); go("friends"); see("Find your friends"); shot("empty-friends"); go("venues"); see("Add the box you play at"); shot("empty-venues"); go("plan"); see("First, add the box"); shot("empty-plan"); go("activity"); see("will show up here"); shot("empty-activity")
        // Out, and in again with the recovery code.
        go("profile"); tap("Log out"); see("Log out everywhere"); shot("logout"); tap("Log out on this phone"); see("Create account")
        tap("Log in"); type("Username", me); type("Password", "wrong-one-1"); tap("Log in"); see("don't match"); shot("login-wrong")
        tap("Forgot password?"); type("Username", me); type("Recovery code", code); type("New password", "square-cut-9"); tap("Set new password"); see("Your recovery code"); assertFalse(has(code)); tap("I've saved it"); see("No matches yet")
        // The choice of theme is kept.
        go("profile"); tap("Dark"); settle(900); assertEquals("dark", runBlocking { repo.settings.prefs.first() }.theme); shot("profile-dark-now")
        // And the account can go.
        tap("Delete account"); type("Password", "square-cut-9"); ui.onAllNodes(hasText("Delete account") and hasClickAction()).onLast().performClick(); see("Create account")
    }
}

/** Tests 12 to 16, 18, 21, 22, 24, 26, 27, 30, 31, 38, 39, 41 and 43, as the host. */
class HostTest : Journey(8791) {
    @Test fun planAndChange() {
        login(); val rahul = Other(server!!, "rahul_7"); val priya = Other(server!!, "priya_n"); open(); see("Green Galaxy")
        tap("Plan a match"); see("Ask 7 friends"); tap("Green Galaxy", exact = false)
        val sat = generateSequence(LocalDate.now(IST).plusDays(3)) { it.plusDays(1) }.first { it.dayOfWeek.value == 6 }
        tap(fmtDate(sat)); see("3 hours × ₹1,500 = ₹4,500")
        tap("Starts", exact = false); shot("sheet-time"); tap("10:00 PM"); see("Ends Sunday, 1:00 AM"); see("3 hours × ₹1,500 = ₹4,500"); shot("plan-midnight")
        tap("Starts", exact = false); tap("7:00 PM"); tap("Ishaan Rao"); see("Ask 6 friends")
        tap("Add guest"); type("Name", "Amit"); type("Mobile number (optional)", "9812345678"); shot("sheet-guest"); ui.onAllNodes(hasText("Add guest") and hasClickAction()).onLast().performClick(); settle(); see("Amit")
        flick("Ask 6 friends"); see("You host this match"); shot("moment-invites", 0); see("2 in")
        val id = repo.snap.value.matches.maxBy { it.history.maxOfOrNull { h -> h.at } ?: Instant.EPOCH }.id
        assertEquals(1, rahul.match(id)["people"]!!.jsonArray.count { str(it.jsonObject, "name") == "Amit" }); assertFalse(rahul.raw("GET", "matches/$id").second.contains("9812345678"))
        // Someone else's vote shows within 10 seconds.
        rahul.vote(id, "in"); until("Rahul shows as in", 11) { repo.snap.value.match(id)!!.people.any { it.name == "Rahul Shah" && it.isIn } }; priya.vote(id, "in"); priya.vote(id, "out"); until("Priya shows as out", 11) { has("1 out") }
        // The host can go OUT, and is still the host.
        tap("OUT"); see("You host this match"); until("host out") { str(rahul.match(id)["people"]!!.jsonArray.first { it.jsonObject["host"]!!.jsonPrimitive.boolean }.jsonObject, "vote") == "out" }; tap("IN"); see("3 in")
        // Moving the start asks everyone again, and says so first.
        go("edit/$id"); tap("Starts", exact = false); tap("8:00 PM"); see("6 people will be asked to vote again"); shot("edit-moved"); tap("Save"); see("8:00 to 11:00 PM"); see("2 in"); assertEquals("pending", str(rahul.match(id), "my_vote"))
        tap("Nudge"); see("Again after")
        tap("More"); shot("sheet-menu"); tap("Cancel match"); see("Cancel Saturday's match at Green Galaxy?"); shot("sheet-cancel"); type("Reason (optional)", "Rain"); ui.onAllNodes(hasText("Cancel match") and hasClickAction()).onLast().performClick(); see("This match was cancelled. Rain")
    }

    @Test fun billAndPayments() {
        login(); open(); val id = data["next"]!!; go("bill/$id"); see("once the match is over")
        val over = data["over"]!!; go("bill/$over"); see("Who played"); see("₹515")
        tap("Ishaan Rao"); see("₹450"); tap("Ishaan Rao"); see("₹515"); tap("Dev Joshi"); see("₹600"); tap("Dev Joshi")
        type("Price per hour", "1500"); see("3 hours × ₹1,500 = ₹4,500"); tap("Ishaan Rao"); see("₹563"); tap("Add an extra", exact = false); type("Extra", "Balls"); type("₹", "120"); see("Total ₹4,620")
        tap("Adjust shares"); type("Kabir Singh", "200"); shot("bill-adjust"); see("₹632")
        tap("Post the bill"); see("players will be asked"); shot("sheet-post"); ui.onAllNodes(hasText("Post the bill") and hasClickAction()).onLast().performClick(); until("posted") { repo.snap.value.match(over)!!.bill != null }; shot("moment-coins", 0); see("Review payments"); see("of ₹")
        // Cash from the guest.
        val before = repo.snap.value.match(over)!!; val amit = before.dues.first { it.name == "Amit" }; runBlocking { repo.markPaid(amit.id, "cash").getOrThrow() }; see("Cash")
        // Approve, then undo within 10 seconds.
        go("review/${data["pay"]}"); see("To check"); tap("Approve all"); see("Approve all of these?"); shot("sheet-approve-all"); tap("Cancel")
        flick("Approve"); until("stamped") { repo.snap.value.match(data["pay"])!!.dues.count { it.status == "submitted" } == 1 }; shot("moment-paid", 0); see("Undo"); tap("Undo", exact = false); until("back to check") { repo.snap.value.match(data["pay"])!!.dues.count { it.status == "submitted" } == 2 }
        tap("Reject"); see("Why?"); shot("sheet-reject"); tap("Wrong amount"); ui.onAllNodes(hasText("Reject") and hasClickAction()).onLast().performClick(); see("Rejected"); until("rejected") { repo.snap.value.match(data["pay"])!!.dues.count { it.status == "rejected" } == 2 }
        // Everyone pays, and the match settles.
        runBlocking { for (d in repo.snap.value.match(over)!!.dues.filter { it.status != "confirmed" }) repo.markPaid(d.id, "upi").getOrThrow() }; go("review/$over"); see("Everyone has paid"); shot("moment-settled", 40); assertEquals("settled", repo.snap.value.match(over)!!.state)
    }
}

/** Tests 7, 17, 19, 20, 35, 37, 50, 53, 55, as a player. */
class PlayerTest : Journey(8792) {
    @Test fun acceptAndPay() {
        login(); open(); go("friends"); see("Meera Iyer wants to be friends"); flick("Accept"); see("You and Meera Iyer are friends"); shot("moment-friend", 0); until("friends on the server") { repo.snap.value.friends.friends.any { it.name == "Meera Iyer" } }
        // A picture shared from a UPI app goes straight to the one open payment.
        val uri = picture(); scene!!.onActivity { it.door.picture.value = uri; it.door.go.value = "proof" }; see("Send proof"); see("₹580 to Rahul Shah"); settle(600); type("UPI reference number (optional)", "412345678901"); shot("proof")
        flick("Send to host"); until("sent") { repo.snap.value.match(data["owe"])!!.myDue!!.status == "submitted" }; shot("moment-plane", 0); see("Waiting for the host to check"); shot("pay-sent"); assertEquals("submitted", repo.snap.value.match(data["owe"])!!.myDue!!.status)
        val rahul = Other(server!!, "rahul_7"); val due = rahul.match(data["owe"]!!)["dues"]!!.jsonArray.map { it.jsonObject }.first { str(it, "name") == "Arjun Mehta" }; val proof = str(due["proofs"]!!.jsonArray.last().jsonObject, "id")!!
        rahul.call("POST", "proofs/$proof/reject", buildJsonObject { put("reason", "Wrong amount") }); until("told why", 11) { has("Wrong amount") }; see("Send again"); shot("pay-rejected")
    }

    @Test fun voteOfflineAndFromANotification() {
        login("sana_k"); open(); val id = data["next"]!!; go("match/$id"); see("Hosted by Arjun Mehta")
        // Offline: shows at once, with a small clock, and goes when the connection is back.
        val real = server!!; val base = repo.server.value!!; repo.testServer("http://localhost:1/v1/"); tap("IN"); see("It will be sent when you're back online"); shot("vote-offline"); assertTrue(repo.snap.value.match(id)!!.voteWaiting); until("offline bar") { has("You're offline") }
        // The phone has internet and the server doesn't answer: say that instead.
        val cm = app.getSystemService(android.net.ConnectivityManager::class.java); val caps = org.robolectric.shadows.ShadowNetworkCapabilities.newInstance(); shadowOf(caps).addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED); shadowOf(cm).setNetworkCapabilities(cm.activeNetwork, caps); until("server bar") { has("Can't reach the CricFy server") && !has("You're offline") }
        repo.testServer(base); runBlocking { assertTrue(repo.sendVotes()) }; until("sent") { !repo.snap.value.match(id)!!.voteWaiting && repo.snap.value.match(id)!!.myVote == "in" }; val arjun = Other(real, "arjun_11"); assertTrue(arjun.match(id)["people"]!!.jsonArray.any { str(it.jsonObject, "name") == "Sana Khan" && str(it.jsonObject, "vote") == "in" })
        // OUT from the notification, without opening the app.
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        runBlocking { assertTrue(app.notifier.show(mapOf("type" to "nudge", "match_id" to id, "event_id" to "900001", "title" to "Are you in, Sana?", "body" to "x", "ask" to "true", "time_version" to "1"))); assertFalse("the same event never shows twice", app.notifier.show(mapOf("type" to "nudge", "match_id" to id, "event_id" to "900001", "title" to "Are you in, Sana?", "ask" to "true"))) }
        val n = shown().first { it.extras.getCharSequence(Notification.EXTRA_TITLE) == "Are you in, Sana?" }; assertEquals(listOf("IN", "OUT"), n.actions.map { it.title.toString() }); n.actions[1].actionIntent.send(); until("out on the server") { arjun.match(id)["people"]!!.jsonArray.any { str(it.jsonObject, "name") == "Sana Khan" && str(it.jsonObject, "vote") == "out" } }; until("says so") { shown().any { it.extras.getCharSequence(Notification.EXTRA_TITLE) == "You're out" } }
    }

    @Test @Config(sdk = [26, 36]) fun reminders() {
        login(); shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS); val m = repo.snap.value.match(data["next"])!!; val s = repo.snap.value
        // The backup is three minutes behind the push, 2 hours and 1 hour before.
        val b = backups(s, Instant.now()).filter { it.matchId == m.id }; assertEquals(listOf(m.startAt.minusSeconds(117 * 60), m.startAt.minusSeconds(57 * 60)), b.map { it.at }); val next = shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms.filter { it.triggerAtMs < System.currentTimeMillis() + 400L * 86_400_000 }; assertEquals(1, next.size); assertEquals(nextAlarm(backups(s, Instant.now()), Instant.now())!!.toEpochMilli(), next[0].triggerAtMs)
        // Two alarms within 9 minutes ring as one.
        val t = Instant.parse("2027-01-02T10:00:00Z"); 
        fun a(min: Long) = Backup("match_1h", "$min", 1, t.plusSeconds(min * 60))
        assertEquals(t.plusSeconds(480), nextAlarm(listOf(a(0), a(8), a(30)), t.minusSeconds(5))); assertEquals(t.plusSeconds(1800), nextAlarm(listOf(a(0), a(8), a(30)), t.plusSeconds(481))); assertNull(nextAlarm(emptyList(), t))
        // A push and an alarm for the same reminder show once.
        val push = mapOf("type" to "match_2h", "match_id" to m.id, "event_id" to "900002", "title" to "Match in 2 hours. Be on time!", "body" to "Green Galaxy", "time_version" to "${m.timeVersion}", "map_url" to "https://maps.app.goo.gl/x"); runBlocking { assertTrue(app.notifier.show(push)); assertFalse(app.notifier.show(push - "event_id")); assertTrue("a moved match is a new reminder", app.notifier.show(push + mapOf("time_version" to "99", "event_id" to "900003"))) }
        // The payment reminder: amount, UPI ID and QR, and nothing private on a locked screen.
        runBlocking { assertTrue(app.notifier.show(mapOf("type" to "pay_reminder", "match_id" to data["owe"]!!, "event_id" to "900004", "title" to "Kindly pay ₹580 to Rahul Shah", "body" to "For Turf 42. UPI ID: rahul_7@okbank. Or scan the QR below.", "upi_id" to "rahul_7@okbank", "payee" to "Rahul Shah", "amount" to "580", "venue" to "Turf 42", "start_at" to "2026-12-19T14:30:00Z"))) }
        val n = shown().first { it.extras.getCharSequence(Notification.EXTRA_TITLE)?.startsWith("Kindly pay") == true }; assertEquals(listOf("Pay now", "I've paid"), n.actions.map { it.title.toString() }); assertEquals("You have a payment to make.", n.publicVersion.extras.getCharSequence(Notification.EXTRA_TEXT)); assertEquals(Notification.VISIBILITY_PRIVATE, n.visibility)
        assertTrue(n.extras.containsKey(Notification.EXTRA_PICTURE)); val pic = n.extras.getParcelable<Bitmap>(Notification.EXTRA_PICTURE)!!; System.getProperty("CRICFY_SHOTS")?.let { d -> File(d).mkdirs(); File(d, "notification-qr.png").outputStream().use { pic.compress(Bitmap.CompressFormat.PNG, 90, it) } }; assertEquals(4, listOf("match_reminders", "payments", "invites", "friends").count { app.getSystemService(NotificationManager::class.java).getNotificationChannel(it) != null })
    }

    @Test fun withoutAnimations() {
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f); login("ishaan"); open(); see("Green Galaxy"); go("match/${data["next"]}"); see("Hosted by"); tap("OUT"); until("vote sent") { repo.snap.value.match(data["next"])!!.let { it.myVote == "out" && !it.voteWaiting } }; tap("IN"); until("vote sent") { repo.snap.value.match(data["next"])!!.let { it.myVote == "in" && !it.voteWaiting } }; shot("still-match")
    }
}

/** The animations in the middle of their flight. */
class MomentsTest : Journey() {
    @Test fun inFlight() {
        login("priya_n"); open(); go("match/${data["next"]}"); see("Hosted by"); ui.mainClock.autoAdvance = false
        find("IN").performClick(); ui.mainClock.advanceTimeBy(330); raw("moment-in-1"); ui.mainClock.advanceTimeBy(320); raw("moment-in-2"); ui.mainClock.advanceTimeBy(900); ui.mainClock.autoAdvance = true; settle(1200); until("sent") { !repo.snap.value.match(data["next"])!!.voteWaiting }
        ui.mainClock.autoAdvance = false; find("OUT").performClick(); ui.mainClock.advanceTimeBy(250); raw("moment-out-1"); ui.mainClock.advanceTimeBy(200); raw("moment-out-2"); ui.mainClock.autoAdvance = true; settle(900)
    }
    private fun raw(n: String) { val d = File(System.getProperty("CRICFY_SHOTS") ?: return).apply { mkdirs() }; val b = ui.onAllNodes(isRoot())[0].captureToImage().asAndroidBitmap(); File(d, "$n.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) } }
}
