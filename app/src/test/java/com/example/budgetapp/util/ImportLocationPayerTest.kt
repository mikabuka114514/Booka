package com.example.budgetapp.util

import org.junit.Assert.assertEquals
import org.junit.Test

class ImportLocationPayerTest {
    @Test
    fun locationAndPayerColumnsAreMapped() {
        val csv = "日期,收支,金额,分类,备注,位置,付款人\n" +
            "2026-01-01 12:00,支出,25.00,餐饮,午餐,望京店,我\n"
        val parsed = BookkeepingFileParser.parse(csv.toByteArray(), "test.csv")
        assertEquals(1, parsed.records.size)
        assertEquals("望京店", parsed.records[0].location)
        assertEquals("我", parsed.records[0].payerLabel)
    }

    @Test
    fun jsonLocationAndPayerAreMapped() {
        val json = """{"list":[{"date":"2026-01-01 12:00","type":"支出","amount":"25.00","category":"餐饮","remark":"午餐","location":"望京店","payer":"我"}]}"""
        val parsed = BookkeepingFileParser.parse(json.toByteArray(), "test.json")
        assertEquals(1, parsed.records.size)
        assertEquals("望京店", parsed.records[0].location)
        assertEquals("我", parsed.records[0].payerLabel)
    }
}
