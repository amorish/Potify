/* SPDX-License-Identifier: GPL-3.0-only */
package com.music.spotui.util

import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryHandoffTest {
    @Test
    fun verifyPackageIdsAndFallbackUrls() {
        assertEquals("com.overdrive.mobile.android.libby", LibraryHandoff.LIBBY_PACKAGE)
        assertEquals("com.hoopladigital.android", LibraryHandoff.HOOPLA_PACKAGE)
        assertEquals("https://libbyapp.com/", LibraryHandoff.LIBBY_FALLBACK_URL)
        assertEquals("https://www.hoopladigital.com/", LibraryHandoff.HOOPLA_FALLBACK_URL)
    }
}
