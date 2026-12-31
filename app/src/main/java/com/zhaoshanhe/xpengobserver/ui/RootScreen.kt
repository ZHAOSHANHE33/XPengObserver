package com.zhaoshanhe.xpengobserver.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import com.itos.coui.layout.Scaffold
import com.itos.coui.navigation.CouiNavigationItem
import com.itos.coui.navigation.NavigationBar
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.topappbar.TopAppBar
import com.zhaoshanhe.xpengobserver.data.CarRepository
import com.zhaoshanhe.xpengobserver.data.LinkState
import kotlinx.coroutines.launch

/**
 * 三页主骨架：车况 / 充电 / 设置。
 *
 * API 34+：COUI 悬浮底栏（backdrop 实时模糊 + 选中胶囊跟随翻页）+ 渐进模糊顶栏；
 * API 31–33：COUI Scaffold + M3 底栏降级（浮动底栏是 API 34 门槛）。
 */
@Composable
fun RootScreen() {
    val pager = rememberPagerState(pageCount = { 3 })
    val scope = rememberCoroutineScope()
    val titles = listOf("我的小鹏", "充电", "设置")
    val icons = RootIcons

    val link by CarRepository.link.collectAsState()
    val linkText = when (val l = link) {
        is LinkState.Online -> if (l.rttMs > 0) "已连接 · ${l.rttMs}ms" else "已连接"
        is LinkState.Connecting -> "连接中"
        is LinkState.Offline -> "未连接"
    }
    val linkOnline = link is LinkState.Online

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(text = titles[pager.targetPage], kind = CouiTextKind.TopBar) },
                actions = {
                    if (pager.targetPage == 0) LinkChip(text = linkText, online = linkOnline)
                },
            )
        },
        bottomBar = {
            if (android.os.Build.VERSION.SDK_INT >= 34) {
                NavigationBar(
                    items = listOf(
                        CouiNavigationItem(titles[0], icons.carOut, icons.carIn),
                        CouiNavigationItem(titles[1], icons.boltOut, icons.boltIn),
                        CouiNavigationItem(titles[2], icons.settingsOut, icons.settingsIn),
                    ),
                    selectedIndex = pager.targetPage,
                    showSelectionIndicator = true,
                    pagerState = pager,
                    onSelection = { index -> scope.launch { pager.animateScrollToPage(index) } },
                )
            } else {
                FallbackBottomBar(
                    titles = titles,
                    selected = pager.targetPage,
                    onSelect = { index -> scope.launch { pager.animateScrollToPage(index) } },
                )
            }
        },
    ) { padding ->
        HorizontalPager(
            state = pager,
            modifier = Modifier
                .fillMaxSize()
                .consumeWindowInsets(padding)
                .padding(top = padding.calculateTopPadding()),
        ) { page ->
            when (page) {
                0 -> VehicleScreen(onRefresh = { CarRepository.queryStatus() })
                1 -> ChargeScreen()
                else -> SettingsScreen()
            }
        }
    }
}

/** 车况页顶栏连接状态胶囊（COUI Chip）。 */
@Composable
private fun LinkChip(text: String, online: Boolean) {
    com.itos.coui.chip.Chip(onClick = {}) {
        Text(text = text, kind = CouiTextKind.Chip)
    }
}

/** API 31–33 降级底栏：M3 NavigationBar。 */
@Composable
private fun FallbackBottomBar(titles: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    androidx.compose.material3.NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        val icons = listOf(RootIcons.carOut, RootIcons.boltOut, RootIcons.settingsOut)
        titles.forEachIndexed { index, title ->
            androidx.compose.material3.NavigationBarItem(
                selected = selected == index,
                onClick = { onSelect(index) },
                icon = {
                    androidx.compose.material3.Icon(
                        icons[index],
                        contentDescription = title,
                        tint = if (selected == index) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                label = { androidx.compose.material3.Text(title) },
            )
        }
    }
}

private object RootIcons {
    val carOut = androidx.compose.material.icons.Icons.Outlined.DirectionsCar
    val carIn = androidx.compose.material.icons.Icons.Filled.DirectionsCar
    val boltOut = androidx.compose.material.icons.Icons.Outlined.Bolt
    val boltIn = androidx.compose.material.icons.Icons.Filled.Bolt
    val settingsOut = androidx.compose.material.icons.Icons.Outlined.Settings
    val settingsIn = androidx.compose.material.icons.Icons.Filled.Settings
}
