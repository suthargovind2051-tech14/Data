package app.cricfy

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.cricfy.data.Repo
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assume
import org.junit.Before
import org.junit.Rule
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.Key
import java.security.KeyStoreSpi
import java.security.Provider
import java.security.SecureRandom
import java.security.Security
import java.security.cert.Certificate
import java.security.spec.AlgorithmParameterSpec
import java.util.Collections
import java.util.Date
import javax.crypto.KeyGenerator
import javax.crypto.KeyGeneratorSpi
import javax.crypto.SecretKey

/** Robolectric has no Android Keystore. This one keeps the key in memory, for tests only. */
class FakeKeystore : Provider("AndroidKeyStore", 1.0, "test") {
    init { put("KeyStore.AndroidKeyStore", Store::class.java.name); put("KeyGenerator.AES", Gen::class.java.name) }
    class Store : KeyStoreSpi() {
        override fun engineGetKey(a: String?, p: CharArray?): Key? = key
        override fun engineGetCertificateChain(a: String?) = emptyArray<Certificate>(); override fun engineGetCertificate(a: String?): Certificate? = null; override fun engineGetCreationDate(a: String?) = Date()
        override fun engineSetKeyEntry(a: String?, k: Key?, p: CharArray?, c: Array<out Certificate>?) = Unit; override fun engineSetKeyEntry(a: String?, k: ByteArray?, c: Array<out Certificate>?) = Unit; override fun engineSetCertificateEntry(a: String?, c: Certificate?) = Unit
        override fun engineDeleteEntry(a: String?) = Unit; override fun engineAliases() = Collections.emptyEnumeration<String>(); override fun engineContainsAlias(a: String?) = key != null; override fun engineSize() = 1; override fun engineIsKeyEntry(a: String?) = true; override fun engineIsCertificateEntry(a: String?) = false
        override fun engineGetCertificateAlias(c: Certificate?): String? = null; override fun engineStore(s: OutputStream?, p: CharArray?) = Unit; override fun engineLoad(s: InputStream?, p: CharArray?) = Unit
    }
    class Gen : KeyGeneratorSpi() { override fun engineInit(r: SecureRandom?) = Unit; override fun engineInit(s: AlgorithmParameterSpec?, r: SecureRandom?) = Unit; override fun engineInit(n: Int, r: SecureRandom?) = Unit; override fun engineGenerateKey(): SecretKey = KeyGenerator.getInstance("AES", Security.getProviders("KeyGenerator.AES").first { it.name != "AndroidKeyStore" }).run { init(256); generateKey().also { key = it } } }
    companion object { var key: SecretKey? = null; fun install() { if (Security.getProvider("AndroidKeyStore") == null) Security.addProvider(FakeKeystore()) } }
}

/** Runs the real app against a real server on this computer. */
/** Tests that change things use a server of their own, so that they can run side by side. */
abstract class Harness(private val port: Int = 8787) {
    @get:Rule val ui = createEmptyComposeRule()
    val server: String? = System.getProperty("CRICFY_TEST_SERVER")?.let { "$it:$port" }
    val data: Map<String, String> by lazy { Json.parseToJsonElement(File(System.getProperty("CRICFY_TEST_DATA")!! + "_$port.json").readText()).jsonObject.mapValues { it.value.jsonPrimitive.content } }
    val app: App get() = ApplicationProvider.getApplicationContext<Application>() as App
    val repo: Repo get() = app.repo
    var scene: ActivityScenario<MainActivity>? = null

    @Before fun ready() { Assume.assumeNotNull(server); FakeKeystore.install() }
    @After fun end() { scene?.close() }

    fun login(user: String = "arjun_11") = runBlocking { repo.start(); repo.setServer(server!!).getOrThrow(); repo.login(user, "cover-drive-77").getOrThrow(); repo.refresh().getOrThrow() }
    fun open() { scene = ActivityScenario.launch(MainActivity::class.java); settle() }
    fun go(where: String) { scene!!.onActivity { it.door.go.value = where }; settle() }
    fun settle(ms: Long = 700) { val end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(16)); ui.mainClock.advanceTimeBy(64); Thread.sleep(8) }; ui.waitForIdle() }
    fun until(what: String, seconds: Int = 12, check: () -> Boolean) { val end = System.currentTimeMillis() + seconds * 1000; while (System.currentTimeMillis() < end) { settle(120); if (runCatching(check).getOrDefault(false)) return }; throw AssertionError("never happened: $what\non screen: ${texts()}") }
    fun has(t: String) = ui.onAllNodes(hasText(t, substring = true) or hasContentDescription(t, substring = true)).fetchSemanticsNodes().isNotEmpty()
    /** Looks further down the list too. */
    fun see(t: String) = until("see \"$t\"") { has(t) || (scrollTo(hasText(t, substring = true)) && has(t)) }
    fun scrollTo(m: SemanticsMatcher): Boolean { val l = ui.onAllNodes(hasScrollToNodeAction()); for (i in l.fetchSemanticsNodes().indices.reversed()) if (runCatching { l[i].performScrollToNode(m) }.isSuccess) return true; return false }
    /** Brings something in a list into view first. */
    fun find(t: String, exact: Boolean = true): SemanticsNodeInteraction {
        val m = (hasText(t, substring = !exact) or hasContentDescription(t, substring = !exact)) and hasClickAction()
        if (ui.onAllNodes(m).fetchSemanticsNodes().isEmpty()) scrollTo(hasText(t, substring = !exact) or hasContentDescription(t, substring = !exact))
        until("find \"$t\"") { ui.onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }
        return ui.onAllNodes(m).onLast()
    }
    fun tap(t: String, exact: Boolean = true) { val n = find(t, exact); runCatching { n.performScrollTo() }; n.performClick(); settle(300) }
    /** Taps, and looks before the animation is over. */
    fun flick(t: String) { val n = find(t); runCatching { n.performScrollTo() }; n.performClick(); settle(60) }
    fun type(label: String, v: String) { val m = hasContentDescription(label) and hasSetTextAction(); if (ui.onAllNodes(m).fetchSemanticsNodes().isEmpty()) scrollTo(m); ui.onAllNodes(m).onLast().run { performTextClearance(); performTextInput(v) }; settle(150) }
    fun texts(): List<String> = ui.onAllNodes(SemanticsMatcher("text") { it.config.getOrNull(SemanticsProperties.Text) != null }).fetchSemanticsNodes().mapNotNull { n -> n.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text } }

    /** One picture of all the windows: the screen, and a sheet on top of it if there is one. */
    fun shot(name: String, wait: Long = 250) {
        val dir = File(System.getProperty("CRICFY_SHOTS") ?: return).apply { mkdirs() }; settle(250)
        val roots = ui.onAllNodes(isRoot()); val n = roots.fetchSemanticsNodes().size; val first = roots[0].captureToImage().asAndroidBitmap()
        val all = Bitmap.createBitmap(first.width, first.height, Bitmap.Config.ARGB_8888); val c = Canvas(all); c.drawBitmap(first.copy(Bitmap.Config.ARGB_8888, false), 0f, 0f, null)
        // Sheets and dialogs are windows of their own, so they draw themselves on top.
        if (n > 1) org.robolectric.shadows.ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }?.window?.decorView?.let { v -> c.drawColor(0x66050918); v.draw(c) }
        File(dir, "$name.png").outputStream().use { all.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }
    fun phone(q: String, font: Float = 1f) { RuntimeEnvironment.setQualifiers(q); RuntimeEnvironment.setFontScale(font) }
}
