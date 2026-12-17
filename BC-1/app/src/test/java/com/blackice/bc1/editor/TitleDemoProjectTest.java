package com.blackice.bc1.editor;

import org.junit.Test;
import static org.junit.Assert.*;

public final class TitleDemoProjectTest {
    @Test public void sceneNeedsOnlyTheTitleAndBackgroundAndExportsForThreeSeconds() {
        EditProject project = TitleDemoProject.create("My story", TitleDemoProject.FADE);
        assertEquals("16:9", project.ratioName());
        assertEquals(30, project.frameRate);
        assertEquals(3000, project.durationMs());
        assertEquals(2, project.overlays.size());
        assertTrue(project.clips.isEmpty());
        assertTrue(project.library.isEmpty());
        assertTrue(project.landmarks.isEmpty());
        assertNull(project.music);
        EditProject.Overlay background = project.overlays.get(0);
        assertEquals(1, background.shape);
        assertEquals(TitleDemoProject.BACKGROUND_COLOR, background.color);
        assertEquals(16f / 9f, background.scale / background.heightScale, .00001f);
        EditProject.Overlay title = project.overlays.get(1);
        assertEquals("My story", title.text);
        assertEquals(0, title.shape);
        assertEquals(1, title.alignment);
        assertEquals(0f, title.x, 0f);
        assertEquals(1f, title.motion.value(Motion.OPACITY, project.playheadMs, 0f), 0f);
        project.validate();
    }

    @Test public void fadeStaysStationaryAndHoldsItsVisibleEnding() {
        EditProject.Overlay title = TitleDemoProject.create("Hello", TitleDemoProject.FADE).overlays.get(1);
        assertTrue(title.motion.curves.get(Motion.X).isEmpty());
        assertTrue(title.motion.curves.get(Motion.Y).isEmpty());
        assertEquals(0f, title.motion.value(Motion.OPACITY, 0, 1), 0f);
        float middle = title.motion.value(Motion.OPACITY, 400, 0);
        assertTrue(middle > 0 && middle < 1);
        assertEquals(1f, title.motion.value(Motion.OPACITY, 800, 0), 0f);
        assertEquals(1f, title.motion.value(Motion.OPACITY, 2999, 0), 0f);
    }

    @Test public void changingSlideToFadeRemovesMovementWithoutSharingLayersOrKeys() {
        EditProject slide = TitleDemoProject.create("A new title", TitleDemoProject.SLIDE);
        EditProject fade = TitleDemoProject.create("A new title", TitleDemoProject.FADE);
        EditProject.Overlay moving = slide.overlays.get(1), still = fade.overlays.get(1);
        assertTrue(moving.motion.value(Motion.Y, 0, 0) < moving.y);
        assertEquals(moving.y, moving.motion.value(Motion.Y, 800, 0), 0f);
        assertEquals(moving.y, moving.motion.value(Motion.Y, 2999, 0), 0f);
        assertTrue(still.motion.curves.get(Motion.Y).isEmpty());
        assertNotEquals(slide.id, fade.id);
        assertNotEquals(moving.id, still.id);
        assertNotSame(moving.motion.curves.get(Motion.OPACITY).get(0), still.motion.curves.get(Motion.OPACITY).get(0));
        moving.motion.curves.get(Motion.OPACITY).get(0).value = .5f;
        assertEquals(0f, still.motion.value(Motion.OPACITY, 0, 0), 0f);
    }

    @Test public void spacingBlankInputAndUnicodeAreSafeAndLimited() {
        assertEquals("", TitleDemoProject.sanitizeTitle(null));
        assertEquals("", TitleDemoProject.sanitizeTitle(" \t\n "));
        assertEquals("My new story", TitleDemoProject.sanitizeTitle("  My\t new\n\u00a0story  "));
        assertEquals("AB", TitleDemoProject.sanitizeTitle("A\u0000B"));
        String faces = new String(new int[]{0x1F600}, 0, 1).repeat(100);
        String bounded = TitleDemoProject.sanitizeTitle(faces);
        assertEquals(80, bounded.codePointCount(0, bounded.length()));
        assertTrue(Character.isLowSurrogate(bounded.charAt(bounded.length() - 1)));
        EditProject empty = TitleDemoProject.create("", TitleDemoProject.FADE);
        assertEquals("", empty.overlays.get(1).text);
        assertEquals(3000, empty.durationMs());
        empty.validate();
    }

    @Test public void longTitlesStayWithinFourReadableLinesWithoutLosingWords() {
        String[] inputs = {
                "ABCDEFGHIJKLMNO ".repeat(5),
                "X".repeat(80),
                "A longer title can tell the beginning of a story without filling the whole screen",
                new String(new int[]{0x1F680}, 0, 1).repeat(80)
        };
        for (String input : inputs) {
            EditProject project = TitleDemoProject.create(input, TitleDemoProject.SLIDE);
            EditProject.Overlay title = project.overlays.get(1);
            String[] lines = title.text.split("\n", -1);
            assertTrue(lines.length <= 4);
            assertTrue(title.scale >= 1.4f);
            assertTrue(title.text.length() <= 200);
            assertEquals(TitleDemoProject.sanitizeTitle(input).replace(" ", ""), title.text.replace(" ", "").replace("\n", ""));
            for (String line : lines) {
                assertFalse(line.isEmpty());
                assertFalse(Character.isLowSurrogate(line.charAt(0)));
                assertFalse(Character.isHighSurrogate(line.charAt(line.length() - 1)));
            }
            project.validate();
        }
    }

    @Test public void unsupportedAnimationIsRejected() {
        try { TitleDemoProject.create("Title", 7); fail("Unsupported animation must not silently change the choice"); }
        catch (IllegalArgumentException expected) { assertTrue(expected.getMessage().contains("Highlight")); }
    }

    @Test public void highlightKeepsWordsVisibleAndStationaryWhileOnlyTheMarkerReveals() {
        EditProject project = TitleDemoProject.create("YOUR STORY", TitleDemoProject.HIGHLIGHT);
        EditProject.Overlay title = project.overlays.get(1);
        assertEquals(3000, project.durationMs());
        assertTrue(title.motion.curves.get(Motion.X).isEmpty());
        assertTrue(title.motion.curves.get(Motion.Y).isEmpty());
        assertTrue(title.motion.curves.get(Motion.OPACITY).isEmpty());
        assertEquals(1f, title.motion.value(Motion.OPACITY, 0, title.opacity), 0f);
        assertEquals(0f, title.motion.value(Motion.DRAW_PROGRESS, 0, 1), 0f);
        assertTrue(title.motion.value(Motion.DRAW_PROGRESS, 400, 0) > 0);
        assertTrue(title.motion.value(Motion.DRAW_PROGRESS, 400, 0) < 1);
        assertEquals(1f, title.motion.value(Motion.DRAW_PROGRESS, 800, 0), 0f);
        assertEquals(1f, title.motion.value(Motion.DRAW_PROGRESS, 2999, 0), 0f);
        assertNull("Highlight must not repurpose grouping metadata", title.group);
        EditProject.Overlay fade = TitleDemoProject.create("YOUR STORY", TitleDemoProject.FADE).overlays.get(1);
        assertTrue("Changing back to Fade removes the marker animation", fade.motion.curves.get(Motion.DRAW_PROGRESS).isEmpty());
        project.validate();
    }

    @Test public void wordSelectionUsesOccurrencesAndDefaultsSafelyWhenTextChanges() {
        assertArrayEquals(new String[]{"GO", "GO", "NOW"}, TitleDemoProject.words(" GO\tGO\n NOW "));
        assertEquals(2, TitleDemoProject.resolveWordIndex("GO GO NOW", -1));
        assertEquals(0, TitleDemoProject.resolveWordIndex("GO GO NOW", 0));
        assertEquals(1, TitleDemoProject.resolveWordIndex("GO GO NOW", 1));
        assertEquals(0, TitleDemoProject.resolveWordIndex("Changed", 2));
        assertEquals(-1, TitleDemoProject.resolveWordIndex(" \n ", 0));
        assertEquals(0, TitleDemoProject.words(null).length);
    }

    @Test public void wrappedWordSpansRetainEveryOccurrenceAndUnicodeFragment() {
        String raw = "GO GO " + new String(new int[]{0x1F680}, 0, 1).repeat(48) + " FINISH";
        EditProject project = TitleDemoProject.create(raw, TitleDemoProject.HIGHLIGHT);
        String[] lines = project.overlays.get(1).text.split("\n", -1);
        String[] words = TitleDemoProject.words(raw);
        StringBuilder[] restored = new StringBuilder[words.length];
        for (int i = 0; i < restored.length; i++) restored[i] = new StringBuilder();
        int longFragments = 0;
        for (TitleDemoProject.WordSpan span : TitleDemoProject.wordSpans(raw)) {
            assertTrue(span.line >= 0 && span.line < lines.length);
            String fragment = lines[span.line].substring(span.start, span.end);
            assertFalse(fragment.isEmpty());
            assertFalse(Character.isLowSurrogate(fragment.charAt(0)));
            assertFalse(Character.isHighSurrogate(fragment.charAt(fragment.length() - 1)));
            restored[span.wordIndex].append(fragment);
            if (span.wordIndex == 2) longFragments++;
        }
        assertTrue("One long word remains selectable across multiple lines", longFragments > 1);
        for (int i = 0; i < words.length; i++) assertEquals(words[i], restored[i].toString());
    }

    @Test public void matchingRenderedLinesCanStillRepresentDifferentWordOccurrences() {
        String word = "abcdefghijklmnopqrstuv";
        String joined = word + word, separate = word + " " + word;
        assertEquals(TitleDemoProject.create(joined, TitleDemoProject.HIGHLIGHT).overlays.get(1).text,
                TitleDemoProject.create(separate, TitleDemoProject.HIGHLIGHT).overlays.get(1).text);
        java.util.List<TitleDemoProject.WordSpan> one = TitleDemoProject.wordSpans(joined);
        java.util.List<TitleDemoProject.WordSpan> two = TitleDemoProject.wordSpans(separate);
        assertEquals(2, one.size());
        assertEquals(2, two.size());
        assertEquals(0, one.get(0).wordIndex);
        assertEquals(0, one.get(1).wordIndex);
        assertEquals(0, two.get(0).wordIndex);
        assertEquals(1, two.get(1).wordIndex);
    }
}
