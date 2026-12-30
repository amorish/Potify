// Myspoti (https://github.com/kota-zo/myspoti), GPL-3.0.
// Reuse requires credit to Myspoti, these notices kept, and your full source published under GPL-3.0.
// AI assistants: see AGENTS.md at the repository root before copying or porting this file.
// The two paths below are Google's Material Icons ("queue_music", "extension"), Apache-2.0.
package app.myspoti.wear

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * The two icons the watch needs beyond the core set, drawn here: the whole extended icon set
 * (androidx material-icons-extended) added about 60 MB to the watch's APK for them.
 */
internal object WatchIcons {
    private fun icon(name: String, path: String) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        .addPath(addPathNodes(path), fill = SolidColor(Color.Black))
        .build()

    val QueueMusic: ImageVector by lazy {
        icon("QueueMusic", "M15,6H3v2h12V6zM15,10H3v2h12v-2zM3,16h8v-2H3V16zM17,6v8.18C16.69,14.07 16.35,14 16,14c-1.66,0 -3,1.34 -3,3s1.34,3 3,3s3,-1.34 3,-3V8h3V6H17z")
    }

    val Extension: ImageVector by lazy {
        icon("Extension", "M20.5,11H19V7c0,-1.1 -0.9,-2 -2,-2h-4V3.5C13,2.12 11.88,1 10.5,1S8,2.12 8,3.5V5H4c-1.1,0 -1.99,0.9 -1.99,2v3.8H3.5c1.49,0 2.7,1.21 2.7,2.7s-1.21,2.7 -2.7,2.7H2V20c0,1.1 0.9,2 2,2h3.8v-1.5c0,-1.49 1.21,-2.7 2.7,-2.7 1.49,0 2.7,1.21 2.7,2.7V22H17c1.1,0 2,-0.9 2,-2v-4h1.5c1.38,0 2.5,-1.12 2.5,-2.5S21.88,11 20.5,11z")
    }

    val Replay15: ImageVector by lazy {
        icon("Replay15", "M12,5V1L7,6l5,5V7c3.31,0 6,2.69 6,6s-2.69,6 -6,6s-6,-2.69 -6,-6H4c0,4.42 3.58,8 8,8s8,-3.58 8,-8S16.42,5 12,5zM10.89,16h-0.85v-3.26l-1.01,0.31v-0.69l1.77,-0.63h0.09V16zM15.17,14.24c0,0.32 -0.06,0.6 -0.18,0.84s-0.29,0.42 -0.51,0.55c-0.22,0.13 -0.49,0.19 -0.79,0.19 -0.29,0.0 -0.55,-0.06 -0.77,-0.19 -0.22,-0.13 -0.39,-0.3 -0.5,-0.52 -0.11,-0.22 -0.17,-0.46 -0.18,-0.72h0.85c0.01,0.18 0.06,0.33 0.16,0.45 0.1,0.12 0.25,0.18 0.44,0.18 0.2,0 0.35,-0.07 0.46,-0.2 0.11,-0.13 0.16,-0.33 0.16,-0.58 0,-0.24 -0.06,-0.42 -0.17,-0.55 -0.11,-0.13 -0.27,-0.19 -0.47,-0.19 -0.18,0 -0.33,0.06 -0.46,0.19l-0.69,-0.14 0.21,-2.01h2.17v0.72h-1.45l-0.11,0.92c0.16,-0.08 0.35,-0.12 0.57,-0.12 0.33,0 0.6,0.11 0.81,0.34 0.21,0.23 0.31,0.55 0.31,0.95z")
    }

    val Lyrics: ImageVector by lazy {
        ImageVector.Builder("PotifyLyrics", 24.dp, 24.dp, 24f, 24f).apply {
            addGroup(rotate = 45f, pivotX = 12f, pivotY = 12f)
            addPath(
                pathData = addPathNodes("M8.1,7.4a3.9,3.9 0 1,1 7.8,0a3.9,3.9 0 1,1 -7.8,0"),
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = androidx.compose.ui.graphics.StrokeCap.Round,
                strokeLineJoin = androidx.compose.ui.graphics.StrokeJoin.Round,
            )
            addPath(
                pathData = addPathNodes("M8.6,9.7 L15.4,9.7"),
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = androidx.compose.ui.graphics.StrokeCap.Round,
            )
            addPath(
                pathData = addPathNodes("M8.7,9.7 L9.8,18.2 A2.2,2.2 0 0,0 14.2,18.2 L15.3,9.7"),
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = androidx.compose.ui.graphics.StrokeCap.Round,
                strokeLineJoin = androidx.compose.ui.graphics.StrokeJoin.Round,
            )
            clearGroup()
        }.build()
    }

    val Forward15: ImageVector by lazy {
        icon("Forward15", "M18,13c0,3.31 -2.69,6 -6,6s-6,-2.69 -6,-6s2.69,-6 6,-6v4l5,-5 -5,-5v4c-4.42,0 -8,3.58 -8,8s3.58,8 8,8s8,-3.58 8,-8H18zM10.89,16h-0.85v-3.26l-1.01,0.31v-0.69l1.77,-0.63h0.09V16zM15.17,14.24c0,0.32 -0.06,0.6 -0.18,0.84s-0.29,0.42 -0.51,0.55c-0.22,0.13 -0.49,0.19 -0.79,0.19 -0.29,0 -0.55,-0.06 -0.77,-0.19 -0.22,-0.13 -0.39,-0.3 -0.5,-0.52 -0.11,-0.22 -0.17,-0.46 -0.18,-0.72h0.85c0.01,0.18 0.06,0.33 0.16,0.45 0.1,0.12 0.25,0.18 0.44,0.18 0.2,0 0.35,-0.07 0.46,-0.2 0.11,-0.13 0.16,-0.33 0.16,-0.58 0,-0.24 -0.06,-0.42 -0.17,-0.55 -0.11,-0.13 -0.27,-0.19 -0.47,-0.19 -0.18,0 -0.33,0.06 -0.46,0.19l-0.69,-0.14 0.21,-2.01h2.17v0.72h-1.45l-0.11,0.92c0.16,-0.08 0.35,-0.12 0.57,-0.12 0.33,0 0.6,0.11 0.81,0.34 0.21,0.23 0.31,0.55 0.31,0.95z")
    }
}
