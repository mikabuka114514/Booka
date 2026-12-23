package com.example.budgetapp.a11y

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class A11yRuleModelsTest {

    @Test
    fun legacySilentTriggerModeMigratesToPopup() {
        assertEquals(
            A11yRule.TRIGGER_FORCE_POPUP,
            A11yRule.normalizeRealtimeTriggerMode(A11yRule.TRIGGER_FORCE_SILENT)
        )
    }

    @Test
    fun followGlobalModeRemainsUnchanged() {
        assertEquals(
            A11yRule.TRIGGER_FOLLOW_GLOBAL,
            A11yRule.normalizeRealtimeTriggerMode(A11yRule.TRIGGER_FOLLOW_GLOBAL)
        )
    }

    @Test
    fun unknownTriggerModesFailSafeToPopup() {
        assertEquals(A11yRule.TRIGGER_FORCE_POPUP, A11yRule.normalizeRealtimeTriggerMode(-1))
        assertEquals(A11yRule.TRIGGER_FORCE_POPUP, A11yRule.normalizeRealtimeTriggerMode(99))
    }

    @Test
    fun builtInOverlayPreservesCustomRulesAndUserToggles() {
        val existingBuiltInOff = A11yRule(
            id = "builtin_alipay_pay_success",
            name = "支付宝 · 支付成功页",
            enabled = false, // 用户手动关闭
            priority = 95,
            isBuiltIn = true,
            packageName = "com.eg.android.AlipayGphone",
            mustContainTexts = listOf("支付成功", "完成"),
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, "old_regex")
        )
        val existingCustom = A11yRule(
            id = "custom_my_shop",
            name = "我的自定义规则",
            enabled = true,
            priority = 99,
            isBuiltIn = false,
            packageName = "com.example.shop",
            mustContainTexts = listOf("付款完成"),
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, "custom_regex")
        )

        val remoteArr = JSONArray().apply {
            // 1. 尝试更新内置规则（远端 enabled=true，不得覆盖用户的 enabled=false）
            put(
                A11yRule(
                    id = "builtin_alipay_pay_success",
                    name = "支付宝 · 支付成功页",
                    enabled = true,
                    priority = 96,
                    isBuiltIn = true,
                    packageName = "com.eg.android.AlipayGphone",
                    mustContainTexts = listOf("支付成功"),
                    amountSelector = FieldSelector(FieldSelector.MODE_REGEX, "new_regex")
                ).toJson()
            )
            // 2. 尝试用同 ID 覆盖用户自定义规则（必须跳过）
            put(
                A11yRule(
                    id = "custom_my_shop",
                    name = "被远端伪造覆盖",
                    enabled = false,
                    priority = 1,
                    isBuiltIn = true,
                    packageName = "com.example.shop",
                    mustContainTexts = listOf("伪造"),
                    amountSelector = FieldSelector(FieldSelector.MODE_REGEX, "evil_regex")
                ).toJson()
            )
            // 3. 远端新增内置规则（允许追加）
            put(
                A11yRule(
                    id = "builtin_new_bank",
                    name = "新银行 · 支付成功",
                    enabled = true,
                    priority = 85,
                    isBuiltIn = true,
                    packageName = "com.new.bank",
                    mustContainTexts = listOf("支付成功"),
                    amountSelector = FieldSelector(FieldSelector.MODE_REGEX, "bank_regex")
                ).toJson()
            )
            // 4. 远端新增非内置规则（不得写入）
            put(
                A11yRule(
                    id = "remote_custom_ignored",
                    name = "不应写入",
                    enabled = true,
                    priority = 80,
                    isBuiltIn = false,
                    packageName = "com.other.app",
                    mustContainTexts = listOf("支付成功")
                ).toJson()
            )
            // 5. 缺少 packageName 的坏条目（必须跳过）
            put(JSONObject().put("id", "broken_rule").put("isBuiltIn", true))
        }
        val root = JSONObject().put("version", 2).put("a11yRules", remoteArr)

        val (merged, updatedCount) = A11yRuleRepository.mergeBuiltInOverlay(
            listOf(existingBuiltInOff, existingCustom),
            root
        )

        assertEquals(2, updatedCount) // 仅 builtin_alipay_pay_success 更新 + builtin_new_bank 新增
        assertEquals(3, merged.size)

        val alipay = merged.first { it.id == "builtin_alipay_pay_success" }
        assertFalse("内置规则用户的关闭开关必须保持不变", alipay.enabled)
        assertEquals("new_regex", alipay.amountSelector.value)
        assertEquals(96, alipay.priority)
        assertTrue(alipay.isBuiltIn)

        val custom = merged.first { it.id == "custom_my_shop" }
        assertTrue("用户自定义规则开关必须保持不变", custom.enabled)
        assertFalse(custom.isBuiltIn)
        assertEquals("custom_regex", custom.amountSelector.value)
        assertEquals("我的自定义规则", custom.name)

        assertTrue(merged.any { it.id == "builtin_new_bank" && it.isBuiltIn })
        assertFalse(merged.any { it.id == "remote_custom_ignored" })
        assertFalse(merged.any { it.id == "broken_rule" })
    }

    @Test
    fun clearRemotePhraseOverridesRemovesInMemoryOverrides() {
        val packPkg = com.example.budgetapp.recognition.RecognitionRulePack.PKG_ALIPAY
        val strongPhrase = "测试远端强成功词_xyz"
        val refundPhrase = "测试远端退款词_xyz"
        val overrideJson = JSONObject()
            .put("strongSuccessPhrases", JSONArray().put(strongPhrase))
            .put("refundPhrases", JSONArray().put(refundPhrase))

        com.example.budgetapp.recognition.RecognitionRulePackUpdater.applyOverrideToRulePack(overrideJson)
        assertTrue(com.example.budgetapp.recognition.RecognitionRulePack.getRemoteStrongSuccessPhrases().contains(strongPhrase))
        assertTrue(com.example.budgetapp.recognition.RecognitionRulePack.getRemoteRefundPhrases().contains(refundPhrase))
        assertTrue(com.example.budgetapp.recognition.RecognitionRulePack.getDefaultTriggers(packPkg, 0).contains(strongPhrase))
        assertTrue(com.example.budgetapp.recognition.RecognitionRulePack.getDefaultTriggers(packPkg, 0).contains(refundPhrase))

        // RecognitionRulePackUpdater.clearOverride(context) 首行即调用 clearRemotePhraseOverrides()
        com.example.budgetapp.recognition.RecognitionRulePack.clearRemotePhraseOverrides()
        assertTrue(com.example.budgetapp.recognition.RecognitionRulePack.getRemoteStrongSuccessPhrases().isEmpty())
        assertTrue(com.example.budgetapp.recognition.RecognitionRulePack.getRemoteRefundPhrases().isEmpty())
        assertFalse(com.example.budgetapp.recognition.RecognitionRulePack.getDefaultTriggers(packPkg, 0).contains(strongPhrase))
        assertFalse(com.example.budgetapp.recognition.RecognitionRulePack.getDefaultTriggers(packPkg, 0).contains(refundPhrase))
    }

    @Test
    fun restoreBuiltInsRestoresCacheAndLocalFileWhileKeepingCustomRulesAndToggles() {
        val tempDir = java.nio.file.Files.createTempDirectory("a11y_restore_test").toFile()
        try {
            val defaultAlipay = A11yRuleRepository.getDefaultBuiltInRules()
                .first { it.id == "builtin_alipay_pay_success" }
            val userDisabledAlipay = defaultAlipay.copy(enabled = false)
            val customRule = A11yRule(
                id = "custom_keep_me",
                name = "自定义规则",
                enabled = true,
                priority = 99,
                isBuiltIn = false,
                packageName = "com.custom.app",
                mustContainTexts = listOf("付款成功"),
                amountSelector = FieldSelector(FieldSelector.MODE_REGEX, "custom_pattern")
            )
            val remoteOverlay = JSONObject().put(
                "a11yRules",
                JSONArray()
                    .put(
                        defaultAlipay.copy(
                            enabled = true,
                            priority = 99,
                            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, "remote_override_regex")
                        ).toJson()
                    )
                    .put(
                        A11yRule(
                            id = "builtin_remote_added",
                            name = "远端新增内置规则",
                            enabled = true,
                            priority = 80,
                            isBuiltIn = true,
                            packageName = "com.remote.bank",
                            mustContainTexts = listOf("支付成功")
                        ).toJson()
                    )
            )

            // 模拟先应用远端覆盖并落盘到临时 filesDir
            val (overlaid, updatedCount) = A11yRuleRepository.mergeBuiltInOverlay(
                listOf(userDisabledAlipay, customRule),
                remoteOverlay
            )
            assertEquals(2, updatedCount)
            A11yRuleRepository.saveRulesToDir(tempDir, overlaid)

            // 执行恢复纯内置（传入远端覆盖包中的 rule ID，与 clearOverride -> restoreBuiltInsToDefaults 一致）
            val restored = A11yRuleRepository.restoreBuiltInsInDir(tempDir, setOf("builtin_remote_added"))
            val cached = A11yRuleRepository.readCachedRulesForTest()!!
            val diskRules = A11yRuleSet.fromJsonString(
                java.io.File(tempDir, "a11y_rules_v1.json").readText(Charsets.UTF_8)
            )!!.rules

            for (list in listOf(restored, cached, diskRules)) {
                val alipay = list.first { it.id == "builtin_alipay_pay_success" }
                assertEquals(defaultAlipay.amountSelector.value, alipay.amountSelector.value)
                assertEquals(defaultAlipay.priority, alipay.priority)
                assertFalse("用户关闭的内置开关必须保留", alipay.enabled)

                val custom = list.first { it.id == "custom_keep_me" }
                assertTrue(custom.enabled)
                assertEquals("custom_pattern", custom.amountSelector.value)
                assertFalse("远端新增的内置规则应被移除", list.any { it.id == "builtin_remote_added" })
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun restoreBuiltInsKeepsMislabeledCustomRuleMarkedAsBuiltIn() {
        val mislabeledCustom = A11yRule(
            id = "custom_mislabeled_builtin",
            name = "误标内置的自定义规则",
            enabled = true,
            priority = 92,
            isBuiltIn = true,
            packageName = "com.example.local",
            mustContainTexts = listOf("支付完成"),
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, "local_regex")
        )
        val remoteAdded = A11yRule(
            id = "builtin_remote_only",
            name = "远端追加规则",
            enabled = true,
            priority = 80,
            isBuiltIn = true,
            packageName = "com.remote.only",
            mustContainTexts = listOf("支付成功")
        )

        val restored = A11yRuleRepository.restoreBuiltInsToDefaults(
            listOf(mislabeledCustom, remoteAdded),
            remoteOverlayIds = setOf("builtin_remote_only")
        )

        assertTrue("误标 isBuiltIn=true 的自定义规则不得被移除", restored.any { it.id == "custom_mislabeled_builtin" })
        assertEquals("local_regex", restored.first { it.id == "custom_mislabeled_builtin" }.amountSelector.value)
        assertFalse("仅存在于远端覆盖包的规则应被移除", restored.any { it.id == "builtin_remote_only" })
    }

    @Test
    fun restoreBuiltInsKeepsMislabeledRuleWhenRemoteOverlayIsEmpty() {
        val mislabeledCustom = A11yRule(
            id = "custom_mislabeled_empty_overlay",
            name = "空覆盖包下的误标规则",
            enabled = true,
            priority = 90,
            isBuiltIn = true,
            packageName = "com.example.empty",
            mustContainTexts = listOf("支付成功"),
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, "empty_overlay_regex")
        )

        val restored = A11yRuleRepository.restoreBuiltInsToDefaults(
            listOf(mislabeledCustom),
            remoteOverlayIds = emptySet()
        )

        assertEquals(1, restored.size)
        assertEquals("custom_mislabeled_empty_overlay", restored[0].id)
        assertEquals("empty_overlay_regex", restored[0].amountSelector.value)
        assertTrue(restored[0].enabled)
    }
}
