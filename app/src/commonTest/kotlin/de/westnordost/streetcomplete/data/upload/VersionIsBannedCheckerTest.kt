package de.westnordost.streetcomplete.data.upload

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

class VersionIsBannedCheckerTest {
    private val banList = """
        StreetComplete 0.1
        StreetComplete 8.0	This version does not correctly determine in which country you are, necessary to tag certain answers correctly.
    """.trimIndent()
    private val httpClient = HttpClient(MockEngine { respond(banList, HttpStatusCode.OK) })

    @Test fun `banned version `() = runBlocking {
        assertEquals(
            BannedInfo.IsBanned(null),
            VersionIsBannedChecker(httpClient, URL, "StreetComplete 0.1").get(),
        )
    }

    @Test fun `not banned version `() = runBlocking {
        assertEquals(
            BannedInfo.IsNotBanned,
            VersionIsBannedChecker(httpClient, URL, "StreetComplete 3.0").get(),
        )
    }

    @Test fun `banned version with reason`() = runBlocking {
        assertEquals(
            BannedInfo.IsBanned("This version does not correctly determine in which country you are, necessary to tag certain answers correctly."),
            VersionIsBannedChecker(httpClient, URL, "StreetComplete 8.0").get(),
        )
    }
}

private const val URL = "https://streetcomplete.app/banned_versions.txt"