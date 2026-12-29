package com.example.budgetapp.design

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BookaIconMappingTest {
    @Test
    fun mapsCoreNavigationAndActionSymbolsCaseInsensitively() {
        assertEquals("add", BookaIconMapping.resolveCouiIconKey("Add"))
        assertEquals("add", BookaIconMapping.resolveCouiIconKey("add"))
        assertEquals("delete", BookaIconMapping.resolveCouiIconKey("Delete"))
        assertEquals("back", BookaIconMapping.resolveCouiIconKey("ChevronBackward"))
        assertEquals("next", BookaIconMapping.resolveCouiIconKey("ChevronForward"))
        assertEquals("close", BookaIconMapping.resolveCouiIconKey("Close1"))
        assertEquals("search", BookaIconMapping.resolveCouiIconKey("Search"))
        assertEquals("pen", BookaIconMapping.resolveCouiIconKey("Edit"))
        assertEquals("setting", BookaIconMapping.resolveCouiIconKey("Settings"))
        assertEquals("setting_detail", BookaIconMapping.resolveCouiIconKey("MoreSettings"))
        assertEquals("dark_light", BookaIconMapping.resolveCouiIconKey("Theme"))
    }

    @Test
    fun mapsExpandedFilledCouiEquivalents() {
        assertEquals("microphone", BookaIconMapping.resolveCouiIconKey("Mic"))
        assertEquals("wallet", BookaIconMapping.resolveCouiIconKey("Wallet"))
        assertEquals("wallet_shield", BookaIconMapping.resolveCouiIconKey("InsuranceFinance"))
        assertEquals("lock", BookaIconMapping.resolveCouiIconKey("Lock"))
        assertEquals("shield_check", BookaIconMapping.resolveCouiIconKey("Security1"))
        assertEquals("users", BookaIconMapping.resolveCouiIconKey("Community"))
        assertEquals("book_open", BookaIconMapping.resolveCouiIconKey("Book"))
        assertEquals("grid", BookaIconMapping.resolveCouiIconKey("GridView"))
        assertEquals("bell", BookaIconMapping.resolveCouiIconKey("Notifications"))
        assertEquals("battery", BookaIconMapping.resolveCouiIconKey("BatteryPowerSavingMode"))
        assertEquals("transfer", BookaIconMapping.resolveCouiIconKey("AccountsSync"))
        assertEquals("ai", BookaIconMapping.resolveCouiIconKey("SuperXiaoai"))
        assertEquals("app_update", BookaIconMapping.resolveCouiIconKey("Update"))
        assertEquals("square_eye_closed", BookaIconMapping.resolveCouiIconKey("Hide"))
    }

    @Test
    fun leavesDomainSpecificSymbolsUnmappedToPreserveSemantics() {
        val domainOnly = listOf(
            "Copy", "Refresh", "Timer", "Date", "Months", "Years", "Weeks",
            "Car", "Store", "Discount", "Rocket", "Notes", "Tags",
            "BankCard", "Financial", "FingerprintFacePassword", "DigitalStatistics", "Report"
        )
        for (name in domainOnly) {
            assertNull("Expected $name to stay unmapped", BookaIconMapping.resolveCouiIconKey(name))
        }
        assertTrue(BookaIconMapping.mappedSymbolNames().size >= 50)
    }

    @Test
    fun selectsOutlinedForPlainChromeAndFilledForBadges() {
        // 工具栏/列表默认优先 Outlined
        assertTrue(!BookaIconMapping.shouldUseFilledVariant("delete", preferFilled = false))
        assertTrue(!BookaIconMapping.shouldUseFilledVariant("setting", preferFilled = false))
        assertTrue(!BookaIconMapping.shouldUseFilledVariant("back", preferFilled = false))
        // 徽章场景优先 Filled
        assertTrue(BookaIconMapping.shouldUseFilledVariant("delete", preferFilled = true))
        assertTrue(BookaIconMapping.shouldUseFilledVariant("setting", preferFilled = true))
        assertTrue(BookaIconMapping.shouldUseFilledVariant("camera", preferFilled = true))
        // 仅存在于 Filled 库的图标自动回退 Filled
        assertTrue(BookaIconMapping.shouldUseFilledVariant("wallet", preferFilled = false))
        assertTrue(BookaIconMapping.shouldUseFilledVariant("bell", preferFilled = false))
        // 仅存在于 Outlined 库的图标在徽章下保持 Outlined
        assertTrue(!BookaIconMapping.shouldUseFilledVariant("search", preferFilled = true))
        assertTrue(!BookaIconMapping.shouldUseFilledVariant("gift", preferFilled = true))
    }
}
