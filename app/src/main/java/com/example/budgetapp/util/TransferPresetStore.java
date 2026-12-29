package com.example.budgetapp.util;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * 常用转账组合持久化：存于 app_prefs 的 transfer_quick_presets_v1_json，
 * 随备份同步；转账页与设置页「常用转账组合」共用同一份数据。
 */
public final class TransferPresetStore {

    public static final String PREFS_NAME = "app_prefs";
    public static final String KEY = "transfer_quick_presets_v1_json";
    public static final int MAX_PRESETS = 12;

    public static final class Preset {
        public final String name;
        public final int fromId;
        public final int toId;
        public final String note;
        public final double fee;
        public final double rate;

        public Preset(String name, int fromId, int toId, String note, double fee, double rate) {
            this.name = name == null ? "" : name;
            this.fromId = fromId;
            this.toId = toId;
            this.note = note == null ? "" : note;
            this.fee = fee;
            this.rate = rate;
        }

        public Preset withName(String newName) {
            return new Preset(newName, fromId, toId, note, fee, rate);
        }
    }

    private TransferPresetStore() {
    }

    public static List<Preset> load(Context context) {
        if (context == null) return new ArrayList<>();
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String raw = prefs.getString(KEY, "");
        if (raw == null || raw.trim().isEmpty()) return new ArrayList<>();
        List<Preset> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                out.add(new Preset(
                        o.optString("name", ""),
                        o.optInt("fromId", 0),
                        o.optInt("toId", 0),
                        o.optString("note", ""),
                        o.optDouble("fee", 0.0),
                        o.optDouble("rate", 0.0)
                ));
            }
        } catch (Throwable ignored) {
            return new ArrayList<>();
        }
        return out;
    }

    public static void save(Context context, List<Preset> presets) {
        if (context == null) return;
        JSONArray arr = new JSONArray();
        if (presets != null) {
            for (Preset p : presets) {
                if (p == null) continue;
                try {
                    arr.put(new JSONObject()
                            .put("name", p.name)
                            .put("fromId", p.fromId)
                            .put("toId", p.toId)
                            .put("note", p.note)
                            .put("fee", p.fee)
                            .put("rate", p.rate));
                } catch (Throwable ignored) {
                }
            }
        }
        context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putString(KEY, arr.toString()).apply();
    }

    /** 新增或按同名覆盖，最多保留 MAX_PRESETS 条。 */
    public static List<Preset> upsert(Context context, Preset preset) {
        if (preset == null) return load(context);
        List<Preset> current = load(context);
        List<Preset> next = new ArrayList<>();
        for (Preset p : current) {
            if (!p.name.equals(preset.name)) next.add(p);
        }
        next.add(preset);
        while (next.size() > MAX_PRESETS) next.remove(0);
        save(context, next);
        return next;
    }

    public static List<Preset> removeByName(Context context, String name) {
        List<Preset> current = load(context);
        List<Preset> next = new ArrayList<>();
        for (Preset p : current) {
            if (!p.name.equals(name)) next.add(p);
        }
        save(context, next);
        return next;
    }

    public static List<Preset> rename(Context context, String oldName, String newName) {
        List<Preset> current = load(context);
        List<Preset> next = new ArrayList<>();
        for (Preset p : current) {
            if (p.name.equals(oldName)) {
                next.add(p.withName(newName));
            } else if (!p.name.equals(newName)) {
                next.add(p);
            }
        }
        save(context, next);
        return next;
    }
}
