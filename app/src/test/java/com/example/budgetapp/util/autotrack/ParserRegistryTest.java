package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ParserRegistryTest {

    @Test
    public void register_preservesOrderAndCountsParsers() {
        ParserRegistry<String> registry = new ParserRegistry<>();
        registry.register("alipay", pkg -> pkg.equals("ali"), null,
                root -> false, root -> false, root -> false);
        registry.register("wechat", pkg -> pkg.equals("wx"), null,
                root -> false, root -> false);
        registry.register("hook-only", pkg -> pkg.equals("h"), root -> { },
                (ParserRegistry.Parser<String>[]) null);

        assertEquals(Arrays.asList("alipay", "wechat", "hook-only"), registry.channels());
        assertEquals(3, registry.parserCount("alipay"));
        assertEquals(2, registry.parserCount("wechat"));
        assertEquals(0, registry.parserCount("hook-only"));
        assertEquals(0, registry.parserCount("missing"));
    }

    @Test
    public void dispatch_matchesPackageAndStopsAtFirstTrue() {
        ParserRegistry<String> registry = new ParserRegistry<>();
        List<String> calls = new ArrayList<>();
        registry.register("a", pkg -> pkg.equals("pkg.a"), null,
                root -> { calls.add("a1"); return false; },
                root -> { calls.add("a2"); return true; },
                root -> { calls.add("a3"); return false; });
        registry.register("b", pkg -> pkg.equals("pkg.a"), null,
                root -> { calls.add("b1"); return true; });

        assertTrue(registry.dispatch("root", "pkg.a"));
        assertEquals(Arrays.asList("a1", "a2"), calls);
    }

    @Test
    public void dispatch_runsPreScanBeforeParsers() {
        ParserRegistry<String> registry = new ParserRegistry<>();
        List<String> calls = new ArrayList<>();
        registry.register("wx", pkg -> pkg.equals("wx"),
                root -> calls.add("pre:" + root),
                root -> { calls.add("p1"); return false; },
                root -> { calls.add("p2"); return true; });

        assertTrue(registry.dispatch("R", "wx"));
        assertEquals(Arrays.asList("pre:R", "p1", "p2"), calls);
    }

    @Test
    public void dispatch_returnsFalseWhenNoPackageOrNoParserHandles() {
        ParserRegistry<String> registry = new ParserRegistry<>();
        List<String> calls = new ArrayList<>();
        registry.register("a", pkg -> pkg.equals("pkg.a"), null,
                root -> { calls.add("a1"); return false; });

        assertFalse(registry.dispatch("root", "pkg.a"));
        assertEquals(Arrays.asList("a1"), calls);

        calls.clear();
        assertFalse(registry.dispatch("root", "pkg.other"));
        assertTrue(calls.isEmpty());
    }

    @Test
    public void dispatch_ignoresNullRootAndNullPackageIsSafe() {
        ParserRegistry<String> registry = new ParserRegistry<>();
        registry.register("a", pkg -> pkg.equals("pkg.a"), null, root -> true);

        assertFalse(registry.dispatch(null, "pkg.a"));
        // packageName 为 null 时归一化为空串，不允许 NPE
        assertFalse(registry.dispatch("root", null));
    }

    @Test
    public void dispatch_preScanExceptionDoesNotBlockParsers() {
        ParserRegistry<String> registry = new ParserRegistry<>();
        List<String> calls = new ArrayList<>();
        registry.register("x", pkg -> pkg.equals("x"),
                root -> { throw new RuntimeException("boom"); },
                root -> { calls.add("p"); return true; });

        assertTrue(registry.dispatch("root", "x"));
        assertEquals(Arrays.asList("p"), calls);
    }

    @Test
    public void register_ignoresNullMatcherAndNullParsers() {
        ParserRegistry<String> registry = new ParserRegistry<>();
        registry.register("bad", null, null, root -> true);
        registry.register("ok", pkg -> pkg.equals("ok"), null, null, root -> true, null);

        assertEquals(Arrays.asList("ok"), registry.channels());
        assertEquals(1, registry.parserCount("ok"));
        assertTrue(registry.dispatch("root", "ok"));
    }
}