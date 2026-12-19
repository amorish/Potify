package com.music.spotui.ui.screens

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.myspoti.engine.R
import com.music.spotui.data.preferences.AndroidAutoPrefs
import com.music.spotui.ui.theme.AppAccent
import com.music.spotui.ui.theme.AppMuted

/**
 * Settings > Android Auto:
 * Configures the 4th root tab override (defaulting to `Offline`) and Quick Picks composition.
 */
@Composable
internal fun SettingsAndroidAutoPage() {
    val ctx = LocalContext.current
    val carConnected by AndroidAutoPrefs.carConnected.collectAsState()
    val currentTab = AndroidAutoPrefs.fourthTab

    Text(
        text = stringResource(
            if (carConnected) R.string.aa_settings_connected else R.string.aa_settings_disconnected,
        ),
        color = if (carConnected) AppAccent else AppMuted,
        fontSize = 13.sp,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
    )

    Section(R.string.aa_settings_fourth_tab)
    SettingsCard {
        val options = listOf(
            AndroidAutoPrefs.FourthTab.OFFLINE to R.string.aa_tab_offline,
            AndroidAutoPrefs.FourthTab.RADIO to R.string.aa_tab_radio,
            AndroidAutoPrefs.FourthTab.AUDIOBOOKS to R.string.aa_tab_audiobooks,
            AndroidAutoPrefs.FourthTab.PODCASTS to R.string.aa_tab_podcasts,
        )
        options.forEachIndexed { idx, (tab, titleRes) ->
            OptionRow(
                label = stringResource(titleRes),
                detail = if (tab == AndroidAutoPrefs.FourthTab.OFFLINE) {
                    stringResource(R.string.aa_settings_fourth_tab_detail)
                } else "",
                checked = currentTab == tab,
                onChecked = { AndroidAutoPrefs.setFourthTab(ctx, tab) },
            )
            if (idx < options.lastIndex) SettingsCardDivider()
        }
    }

    Section(R.string.aa_tab_quick_picks)
    SettingsCard {
        OptionRow(
            label = stringResource(R.string.aa_qp_radio_title),
            detail = stringResource(R.string.aa_qp_radio_detail),
            checked = AndroidAutoPrefs.includeRadioInQuickPicks,
            onChecked = { AndroidAutoPrefs.setIncludeRadioInQuickPicks(ctx, it) },
        )
        SettingsCardDivider()
        OptionRow(
            label = stringResource(R.string.aa_qp_books_title),
            detail = stringResource(R.string.aa_qp_books_detail),
            checked = AndroidAutoPrefs.includeAudiobooksInQuickPicks,
            onChecked = { AndroidAutoPrefs.setIncludeAudiobooksInQuickPicks(ctx, it) },
        )
    }
}
