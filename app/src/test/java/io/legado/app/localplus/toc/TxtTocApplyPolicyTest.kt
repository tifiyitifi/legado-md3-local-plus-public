package io.legado.app.localplus.toc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TxtTocApplyPolicyTest {

    @Test
    fun `user rule survives a modified file and a confident detection`() {
        val decision = TxtTocApplyPolicy.decide(
            existingTocUrl = "第[0-9]+章.*",
            existingOrigin = TxtTocRuleOrigin.USER,
            allowReplaceExisting = true,
            detectedChapterRule = "Chapter [0-9]+",
            detectedVolumeRule = "Volume [0-9]+",
            detectedAutoApplicable = true,
            fallbackChapterRule = "第[0-9]+章.*",
        )

        assertEquals("第[0-9]+章.*", decision.tocUrl)
        assertFalse(decision.autoApplied)
        assertNull(decision.volumeRule)
        assertEquals(TxtTocRuleOrigin.USER, decision.origin)
    }

    @Test
    fun `blank rule auto applies a confident detection with its volume rule`() {
        val decision = TxtTocApplyPolicy.decide(
            existingTocUrl = "",
            existingOrigin = null,
            allowReplaceExisting = true,
            detectedChapterRule = "Chapter [0-9]+",
            detectedVolumeRule = "Volume [0-9]+",
            detectedAutoApplicable = true,
            fallbackChapterRule = "第[0-9]+章.*",
        )

        assertEquals("Chapter [0-9]+", decision.tocUrl)
        assertTrue(decision.autoApplied)
        assertEquals("Volume [0-9]+", decision.volumeRule)
        assertEquals(TxtTocRuleOrigin.SMART, decision.origin)
    }

    @Test
    fun `blank rule falls back to a matching preset when detection is not applicable`() {
        val decision = TxtTocApplyPolicy.decide(
            existingTocUrl = "",
            existingOrigin = null,
            allowReplaceExisting = true,
            detectedChapterRule = null,
            detectedVolumeRule = null,
            detectedAutoApplicable = false,
            fallbackChapterRule = "第[0-9]+章.*",
        )

        assertEquals("第[0-9]+章.*", decision.tocUrl)
        assertFalse(decision.autoApplied)
        assertNull(decision.volumeRule)
        assertEquals(TxtTocRuleOrigin.LEGACY, decision.origin)
    }

    @Test
    fun `automatic rule is replaced only when re-evaluation is allowed`() {
        val decision = TxtTocApplyPolicy.decide(
            existingTocUrl = "第[0-9]+章.*",
            existingOrigin = TxtTocRuleOrigin.LEGACY,
            allowReplaceExisting = true,
            detectedChapterRule = "Chapter [0-9]+",
            detectedVolumeRule = null,
            detectedAutoApplicable = true,
            fallbackChapterRule = null,
        )

        assertEquals("Chapter [0-9]+", decision.tocUrl)
        assertTrue(decision.autoApplied)
        assertEquals(TxtTocRuleOrigin.SMART, decision.origin)
    }

    @Test
    fun `automatic rule is kept when detection fails`() {
        val decision = TxtTocApplyPolicy.decide(
            existingTocUrl = "第[0-9]+章.*",
            existingOrigin = TxtTocRuleOrigin.SMART,
            allowReplaceExisting = true,
            detectedChapterRule = "Chapter [0-9]+",
            detectedVolumeRule = null,
            detectedAutoApplicable = false,
            fallbackChapterRule = "规则库",
        )

        assertEquals("第[0-9]+章.*", decision.tocUrl)
        assertFalse(decision.autoApplied)
        assertEquals(TxtTocRuleOrigin.SMART, decision.origin)
    }

    @Test
    fun `automatic rule is kept when re-evaluation is disabled`() {
        val decision = TxtTocApplyPolicy.decide(
            existingTocUrl = "第[0-9]+章.*",
            existingOrigin = TxtTocRuleOrigin.LEGACY,
            allowReplaceExisting = false,
            detectedChapterRule = "Chapter [0-9]+",
            detectedVolumeRule = null,
            detectedAutoApplicable = true,
            fallbackChapterRule = null,
        )

        assertEquals("第[0-9]+章.*", decision.tocUrl)
        assertFalse(decision.autoApplied)
        assertEquals(TxtTocRuleOrigin.LEGACY, decision.origin)
    }

    @Test
    fun `blank rule without detection or fallback stays empty`() {
        val decision = TxtTocApplyPolicy.decide(
            existingTocUrl = "",
            existingOrigin = null,
            allowReplaceExisting = false,
            detectedChapterRule = null,
            detectedVolumeRule = null,
            detectedAutoApplicable = false,
            fallbackChapterRule = null,
        )

        assertEquals("", decision.tocUrl)
        assertFalse(decision.autoApplied)
        assertNull(decision.origin)
    }

    @Test
    fun `blank rule detects when smart detection is enabled`() {
        val plan = TxtTocDetectionPolicy.plan(
            existingTocUrl = "",
            existingOrigin = null,
            fileModified = false,
            smartEnabled = true,
            reevaluateOnChange = true,
        )

        assertTrue(plan.shouldDetect)
        assertFalse(plan.locked)
    }

    @Test
    fun `unknown existing rule is treated as manual and locked`() {
        val plan = TxtTocDetectionPolicy.plan(
            existingTocUrl = "第[0-9]+章.*",
            existingOrigin = null,
            fileModified = true,
            smartEnabled = true,
            reevaluateOnChange = true,
        )

        assertFalse(plan.shouldDetect)
        assertTrue(plan.locked)
    }

    @Test
    fun `automatic rule is not re-detected while the file is unchanged`() {
        val plan = TxtTocDetectionPolicy.plan(
            existingTocUrl = "第[0-9]+章.*",
            existingOrigin = TxtTocRuleOrigin.LEGACY,
            fileModified = false,
            smartEnabled = true,
            reevaluateOnChange = true,
        )

        assertFalse(plan.shouldDetect)
        assertFalse(plan.locked)
    }

    @Test
    fun `automatic rule is re-detected after the file changes`() {
        val plan = TxtTocDetectionPolicy.plan(
            existingTocUrl = "第[0-9]+章.*",
            existingOrigin = TxtTocRuleOrigin.SMART,
            fileModified = true,
            smartEnabled = true,
            reevaluateOnChange = true,
        )

        assertTrue(plan.shouldDetect)
        assertFalse(plan.locked)
    }

    @Test
    fun `automatic rule is not re-detected when the setting is off`() {
        val plan = TxtTocDetectionPolicy.plan(
            existingTocUrl = "第[0-9]+章.*",
            existingOrigin = TxtTocRuleOrigin.LEGACY,
            fileModified = true,
            smartEnabled = true,
            reevaluateOnChange = false,
        )

        assertFalse(plan.shouldDetect)
        assertFalse(plan.locked)
    }

    @Test
    fun `smart detection stays off with the master switch`() {
        val plan = TxtTocDetectionPolicy.plan(
            existingTocUrl = "",
            existingOrigin = null,
            fileModified = true,
            smartEnabled = false,
            reevaluateOnChange = true,
        )

        assertFalse(plan.shouldDetect)
        assertFalse(plan.locked)
    }

    @Test
    fun `manually cleared rule keeps the user origin`() {
        val decision = TxtTocApplyPolicy.decide(
            existingTocUrl = "",
            existingOrigin = TxtTocRuleOrigin.USER,
            allowReplaceExisting = false,
            detectedChapterRule = null,
            detectedVolumeRule = null,
            detectedAutoApplicable = false,
            fallbackChapterRule = null,
        )

        assertEquals("", decision.tocUrl)
        assertFalse(decision.autoApplied)
        assertEquals(TxtTocRuleOrigin.USER, decision.origin)
    }
}
