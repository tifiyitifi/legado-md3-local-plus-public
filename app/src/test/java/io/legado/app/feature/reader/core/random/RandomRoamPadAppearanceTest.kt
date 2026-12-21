package io.legado.app.feature.reader.core.random

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RandomRoamPadAppearanceTest {

    @Test
    fun `default appearance round trips`() {
        val raw = RandomRoamPadAppearance.encode(RandomRoamPadAppearance.Default)

        assertEquals(RandomRoamPadAppearance.Default, RandomRoamPadAppearance.fromStorage(raw))
    }

    @Test
    fun `custom appearance round trips`() {
        val appearance = RandomRoamPadAppearance(
            autoBlockEnabled = false,
            startDelaySeconds = 7,
            autoFadeEnabled = false,
            autoFadeTargetAlpha = 0.45f,
            autoFadeEffect = RandomRoamFadeEffect.Instant,
            autoFadeDurationSeconds = 4,
            autoCollapseEnabled = true,
            autoCollapseEffect = RandomRoamFadeEffect.Gradient,
            autoCollapseDurationSeconds = 5,
            manualFadeEnabled = false,
            manualTargetAlpha = 0.6f,
            manualCollapseEnabled = true,
            ignoreSystemMotionScale = false,
        )

        assertEquals(
            appearance,
            RandomRoamPadAppearance.fromStorage(RandomRoamPadAppearance.encode(appearance)),
        )
    }

    @Test
    fun `old storage without manual fields keeps the automatic collapse mode`() {
        val decoded = RandomRoamPadAppearance.fromStorage("true;0.5;4;instant;2;icon")

        assertEquals(0.5f, decoded.autoFadeTargetAlpha)
        assertEquals(4, decoded.startDelaySeconds)
        assertEquals(RandomRoamFadeEffect.Instant, decoded.autoFadeEffect)
        assertEquals(2, decoded.autoFadeDurationSeconds)
        assertTrue(decoded.autoCollapseEnabled)
        assertTrue(decoded.manualCollapseEnabled)
        assertEquals(0.5f, decoded.manualTargetAlpha)
        assertTrue(decoded.ignoreSystemMotionScale)
    }

    @Test
    fun `old storage maps separate manual collapse and keeps timing`() {
        val raw = "true;0.3;2;gradient;3;pad;instant;3;icon;false"

        val decoded = RandomRoamPadAppearance.fromStorage(raw)

        assertFalse(decoded.autoCollapseEnabled)
        assertTrue(decoded.manualCollapseEnabled)
        assertEquals(RandomRoamFadeEffect.Gradient, decoded.autoCollapseEffect)
        assertEquals(3, decoded.autoCollapseDurationSeconds)
        assertEquals(0.3f, decoded.manualTargetAlpha)
        assertFalse(decoded.ignoreSystemMotionScale)
    }

    @Test
    fun `values are clamped to supported ranges`() {
        val appearance = RandomRoamPadAppearance(
            autoFadeTargetAlpha = 2f,
            startDelaySeconds = 0,
            autoFadeDurationSeconds = 99,
            autoCollapseDurationSeconds = 0,
            manualTargetAlpha = 0f,
        ).normalized()

        assertEquals(RandomRoamPadAppearance.MaxTargetAlpha, appearance.autoFadeTargetAlpha)
        assertEquals(RandomRoamPadAppearance.MinSeconds, appearance.startDelaySeconds)
        assertEquals(RandomRoamPadAppearance.MaxDurationSeconds, appearance.autoFadeDurationSeconds)
        assertEquals(RandomRoamPadAppearance.MinSeconds, appearance.autoCollapseDurationSeconds)
        assertEquals(RandomRoamPadAppearance.MinTargetAlpha, appearance.manualTargetAlpha)
    }

    @Test
    fun `non finite opacity falls back to default`() {
        assertEquals(
            RandomRoamPadAppearance.DefaultTargetAlpha,
            RandomRoamPadAppearance(autoFadeTargetAlpha = Float.NaN)
                .normalized()
                .autoFadeTargetAlpha,
        )
    }

    @Test
    fun `blank storage uses defaults`() {
        assertEquals(RandomRoamPadAppearance.Default, RandomRoamPadAppearance.fromStorage(null))
        assertEquals(RandomRoamPadAppearance.Default, RandomRoamPadAppearance.fromStorage(""))
    }

    @Test
    fun `malformed fields fall back one by one`() {
        val decoded = RandomRoamPadAppearance.fromStorage(
            "not-a-bool;0.5;oops;unknown;3;unknown",
        )

        assertTrue(decoded.autoBlockEnabled)
        assertEquals(0.5f, decoded.autoFadeTargetAlpha)
        assertEquals(RandomRoamPadAppearance.DefaultStartDelaySeconds, decoded.startDelaySeconds)
        assertEquals(RandomRoamFadeEffect.Gradient, decoded.autoFadeEffect)
        assertEquals(3, decoded.autoFadeDurationSeconds)
        assertFalse(decoded.autoCollapseEnabled)
        assertFalse(decoded.manualCollapseEnabled)
        assertTrue(decoded.autoFadeEnabled)
        assertTrue(decoded.manualFadeEnabled)
        assertEquals(0.5f, decoded.manualTargetAlpha)
        assertTrue(decoded.ignoreSystemMotionScale)
    }

    @Test
    fun `fade only dims the whole pad`() {
        val state = RandomRoamPadAppearance(
            autoFadeTargetAlpha = 0.4f,
            autoCollapseEnabled = false,
        ).resolveBlockState(manual = false)

        assertFalse(state.collapsed)
        assertEquals(0.4f, state.padAlpha)
        assertEquals(1f, state.padScale)
        assertEquals(0f, state.iconAlpha)
    }

    @Test
    fun `collapse without fade keeps the icon fully opaque`() {
        val state = RandomRoamPadAppearance(
            autoFadeEnabled = false,
            autoCollapseEnabled = true,
        ).resolveBlockState(manual = false)

        assertTrue(state.collapsed)
        assertEquals(0f, state.padAlpha)
        assertEquals(RandomRoamPadAppearance.CollapsedScale, state.padScale)
        assertEquals(1f, state.iconAlpha)
        assertEquals(1f, state.iconScale)
    }

    @Test
    fun `fade and collapse combine on separate surfaces`() {
        val state = RandomRoamPadAppearance(
            autoFadeTargetAlpha = 0.3f,
            autoCollapseEnabled = true,
        ).resolveBlockState(manual = false)

        assertTrue(state.collapsed)
        assertEquals(0f, state.padAlpha)
        assertEquals(0.3f, state.iconAlpha)
    }

    @Test
    fun `both actions off leave the pad expanded`() {
        val state = RandomRoamPadAppearance(
            autoFadeEnabled = false,
            autoCollapseEnabled = false,
        ).resolveBlockState(manual = false)

        assertFalse(state.collapsed)
        assertEquals(1f, state.padAlpha)
        assertEquals(0f, state.iconAlpha)
    }

    @Test
    fun `manual preset is independent from the automatic one`() {
        val autoFadeOnly = RandomRoamPadAppearance(
            autoFadeEnabled = false,
            autoFadeTargetAlpha = 1f,
            manualFadeEnabled = true,
            manualTargetAlpha = 0.3f,
        )
        assertEquals(1f, autoFadeOnly.resolveBlockState(manual = false).padAlpha)
        assertEquals(0.3f, autoFadeOnly.resolveBlockState(manual = true).padAlpha)

        val manualFadeOnly = RandomRoamPadAppearance(
            autoFadeEnabled = true,
            autoFadeTargetAlpha = 0.4f,
            manualFadeEnabled = false,
            manualTargetAlpha = 1f,
        )
        assertEquals(0.4f, manualFadeOnly.resolveBlockState(manual = false).padAlpha)
        assertEquals(1f, manualFadeOnly.resolveBlockState(manual = true).padAlpha)
    }

    @Test
    fun `manual collapse uses the manual target`() {
        val state = RandomRoamPadAppearance(
            manualFadeEnabled = true,
            manualTargetAlpha = 0.2f,
            manualCollapseEnabled = true,
        ).resolveBlockState(manual = true)

        assertTrue(state.collapsed)
        assertEquals(0f, state.padAlpha)
        assertEquals(0.2f, state.iconAlpha)
    }
}
