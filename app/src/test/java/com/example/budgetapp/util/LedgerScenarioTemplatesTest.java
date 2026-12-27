package com.example.budgetapp.util;

import org.junit.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class LedgerScenarioTemplatesTest {

    @Test
    public void containsExpectedScenarios() {
        Set<String> ids = new HashSet<>();
        for (LedgerScenarioTemplates.Scenario s : LedgerScenarioTemplates.all()) {
            ids.add(s.id);
            assertNotNull(s.title);
            assertNotNull(s.expenseCategories);
            assertNotNull(s.tags);
        }
        assertTrue(ids.contains(LedgerScenarioTemplates.DEFAULT_SCENARIO_ID));
        assertTrue(ids.contains("travel"));
        assertTrue(ids.contains("renovation"));
        assertTrue(ids.contains("baby"));
        assertTrue(ids.contains("business"));
        assertTrue(ids.contains("social"));
    }

    @Test
    public void nonDefaultScenariosCarryPresetData() {
        for (LedgerScenarioTemplates.Scenario s : LedgerScenarioTemplates.all()) {
            if (LedgerScenarioTemplates.DEFAULT_SCENARIO_ID.equals(s.id)) continue;
            assertFalse(s.title + " 应预置分类", s.expenseCategories.isEmpty());
            assertFalse(s.title + " 应预置专属标签", s.tags.isEmpty());
        }
        assertNull(LedgerScenarioTemplates.find("unknown"));
        assertNotNull(LedgerScenarioTemplates.find("travel"));
    }
}
