/*
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.music.spotui.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YtMusicArtistClientTest {

    @Test fun parseDurationMsHandlesMinutesAndHours() {
        assertEquals(225_000L, YtMusicArtistClient.parseDurationMs("3:45"))
        assertEquals(3_723_000L, YtMusicArtistClient.parseDurationMs("1:02:03"))
        assertEquals(185_000L, YtMusicArtistClient.parseDurationMs("Video • Artist • 3:05"))
        assertEquals(0L, YtMusicArtistClient.parseDurationMs("42M views"))
    }

    @Test fun pickBestArtistPrefersExactAndNormalizedMatch() {
        val candidates = listOf(
            YouTubeArtistRef("UCother1111111111111111", "The Weeknd Cover Band"),
            YouTubeArtistRef("UCweeknd11111111111111", "The Weeknd"),
            YouTubeArtistRef("UCother2222222222222222", "Weeknd Tribute"),
        )
        val picked = YtMusicArtistClient.pickBestArtist("the weeknd", candidates)
        assertEquals("UCweeknd11111111111111", picked?.browseId)

        val accented = listOf(
            YouTubeArtistRef("UCother", "Beyoncé Tribute"),
            YouTubeArtistRef("UCbey", "Beyoncé"),
        )
        assertEquals("UCbey", YtMusicArtistClient.pickBestArtist("Beyonce", accented)?.browseId)
    }

    @Test fun parseArtistSearchExtractsChannelBrowseIds() {
        val json = """
            {
              "contents": {
                "tabbedSearchResultsRenderer": {
                  "tabs": [{
                    "tabRenderer": {
                      "content": {
                        "sectionListRenderer": {
                          "contents": [{
                            "musicShelfRenderer": {
                              "contents": [
                                {
                                  "musicResponsiveListItemRenderer": {
                                    "navigationEndpoint": {
                                      "browseEndpoint": { "browseId": "UC0C-w0YjGpqDXGB8IHb662A" }
                                    },
                                    "flexColumns": [{
                                      "musicResponsiveListItemFlexColumnRenderer": {
                                        "text": { "runs": [{ "text": "Ed Sheeran" }] }
                                      }
                                    }],
                                    "thumbnail": {
                                      "musicThumbnailRenderer": {
                                        "thumbnail": {
                                          "thumbnails": [{ "url": "https://lh3.googleusercontent.com/a1" }]
                                        }
                                      }
                                    }
                                  }
                                },
                                {
                                  "musicResponsiveListItemRenderer": {
                                    "navigationEndpoint": {
                                      "browseEndpoint": { "browseId": "PLignoredNotArtist" }
                                    },
                                    "flexColumns": [{
                                      "musicResponsiveListItemFlexColumnRenderer": {
                                        "text": { "runs": [{ "text": "Some Playlist" }] }
                                      }
                                    }]
                                  }
                                }
                              ]
                            }
                          }]
                        }
                      }
                    }
                  }]
                }
              }
            }
        """.trimIndent()

        val artists = YtMusicArtistClient.parseArtistSearch(json)
        assertEquals(1, artists.size)
        assertEquals("UC0C-w0YjGpqDXGB8IHb662A", artists[0].browseId)
        assertEquals("Ed Sheeran", artists[0].name)
        assertEquals("https://lh3.googleusercontent.com/a1", artists[0].thumbnailUrl)
    }

    @Test fun parseArtistBrowseExtractsRadioPlaylistTopSongsAndVideosShelf() {
        val json = """
            {
              "header": {
                "musicImmersiveHeaderRenderer": {
                  "title": { "runs": [{ "text": "Daft Punk" }] },
                  "startRadioButton": {
                    "buttonRenderer": {
                      "navigationEndpoint": {
                        "watchEndpoint": {
                          "videoId": "FGBhQbmPwH8",
                          "playlistId": "RDEM_DaftPunkRadio123"
                        }
                      }
                    }
                  },
                  "thumbnail": {
                    "musicThumbnailRenderer": {
                      "thumbnail": {
                        "thumbnails": [{ "url": "https://lh3.googleusercontent.com/dp" }]
                      }
                    }
                  }
                }
              },
              "contents": {
                "singleColumnBrowseResultsRenderer": {
                  "tabs": [{
                    "tabRenderer": {
                      "content": {
                        "sectionListRenderer": {
                          "contents": [
                            {
                              "musicShelfRenderer": {
                                "title": { "runs": [{ "text": "Songs" }] },
                                "contents": [
                                  {
                                    "musicResponsiveListItemRenderer": {
                                      "playlistItemData": { "videoId": "FGBhQbmPwH8" },
                                      "flexColumns": [
                                        {
                                          "musicResponsiveListItemFlexColumnRenderer": {
                                            "text": { "runs": [{ "text": "One More Time" }] }
                                          }
                                        },
                                        {
                                          "musicResponsiveListItemFlexColumnRenderer": {
                                            "text": {
                                              "runs": [
                                                { "text": "Daft Punk", "navigationEndpoint": { "browseEndpoint": { "browseId": "UC_dp1" } } },
                                                { "text": " • " },
                                                { "text": "Discovery", "navigationEndpoint": { "browseEndpoint": { "browseId": "MPREb_disc" } } }
                                              ]
                                            }
                                          }
                                        }
                                      ]
                                    }
                                  }
                                ]
                              }
                            },
                            {
                              "musicCarouselShelfRenderer": {
                                "header": {
                                  "musicCarouselShelfBasicHeaderRenderer": {
                                    "title": { "runs": [{ "text": "Videos" }] },
                                    "moreContentButton": {
                                      "buttonRenderer": {
                                        "navigationEndpoint": {
                                          "browseEndpoint": {
                                            "browseId": "VLPL_videos_browse",
                                            "params": "ggMPOg"
                                          }
                                        }
                                      }
                                    }
                                  }
                                },
                                "contents": [
                                  {
                                    "musicTwoRowItemRenderer": {
                                      "title": { "runs": [{ "text": "Around the World (Official Video)" }] },
                                      "subtitle": {
                                        "runs": [
                                          { "text": "Daft Punk", "navigationEndpoint": { "browseEndpoint": { "browseId": "UC_dp1" } } },
                                          { "text": " • 4:01" }
                                        ]
                                      },
                                      "navigationEndpoint": {
                                        "watchEndpoint": {
                                          "videoId": "K0HSD_i2DvA",
                                          "watchEndpointMusicSupportedConfigs": {
                                            "watchEndpointMusicConfig": {
                                              "musicVideoType": "MUSIC_VIDEO_TYPE_OMV"
                                            }
                                          }
                                        }
                                      },
                                      "thumbnailRenderer": {
                                        "musicThumbnailRenderer": {
                                          "thumbnail": {
                                            "thumbnails": [{ "url": "https://i.ytimg.com/vi/K0HSD_i2DvA/hqdefault.jpg" }]
                                          }
                                        }
                                      }
                                    }
                                  }
                                ]
                              }
                            }
                          ]
                        }
                      }
                    }
                  }]
                }
              }
            }
        """.trimIndent()

        val parsed = YtMusicArtistClient.parseArtistBrowse(json, "UC_dp1", "Fallback")
        assertNotNull(parsed)
        assertEquals("Daft Punk", parsed!!.name)
        assertEquals("RDEM_DaftPunkRadio123", parsed.radioPlaylistId)
        assertEquals("VLPL_videos_browse", parsed.videosBrowseId)
        assertEquals("ggMPOg", parsed.videosBrowseParams)
        assertEquals(1, parsed.topSongs.size)
        assertEquals("FGBhQbmPwH8", parsed.topSongs[0].videoId)
        assertEquals("Discovery", parsed.topSongs[0].album)
        assertFalse(parsed.topSongs[0].isVideo)
        assertEquals(1, parsed.inlineVideos.size)
        assertEquals("K0HSD_i2DvA", parsed.inlineVideos[0].videoId)
        assertEquals(241_000L, parsed.inlineVideos[0].durationMs)
        assertTrue(parsed.inlineVideos[0].isVideo)
    }

    @Test fun parseNextPanelExtractsStationTracks() {
        val json = """
            {
              "contents": {
                "singleColumnMusicWatchNextResultsRenderer": {
                  "tabbedRenderer": {
                    "watchNextTabbedResultsRenderer": {
                      "tabs": [{
                        "tabRenderer": {
                          "content": {
                            "musicQueueRenderer": {
                              "content": {
                                "playlistPanelRenderer": {
                                  "contents": [
                                    {
                                      "playlistPanelVideoRenderer": {
                                        "videoId": "5NV6Rdv1a3I",
                                        "title": { "runs": [{ "text": "Get Lucky" }] },
                                        "lengthText": { "runs": [{ "text": "4:08" }] },
                                        "longBylineText": {
                                          "runs": [
                                            { "text": "Daft Punk", "navigationEndpoint": { "browseEndpoint": { "browseId": "UC_dp1" } } },
                                            { "text": " • " },
                                            { "text": "Random Access Memories", "navigationEndpoint": { "browseEndpoint": { "browseId": "MPREb_ram" } } }
                                          ]
                                        },
                                        "thumbnail": {
                                          "thumbnails": [{ "url": "https://lh3.googleusercontent.com/gl" }]
                                        }
                                      }
                                    },
                                    {
                                      "playlistPanelVideoRenderer": {
                                        "videoId": "bad",
                                        "title": { "runs": [{ "text": "Invalid" }] }
                                      }
                                    }
                                  ]
                                }
                              }
                            }
                          }
                        }
                      }]
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val items = YtMusicArtistClient.parseNextPanel(json)
        assertEquals(1, items.size)
        assertEquals("5NV6Rdv1a3I", items[0].videoId)
        assertEquals("Get Lucky", items[0].title)
        assertEquals("Daft Punk", items[0].artist)
        assertEquals("Random Access Memories", items[0].album)
        assertEquals(248_000L, items[0].durationMs)
    }

    @Test fun parseVideosBrowseHandlesGridItems() {
        val json = """
            {
              "contents": {
                "singleColumnBrowseResultsRenderer": {
                  "tabs": [{
                    "tabRenderer": {
                      "content": {
                        "sectionListRenderer": {
                          "contents": [{
                            "gridRenderer": {
                              "items": [{
                                "musicTwoRowItemRenderer": {
                                  "title": { "runs": [{ "text": "Instant Crush (Video)" }] },
                                  "subtitle": { "runs": [{ "text": "1.2B views" }] },
                                  "navigationEndpoint": {
                                    "watchEndpoint": { "videoId": "a5uQMwRMHcs" }
                                  },
                                  "thumbnailRenderer": {
                                    "musicThumbnailRenderer": {
                                      "thumbnail": {
                                        "thumbnails": [{ "url": "https://i.ytimg.com/vi/a5uQMwRMHcs/hqdefault.jpg" }]
                                      }
                                    }
                                  }
                                }
                              }]
                            }
                          }]
                        }
                      }
                    }
                  }]
                }
              }
            }
        """.trimIndent()

        val videos = YtMusicArtistClient.parseVideosBrowse(json, "Daft Punk")
        assertEquals(1, videos.size)
        assertEquals("a5uQMwRMHcs", videos[0].videoId)
        assertEquals("Daft Punk", videos[0].artist)
        assertTrue(videos[0].isVideo)
    }

    @Test fun parseVideoSearchExtractsSongsWhenIsVideoFalse() {
        val json = """
            {
              "contents": {
                "tabbedSearchResultsRenderer": {
                  "tabs": [{
                    "tabRenderer": {
                      "content": {
                        "sectionListRenderer": {
                          "contents": [{
                            "musicShelfRenderer": {
                              "contents": [{
                                "musicResponsiveListItemRenderer": {
                                  "playlistItemData": { "videoId": "5NV6Rdv1a3I" },
                                  "flexColumns": [
                                    {
                                      "musicResponsiveListItemFlexColumnRenderer": {
                                        "text": { "runs": [{ "text": "Get Lucky" }] }
                                      }
                                    },
                                    {
                                      "musicResponsiveListItemFlexColumnRenderer": {
                                        "text": {
                                          "runs": [
                                            { "text": "Song" },
                                            { "text": " • " },
                                            { "text": "Daft Punk", "navigationEndpoint": { "browseEndpoint": { "browseId": "UC_dp1" } } },
                                            { "text": " • " },
                                            { "text": "Random Access Memories", "navigationEndpoint": { "browseEndpoint": { "browseId": "MPREb_ram" } } },
                                            { "text": " • 4:08" }
                                          ]
                                        }
                                      }
                                    }
                                  ],
                                  "thumbnail": {
                                    "musicThumbnailRenderer": {
                                      "thumbnail": {
                                        "thumbnails": [{ "url": "https://lh3.googleusercontent.com/gl" }]
                                      }
                                    }
                                  }
                                }
                              }]
                            }
                          }]
                        }
                      }
                    }
                  }]
                }
              }
            }
        """.trimIndent()

        val songs = YtMusicArtistClient.parseVideoSearch(json, isVideoResult = false)
        assertEquals(1, songs.size)
        assertEquals("5NV6Rdv1a3I", songs[0].videoId)
        assertEquals("Get Lucky", songs[0].title)
        assertEquals("Daft Punk", songs[0].artist)
        assertEquals("UC_dp1", songs[0].artistBrowseId)
        assertEquals("Random Access Memories", songs[0].album)
        assertEquals(248_000L, songs[0].durationMs)
        assertFalse(songs[0].isVideo)
    }

    @Test fun invalidJsonReturnsNullOrEmpty() {
        assertTrue(YtMusicArtistClient.parseArtistSearch("not-json").isEmpty())
        assertTrue(YtMusicArtistClient.parseVideoSearch("{").isEmpty())
        assertTrue(YtMusicArtistClient.parseNextPanel("").isEmpty())
        assertNull(YtMusicArtistClient.parseArtistBrowse("{bad", "UC1", "Name"))
    }

    @Test fun buildNextRequestBodyIncludesMusicConfigAndContinuation() {
        val seedBody = YtMusicArtistClient.buildNextRequestBody(
            playlistId = "RDAMVM5NV6Rdv1a3I",
            seedVideoId = "5NV6Rdv1a3I",
        )
        assertEquals("RDAMVM5NV6Rdv1a3I", seedBody.getString("playlistId"))
        assertEquals("5NV6Rdv1a3I", seedBody.getString("videoId"))
        assertTrue(seedBody.getBoolean("isAudioOnly"))
        assertFalse(seedBody.has("continuation"))
        val musicConfig = seedBody
            .getJSONObject("watchEndpointMusicSupportedConfigs")
            .getJSONObject("watchEndpointMusicConfig")
        assertEquals("MUSIC_VIDEO_TYPE_ATV", musicConfig.getString("musicVideoType"))
        assertTrue(musicConfig.getBoolean("hasPersistentPlaylistPanel"))

        val contBody = YtMusicArtistClient.buildNextRequestBody(
            playlistId = "RDAMVM5NV6Rdv1a3I",
            seedVideoId = "5NV6Rdv1a3I",
            continuation = "tok_next_page_123",
        )
        assertEquals("tok_next_page_123", contBody.getString("continuation"))
        assertEquals("RDAMVM5NV6Rdv1a3I", contBody.getString("playlistId"))
        assertFalse(contBody.has("videoId"))
    }

    @Test fun parseNextPanelPageExtractsContinuationFromRadioAndCommandFormats() {
        val radioContinuationJson = """
            {
              "contents": {
                "singleColumnMusicWatchNextResultsRenderer": {
                  "tabbedRenderer": {
                    "watchNextTabbedResultsRenderer": {
                      "tabs": [{
                        "tabRenderer": {
                          "content": {
                            "musicQueueRenderer": {
                              "content": {
                                "playlistPanelRenderer": {
                                  "playlistId": "RDAMVM5NV6Rdv1a3I",
                                  "contents": [
                                    {
                                      "playlistPanelVideoRenderer": {
                                        "videoId": "5NV6Rdv1a3I",
                                        "title": { "runs": [{ "text": "Get Lucky" }] },
                                        "lengthText": { "runs": [{ "text": "4:08" }] }
                                      }
                                    }
                                  ],
                                  "continuations": [
                                    {
                                      "nextRadioContinuationData": {
                                        "continuation": "radio_tok_abc"
                                      }
                                    }
                                  ]
                                }
                              }
                            }
                          }
                        }
                      }]
                    }
                  }
                }
              }
            }
        """.trimIndent()
        val radioPage = YtMusicArtistClient.parseNextPanelPage(radioContinuationJson)
        assertEquals(1, radioPage.tracks.size)
        assertEquals("RDAMVM5NV6Rdv1a3I", radioPage.playlistId)
        assertEquals("radio_tok_abc", radioPage.continuationToken)

        val commandContinuationJson = """
            {
              "continuationContents": {
                "playlistPanelContinuation": {
                  "playlistId": "RDAMVM5NV6Rdv1a3I",
                  "contents": [
                    {
                      "playlistPanelVideoRenderer": {
                        "videoId": "FGBhQbmPwH8",
                        "title": { "runs": [{ "text": "One More Time" }] },
                        "lengthText": { "runs": [{ "text": "5:20" }] }
                      }
                    },
                    {
                      "continuationItemRenderer": {
                        "continuationEndpoint": {
                          "continuationCommand": {
                            "token": "cmd_tok_xyz"
                          }
                        }
                      }
                    }
                  ]
                }
              }
            }
        """.trimIndent()
        val cmdPage = YtMusicArtistClient.parseNextPanelPage(commandContinuationJson)
        assertEquals(1, cmdPage.tracks.size)
        assertEquals("FGBhQbmPwH8", cmdPage.tracks[0].videoId)
        assertEquals("cmd_tok_xyz", cmdPage.continuationToken)
    }
}
