package com.example.budgetapp.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * 服务商 Base URL 拼接测试：兼顾仅填域名、标准 /v1 前缀，以及火山方舟 / 智谱 / 千帆 / Gemini 等非 /v1 前缀。
 */
public class AiAccountingClientUrlTest {

    private static String chat(String baseUrl) throws Exception {
        return AiAccountingClient.resolveUrlWithBase(baseUrl, "/chat/completions");
    }

    @Test
    public void bareHostDefaultsToV1() throws Exception {
        assertEquals("https://api.deepseek.com/v1/chat/completions", chat("https://api.deepseek.com"));
        assertEquals("https://api.openai.com/v1/chat/completions", chat("https://api.openai.com/"));
    }

    @Test
    public void bareDomainHostsUseProviderOfficialPath() throws Exception {
        assertEquals("https://open.bigmodel.cn/api/paas/v4/chat/completions",
                chat("https://open.bigmodel.cn"));
        assertEquals("https://api.z.ai/api/paas/v4/chat/completions",
                chat("https://api.z.ai"));
        assertEquals("https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions",
                chat("https://dashscope.aliyuncs.com"));
        assertEquals("https://qianfan.baidubce.com/v2/chat/completions",
                chat("https://qianfan.baidubce.com"));
        assertEquals("https://ark.cn-beijing.volces.com/api/v3/chat/completions",
                chat("https://ark.cn-beijing.volces.com"));
        assertEquals("https://generativelanguage.googleapis.com/v1beta/openai/chat/completions",
                chat("https://generativelanguage.googleapis.com"));
        assertEquals("https://openrouter.ai/api/v1/chat/completions",
                chat("https://openrouter.ai"));
    }

    @Test
    public void responsesPathIsStripped() throws Exception {
        assertEquals("https://api.openai.com/v1/chat/completions",
                chat("https://api.openai.com/v1/responses"));
        assertEquals("https://open.bigmodel.cn/api/paas/v4/chat/completions",
                chat("https://open.bigmodel.cn/api/paas/v4/responses"));
    }

    @Test
    public void standardV1PrefixIsPreserved() throws Exception {
        assertEquals("https://api.siliconflow.cn/v1/chat/completions",
                chat("https://api.siliconflow.cn/v1"));
        assertEquals("https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions",
                chat("https://dashscope.aliyuncs.com/compatible-mode/v1"));
        assertEquals("https://api.minimax.cn/v1/chat/completions",
                chat("https://api.minimax.cn/v1"));
    }

    @Test
    public void nonV1ProviderPrefixesAreNotRewritten() throws Exception {
        assertEquals("https://ark.cn-beijing.volces.com/api/v3/chat/completions",
                chat("https://ark.cn-beijing.volces.com/api/v3"));
        assertEquals("https://open.bigmodel.cn/api/paas/v4/chat/completions",
                chat("https://open.bigmodel.cn/api/paas/v4"));
        assertEquals("https://qianfan.baidubce.com/v2/chat/completions",
                chat("https://qianfan.baidubce.com/v2"));
        assertEquals("https://generativelanguage.googleapis.com/v1beta/openai/chat/completions",
                chat("https://generativelanguage.googleapis.com/v1beta/openai"));
        assertEquals("https://openrouter.ai/api/v1/chat/completions",
                chat("https://openrouter.ai/api/v1"));
        assertEquals("https://api.ppio.com/openai/v1/chat/completions",
                chat("https://api.ppio.com/openai/v1"));
    }

    @Test
    public void fullEndpointOrModelsCanBeUsedAsBase() throws Exception {
        assertEquals("https://api.moonshot.cn/v1/chat/completions",
                chat("https://api.moonshot.cn/v1/chat/completions"));
        assertEquals("https://api.moonshot.cn/v1/chat/completions",
                chat("https://api.moonshot.cn/v1/models"));
    }

    @Test
    public void modelsEndpointFollowsBasePrefix() {
        assertEquals("https://api.deepseek.com/v1/models",
                AiAccountingClient.buildModelsEndpoint("https://api.deepseek.com"));
        assertEquals("https://ark.cn-beijing.volces.com/api/v3/models",
                AiAccountingClient.buildModelsEndpoint("https://ark.cn-beijing.volces.com/api/v3"));
        assertEquals("https://openrouter.ai/api/v1/models",
                AiAccountingClient.buildModelsEndpoint("https://openrouter.ai/api/v1"));
        assertEquals("https://api.moonshot.cn/v1/models",
                AiAccountingClient.buildModelsEndpoint("https://api.moonshot.cn/v1/chat/completions"));
    }

    @Test
    public void audioEndpointUsesSameBaseResolution() throws Exception {
        assertEquals("https://api.siliconflow.cn/v1/audio/transcriptions",
                AiAccountingClient.resolveUrlWithBase("https://api.siliconflow.cn/v1", "/audio/transcriptions"));
        assertEquals("https://api.groq.com/openai/v1/audio/transcriptions",
                AiAccountingClient.resolveUrlWithBase("https://api.groq.com/openai/v1/audio/transcriptions", "/audio/transcriptions"));
    }

    @Test
    public void degradeFlagIsInferredFromBadRequestBody() {
        assertEquals(AiAccountingClient.CAP_DROP_TEMPERATURE,
                AiAccountingClient.inferDegradeFlag(400, "{\"error\":\"Unsupported parameter: temperature\"}"));
        assertEquals(AiAccountingClient.CAP_USE_MAX_COMPLETION_TOKENS,
                AiAccountingClient.inferDegradeFlag(400, "max_tokens is not supported, use max_completion_tokens"));
        assertEquals(AiAccountingClient.CAP_DROP_THINKING,
                AiAccountingClient.inferDegradeFlag(422, "unknown field enable_thinking"));
        assertEquals(AiAccountingClient.CAP_DROP_RESPONSE_FORMAT,
                AiAccountingClient.inferDegradeFlag(400, "response_format is not supported"));
        assertEquals(0, AiAccountingClient.inferDegradeFlag(500, "temperature unsupported"));
    }

    @Test
    public void capabilityCacheRemembersDegradeFlags() {
        AiAccountingClient.clearCapabilityCacheForTest();
        assertEquals(0, AiAccountingClient.getCachedCapabilities("https://api.example.com/v1", "m1"));
        AiAccountingClient.rememberCapability("https://api.example.com/v1", "m1",
                AiAccountingClient.CAP_DROP_TEMPERATURE);
        AiAccountingClient.rememberCapability("https://api.example.com/v1", "m1",
                AiAccountingClient.CAP_USE_MAX_COMPLETION_TOKENS);
        int caps = AiAccountingClient.getCachedCapabilities("https://api.example.com/v1", "m1");
        assertTrue((caps & AiAccountingClient.CAP_DROP_TEMPERATURE) != 0);
        assertTrue((caps & AiAccountingClient.CAP_USE_MAX_COMPLETION_TOKENS) != 0);
        AiAccountingClient.clearCapabilityCacheForTest();
    }

    @Test
    public void visionUnsupportedHintRecommendsByDomain() {
        assertTrue(AiAccountingClient.looksLikeVisionUnsupported(
                "400 image_url is not supported by this model"));
        assertTrue(!AiAccountingClient.looksLikeVisionUnsupported("500 timeout"));
        String hint = AiAccountingClient.buildVisionUnsupportedMessage(
                "deepseek-chat", "https://api.deepseek.com", "400 invalid content");
        assertTrue(hint.contains("不支持图片输入"));
        assertTrue(AiAccountingClient.recommendVisionModel("https://dashscope.aliyuncs.com").contains("qwen"));
    }
}
