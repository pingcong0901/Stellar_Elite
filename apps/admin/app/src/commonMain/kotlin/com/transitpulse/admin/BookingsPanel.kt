package com.transitpulse.admin

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.transitpulse.core.i18n.FleetStrings
import com.transitpulse.core.i18n.fleet
import com.transitpulse.core.model.BookingInput
import com.transitpulse.core.model.Order
import com.transitpulse.core.model.OrderStatus
import com.transitpulse.core.model.PaymentStatus
import com.transitpulse.core.model.ServiceType
import com.transitpulse.core.model.TripRecordInput
import com.transitpulse.core.model.VehicleClass
import com.transitpulse.designsystem.BookingCard
import com.transitpulse.designsystem.ErrorText
import com.transitpulse.designsystem.FormField
import com.transitpulse.designsystem.color
import com.transitpulse.designsystem.dateText
import com.transitpulse.designsystem.dateInput
import com.transitpulse.designsystem.LocalAccessGate
import com.transitpulse.designsystem.decimalInput
import com.transitpulse.designsystem.digitsInput
import com.transitpulse.designsystem.parseLocalDateTime
import com.transitpulse.core.data.AdvancedRepository
import com.transitpulse.core.i18n.advanced
import com.transitpulse.designsystem.ChoiceField
import org.koin.compose.koinInject
import com.transitpulse.designsystem.shortText
import com.transitpulse.designsystem.strings
import com.transitpulse.designsystem.timeText
import com.transitpulse.designsystem.TripRecordFields

internal fun FleetStrings.period(p: Period) = when (p) {
    Period.TODAY -> today
    Period.TOMORROW -> tomorrow
    Period.NEXT_7 -> next7Days
    Period.PAST_7 -> last7Days
    Period.THIS_MONTH -> thisMonth
    Period.LAST_MONTH -> lastMonth
    Period.THIS_YEAR -> thisYear
}

private sealed interface BookingDialog {
    data class Edit(val order: Order?) : BookingDialog
    data class Dispatch(val order: Order) : BookingDialog
    data class Payment(val order: Order) : BookingDialog
    data class Trip(val order: Order) : BookingDialog
    data class Cancel(val order: Order) : BookingDialog
}

@Composable
internal fun BookingsPanel(state: AdminState, model: AdminModel) {
    val gate = LocalAccessGate.current
    val t = strings
    val f = t.fleet
    val manage = !state.isPlatform   // 平台只读：不参与派单与履约
    var dialog by remember { mutableStateOf<BookingDialog?>(null) }

    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (manage) OutlinedButton(onClick = { gate.run { dialog = BookingDialog.Edit(null) } }, enabled = !state.loading) { Text("+ ${f.newBooking}") }
        Period.entries.filter { it != Period.THIS_YEAR }.forEach { p ->
            FilterChip(selected = state.bookingPeriod == p, onClick = { model.loadBookings(p) }, label = { Text(f.period(p)) })
        }
        ExportButton({ exportName(state, "bookings", state.bookingPeriod) }) { bookingsTable(state, t) }
    }
    val counts = state.bookings.groupingBy { it.status }.eachCount()
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = state.bookingFilter == null, onClick = { model.setBookingFilter(null) }, label = { Text("${t.all} ${state.bookings.size}") })
        OrderStatus.entries.forEach { s ->
            val n = counts[s] ?: 0
            if (n > 0 || state.bookingFilter == s) {
                val label = if (s == OrderStatus.PENDING) f.toDispatch else t.status(s)
                FilterChip(selected = state.bookingFilter == s, onClick = { model.setBookingFilter(s) },
                    label = { Text("$label $n", color = if (s == OrderStatus.PENDING && n > 0) s.color() else MaterialTheme.colorScheme.onSurface) })
            }
        }
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (state.visibleBookings.isEmpty()) item { Text(if (state.loading) t.loading else f.noBookings) }
        items(state.visibleBookings, key = { it.id }) { order ->
            BookingCard(
                order,
                carrierName = if (state.isPlatform) state.companyName(order.companyId, t) else null,
                driverName = state.driverName(order.driverId),
                vehiclePlate = state.plate(order.vehicleId),
            ) {
                if (manage) BookingActions(order, state.loading, model) { dialog = it }
            }
        }
    }

    BookingDialogHost(dialog, state, model) { dialog = null }
}

@Composable
private fun BookingDialogHost(dialog: BookingDialog?, state: AdminState, model: AdminModel, onDismiss: () -> Unit) {
    when (dialog) {
        null -> {}
        is BookingDialog.Edit -> BookingEditDialog(dialog.order, state, model, onDismiss)
        is BookingDialog.Dispatch -> DispatchDialog(dialog.order, state, model, onDismiss)
        is BookingDialog.Payment -> PaymentDialog(dialog.order, model, onDismiss)
        is BookingDialog.Trip -> TripDialog(dialog.order, model, onDismiss)
        is BookingDialog.Cancel -> CancelDialog(dialog.order, model, onDismiss)
    }
}

/** 新建 / 编辑订单（新版订单页的 + 按钮）。 */
@Composable
internal fun BookingEditor(order: Order?, state: AdminState, model: AdminModel, onDismiss: () -> Unit) =
    BookingEditDialog(order, state, model, onDismiss)

/** 订单详情里的操作按钮（派车、收款、行程、取消、编辑）。 */
@Composable
internal fun BookingActionsFor(order: Order, state: AdminState, model: AdminModel) {
    var dialog by remember { mutableStateOf<BookingDialog?>(null) }
    BookingActions(order, state.loading, model) { dialog = it }
    BookingDialogHost(dialog, state, model) { dialog = null }
}

@Composable
private fun BookingActions(order: Order, loading: Boolean, model: AdminModel, open: (BookingDialog) -> Unit) {
    val gate = LocalAccessGate.current
    val t = strings
    val f = t.fleet
    val s = order.status
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        when (s) {
            OrderStatus.PENDING -> OutlinedButton(onClick = { gate.run { open(BookingDialog.Dispatch(order)) } }, enabled = !loading) { Text(f.dispatch) }
            OrderStatus.ASSIGNED -> {
                OutlinedButton(onClick = { open(BookingDialog.Dispatch(order)) }, enabled = !loading) { Text(f.reassign) }
                TextButton(onClick = { model.unassign(order) }, enabled = !loading) { Text(f.unassign) }
            }
            else -> {}
        }
        OrderStatus.driverNextStep(s)?.takeIf { s != OrderStatus.PENDING }?.let { next ->
            TextButton(onClick = { model.advance(order) }, enabled = !loading) { Text("${f.advanceForDriver}：${t.driverNextStep(next)}") }
        }
        if (s != OrderStatus.CANCELLED) {
            if (s != OrderStatus.PENDING) TextButton(onClick = { open(BookingDialog.Trip(order)) }, enabled = !loading) { Text(f.tripRecord) }
            TextButton(onClick = { open(BookingDialog.Payment(order)) }, enabled = !loading) { Text(f.recordPayment) }
            TextButton(onClick = { open(BookingDialog.Edit(order)) }, enabled = !loading) { Text(t.edit) }
        }
        if (s.isCancellable) TextButton(onClick = { open(BookingDialog.Cancel(order)) }, enabled = !loading) { Text(f.cancelBooking) }
    }
}

// ---------------------------------------------------------------------
// 录入 / 编辑订单
// ---------------------------------------------------------------------

@Composable
private fun BookingEditDialog(order: Order?, state: AdminState, model: AdminModel, onDismiss: () -> Unit) {
    val t = strings
    val f = t.fleet
    val init = order?.let { BookingInput.from(it) }
    var service by remember { mutableStateOf(init?.serviceType ?: ServiceType.AIRPORT_PICKUP) }
    var customer by remember { mutableStateOf(init?.customerName.orEmpty()) }
    var phone by remember { mutableStateOf(init?.customerPhone.orEmpty()) }
    var whatsapp by remember { mutableStateOf(init?.customerWhatsapp.orEmpty()) }
    var wechat by remember { mutableStateOf(init?.customerWechat.orEmpty()) }
    val whatsappOk = whatsapp.isBlank() || Regex("^\\+?[0-9]{8,15}$").matches(whatsapp.filter { it.isDigit() || it == '+' })
    val wechatOk = wechat.isBlank() || Regex("^[A-Za-z0-9_-]{5,40}$").matches(wechat.trim())
    var pax by remember { mutableStateOf(init?.pax?.toString().orEmpty()) }
    var luggage by remember { mutableStateOf(init?.luggage?.toString().orEmpty()) }
    var flight by remember { mutableStateOf(init?.flightNo.orEmpty()) }
    var pickup by remember { mutableStateOf(init?.pickupAddress.orEmpty()) }
    var dropoff by remember { mutableStateOf(init?.dropoffAddress.orEmpty()) }
    var date by remember { mutableStateOf(init?.scheduledAt?.dateText().orEmpty()) }
    var time by remember { mutableStateOf(init?.scheduledAt?.timeText().orEmpty()) }
    var cls by remember { mutableStateOf(init?.vehicleClass ?: VehicleClass.BUSINESS_VAN) }
    var city by remember { mutableStateOf(init?.cityCode ?: state.cities.firstOrNull()?.code.orEmpty()) }
    var hours by remember { mutableStateOf(init?.charterHours?.toString().orEmpty()) }
    var crossBorder by remember { mutableStateOf(init?.crossBorder ?: false) }
    var price by remember { mutableStateOf(init?.agreedPrice?.toString().orEmpty()) }
    var note by remember { mutableStateOf(init?.passengerNote.orEmpty()) }
    val orgData = rememberOrg()
    val advanced: AdvancedRepository = koinInject()
    var branchId by remember { mutableStateOf(order?.branchId) }
    var internal by remember { mutableStateOf(init?.internalNote.orEmpty()) }
    val scheduled = parseLocalDateTime(date, time)
    val currency = state.cities.firstOrNull { it.code == city }?.currency?.name.orEmpty()
    val valid = customer.isNotBlank() && pickup.isNotBlank() && city.isNotBlank() && scheduled.isSuccess && whatsappOk && wechatOk

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (order == null) f.newBooking else "${f.editBooking} ${order.orderNo}") },
        text = {
            Column(Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ChipRow(ServiceType.entries, service, { f.serviceType(it) }) {
                    service = it
                    if (it == ServiceType.CROSS_BORDER) crossBorder = true
                }
                FormField(f.customerName, customer, { customer = it })
                FormField(f.customerPhone, phone, { phone = it }, keyboard = KeyboardType.Phone)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FormField(f.customerWhatsapp, whatsapp, { whatsapp = it.filter { c -> c.isDigit() || c in "+ -" }.take(20) },
                        Modifier.weight(1f), KeyboardType.Phone)
                    FormField(f.customerWechat, wechat, { wechat = it.filter { c -> !c.isWhitespace() }.take(40) }, Modifier.weight(1f))
                }
                if (!whatsappOk) Text(f.whatsappInvalid, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                if (!wechatOk) Text(f.wechatInvalid, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FormField(f.pax, pax, { pax = it.digitsInput().take(2) }, Modifier.weight(1f), KeyboardType.Number)
                    FormField(f.luggage, luggage, { luggage = it.digitsInput().take(2) }, Modifier.weight(1f), KeyboardType.Number)
                    FormField(f.flightNo, flight, { flight = it.uppercase() }, Modifier.weight(1.4f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    com.transitpulse.designsystem.DateField(f.date, runCatching { kotlinx.datetime.LocalDate.parse(date) }.getOrNull(),
                        { date = it?.toString().orEmpty() }, modifier = Modifier.weight(1.3f))
                    com.transitpulse.designsystem.TimeField(f.time, runCatching { kotlinx.datetime.LocalTime.parse(time) }.getOrNull(),
                        { time = it.toString().take(5) }, Modifier.weight(1f), isError = scheduled.isFailure)
                }
                if (scheduled.isFailure) Text(f.dateInvalid, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                FormField(f.pickupAddress, pickup, { pickup = it })
                FormField(f.dropoffAddress, dropoff, { dropoff = it })
                ChipRow(state.cities.map { it.code }, city, { code -> state.cities.first { it.code == code }.name(t.language) }) {
                    if (order == null || order.status == OrderStatus.PENDING) city = it
                }
                ChipRow(VehicleClass.entries, cls, { t.vehicleClass(it) }) { cls = it }
                if (orgData.branches.isNotEmpty()) {
                    ChoiceField(t.advanced.branch, listOf<Pair<String?, String>>(null to t.advanced.unassigned) + orgData.branches.map { it.id to it.name },
                        branchId) { branchId = it }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    FormField("${f.agreedPrice} $currency", price, { price = it.decimalInput() }, Modifier.weight(1f), KeyboardType.Decimal)
                    FormField(f.charterHours, hours, { hours = it.decimalInput() }, Modifier.weight(1f), KeyboardType.Decimal)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(crossBorder, { crossBorder = it })
                    Text(f.crossBorder)
                }
                FormField(f.customerNote, note, { note = it }, singleLine = false)
                FormField(f.internalNote, internal, { internal = it }, singleLine = false)
                ErrorText(null)
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = {
                val input = BookingInput(
                    serviceType = service, customerName = customer.trim(), customerPhone = phone.trim().ifEmpty { null },
                    customerWhatsapp = whatsapp.filter { it.isDigit() || it == '+' }.ifEmpty { null },
                    customerWechat = wechat.trim().ifEmpty { null },
                    pax = pax.toIntOrNull(), luggage = luggage.toIntOrNull(), flightNo = flight.trim().ifEmpty { null },
                    pickupAddress = pickup.trim(), dropoffAddress = dropoff.trim().ifEmpty { null },
                    scheduledAt = scheduled.getOrNull(), vehicleClass = cls, cityCode = city,
                    charterHours = hours.toDoubleOrNull(), crossBorder = crossBorder, agreedPrice = price.toDoubleOrNull(),
                    passengerNote = note.trim().ifEmpty { null }, internalNote = internal.trim().ifEmpty { null },
                )
                model.saveBooking(order?.id, input, onDismiss) { saved ->
                    if (branchId != saved.branchId && orgData.branches.isNotEmpty()) advanced.setBookingBranch(saved.id, branchId)
                }
            }) { Text(t.save) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t.close) } },
    )
}

@Composable
internal fun <T> ChipRow(options: List<T>, selected: T?, label: (T) -> String, onSelect: (T) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { o -> FilterChip(selected = o == selected, onClick = { onSelect(o) }, label = { Text(label(o)) }) }
    }
}

// ---------------------------------------------------------------------
// 派车（企业自主调度）
// ---------------------------------------------------------------------

@Composable
private fun DispatchDialog(order: Order, state: AdminState, model: AdminModel, onDismiss: () -> Unit) {
    val t = strings
    val f = t.fleet
    val drivers = state.drivers.filter { it.dispatchable }
    val vehicles = state.vehicles.filter { it.isActive }
        .sortedByDescending { it.vehicleClass == order.vehicleClass }
    var driverId by remember { mutableStateOf(order.driverId) }
    var vehicleId by remember { mutableStateOf(order.vehicleId) }
    val day = order.scheduledAt?.dateText()
    val sameDay = state.upcoming.filter { it.id != order.id && day != null && it.scheduledAt?.dateText() == day }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${f.dispatch} ${order.orderNo}") },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${order.scheduledAt?.shortText() ?: f.noTime}　${f.serviceType(order.serviceType)}　${t.vehicleClass(order.vehicleClass)}",
                    style = MaterialTheme.typography.bodySmall)
                Text(f.chooseDriver, fontWeight = FontWeight.SemiBold)
                if (drivers.isEmpty()) Text(f.noDispatchableDrivers, style = MaterialTheme.typography.bodySmall)
                drivers.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { d ->
                            FilterChip(selected = driverId == d.id, onClick = {
                                driverId = d.id
                                // 选司机时自动带出他的常用车辆
                                state.vehicles.firstOrNull { it.driverId == d.id && it.isActive }?.let { vehicleId = it.id }
                            }, label = { Text(d.name ?: t.unnamed) })
                        }
                    }
                }
                sameDay.firstOrNull { it.driverId == driverId }?.let {
                    Text(f.busyWarning(it.orderNo, it.scheduledAt?.timeText().orEmpty()), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Text(f.chooseVehicle, fontWeight = FontWeight.SemiBold)
                if (vehicles.isEmpty()) Text(f.noActiveVehicles, style = MaterialTheme.typography.bodySmall)
                vehicles.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { v ->
                            val tag = if (v.driverId != null && v.driverId == driverId) " · ${f.defaultDriverTag}" else ""
                            FilterChip(selected = vehicleId == v.id, onClick = { vehicleId = v.id },
                                label = { Text("${v.plateNumber} · ${t.vehicleClass(v.vehicleClass)}$tag") })
                        }
                    }
                }
                sameDay.firstOrNull { it.vehicleId == vehicleId }?.let {
                    Text(f.vehicleWarning(it.orderNo), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = driverId != null && vehicleId != null, onClick = {
                model.assign(order, driverId!!, vehicleId!!)
                onDismiss()
            }) { Text(f.confirmDispatch) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t.close) } },
    )
}

// ---------------------------------------------------------------------
// 收款记录 / 行程记录 / 取消
// ---------------------------------------------------------------------

@Composable
private fun PaymentDialog(order: Order, model: AdminModel, onDismiss: () -> Unit) {
    val t = strings
    val f = t.fleet
    var status by remember { mutableStateOf(order.paymentStatus) }
    var amount by remember { mutableStateOf(order.paidAmount?.toString().orEmpty()) }
    var method by remember { mutableStateOf(order.paymentMethod.orEmpty()) }
    var note by remember { mutableStateOf(order.paymentNote.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${f.recordPayment} ${order.orderNo}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ChipRow(PaymentStatus.entries, status, { f.payment(it) }) { status = it }
                if (status != PaymentStatus.UNPAID) {
                    FormField("${f.paidAmount} ${order.currency.name}", amount, { amount = it.decimalInput() }, keyboard = KeyboardType.Decimal)
                }
                FormField(f.paymentMethod, method, { method = it })
                FormField(f.paymentNote, note, { note = it })
                Text(f.paymentHint, style = MaterialTheme.typography.labelSmall)
            }
        },
        confirmButton = {
            TextButton(enabled = status != PaymentStatus.PARTIAL || amount.toDoubleOrNull() != null, onClick = {
                model.setPayment(order, status, amount.toDoubleOrNull(), method, note)
                onDismiss()
            }) { Text(t.save) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t.close) } },
    )
}

@Composable
private fun TripDialog(order: Order, model: AdminModel, onDismiss: () -> Unit) {
    val t = strings
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${t.fleet.tripRecord} ${order.orderNo}") },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
                TripRecordFields(order, onSave = { model.saveTrip(order, it); onDismiss() }, saveLabel = t.save)
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(t.close) } },
    )
}

@Composable
private fun CancelDialog(order: Order, model: AdminModel, onDismiss: () -> Unit) {
    val t = strings
    val f = t.fleet
    var reason by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${f.cancelBooking} ${order.orderNo}") },
        text = { FormField(f.cancelReason, reason, { reason = it }, Modifier.width(320.dp)) },
        confirmButton = { TextButton(onClick = { model.cancel(order, reason); onDismiss() }) { Text(f.cancelBooking) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t.close) } },
    )
}
