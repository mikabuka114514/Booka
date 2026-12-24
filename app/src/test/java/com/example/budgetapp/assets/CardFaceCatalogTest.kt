package com.example.budgetapp.assets

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CardFaceCatalogTest {

    private fun resolveAssetsDir(): File {
        val candidates = listOf(
            File("src/main/assets"),
            File("app/src/main/assets")
        )
        return candidates.firstOrNull { File(it, "card_face_index.json").isFile }
            ?: throw AssertionError("找不到 card_face_index.json，工作目录=${File(".").absolutePath}")
    }

    private fun loadIndex(): Pair<File, List<CardFaceItem>> {
        val assetsDir = resolveAssetsDir()
        val root = JSONObject(File(assetsDir, "card_face_index.json").readText(Charsets.UTF_8))
        assertEquals(1, root.getInt("version"))
        assertTrue(root.getString("cdnBase").startsWith("https://"))
        val arr = root.getJSONArray("items")
        val list = ArrayList<CardFaceItem>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            list.add(
                CardFaceItem(
                    key = o.getString("key"),
                    name = o.getString("name"),
                    bank = o.getString("bank"),
                    kind = o.getString("kind"),
                    category = o.getString("category"),
                    asset = o.getString("asset"),
                    thumb = o.getString("thumb"),
                    cdnThumb = o.getString("cdnThumb"),
                    cdnImage = o.getString("cdnImage"),
                    sha256 = o.optString("sha256", ""),
                    hot = o.getBoolean("hot"),
                    isBrand = o.getBoolean("isBrand")
                )
            )
        }
        return assetsDir to list
    }

    @Test
    fun catalog_hasEnoughCardsBanksAndUniqueKeys() {
        val (_, items) = loadIndex()
        assertTrue("索引卡面应不少于 500 张，实际 ${items.size}", items.size >= 500)
        assertEquals("key 必须唯一", items.size, items.map { it.key }.toSet().size)
        assertTrue("银行/品牌覆盖应不少于 55 个", items.map { it.bank }.toSet().size >= 55)
        for (it in items) {
            assertTrue(it.name.isNotBlank())
            assertTrue(it.bank.isNotBlank())
            assertFalse("不能出现未解析的 issuer_ 哈希目录名", it.bank.startsWith("issuer_"))
        }
    }

    @Test
    fun citicSkyAndFullCiticSetArePresent() {
        val (_, items) = loadIndex()
        val citic = items.filter { it.bank == "中信银行" }
        assertEquals("中信全套卡面应为 13 张", 13, citic.size)
        assertNotNull(items.firstOrNull { it.key == "provided:citic:sky:credit" && it.name == "中信蓝天" })
        assertNotNull(items.firstOrNull { it.key == "provided:citic:snow:debit" })
        assertNotNull(items.firstOrNull { it.key == "provided:citic:icar-platinum:credit" })
    }

    @Test
    fun everyReferencedAssetExistsOnDiskAndNoOrphanFiles() {
        val (assetsDir, items) = loadIndex()
        val cardDir = File(assetsDir, "card_faces")
        assertTrue(cardDir.isDirectory)
        val referenced = HashSet<String>()
        for (it in items) {
            for (fn in listOf(it.asset, it.thumb)) {
                if (fn.isNotEmpty()) {
                    assertFalse("资源名不能包含路径分隔符", fn.contains('/') || fn.contains('\\'))
                    val f = File(cardDir, fn)
                    assertTrue("索引引用的卡面资源不存在：$fn (${it.key})", f.isFile && f.length() > 0L)
                    referenced.add(fn)
                }
            }
            if (it.asset.isEmpty() && it.thumb.isEmpty()) {
                assertTrue("未内置离线图的条目必须提供云端缩略图：${it.key}", it.cdnThumb.isNotBlank())
                assertTrue("未内置离线图的条目必须提供云端原图：${it.key}", it.cdnImage.isNotBlank())
            }
            // 通用模板必须离线内置全图
            if (it.key.startsWith("generic:")) {
                assertTrue("通用模板应内置全图：${it.key}", it.asset.isNotBlank())
            }
        }
        val onDisk = cardDir.listFiles { f -> f.isFile && f.name.endsWith(".webp") }
            ?.map { it.name }?.toSet() ?: emptySet()
        assertEquals("assets/card_faces 下不应有未被索引引用的孤立图片", referenced, onDisk)
    }

    @Test
    fun codec_encodesCatalogCustomAndDefaultSafely() {
        assertTrue(CardFaceCodec.isDefault(""))
        assertTrue(CardFaceCodec.isDefault(null))
        assertFalse(CardFaceCodec.isDefault("catalog:provided:citic:sky:credit"))

        val key = "provided:citic:sky:credit"
        val encoded = CardFaceCodec.forKey(key)
        assertEquals("catalog:provided:citic:sky:credit", encoded)
        assertEquals(key, CardFaceCodec.catalogKeyOf(encoded))
        assertNull(CardFaceCodec.catalogKeyOf("file:card_faces/custom_1.webp"))

        val custom = CardFaceCodec.customValue("custom_1700000_1.webp")
        assertTrue(CardFaceCodec.isCustom(custom))
        assertEquals("custom_1700000_1.webp", CardFaceCodec.customFileNameOf(custom))

        assertNull(CardFaceCodec.customFileNameOf("file:card_faces/../evil.webp"))
        assertNull(CardFaceCodec.customFileNameOf("file:card_faces/custom_../../a.webp"))
        assertNull(CardFaceCodec.customFileNameOf("file:card_faces/sub/custom_x.webp"))
        assertNull(CardFaceCodec.customFileNameOf("file:card_faces/not_custom.webp"))
        assertNull(CardFaceCodec.customFileNameOf("file:other/custom_x.webp"))
    }

    @Test
    fun filter_supportsQueryCategoryBankAndExcludesCustom() {
        val (_, items) = loadIndex()
        val sky = CardFaceFilter.filter(items, "中信蓝天", CardFaceFilter.CATEGORY_ALL, CardFaceFilter.BANK_ALL)
        assertTrue(sky.any { it.key == "provided:citic:sky:credit" })

        val citicOnly = CardFaceFilter.filter(items, "", CardFaceFilter.CATEGORY_ALL, "中信银行")
        assertTrue(citicOnly.isNotEmpty())
        assertTrue(citicOnly.all { it.bank == "中信银行" })

        val credits = CardFaceFilter.filter(items, "", "credit", CardFaceFilter.BANK_ALL)
        assertTrue(credits.isNotEmpty())
        assertTrue(credits.all { it.category == "credit" })

        val debitWord = CardFaceFilter.filter(items, "储蓄卡", CardFaceFilter.CATEGORY_ALL, CardFaceFilter.BANK_ALL)
        assertTrue(debitWord.isNotEmpty())
        assertTrue(debitWord.all { it.kind == "debit" })

        val custom = CardFaceItem(
            key = "custom:custom_1.webp", name = "中信自定义", bank = "自定义", kind = "custom",
            category = "custom", asset = "", thumb = "", cdnThumb = "", cdnImage = "",
            sha256 = "", hot = false, isBrand = false
        )
        assertTrue(CardFaceFilter.filter(listOf(custom), "中信", CardFaceFilter.CATEGORY_ALL, CardFaceFilter.BANK_ALL).isEmpty())
    }
}
