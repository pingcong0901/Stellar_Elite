package com.transitpulse.core.model

import com.transitpulse.core.data.dbValue
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ComplianceTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun urlEncodingMatchesEncodeUriComponent() {
        assertEquals("Jalan%20Ampang%2C%20KL", UrlText.encode("Jalan Ampang, KL"))
        assertEquals("%E5%90%89%E9%9A%86%E5%9D%A1", UrlText.encode("吉隆坡"))
        assertEquals("a-b_c.d!~*'()", UrlText.encode("a-b_c.d!~*'()"))
    }

    @Test
    fun telLinksKeepDigitsAndLeadingPlus() {
        assertEquals("tel:+60123456789", ExternalLinks.tel("+60 12-345 6789"))
        assertEquals("tel:999", ExternalLinks.tel(ExternalLinks.EMERGENCY_MY))
        assertNull(ExternalLinks.tel("  "))
        assertNull(ExternalLinks.tel("ab"))
    }

    @Test
    fun navigationPrefersCoordinates() {
        assertEquals("https://www.google.com/maps/dir/?api=1&destination=3.14%2C101.69", ExternalLinks.navigate("KLCC", 3.14, 101.69))
        assertEquals("https://www.google.com/maps/dir/?api=1&destination=KLIA%20T1", ExternalLinks.navigate(" KLIA T1 "))
        assertNull(ExternalLinks.navigate(null))
        assertNull(ExternalLinks.navigate(""))
    }

    @Test
    fun platformContactLinks() {
        assertEquals("https://wa.me/601167936058", PlatformContact.whatsappUrl())
        assertEquals("mailto:support@stellartechstudio.com?subject=a%20b", PlatformContact.mailto(PlatformContact.SUPPORT_EMAIL, "a b"))
    }

    @Test
    fun csvEscapingAndFormulaInjection() {
        assertEquals("plain", CsvExport.escape("plain"))
        assertEquals("\"a,b\"", CsvExport.escape("a,b"))
        assertEquals("\"say \"\"hi\"\"\"", CsvExport.escape("say \"hi\""))
        assertEquals("\"line1\nline2\"", CsvExport.escape("line1\nline2"))
        assertEquals("'=HYPERLINK(1)", CsvExport.escape("=HYPERLINK(1)"))
        assertEquals("-12.5", CsvExport.escape("-12.5"))     // 负数不是公式
        assertEquals("", CsvExport.escape(null))
        val csv = CsvExport.build(listOf("订单号", "金额"), listOf(listOf("T01", "1,200")))
        assertTrue(csv.startsWith(CsvExport.BOM))
        assertEquals("﻿订单号,金额\r\nT01,\"1,200\"\r\n", csv)
    }

    @Test
    fun reportCsvIncludesOutstanding() {
        val row = ReportRow("total", "", "", "MYR", 3, 2, 0, 1000.0, 600.0, 17.5, 150)
        val csv = CsvExport.report(listOf(row), listOf("d", "l", "c", "b", "done", "x", "rev", "col", "out", "exp", "km"), { "总计" }, { "全部" })
        assertEquals("总计,全部,MYR,3,2,0,1000,600,400,17.5,150", csv.lines()[1].trimEnd('\r'))
    }

    @Test
    fun decodeLegalAndAudit() {
        val doc = json.decodeFromString<LegalDocument>(
            """{"code":"eula","doc_no":16,"version":"V1.0","effective_on":"2026-12-04","title_zh":"终端用户许可协议","title_en":"EULA",
               "audience":"end_user","required_for":["company_admin","driver"],"body_zh":"正文","body_en":null}""",
        )
        assertEquals("正文", doc.body(LegalLanguage.EN))
        assertEquals("正文", doc.body(LegalLanguage.MS))
        assertFalse(doc.hasTranslation(LegalLanguage.EN))
        assertEquals("EULA", doc.title(LegalLanguage.EN))
        assertEquals("EULA", doc.title(LegalLanguage.MS))     // 没有马来文标题时用英文
        val full = doc.copy(bodyEn = "Body", bodyMs = "Isi", titleMs = "Perjanjian")
        assertEquals("Isi", full.body(LegalLanguage.MS))
        assertEquals("Perjanjian", full.title(LegalLanguage.MS))
        assertEquals("正文", full.body(LegalLanguage.ZH))

        val entry = json.decodeFromString<AuditEntry>(
            """{"id":5,"at":"2026-12-04T10:00:00Z","actor_id":null,"actor_name":null,"entity":"vehicles","entity_id":"JAA 1",
               "action":"update","changes":{"color":[null,"黑"],"seats":[7,8]}}""",
        )
        assertEquals(listOf("color", "seats"), entry.changedFields)
        assertEquals("color: null → 黑；seats: 7 → 8", entry.changeSummary())
    }

    @Test
    fun legalLanguageFollowsSystem() {
        assertEquals(LegalLanguage.ZH, LegalLanguage.resolve("zh", AppLanguage.ZH))
        assertEquals(LegalLanguage.MS, LegalLanguage.resolve("ms", AppLanguage.EN))
        assertEquals(LegalLanguage.EN, LegalLanguage.resolve("en", AppLanguage.EN))
        assertEquals(LegalLanguage.EN, LegalLanguage.resolve("fr", AppLanguage.EN))
        assertEquals(LegalLanguage.ZH, LegalLanguage.resolve("ms", AppLanguage.ZH))   // 用户手动选中文界面
        assertEquals("dark", Json.encodeToString(ThemePreference.serializer(), ThemePreference.DARK).trim('"'))
    }

    @Test
    fun companyDefaultsAndEnums() {
        assertEquals("driver_agreement", CompanyDocumentKind.DRIVER_AGREEMENT.dbValue())
        assertEquals("invite_only", CustomerChannel.INVITE_ONLY.dbValue())
        assertTrue(CompanyDocumentKind.DRIVER_AGREEMENT.forDrivers)
        assertFalse(CompanyDocumentKind.PASSENGER_TERMS.forDrivers)
        assertEquals(listOf("end_user_privacy", "eula"), SignupConsent.codesFor(companySignUp = false))
        assertEquals("终端用户许可协议（EULA）", SignupConsent.fallbackTitle("eula", LegalLanguage.ZH))
        assertEquals("Perjanjian Pemprosesan Data (DPA)", SignupConsent.fallbackTitle("dpa", LegalLanguage.MS))
        SignupConsent.codesFor(true).plus(SignupConsent.codesFor(false)).forEach { code ->
            LegalLanguage.entries.forEach { assertTrue(SignupConsent.fallbackTitle(code, it) != code, "$code 缺少备用标题") }
        }
        val company = json.decodeFromString<Company>(
            """{"id":"c","code":"STAR","name_zh":"星","name_en":"Star","join_code":"ABC","subscription_ends_at":"2026-12-31T00:00:00Z"}""",
        )
        assertFalse(company.cancelAtPeriodEnd)
        assertEquals(CustomerChannel.OFF, company.customerChannel)
    }

    @Test
    fun companyRoles() {
        val owner = json.decodeFromString<Profile>("""{"id":"u","role":"admin","company_id":"c","company_role":"owner"}""")
        assertTrue(owner.isCompanyOwner)
        val manager = owner.copy(companyRole = CompanyRole.MANAGER)
        assertFalse(manager.isCompanyOwner)
        val platform = json.decodeFromString<Profile>("""{"id":"p","role":"admin","company_id":null,"company_role":null}""")
        assertFalse(platform.isCompanyOwner)
        assertTrue(owner.copy(companyRole = null).isCompanyOwner)     // 迁移前的旧数据
        assertEquals(CompanyRole.MANAGER, json.decodeFromString<StaffMember>("""{"id":"m","email":"m@x"}""").companyRole)
    }

    @Test
    fun mapAppLinksAndWhatsapp() {
        assertEquals("https://www.google.com/maps/dir/?api=1&destination=3.1,101.6",
            ExternalLinks.navigateWith(ExternalLinks.MapApp.GOOGLE, "KLCC", 3.1, 101.6))
        assertEquals("https://maps.apple.com/?daddr=KLCC%20Tower",
            ExternalLinks.navigateWith(ExternalLinks.MapApp.APPLE, "KLCC Tower"))
        assertEquals("https://waze.com/ul?ll=3.1,101.6&navigate=yes",
            ExternalLinks.navigateWith(ExternalLinks.MapApp.WAZE, null, 3.1, 101.6))
        assertEquals("https://waze.com/ul?q=KLIA&navigate=yes", ExternalLinks.navigateWith(ExternalLinks.MapApp.WAZE, "KLIA"))
        assertEquals(null, ExternalLinks.navigateWith(ExternalLinks.MapApp.GOOGLE, " "))
        assertEquals("https://wa.me/60123456789", ExternalLinks.whatsapp("+60 12-345 6789"))
        assertEquals(null, ExternalLinks.whatsapp("123"))
    }
}
