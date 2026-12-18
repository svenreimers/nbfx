/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
package org.netbeans.modules.nbfx.platform.theme;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javafx.application.ColorScheme;
import javafx.scene.paint.Color;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * The text of every bundled theme reads at the AA contrast for normal text, 4.5:1 (WCAG 2.1,
 * 1.4.3), on what it sits on. A token is read as the theme sets it, over the platform defaults,
 * with references followed, so the test sees what the scene would.
 */
public class ThemeContrastTest {

    /** The AA contrast of normal text. */
    private static final double AA = 4.5;

    private static final List<String> THEMES =
            List.of("light", "dark", "solarized-dark", "high-contrast", "template");

    private static final Pattern DEFINITION =
            Pattern.compile("(?m)^\\s*(-[a-z][A-Za-z0-9-]*)\\s*:\\s*([^;]+);");

    /** Text and the fill it reads on. */
    private record Pair(String text, String fill) {}

    private static final List<Pair> TEXT_ON = List.of(
            new Pair("-nbfx-text-strong", "-nbfx-surface"),
            new Pair("-nbfx-text", "-nbfx-surface"),
            new Pair("-nbfx-text-muted", "-nbfx-surface"),
            new Pair("-nbfx-text-faint", "-nbfx-surface"),
            new Pair("-nbfx-accent-text", "-nbfx-surface"),
            new Pair("-nbfx-danger", "-nbfx-surface"),
            new Pair("-nbfx-output-success", "-nbfx-surface"),
            new Pair("-nbfx-on-accent", "-nbfx-accent"),
            // The accent as the mouse is over it, with the same text on it.
            new Pair("-nbfx-on-accent", "-nbfx-accent-hover"),
            // What the mouse is over: a row, a button, a tab, the header of a column.
            new Pair("-nbfx-text", "-nbfx-hover"),
            new Pair("-nbfx-text-strong", "-nbfx-hover"),
            // The row selected in a view that is not focused: its text, and the name of a
            // changed file on it, by change.
            new Pair("-nbfx-text-strong", "-nbfx-neutral"),
            new Pair("-nbfx-neutral-added", "-nbfx-neutral"),
            new Pair("-nbfx-neutral-modified", "-nbfx-neutral"),
            new Pair("-nbfx-neutral-deleted", "-nbfx-neutral"),
            new Pair("-nbfx-neutral-conflicted", "-nbfx-neutral"),
            // The tabs of a diff, as those of the docking area: the one shown, on the canvas;
            // the others while the focus is in it, and under the mouse; a button of its bar
            // that is pressed in.
            new Pair("-nbfx-text-strong", "-nbfx-canvas"),
            new Pair("-nbfx-text-strong", "-nbfx-chrome-active"),
            new Pair("-nbfx-text-strong", "-nbfx-chrome-hover"),
            new Pair("-nbfx-text-strong", "-nbfx-pressed"),
            // The header of a column.
            new Pair("-nbfx-text", "-nbfx-canvas"),
            new Pair("-nbfx-editor-text-error", "-nbfx-editor-bg"));

    @Test
    public void theTextOfEveryBundledThemeReadsAtAA() throws IOException {
        List<String> failing = new ArrayList<>();
        for (String theme : THEMES) {
            Map<String, String> tokens = tokensOf(theme);
            for (Pair pair : TEXT_ON) {
                double ratio = contrast(colorOf(tokens, pair.text()), colorOf(tokens, pair.fill()));
                if (ratio < AA) {
                    failing.add(String.format(Locale.ROOT, "%s: %s on %s is %.2f:1",
                            theme, pair.text(), pair.fill(), ratio));
                }
            }
        }
        assertTrue("text under the AA contrast of 4.5:1: " + failing, failing.isEmpty());
    }

    /** The least angle between two hues, of the 360 of the wheel, for them to be told apart. */
    private static final double APART = 30;

    /**
     * The marks of the strip at the edge of the editor are not text, and AA is not asked of
     * them: an occurrence is told from a match of the search, from a warning and from an error
     * by its hue, in every theme - each of them a colour, not a grey, for a hue to tell.
     */
    @Test
    public void theMarkOfAnOccurrenceIsToldApartFromThoseOfASearchAWarningAndAnError() throws IOException {
        List<String> failing = new ArrayList<>();
        for (String theme : THEMES) {
            Map<String, String> tokens = tokensOf(theme);
            Color occurrence = colorOf(tokens, "-nbfx-editor-stripe-occurrence");
            if (occurrence.getSaturation() < 0.2) {
                failing.add(theme + ": -nbfx-editor-stripe-occurrence is a grey");
            }
            for (String other : List.of("-nbfx-editor-search-match", "-nbfx-editor-squiggle-warning",
                    "-nbfx-editor-squiggle-error")) {
                Color colour = colorOf(tokens, other);
                double apart = Math.abs(occurrence.getHue() - colour.getHue());
                apart = Math.min(apart, 360 - apart);
                if (colour.getSaturation() < 0.2 || apart < APART) {
                    failing.add(String.format(Locale.ROOT, "%s: -nbfx-editor-stripe-occurrence is %.0f degrees from %s",
                            theme, apart, other));
                }
            }
        }
        assertTrue("marks of the strip that are not told apart: " + failing, failing.isEmpty());
    }

    /**
     * The name of a changed file keeps a colour of its change on the row selected in a view
     * without the focus: the one made for that bar, in each of the three views that colour it,
     * and not the one of the surface, which does not read there.
     */
    @Test
    public void aChangedFileOnTheRowSelectedWithoutTheFocusTakesTheColourMadeForItsBar() throws IOException {
        Path root = NbfxThemeTest.repositoryRoot();
        for (String sheet : List.of(
                "nbfx-java/nbfx.java.navigation/src/org/netbeans/modules/nbfx/java/navigation/fileexplorer.css",
                "nbfx-ide/nbfx.ide.vcs/src/org/netbeans/modules/nbfx/ide/vcs/vcs.css",
                "nbfx-ide/nbfx.ide.diff/src/org/netbeans/modules/nbfx/ide/diff/diff.css")) {
            String text = Files.readString(root.resolve(sheet), StandardCharsets.UTF_8)
                    .replaceAll("(?s)/\\*.*?\\*/", "");
            List<String> onTheBar = new ArrayList<>();
            Matcher rule = Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(text);
            while (rule.find()) {
                String selector = rule.group(1);
                Matcher fill = Pattern.compile("-fx-text-fill:\\s*([^;]+);").matcher(rule.group(2));
                if (!fill.find() || !selector.contains(":selected") || selector.contains(":focused")
                        || !(selector.contains("vcs-") || selector.contains("diff-file-"))) {
                    continue;
                }
                String value = fill.group(1).trim();
                assertTrue(sheet + ": " + selector.trim() + " is drawn with " + value,
                        value.startsWith("-nbfx-neutral-"));
                onTheBar.add(value);
            }
            assertEquals(sheet, List.of("-nbfx-neutral-added", "-nbfx-neutral-conflicted",
                    "-nbfx-neutral-deleted", "-nbfx-neutral-modified"), onTheBar.stream().sorted().toList());
        }
    }

    /**
     * The state line of the tooltip of a changed file is on the dark background of a tooltip in
     * every theme: its colours are of the tooltip, not tokens made for the surface, and read on
     * it - as dark as it is, {@code rgba(30, 30, 30, 0.8)}, and as light as it gets, over white.
     */
    @Test
    public void theStateOfAChangedFileReadsOnItsTooltip() throws IOException {
        Path css = NbfxThemeTest.repositoryRoot().resolve(
                "nbfx-java/nbfx.java.navigation/src/org/netbeans/modules/nbfx/java/navigation/fileexplorer.css");
        String text = Files.readString(css, StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");
        Matcher rule = Pattern.compile("\\.vcs-tooltip-state:(vcs-[a-z]+)\\s*\\{\\s*-fx-text-fill:\\s*([^;]+);").matcher(text);
        List<String> states = new ArrayList<>();
        while (rule.find()) {
            states.add(rule.group(1));
            String value = rule.group(2).trim();
            assertTrue(rule.group(1) + " is drawn with a token of the surface: " + value, value.startsWith("#"));
            for (Color tooltip : List.of(Color.rgb(30, 30, 30), Color.rgb(75, 75, 75))) {
                double ratio = contrast(Color.web(value), tooltip);
                assertTrue(String.format(Locale.ROOT, "%s is %.2f:1 on a tooltip", rule.group(1), ratio), ratio >= AA);
            }
        }
        assertEquals(List.of("vcs-added", "vcs-modified", "vcs-deleted", "vcs-conflicted"), states);
    }

    @Test
    public void theAccentAsTextReadsOnTheSurfaceWhereTheAccentItselfDoesNot() throws IOException {
        Map<String, String> dark = tokensOf("dark");
        assertTrue("the dark selection fill is not made to read as text",
                contrast(colorOf(dark, "-nbfx-accent"), colorOf(dark, "-nbfx-surface")) < AA);
        assertTrue("the dark accent as text reads on the surface",
                contrast(colorOf(dark, "-nbfx-accent-text"), colorOf(dark, "-nbfx-surface")) >= AA);

        Map<String, String> light = tokensOf("light");
        assertEquals("the light theme keeps one accent, as it reads both ways",
                colorOf(light, "-nbfx-accent"), colorOf(light, "-nbfx-accent-text"));
    }

    /**
     * The accent under the mouse has the text of the accent on it, and is the darker of the two
     * where that text is light, and the lighter where it is dark: away from its text, not
     * towards it.
     */
    @Test
    public void everyAccentOverlayReadsAtAAInEveryBundledTheme() throws IOException {
        List<String> accents = List.of("teal", "purple", "amber");
        List<Pair> pairs = List.of(
                new Pair("-nbfx-on-accent", "-nbfx-accent"),
                new Pair("-nbfx-on-accent", "-nbfx-accent-hover"),
                new Pair("-nbfx-accent-text", "-nbfx-surface"),
                new Pair("-nbfx-accent-text", "-nbfx-canvas"),
                new Pair("-nbfx-accent-text", "-nbfx-hover"));
        List<String> failing = new ArrayList<>();
        for (String theme : THEMES) {
            String mode = NbfxTheme.colorScheme(theme) == ColorScheme.DARK ? "dark" : "light";
            for (String accent : accents) {
                URL sheet = NbfxTheme.class.getResource("accents/" + mode + "/" + accent + ".css");
                assertNotNull("the " + accent + " accent overlay for " + mode + " is bundled", sheet);
                Map<String, String> overlay = definitions(sheet);
                for (String token : List.of("-nbfx-accent", "-nbfx-accent-hover",
                        "-nbfx-accent-tint", "-nbfx-on-accent", "-nbfx-accent-text")) {
                    assertTrue(theme + "/" + accent + " overlay defines " + token,
                            overlay.containsKey(token));
                }
                Map<String, String> tokens = new LinkedHashMap<>(tokensOf(theme));
                tokens.putAll(overlay);
                for (Pair pair : pairs) {
                    double ratio = contrast(colorOf(tokens, pair.text()), colorOf(tokens, pair.fill()));
                    if (ratio < AA) {
                        failing.add(String.format(Locale.ROOT, "%s/%s: %s on %s is %.2f:1",
                                theme, accent, pair.text(), pair.fill(), ratio));
                    }
                }
                double accentContrast = contrast(colorOf(tokens, "-nbfx-on-accent"),
                        colorOf(tokens, "-nbfx-accent"));
                double hoverContrast = contrast(colorOf(tokens, "-nbfx-on-accent"),
                        colorOf(tokens, "-nbfx-accent-hover"));
                if (hoverContrast < accentContrast) {
                    failing.add(String.format(Locale.ROOT,
                            "%s/%s: accent hover lowers its text contrast from %.2f:1 to %.2f:1",
                            theme, accent, accentContrast, hoverContrast));
                }
            }
        }
        assertTrue("accent overlays under the AA contrast of 4.5:1: " + failing, failing.isEmpty());
    }

    @Test
    public void theAccentUnderTheMouseMovesAwayFromItsText() throws IOException {
        for (String theme : THEMES) {
            Map<String, String> tokens = tokensOf(theme);
            Color text = colorOf(tokens, "-nbfx-on-accent");
            Color accent = colorOf(tokens, "-nbfx-accent");
            Color hover = colorOf(tokens, "-nbfx-accent-hover");
            assertFalse(theme + ": the accent under the mouse is the accent", accent.equals(hover));
            assertTrue(theme + ": the text reads no worse on the accent under the mouse",
                    contrast(text, hover) >= contrast(text, accent));
        }
    }

    @Test
    public void theContrastIsTheWcagOne() {
        assertEquals(21.0, contrast(Color.BLACK, Color.WHITE), 0.001);
        assertEquals(1.0, contrast(Color.WHITE, Color.WHITE), 0.001);
        // The grey the WCAG tools give as the lightest to pass AA on white, 4.54:1.
        assertEquals(4.54, contrast(Color.web("#767676"), Color.WHITE), 0.005);
    }

    /**
     * The accent is a fill; text in the accent colour takes -nbfx-accent-text, which a dark theme
     * sets lighter. Found as the whole value of a property that paints text, however it is
     * spaced, across lines, marked as important, or left without its semicolon at the end of a
     * rule. {@code -fx-fill} is among them, as the paint of a {@code Text}: it is that of a shape
     * too, and a shape meant to be in the accent is to be left out here by name when there is one.
     */
    private static final Pattern ACCENT_AS_TEXT = Pattern.compile(
            "(?<![\\w-])(-fx-text-fill|-fx-fill|-fx-prompt-text-fill|-fx-highlight-text-fill"
            + "|-fx-text-inner-color|-fx-text-base-color|-fx-text-background-color)"
            + "\\s*:\\s*-nbfx-accent\\s*(?:!\\s*important\\s*)?(?=;|\\}|\\z)");

    @Test
    public void theAccentFillAsTextIsFoundHoweverItIsWritten() {
        for (String text : List.of(
                "-fx-text-fill: -nbfx-accent;",
                "-fx-text-fill:-nbfx-accent;",
                "-fx-text-fill  :\n        -nbfx-accent\n    ;",
                "-fx-text-fill: -nbfx-accent !important;",
                "-fx-text-fill: -nbfx-accent ! important ;",
                ".link { -fx-text-fill: -nbfx-accent }",
                "-fx-text-fill: -nbfx-accent",
                "-fx-fill: -nbfx-accent;",
                "-fx-prompt-text-fill: -nbfx-accent;",
                "-fx-highlight-text-fill: -nbfx-accent;",
                "-fx-text-inner-color: -nbfx-accent;",
                "-fx-text-base-color: -nbfx-accent;",
                "-fx-text-background-color: -nbfx-accent;")) {
            assertTrue(text, ACCENT_AS_TEXT.matcher(text).find());
        }
        for (String fill : List.of(
                "-fx-text-fill: -nbfx-accent-text;",
                "-fx-text-fill: -nbfx-accent-hover;",
                "-fx-background-color: -nbfx-accent;",
                "-fx-border-color: -nbfx-accent;",
                "-fx-highlight-fill: -nbfx-accent;",
                "-fx-selection-bar: -nbfx-accent;",
                "-nbfx-accent-text: -nbfx-accent;")) {
            assertFalse(fill, ACCENT_AS_TEXT.matcher(fill).find());
        }
    }

    @Test
    public void noStylesheetDrawsTextWithTheAccentFill() throws IOException {
        Path root = NbfxThemeTest.repositoryRoot();
        List<String> offenders = new ArrayList<>();
        for (String cluster : List.of("nbfx-platform", "nbfx-ide", "nbfx-java")) {
            // Where it really is: in a build the clusters are reached through links, which a
            // walk does not go through.
            Path folder = root.resolve(cluster);
            assertTrue("no sources of " + cluster + " under " + root, Files.isDirectory(folder));
            folder = folder.toRealPath();
            try (Stream<Path> files = Files.walk(folder)) {
                List<Path> stylesheets = files.filter(ThemeContrastTest::isStylesheet).toList();
                assertFalse("no stylesheet found under " + folder, stylesheets.isEmpty());
                for (Path css : stylesheets) {
                    String text = Files.readString(css, StandardCharsets.UTF_8)
                            .replaceAll("(?s)/\\*.*?\\*/", "");
                    Matcher found = ACCENT_AS_TEXT.matcher(text);
                    while (found.find()) {
                        offenders.add(cluster + "/" + folder.relativize(css) + ": " + found.group(1));
                    }
                }
            }
        }
        assertTrue("text drawn with -nbfx-accent, the fill, instead of -nbfx-accent-text: " + offenders,
                offenders.isEmpty());
    }

    private static boolean isStylesheet(Path path) {
        String name = path.toString().replace('\\', '/');
        return Files.isRegularFile(path) && name.endsWith(".css")
                && !name.contains("/build/") && !name.contains("/dist/");
    }

    /** The tokens as the theme leaves them: the platform defaults, then the theme over them. */
    static Map<String, String> tokensOf(String theme) throws IOException {
        Map<String, String> tokens = new LinkedHashMap<>();
        URL defaults = NbfxTheme.class.getResource("impl/defaults.css");
        assertNotNull("the platform defaults are bundled", defaults);
        tokens.putAll(definitions(defaults));
        URL sheet = NbfxTheme.class.getResource("themes/" + theme + ".css");
        assertNotNull("the " + theme + " theme is bundled", sheet);
        tokens.putAll(definitions(sheet));
        return tokens;
    }

    private static Map<String, String> definitions(URL stylesheet) throws IOException {
        String text;
        try (InputStream in = stylesheet.openStream()) {
            text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        text = text.replaceAll("(?s)/\\*.*?\\*/", "");
        Map<String, String> definitions = new LinkedHashMap<>();
        Matcher matcher = DEFINITION.matcher(text);
        while (matcher.find()) {
            definitions.put(matcher.group(1), matcher.group(2).trim());
        }
        return definitions;
    }

    /** A token's colour, following references to other tokens. */
    static Color colorOf(Map<String, String> tokens, String token) {
        String value = token;
        for (int hops = 0; hops < 16; hops++) {
            String next = tokens.get(value);
            assertNotNull(value + " is not defined (following " + token + ")", next);
            if (!next.startsWith("-")) {
                Color color = Color.web(next);
                assertEquals(token + " is translucent; its contrast depends on what is under it",
                        1.0, color.getOpacity(), 0.0);
                return color;
            }
            value = next;
        }
        throw new AssertionError(token + " refers to itself");
    }

    /** The WCAG 2.1 contrast ratio of two opaque colours. */
    static double contrast(Color a, Color b) {
        double la = luminance(a);
        double lb = luminance(b);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }

    private static double luminance(Color color) {
        return 0.2126 * linear(color.getRed())
                + 0.7152 * linear(color.getGreen())
                + 0.0722 * linear(color.getBlue());
    }

    private static double linear(double channel) {
        return channel <= 0.03928 ? channel / 12.92 : Math.pow((channel + 0.055) / 1.055, 2.4);
    }
}
