package com.example.budgetapp.keepalive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivilegedKeepAliveHelperTest {

    private val component =
        "com.example.budgetapp/com.google.android.accessibility.selecttospeak.SelectToSpeakService"

    @Test
    fun mergeAccessibilityServices_handlesNullAndBlank() {
        assertEquals(component, PrivilegedKeepAliveHelper.mergeAccessibilityServices(null, component))
        assertEquals(component, PrivilegedKeepAliveHelper.mergeAccessibilityServices("", component))
        assertEquals(component, PrivilegedKeepAliveHelper.mergeAccessibilityServices("   ", component))
        assertEquals(component, PrivilegedKeepAliveHelper.mergeAccessibilityServices("null", component))
    }

    @Test
    fun mergeAccessibilityServices_preservesExistingAndDeduplicates() {
        val existing = "com.foo.bar/.SvcA:com.baz.qux/.SvcB:"
        val merged = PrivilegedKeepAliveHelper.mergeAccessibilityServices(existing, component)
        assertEquals("com.foo.bar/.SvcA:com.baz.qux/.SvcB:$component", merged)

        val alreadyPresent = "com.foo.bar/.SvcA:$component:com.baz.qux/.SvcB"
        assertEquals(
            "com.foo.bar/.SvcA:$component:com.baz.qux/.SvcB",
            PrivilegedKeepAliveHelper.mergeAccessibilityServices(alreadyPresent, component)
        )
    }

    @Test
    fun validationRegex_rejectsShellMetacharacters() {
        assertTrue(PrivilegedKeepAliveHelper.isValidPackage("com.example.budgetapp"))
        assertFalse(PrivilegedKeepAliveHelper.isValidPackage("com.example;rm -rf /"))
        assertFalse(PrivilegedKeepAliveHelper.isValidPackage("com.example && id"))

        assertTrue(PrivilegedKeepAliveHelper.isValidComponent(component))
        assertFalse(PrivilegedKeepAliveHelper.isValidComponent("$component; id"))
        assertFalse(PrivilegedKeepAliveHelper.isValidComponent("$component\$(whoami)"))
    }
}
