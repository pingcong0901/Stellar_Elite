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
    fun isMalaysianState(s: String): Boolean = s.uppercase().trim().let { u -> malaysianStates.any { u == it || u.startsWith("$it ") } }

    private val streetWords = Regex("""\b(JALAN|JLN|LORONG|LRG|PERSIARAN|LEBUH|LEBUHRAYA|LINTANG|LENGKOK|ROAD|RD|STREET|ST|AVENUE|AVE)\b""")
    private val gardenStart = Regex("""^(TAMAN|TMN|KAMPUNG|KG|BANDAR|BDR|DESA|PANGSAPURI|APARTMENT|SEKSYEN|SECTION)\b""")

    /** 邮编：独立的 5 位数字（不含 “4/6”、“12345678” 这类）。 */
    private val postcodeToken = Regex("""(?<![\d/\-])\d{5}(?![\d/\-])""")

    /** 地址行（从上到下）拆成门牌、街道、花园、市 / 镇、州、邮编。 */
    fun splitAddress(addressLines: List<String>): PlaceAddress = splitAddress(addressLines.joinToString(", "))

    /**
     * 整段地址（门牌 + 街道 + 花园 + 邮编 + 市 + 州，可一行或多行、有无逗号都可）自动拆分，例如
     * “NO1603, JALAN SRI PUTRI 4/6, TAMAN PUTRI, 81000 KULAI, JOHOR”。
     * 规律：邮编之后是“市 + 州”，州按马来西亚州名识别；邮编之前按 门牌 → 街道（JALAN…）→ 花园（TAMAN…）归类。
     */
    fun splitAddress(fullAddress: String): PlaceAddress {
        val text = fullAddress.uppercase().replace('\n', ',').replace(Regex("\\s+"), " ")
            .split(',').map { it.trim().trim('.') }.filter { it.isNotEmpty() }.joinToString(", ")
        // 1. 邮编（取最后一个，门牌号里的数字不会被误认为邮编）
        val pc = postcodeToken.findAll(text).lastOrNull()
        val head = (if (pc != null) text.substring(0, pc.range.first) else text).trim().trimEnd(',').trim()
        var tail = if (pc != null) text.substring(pc.range.last + 1) else ""
        // 2. 州：邮编之后（或没有邮编时整段末尾）出现的州名，取最长匹配
        var state = ""
        val stateSource = if (pc != null) tail else head
        malaysianStates.sortedByDescending { it.length }.firstOrNull { st ->
            Regex("""(^|[\s,])${Regex.escape(st)}\s*,?\s*$""").containsMatchIn(stateSource)
        }?.let { st ->
            state = st
            if (pc != null) tail = tail.substring(0, tail.lastIndexOf(st))
        }
        var city = tail.split(',').map { it.trim() }.filter { it.isNotEmpty() }.joinToString(", ")
        if (state.isEmpty() && city.contains(',')) {
            state = city.substringAfterLast(',').trim(); city = city.substringBeforeLast(',').trim()
        }
        // 联邦直辖区：州与市同名（“50450 KUALA LUMPUR”）
        if (city.isEmpty() && state in setOf("KUALA LUMPUR", "PUTRAJAYA", "LABUAN")) city = state
        var headText = head
        if (pc == null && state.isNotEmpty()) headText = head.substring(0, head.lastIndexOf(state)).trim().trimEnd(',').trim()

        // 3. 邮编之前：逗号拆开，再在 JALAN / TAMAN 等关键字处拆开没有逗号的部分
        val tokens = headText.split(',').map { it.trim() }.filter { it.isNotEmpty() }.flatMap(::splitAtKeywords)
        val isGarden = { t: String -> gardenStart.containsMatchIn(t) }
        val isStreet = { t: String -> !isGarden(t) && streetWords.containsMatchIn(t) }
        val firstStreet = tokens.indexOfFirst(isStreet)
        val firstGarden = tokens.indexOfFirst(isGarden)
        val unit: String
        val street: String
        val garden: String
        when {
            firstStreet >= 0 -> {
                unit = tokens.take(firstStreet).filterNot(isGarden).joinToString(", ")
                val after = tokens.drop(firstStreet)
                val g = after.indexOfFirst(isGarden)
                street = (if (g >= 0) after.take(g) else after).joinToString(", ")
                garden = (if (g >= 0) after.drop(g) else emptyList()).joinToString(", ") +
                    tokens.take(firstStreet).filter(isGarden).joinToString(", ").let { if (it.isNotEmpty()) ", $it" else "" }
            }
            firstGarden >= 0 -> {
                val before = tokens.take(firstGarden)
                // 只有一段且像门牌（LOT 5、NO 12、2A）：当门牌，街道留空
                val unitOnly = before.size == 1 && before[0].any { it.isDigit() } && before[0].split(' ').size <= 3
                unit = if (before.size >= 2 || unitOnly) before.first() else ""
                street = (if (before.size >= 2) before.drop(1) else if (unitOnly) emptyList() else before).joinToString(", ")
                garden = tokens.drop(firstGarden).joinToString(", ")
            }
            else -> {
                unit = if (tokens.size >= 2) tokens.first() else ""
                street = (if (tokens.size >= 2) tokens.drop(1) else tokens).joinToString(", ")
                garden = ""
            }
        }
        // 没有邮编、也拆不出市时：最后一段当作市
        if (pc == null && city.isEmpty() && garden.isEmpty() && street.contains(", ")) {
            return PlaceAddress(unit = unit, street = street.substringBeforeLast(", "), city = street.substringAfterLast(", "), state = state)
        }
        return PlaceAddress(unit = unit, street = street, garden = garden.trim(',', ' '), city = city, state = state, postcode = pc?.value.orEmpty())
    }

    /**
     * 没有逗号的一段，在街道 / 花园关键字前拆开：“NO1603 JALAN SRI PUTRI 4/6 TAMAN PUTRI” →
     * [NO1603, JALAN SRI PUTRI 4/6, TAMAN PUTRI]。“JALAN TAMAN MELATI” 这种街道名里带 TAMAN 的不拆。
     */
    private fun splitAtKeywords(token: String): List<String> {
        val words = token.split(' ').filter { it.isNotEmpty() }
        val streetKw = setOf("JALAN", "JLN", "LORONG", "LRG", "PERSIARAN", "LEBUH", "LEBUHRAYA", "LINTANG", "LENGKOK")
        val gardenKw = setOf("TAMAN", "TMN", "KAMPUNG", "KG", "BANDAR", "BDR", "DESA", "PANGSAPURI", "APARTMENT", "SEKSYEN", "SECTION")
        val out = mutableListOf<MutableList<String>>(mutableListOf())
        var inStreet = false
        for (w in words) {
            val cur = out.last()
            val startStreet = w in streetKw && cur.isNotEmpty() && !inStreet
            // 花园关键字：前面是街道且街道已有至少两个词（JALAN + 名字）才拆
            val startGarden = w in gardenKw && cur.isNotEmpty() && (!inStreet || cur.size >= 2)
            if (startStreet || startGarden) out += mutableListOf<String>()
            if (w in streetKw) inStreet = true
            if (w in gardenKw && (startGarden || out.last().isEmpty())) inStreet = false
            out.last() += w
        }
        return out.filter { it.isNotEmpty() }.map { it.joinToString(" ") }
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
        /** 护照：国籍（如 MALAYSIA）。 */
        val nationality: String? = null,
        /** 护照：出生地（马来西亚护照为州名，如 JOHOR）。 */
        val birthPlace: String? = null,
    )

    // 身份证号：OCR 常把 0 认成 O、1 认成 I / L / |、5 认成 S、8 认成 B，横线也可能是长破折号或点
    private val myKadNumber = Regex("""(?<![0-9A-Z])([0-9OISBL|]{6})\s*[-–—~.]?\s*([0-9OISBL|]{2})\s*[-–—~.]?\s*([0-9OISBL|]{4})(?![0-9A-Z])""")
    private fun ocrDigits(s: String) = s.map {
        when (it) { 'O' -> '0'; 'I', 'L', '|' -> '1'; 'S' -> '5'; 'B' -> '8'; else -> it }
    }.joinToString("")

    // 卡面固定字样：出现在任何位置都去掉
    private val myKadHeader = Regex("""\b(MY ?KAD|KAD PENGENALAN|IDENTITY CARD|PENGENALAN|MALAYSIA)\b""")
    // 国籍 / 性别 / 宗教：通常单独一行或接在行尾
    private val myKadTrailer = Regex("""(\s+|^)(WARGANEGARA|BUKAN WARGANEGARA|LELAKI|PEREMPUAN|ISLAM|BUDDHA|KRISTIAN|HINDU)\b.*$""")
    private val addressStart = Regex("""^(NO\b|NO\.|LOT\b|BLOK\b|BLK\b|UNIT\b|JALAN\b|JLN\b|LORONG\b|LRG\b|TAMAN\b|TMN\b|KAMPUNG\b|KAMPONG\b|KG\b|PERSIARAN\b|BANDAR\b|BDR\b|APARTMENT\b|PANGSAPURI\b|FELDA\b|RUMAH\b|BATU\b|\d)""")
    private val nameJoiner = Regex("""\b(BIN|BINTI|BT|A/L|A/P|AL|AP|ANAK|@)$""")

    /** 找身份证号：优先选出生日期有效的那个（避开卡上其他数字）。 */
    private fun findMyKadNumber(ls: List<String>): Pair<Int, String>? {
        var fallback: Pair<Int, String>? = null
        ls.forEachIndexed { i, line ->
            for (m in myKadNumber.findAll(line.uppercase())) {
                val raw = m.groupValues[1] + m.groupValues[2] + m.groupValues[3]
                if (raw.count { it.isDigit() } < 8) continue
                val n = ocrDigits(raw)
                if (MyKad.birthDate(n) != null) return i to n
                if (fallback == null) fallback = i to n
            }
        }
        return fallback
    }

    // 卡面底纹的细字 “...MALAYSIAKERAJAANMALAYSIA...” 常被 OCR 读成一串，含这些片段的词整个去掉
    private val myKadWatermark = Regex("""\S*(KERAJAAN|AKERAJ|RAJAAN|JAANMAL|SIAKER|AANMALAY|MALAYSIAK)\S*""")

    private fun cleanMyKadLine(line: String): String =
        line.uppercase().replace(myKadWatermark, " ").replace(myKadHeader, " ").replace(myKadTrailer, "").replace(Regex("\\s{2,}"), " ").trim(' ', ',', '.', ':')

    private fun isNameLine(line: String) =
        line.count { it.isLetter() } >= 2 && line.none { it.isDigit() } && !addressStart.containsMatchIn(line) &&
            line.all { it.isLetter() || it in " '@/.-" }

    fun parseMyKad(text: String): ParsedId? {
        val raw = lines(text)
        val (icIndex, number) = findMyKadNumber(raw) ?: return null
        val cleaned = raw.mapIndexed { i, l -> if (i == icIndex) "" else cleanMyKadLine(l) }
        val after = cleaned.drop(icIndex + 1).filter { it.isNotBlank() }

        // 姓名：号码下面第一行；长名字可能折成两行（上一行以 BIN / BINTI / A/L / A/P 结尾，或下一行不像地址）
        val nameLines = mutableListOf<String>()
        var idx = after.indexOfFirst { isNameLine(it) }.takeIf { it in 0..1 } ?: -1
        if (idx >= 0) {
            nameLines += after[idx]
            val next = after.getOrNull(idx + 1)
            if (next != null && isNameLine(next) &&
                (nameJoiner.containsMatchIn(after[idx]) || (next.split(' ').size <= 3 && !splitAddress(next).let { it.state != null || it.garden != null || it.street != null }))
            ) nameLines += next
            idx += nameLines.size
        } else {
            // 号码下面没有姓名：可能 OCR 把姓名排在号码前面
            cleaned.take(icIndex).lastOrNull { it.isNotBlank() && isNameLine(it) && it.split(' ').size >= 2 }?.let { nameLines += it }
            idx = 0
        }

        // 地址：姓名之后，到含邮编的那一行为止（州名若单独一行也收进来）
        val rest = after.drop(idx.coerceAtLeast(0))
        val addressLines = mutableListOf<String>()
        for ((i, line) in rest.withIndex()) {
            addressLines += line
            if (postcodeToken.containsMatchIn(line)) {
                // 下一行是州名（如 “JOHOR”、“W.PERSEKUTUAN(KL)”）就收进来；邮编行里的 “JOHOR BAHRU” 是城市，不算州
                rest.getOrNull(i + 1)?.takeIf { nxt ->
                    val u = nxt.uppercase()
                    malaysianStates.any { u.startsWith(it) } && u.split(' ').size <= 3 && u.none { it.isDigit() }
                }?.let { addressLines += it }
                break
            }
            if (addressLines.size >= 5) break
        }

        return ParsedId(
            fullName = InputRules.idName(nameLines.joinToString(" ")).trim().ifBlank { null },
            idNumber = number,
            idType = IdType.MYKAD,
            gender = MyKad.gender(number),
            birthDate = MyKad.birthDate(number),
            address = addressLines.takeIf { it.isNotEmpty() }?.map(::federalTerritory)?.let(::splitAddress),
        )
    }

    /** 身份证上联邦直辖区写成 “W.PERSEKUTUAN(KL)” 之类，换成州名。 */
    private fun federalTerritory(line: String): String {
        val m = Regex("""W(ILAYAH)?\.?\s*PERSEKUTUAN\s*\(?\s*(KL|KUALA LUMPUR|PUTRAJAYA|LABUAN)\s*\)?""").find(line.uppercase()) ?: return line
        val state = when (m.groupValues[2]) { "KL", "KUALA LUMPUR" -> "KUALA LUMPUR"; else -> m.groupValues[2] }
        return line.uppercase().replaceRange(m.range, state)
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

    // 机读码第二行；OCR 可能把日期 / 校验位里的 0 读成 O、1 读成 I、5 读成 S
    private val mrzLine2 = Regex("""([A-Z0-9<]{9})([0-9O<])([A-Z<]{3})([0-9OIS]{6})([0-9OIS])([MF<])([0-9OIS]{6})([0-9OIS])([A-Z0-9<]{14})?""")
    private val mrzLine1 = Regex("""P[A-Z<]([A-Z<]{3})([A-Z<]{2,})""")
    private fun mrzDigits(s: String) = s.map { when (it) { 'O' -> '0'; 'I' -> '1'; 'S' -> '5'; else -> it } }.joinToString("")

    private val countryNames = mapOf(
        "MYS" to "MALAYSIA", "SGP" to "SINGAPORE", "CHN" to "CHINA", "HKG" to "HONG KONG", "IDN" to "INDONESIA",
        "THA" to "THAILAND", "PHL" to "PHILIPPINES", "VNM" to "VIETNAM", "IND" to "INDIA", "BGD" to "BANGLADESH",
        "MMR" to "MYANMAR", "NPL" to "NEPAL", "PAK" to "PAKISTAN", "TWN" to "TAIWAN", "BRN" to "BRUNEI",
    )
    private val passportNumber = Regex("""\b([A-Z]{1,2}\s?\d{6,8})\b""")

    /** 资料页印刷区：标签（马来文 / 英文）后面一行或同一行的值。 */
    private fun visualValue(ls: List<String>, vararg labels: String): String? {
        for ((i, line) in ls.withIndex()) {
            val u = line.uppercase()
            if (labels.none { u.contains(it) }) continue
            val after = u.substringAfterLast('/').let { tail -> labels.fold(tail) { acc, l -> acc.replace(l, "") } }.trim(' ', ':', '.')
            if (after.length >= 2 && after.any { it.isLetterOrDigit() }) return after
            return ls.getOrNull(i + 1)?.uppercase()?.trim()
        }
        return null
    }

    fun parsePassport(text: String, today: LocalDate = Clock.System.todayIn(TimeZone.UTC)): ParsedId? {
        val raw = lines(text)
        val ls = raw.map { it.uppercase().replace(" ", "").replace('«', '<').replace('‹', '<') }
        fun yymmdd(s: String, past: Boolean): LocalDate? {
            val yy = s.substring(0, 2).toIntOrNull() ?: return null
            val year = if (past) (if (yy > today.year % 100) 1900 + yy else 2000 + yy) else 2000 + yy
            return safeDate(year, s.substring(2, 4).toInt(), s.substring(4, 6).toInt())
        }

        // 印刷区（机读码读不出时用；姓名优先用印刷区，没有空格丢失的问题）
        val visualName = visualValue(raw, "NAME", "NAMA")?.takeIf { v -> v.none { it.isDigit() } && !v.contains("<") }
        val visualNationality = visualValue(raw, "NATIONALITY", "WARGANEGARA")?.takeIf { v -> v.none { it.isDigit() } }
        val birthPlace = visualValue(raw, "PLACE OF BIRTH", "TEMPAT LAHIR")?.takeIf { v -> v.none { it.isDigit() } }
        val visualSex = visualValue(raw, "SEX", "JANTINA")
        val visualNumber = visualValue(raw, "PASSPORT NO", "NO. PASPORT", "NO PASPORT")?.let { passportNumber.find(it)?.groupValues?.get(1) }
            ?: raw.firstNotNullOfOrNull { l -> passportNumber.find(l.uppercase())?.groupValues?.get(1) }
        val lsVisual = raw.map { it.uppercase() }

        val l2 = ls.firstNotNullOfOrNull { mrzLine2.find(it) }
        if (l2 == null) {
            // 没有机读码：只有看起来像护照资料页才按印刷区填
            if (lsVisual.none { it.contains("PASSPORT") || it.contains("PASPORT") } || visualNumber == null) return null
            return ParsedId(
                fullName = visualName?.let(InputRules::idName)?.trim()?.ifBlank { null },
                idNumber = InputRules.idNumber(visualNumber),
                idType = IdType.PASSPORT,
                gender = sexOf(visualSex),
                birthDate = dateAfter(raw, "DATE OF BIRTH", "TARIKH LAHIR"),
                passportExpiry = dateAfter(raw, "DATE OF EXPIRY", "TARIKH TAMAT"),
                nationality = visualNationality,
                birthPlace = birthPlace,
            )
        }
        val numberRaw = l2.groupValues[1]
        val numberCheck = mrzDigits(l2.groupValues[2])
        val nat = l2.groupValues[3].replace("<", "")
        val dob = mrzDigits(l2.groupValues[4]); val dobCheck = mrzDigits(l2.groupValues[5])
        val sex = l2.groupValues[6]
        val expiry = mrzDigits(l2.groupValues[7]); val expiryCheck = mrzDigits(l2.groupValues[8])
        val number = numberRaw.trimEnd('<')
        val ok = numberCheck.toIntOrNull() == mrzCheck(numberRaw) &&
            dobCheck.toIntOrNull() == mrzCheck(dob) && expiryCheck.toIntOrNull() == mrzCheck(expiry)
        val mrzName = ls.firstNotNullOfOrNull { line -> mrzLine1.find(line)?.takeIf { line.startsWith("P") && line.contains("<<") } }?.let { m ->
            val parts = m.groupValues[2].split("<<").filter { it.isNotBlank() }
            val surname = parts.getOrNull(0).orEmpty().replace('<', ' ').trim()
            val given = parts.getOrNull(1).orEmpty().replace('<', ' ').trim()
            listOf(given, surname).filter { it.isNotBlank() }.joinToString(" ")
        }
        // 印刷区姓名与机读码一致（去掉空格比较）时用印刷区的写法
        val name = visualName?.takeIf { v -> mrzName == null || v.filter { it.isLetter() } == mrzName.filter { it.isLetter() } } ?: mrzName
        return ParsedId(
            fullName = name?.let(InputRules::idName)?.trim()?.ifBlank { null },
            idNumber = InputRules.idNumber(if (ok || visualNumber == null) number else visualNumber),
            idType = IdType.PASSPORT,
            gender = when (sex) { "M" -> Gender.MALE; "F" -> Gender.FEMALE; else -> sexOf(visualSex) },
            birthDate = yymmdd(dob, past = true) ?: dateAfter(raw, "DATE OF BIRTH", "TARIKH LAHIR"),
            passportExpiry = yymmdd(expiry, past = false) ?: dateAfter(raw, "DATE OF EXPIRY", "TARIKH TAMAT"),
            checksumOk = ok,
            nationality = visualNationality ?: countryNames[nat] ?: nat.ifBlank { null },
            birthPlace = birthPlace,
        )
    }

    /** 护照性别：L-M / M → 男，P-F / F → 女。 */
    private fun sexOf(v: String?): Gender? {
        val u = v?.uppercase()?.replace(" ", "") ?: return null
        return when {
            u.startsWith("L") || u == "M" || u.endsWith("-M") || u.contains("MALE") && !u.contains("FEMALE") -> Gender.MALE
            u.startsWith("P") || u == "F" || u.endsWith("-F") || u.contains("FEMALE") -> Gender.FEMALE
            else -> null
        }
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
            val pc = block.indexOfFirst { postcodeToken.containsMatchIn(it) }
            // 邮编所在行之后最多再取一行（州），避免把下一项内容当成地址
            val lines = if (pc >= 0) block.take(minOf(block.size, pc + 2)) else block.take(4)
            val keep = if (pc >= 0 && pc + 1 < lines.size && malaysianStates.none { lines[pc + 1].uppercase().contains(it) } &&
                malaysianStates.any { lines[pc].uppercase().contains(it) }) lines.take(pc + 1) else lines
            splitAddress(keep).copy(country = "MALAYSIA")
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
    address = p.address?.let { address.mergeFrom(it) } ?: address.let { a ->
        // 护照：出生地是马来西亚州名时预填州（居住地址如不同请自行修改），国籍预填国家
        a.copy(
            state = a.state.ifBlank { p.birthPlace?.takeIf { DocumentParsers.isMalaysianState(it) }.orEmpty() },
            country = a.country.ifBlank { p.nationality.orEmpty() },
        )
    },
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
