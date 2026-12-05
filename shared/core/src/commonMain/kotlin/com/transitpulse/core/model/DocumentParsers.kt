package com.transitpulse.core.model

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlin.time.Clock

/**
 * 证件“一键填充”：从 Google Vision 识别出的文字中提取字段。
 * 只用于预填表单（用户可修改），证件是否有效以数据库自动检测与人工复审为准。
 * 护照机读码（MRZ）有校验位，可以精确解析；其他证件按关键字与版式规律提取，识别不到的字段留空。
 */
object DocumentParsers {

    // ---------------------------------------------------------------------
    // 公共工具
    // ---------------------------------------------------------------------

    private fun lines(text: String) = text.lines().map { it.trim() }.filter { it.isNotEmpty() }

    private val months = mapOf(
        "JAN" to 1, "JANUARY" to 1, "JANUARI" to 1,
        "FEB" to 2, "FEBRUARY" to 2, "FEBRUARI" to 2,
        "MAR" to 3, "MARCH" to 3, "MAC" to 3,
        "APR" to 4, "APRIL" to 4,
        "MAY" to 5, "MEI" to 5,
        "JUN" to 6, "JUNE" to 6,
        "JUL" to 7, "JULY" to 7, "JULAI" to 7,
        "AUG" to 8, "AUGUST" to 8, "OGOS" to 8, "OGO" to 8,
        "SEP" to 9, "SEPT" to 9, "SEPTEMBER" to 9,
        "OCT" to 10, "OCTOBER" to 10, "OKT" to 10, "OKTOBER" to 10,
        "NOV" to 11, "NOVEMBER" to 11,
        "DEC" to 12, "DECEMBER" to 12, "DIS" to 12, "DISEMBER" to 12,
    )

    private val numericDate = Regex("""\b(\d{1,2})\s*[/.\-]\s*(\d{1,2})\s*[/.\-]\s*(\d{4})\b""")
    private val isoDate = Regex("""\b(\d{4})-(\d{2})-(\d{2})\b""")
    private val namedDate = Regex("""\b(\d{1,2})[\s\-]*([A-Za-z]{3,9})[\s\-,]*(\d{4})\b""")

    private fun safeDate(y: Int, m: Int, d: Int) = runCatching { LocalDate(y, m, d) }.getOrNull()

    /** 找出文字中的所有日期（日 / 月 / 年、年-月-日、日 月份名 年）。 */
    fun dates(text: String): List<LocalDate> {
        val found = mutableListOf<Pair<Int, LocalDate>>()
        numericDate.findAll(text).forEach { m ->
            safeDate(m.groupValues[3].toInt(), m.groupValues[2].toInt(), m.groupValues[1].toInt())?.let { found += m.range.first to it }
        }
        isoDate.findAll(text).forEach { m ->
            safeDate(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())?.let { found += m.range.first to it }
        }
        namedDate.findAll(text).forEach { m ->
            val month = months[m.groupValues[2].uppercase()] ?: return@forEach
            safeDate(m.groupValues[3].toInt(), month, m.groupValues[1].toInt())?.let { found += m.range.first to it }
        }
        return found.sortedBy { it.first }.map { it.second }
    }

    fun parseDate(text: String): LocalDate? = dates(text).firstOrNull()

    /** 关键字后面的值：同一行冒号后的内容，没有就取下一行。 */
    private fun valueAfter(lines: List<String>, vararg keywords: String): String? {
        for ((i, line) in lines.withIndex()) {
            val upper = line.uppercase()
            val key = keywords.firstOrNull { upper.contains(it.uppercase()) } ?: continue
            val after = line.substring(upper.indexOf(key.uppercase()) + key.length).trimStart(' ', ':', '：', '.', '-').trim()
            if (after.isNotEmpty()) return after
            return lines.getOrNull(i + 1)
        }
        return null
    }

    /** 关键字所在行或下一行的日期；关键字按优先顺序查找，期间（起 - 止）取结束日期。 */
    private fun dateAfter(lines: List<String>, vararg keywords: String): LocalDate? {
        for (keyword in keywords) {
            for ((i, line) in lines.withIndex()) {
                if (!line.uppercase().contains(keyword.uppercase())) continue
                dates(line).lastOrNull()?.let { return it }
                lines.getOrNull(i + 1)?.let { next -> dates(next).lastOrNull()?.let { return it } }
            }
        }
        return null
    }

    private val malaysianStates = listOf(
        "JOHOR", "KEDAH", "KELANTAN", "MELAKA", "MALACCA", "NEGERI SEMBILAN", "PAHANG", "PERAK", "PERLIS",
        "PULAU PINANG", "PENANG", "SABAH", "SARAWAK", "SELANGOR", "TERENGGANU", "KUALA LUMPUR", "PUTRAJAYA",
        "LABUAN", "W.PERSEKUTUAN", "WILAYAH PERSEKUTUAN",
    )
    private val gardenWords = Regex("""\b(TAMAN|TMN|KAMPUNG|KG|BANDAR|BDR|DESA|PANGSAPURI|APARTMENT|TAMAN PERINDUSTRIAN|SEKSYEN|SECTION)\b""")
    private val postcodeLine = Regex("""\b(\d{5,6})\b\s*(.*)""")
    private val streetWords = Regex("""\b(JALAN|JLN|LORONG|LRG|PERSIARAN|LEBUH|LEBUHRAYA|LINTANG|LENGKOK|ROAD|RD|STREET|ST|AVENUE|AVE)\b""")
    private val gardenStart = Regex("""^(TAMAN|TMN|KAMPUNG|KG|BANDAR|BDR|DESA|PANGSAPURI|APARTMENT|SEKSYEN|SECTION)\b""")

    /**
     * 地址行（从上到下）拆成门牌、街道、花园、市 / 镇、州、邮编。
     * 规律：邮编所在行 = “邮编 城市”，其后一行通常是州；邮编之前依次是门牌 / 街道 / 花园。
     */
    fun splitAddress(addressLines: List<String>): PlaceAddress {
        val upper = addressLines.map { it.uppercase().trim().trimEnd(',') }.filter { it.isNotEmpty() }
        val pcIndex = upper.indexOfFirst { postcodeLine.containsMatchIn(it) && Regex("""^\D*\d{5,6}\b""").containsMatchIn(it) }
        val before = if (pcIndex >= 0) upper.take(pcIndex) else upper
        var postcode = ""
        var city = ""
        var state = ""
        if (pcIndex >= 0) {
            val m = postcodeLine.find(upper[pcIndex])!!
            postcode = m.groupValues[1]
            city = m.groupValues[2].trim().trim(',')
            val rest = upper.drop(pcIndex + 1)
            state = rest.firstOrNull { line -> malaysianStates.any { line.contains(it) } } ?: rest.firstOrNull().orEmpty()
            // “50450 KUALA LUMPUR, W.PERSEKUTUAN” 写在同一行
            if (state.isEmpty() && city.contains(',')) {
                state = city.substringAfter(',').trim(); city = city.substringBefore(',').trim()
            }
        }
        // 逗号拆开后按“门牌 → 街道（JALAN…）→ 花园（TAMAN…）”归类；没有街道关键字时按行位置
        val tokens = before.flatMap { it.split(',') }.map { it.trim() }.filter { it.isNotEmpty() }
        val firstStreet = tokens.indexOfFirst { streetWords.containsMatchIn(it) && !gardenStart.containsMatchIn(it) }
        var unit: String
        var street: String
        val garden: String
        if (firstStreet >= 0) {
            val gardens = tokens.drop(firstStreet).filter { gardenStart.containsMatchIn(it) }
            garden = gardens.joinToString(", ")
            unit = tokens.take(firstStreet).joinToString(", ")
            street = tokens.drop(firstStreet).filter { it !in gardens }.joinToString(", ")
        } else {
            garden = before.lastOrNull { gardenWords.containsMatchIn(it) }.orEmpty()
            val others = before.filter { it != garden }
            unit = if (others.size >= 2) others.first() else ""
            street = (if (others.size >= 2) others.drop(1) else others).joinToString(", ")
        }
        return PlaceAddress(unit = unit, street = street, garden = garden, city = city, state = state, postcode = postcode)
    }

    // ---------------------------------------------------------------------
    // 马来西亚身份证（MyKad）正面
    // ---------------------------------------------------------------------

    data class ParsedId(
        val fullName: String? = null,
        val idNumber: String? = null,
        val idType: IdType? = null,
        val gender: Gender? = null,
        val birthDate: LocalDate? = null,
        val passportExpiry: LocalDate? = null,
        val address: PlaceAddress? = null,
        /** 护照机读码校验位全部正确。 */
        val checksumOk: Boolean = false,
    )

    private val myKadNumber = Regex("""\b(\d{6})\s*-?\s*(\d{2})\s*-?\s*(\d{4})\b""")
    private val myKadNoise = setOf("MYKAD", "KAD PENGENALAN", "MALAYSIA", "IDENTITY CARD", "WARGANEGARA", "LELAKI",
        "PEREMPUAN", "ISLAM", "KAD", "PENGENALAN")

    fun parseMyKad(text: String): ParsedId? {
        val ls = lines(text)
        val icIndex = ls.indexOfFirst { myKadNumber.containsMatchIn(it) }
        if (icIndex < 0) return null
        val m = myKadNumber.find(ls[icIndex])!!
        val number = m.groupValues[1] + m.groupValues[2] + m.groupValues[3]
        val after = ls.drop(icIndex + 1).filter { line -> myKadNoise.none { line.uppercase() == it } }
        val nameLines = after.takeWhile { line -> line.none { it.isDigit() } && line.count { it.isLetter() } >= 2 }.take(2)
        val addressLines = after.drop(nameLines.size).takeWhile { line -> myKadNoise.none { line.uppercase().contains(it) } }
        return ParsedId(
            fullName = InputRules.idName(nameLines.joinToString(" ")).trim().ifBlank { null },
            idNumber = number,
            idType = IdType.MYKAD,
            gender = MyKad.gender(number),
            birthDate = MyKad.birthDate(number),
            address = addressLines.takeIf { it.isNotEmpty() }?.let(::splitAddress),
        )
    }

    // ---------------------------------------------------------------------
    // 护照资料页：机读码（MRZ，TD3 两行各 44 字符）
    // ---------------------------------------------------------------------

    private fun mrzValue(c: Char) = when (c) {
        in '0'..'9' -> c - '0'
        in 'A'..'Z' -> c - 'A' + 10
        else -> 0
    }

    fun mrzCheck(field: String): Int = field.mapIndexed { i, c -> mrzValue(c) * intArrayOf(7, 3, 1)[i % 3] }.sum() % 10

    private val mrzLine2 = Regex("""([A-Z0-9<]{9})([0-9<])([A-Z<]{3})(\d{6})(\d)([MF<])(\d{6})(\d)""")
    private val mrzLine1 = Regex("""P[A-Z<]([A-Z<]{3})([A-Z<]{2,})""")

    fun parsePassport(text: String, today: LocalDate = Clock.System.todayIn(TimeZone.UTC)): ParsedId? {
        val ls = lines(text).map { it.uppercase().replace(" ", "").replace('«', '<').replace('‹', '<') }
        val l2 = ls.firstNotNullOfOrNull { mrzLine2.find(it) } ?: return null
        val (numberRaw, numberCheck, _, dob, dobCheck, sex, expiry, expiryCheck) = l2.destructured
        val number = numberRaw.trimEnd('<')
        fun yymmdd(s: String, past: Boolean): LocalDate? {
            val yy = s.substring(0, 2).toInt()
            val year = if (past) (if (yy > today.year % 100) 1900 + yy else 2000 + yy) else 2000 + yy
            return safeDate(year, s.substring(2, 4).toInt(), s.substring(4, 6).toInt())
        }
        val ok = numberCheck.toIntOrNull() == mrzCheck(numberRaw) &&
            dobCheck.toInt() == mrzCheck(dob) && expiryCheck.toInt() == mrzCheck(expiry)
        val name = ls.firstNotNullOfOrNull { line -> mrzLine1.find(line)?.takeIf { line.startsWith("P") && line.contains("<<") } }?.let { m ->
            val parts = m.groupValues[2].split("<<").filter { it.isNotBlank() }
            val surname = parts.getOrNull(0).orEmpty().replace('<', ' ').trim()
            val given = parts.getOrNull(1).orEmpty().replace('<', ' ').trim()
            listOf(given, surname).filter { it.isNotBlank() }.joinToString(" ")
        }
        return ParsedId(
            fullName = name?.let(InputRules::idName)?.ifBlank { null },
            idNumber = InputRules.idNumber(number),
            idType = IdType.PASSPORT,
            gender = when (sex) { "M" -> Gender.MALE; "F" -> Gender.FEMALE; else -> null },
            birthDate = yymmdd(dob, past = true),
            passportExpiry = yymmdd(expiry, past = false),
            checksumOk = ok,
        )
    }

    /** 身份证 / 护照：先找机读码，没有再按身份证解析。 */
    fun parseIdentity(text: String): ParsedId? = parsePassport(text) ?: parseMyKad(text)

    // ---------------------------------------------------------------------
    // 车辆：车卡（VOC / Geran）、路税、保单
    // ---------------------------------------------------------------------

    data class ParsedVehicle(
        val plateNumber: String? = null,
        val vehicleCardNo: String? = null,
        val brand: String? = null,
        val model: String? = null,
        val bodyType: String? = null,
        val fuelType: FuelType? = null,
        val roadTaxExpiry: LocalDate? = null,
        val insuranceExpiry: LocalDate? = null,
    )

    private val plateRegex = Regex("""\b([A-Z]{1,3}\s?\d{1,4}\s?[A-Z]{0,2})\b""")

    private fun plateFrom(ls: List<String>): String? =
        (valueAfter(ls, "NO. PENDAFTARAN", "NO PENDAFTARAN", "REGISTRATION NO", "NO. KENDERAAN", "VEHICLE NO", "NO KENDERAAN")
            ?.let { plateRegex.find(it.uppercase())?.value })
            ?.let(InputRules::plate)?.trim()

    private fun fuelFrom(text: String): FuelType? = when {
        text.uppercase().contains("DIESEL") -> FuelType.DIESEL
        text.uppercase().contains("PETROL") || text.uppercase().contains("GASOLINE") -> FuelType.PETROL
        else -> null
    }

    fun parseVehicleCard(text: String): ParsedVehicle {
        val ls = lines(text)
        val makeModel = valueAfter(ls, "BUATAN/NAMA MODEL", "BUATAN / NAMA MODEL", "NAMA MODEL", "MAKE/MODEL", "MAKE / MODEL", "BUATAN", "MAKE")
            ?.uppercase()?.trim()
        return ParsedVehicle(
            plateNumber = plateFrom(ls),
            vehicleCardNo = valueAfter(ls, "NO. SIJIL", "NO SIJIL", "CERTIFICATE NO", "NO. SIRI", "NO SIRI", "SERIAL NO")
                ?.let(InputRules::cardNo)?.ifBlank { null },
            brand = makeModel?.substringBefore(' ')?.trim()?.ifBlank { null },
            model = makeModel?.substringAfter(' ', "")?.trim()?.ifBlank { null },
            bodyType = valueAfter(ls, "JENIS BADAN", "BODY TYPE")?.uppercase()?.trim()?.ifBlank { null },
            fuelType = fuelFrom(valueAfter(ls, "BAHAN BAKAR", "FUEL") ?: text),
        )
    }

    fun parseRoadTax(text: String): ParsedVehicle {
        val ls = lines(text)
        val expiry = dateAfter(ls, "TAMAT", "TARIKH LUPUT", "EXPIRY", "VALID UNTIL", "SAH HINGGA", "HINGGA")
            ?: dates(text).maxOrNull()
        return ParsedVehicle(plateNumber = plateFrom(ls), roadTaxExpiry = expiry)
    }

    fun parseInsurance(text: String): ParsedVehicle {
        val ls = lines(text)
        val expiry = dateAfter(ls, "EXPIRY DATE", "TARIKH TAMAT", "TAMAT TEMPOH", "PERIOD OF INSURANCE", "TEMPOH INSURANS", " TO ")
            ?: dates(text).maxOrNull()
        return ParsedVehicle(plateNumber = plateFrom(ls), insuranceExpiry = expiry)
    }

    // ---------------------------------------------------------------------
    // K_BIS_INFO（SSM 公司 / 商业资料）
    // ---------------------------------------------------------------------

    data class ParsedCompany(
        val nameEn: String? = null,
        val ssmNo: String? = null,
        val registrationDate: LocalDate? = null,
        val registrationExpiryDate: LocalDate? = null,
        val businessStartDate: LocalDate? = null,
        val address: PlaceAddress? = null,
    )

    private val ssmNumber = Regex("""\b(19|20)\d{2}\s?\d{2}\s?\d{6}\b""")

    private enum class KbisField { NAME, REG_NO, ADDRESS, FORM, START, REG_DATE, EXPIRY, STATUS, OTHER }

    /** 标签关键字（马来文 SSM “MAKLUMAT PERNIAGAAN”、英文公司资料）；长的放前面，避免“TARIKH PENDAFTARAN”误配。 */
    private val kbisLabels = listOf(
        KbisField.EXPIRY to listOf("TARIKH LUPUT PENDAFTARAN", "TARIKH LUPUT", "TARIKH TAMAT", "EXPIRY DATE", "EXPIRED DATE", "DATE OF EXPIRY"),
        KbisField.START to listOf("TARIKH MULA BERNIAGA", "TARIKH MULA", "COMMENCEMENT DATE", "DATE OF COMMENCEMENT", "BUSINESS START DATE", "START DATE"),
        KbisField.REG_DATE to listOf("TARIKH PENDAFTARAN", "REGISTRATION DATE", "DATE OF REGISTRATION", "INCORPORATION DATE", "DATE OF INCORPORATION"),
        KbisField.NAME to listOf("NAMA PERNIAGAAN", "NAMA SYARIKAT", "COMPANY NAME", "BUSINESS NAME", "NAME OF BUSINESS", "NAME OF COMPANY"),
        KbisField.REG_NO to listOf("NO PENDAFTARAN", "NO. PENDAFTARAN", "REGISTRATION NO", "REGISTRATION NUMBER", "COMPANY NO", "BUSINESS REGISTRATION NO"),
        KbisField.ADDRESS to listOf("ALAMAT UTAMA PERNIAGAAN", "ALAMAT PERNIAGAAN", "ALAMAT BERDAFTAR", "ALAMAT", "BUSINESS ADDRESS", "REGISTERED ADDRESS", "ADDRESS"),
        KbisField.FORM to listOf("BENTUK PERNIAGAAN", "BUSINESS TYPE", "TYPE OF BUSINESS", "COMPANY TYPE"),
        KbisField.STATUS to listOf("STATUS"),
    )

    /** 该行以哪个标签开头；返回标签与标签后面的内容（去掉冒号）。 */
    private fun kbisLabel(line: String): Pair<KbisField, String>? {
        val u = line.uppercase().replace(Regex("\\s+"), " ").trim()
        for ((field, keys) in kbisLabels) for (k in keys) {
            if (u.startsWith(k)) return field to u.removePrefix(k).trimStart(' ', ':', '：', '.', '-').trim()
        }
        return null
    }

    private fun isSectionHeader(line: String) = line.trimStart().startsWith("*") || line.uppercase().contains("MAKLUMAT ")

    /**
     * SSM 企业注册资料（K_BIS_INFO）。OCR 有两种输出：
     * 1. 同行：“NAMA PERNIAGAAN : STELLAR ELITE ENTERPRISE”
     * 2. 分栏：先列出全部标签，再列出以“:”开头的全部值（地址的续行不带冒号）
     * 两种都按标签出现的顺序对应；最后用号码、日期大小等规律兜底。
     */
    fun parseKbis(text: String): ParsedCompany {
        val ls = lines(text).map { it.replace(Regex("\\s+"), " ") }
        val values = mutableMapOf<KbisField, MutableList<String>>()
        val pendingLabels = ArrayDeque<KbisField>()
        var current: KbisField? = null
        for (line in ls) {
            if (isSectionHeader(line)) { current = null; continue }
            val label = kbisLabel(line)
            if (label != null) {
                val (field, rest) = label
                if (rest.isNotEmpty()) { values.getOrPut(field) { mutableListOf() } += rest; current = field }
                else { pendingLabels.addLast(field); current = field }
                continue
            }
            val trimmed = line.trim()
            if (trimmed == ":" || trimmed == "：") continue
            if (trimmed.startsWith(":") || trimmed.startsWith("：")) {
                // 分栏：值按标签顺序对应
                val field = pendingLabels.removeFirstOrNull() ?: KbisField.OTHER
                values.getOrPut(field) { mutableListOf() } += trimmed.drop(1).trim()
                current = field
                continue
            }
            // 不带冒号的行：标签下一行的值，或地址续行
            val c = current
            if (c != null && (c == KbisField.ADDRESS || values[c].isNullOrEmpty())) {
                if (values[c].isNullOrEmpty()) pendingLabels.remove(c)
                values.getOrPut(c) { mutableListOf() } += trimmed
                if (c != KbisField.ADDRESS) current = null
            } else current = null
        }

        val ssm = (values[KbisField.REG_NO]?.joinToString(" ") ?: text).let { ssmNumber.find(it)?.value ?: ssmNumber.find(text)?.value }
            ?.filter { it.isDigit() }?.takeIf { it.length == 12 }
        val name = values[KbisField.NAME]?.firstOrNull()
            ?: ls.firstOrNull { companySuffix.containsMatchIn(it.uppercase()) && kbisLabel(it) == null }
        val nameEn = name?.substringBefore('(')?.let(InputRules::companyNameEn)?.trim()?.uppercase()?.ifBlank { null }

        // 地址：标签取到的行；取不到时用“邮编行”前一行 + 后一行（州）
        val addressLines = values[KbisField.ADDRESS]?.takeIf { it.isNotEmpty() } ?: run {
            val pc = ls.indexOfFirst { Regex("""^:?\s*\d{5}\s+[A-Z]""").containsMatchIn(it.uppercase()) }
            if (pc > 0) listOfNotNull(ls[pc - 1].trimStart(':', ' '), ls[pc], ls.getOrNull(pc + 1)) else emptyList()
        }
        val address = addressLines.takeIf { it.isNotEmpty() }?.let { block ->
            val pc = block.indexOfFirst { Regex("""^\D*\d{5}\b""").containsMatchIn(it) }
            splitAddress(if (pc >= 0) block.take(minOf(block.size, pc + 2)) else block.take(4)).copy(country = "MALAYSIA")
        }

        fun dateOf(field: KbisField) = values[field]?.firstNotNullOfOrNull { dates(it).lastOrNull() }
        var start = dateOf(KbisField.START)
        var registered = dateOf(KbisField.REG_DATE)
        var expiry = dateOf(KbisField.EXPIRY)
        if (start == null || registered == null || expiry == null) {
            // 兜底：正文里的日期（不含页脚打印时间），最晚 = 到期，最早 = 开始营业，其余 = 注册
            val all = ls.filterNot { it.uppercase().startsWith("USERID") }.flatMap { dates(it) }.distinct().sorted()
            if (all.size >= 3) {
                expiry = expiry ?: all.last(); start = start ?: all.first(); registered = registered ?: all[all.size - 2]
            } else if (all.size == 2) {
                expiry = expiry ?: all.last(); registered = registered ?: all.first()
            }
        }
        return ParsedCompany(
            nameEn = nameEn,
            ssmNo = ssm,
            registrationDate = registered,
            registrationExpiryDate = expiry,
            businessStartDate = start,
            address = address,
        )
    }

    private val companySuffix = Regex("""\b(ENTERPRISE|SDN\.? ?BHD|BERHAD|TRADING|RESOURCES|SERVICES|TRAVEL|TOURS|TRANSPORT|PLT)\b""")
}

// ---------------------------------------------------------------------
// 识别结果填入表单（识别到的字段覆盖，识别不到的保留）
// ---------------------------------------------------------------------

fun KycForm.fillFrom(p: DocumentParsers.ParsedId): KycForm = copy(
    fullName = p.fullName ?: fullName,
    idNumber = p.idNumber ?: idNumber,
    gender = p.gender ?: gender,
    birthDate = p.birthDate ?: birthDate,
    passportExpiry = p.passportExpiry ?: passportExpiry,
    address = p.address?.let { address.mergeFrom(it) } ?: address,
)

fun VehicleVerificationForm.fillFrom(p: DocumentParsers.ParsedVehicle): VehicleVerificationForm = copy(
    plateNumber = p.plateNumber ?: plateNumber,
    vehicleCardNo = p.vehicleCardNo ?: vehicleCardNo,
    brand = p.brand ?: brand,
    model = p.model ?: model,
    bodyType = p.bodyType ?: bodyType,
    fuelType = p.fuelType ?: fuelType,
    roadTaxExpiry = p.roadTaxExpiry ?: roadTaxExpiry,
    insuranceExpiry = p.insuranceExpiry ?: insuranceExpiry,
)

fun CompanyProfileForm.fillFrom(p: DocumentParsers.ParsedCompany): CompanyProfileForm = copy(
    nameEn = p.nameEn ?: nameEn,
    ssmNo = p.ssmNo ?: ssmNo,
    registrationDate = p.registrationDate ?: registrationDate,
    registrationExpiryDate = p.registrationExpiryDate ?: registrationExpiryDate,
    businessStartDate = p.businessStartDate ?: businessStartDate,
    address = p.address?.let { address.mergeFrom(it).upper() } ?: address,
)
