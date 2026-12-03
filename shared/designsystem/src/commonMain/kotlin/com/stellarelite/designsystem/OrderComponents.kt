package com.stellarelite.designsystem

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
import com.stellarelite.core.model.Order
import com.stellarelite.core.model.OrderStatus

fun OrderStatus.color(): Color = when (this) {
    OrderStatus.PENDING -> StellarColors.Warning
    OrderStatus.ASSIGNED, OrderStatus.DRIVER_ARRIVING, OrderStatus.DRIVER_ARRIVED -> StellarColors.Champagne
    OrderStatus.IN_PROGRESS -> Color(0xFF4A90D9)
    OrderStatus.COMPLETED -> StellarColors.Success
    OrderStatus.CANCELLED -> Color.Gray
}

@Composable
fun OrderStatusChip(status: OrderStatus) = StatusChip(strings.status(status), status.color())

/** 订单摘要卡片，三端列表通用；[actions] 放各端自己的按钮。 */
@Composable
fun OrderCard(order: Order, modifier: Modifier = Modifier, actions: @Composable () -> Unit = {}) {
    Card(modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(strings.vehicleClass(order.vehicleClass), fontWeight = FontWeight.SemiBold)
                OrderStatusChip(order.status)
            }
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
