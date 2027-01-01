package com.example.budgetapp.assets

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CardFaceCatalogTest {
    private fun loadBundledIndex(): Triple<String, List<CardFaceItem>, File> {
        val rootDir = findProjectRoot()
        val indexFile = File(rootDir, "app/src/main/assets/card_face_index.json")
        assertTrue("bundled index missing: ${indexFile.absolutePath}", indexFile.isFile)
        val root = JSONObject(indexFile.readText(Charsets.UTF_8))
        val cdnBase = root.getString("cdnBase")
        val arr = root.getJSONArray("items")
        val items = ArrayList<CardFaceItem>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            items.add(
                CardFaceItem(
                    key = o.getString("key"),
                    name = o.getString("name"),
                    bank = o.getString("bank"),
                    kind = o.getString("kind"),
                    category = o.getString("category"),
                    asset = o.optString("asset", ""),
                    thumb = o.optString("thumb", ""),
                    cdnThumb = o.getString("cdnThumb"),
                    cdnImage = o.getString("cdnImage"),
                    sha256 = o.getString("sha256"),
                    hot = o.getBoolean("hot"),
                    isBrand = o.getBoolean("isBrand")
                )
            )
        }
        return Triple(cdnBase, items, indexFile)
    }

    @Test
    fun catalogIsOnDemandOnlyWithNoBundledCardImages() {
        val (cdnBase, items, indexFile) = loadBundledIndex()
        assertTrue("cdnBase should be https", cdnBase.startsWith("https://"))
        assertEquals(497, items.size)
        assertEquals(497, items.map { it.key }.toSet().size)

        // 纯线上按需加载：索引不得引用本地打包 asset/thumb 路径
        assertTrue(items.all { it.asset.isEmpty() && it.thumb.isEmpty() })
        assertTrue(items.all { it.cdnThumb.isNotBlank() && it.cdnImage.isNotBlank() })
        assertTrue(items.all { !it.cdnThumb.startsWith("http") && !it.cdnImage.startsWith("http") })

        // APK 内不打包任何卡面图片目录，包体积零膨胀（仅约 185KB 索引 JSON）
        val cardAssetDir = File(indexFile.parentFile, "card_faces")
        assertTrue("bundled card_faces image directory must not exist in APK assets", !cardAssetDir.exists())
        assertTrue("index json should stay lightweight (<300KB)", indexFile.length() < 300 * 1024)
    }

    @Test
    fun filterWorksByCategoryAndQueryWithoutAcgSpecialCasing() {
        val (_, items, _) = loadBundledIndex()
        val all = CardFaceFilter.filter(items, "", CardFaceFilter.CATEGORY_ALL)
        assertEquals(items.size, all.size)

        val debit = CardFaceFilter.filter(items, "", CardFaceFilter.CATEGORY_DEBIT)
        val credit = CardFaceFilter.filter(items, "", CardFaceFilter.CATEGORY_CREDIT)
        val wallet = CardFaceFilter.filter(items, "", CardFaceFilter.CATEGORY_WALLET)
        assertTrue(debit.all { it.kind == "debit" })
        assertTrue(credit.all { it.kind == "credit" })
        assertTrue(wallet.all { it.kind in setOf("wallet", "invest", "loan") })
        assertTrue(debit.size > credit.size && credit.size > wallet.size)

        val cmb = CardFaceFilter.filter(items, "招商银行", CardFaceFilter.CATEGORY_ALL)
        assertTrue(cmb.size >= 10)
        assertTrue(cmb.all { it.bank == "招商银行" })

        val debitSearch = CardFaceFilter.filter(items, "储蓄卡", CardFaceFilter.CATEGORY_ALL)
        assertTrue(debitSearch.isNotEmpty() && debitSearch.all { it.kind == "debit" })
    }

    @Test
    fun codecRoundTripAndCardFaceItemBehavior() {
        val (_, items, _) = loadBundledIndex()
        val sample = items.first()
        val item = sample.copy(asset = "")
        assertEquals("catalog:${item.key}", item.cardFaceValue)
        assertNotNull(item)

        val v = CardFaceCodec.forKey("ccb_001")
        assertEquals("ccb_001", CardFaceCodec.catalogKeyOf(v))
        assertTrue(CardFaceCodec.isCatalog(v))
        assertFalse(CardFaceCodec.isDefault(v))
        assertTrue(CardFaceCodec.isDefault(CardFaceCodec.DEFAULT))
        assertEquals(null, CardFaceCodec.customFileNameOf(v))
    }

    @Test
    fun bankFilterCombinesWithCategoryAndQuery() {
        val (_, items, _) = loadBundledIndex()
        val cmbAll = CardFaceFilter.filter(items, "", CardFaceFilter.CATEGORY_ALL, "招商银行")
        assertTrue(cmbAll.isNotEmpty() && cmbAll.all { it.bank == "招商银行" })

        val cmbCredit = CardFaceFilter.filter(items, "", CardFaceFilter.CATEGORY_CREDIT, "招商银行")
        assertTrue(cmbCredit.isNotEmpty() && cmbCredit.size <= cmbAll.size && cmbCredit.all { it.bank == "招商银行" && it.kind == "credit" })

        val bocOnly = CardFaceFilter.filter(items, "中国银行", CardFaceFilter.CATEGORY_ALL, "中国银行")
        assertTrue(bocOnly.isNotEmpty() && bocOnly.all { it.bank == "中国银行" })
        assertEquals(items.size, CardFaceFilter.filter(items, "", CardFaceFilter.CATEGORY_ALL, null).size)
    }

    @Test
    fun catalogNamesAreRealNamesWithoutPlaceholderNumbers() {
        val (_, items, _) = loadBundledIndex()
        assertEquals(497, items.map { it.name }.toSet().size)
        val numberedPlaceholder = Regex("""(储蓄卡|信用卡)\s*\d+$""")
        for (item in items) {
            assertFalse("placeholder name remains for ${item.key}: ${item.name}", numberedPlaceholder.containsMatchIn(item.name))
            assertFalse("generic placeholder remains for ${item.key}: ${item.name}", item.name.endsWith("卡面"))
        }

        // 哔哩哔哩 / bilibili / B站 三种写法命中同一批联名卡
        for (bank in listOf("中国银行", "招商银行")) {
            val byBili = CardFaceFilter.filter(items, "bilibili", CardFaceFilter.CATEGORY_ALL, bank)
            val byCn = CardFaceFilter.filter(items, "哔哩哔哩", CardFaceFilter.CATEGORY_ALL, bank)
            val byBzhan = CardFaceFilter.filter(items, "B站", CardFaceFilter.CATEGORY_ALL, bank)
            assertTrue("bilibili search should find cards for $bank", byBili.size >= 4)
            assertEquals(byBili.map { it.key }.toSet(), byCn.map { it.key }.toSet())
            assertEquals(byBili.map { it.key }.toSet(), byBzhan.map { it.key }.toSet())
        }
        val cmbBili = CardFaceFilter.filter(items, "哔哩哔哩", CardFaceFilter.CATEGORY_ALL, "招商银行")
        assertTrue(cmbBili.any { it.name.contains("bilibili") })
        assertTrue(cmbBili.any { it.name.contains("哔哩哔哩") })
    }

    private fun findProjectRoot(): File {
        var dir = File(System.getProperty("user.dir")).absoluteFile
        while (true) {
            if (File(dir, "settings.gradle").isFile || File(dir, "settings.gradle.kts").isFile) {
                if (File(dir, "app").isDirectory) return dir
            }
            val parent = dir.parentFile
                ?: throw IllegalStateException("无法定位项目根目录：未找到包含 app 模块的 settings.gradle(.kts)")
            dir = parent
        }
    }
}
