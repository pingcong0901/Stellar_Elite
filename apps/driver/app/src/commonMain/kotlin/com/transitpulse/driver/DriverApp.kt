package com.transitpulse.driver

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import com.transitpulse.core.data.ComplianceRepository
import com.transitpulse.core.i18n.compliance
import com.transitpulse.core.model.CompanyContact
import com.transitpulse.core.model.ExternalLinks
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.transitpulse.core.data.AuthRepository
import com.transitpulse.core.data.CompanyRepository
import com.transitpulse.core.data.DriverRepository
import com.transitpulse.core.data.OrderRepository
import com.transitpulse.core.data.FleetRepository
import com.transitpulse.core.i18n.fleet
import com.transitpulse.core.model.Order
import com.transitpulse.core.model.documents
import com.transitpulse.core.model.DriverVerificationStatus
import com.transitpulse.core.model.OrderStatus
import com.transitpulse.core.model.Profile
import com.transitpulse.core.model.UserRole
import com.transitpulse.core.presentation.SessionController
import com.transitpulse.core.update.AppBuildInfo
import com.transitpulse.designsystem.ErrorText
import com.transitpulse.designsystem.BookingCard
import com.transitpulse.designsystem.ExpiryChips
import com.transitpulse.designsystem.TripRecordFields
import com.transitpulse.designsystem.PrimaryButton
import com.transitpulse.designsystem.SettingsButton
import com.transitpulse.designsystem.VerificationNotice
import com.transitpulse.designsystem.strings
import com.transitpulse.designsystem.StatusChip
import com.transitpulse.designsystem.TransitPulseAppShell
import com.transitpulse.designsystem.BrandColors
import org.koin.compose.koinInject

/** 司机端根界面，Android / iOS / 桌面预览共用。 */
@Composable
fun DriverApp(buildInfo: AppBuildInfo? = null) {
    TransitPulseAppShell(buildInfo = buildInfo, role = UserRole.DRIVER) { profile, session ->
        DriverHome(profile, session)
    }
}

@Composable
private fun DriverHome(profile: Profile, session: SessionController) {
    val driversRepo: DriverRepository = koinInject()
    val ordersRepo: OrderRepository = koinInject()
    val fleetRepo: FleetRepository = koinInject()
    val authRepo: AuthRepository = koinInject()
    val companyRepo: CompanyRepository = koinInject()
    val scope = rememberCoroutineScope()
    val t = strings
    val f = t.fleet
    val currentStrings by rememberUpdatedState(t)
    val model = remember { DriverHomeModel(driversRepo, ordersRepo, fleetRepo, authRepo, companyRepo, scope) { currentStrings } }
    val state by model.state.collectAsState()
    LaunchedEffect(Unit) { model.refresh() }

    val driver = state.driver
    val company = state.company
    val approved = company != null && driver?.verificationStatus == DriverVerificationStatus.APPROVED

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(profile.fullName ?: t.driverDefaultName, style = MaterialTheme.typography.titleLarge)
                    company?.let { Text(t.myCompany(it.name(t.language)), style = MaterialTheme.typography.bodySmall) }
                    if (company != null) driver?.let { VerificationChip(it.verificationStatus) }
                }
                TextButton(onClick = model::refresh, enabled = !state.loading) { Text(t.refresh) }
                SettingsButton(session, showCurrency = false)
                TextButton(onClick = session::signOut) { Text(t.signOut) }
            }
        }
        item { VerificationNotice(profile, company) }
        if (company != null) item { EmergencyButton() }
        item { ErrorText(state.error) }
        driver?.let { d -> item { ExpiryChips(d.documents().map { (doc, date) -> f.driverDoc(doc) to date }, onlyWarnings = true) } }

        if (state.loaded && company == null) {
            item { JoinCompanyCard(state.loading, changing = false, onJoin = model::joinCompany) }
        } else if (company != null) {
            if (!company.serviceActive) item { Text(t.companyPaused, color = MaterialTheme.colorScheme.error) }
            if (driver != null && !approved) item { Text(t.awaitingVerification, color = MaterialTheme.colorScheme.secondary) }
        }

        if (approved) {
            item { Text(f.myJobs, style = MaterialTheme.typography.titleMedium) }
            if (state.jobs.isEmpty()) item { Text(if (state.loading) t.loading else "${f.noJobs}\n${f.driverWaitHint}", style = MaterialTheme.typography.bodySmall) }
            items(state.jobs, key = { it.id }) { job ->
                JobCard(job, state.plate(job.vehicleId), state.loading, model)
            }
            if (state.recent.isNotEmpty()) {
                item { Text(f.recentDone, style = MaterialTheme.typography.titleMedium) }
                items(state.recent, key = { "done-" + it.id }) { job ->
                    JobCard(job, state.plate(job.vehicleId), state.loading, model)
                }
            }
        }
        if (company != null && state.jobs.isEmpty()) {
            item { ChangeCompany(state.loading, model::joinCompany) }
        }
    }
}

/** 一条任务：客户、航班、地点、车辆；下一步按钮；行程记录（里程、费用）。 */
@Composable
private fun JobCard(job: Order, plate: String?, loading: Boolean, model: DriverHomeModel) {
    val t = strings
    val f = t.fleet
    var showTrip by remember(job.id) { mutableStateOf(false) }
    val c = t.compliance
    val uri = LocalUriHandler.current
    BookingCard(job, showMoney = false, showInternal = false, vehiclePlate = plate, driverName = null) {
        if (!job.status.isTerminal) {
            // 去上车点之前导航到上车点，乘客上车后导航到目的地
            val toPickup = job.status in setOf(OrderStatus.ASSIGNED, OrderStatus.DRIVER_ARRIVING, OrderStatus.DRIVER_ARRIVED)
            val navLink = if (toPickup) ExternalLinks.navigate(job.pickupAddress, job.pickupLat, job.pickupLng)
                          else ExternalLinks.navigate(job.dropoffAddress, job.dropoffLat, job.dropoffLng)
            val telLink = job.customerPhone?.let { ExternalLinks.tel(it) }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (navLink != null) OutlinedButton(onClick = { runCatching { uri.openUri(navLink) } }) {
                    Text(if (toPickup) c.navigatePickup else c.navigateDropoff)
                }
                if (telLink != null) OutlinedButton(onClick = { runCatching { uri.openUri(telLink) } }) { Text(c.callCustomer) }
            }
        }
        val next = OrderStatus.driverNextStep(job.status)
        if (next != null) PrimaryButton(text = t.driverNextStep(next), loading = loading, onClick = { model.advance(job) })
        if (job.status != OrderStatus.ASSIGNED) {
            TextButton(onClick = { showTrip = !showTrip }) { Text(f.tripRecord) }
            if (showTrip) TripRecordFields(job, onSave = { model.saveTrip(job, it); showTrip = false }, saveLabel = t.save)
        }
    }
}

/** 输入运营公司给的邀请码加入公司。 */
@Composable
private fun JoinCompanyCard(loading: Boolean, changing: Boolean, onJoin: (String) -> Unit) {
    val t = strings
    var code by remember { mutableStateOf("") }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (changing) t.changeCompany else t.joinCompanyTitle, fontWeight = FontWeight.SemiBold)
            Text(if (changing) t.changeCompanyHint else t.joinCompanyHint, style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(code, { code = it.uppercase() }, label = { Text(t.joinCode) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            PrimaryButton(text = t.join, loading = loading, enabled = code.isNotBlank(), onClick = { onJoin(code) })
        }
    }
}

@Composable
private fun ChangeCompany(loading: Boolean, onJoin: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    if (open) JoinCompanyCard(loading, changing = true, onJoin = { onJoin(it); open = false })
    else TextButton(onClick = { open = true }) { Text(strings.changeCompany) }
}

/** 紧急求助：一键拨打所属公司电话或 999（手册第 35 号第 6 条）。 */
@Composable
private fun EmergencyButton() {
    val repo: ComplianceRepository = koinInject()
    val uri = LocalUriHandler.current
    val t = strings
    val c = t.compliance
    var open by remember { mutableStateOf(false) }
    var contact by remember { mutableStateOf<CompanyContact?>(null) }
    var loaded by remember { mutableStateOf(false) }
    LaunchedEffect(open) {
        if (open && !loaded) {
            contact = runCatching { repo.myCompanyContact() }.getOrNull()
            loaded = true
        }
    }
    Button(
        onClick = { open = true },
        colors = ButtonDefaults.buttonColors(containerColor = BrandColors.Danger, contentColor = Color.White),
        modifier = Modifier.fillMaxWidth(),
    ) { Text("SOS · ${c.emergency}", fontWeight = FontWeight.SemiBold) }
    if (!open) return
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(c.emergency) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(c.emergencyHint, style = MaterialTheme.typography.bodySmall)
                val phoneLink = contact?.contactPhone?.let { ExternalLinks.tel(it) }
                when {
                    !loaded -> Text(t.loading)
                    phoneLink != null -> PrimaryButton(
                        text = c.callCompany(contact?.name(t.language).orEmpty()) + "  " + contact?.contactPhone.orEmpty(),
                        onClick = { runCatching { uri.openUri(phoneLink) } },
                    )
                    else -> Text(c.noCompanyPhone, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Button(
                    onClick = { ExternalLinks.tel(ExternalLinks.EMERGENCY_MY)?.let { runCatching { uri.openUri(it) } } },
                    colors = ButtonDefaults.buttonColors(containerColor = BrandColors.Danger, contentColor = Color.White),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(c.call999) }
            }
        },
        confirmButton = { TextButton(onClick = { open = false }) { Text(t.close) } },
    )
}

@Composable
private fun VerificationChip(status: DriverVerificationStatus) = StatusChip(
    strings.verification(status),
    when (status) {
        DriverVerificationStatus.PENDING -> BrandColors.Warning
        DriverVerificationStatus.APPROVED -> BrandColors.Success
        DriverVerificationStatus.REJECTED, DriverVerificationStatus.SUSPENDED -> BrandColors.Danger
    },
)
