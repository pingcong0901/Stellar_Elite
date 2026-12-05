package com.transitpulse.designsystem

import kotlinx.cinterop.ExperimentalForeignApi
import platform.CoreGraphics.CGRectMake
import platform.UIKit.UIColor
import platform.UIKit.UIImage
import platform.UIKit.UIScrollView
import platform.UIKit.UITabBarController
import platform.UIKit.UITabBarItem
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIView
import platform.UIKit.UIViewController
import platform.UIKit.setTabBarItem

/** 仅供 CI 截图对照：系统标准 UITabBarController（iOS 26 的标准液态玻璃胶囊）。 */
@OptIn(ExperimentalForeignApi::class)
fun NativeTabBarReference(dark: Boolean): UIViewController {
    fun rgb(r: Int, g: Int, b: Int) = UIColor(red = r / 255.0, green = g / 255.0, blue = b / 255.0, alpha = 1.0)
    val colors = listOf(rgb(0, 104, 213), rgb(245, 158, 27), rgb(47, 165, 114), rgb(93, 184, 245), rgb(214, 69, 69))
    val tabs = listOf("首页" to "house.fill", "讯息" to "message.fill", "订单" to "doc.text.fill", "定位" to "location.fill", "我" to "person.crop.circle.fill")
    val controller = UITabBarController()
    controller.setViewControllers(tabs.mapIndexed { index, (title, symbol) ->
        UIViewController().apply {
            val scroll = UIScrollView(frame = CGRectMake(0.0, 0.0, 430.0, 1000.0))
            scroll.backgroundColor = UIColor(white = if (dark) 0.0 else 1.0, alpha = 1.0)
            for (i in 0 until 14) {
                val card = UIView(frame = CGRectMake(16.0, 70.0 + i * 108.0, 360.0, 96.0))
                card.backgroundColor = colors[i % colors.size]
                card.layer.cornerRadius = 16.0
                scroll.addSubview(card)
            }
            scroll.setContentSize(platform.CoreGraphics.CGSizeMake(390.0, 70.0 + 14 * 108.0))
            view = scroll
            val item = UITabBarItem(title = title, image = UIImage.systemImageNamed(symbol), tag = index.toLong())
            if (index == 1) item.badgeValue = "3"
            setTabBarItem(item)
        }
    }, animated = false)
    controller.overrideUserInterfaceStyle = if (dark) UIUserInterfaceStyle.UIUserInterfaceStyleDark else UIUserInterfaceStyle.UIUserInterfaceStyleLight
    return controller
}
