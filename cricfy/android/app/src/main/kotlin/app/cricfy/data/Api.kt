package app.cricfy.data

import app.cricfy.R
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.RequestBody
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.*
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit

val json = Json { ignoreUnknownKeys = true; explicitNulls = true; encodeDefaults = true }

/** What went wrong, in words that are ready to show. */
class ApiError(val status: Int, val code: String, override val message: String, val field: String? = null, val match: Match? = null, val matches: List<OpenMatch> = emptyList()) : IOException(message)
class Offline : IOException()

interface Api {
    @GET("health") suspend fun health(): Health
    @GET("usernames/{name}") suspend fun username(@Path("name") name: String): NameCheck
    @POST("auth/signup") suspend fun signup(@Body b: JsonObject): SignedIn
    @POST("auth/login") suspend fun login(@Body b: JsonObject): SignedIn
    @POST("auth/recover") suspend fun recover(@Body b: JsonObject): SignedIn
    @POST("auth/logout") suspend fun logout(@Body b: JsonObject): Ok
    @PATCH("me") suspend fun editMe(@Body b: JsonObject): Me
    @HTTP(method = "DELETE", path = "me", hasBody = true) suspend fun deleteMe(@Body b: JsonObject): Ok
    @Multipart @PUT("me/avatar") suspend fun avatar(@Part image: MultipartBody.Part): Me
    @DELETE("me/avatar") suspend fun removeAvatar(): Me
    @PUT("me/push-token") suspend fun pushToken(@Body b: JsonObject): Ok
    @GET("sync") suspend fun sync(@Query("since") since: String?): Sync
    @GET("users") suspend fun search(@Query("q") q: String): Users
    @GET("users/{id}") suspend fun user(@Path("id") id: String): Person
    @POST("friends/requests") suspend fun ask(@Body b: JsonObject): FriendAnswer
    @POST("friends/requests/{id}/{answer}") suspend fun answer(@Path("id") id: String, @Path("answer") answer: String): FriendAnswer
    @DELETE("friends/{id}") suspend fun unfriend(@Path("id") id: String): FriendAnswer
    @PUT("blocks/{id}") suspend fun block(@Path("id") id: String): Ok
    @DELETE("blocks/{id}") suspend fun unblock(@Path("id") id: String): Ok
    @POST("venues") suspend fun addVenue(@Body b: JsonObject): Venue
    @PATCH("venues/{id}") suspend fun editVenue(@Path("id") id: String, @Body b: JsonObject): Venue
    @DELETE("venues/{id}") suspend fun hideVenue(@Path("id") id: String): Ok
    @GET("matches/{id}") suspend fun match(@Path("id") id: String): Match
    @POST("matches") suspend fun plan(@Body b: JsonObject): Match
    @PATCH("matches/{id}") suspend fun editMatch(@Path("id") id: String, @Body b: JsonObject): Match
    @POST("matches/{id}/{action}") suspend fun act(@Path("id") id: String, @Path("action") action: String, @Body b: JsonObject): Match
    @PUT("matches/{id}/vote") suspend fun vote(@Path("id") id: String, @Body b: JsonObject): Match
    @DELETE("matches/{id}/players/{person}") suspend fun removePlayer(@Path("id") id: String, @Path("person") person: String): Match
    @PATCH("matches/{id}/guests/{person}") suspend fun editGuest(@Path("id") id: String, @Path("person") person: String, @Body b: JsonObject): Match
    @DELETE("matches/{id}/guests/{person}") suspend fun removeGuest(@Path("id") id: String, @Path("person") person: String): Match
    @PUT("matches/{id}/bill") suspend fun bill(@Path("id") id: String, @Body b: JsonObject): Match
    @Multipart @POST("dues/{id}/proofs") suspend fun proof(@Path("id") id: String, @Part image: MultipartBody.Part, @Part("reference_no") ref: RequestBody): Match
    @GET("proofs/{id}/image") suspend fun proofImage(@Path("id") id: String): Link
    @POST("proofs/{id}/{answer}") suspend fun decide(@Path("id") id: String, @Path("answer") answer: String, @Body b: JsonObject): Match
    @POST("dues/{id}/mark-paid") suspend fun markPaid(@Path("id") id: String, @Body b: JsonObject): Match
    @POST("dues/{id}/mark-returned") suspend fun markReturned(@Path("id") id: String, @Body b: JsonObject): Match
    @PATCH("dues/{id}") suspend fun editDue(@Path("id") id: String, @Body b: JsonObject): Match
    @GET("events") suspend fun events(@Query("before") before: String? = null, @Query("after") after: String? = null): Events
    @POST("events/read") suspend fun read(@Body b: JsonObject): Ok
    @POST("events/test") suspend fun test(@Body b: JsonObject): Ok
}

/** "example.com" and "https://example.com/v1/" both become "https://example.com/v1/". Null when it isn't an address. */
fun serverBase(typed: String, allowPlain: Boolean): String? {
    var s = typed.trim().trimEnd('/').removeSuffix("/health").removeSuffix("/v1").trimEnd('/')
    if (s.isEmpty()) return null
    if (!s.contains("://")) s = "https://$s"
    val u = runCatching { java.net.URI(s) }.getOrNull() ?: return null
    if (u.host.isNullOrEmpty() || !(u.scheme == "https" || (allowPlain && u.scheme == "http"))) return null
    return "$s/v1/"
}

class Net(private val token: () -> String?, private val str: (Int) -> String) {
    @Volatile private var home: String? = null
    /** Changes that got no answer. The server may have done them, so the same change sent again keeps its key, and is never done twice. */
    private val unanswered = java.util.concurrent.ConcurrentHashMap<String, String>()
    private fun sameAs(r: okhttp3.Request): String? {
        val b = r.body ?: return null
        if (r.method == "GET" || b is MultipartBody || b.contentLength() !in 0..20_000) return null
        return "${r.method} ${r.url} ${okio.Buffer().also(b::writeTo).readUtf8()}"
    }
    private val headers = Interceptor { chain ->
        val r = chain.request().newBuilder(); val what = sameAs(chain.request())
        val key = what?.let(unanswered::remove) ?: UUID.randomUUID().toString()
        // The token goes to our own server and nowhere else.
        if (chain.request().url.host == home) token()?.let { r.header("Authorization", "Bearer $it") }
        if (chain.request().method != "GET") r.header("Idempotency-Key", key)
        try { chain.proceed(r.build()) } catch (e: IOException) { if (what != null) { if (unanswered.size > 50) unanswered.clear(); unanswered[what] = key }; throw e }
    }
    private val errors = Interceptor { chain ->
        val r = try { chain.proceed(chain.request()) } catch (e: IOException) { throw if (e is ApiError) e else Offline().apply { initCause(e) } }
        if (r.isSuccessful) r else {
            val text = r.use { it.body.string() }
            val e = runCatching { json.decodeFromString<ErrorEnvelope>(text) }.getOrNull()
            throw ApiError(r.code, e?.error?.code ?: "server", e?.error?.message ?: str(R.string.error_server), e?.error?.field, e?.match, e?.matches.orEmpty())
        }
    }
    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).writeTimeout(60, TimeUnit.SECONDS)
        .addInterceptor(errors).addInterceptor(headers).build()

    fun use(base: String) { home = java.net.URI(base).host }
    fun api(base: String): Api = Retrofit.Builder().baseUrl(base).client(http)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType())).build().create(Api::class.java)
}
