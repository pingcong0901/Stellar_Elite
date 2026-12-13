package com.transitpulse.admin

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.transitpulse.core.i18n.Strings
import com.transitpulse.core.i18n.chat
import com.transitpulse.core.i18n.compliance
import com.transitpulse.core.i18n.fleet
import com.transitpulse.core.i18n.workspace
import com.transitpulse.core.model.Feature
import com.transitpulse.core.model.Order
import com.transitpulse.core.model.OrderStatus
import com.transitpulse.core.model.Xlsx
import com.transitpulse.designsystem.AlertAction
import com.transitpulse.designsystem.AppIcons
import com.transitpulse.designsystem.BookingCard
import com.transitpulse.designsystem.ErrorText
import com.transitpulse.designsystem.LocalAccessGate
import com.transitpulse.designsystem.LocalBottomBarInset
import com.transitpulse.designsystem.MenuAction
import com.transitpulse.designsystem.OrderStatusChip
import com.transitpulse.designsystem.PlatformAlert
import com.transitpulse.designsystem.PlatformCircleButton
import com.transitpulse.designsystem.PlatformMenuButton
import com.transitpulse.designsystem.PlatformSegmented
import com.transitpulse.designsystem.RowDivider
import com.transitpulse.designsystem.SearchField
import com.transitpulse.designsystem.BottomBarSpacer
import com.transitpulse.core.model.formatMoney
import com.transitpulse.designsystem.shortText
import com.transitpulse.designsystem.strings

/** 订单页的状态分组（原生分段筛选栏）。 */
private enum class OrderGroup { ALL, PENDING, ONGOING, DONE, CANCELLED }

private fun OrderGroup.matches(s: OrderStatus) = when (this) {
    OrderGroup.ALL -> true
    OrderGroup.PENDING -> s == OrderStatus.PENDING
    OrderGroup.ONGOING -> s in setOf(OrderStatus.ASSIGNED, OrderStatus.DRIVER_ARRIVING, OrderStatus.DRIVER_ARRIVED, OrderStatus.IN_PROGRESS)
    OrderGroup.DONE -> s == OrderStatus.COMPLETED
    OrderGroup.CANCELLED -> s == OrderStatus.CANCELLED
}

/** 搜索：单号、客户、电话、地址、司机、车牌、航班。 */
private fun Order.matches(q: String, state: AdminState): Boolean {
    if (q.isBlank()) return true
    val needle = q.trim().lowercase()
    return listOfNotNull(orderNo, customerName, customerPhone, pickupAddress, dropoffAddress, flightNo,
        state.driverName(driverId), state.plate(vehicleId)).any { it.lowercase().contains(needle) }
}

/**
 * 新版订单页：标题右侧 = 时间范围 + 导出（合并为一个菜单）；搜索框；原生筛选栏；无卡片列表；
 * 右下角（底部栏右上方）圆形 + 新建订单。点一行打开详情与操作。
 */
@Composable
internal fun OrdersScreen(state: AdminState, model: AdminModel) {
    val gate = LocalAccessGate.current
    val t = strings
    val f = t.fleet
    val c = t.chat
    var query by remember { mutableStateOf("") }
    var group by remember { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf(false) }
    var detail by remember { mutableStateOf<String?>(null) }
    val export = rememberBookingExport(state)

    val groups = OrderGroup.entries
    val list = state.bookings.filter { groups[group].matches(it.status) && it.matches(query, state) }
    val counts = groups.map { g -> state.bookings.count { g.matches(it.status) } }
    val labels = listOf(c.all, c.pendingDispatch, c.ongoing, c.completed, c.cancelled)
        .mapIndexed { i, l -> if (counts[i] > 0 && i in 1..2) "$l ${counts[i]}" else l }

    Box(Modifier.fillMaxSize()) {
        // 玻璃标题栏：搜索与筛选放在列表顶部，随列表一起滚到标题栏下面
        com.transitpulse.designsystem.GlassPage(t.workspace.tabOrders, actions = {
                PlatformMenuButton("calendar", AppIcons.Calendar, c.period,
                    Period.entries.filter { it != Period.THIS_YEAR }.map { p ->
                        MenuAction((if (p == state.bookingPeriod) "✓ " else "") + f.period(p), null) { model.loadBookings(p) }
                    })
                PlatformMenuButton("square.and.arrow.up", AppIcons.Export, c.export, listOf(
                    MenuAction(c.exportExcel, "tablecells") { export(true) },
                    MenuAction(c.exportCsv, "doc.plaintext") { export(false) },
                ))
            }) { top ->
            LazyColumn(Modifier.fillMaxSize().widthIn(max = 1100.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(top = top)) {
                item(key = "filters") {
                    Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SearchField(query, { query = it }, c.searchOrders)
                        PlatformSegmented(labels, group, { group = it })
                        Text(f.period(state.bookingPeriod), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        ErrorText(state.error)
                    }
                }
                if (list.isEmpty()) item {
                    Text(if (state.loading) t.loading else if (query.isNotBlank()) c.noResults else f.noBookings,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
                }
                items(list, key = { it.id }) { o ->
                    OrderRow(o, state) { detail = o.id }
                    RowDivider(16.dp)
                }
                item { Spacer(Modifier.height(72.dp)); BottomBarSpacer() }
            }
        }
        if (!state.isPlatform) PlatformCircleButton("plus", AppIcons.Add, c.newOrder, { gate.run { editing = true } },
            Modifier.align(Alignment.BottomEnd).padding(end = 20.dp, bottom = LocalBottomBarInset.current + 16.dp))
    }

    if (editing) BookingEditor(null, state, model) { editing = false }
    detail?.let { id -> state.bookings.firstOrNull { it.id == id } }?.let { o ->
        OrderDetailDialog(o, state, model) { detail = null }
    }
}

/** 一行订单（不用卡片）：时间 + 状态，客户，起点 → 终点，司机 / 车牌，金额。 */
@Composable
private fun OrderRow(o: Order, state: AdminState, onClick: () -> Unit) {
    val t = strings
    val f = t.fleet
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(o.serviceTime?.let { if (o.scheduledAt != null) it.shortText() else null } ?: f.noTime,
                fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            Text(f.serviceType(o.serviceType), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f), maxLines = 1)
            OrderStatusChip(o.status)
        }
        val customer = f.customerLine(o.customerName, o.customerPhone)
        if (customer.isNotBlank()) Text(customer, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(listOf(o.pickupAddress, o.dropoffAddress).filter { it.isNotBlank() }.joinToString(" → "),
            style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.CenterVertically) {
            val who = listOfNotNull(state.driverName(o.driverId), state.plate(o.vehicleId)).joinToString(" · ")
            Text(who.ifBlank { if (o.status == OrderStatus.PENDING) f.toDispatch else o.orderNo }, style = MaterialTheme.typography.labelMedium,
                color = if (o.driverId == null && o.status == OrderStatus.PENDING) com.transitpulse.designsystem.BrandColors.Orange else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f), maxLines = 1)
            o.agreedPrice?.let { Text(formatMoney(it, o.currency), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold) }
        }
    }
}

/** 订单详情：完整资料 + 操作（派车、收款、行程、取消、编辑）。 */
@Composable
private fun OrderDetailDialog(o: Order, state: AdminState, model: AdminModel, onDismiss: () -> Unit) {
    val t = strings
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t.chat.orderDetail) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                BookingCard(o,
                    carrierName = if (state.isPlatform) state.companyName(o.companyId, t) else null,
                    driverName = state.driverName(o.driverId), vehiclePlate = state.plate(o.vehicleId)) {
                    if (!state.isPlatform) BookingActionsFor(o, state, model)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(t.chat.done) } },
    )
}

/** 订单导出（Excel / CSV）；入门版不含导出时弹出套餐提示。 */
@Composable
private fun rememberBookingExport(state: AdminState): (Boolean) -> Unit {
    val exporter = rememberFileExporter()
    val gate = LocalAccessGate.current
    val t = strings
    var message by remember { mutableStateOf<String?>(null) }
    message?.let { m -> PlatformAlert(t.chat.export, m, listOf(AlertAction(t.chat.done))) { message = null } }
    return { excel ->
        gate.run(Feature.EXCEL_EXPORT, needsVerification = false) {
            val table = bookingsTable(state, t)
            val base = exportName(state, "bookings", state.bookingPeriod)
            val c = t.compliance
            message = if (table == null || table.rows.isEmpty()) c.exportNothing else {
                val r = if (excel) exporter.export("$base.xlsx", Xlsx.write(listOf(table)), Xlsx.MIME)
                else exporter.export("$base.csv", table.toCsv().encodeToByteArray(), "text/csv")
                when (r) {
                    is ExportResult.Saved -> c.exportedTo(r.location)
                    ExportResult.Shared -> null
                    is ExportResult.Failed -> c.exportFailed + (r.message?.let { " ($it)" } ?: "")
                }
            }
        }
    }
}
