package com.transitpulse.designsystem

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.transitpulse.core.i18n.fleet
import com.transitpulse.core.model.BookingSource
import com.transitpulse.core.model.ExpiryLevel
import com.transitpulse.core.model.Order
import com.transitpulse.core.model.PaymentStatus
import com.transitpulse.core.model.TripRecordInput
import com.transitpulse.core.model.expiryLevel
import com.transitpulse.core.model.formatMoney
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

// ---------------------------------------------------------------------
// 时间：统一按设备所在时区显示与输入
// ---------------------------------------------------------------------

private fun Int.pad() = toString().padStart(2, '0')

fun Instant.localDateTime(): LocalDateTime = toLocalDateTime(TimeZone.currentSystemDefault())

/** 12-05 14:30 */
fun Instant.shortText(): String = localDateTime().let { "${it.month.ordinal.plus(1).pad()}-${it.day.pad()} ${it.hour.pad()}:${it.minute.pad()}" }

/** 2026-12-05 */
fun Instant.dateText(): String = localDateTime().date.toString()

/** 14:30 */
fun Instant.timeText(): String = localDateTime().let { "${it.hour.pad()}:${it.minute.pad()}" }

/** 把“日期 + 时间”文本解析成时间点；都为空返回 Result.success(null)，格式错误返回失败。 */
fun parseLocalDateTime(date: String, time: String): Result<Instant?> = runCatching {
    if (date.isBlank() && time.isBlank()) return@runCatching null
    val d = LocalDate.parse(date.trim())
    val t = if (time.isBlank()) LocalTime(0, 0) else LocalTime.parse(time.trim().let { if (it.length == 4) "0$it" else it })
    LocalDateTime(d, t).toInstant(TimeZone.currentSystemDefault())
}

// ---------------------------------------------------------------------
// 状态颜色
// ---------------------------------------------------------------------

fun PaymentStatus.color(): Color = when (this) {
    PaymentStatus.UNPAID -> BrandColors.Danger
    PaymentStatus.PARTIAL -> BrandColors.Warning
    PaymentStatus.PAID -> BrandColors.Success
}

fun ExpiryLevel.color(): Color = when (this) {
    ExpiryLevel.OK -> BrandColors.Success
    ExpiryLevel.SOON -> BrandColors.Warning
    ExpiryLevel.EXPIRED -> BrandColors.Danger
}

/** 证件到期标签；[onlyWarnings] 为 true 时只显示过期 / 即将到期的。 */
@Composable
fun ExpiryChips(docs: List<Pair<String, LocalDate?>>, onlyWarnings: Boolean = false) {
    val f = strings.fleet
    val shown = docs.mapNotNull { (name, date) ->
        val level = expiryLevel(date) ?: return@mapNotNull null
        if (onlyWarnings && level == ExpiryLevel.OK) null else Triple(name, level, date!!)
    }
    if (shown.isEmpty()) return
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        shown.forEach { (name, level, date) -> StatusChip(f.expiryChip(name, level, date.toString()), level.color()) }
    }
}

// ---------------------------------------------------------------------
// 订单台账卡片（后台与司机端共用）
// ---------------------------------------------------------------------

/**
 * @param showMoney 后台显示价格与收款；司机端不显示。
 * @param driverName / [vehiclePlate] 已指派的司机与车辆。
 */
@Composable
fun BookingCard(
    order: Order,
    modifier: Modifier = Modifier,
    showMoney: Boolean = true,
    carrierName: String? = null,
    driverName: String? = null,
    vehiclePlate: String? = null,
    showInternal: Boolean = true,
    actions: @Composable () -> Unit = {},
) {
    val t = strings
    val f = t.fleet
    Card(modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(order.serviceTime?.let { if (order.scheduledAt != null) it.shortText() else null } ?: f.noTime,
                    fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                Text(f.serviceType(order.serviceType), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (order.crossBorder && order.serviceType != com.transitpulse.core.model.ServiceType.CROSS_BORDER) {
                    StatusChip(f.crossBorder, BrandColors.Orange)
                }
                OrderStatusChip(order.status)
            }
            carrierName?.let { Text(t.carrier(it), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary) }
            val customer = f.customerLine(order.customerName, order.customerPhone)
            if (customer.isNotBlank()) Text(customer, fontWeight = FontWeight.SemiBold)
            if (order.source == BookingSource.APP) Text(f.sourceApp(), style = MaterialTheme.typography.labelSmall)
            val paxLine = f.paxLine(order.pax, order.luggage, order.flightNo, order.charterHours)
            if (paxLine.isNotBlank()) Text(paxLine, style = MaterialTheme.typography.bodySmall)
            Text(t.pickupLine(order.pickupAddress), style = MaterialTheme.typography.bodyMedium)
            if (order.dropoffAddress.isNotBlank()) Text(t.dropoffLine(order.dropoffAddress), style = MaterialTheme.typography.bodyMedium)
            Text("${t.vehicleClass(order.vehicleClass)}　·　${order.orderNo}", style = MaterialTheme.typography.labelSmall)
            if (order.driverId != null || driverName != null || vehiclePlate != null) {
                Text(f.assignedTo(driverName, vehiclePlate), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
            }
            order.passengerNote?.let { Text(t.passengerNote(it), style = MaterialTheme.typography.bodySmall) }
            if (showInternal) order.internalNote?.let { Text("${f.internalNote}：$it", style = MaterialTheme.typography.bodySmall) }
            if (order.actualStartAt != null || order.drivenKm != null || order.expenses > 0) {
                Text(f.actualTimes(order.actualStartAt?.shortText(), order.actualEndAt?.shortText()), style = MaterialTheme.typography.labelSmall)
                if (showMoney && (order.expenses > 0 || order.drivenKm != null)) {
                    Text(f.expensesLine(formatMoney(order.expenses, order.currency), order.drivenKm), style = MaterialTheme.typography.labelSmall)
                }
            }
            order.tripNote?.let { Text("${f.tripNote}：$it", style = MaterialTheme.typography.bodySmall) }
            if (showMoney) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusChip(f.payment(order.paymentStatus), order.paymentStatus.color())
                    order.paidAmount?.takeIf { order.paymentStatus == PaymentStatus.PARTIAL }?.let {
                        Text(formatMoney(it, order.currency), style = MaterialTheme.typography.labelSmall)
                    }
                    Text(
                        order.amount?.let { formatMoney(it, order.currency) } ?: "--",
                        color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.End,
                    )
                }
            }
            actions()
        }
    }
}

// ---------------------------------------------------------------------
// 表单输入
// ---------------------------------------------------------------------

@Composable
fun FormField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
    keyboard: KeyboardType = KeyboardType.Text,
    isError: Boolean = false,
    singleLine: Boolean = true,
) {
    CapsuleTextField(
        value, onChange, label = { Text(label) }, singleLine = singleLine, isError = isError,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard), modifier = modifier,
    )
}

/**
 * 胶囊输入框（全 App 统一）：单行为胶囊形，多行为大圆角。参数与 Material 的 OutlinedTextField 相同。
 */
@Composable
fun CapsuleTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: androidx.compose.ui.text.TextStyle = androidx.compose.material3.LocalTextStyle.current,
    label: (@Composable () -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    prefix: (@Composable () -> Unit)? = null,
    suffix: (@Composable () -> Unit)? = null,
    supportingText: (@Composable () -> Unit)? = null,
    isError: Boolean = false,
    visualTransformation: androidx.compose.ui.text.input.VisualTransformation = androidx.compose.ui.text.input.VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: androidx.compose.foundation.text.KeyboardActions = androidx.compose.foundation.text.KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
) {
    val capsule = singleLine || maxLines == 1
    OutlinedTextField(
        value = value, onValueChange = onValueChange, modifier = modifier, enabled = enabled, readOnly = readOnly, textStyle = textStyle,
        label = label, placeholder = placeholder, leadingIcon = leadingIcon, trailingIcon = trailingIcon, prefix = prefix, suffix = suffix,
        supportingText = supportingText, isError = isError, visualTransformation = visualTransformation, keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions, singleLine = singleLine, maxLines = maxLines, minLines = minLines,
        shape = if (capsule) androidx.compose.foundation.shape.RoundedCornerShape(50) else androidx.compose.foundation.shape.RoundedCornerShape(22.dp),
    )
}

/** 只允许数字与小数点。 */
fun String.decimalInput(): String = filter { it.isDigit() || it == '.' }

/** 只允许数字。 */
fun String.digitsInput(): String = filter { it.isDigit() }

/** 日期输入：数字与横线。 */
fun String.dateInput(): String = filter { it.isDigit() || it == '-' }.take(10)

fun String.isValidDateOrBlank(): Boolean = isBlank() || runCatching { LocalDate.parse(trim()) }.isSuccess

/** 行程台账表单（里程与费用），后台与司机端共用。 */
@Composable
fun TripRecordFields(order: Order, onSave: (TripRecordInput) -> Unit, saveLabel: String, extra: @Composable () -> Unit = {}) {
    val f = strings.fleet
    var start by remember(order.id) { mutableStateOf(order.odometerStart?.toString().orEmpty()) }
    var end by remember(order.id) { mutableStateOf(order.odometerEnd?.toString().orEmpty()) }
    var toll by remember(order.id) { mutableStateOf(order.tollFee?.toString().orEmpty()) }
    var fuel by remember(order.id) { mutableStateOf(order.fuelFee?.toString().orEmpty()) }
    var parking by remember(order.id) { mutableStateOf(order.parkingFee?.toString().orEmpty()) }
    var other by remember(order.id) { mutableStateOf(order.otherFee?.toString().orEmpty()) }
    var note by remember(order.id) { mutableStateOf(order.tripNote.orEmpty()) }
    val record = TripRecordInput(start.toIntOrNull(), end.toIntOrNull(), toll.toDoubleOrNull(), fuel.toDoubleOrNull(),
        parking.toDoubleOrNull(), other.toDoubleOrNull(), note.trim().ifEmpty { null })
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FormField(f.odometerStart, start, { start = it.digitsInput() }, Modifier.weight(1f), KeyboardType.Number)
            FormField(f.odometerEnd, end, { end = it.digitsInput() }, Modifier.weight(1f), KeyboardType.Number, isError = !record.isValid)
        }
        if (!record.isValid) Text(f.odometerInvalid, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FormField(f.tollFee, toll, { toll = it.decimalInput() }, Modifier.weight(1f), KeyboardType.Decimal)
            FormField(f.fuelFee, fuel, { fuel = it.decimalInput() }, Modifier.weight(1f), KeyboardType.Decimal)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FormField(f.parkingFee, parking, { parking = it.decimalInput() }, Modifier.weight(1f), KeyboardType.Decimal)
            FormField(f.otherFee, other, { other = it.decimalInput() }, Modifier.weight(1f), KeyboardType.Decimal)
        }
        FormField(f.tripNote, note, { note = it }, singleLine = false)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(enabled = record.isValid, onClick = { onSave(record) }) { Text(saveLabel) }
            extra()
        }
    }
}

