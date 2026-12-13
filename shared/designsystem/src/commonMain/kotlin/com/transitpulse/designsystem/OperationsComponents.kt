package com.transitpulse.designsystem

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.transitpulse.core.i18n.fleet
import com.transitpulse.core.i18n.workspace
import com.transitpulse.core.model.Currency
import com.transitpulse.core.model.ExpenseCategory
import com.transitpulse.core.model.NewExpense
import com.transitpulse.core.model.today
import kotlinx.datetime.LocalDate

/** 下拉选择（值可为 null）。 */
@Composable
fun <T> ChoiceField(label: String, options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        CapsuleTextField(options.firstOrNull { it.first == selected }?.second.orEmpty(), {}, label = { Text(label) },
            readOnly = true, singleLine = true, modifier = Modifier.fillMaxWidth())
        Box(Modifier.matchParentSize().clickable { open = true })
        // iOS：系统原生选项表；Android / 桌面：下拉菜单
        if (hasNativeNavBar) {
            if (open) PlatformActionSheet(label.ifBlank { null },
                options.map { (value, text) -> AlertAction(if (value == selected) "✓ $text" else text) { onSelect(value) } }) { open = false }
        } else DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (value, text) -> DropdownMenuItem(text = { Text(text) }, onClick = { onSelect(value); open = false }) }
        }
    }
}

/** 记录费用 / 申请报销共用的表单。[categories] 为可选类别。 */
@Composable
fun ExpenseForm(
    categories: List<ExpenseCategory>,
    vehicles: List<Pair<String?, String>>?,
    drivers: List<Pair<String?, String>>?,
    onDismiss: () -> Unit,
    title: String,
    hint: String? = null,
    onSubmit: (NewExpense) -> Unit,
) {
    val t = strings
    val w = t.workspace
    var category by remember { mutableStateOf(categories.first()) }
    var amount by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf(Currency.MYR) }
    var date by remember { mutableStateOf<LocalDate?>(today()) }
    var vehicleId by remember { mutableStateOf<String?>(null) }
    var driverId by remember { mutableStateOf<String?>(null) }
    var description by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    FullScreenDialog(title, onDismiss, actions = {
        HeaderTextButton(t.save, onClick = {
                val a = amount.toDoubleOrNull()
                val d = date
                if (a == null || a <= 0 || d == null) { error = w.invalidAmount; return@HeaderTextButton }
                onSubmit(NewExpense(category = category, amount = a, currency = currency, date = d, vehicleId = vehicleId,
                    driverId = driverId, description = description.trim().ifEmpty { null }))
            })
    }) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                hint?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                ChoiceField(w.category, categories.map { it to w.categoryName(it) }, category) { category = it }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    CapsuleTextField(amount, { v -> amount = v.filter { it.isDigit() || it == '.' }.take(10) }, label = { Text(w.amount) },
                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    Box(Modifier.width(110.dp)) {
                        ChoiceField("", Currency.entries.map { it to it.name }, currency) { currency = it }
                    }
                }
                DateField(w.expenseDate, date, { date = it })
                if (vehicles != null) ChoiceField(w.shiftVehicle, listOf<Pair<String?, String>>(null to w.noVehicle) + vehicles, vehicleId) { vehicleId = it }
                if (drivers != null) ChoiceField(w.relatedDriver, listOf<Pair<String?, String>>(null to "—") + drivers, driverId) { driverId = it }
                CapsuleTextField(description, { description = it.take(500) }, label = { Text(w.description) }, modifier = Modifier.fillMaxWidth())
                ErrorText(error)
            }
    }
}

