package com.transitpulse.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 浮动标题栏页面：标题栏浮在内容上方，内容可以滚到标题栏下面。
 * iOS = 系统原生 UINavigationBar（系统材质背景，iOS 26 起液态玻璃按钮）；
 * Android / 桌面 = 与页面同色的纯色标题栏（界面规范：不自绘毛玻璃）。
 *
 * [content] 收到标题栏高度 `top`，滚动容器要把它作为“滚动区内”的顶部留白
 * （`verticalScroll(...).padding(top = top)` 或 `LazyColumn(contentPadding = PaddingValues(top = top))`），
 * 这样一开始内容在标题栏下方，往上滚时才会进入标题栏底下。
 */
@Composable
fun GlassPage(
    title: String,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier.fillMaxSize(),
    actions: @Composable () -> Unit = {},
    content: @Composable (top: Dp) -> Unit,
) {
    val density = LocalDensity.current
    var headerHeight by remember { mutableStateOf(60.dp) }
    val background = MaterialTheme.colorScheme.background
    Box(modifier) {
        Box(Modifier.fillMaxSize()) { content(headerHeight) }
        Box(
            Modifier.align(Alignment.TopCenter).fillMaxWidth()
                .onSizeChanged { headerHeight = with(density) { it.height.toDp() } }
                .then(if (hasNativeNavBar) Modifier else Modifier.background(background)),
        ) { PageHeader(title, onBack, actions) }
    }
}
