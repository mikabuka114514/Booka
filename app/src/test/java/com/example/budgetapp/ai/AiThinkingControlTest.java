package com.example.budgetapp.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

/**
 * 校验「按服务商 + 模型」自动关闭深度思考的下发字段：不同网关字段名不同，
 * 不支持的模型/服务商必须保持不干预，避免把未知字段发给服务端。
 */
public class AiThinkingControlTest {

    private JSONObject control(String model, String baseUrl, int maxTokens) {
        return new AiAccountingClient().buildThinkingControl(model, baseUrl, maxTokens);
    }

    @Test
    public void qwenHybridOnDashScopeUsesEnableThinking() throws Exception {
        JSONObject patch = control("qwen3-32b", "https://dashscope.aliyuncs.com/compatible-mode/v1", 512);
        assertNotNull(patch);
        assertFalse(patch.getBoolean("enable_thinking"));
        assertFalse(patch.has("thinking"));
    }

    @Test
    public void loopbackUsesChatTemplateKwargs() throws Exception {
        JSONObject patch = control("qwen3:8b", "http://127.0.0.1:8080/v1", 512);
        assertNotNull(patch);
        JSONObject kwargs = patch.getJSONObject("chat_template_kwargs");
        assertFalse(kwargs.getBoolean("enable_thinking"));
    }

    @Test
    public void glmHybridOnBigModelUsesThinkingType() throws Exception {
        JSONObject patch = control("glm-4.6", "https://open.bigmodel.cn/api/paas/v4", 512);
        assertNotNull(patch);
        assertEquals("disabled", patch.getJSONObject("thinking").getString("type"));
    }

    @Test
    public void doubaoSeedOnArkUsesThinkingType() throws Exception {
        JSONObject patch = control("doubao-seed-1.6", "https://ark.cn-beijing.volces.com/api/v3", 512);
        assertNotNull(patch);
        assertEquals("disabled", patch.getJSONObject("thinking").getString("type"));
    }

    @Test
    public void openRouterHybridUsesReasoningSwitch() throws Exception {
        JSONObject patch = control("qwen/qwen3-235b-a22b", "https://openrouter.ai/api/v1", 512);
        assertNotNull(patch);
        assertFalse(patch.getJSONObject("reasoning").getBoolean("enabled"));
    }

    @Test
    public void plainModelKeepsRequestUntouched() {
        assertNull(control("gpt-4o-mini", "https://api.openai.com/v1", 512));
        assertNull(control("deepseek-chat", "https://api.deepseek.com/v1", 512));
        // 强制推理模型无法关闭，保持原样
        assertNull(control("deepseek-reasoner", "https://api.deepseek.com/v1", 512));
        assertNull(control("glm-4-flash", "https://open.bigmodel.cn/api/paas/v4", 512));
    }

    @Test
    public void noMaxTokensMeansNonClassificationCall() {
        // 普通长文本对话（未限制 max_tokens）不干预思考模式
        assertNull(control("qwen3-32b", "https://dashscope.aliyuncs.com/compatible-mode/v1", 0));
    }

    @Test
    public void nullInputsAreSafe() {
        assertNull(control(null, null, 512));
        assertTrue(true);
    }
}
