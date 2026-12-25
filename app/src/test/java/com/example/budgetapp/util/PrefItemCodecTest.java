package com.example.budgetapp.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.budgetapp.BackupData;

import org.junit.Test;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

public class PrefItemCodecTest {

    private static final class RecordingWriter implements PrefItemCodec.Writer {
        String lastMethod;
        Object lastValue;

        @Override public void putBoolean(String key, boolean value) { lastMethod = "boolean"; lastValue = value; }
        @Override public void putInt(String key, int value) { lastMethod = "int"; lastValue = value; }
        @Override public void putFloat(String key, float value) { lastMethod = "float"; lastValue = value; }
        @Override public void putLong(String key, long value) { lastMethod = "long"; lastValue = value; }
        @Override public void putString(String key, String value) { lastMethod = "string"; lastValue = value; }
        @Override public void putStringSet(String key, Set<String> value) { lastMethod = "stringSet"; lastValue = value; }
    }

    @Test
    public void stringSet_roundTripsThroughJsonFieldsAndWriterAsSet() {
        Set<String> original = new HashSet<>(Arrays.asList("com.tencent.mm", "com.eg.android.AlipayGphone", "带,逗号[括号]包名"));
        BackupData.PrefItem item = PrefItemCodec.fromValue(original);
        assertNotNull(item);
        assertEquals(PrefItemCodec.TYPE_STRING_SET, item.type);
        assertNull(item.value);

        PrefItemCodec.Decoded decoded = PrefItemCodec.decode(item);
        RecordingWriter writer = new RecordingWriter();
        assertTrue(PrefItemCodec.writeTo(writer, "key_auto_track_allowlist_packages", decoded));
        assertEquals("stringSet", writer.lastMethod);
        assertEquals(original, writer.lastValue);
    }

    @Test
    public void stringSet_roundTripsThroughCsvCellTextWithCommasAndQuotes() {
        Set<String> original = new LinkedHashSet<>(Arrays.asList("a,b", "含\"引号\"", "中文标签"));
        BackupData.PrefItem item = PrefItemCodec.fromValue(original);
        String csvCellValue = PrefItemCodec.csvValueOf(item);
        assertFalse(csvCellValue.contains("\n"));

        PrefItemCodec.Decoded fromCsv = PrefItemCodec.decode("StringSet", csvCellValue, null);
        RecordingWriter writer = new RecordingWriter();
        assertTrue(PrefItemCodec.writeTo(writer, "tags_set", fromCsv));
        assertEquals("stringSet", writer.lastMethod);
        assertEquals(original, writer.lastValue);
    }

    @Test
    public void stringSet_supportsEmptySetSoPreferencesCanBeEmptied() {
        BackupData.PrefItem item = new BackupData.PrefItem(new java.util.ArrayList<String>());
        PrefItemCodec.Decoded decoded = PrefItemCodec.decode(item);
        RecordingWriter writer = new RecordingWriter();
        assertTrue(PrefItemCodec.writeTo(writer, "empty_set", decoded));
        assertEquals("stringSet", writer.lastMethod);
        assertEquals(0, ((Set<?>) writer.lastValue).size());
    }

    @Test
    public void legacyHashSetTypeAndMalformedValuesAreSkippedInsteadOfWrittenAsString() {
        assertNull(PrefItemCodec.decode("HashSet", "[com.a, com.b]", null));
        assertNull(PrefItemCodec.decode("LinkedHashSet", "[a]", null));
        assertNull(PrefItemCodec.decode("StringSet", "not-a-json-array", null));
        assertNull(PrefItemCodec.decode("Integer", "abc", null));
        assertNull(PrefItemCodec.decode("Boolean", "maybe", null));
        assertNull(PrefItemCodec.decode("UnknownCustomType", "123", null));

        // CSV 分支同样拒绝未知 Set 类型，不写 String
        PrefItemCodec.Decoded bad = PrefItemCodec.decode("HashSet", "[a,b]", null);
        RecordingWriter writer = new RecordingWriter();
        assertFalse(PrefItemCodec.writeTo(writer, "some_set", bad));
        assertNull(writer.lastMethod);
    }

    @Test
    public void primitiveTypesDecodeToExactEditorMethods() {
        RecordingWriter writer = new RecordingWriter();
        assertTrue(PrefItemCodec.writeTo(writer, "k1", PrefItemCodec.decode("Boolean", "true", null)));
        assertEquals("boolean", writer.lastMethod);
        assertTrue(PrefItemCodec.writeTo(writer, "k2", PrefItemCodec.decode("Integer", "42", null)));
        assertEquals("int", writer.lastMethod);
        assertTrue(PrefItemCodec.writeTo(writer, "k3", PrefItemCodec.decode("Float", "1.5", null)));
        assertEquals("float", writer.lastMethod);
        assertTrue(PrefItemCodec.writeTo(writer, "k4", PrefItemCodec.decode("Long", "9999999999", null)));
        assertEquals("long", writer.lastMethod);
        assertTrue(PrefItemCodec.writeTo(writer, "k5", PrefItemCodec.decode("String", "123", null)));
        assertEquals("string", writer.lastMethod);
        assertEquals("123", writer.lastValue);
    }

    @Test
    public void collectFromMapSkipsSensitiveKeysNullAndUnsupportedValues() {
        Map<String, Object> entries = new HashMap<>();
        entries.put("normal_bool", true);
        entries.put("normal_set", new HashSet<>(Arrays.asList("a", "b")));
        entries.put("api_key_openai", "sk-secret");
        entries.put("nullable", null);
        entries.put("unsupported_obj", new Object());

        Map<String, BackupData.PrefItem> out = PrefItemCodec.collectFromMap(entries, key ->
                key.toLowerCase(java.util.Locale.ROOT).contains("api_key"));
        assertEquals(2, out.size());
        assertTrue(out.containsKey("normal_bool"));
        assertEquals(PrefItemCodec.TYPE_STRING_SET, out.get("normal_set").type);
        assertFalse(out.containsKey("api_key_openai"));
    }
}
