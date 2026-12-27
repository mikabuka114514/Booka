package com.example.budgetapp.util.autotrack;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * 统一管道日志语料回归测试：把线上排查出的页面（valueLines 仅 text 行 + rawLines 含 contentDescription 行）
 * 脱敏后固化到 {@code app/src/test/resources/autotrack_corpus/}，按 SelectToSpeakService 的真实链路回放：
 * 首轮仅 text 行解析 → 失败且存在有效 desc 增量行时用 rawLines 回退重解析 → 断言金额/方向/商户。
 *
 * <p>以后每次线上识别失败（例如招行交易详情把方向放在 Image 的 contentDescription 里），
 * 都按同一格式补一条 JSON 用例并在 index.txt 登记，防止修一处漏一处。</p>
 */
public class AutotrackCorpusRegressionTest {

    @Test
    public void corpusCasesReplayThroughUnifiedPipelineGate() throws Exception {
        List<String> names = loadIndex();
        assertFalse("autotrack_corpus/index.txt 不能为空", names.isEmpty());

        for (String name : names) {
            String raw = readResource("/autotrack_corpus/" + name);
            JSONObject c = new JSONObject(raw);
            String id = c.optString("id", name);
            List<String> valueLines = toStringList(c.optJSONArray("valueLines"));
            List<String> rawLines = toStringList(c.optJSONArray("rawLines"));
            assertFalse(id + ": rawLines 不能为空", rawLines.isEmpty());

            ChannelRule channel = routeChannel(c.optString("channelPackage", ""));
            String text = String.join("\n", rawLines);

            ParsedBill first = ParsedBill.Parser.parse(channel, text, rawLines, valueLines);
            boolean firstOk = first != null && first.isValid() && first.hasBillEvidence();
            if (c.has("expectFirstParseValid")) {
                assertEquals(id + ": 首轮仅 text 行解析结果不符合预期",
                        c.optBoolean("expectFirstParseValid"), firstOk);
            }

            boolean retryTriggered = false;
            ParsedBill result = first;
            if (!firstOk && UnifiedPipelinePrefilter.shouldRetryWithRawLines(valueLines, rawLines)) {
                retryTriggered = true;
                result = ParsedBill.Parser.parse(channel, text, rawLines, null);
            }
            assertEquals(id + ": desc 回退是否触发不符合预期",
                    c.optBoolean("expectRetryTriggered", false), retryTriggered);

            JSONObject expect = c.optJSONObject("expect");
            assertNotNull(id + ": 缺少 expect", expect);
            assertNotNull(id + ": 解析结果为空", result);
            assertTrue(id + ": 最终结果应为有效账单", result.isValid());
            assertTrue(id + ": 最终结果应具备账单证据", result.hasBillEvidence());
            assertEquals(id + ": 方向不符", expect.optInt("type", -1), result.type);
            assertEquals(id + ": 金额不符", expect.optDouble("amount", -1d), result.amount, 0.001d);
            if (expect.has("merchant")) {
                assertEquals(id + ": 商户不符", expect.optString("merchant", ""), result.merchant);
            }
        }
    }

    private static ChannelRule routeChannel(String packageName) {
        if (packageName == null || packageName.trim().isEmpty()) return null;
        return ChannelRouter.route(packageName.trim(), null);
    }

    private static List<String> loadIndex() throws Exception {
        String raw = readResource("/autotrack_corpus/index.txt");
        List<String> names = new ArrayList<>();
        for (String line : raw.split("\\r?\\n")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue;
            names.add(trimmed);
        }
        return names;
    }

    private static List<String> toStringList(JSONArray array) {
        List<String> out = new ArrayList<>();
        if (array == null) return out;
        for (int i = 0; i < array.length(); i++) {
            out.add(array.optString(i, ""));
        }
        return out;
    }

    private static String readResource(String path) throws Exception {
        InputStream in = AutotrackCorpusRegressionTest.class.getResourceAsStream(path);
        assertNotNull("缺少测试资源: " + path, in);
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            in.close();
        }
    }
}