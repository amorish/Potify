/* SPDX-License-Identifier: GPL-3.0-only */
package com.music.spotui.util

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

object LibraryHandoff {
    const val LIBBY_PACKAGE = "com.overdrive.mobile.android.libby"
    const val HOOPLA_PACKAGE = "com.hoopladigital.android"
    const val LIBBY_FALLBACK_URL = "https://libbyapp.com/"
    const val HOOPLA_FALLBACK_URL = "https://www.hoopladigital.com/"

    fun openLibby(
        context: Context,
        clipboard: Clipboard,
        coroutineScope: CoroutineScope,
        title: String,
        author: String,
    ) {
        copyAndOpen(
            context = context,
            clipboard = clipboard,
            coroutineScope = coroutineScope,
            title = title,
            author = author,
            packageName = LIBBY_PACKAGE,
            fallbackUrl = LIBBY_FALLBACK_URL,
            appName = "Libby",
        )
    }

    fun openHoopla(
        context: Context,
        clipboard: Clipboard,
        coroutineScope: CoroutineScope,
        title: String,
        author: String,
    ) {
        copyAndOpen(
            context = context,
            clipboard = clipboard,
            coroutineScope = coroutineScope,
            title = title,
            author = author,
            packageName = HOOPLA_PACKAGE,
            fallbackUrl = HOOPLA_FALLBACK_URL,
            appName = "Hoopla",
        )
    }

    private fun copyAndOpen(
        context: Context,
        clipboard: Clipboard,
        coroutineScope: CoroutineScope,
        title: String,
        author: String,
        packageName: String,
        fallbackUrl: String,
        appName: String,
    ) {
        val query = "$title $author".trim()
        coroutineScope.launch {
            runCatching {
                clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Audiobook Search", query)))
            }
        }
        Toast.makeText(context, "Copied — paste in $appName", Toast.LENGTH_SHORT).show()

        val pm = context.packageManager
        val launchIntent = pm.getLaunchIntentForPackage(packageName)
        if (launchIntent != null) {
            runCatching {
                context.startActivity(launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        } else {
            runCatching {
                CustomTabsIntent.Builder().build()
                    .launchUrl(context, Uri.parse(fallbackUrl))
            }
        }
    }
}
