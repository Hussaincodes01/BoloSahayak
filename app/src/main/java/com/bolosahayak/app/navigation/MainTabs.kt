package com.bolosahayak.app.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.bolosahayak.app.core.designsystem.components.BsTabBar
import com.bolosahayak.app.core.designsystem.components.MainTab
import com.bolosahayak.app.core.designsystem.theme.BsBrushes
import com.bolosahayak.app.data.model.CaseItem
import com.bolosahayak.app.feature.cases.CasesTab
import com.bolosahayak.app.feature.helplines.HelplinesTab
import com.bolosahayak.app.feature.home.HomeActions
import com.bolosahayak.app.feature.home.HomeScreen
import com.bolosahayak.app.feature.profile.ProfileActions
import com.bolosahayak.app.feature.profile.ProfileTab

/** 05 / 13 / 15 / 16 — the four tabs share one destination; switching slides in the tab's direction. */
@Composable
fun MainTabs(
    tab: MainTab,
    onTab: (MainTab) -> Unit,
    home: HomeActions,
    profile: ProfileActions,
    onOpenCase: (CaseItem) -> Unit,
) {
    BackHandler(enabled = tab != MainTab.Home) { onTab(MainTab.Home) }
    Box(Modifier.fillMaxSize().background(BsBrushes.PageGradient)) {
        Column(Modifier.fillMaxSize()) {
            Spacer(Modifier.windowInsetsTopHeight(WindowInsets.statusBars))
            AnimatedContent(
                targetState = tab,
                transitionSpec = {
                    val dir = if (targetState.ordinal > initialState.ordinal) 1 else -1
                    (slideInHorizontally(tween(280)) { it / 5 * dir } + fadeIn(tween(220))) togetherWith
                        (slideOutHorizontally(tween(220)) { -it / 8 * dir } + fadeOut(tween(160)))
                },
                modifier = Modifier.weight(1f).fillMaxWidth(),
                label = "tabs",
            ) { t ->
                when (t) {
                    MainTab.Home -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        HomeScreen(home, PaddingValues())
                    }
                    MainTab.Cases -> CasesTab(onOpenCase = onOpenCase, onStartTalking = home.onSpeak)
                    MainTab.Helplines -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { HelplinesTab() }
                    MainTab.Profile -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { ProfileTab(profile) }
                }
            }
            BsTabBar(active = tab, onSelect = onTab)
        }
    }
}
