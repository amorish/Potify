package app.myspoti.spotify

import app.myspoti.spotify.gql.Gql
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.io.IOException

class PartialSearchTest {
    private fun search(fail: (String) -> Boolean) = SpotifySearch(object : Gql {
        override suspend fun query(name: String, variables: JsonObject) = if (fail(name)) throw IOException(name) else Json.parseToJsonElement("""{"data":{"searchV2":{"artists":{"items":[{"data":{"uri":"spotify:artist:A","profile":{"name":"A"}}}]}}}}""")
    })

    @Test fun keepsArtistsWhenPlaylistsFail() = runBlocking {
        assertEquals("spotify:artist:A", search { it == "searchPlaylists" }.all("a", 10).artists.items.single().uri)
    }

    @Test fun totalFailureRemainsAnError() {
        assertThrows(IOException::class.java) { runBlocking { search { true }.all("a", 10) } }
    }

    @Test fun parsesWebApiAudiobookSearchPayloadWithPaginationAndFallback() = runBlocking {
        val raw = Json.parseToJsonElement(
            """
            {
              "audiobooks": {
                "offset": 0,
                "limit": 20,
                "total": 45,
                "next": "https://api.spotify.com/v1/search?offset=20&limit=20&query=dune&type=audiobook",
                "items": [
                  {
                    "id": "ab1",
                    "uri": "spotify:audiobook:ab1",
                    "name": "Dune",
                    "description": "Desert planet epic",
                    "total_chapters": 32,
                    "authors": [{"name": "Frank Herbert"}],
                    "narrators": [{"name": "Scott Brick"}],
                    "images": [{"url": "https://i.scdn.co/image/dune", "width": 640, "height": 640}]
                  }
                ]
              }
            }
            """.trimIndent()
        )
        val page = parseWebApiAudiobooksPage(raw, fallbackOffset = 0, fallbackLimit = 20)!!
        assertEquals(1, page.items.size)
        assertEquals(45, page.total)
        assertEquals(1, page.nextOffset)
        val card = page.items.single()
        assertEquals("spotify:audiobook:ab1", card.uri)
        assertEquals(app.myspoti.api.MediaKind.AUDIOBOOK, card.kind)
        assertEquals("Frank Herbert", card.subtitle)
        assertEquals(listOf("Frank Herbert"), card.authors)
        assertEquals(listOf("Scott Brick"), card.narrators)
        assertEquals(32, card.trackCount)

        // When http is null, SpotifySearch.audiobooks falls back cleanly to GQL searchAudiobooks
        val gqlFallback = SpotifySearch(object : Gql {
            override suspend fun query(name: String, variables: JsonObject): kotlinx.serialization.json.JsonElement {
                assertEquals("searchAudiobooks", name)
                return Json.parseToJsonElement(
                    """{"data":{"searchV2":{"audiobooks":{"items":[{"data":{"__typename":"Audiobook","uri":"spotify:audiobook:gql1","name":"Dune Messiah","authorsV2":[{"name":"Frank Herbert"}],"coverArt":{"sources":[]}}}]}}}}"""
                )
            }
        }).audiobooks("dune", offset = 0, limit = 20)
        assertEquals("Dune Messiah", gqlFallback.items.single().title)
    }
}
