package com.transitpulse.designsystem

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.transitpulse.core.data.VerificationRepository
import com.transitpulse.core.i18n.compliance
import com.transitpulse.core.i18n.fleet
import com.transitpulse.core.i18n.verification
import com.transitpulse.core.model.CompanyProfile
import com.transitpulse.core.model.CompanyProfileForm
import com.transitpulse.core.model.DocumentKind
import com.transitpulse.core.model.DocumentParsers
import com.transitpulse.core.model.FuelType
import com.transitpulse.core.model.IdType
import com.transitpulse.core.model.InputRules
import com.transitpulse.core.model.KycForm
import com.transitpulse.core.model.KycProfile
import com.transitpulse.core.model.MemberKyc
import com.transitpulse.core.model.MyKad
import com.transitpulse.core.model.MyVerificationStatus
import com.transitpulse.core.model.Profile
import com.transitpulse.core.model.UserRole
import com.transitpulse.core.model.VehicleClass
import com.transitpulse.core.model.VehicleVerification
import com.transitpulse.core.model.VehicleVerificationForm
import com.transitpulse.core.model.VerificationDocument
import com.transitpulse.core.model.VerificationStatus
import com.transitpulse.core.model.daysFrom
import com.transitpulse.core.model.fillFrom
import com.transitpulse.core.presentation.toUserMessage
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

// =====================================================================
// KYC（老板、管理者、司机）
// =====================================================================

@Composable
fun KycDialog(profile: Profile, onDismiss: () -> Unit) {
    val repo: VerificationRepository = koinInject()
    val scope = rememberCoroutineScope()
    val t = strings
    val v = t.verification
    var kyc by remember { mutableStateOf<KycProfile?>(null) }
    var form by remember { mutableStateOf(KycForm(email = "", dialCode = InputRules.mobileDialCodes.first())) }
    var docs by remember { mutableStateOf<List<VerificationDocument>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var rawText by remember { mutableStateOf<String?>(null) }
    var loaded by remember { mutableStateOf(false) }

    LaunchedEffect(profile.id) {
        runCatching {
            kyc = repo.myKyc()
            docs = repo.documents("kyc", profile.id)
        }.onFailure { error = it.toUserMessage(t) }
        // 没通过前，上次填到一半的内容（本机草稿）优先
        val draft = if (kyc?.status == VerificationStatus.VERIFIED) { VerificationDraft.clearKyc(profile.id); null }
            else VerificationDraft.loadKyc(profile.id)
        form = draft ?: kyc?.let(KycForm::from) ?: form
        loaded = true
    }
    LaunchedEffect(form, loaded) { if (loaded && kyc?.status != VerificationStatus.VERIFIED) VerificationDraft.saveKyc(profile.id, form) }

    fun upload(kind: DocumentKind, file: PickedFile) = scope.launch {
        busy = true; error = null; notice = v.uploading
        runCatching {
            val doc = repo.upload(kind, profile.id, null, file.bytes, file.extension, file.mime)
            docs = docs.filter { it.kind != kind } + doc
            notice = v.recognizing
            // 每份证件都在服务器端识别并核对真伪；只有身份证正面 / 护照资料页用来一键填充，背面只核对
            val text = recognizeText(repo, doc, { notice = it }, v).also { rawText = it }
            if (text != null) {
                val parsed = when (kind) {
                    DocumentKind.ID_FRONT -> DocumentParsers.parseMyKad(text)
                    DocumentKind.PASSPORT_FRONT -> DocumentParsers.parsePassport(text)
                    else -> null
                }
                notice = when {
                    kind == DocumentKind.ID_BACK -> v.backCheckOnly
                    parsed != null -> { form = form.fillFrom(parsed).withMyKadDerived(); v.recognized }
                    else -> v.recognizeNothing
                }
            }
        }.onFailure { error = it.toUserMessage(t); notice = null }
        busy = false
    }

    FullScreenDialog(v.kyc, onDismiss) {
        kyc?.let {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VerificationStatusChip(it.status)
                it.passportExpiry?.takeIf { _ -> it.idType == IdType.PASSPORT }?.let { d ->
                    Text(if (d.daysFrom() < 0) v.expired else v.expiresIn(d.daysFrom()), style = MaterialTheme.typography.bodySmall)
                }
            }
            it.reviewNote?.let { note -> Text(v.reviewedNote(note), color = MaterialTheme.colorScheme.error) }
        }
        Text(v.kycHint, style = MaterialTheme.typography.bodySmall)
        val kinds = when (form.idType) {
            IdType.PASSPORT -> listOf(DocumentKind.PASSPORT_FRONT)
            IdType.MYKAD -> listOf(DocumentKind.ID_FRONT, DocumentKind.ID_BACK)
            null -> listOf(DocumentKind.ID_FRONT, DocumentKind.ID_BACK, DocumentKind.PASSPORT_FRONT)
        }
        kinds.forEach { kind -> DocumentUploadRow(kind, docs.firstOrNull { it.kind == kind }, busy, { upload(kind, it) }) }
        notice?.let { Text(it, color = BrandColors.Success, style = MaterialTheme.typography.bodySmall) }
        RecognizedText(rawText)
        ErrorText(error)

        FilteredField(v.fullName, form.fullName, { form = form.copy(fullName = it) }, InputRules::idName, v.fullNameRule)
        FilteredField(
            v.idNumber, form.idNumber, { form = form.copy(idNumber = it).withMyKadDerived() }, InputRules::idNumber,
            when (form.idType) {
                IdType.PASSPORT -> v.detectedPassport
                IdType.MYKAD -> v.detectedMyKad + (if (MyKad.birthDate(form.idNumber) != null) " · " + v.mykadDerived else "")
                null -> v.idNumberRule
            },
        )
        GenderField(form.gender, { form = form.copy(gender = it) })
        DateField(v.birthDate, form.birthDate, { form = form.copy(birthDate = it) })
        if (form.idType == IdType.PASSPORT) {
            DateField(v.passportExpiry, form.passportExpiry, { form = form.copy(passportExpiry = it) }, showExpiry = true)
        }
        SectionTitle(v.residentialAddress)
        AddressFields(form.address, { form = form.copy(address = it) }, upper = false, showCountry = false)
        FilteredField(v.email, form.email, { form = form.copy(email = it.trim()) }, keyboard = KeyboardType.Email,
            isError = form.email.isNotBlank() && !InputRules.emailValid(form.email))
        MobileField(form.dialCode, form.localPhone, { form = form.copy(dialCode = it) }, { form = form.copy(localPhone = it) }, v.phone)

        kyc?.issues?.let { IssuesList(it) }
        Text(v.autoCheckHint, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        PrimaryButton(v.save, loading = busy, onClick = {
            scope.launch {
                busy = true; error = null; notice = null
                runCatching { repo.submitKyc(form) }
                    .onSuccess { kyc = it; VerificationDraft.clearKyc(profile.id); if (it.status == VerificationStatus.VERIFIED) notice = v.saved }
                    .onFailure { error = it.toUserMessage(t) }
                busy = false
            }
        })
    }
}

// =====================================================================
// 企业资料（老板）
// =====================================================================

@Composable
fun CompanyProfileDialog(companyId: String, onDismiss: () -> Unit) {
    val repo: VerificationRepository = koinInject()
    val scope = rememberCoroutineScope()
    val t = strings
    val v = t.verification
    var profile by remember { mutableStateOf<CompanyProfile?>(null) }
    var form by remember { mutableStateOf(CompanyProfileForm()) }
    var docs by remember { mutableStateOf<List<VerificationDocument>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var rawText by remember { mutableStateOf<String?>(null) }
    var loaded by remember { mutableStateOf(false) }

    LaunchedEffect(companyId) {
        runCatching {
            profile = repo.companyProfile(companyId)
            docs = repo.documents("company", companyId)
        }.onFailure { error = it.toUserMessage(t) }
        val draft = if (profile?.status == VerificationStatus.VERIFIED) { VerificationDraft.clearCompany(companyId); null }
            else VerificationDraft.loadCompany(companyId)
        form = draft ?: profile?.let { CompanyProfileForm.from(it) } ?: form
        loaded = true
    }
    LaunchedEffect(form, loaded) { if (loaded && profile?.status != VerificationStatus.VERIFIED) VerificationDraft.saveCompany(companyId, form) }

    fun upload(file: PickedFile) = scope.launch {
        busy = true; error = null; notice = v.uploading
        runCatching {
            val doc = repo.upload(DocumentKind.K_BIS_INFO, companyId, companyId, file.bytes, file.extension, file.mime)
            docs = listOf(doc)
            notice = v.recognizing
            recognizeText(repo, doc, { notice = it }, v).also { rawText = it }?.let { text ->
                form = form.fillFrom(DocumentParsers.parseKbis(text)); notice = v.recognized
            }
        }.onFailure { error = it.toUserMessage(t); notice = null }
        busy = false
    }

    FullScreenDialog(v.companyProfile, onDismiss) {
        profile?.let {
            VerificationStatusChip(it.status)
            it.reviewNote?.let { note -> Text(v.reviewedNote(note), color = MaterialTheme.colorScheme.error) }
        }
        Text(v.kbisHint, style = MaterialTheme.typography.bodySmall)
        DocumentUploadRow(DocumentKind.K_BIS_INFO, docs.firstOrNull(), busy, ::upload)
        notice?.let { Text(it, color = BrandColors.Success, style = MaterialTheme.typography.bodySmall) }
        RecognizedText(rawText)
        ErrorText(error)

        FilteredField(v.companyNameZh, form.nameZh, { form = form.copy(nameZh = it.take(100)) })
        FilteredField(v.companyNameEn, form.nameEn, { form = form.copy(nameEn = it) }, InputRules::companyNameEn, v.companyNameEnRule)
        FilteredField(v.ssmNo, form.ssmNo, { form = form.copy(ssmNo = it) }, InputRules::ssm, v.ssmRule, KeyboardType.Number,
            isError = form.ssmNo.isNotEmpty() && !InputRules.ssmValid(form.ssmNo))
        SectionTitle(v.companyAddress)
        AddressFields(form.address, { form = form.copy(address = it) }, upper = true, showCountry = true)
        DateField(v.businessStartDate, form.businessStartDate, { form = form.copy(businessStartDate = it) })
        DateField(v.registrationDate, form.registrationDate, { form = form.copy(registrationDate = it) })
        DateField(v.registrationExpiryDate, form.registrationExpiryDate, { form = form.copy(registrationExpiryDate = it) }, showExpiry = true)
        FilteredField(v.companyEmail, form.email, { form = form.copy(email = it.trim()) }, keyboard = KeyboardType.Email,
            isError = form.email.isNotBlank() && !InputRules.emailValid(form.email))
        FilteredField(v.companyWebsite + v.optional, form.website, { form = form.copy(website = it.trim()) }, keyboard = KeyboardType.Uri,
            isError = !InputRules.websiteValid(form.website))
        FilteredField(v.companyWechat + v.optional, form.wechat, { form = form.copy(wechat = it.trim().take(60)) })
        FilteredField(v.companyPhone, form.phone, { form = form.copy(phone = it.filter { c -> c.isDigit() || c in "+ -" }.take(20)) },
            keyboard = KeyboardType.Phone)

        profile?.issues?.let { IssuesList(it) }
        Text(v.autoCheckHint, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        PrimaryButton(v.save, loading = busy, onClick = {
            scope.launch {
                busy = true; error = null; notice = null
                runCatching { repo.submitCompanyProfile(form) }
                    .onSuccess { profile = it; VerificationDraft.clearCompany(companyId); if (it.status == VerificationStatus.VERIFIED) notice = v.saved }
                    .onFailure { error = it.toUserMessage(t) }
                busy = false
            }
        })
    }
}

// =====================================================================
// 车辆认证（老板）
// =====================================================================

@Composable
fun VehicleVerificationDialog(companyId: String, onDismiss: () -> Unit) {
    val repo: VerificationRepository = koinInject()
    val t = strings
    val v = t.verification
    var vehicles by remember { mutableStateOf<List<VehicleVerification>>(emptyList()) }
    var editing by remember { mutableStateOf<VehicleVerification?>(null) }
    var adding by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }
    LaunchedEffect(companyId, reload) { runCatching { vehicles = repo.vehicles(companyId) }.onFailure { error = it.toUserMessage(t) } }

    if (adding || editing != null) {
        VehicleEditor(companyId, editing, onDismiss = { adding = false; editing = null; reload++ })
        return
    }
    FullScreenDialog(v.vehicleVerification, onDismiss) {
        Text(v.vehicleHint, style = MaterialTheme.typography.bodySmall)
        ErrorText(error)
        OutlinedButton(onClick = { adding = true }) { Text(v.addVehicle) }
        if (vehicles.isEmpty()) Text(v.noVehicles, color = MaterialTheme.colorScheme.onSurfaceVariant)
        vehicles.forEach { car ->
            Card(Modifier.fillMaxWidth().clickable { editing = car }) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(car.plateNumber, fontWeight = FontWeight.SemiBold)
                        Text(listOf(car.brand, car.model, car.bodyType.orEmpty()).filter { it.isNotBlank() && it != "-" }.joinToString(" "),
                            style = MaterialTheme.typography.bodySmall)
                        listOfNotNull(car.roadTaxExpiry?.let { v.roadTaxExpiry to it }, car.insuranceExpiry?.let { v.insuranceExpiry to it })
                            .filter { it.second.daysFrom() <= 30 }
                            .forEach { (label, d) ->
                                Text("$label：" + if (d.daysFrom() < 0) v.expired else v.expiresIn(d.daysFrom()),
                                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                            }
                    }
                    VerificationStatusChip(car.status, car.valid())
                }
            }
        }
    }
}

/** 后台“车辆车队”：新增车辆（[vehicleId] 为空）或重新认证某辆车，直接打开车辆认证编辑页（老板）。 */
@Composable
fun VehicleCertificationEditor(companyId: String, vehicleId: String?, onDismiss: () -> Unit) {
    if (vehicleId == null) {
        VehicleEditor(companyId, null, onDismiss)
        return
    }
    val repo: VerificationRepository = koinInject()
    var vehicle by remember(vehicleId) { mutableStateOf<VehicleVerification?>(null) }
    LaunchedEffect(vehicleId) { runCatching { vehicle = repo.vehicles(companyId).firstOrNull { it.id == vehicleId } } }
    vehicle?.let { VehicleEditor(companyId, it, onDismiss) }
}

@Composable
private fun VehicleEditor(companyId: String, initial: VehicleVerification?, onDismiss: () -> Unit) {
    val repo: VerificationRepository = koinInject()
    val scope = rememberCoroutineScope()
    val t = strings
    val v = t.verification
    var vehicle by remember { mutableStateOf(initial) }
    var form by remember { mutableStateOf(initial?.let(VehicleVerificationForm::from) ?: VehicleVerificationForm()) }
    var docs by remember { mutableStateOf<List<VerificationDocument>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var rawText by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(vehicle?.id) { vehicle?.id?.let { id -> runCatching { docs = repo.documents("vehicle", id) } } }

    fun submit() = scope.launch {
        busy = true; error = null; notice = null
        runCatching { repo.submitVehicle(vehicle?.id, form) }
            .onSuccess { vehicle = it; if (it.status == VerificationStatus.VERIFIED) notice = v.saved }
            .onFailure { error = it.toUserMessage(t) }
        busy = false
    }

    fun upload(kind: DocumentKind, file: PickedFile) = scope.launch {
        val id = vehicle?.id ?: return@launch
        busy = true; error = null; notice = v.uploading
        runCatching {
            val doc = repo.upload(kind, id, companyId, file.bytes, file.extension, file.mime)
            docs = docs.filter { it.kind != kind } + doc
            notice = v.recognizing
            recognizeText(repo, doc, { notice = it }, v).also { rawText = it }?.let { text ->
                val parsed = when (kind) {
                    DocumentKind.ROAD_TAX -> DocumentParsers.parseRoadTax(text)
                    DocumentKind.INSURANCE -> DocumentParsers.parseInsurance(text)
                    else -> DocumentParsers.parseVehicleCard(text)
                }
                form = form.fillFrom(parsed); notice = v.recognized
            }
        }.onFailure { error = it.toUserMessage(t); notice = null }
        busy = false
    }

    FullScreenDialog(vehicle?.plateNumber ?: v.addVehicle, onDismiss) {
        vehicle?.let {
            VerificationStatusChip(it.status, it.valid())
            it.reviewNote?.let { note -> Text(v.reviewedNote(note), color = MaterialTheme.colorScheme.error) }
        }
        Text(v.vehicleHint, style = MaterialTheme.typography.bodySmall)
        if (vehicle == null) Text(v.saveVehicleFirst, color = BrandColors.Warning, style = MaterialTheme.typography.bodySmall)
        DocumentKind.vehicleKinds.forEach { kind ->
            DocumentUploadRow(kind, docs.firstOrNull { it.kind == kind }, busy, { upload(kind, it) }, enabled = vehicle != null)
        }
        notice?.let { Text(it, color = BrandColors.Success, style = MaterialTheme.typography.bodySmall) }
        RecognizedText(rawText)
        ErrorText(error)

        FilteredField(v.plateNumber, form.plateNumber, { form = form.copy(plateNumber = it) }, InputRules::plate)
        FilteredField(v.vehicleCardNo, form.vehicleCardNo, { form = form.copy(vehicleCardNo = it) }, InputRules::cardNo)
        FilteredField(v.brand, form.brand, { form = form.copy(brand = it.uppercase().take(40)) })
        FilteredField(v.model, form.model, { form = form.copy(model = it.uppercase().take(60)) })
        FilteredField(v.bodyType, form.bodyType, { form = form.copy(bodyType = it.uppercase().take(40)) })
        FilteredField(t.fleet.colorLabel, form.color, { form = form.copy(color = it.take(30)) })
        Text(v.fuelType, style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FuelType.entries.forEach { f ->
                FilterChip(selected = form.fuelType == f, onClick = { form = form.copy(fuelType = f) }, label = { Text(v.fuel(f)) })
            }
        }
        if (vehicle == null) {
            Text(v.vehicleClass, style = MaterialTheme.typography.labelLarge)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VehicleClass.entries.forEach { c ->
                    FilterChip(selected = form.vehicleClass == c, onClick = { form = form.copy(vehicleClass = c) }, label = { Text(t.vehicleClass(c)) })
                }
            }
        }
        DateField(v.roadTaxExpiry, form.roadTaxExpiry, { form = form.copy(roadTaxExpiry = it) }, showExpiry = true)
        DateField(v.insuranceExpiry, form.insuranceExpiry, { form = form.copy(insuranceExpiry = it) }, showExpiry = true)

        vehicle?.issues?.let { IssuesList(it) }
        Text(v.autoCheckHint, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        PrimaryButton(v.save, loading = busy, enabled = form.plateNumber.isNotBlank(), onClick = { submit() })
    }
}

// =====================================================================
// 复审：KYC 详情（老板复审本企业成员；平台复审所有人）
// =====================================================================

@Composable
fun KycReviewCard(userId: String, title: String, onChanged: () -> Unit = {}) {
    val repo: VerificationRepository = koinInject()
    val scope = rememberCoroutineScope()
    val t = strings
    val v = t.verification
    var kyc by remember(userId) { mutableStateOf<KycProfile?>(null) }
    var docs by remember(userId) { mutableStateOf<List<VerificationDocument>>(emptyList()) }
    var note by remember(userId) { mutableStateOf("") }
    var error by remember(userId) { mutableStateOf<String?>(null) }
    var loaded by remember(userId) { mutableStateOf(false) }
    LaunchedEffect(userId) {
        runCatching { kyc = repo.kycOf(userId); docs = repo.documents("kyc", userId) }.onFailure { error = it.toUserMessage(t) }
        loaded = true
    }
    fun review(approve: Boolean) = scope.launch {
        if (!approve && note.isBlank()) { error = v.rejectReasonRequired; return@launch }
        error = null
        runCatching { repo.reviewKyc(userId, approve, note) }.onSuccess { kyc = it; note = ""; onChanged() }.onFailure { error = it.toUserMessage(t) }
    }
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                VerificationStatusChip(kyc?.status ?: VerificationStatus.NONE)
            }
            val k = kyc
            if (k == null) {
                if (loaded) Text(v.status(VerificationStatus.NONE), color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                val lines = listOfNotNull(
                    k.fullName, k.idNumber?.let { if (k.idType == IdType.MYKAD) MyKad.format(it) else it },
                    k.gender?.let { v.gender(it) }, k.birthDate?.let { "${v.birthDate} $it" },
                    k.passportExpiry?.let { "${v.passportExpiry} $it" },
                    listOfNotNull(k.addrUnit, k.addrStreet, k.addrGarden, k.addrPostcode, k.addrCity, k.addrState).joinToString(", ").ifBlank { null },
                    k.email, k.phone,
                )
                lines.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                if (k.issues.isNotEmpty()) Text(k.issues.joinToString("；") { v.issue(it) }, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                k.reviewNote?.let { Text(v.reviewedNote(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall) }
                docs.forEach { doc -> DocumentLink(doc) }
                CapsuleTextField(note, { note = it }, label = { Text(v.reviewNote) }, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { review(true) }) { Text(v.approve) }
                    TextButton(onClick = { review(false) }) { Text(v.reject, color = MaterialTheme.colorScheme.error) }
                }
            }
            ErrorText(error)
        }
    }
}

@Composable
fun DocumentLink(doc: VerificationDocument) {
    val v = strings.verification
    var open by remember { mutableStateOf(false) }
    TextButton(onClick = { open = true }) { Text("${v.view}：${v.docKind(doc.kind)}") }
    if (open) DocumentViewerDialog(doc) { open = false }
}

/** 老板：本企业管理者与司机的 KYC 复审。 */
@Composable
fun MemberKycDialog(onDismiss: () -> Unit) {
    val repo: VerificationRepository = koinInject()
    val t = strings
    val v = t.verification
    var members by remember { mutableStateOf<List<MemberKyc>>(emptyList()) }
    var selected by remember { mutableStateOf<MemberKyc?>(null) }
    var reload by remember { mutableStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(reload) { runCatching { members = repo.memberKyc() }.onFailure { error = it.toUserMessage(t) } }
    FullScreenDialog(v.memberKyc, onDismiss) {
        Text(v.autoCheckHint, style = MaterialTheme.typography.bodySmall)
        ErrorText(error)
        if (members.isEmpty()) Text(v.noMembers, color = MaterialTheme.colorScheme.onSurfaceVariant)
        members.forEach { m ->
            Card(Modifier.fillMaxWidth().clickable { selected = if (selected?.userId == m.userId) null else m }) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(m.fullName ?: "-", fontWeight = FontWeight.SemiBold)
                        Text(if (m.role == UserRole.DRIVER) t.fleet.tabDrivers else t.compliance.companyRole(m.companyRole), style = MaterialTheme.typography.bodySmall)
                    }
                    StatusChip(if (m.valid) v.valid else v.invalid, if (m.valid) BrandColors.Success else MaterialTheme.colorScheme.error)
                    VerificationStatusChip(m.status, m.valid)
                }
            }
            if (selected?.userId == m.userId) KycReviewCard(m.userId, m.fullName ?: "-", onChanged = { reload++ })
        }
    }
}

// =====================================================================
// 冻结 / 宽限提示
// =====================================================================

/**
 * 首页顶部的认证提示：账号冻结、企业停止服务、宽限期截止日期、证件即将到期。
 * [onVerify] 打开设置里的认证入口。
 */
@Composable
fun VerificationBanner(profile: Profile, refreshKey: Any? = null, onVerify: () -> Unit) {
    val repo: VerificationRepository = koinInject()
    val v = strings.verification
    var status by remember { mutableStateOf<MyVerificationStatus?>(null) }
    LaunchedEffect(profile.id, refreshKey) { runCatching { status = repo.myStatus() } }
    val s = status ?: return
    val passportExpiry = s.passportExpiry
    val registrationExpiry = s.registrationExpiryDate
    val message = when {
        s.frozen -> v.frozenKyc
        s.companyVerificationOk == false && profile.role == UserRole.ADMIN -> v.frozenCompany
        s.graceUntil != null && (!s.kycValid || s.companyProfileStatus != VerificationStatus.VERIFIED) ->
            v.graceHint(s.graceUntil.toString().take(10))
        passportExpiry != null && passportExpiry.daysFrom() in 0..30 -> "${v.passportExpiry}：${v.expiresIn(passportExpiry.daysFrom())}"
        registrationExpiry != null && registrationExpiry.daysFrom() in 0..30 && profile.role == UserRole.ADMIN ->
            "${v.registrationExpiryDate}：${v.expiresIn(registrationExpiry.daysFrom())}"
        else -> null
    } ?: return
    val severe = s.frozen || s.companyVerificationOk == false
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = if (severe) MaterialTheme.colorScheme.errorContainer else BrandColors.OrangeLight),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                if (severe) Text(v.frozenTitle, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onErrorContainer)
                Text(message, style = MaterialTheme.typography.bodySmall, color = if (severe) MaterialTheme.colorScheme.onErrorContainer else BrandColors.Ink)
            }
            TextButton(onClick = onVerify) { Text(v.openSettings) }
        }
    }
}

// =====================================================================
// 平台复审：企业资料、全部成员 KYC、车辆
// =====================================================================

@Composable
fun PlatformVerificationDialog(companyId: String, title: String, onDismiss: () -> Unit) {
    val repo: VerificationRepository = koinInject()
    val scope = rememberCoroutineScope()
    val t = strings
    val v = t.verification
    var profile by remember { mutableStateOf<CompanyProfile?>(null) }
    var docs by remember { mutableStateOf<List<VerificationDocument>>(emptyList()) }
    var members by remember { mutableStateOf<List<MemberKyc>>(emptyList()) }
    var vehicles by remember { mutableStateOf<List<VehicleVerification>>(emptyList()) }
    var note by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }
    var openMember by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(companyId, reload) {
        runCatching {
            profile = repo.companyProfile(companyId)
            docs = repo.documents("company", companyId)
            members = repo.memberKyc(companyId)
            vehicles = repo.vehicles(companyId)
        }.onFailure { error = it.toUserMessage(t) }
    }
    fun act(block: suspend () -> Unit) = scope.launch {
        error = null
        runCatching { block() }.onSuccess { note = ""; reload++ }.onFailure { error = it.toUserMessage(t) }
    }

    FullScreenDialog(v.verificationReview + " · " + title, onDismiss) {
        ErrorText(error)
        SectionTitle(v.companyProfile)
        profile?.let { p ->
            VerificationStatusChip(p.status)
            listOfNotNull(
                p.nameZh.ifBlank { null }, p.nameEn.ifBlank { null }, p.ssmNo?.let { "${v.ssmNo} $it" },
                listOfNotNull(p.addrUnit, p.addrStreet, p.addrGarden, p.addrPostcode, p.addrCity, p.addrState, p.addrCountry).joinToString(", ").ifBlank { null },
                p.businessStartDate?.let { "${v.businessStartDate} $it" }, p.registrationDate?.let { "${v.registrationDate} $it" },
                p.registrationExpiryDate?.let { "${v.registrationExpiryDate} $it" },
                p.email, p.phone, p.website, p.wechat?.let { "WeChat $it" },
            ).forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
            if (p.issues.isNotEmpty()) Text(p.issues.joinToString("；") { v.issue(it) }, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
            p.reviewNote?.let { Text(v.reviewedNote(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall) }
        }
        docs.forEach { DocumentLink(it) }
        CapsuleTextField(note, { note = it }, label = { Text(v.reviewNote) }, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { act { repo.reviewCompanyProfile(companyId, true, note.ifBlank { null }) } }) { Text(v.approve) }
            TextButton(onClick = {
                if (note.isBlank()) error = v.rejectReasonRequired else act { repo.reviewCompanyProfile(companyId, false, note) }
            }) { Text(v.reject, color = MaterialTheme.colorScheme.error) }
        }

        SectionTitle(v.membersTitle)
        if (members.isEmpty()) Text(v.noMembers, color = MaterialTheme.colorScheme.onSurfaceVariant)
        members.forEach { m ->
            val roleLabel = if (m.role == UserRole.DRIVER) t.fleet.tabDrivers else t.compliance.companyRole(m.companyRole)
            Card(Modifier.fillMaxWidth().clickable { openMember = if (openMember == m.userId) null else m.userId }) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(m.fullName ?: "-", fontWeight = FontWeight.SemiBold)
                        Text(roleLabel, style = MaterialTheme.typography.bodySmall)
                    }
                    VerificationStatusChip(m.status, m.valid)
                }
            }
            if (openMember == m.userId) KycReviewCard(m.userId, "${m.fullName ?: "-"} · $roleLabel", onChanged = { reload++ })
        }

        SectionTitle(v.vehicleVerification)
        if (vehicles.isEmpty()) Text(v.noVehicles, color = MaterialTheme.colorScheme.onSurfaceVariant)
        vehicles.forEach { car -> PlatformVehicleCard(car) { reload++ } }
    }
}

@Composable
private fun PlatformVehicleCard(car: VehicleVerification, onChanged: () -> Unit) {
    val repo: VerificationRepository = koinInject()
    val scope = rememberCoroutineScope()
    val t = strings
    val v = t.verification
    var expanded by remember(car.id) { mutableStateOf(false) }
    var docs by remember(car.id) { mutableStateOf<List<VerificationDocument>>(emptyList()) }
    var note by remember(car.id) { mutableStateOf("") }
    var error by remember(car.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(car.id, expanded) { if (expanded) runCatching { docs = repo.documents("vehicle", car.id) } }
    fun review(approve: Boolean) = scope.launch {
        if (!approve && note.isBlank()) { error = v.rejectReasonRequired; return@launch }
        runCatching { repo.reviewVehicle(car.id, approve, note.ifBlank { null }) }.onSuccess { onChanged() }.onFailure { error = it.toUserMessage(t) }
    }
    Card(Modifier.fillMaxWidth().clickable { expanded = !expanded }) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(car.plateNumber, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                VerificationStatusChip(car.status, car.valid())
            }
            if (expanded) {
                listOfNotNull(
                    car.vehicleCardNo?.let { "${v.vehicleCardNo} $it" },
                    listOf(car.brand, car.model, car.bodyType.orEmpty(), car.fuelType?.let { v.fuel(it) }.orEmpty()).filter { it.isNotBlank() }.joinToString(" "),
                    car.roadTaxExpiry?.let { "${v.roadTaxExpiry} $it" }, car.insuranceExpiry?.let { "${v.insuranceExpiry} $it" },
                ).forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                if (car.issues.isNotEmpty()) Text(car.issues.joinToString("；") { v.issue(it) }, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                docs.forEach { DocumentLink(it) }
                CapsuleTextField(note, { note = it }, label = { Text(v.reviewNote) }, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { review(true) }) { Text(v.approve) }
                    TextButton(onClick = { review(false) }) { Text(v.reject, color = MaterialTheme.colorScheme.error) }
                }
                ErrorText(error)
            }
        }
    }
}

/** 入驻审核期间的认证清单（老板）：企业资料 + 本人 KYC。 */
@Composable
fun ApplicationChecklist(profile: Profile, companyId: String, refreshKey: Any? = null) {
    val repo: VerificationRepository = koinInject()
    val v = strings.verification
    var status by remember { mutableStateOf<MyVerificationStatus?>(null) }
    var open by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }
    LaunchedEffect(profile.id, refreshKey, reload) { runCatching { status = repo.myStatus() } }
    val s = status
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(v.checklistTitle, fontWeight = FontWeight.SemiBold)
            val items = buildList {
                if (profile.isCompanyOwner) add(Triple("company", v.companyProfile, s?.companyProfileStatus))
                add(Triple("kyc", v.kyc, s?.kycStatus))
            }
            items.forEach { (key, label, st) ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(label, modifier = Modifier.weight(1f))
                    VerificationStatusChip(st ?: VerificationStatus.NONE)
                    TextButton(onClick = { open = key }) { Text(v.fill) }
                }
            }
            if (s != null) {
                val ready = items.all { it.third == VerificationStatus.VERIFIED }
                Text(if (ready) v.checklistReady else v.checklistMissing, style = MaterialTheme.typography.bodySmall,
                    color = if (ready) BrandColors.Success else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    when (open) {
        "company" -> CompanyProfileDialog(companyId) { open = null; reload++ }
        "kyc" -> KycDialog(profile) { open = null; reload++ }
    }
}


/** 识别原文（可展开）：方便看出是没识别到，还是提取错了。 */
@Composable
private fun RecognizedText(text: String?) {
    if (text.isNullOrBlank()) return
    val v = strings.verification
    var open by remember { mutableStateOf(false) }
    TextButton(onClick = { open = !open }) { Text(if (open) v.hideRecognizedText else v.showRecognizedText) }
    if (open) {
        Card(Modifier.fillMaxWidth()) {
            androidx.compose.foundation.text.selection.SelectionContainer {
                Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(8.dp))
            }
        }
    }
}
