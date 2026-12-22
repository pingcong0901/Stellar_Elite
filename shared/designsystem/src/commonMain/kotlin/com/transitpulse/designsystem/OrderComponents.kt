package com.transitpulse.designsystem

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.transitpulse.core.model.Order
import com.transitpulse.core.model.OrderStatus

fun OrderStatus.color(): Color = when (this) {
    OrderStatus.PENDING -> BrandColors.Warning
    OrderStatus.ASSIGNED, OrderStatus.DRIVER_ARRIVING, OrderStatus.DRIVER_ARRIVED -> BrandColors.Sky
    OrderStatus.IN_PROGRESS -> BrandColors.Royal
    OrderStatus.COMPLETED -> BrandColors.Success
    OrderStatus.CANCELLED -> Color.Gray
}

@Composable
fun OrderStatusChip(status: OrderStatus) = StatusChip(strings.status(status), status.color())

/** 订单摘要卡片，三端列表通用；[carrierName] 为承运公司名称，[actions] 放各端自己的按钮。 */
@Composable
fun OrderCard(order: Order, modifier: Modifier = Modifier, carrierName: String? = null, actions: @Composable () -> Unit = {}) {
    Card(modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(strings.vehicleClass(order.vehicleClass), fontWeight = FontWeight.SemiBold)
                OrderStatusChip(order.status)
            }
            carrierName?.let { Text(strings.carrier(it), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary) }
            Text(strings.pickupLine(order.pickupAddress), style = MaterialTheme.typography.bodyMedium)
            Text(strings.dropoffLine(order.dropoffAddress), style = MaterialTheme.typography.bodyMedium)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text(order.orderNo, style = MaterialTheme.typography.labelSmall)
                    order.estimatedDistanceKm?.let { Text(strings.distance(it), style = MaterialTheme.typography.labelSmall) }
                }
                Text(fareText(order.finalFare ?: order.estimatedFare, order.currency), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            }
            actions()
        }
    }
}
