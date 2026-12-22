package com.transitpulse.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * 仅供 CI 截图核对底部栏外观（iOS 以启动参数 -TabBarPreview 打开），不连接后端、用户进不来。
 * 内容用彩色卡片，便于看出玻璃底部栏是否透出下面的内容。
 */
@Composable
fun TabBarPreview(dark: Boolean) {
    // 截图核对时也走一遍窗口外观同步，确认不会黑屏
    SyncNativeAppearance(dark)
    TransitPulseTheme(darkTheme = dark) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
                var selected by remember { mutableStateOf("home") }
                val tabs = listOf(
                    TabItem("home", "首页", TabIcons.Home, symbol = "house.fill"),
                    TabItem("messages", "讯息", TabIcons.Messages, 3, symbol = "message.fill"),
                    TabItem("orders", "订单", TabIcons.Orders, symbol = "doc.text.fill"),
                    TabItem("location", "定位", TabIcons.Location, symbol = "location.fill"),
                    TabItem("me", "我", TabIcons.Me, symbol = "person.crop.circle.fill"),
                )
                val colors = listOf(BrandColors.Royal, BrandColors.Orange, BrandColors.Success, BrandColors.Sky, BrandColors.Danger, BrandColors.Warning)
                BottomTabScaffold(tabs, selected, { selected = it }) {
                  // 同时核对原生标题栏：铃铛角标、菜单按钮、文字按钮；列表一开始就滚到标题栏下面，看玻璃是否透出内容
                  GlassPage("标题栏预览", actions = {
                      PlatformIconButton("bell", AppIcons.Bell, "通知", {}, badge = 3)
                      PlatformMenuButton("square.and.arrow.up", AppIcons.Export, "导出", listOf(MenuAction("Excel", "tablecells") {}, MenuAction("CSV", "doc.plaintext") {}))
                      HeaderTextButton("保存", {})
                  }) { top ->
                    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp),
                        state = androidx.compose.foundation.lazy.rememberLazyListState(initialFirstVisibleItemIndex = 1, initialFirstVisibleItemScrollOffset = 40),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(top = top),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        item { Text("底部栏预览", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp)) }
                        items((0 until 14).toList()) { i ->
                            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(colors[i % colors.size]).height(96.dp).padding(16.dp)) {
                                Text("卡片 ${i + 1}", color = Color.White, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        item { BottomBarSpacer() }
                    }
                  }
                }
            }
        }
    }
}
