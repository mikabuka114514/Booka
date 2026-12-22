package com.example.budgetapp.ai;

import static org.junit.Assert.assertEquals;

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
}