package com.music.spotui.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.myspoti.engine.R
import com.music.spotui.data.preferences.SponsorBlockPref

/** The Podcasts group of the settings: SponsorBlock and the parts it skips (see [com.music.spotui.podcast.SponsorSkip]). */
@Composable
internal fun SponsorBlockSettings() {
    val ctx = LocalContext.current
    Section(R.string.settings_section_podcasts)
    SettingsCard {
        OptionRow(
            label = stringResource(R.string.sponsorblock_title),
            detail = stringResource(R.string.sponsorblock_detail),
            checked = SponsorBlockPref.on,
            onChecked = { SponsorBlockPref.set(ctx, it) },
        )
        AnimatedVisibility(
            visible = SponsorBlockPref.on,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column {
                SettingsCardDivider()
                OptionRow(stringResource(R.string.sponsorblock_cat_sponsor), stringResource(R.string.sponsorblock_cat_sponsor_detail),
                    SponsorBlockPref.sponsor, onChecked = { SponsorBlockPref.setSponsor(ctx, it) })
                SettingsCardDivider()
                OptionRow(stringResource(R.string.sponsorblock_cat_selfpromo), stringResource(R.string.sponsorblock_cat_selfpromo_detail),
                    SponsorBlockPref.selfPromo, onChecked = { SponsorBlockPref.setSelfPromo(ctx, it) })
                SettingsCardDivider()
                OptionRow(stringResource(R.string.sponsorblock_cat_intro_outro), stringResource(R.string.sponsorblock_cat_intro_outro_detail),
                    SponsorBlockPref.introOutro, onChecked = { SponsorBlockPref.setIntroOutro(ctx, it) })
                SettingsCardDivider()
                OptionRow(stringResource(R.string.sponsorblock_cat_interaction), stringResource(R.string.sponsorblock_cat_interaction_detail),
                    SponsorBlockPref.interaction, onChecked = { SponsorBlockPref.setInteraction(ctx, it) })
            }
        }
    }
}
