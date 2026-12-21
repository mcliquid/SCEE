package de.westnordost.streetcomplete.phototagfake

import android.app.Activity
import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import android.util.Log
import de.westnordost.streetcomplete.Prefs
import de.westnordost.streetcomplete.data.poi_photo_ai.OpenRouterKeyCheck
import de.westnordost.streetcomplete.data.poi_photo_ai.OpenRouterPhotoTagClient
import de.westnordost.streetcomplete.data.preferences.OpenRouterApiKeyStore
import de.westnordost.streetcomplete.data.preferences.Preferences
import org.koin.android.ext.android.getKoin
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.plugins.HttpTimeout
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.delay
import org.json.JSONObject
import org.koin.core.context.loadKoinModules
import org.koin.core.qualifier.named
import org.koin.dsl.module
import java.io.File

/**
 * Test only, part of the build type `photoTagFake`, never of release builds.
 * Replaces the OpenRouter HTTP client with a [MockEngine]: no request can leave the device.
 *
 * Controlled by files in the app's internal `files/phototag/` (adb push to /data/local/tmp, then `run-as` cp):
 * - `scenario.txt`: first line = scenario, optional second line `delay=<seconds>` (default 3)
 * - `<scenario>.json`: model answer (content of the chat message), e.g. the files in .ai/audits/gh78-ux/testdata
 * - scenario `error500`: HTTP 500
 * Writes `log.txt` (one line per request) and `sent-NN.jpg` (the image the app sent) to the same folder.
 * The fake never throws: an unexpected request is answered with HTTP 404 and logged.
 */
private const val FAKE_OPENROUTER_KEY = "sk-or-v1-fake-0000"

/** Emulator setup: avoid adb-keyboard limits; production builds ignore this file. */
private fun seedPhotoTagFakePrefs(activity: Activity) {
    try {
        val koin = activity.getKoin()
        val prefs = koin.get<Preferences>()
        prefs.putBoolean(Prefs.POI_PHOTO_AI_ENABLED, true)
        prefs.putBoolean(Prefs.POI_PHOTO_AI_DISCLOSURE_ACCEPTED, true)
        prefs.putBoolean(Prefs.POI_PHOTO_AI_DISCLOSURE_V2_ACCEPTED, true)
        prefs.putBoolean(Prefs.EXPERT_MODE, true)
        koin.get<OpenRouterApiKeyStore>().set(FAKE_OPENROUTER_KEY)
    } catch (e: Exception) {
        Log.w(TAG, "pref seed skipped", e)
    }
}

class PhotoTagFakeInstaller : ContentProvider() {
    override fun onCreate(): Boolean {
        val app = context!!.applicationContext as Application
        val dir = File(app.filesDir, "phototag").apply { mkdirs() }
        // Koin is started in Application.onCreate, which runs after this. Override before the first screen.
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            var installed = false
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                if (installed) return
                installed = true
                val http = fakeHttpClient(dir)
                loadKoinModules(module {
                    single(named("openRouterHttp")) { http }
                    single { OpenRouterPhotoTagClient(http) }
                    single { OpenRouterKeyCheck(http) }
                })
                seedPhotoTagFakePrefs(activity)
                Log.i(TAG, "fake OpenRouter client installed, control dir $dir")
            }
            override fun onActivityStarted(activity: Activity) {}
            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
        return true
    }

    override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?) = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
}

private const val TAG = "PhotoTagFake"
private val json = headersOf(HttpHeaders.ContentType, "application/json")

private fun fakeHttpClient(dir: File) = HttpClient(MockEngine { request ->
    val log = File(dir, "log.txt")
    fun note(line: String) {
        runCatching { log.appendText("${System.currentTimeMillis()} $line\n") }
        Log.i(TAG, line)
    }
    when {
        request.url.host != "openrouter.ai" -> {
            note("UNEXPECTED ${request.method.value} ${request.url}")
            respond("", HttpStatusCode.NotFound)
        }
        request.method == HttpMethod.Get && request.url.encodedPath.endsWith("/auth/key") -> {
            note("KEYCHECK")
            respond("""{"data":{"label":"fake"}}""", HttpStatusCode.OK, json)
        }
        request.method == HttpMethod.Post && request.url.encodedPath.endsWith("/chat/completions") -> {
            val lines = File(dir, "scenario.txt").takeIf { it.exists() }?.readLines().orEmpty()
            val scenario = lines.firstOrNull()?.trim().orEmpty().ifEmpty { "shop" }
            val delaySeconds = lines.drop(1).firstOrNull { it.trim().startsWith("delay=") }
                ?.trim()?.removePrefix("delay=")?.toLongOrNull() ?: 3
            val n = (dir.listFiles()?.count { it.name.startsWith("sent-") } ?: 0) + 1
            val body = request.body.toByteArray().decodeToString()
            runCatching {
                val image = Regex("base64,([A-Za-z0-9+/=]+)").find(body)?.groupValues?.get(1)
                if (image != null) File(dir, "sent-%02d.jpg".format(n)).writeBytes(Base64.decode(image, Base64.DEFAULT))
            }
            note("ANALYZE #$n scenario=$scenario delay=${delaySeconds}s")
            delay(delaySeconds * 1000)
            val answer = File(dir, "$scenario.json")
            if (scenario == "error500" || !answer.exists()) {
                note(if (answer.exists() || scenario == "error500") "ERROR500 #$n" else "ERROR500 #$n (no file $scenario.json)")
                respond("""{"error":{"message":"fake failure"}}""", HttpStatusCode.InternalServerError, json)
            } else {
                note("ANSWERED #$n")
                val content = JSONObject.quote(answer.readText())
                respond(
                    """{"id":"fake-$n","choices":[{"finish_reason":"stop","message":{"role":"assistant","content":$content}}]}""",
                    HttpStatusCode.OK, json,
                )
            }
        }
        else -> {
            note("UNEXPECTED ${request.method.value} ${request.url}")
            respond("", HttpStatusCode.NotFound)
        }
    }
}) {
    followRedirects = false
    install(HttpTimeout) {
        requestTimeoutMillis = 60_000
        connectTimeoutMillis = 30_000
        socketTimeoutMillis = 60_000
    }
}
