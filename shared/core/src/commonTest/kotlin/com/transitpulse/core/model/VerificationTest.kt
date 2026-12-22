package com.transitpulse.core.model

import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VerificationTest {
    private val today = LocalDate(2026, 12, 5)

    @Test
    fun inputRules() {
        assertTrue(InputRules.nicknameValid("阿明 Ah Ming 88"))
        assertFalse(InputRules.nicknameValid("阿明!"))
        assertFalse(InputRules.nicknameValid("阿明，你好"))
        assertFalse(InputRules.nicknameValid("  "))
        assertEquals("阿明你好", InputRules.nickname("阿明，你好!"))
        assertEquals("TAN AH MING", InputRules.idName("tan  ah-ming1"))
        assertEquals("A1234567", InputRules.idNumber("a1234-567"))
        assertEquals(IdType.PASSPORT, InputRules.idType("A1234567"))
        assertEquals(IdType.MYKAD, InputRules.idType("900101145677"))
        assertNull(InputRules.idType(""))
        assertEquals("XingChen Tours 2", InputRules.companyNameEn("Xing-Chen Tours 2星"))
        assertEquals("202401012345", InputRules.ssm("2024 0101 2345 99"))
        assertEquals("LEVEL 8, UNIT 8-1 JALAN", InputRules.upperAddress("Level 8, Unit 8-1 中文Jalan"))
        assertTrue(InputRules.websiteValid("www.xingchen.my"))
        assertFalse(InputRules.websiteValid("not a site"))
    }

    @Test
    fun allowedMobiles() {
        assertEquals(listOf("+60", "+65", "+86", "+852"), PhoneNumbers.mobileDialCodes.map { it.dial })
        assertEquals("+60123456789", PhoneNumbers.toAllowedMobile("+60", "012-345 6789"))
        assertNull(PhoneNumbers.toAllowedMobile("+60", "+14155550100"))     // 粘贴其他国家号码
        assertTrue(PhoneNumbers.isAllowedMobile("+85291234567"))
    }

    @Test
    fun myKadDerivesBirthDateAndGender() {
        assertEquals(LocalDate(1990, 1, 1), MyKad.birthDate("900101145677", today))
        assertEquals(LocalDate(2000, 2, 2), MyKad.birthDate("000202105678", today))
        assertNull(MyKad.birthDate("901301145677", today))
        assertEquals(Gender.MALE, MyKad.gender("900101145677"))
        assertEquals(Gender.FEMALE, MyKad.gender("000202105678"))
        assertEquals("900101-14-5677", MyKad.format("900101145677"))
        val form = KycForm(idNumber = "900101145677").withMyKadDerived()
        assertEquals(LocalDate(1990, 1, 1), form.birthDate)
        assertEquals(Gender.MALE, form.gender)
    }

    @Test
    fun parsesMyKadText() {
        val text = """
            KAD PENGENALAN
            MALAYSIA
            900101-14-5677
            TAN AH MING
            NO 12 JALAN SS2/24
            TAMAN SEA
            47300 PETALING JAYA
            SELANGOR
            WARGANEGARA
            LELAKI
        """.trimIndent()
        val p = assertNotNull(DocumentParsers.parseIdentity(text))
        assertEquals("900101145677", p.idNumber)
        assertEquals("TAN AH MING", p.fullName)
        assertEquals(Gender.MALE, p.gender)
        assertEquals(LocalDate(1990, 1, 1), p.birthDate)
        val a = assertNotNull(p.address)
        assertEquals("47300", a.postcode)
        assertEquals("PETALING JAYA", a.city)
        assertEquals("SELANGOR", a.state)
        assertEquals("TAMAN SEA", a.garden)
        assertEquals("NO 12", a.unit)
        assertEquals("JALAN SS2/24", a.street)
    }

    @Test
    fun parsesMyKadWithOcrNoise() {
        // 真实拍照常见：号码里 O / I / S 误认、表头混在一行、长名字折两行、国籍与性别接在行尾
        val text = """
            MyKad
            KAD PENGENALAN MALAYSIA IDENTITY CARD
            85O7I2-1O-5S38
            MUHAMMAD AMIR HAKIMI BIN
            ABDUL RAHMAN
            LOT 1234 JALAN KENANGA 3
            KAMPUNG BARU
            50300 KUALA LUMPUR
            W.PERSEKUTUAN(KL) WARGANEGARA
            ISLAM LELAKI
        """.trimIndent()
        val p = assertNotNull(DocumentParsers.parseIdentity(text))
        assertEquals("850712105538", p.idNumber)
        assertEquals("MUHAMMAD AMIR HAKIMI BIN ABDUL RAHMAN", p.fullName)
        assertEquals(LocalDate(1985, 7, 12), p.birthDate)
        assertEquals(Gender.FEMALE, p.gender)
        val a = assertNotNull(p.address)
        assertEquals("50300", a.postcode)
        assertEquals("KUALA LUMPUR", a.state)
    }

    @Test
    fun parsesMyKadNameNotMergedWithAddress() {
        val text = """
            KAD PENGENALAN
            MALAYSIA
            020304-07-1234 WARGANEGARA
            LIM MEI LING
            TAMAN BUKIT INDAH
            81200 JOHOR BAHRU
            JOHOR
            PEREMPUAN
        """.trimIndent()
        val p = assertNotNull(DocumentParsers.parseIdentity(text))
        assertEquals("020304071234", p.idNumber)
        assertEquals("LIM MEI LING", p.fullName)
        assertEquals(LocalDate(2002, 3, 4), p.birthDate)
        val a = assertNotNull(p.address)
        assertEquals("81200", a.postcode)
        assertEquals("JOHOR", a.state)
        assertEquals("TAMAN BUKIT INDAH", a.garden)
    }

    @Test
    fun parsesMyKadRealLayoutWithWatermark() {
        // 按真实卡面版式（虚构资料）：底纹细字混进各行、门牌只有 “NO”、相片下方还有一个小号码
        val text = """
            KAD PENGENALAN
            MALAYSIA
            IDENTITY CARD
            MyKad
            040215-01-0123
            LEE WEI JIE SIAKERAJAANMAL
            NO
            JALAN MAWAR 4/6 AYSIAKERAJAAN
            TAMAN MAWAR
            81000 KULAI
            JOHOR
            040215-01-0123
            WARGANEGARA
            LELAKI
        """.trimIndent()
        val p = assertNotNull(DocumentParsers.parseMyKad(text))
        assertEquals("040215010123", p.idNumber)
        assertEquals("LEE WEI JIE", p.fullName)
        assertEquals(Gender.MALE, p.gender)
        assertEquals(LocalDate(2004, 2, 15), p.birthDate)
        val a = assertNotNull(p.address)
        assertEquals("JALAN MAWAR 4/6", a.street)
        assertEquals("TAMAN MAWAR", a.garden)
        assertEquals("81000", a.postcode)
        assertEquals("KULAI", a.city)
        assertEquals("JOHOR", a.state)
    }

    @Test
    fun parsesMalaysianPassportLayout() {
        // 按马来西亚护照资料页版式（虚构资料，机读码校验位正确）
        val c = DocumentParsers::mrzCheck
        val mrz2 = "A12345674" + c("A12345674") + "MYS" + "040215" + c("040215") + "M" + "280729" + c("280729") + "040215010123<<" + "00"
        val text = """
            MALAYSIA
            Pasport / Passport
            Jenis / Type
            P
            Kod Negara / Country Code
            MYS
            No. Pasport / Passport No.
            A12345674
            Nama / Name
            LEE WEI JIE
            Warganegara / Nationality
            MALAYSIA
            No. Pengenalan / Identity No.
            040215010123
            Tarikh Lahir / Date of Birth
            15 FEB 2004
            Tempat Lahir / Place of Birth
            JOHOR
            Jantina / Sex
            L-M
            Tinggi / Height
            170 cm
            Tarikh Dikeluarkan / Date of Issue
            04 APR 2023
            Tarikh Tamat / Date of Expiry
            29 JUL 2028
            P<MYSLEE<WEI<JIE<<<<<<<<<<<<<<<<<<<<<<<<<<<<<
            $mrz2
        """.trimIndent()
        val p = assertNotNull(DocumentParsers.parsePassport(text))
        assertEquals("A12345674", p.idNumber)
        assertEquals(IdType.PASSPORT, p.idType)
        assertEquals("LEE WEI JIE", p.fullName)
        assertEquals(Gender.MALE, p.gender)
        assertEquals(LocalDate(2004, 2, 15), p.birthDate)
        assertEquals(LocalDate(2028, 7, 29), p.passportExpiry)
        assertEquals("MALAYSIA", p.nationality)
        assertEquals("JOHOR", p.birthPlace)
        assertTrue(p.checksumOk)
        val form = KycForm().fillFrom(p)
        assertEquals("JOHOR", form.address.state)
        assertEquals("MALAYSIA", form.address.country)
    }

    @Test
    fun parsesPassportVisualZoneWithoutMrz() {
        val text = """
            Pasport / Passport
            No. Pasport / Passport No.
            A1234567
            Nama / Name
            SITI AMINAH BINTI ALI
            Tarikh Lahir / Date of Birth
            01 MAR 1990
            Jantina / Sex
            P-F
            Tarikh Tamat / Date of Expiry
            10 JAN 2030
        """.trimIndent()
        val p = assertNotNull(DocumentParsers.parsePassport(text))
        assertEquals("A1234567", p.idNumber)
        assertEquals("SITI AMINAH BINTI ALI", p.fullName)
        assertEquals(Gender.FEMALE, p.gender)
        assertEquals(LocalDate(1990, 3, 1), p.birthDate)
        assertEquals(LocalDate(2030, 1, 10), p.passportExpiry)
    }

    @Test
    fun parsesPassportMrzWithChecksums() {
        val text = """
            PASSPORT
            P<UTOERIKSSON<<ANNA<MARIA<<<<<<<<<<<<<<<<<<<
            L898902C36UTO7408122F1204159ZE184226B<<<<<10
        """.trimIndent()
        val p = assertNotNull(DocumentParsers.parseIdentity(text))
        assertEquals(IdType.PASSPORT, p.idType)
        assertEquals("L898902C3", p.idNumber)
        assertEquals("ANNA MARIA ERIKSSON", p.fullName)
        assertEquals(Gender.FEMALE, p.gender)
        assertEquals(LocalDate(1974, 8, 12), p.birthDate)
        assertEquals(LocalDate(2012, 4, 15), p.passportExpiry)
        assertTrue(p.checksumOk)
        val bad = assertNotNull(DocumentParsers.parsePassport(text.replace("7408122", "7408123")))
        assertFalse(bad.checksumOk)
    }

    @Test
    fun parsesDates() {
        assertEquals(listOf(LocalDate(2027, 3, 1), LocalDate(2026, 12, 31), LocalDate(2027, 1, 15)),
            DocumentParsers.dates("01/03/2027 to 2026-12-31, 15 JAN 2027"))
        assertEquals(LocalDate(2027, 8, 9), DocumentParsers.parseDate("Tarikh Tamat: 09 Ogos 2027"))
        assertNull(DocumentParsers.parseDate("31/02/2027"))
    }

    @Test
    fun parsesVehicleDocuments() {
        val card = DocumentParsers.parseVehicleCard("""
            SIJIL PEMILIKAN KENDERAAN
            No. Pendaftaran: VXA 1234
            No. Sijil: ABC12345
            Buatan/Nama Model: TOYOTA ALPHARD 2.5
            Jenis Badan: MPV
            Bahan Bakar: PETROL
        """.trimIndent())
        assertEquals("VXA 1234", card.plateNumber)
        assertEquals("ABC12345", card.vehicleCardNo)
        assertEquals("TOYOTA", card.brand)
        assertEquals("ALPHARD 2.5", card.model)
        assertEquals("MPV", card.bodyType)
        assertEquals(FuelType.PETROL, card.fuelType)

        val roadTax = DocumentParsers.parseRoadTax("LESEN KENDERAAN MOTOR\nNo. Kenderaan: VXA 1234\nTempoh: 10/01/2026 - 09/01/2027")
        assertEquals(LocalDate(2027, 1, 9), roadTax.roadTaxExpiry)
        val insurance = DocumentParsers.parseInsurance("Period of Insurance\nFrom 01-Jan-2026 to 31-Dec-2026\nExpiry Date: 31/12/2026")
        assertEquals(LocalDate(2026, 12, 31), insurance.insuranceExpiry)

        val form = VehicleVerificationForm().fillFrom(card).fillFrom(roadTax).fillFrom(insurance)
        assertEquals("VXA 1234", form.plateNumber)
        assertEquals(LocalDate(2027, 1, 9), form.roadTaxExpiry)
        assertEquals(LocalDate(2026, 12, 31), form.insuranceExpiry)
        assertEquals("diesel", Json.parseToJsonElement(VehicleVerificationForm(fuelType = FuelType.DIESEL).toJson().toString())
            .let { (it as kotlinx.serialization.json.JsonObject)["fuel_type"]!!.jsonPrimitive.content.lowercase() })
    }

    @Test
    fun parsesKbis() {
        val p = DocumentParsers.parseKbis("""
            COMPANY PROFILE
            Company Name : XING CHEN TOURS SDN. BHD.
            Registration No : 202401012345 (1234567-A)
            Registration Date : 01-01-2024
            Commencement Date : 15/01/2024
            Expiry Date : 31/12/2027
            Business Address :
            LEVEL 8, UNIT 8-1
            JALAN AMPANG
            50450 KUALA LUMPUR
            WILAYAH PERSEKUTUAN
        """.trimIndent())
        assertEquals("202401012345", p.ssmNo)
        assertEquals("XING CHEN TOURS SDN BHD", p.nameEn)
        assertEquals(LocalDate(2024, 1, 1), p.registrationDate)
        assertEquals(LocalDate(2024, 1, 15), p.businessStartDate)
        assertEquals(LocalDate(2027, 12, 31), p.registrationExpiryDate)
        val a = assertNotNull(p.address)
        assertEquals("50450", a.postcode)
        assertEquals("KUALA LUMPUR", a.city)
        assertEquals("WILAYAH PERSEKUTUAN", a.state)
        assertEquals("MALAYSIA", a.country)
        val form = CompanyProfileForm().fillFrom(p)
        assertEquals("JALAN AMPANG", form.address.street)
        assertEquals("LEVEL 8, UNIT 8-1", form.address.unit)
    }

    private fun assertStellar(p: DocumentParsers.ParsedCompany) {
        assertEquals("STELLAR ELITE ENTERPRISE", p.nameEn)
        assertEquals("202603215560", p.ssmNo)
        assertEquals(LocalDate(2026, 3, 12), p.businessStartDate)
        assertEquals(LocalDate(2026, 8, 14), p.registrationDate)
        assertEquals(LocalDate(2027, 8, 13), p.registrationExpiryDate)
        val a = assertNotNull(p.address)
        assertEquals("NO1603", a.unit)
        assertEquals("JALAN SRI PUTRI 4/6", a.street)
        assertEquals("TAMAN PUTRI", a.garden)
        assertEquals("81000", a.postcode)
        assertEquals("KULAI", a.city)
        assertEquals("JOHOR", a.state)
        assertEquals("MALAYSIA", a.country)
    }

    private val ssmHeader = """
        SURUHANJAYA SYARIKAT MALAYSIA
        COMPANIES COMMISSION OF MALAYSIA
        SUNGGUHPUN SEGALA USAHA TELAH DIAMBIL UNTUK MEMASTIKAN MAKLUMAT YANG DIBERI ADALAH BETUL DAN
        KEMASKINI PENDAFTAR PERNIAGAAN TIDAK BOLEH DIPERTANGGUNGKAN BAGI SEBARANG KERUGIAN KERANA MAKLUMAT
        YANG TERSILAP ATAU TERTINGGAL
        ** MAKLUMAT PERNIAGAAN **
    """.trimIndent()
    private val ssmFooter = """
        ** JENIS PERNIAGAAN **
        RETAIL SALE OF COMPUTERS, COMPUTER EQUIPMENT OF PRODUCT OVER THE INTERNET SUCH AS KEYBOARD, EARPHONE,
        MOUSE
        ** MAKLUMAT CAWANGAN **
        *** TIADA CAWANGAN ***
        UserID : EZBIZ Tarikh :Sat Aug 15 13:32:22 MYT 2026 1 / 2
    """.trimIndent()

    @Test
    fun parsesSsmBusinessInfoSameLine() {
        assertStellar(DocumentParsers.parseKbis(ssmHeader + "\n" + """
            NAMA PERNIAGAAN : STELLAR ELITE ENTERPRISE
            NO PENDAFTARAN : 202603215560 (003879535-K)
            ALAMAT UTAMA PERNIAGAAN : NO1603, JALAN SRI PUTRI 4/6, TAMAN PUTRI
            81000 KULAI
            JOHOR
            BENTUK PERNIAGAAN : PEMILIKAN TUNGGAL
            TARIKH MULA BERNIAGA : 12-03-2026
            TARIKH  PENDAFTARAN : 14-08-2026
            TARIKH LUPUT  PENDAFTARAN : 13-08-2027
            STATUS : AKTIF
        """.trimIndent() + "\n" + ssmFooter))
    }

    @Test
    fun parsesSsmBusinessInfoColumns() {
        // Vision 常把两栏表格读成“先全部标签、再全部值”
        assertStellar(DocumentParsers.parseKbis(ssmHeader + "\n" + """
            NAMA PERNIAGAAN
            NO PENDAFTARAN
            ALAMAT UTAMA PERNIAGAAN
            BENTUK PERNIAGAAN
            TARIKH MULA BERNIAGA
            TARIKH PENDAFTARAN
            TARIKH LUPUT PENDAFTARAN
            STATUS
            : STELLAR ELITE ENTERPRISE
            : 202603215560 (003879535-K)
            : NO1603, JALAN SRI PUTRI 4/6, TAMAN PUTRI
            81000 KULAI
            JOHOR
            : PEMILIKAN TUNGGAL
            : 12-03-2026
            : 14-08-2026
            : 13-08-2027
            : AKTIF
        """.trimIndent() + "\n" + ssmFooter))
    }

    @Test
    fun parsesSsmBusinessInfoWithoutColons() {
        // 冒号被单独识别、值没有冒号前缀时，靠号码 / 邮编 / 日期大小兜底
        assertStellar(DocumentParsers.parseKbis(ssmHeader + "\n" + """
            NAMA PERNIAGAAN
            NO PENDAFTARAN
            ALAMAT UTAMA PERNIAGAAN
            BENTUK PERNIAGAAN
            TARIKH MULA BERNIAGA
            TARIKH PENDAFTARAN
            TARIKH LUPUT PENDAFTARAN
            STATUS
            STELLAR ELITE ENTERPRISE
            202603215560 (003879535-K)
            NO1603, JALAN SRI PUTRI 4/6, TAMAN PUTRI
            81000 KULAI
            JOHOR
            PEMILIKAN TUNGGAL
            12-03-2026
            14-08-2026
            13-08-2027
            AKTIF
        """.trimIndent() + "\n" + ssmFooter))
    }

    @Test
    fun placeComponentsToAddress() {
        val details = Json.decodeFromString<PlaceDetails>("""
            {"formattedAddress":"8, Jalan Ampang, 50450 Kuala Lumpur, Malaysia","components":[
              {"longText":"8","shortText":"8","types":["street_number"]},
              {"longText":"Jalan Ampang","shortText":"Jln Ampang","types":["route"]},
              {"longText":"Kampung Baru","shortText":"Kampung Baru","types":["sublocality_level_1","sublocality","political"]},
              {"longText":"Kuala Lumpur","shortText":"KL","types":["locality","political"]},
              {"longText":"Federal Territory of Kuala Lumpur","shortText":"WP","types":["administrative_area_level_1","political"]},
              {"longText":"50450","shortText":"50450","types":["postal_code"]},
              {"longText":"Malaysia","shortText":"MY","types":["country","political"]}]}
        """.trimIndent())
        val a = PlaceAddress.from(details)
        assertEquals("8 Jalan Ampang", a.street)
        assertEquals("Kampung Baru", a.garden)
        assertEquals("Kuala Lumpur", a.city)
        assertEquals("50450", a.postcode)
        assertEquals("Malaysia", a.country)
        val merged = AddressForm(unit = "Unit 8-1").mergeFrom(a).upper()
        assertEquals("UNIT 8-1", merged.unit)
        assertEquals("8 JALAN AMPANG", merged.street)
        assertEquals("FEDERAL TERRITORY OF KUALA LUMPUR", merged.state)
    }

    @Test
    fun kycFormJsonAndDecoding() {
        val form = KycForm(fullName = "ALI BIN ABU", idNumber = "A1234567", gender = Gender.MALE,
            birthDate = LocalDate(1995, 5, 5), passportExpiry = LocalDate(2030, 1, 1), dialCode = "+65", localPhone = "9123 4567")
        val json = form.toJson()
        assertEquals("+6591234567", json["phone"]!!.jsonPrimitive.content)
        assertEquals("2030-01-01", json["passport_expiry"]!!.jsonPrimitive.content)
        assertEquals("", KycForm(idNumber = "900101145677", passportExpiry = LocalDate(2030, 1, 1)).toJson()["passport_expiry"]!!.jsonPrimitive.content)
        val k = Json { ignoreUnknownKeys = true }.decodeFromString<KycProfile>(
            """{"user_id":"u","id_type":"passport","id_number":"A1234567","status":"verified","issues":[],"phone":"+85291234567","extra":1}""",
        )
        assertEquals(VerificationStatus.VERIFIED, k.status)
        val back = KycForm.from(k)
        assertEquals("+852", back.dialCode)
        assertEquals("91234567", back.localPhone)
    }

    @Test
    fun vehicleValidity() {
        val v = VehicleVerification(id = "v", plateNumber = "VXA 1", status = VerificationStatus.VERIFIED,
            roadTaxExpiry = LocalDate(2026, 12, 5), insuranceExpiry = LocalDate(2027, 1, 1))
        assertTrue(v.valid(today))
        assertFalse(v.copy(roadTaxExpiry = LocalDate(2026, 12, 4)).valid(today))
        assertFalse(v.copy(status = VerificationStatus.REJECTED).valid(today))
        assertEquals(-1, LocalDate(2026, 12, 4).daysFrom(today))
    }

    private fun assertParts(a: PlaceAddress, unit: String, street: String, garden: String, postcode: String, city: String, state: String) {
        assertEquals(unit, a.unit, "门牌"); assertEquals(street, a.street, "街道"); assertEquals(garden, a.garden, "花园")
        assertEquals(postcode, a.postcode, "邮编"); assertEquals(city, a.city, "市"); assertEquals(state, a.state, "州")
    }

    @Test
    fun splitsFullAddressInAnyShape() {
        val expect = { a: PlaceAddress -> assertParts(a, "NO1603", "JALAN SRI PUTRI 4/6", "TAMAN PUTRI", "81000", "KULAI", "JOHOR") }
        expect(DocumentParsers.splitAddress("NO1603, JALAN SRI PUTRI 4/6, TAMAN PUTRI, 81000 KULAI, JOHOR"))
        expect(DocumentParsers.splitAddress("NO1603, JALAN SRI PUTRI 4/6, TAMAN PUTRI 81000 KULAI JOHOR"))
        expect(DocumentParsers.splitAddress("NO1603 JALAN SRI PUTRI 4/6 TAMAN PUTRI 81000 KULAI JOHOR"))
        expect(DocumentParsers.splitAddress("no1603, jalan sri putri 4/6,\ntaman putri\n81000 kulai\njohor"))
        expect(DocumentParsers.splitAddress(listOf("NO1603, JALAN SRI PUTRI 4/6, TAMAN PUTRI", "81000 KULAI", "JOHOR")))
    }

    @Test
    fun splitsOtherMalaysianAddresses() {
        assertParts(DocumentParsers.splitAddress("12, JALAN TAMAN MELATI 3, 53100 KUALA LUMPUR, W.PERSEKUTUAN"),
            "12", "JALAN TAMAN MELATI 3", "", "53100", "KUALA LUMPUR", "W.PERSEKUTUAN")
        assertParts(DocumentParsers.splitAddress("LOT 5 KAMPUNG BARU 50300 KUALA LUMPUR"),
            "LOT 5", "", "KAMPUNG BARU", "50300", "KUALA LUMPUR", "KUALA LUMPUR")
        assertParts(DocumentParsers.splitAddress("LEVEL 8, UNIT 8-1, JALAN AMPANG, 50450 KUALA LUMPUR"),
            "LEVEL 8, UNIT 8-1", "JALAN AMPANG", "", "50450", "KUALA LUMPUR", "KUALA LUMPUR")
        assertParts(DocumentParsers.splitAddress("2A, LORONG 3, TAMAN SENTOSA, 41200 KLANG, SELANGOR"),
            "2A", "LORONG 3", "TAMAN SENTOSA", "41200", "KLANG", "SELANGOR")
    }

    @Test
    fun parsesSsmAddressOnOneLine() {
        assertStellar(DocumentParsers.parseKbis(ssmHeader + "\n" + """
            NAMA PERNIAGAAN : STELLAR ELITE ENTERPRISE
            NO PENDAFTARAN : 202603215560 (003879535-K)
            ALAMAT UTAMA PERNIAGAAN : NO1603, JALAN SRI PUTRI 4/6, TAMAN PUTRI, 81000 KULAI, JOHOR
            BENTUK PERNIAGAAN : PEMILIKAN TUNGGAL
            TARIKH MULA BERNIAGA : 12-03-2026
            TARIKH PENDAFTARAN : 14-08-2026
            TARIKH LUPUT PENDAFTARAN : 13-08-2027
        """.trimIndent() + "\n" + ssmFooter))
    }
}
