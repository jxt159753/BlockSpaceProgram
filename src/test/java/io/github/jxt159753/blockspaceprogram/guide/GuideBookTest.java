package io.github.jxt159753.blockspaceprogram.guide;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class GuideBookTest {
    private static final String NAMESPACE = "blockspaceprogram";
    private static final String PREFIX = NAMESPACE + ":";
    private static final String WIKI_PATH = "/jxt159753/BlockSpaceProgram/wiki/";
    private static final Path ROOT = Path.of(System.getProperty("blockspaceprogram.projectDirectory"));
    private static final Path RESOURCES = ROOT.resolve("src/main/resources");
    private static final Path ASSETS = RESOURCES.resolve("assets").resolve(NAMESPACE);
    private static final Path DATA = RESOURCES.resolve("data").resolve(NAMESPACE);
    private static final Path GUIDE = ASSETS.resolve("patchouli_books/guide");
    private static final Path IMAGES = ASSETS.resolve("textures/gui/guide");
    private static final List<String> LOCALES = List.of("en_us", "zh_cn");
    private static final Pattern FILE_ID = Pattern.compile("blockspaceprogram:([a-z0-9_./-]+)(?:\\[.*])?");
    private static final Pattern BOOK_WIKI_LINK = Pattern.compile("\\$\\(l:(https://github\\.com" + WIKI_PATH + "[^)]+)\\)");
    private static final Pattern BOOK_LINK = Pattern.compile("\\$\\(l:([^)]+)\\)");
    private static final Pattern BOOK_MACRO = Pattern.compile("\\$\\(([^)]+)\\)");
    // Minecraft 1.21.1 default font and Patchouli 1.21.1-93 text pages, measured at GUI scales 2 and 3.
    private static final int TEXT_WIDTH = 116;
    private static final int TEXT_BOTTOM = 156;
    private static final int LINE_HEIGHT = 9;
    private static final int FIRST_PAGE_TEXT_TOP = 22;
    private static final int TITLED_TEXT_TOP = 12;
    private static final int UNTITLED_TEXT_TOP = -4;
    // Keep the Markdown syntax and GitHub slug rules in sync with check-wiki-links.py.
    private static final Pattern FENCE = Pattern.compile("^ {0,3}(`{3,}|~{3,})(.*)$");
    private static final Pattern HEADING = Pattern.compile("^ {0,3}#{1,6}\\s+(.+?)(?:\\s+#+\\s*)?$");
    private static final Pattern MARKDOWN_LINK = Pattern.compile(
            "!?\\[([^\\]\\n]*)]\\(\\s*(?:<[^>\\n]+>|[^\\s)]+)(?:\\s+[\"'][^)\\n]*[\"'])?\\s*\\)");
    private static final Pattern NON_ANCHOR = Pattern.compile("[^ \\p{L}\\p{M}\\p{N}_-]");

    @Test
    public void localesHaveMatchingChaptersAndPageTypes() throws IOException {
        var english = GUIDE.resolve("en_us");
        var chinese = GUIDE.resolve("zh_cn");
        var categories = jsonFiles(english.resolve("categories"));
        assertEquals(categories, jsonFiles(chinese.resolve("categories")));
        for (var category : categories) {
            var en = read(english.resolve("categories").resolve(category));
            var zh = read(chinese.resolve("categories").resolve(category));
            assertEquals(category.toString(), en.get("sortnum"), zh.get("sortnum"));
        }
        var chapters = jsonFiles(english.resolve("entries"));
        assertEquals(chapters, jsonFiles(chinese.resolve("entries")));
        assertFalse(chapters.isEmpty());
        for (var chapter : chapters) {
            var en = read(english.resolve("entries").resolve(chapter));
            var zh = read(chinese.resolve("entries").resolve(chapter));
            assertEquals(chapter.toString(), en.get("category"), zh.get("category"));
            assertEquals(chapter.toString(), en.get("sortnum"), zh.get("sortnum"));
            assertEquals(chapter.toString(), pageTypes(en), pageTypes(zh));
            assertEquals(chapter.toString(), pageAnchors(en), pageAnchors(zh));
            assertEquals(chapter.toString(), pageDestinations(en), pageDestinations(zh));
        }
        var book = read(DATA.resolve("patchouli_books/guide/book.json"));
        assertFalse(book.get("pamphlet").getAsBoolean());
        assertTrue(book.get("show_progress").getAsBoolean());
        for (var locale : LOCALES) {
            var language = read(ASSETS.resolve("lang/" + locale + ".json"));
            for (var key : List.of("name", "landing_text")) {
                assertTrue(locale + " missing " + book.get(key), language.has(book.get(key).getAsString()));
            }
        }
    }

    @Test
    public void allEntriesHaveCategoriesAndAllCategoriesHaveEntries() throws IOException {
        for (var locale : LOCALES) {
            var categories = GUIDE.resolve(locale).resolve("categories");
            var entries = GUIDE.resolve(locale).resolve("entries");
            var defined = new HashSet<String>();
            for (var category : jsonFiles(categories)) {
                defined.add(resourceId(category));
            }
            var used = new HashSet<String>();
            for (var path : jsonFiles(entries)) {
                var category = read(entries.resolve(path)).get("category").getAsString();
                assertTrue(locale + "/" + path + " has an unknown category " + category, defined.contains(category));
                used.add(category);
            }
            assertEquals(locale + " has a category without entries", defined, used);
        }
    }

    @Test
    public void internalLinksResolveToEntriesAndAnchors() throws IOException {
        var landingKey = read(DATA.resolve("patchouli_books/guide/book.json")).get("landing_text").getAsString();
        for (var locale : LOCALES) {
            var entries = GUIDE.resolve(locale).resolve("entries");
            var pagesByEntry = new HashMap<String, JsonArray>();
            var anchorsByEntry = new HashMap<String, Set<String>>();
            for (var path : jsonFiles(entries)) {
                var entry = read(entries.resolve(path));
                var id = resourceId(path);
                pagesByEntry.put(id, entry.getAsJsonArray("pages"));
                var anchors = new HashSet<String>();
                for (var anchor : pageAnchors(entry)) {
                    assertTrue(locale + "/" + path + " has a duplicate anchor " + anchor, anchor.isEmpty() || anchors.add(anchor));
                }
                anchorsByEntry.put(id, anchors);
            }
            var landing = read(ASSETS.resolve("lang/" + locale + ".json")).get(landingKey).getAsString();
            checkInternalLinks(landing, locale + "/landing_text", anchorsByEntry);
            for (var entry : pagesByEntry.entrySet()) {
                for (int index = 0; index < entry.getValue().size(); index++) {
                    var text = entry.getValue().get(index).getAsJsonObject().get("text");
                    if (text != null) {
                        checkInternalLinks(text.getAsString(), locale + "/" + entry.getKey() + " page " + (index + 1), anchorsByEntry);
                    }
                }
            }
        }
    }

    @Test
    public void textPagesFitBeforePatchouliShrinksThem() throws IOException {
        for (var locale : LOCALES) {
            var entries = GUIDE.resolve(locale).resolve("entries");
            var lineBreaks = BreakIterator.getLineInstance(Locale.forLanguageTag(locale.replace('_', '-')));
            for (var path : jsonFiles(entries)) {
                var entry = read(entries.resolve(path));
                String source = locale + "/" + path;
                assertTitleFits(entry.get("name").getAsString(), source);
                var pages = entry.getAsJsonArray("pages");
                for (int index = 0; index < pages.size(); index++) {
                    var page = pages.get(index).getAsJsonObject();
                    if (page.has("title")) {
                        assertTitleFits(page.get("title").getAsString(), source + " page " + (index + 1));
                    }
                    if (!page.has("text")) {
                        continue;
                    }
                    int textTop;
                    switch (page.get("type").getAsString()) {
                        case "patchouli:text" -> textTop = index == 0 ? FIRST_PAGE_TEXT_TOP
                                : page.has("title") && !page.get("title").getAsString().isEmpty()
                                        ? TITLED_TEXT_TOP : UNTITLED_TEXT_TOP;
                        case "patchouli:crafting" -> textTop = 4 + (page.has("recipe2") ? 2 : 1) * 78;
                        case "patchouli:spotlight" -> textTop = 40;
                        default -> {
                            continue;
                        }
                    }
                    int available = (TEXT_BOTTOM - textTop) / LINE_HEIGHT;
                    int lines = estimateLines(page.get("text").getAsString(), locale, lineBreaks);
                    assertTrue(source + " page " + (index + 1) + " needs about " + lines
                            + " lines but fits " + available, lines <= available);
                }
            }
        }
    }

    @Test
    public void recipesAndItemsResolveInBothLocales() throws IOException {
        for (var locale : LOCALES) {
            var language = read(ASSETS.resolve("lang/" + locale + ".json"));
            var categories = GUIDE.resolve(locale).resolve("categories");
            for (var path : jsonFiles(categories)) {
                assertItem(language, read(categories.resolve(path)).get("icon").getAsString(), path);
            }
            var entries = GUIDE.resolve(locale).resolve("entries");
            for (var path : jsonFiles(entries)) {
                var entry = read(entries.resolve(path));
                assertItem(language, entry.get("icon").getAsString(), path);
                for (var element : entry.getAsJsonArray("pages")) {
                    var page = element.getAsJsonObject();
                    switch (page.get("type").getAsString()) {
                        case "patchouli:crafting", "patchouli:smelting", "patchouli:blasting" -> {
                            checkRecipe(page.get("recipe"), language, path);
                            checkRecipe(page.get("recipe2"), language, path);
                        }
                        case "patchouli:spotlight" -> assertItem(language, page.get("item").getAsString(), path);
                        case "patchouli:multiblock" -> {
                            var mapping = page.getAsJsonObject("multiblock").getAsJsonObject("mapping");
                            for (var state : mapping.asMap().values()) {
                                assertItem(language, state.getAsString(), path);
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    public void atlasIndexesEveryBlockItemAndPartAndShowsTheMatchingRecipes() throws IOException {
        var expected = new HashSet<Path>(jsonFiles(ASSETS.resolve("models/item")));
        expected.addAll(jsonFiles(ASSETS.resolve("blockstates")));
        expected.addAll(jsonFiles(DATA.resolve("part_template")));
        // The generated tank and optional book have no blockstate, item model or part template of their own.
        expected.addAll(List.of(Path.of("procedural_tank.json"), Path.of("guide_book.json")));
        for (var locale : LOCALES) {
            var atlas = GUIDE.resolve(locale).resolve("entries/atlas");
            var index = read(atlas.resolve("index.json")).getAsJsonArray("pages");
            var listed = new HashSet<String>();
            for (var element : index) {
                var links = BOOK_LINK.matcher(element.getAsJsonObject().get("text").getAsString());
                while (links.find()) {
                    var link = links.group(1);
                    if (link.startsWith("atlas/") && !link.startsWith("atlas/index#")) {
                        listed.add(link.substring("atlas/".length()));
                    }
                }
            }
            var recipes = new HashSet<String>();
            for (var path : expected) {
                var id = resourceId(path);
                var file = atlas.resolve(path);
                assertTrue("Missing atlas entry " + file, Files.isRegularFile(file));
                assertTrue("Not indexed: " + file, listed.contains(id.substring(PREFIX.length())));
                var entry = read(file);
                assertEquals(file.toString(), PREFIX + "atlas", entry.get("category").getAsString());
                if (Files.isRegularFile(ASSETS.resolve("models/item").resolve(path))) {
                    assertEquals(file.toString(), id, entry.get("icon").getAsString());
                }
                for (var page : entry.getAsJsonArray("pages")) {
                    var recipe = page.getAsJsonObject().get("recipe");
                    if (recipe != null) {
                        recipes.add(recipe.getAsString());
                        if (page.getAsJsonObject().get("type").getAsString().equals("patchouli:crafting")) {
                            assertEquals(file.toString(), id, recipe.getAsString());
                        }
                    }
                }
            }
            for (var recipe : jsonFiles(DATA.resolve("recipe"))) {
                assertTrue(locale + " atlas missing recipe " + recipe, recipes.contains(resourceId(recipe)));
            }
        }
    }

    @Test
    public void controlsListEveryModKeyWithItsCurrentBinding() throws IOException {
        for (var locale : LOCALES) {
            var controls = Files.readString(GUIDE.resolve(locale).resolve("entries/keybindings.json"));
            var language = read(ASSETS.resolve("lang/" + locale + ".json"));
            for (var key : language.keySet()) {
                if (key.startsWith("key." + NAMESPACE + ".")) {
                    assertTrue(locale + " controls missing " + key, controls.contains("$(k:" + key + ")"));
                }
            }
        }
    }

    @Test
    public void wikiLinksResolveToPagesAndHeadings() throws IOException {
        for (var locale : LOCALES) {
            var entries = GUIDE.resolve(locale).resolve("entries");
            for (var path : jsonFiles(entries)) {
                var entry = read(entries.resolve(path));
                var pages = entry.getAsJsonArray("pages");
                boolean basics = entry.get("category").getAsString().equals(PREFIX + "basics");
                for (int i = 0; i < pages.size(); i++) {
                    var page = pages.get(i).getAsJsonObject();
                    var text = page.has("text") ? page.get("text").getAsString() : "";
                    var links = BOOK_WIKI_LINK.matcher(text).results().map(match -> match.group(1)).toList();
                    if (i == pages.size() - 1) {
                        assertFalse(path + " must end with a Wiki link", links.isEmpty());
                        if (basics) {
                            assertTrue(path + " must end with a link to a Spaceflight Basics section",
                                    links.stream().map(URI::create).anyMatch(uri ->
                                            uri.getPath().equals(WIKI_PATH + "航天基础")
                                                    && uri.getFragment() != null && !uri.getFragment().isBlank()));
                        }
                    }
                    for (var link : links) {
                        var uri = URI.create(link);
                        assertEquals("Wiki links must percent-encode non-ASCII characters", uri.toASCIIString(), link);
                        var pageName = uri.getPath().substring(WIKI_PATH.length());
                        var wikiPage = ROOT.resolve("wiki").resolve(pageName + ".md");
                        assertTrue("Missing Wiki page for " + link, Files.isRegularFile(wikiPage));
                        if (uri.getFragment() != null) {
                            assertTrue("Missing Wiki heading for " + link, anchors(wikiPage).contains(uri.getFragment()));
                        }
                    }
                }
            }
        }
    }

    @Test
    public void screenshotsFitImagePagesAndSizeBudget() throws IOException {
        long bytes = 0;
        try (var paths = Files.walk(IMAGES)) {
            for (var path : paths.filter(Files::isRegularFile).toList()) {
                var image = ImageIO.read(path.toFile());
                assertNotNull(path.toString(), image);
                assertEquals(path.toString(), 256, image.getWidth());
                assertEquals(path.toString(), 256, image.getHeight());
                bytes += Files.size(path);
            }
        }
        assertTrue("Guide screenshots occupy " + bytes + " bytes", bytes <= 3 * 1024 * 1024);
        for (var locale : LOCALES) {
            var entries = GUIDE.resolve(locale).resolve("entries");
            for (var path : jsonFiles(entries)) {
                for (var element : read(entries.resolve(path)).getAsJsonArray("pages")) {
                    var page = element.getAsJsonObject();
                    if (page.get("type").getAsString().equals("patchouli:image")) {
                        for (var image : page.getAsJsonArray("images")) {
                            String asset = image.getAsString();
                            assertTrue("Missing screenshot " + asset, asset.startsWith(PREFIX + "textures/gui/guide/")
                                    && asset.endsWith(".png") && Files.isRegularFile(ASSETS.resolve(asset.substring(PREFIX.length()))));
                        }
                    }
                }
            }
        }
    }

    private static void checkInternalLinks(String text, String source, Map<String, Set<String>> anchorsByEntry) {
        var links = BOOK_LINK.matcher(text);
        while (links.find()) {
            String destination = links.group(1);
            if (destination.contains("://")) {
                continue;
            }
            String[] fragments = destination.split("#", -1);
            String id = fragments[0].contains(":") ? fragments[0] : PREFIX + fragments[0];
            var anchors = anchorsByEntry.get(id);
            assertNotNull(source + " links to missing entry " + id, anchors);
            assertTrue(source + " links to missing anchor " + destination,
                    fragments.length == 1 || (fragments.length == 2 && anchors.contains(fragments[1])));
        }
    }

    private static int estimateLines(String markup, String locale, BreakIterator lineBreaks) {
        var visible = new StringBuilder();
        var bold = new BitSet();
        var macros = BOOK_MACRO.matcher(markup);
        int start = 0;
        boolean boldStyle = false;
        while (macros.find()) {
            appendText(visible, bold, markup.substring(start, macros.start()), boldStyle);
            String macro = macros.group(1);
            switch (macro) {
                case "br" -> visible.append('\n');
                case "br2" -> visible.append("\n\n");
                case "bold" -> boldStyle = true;
                case "reset" -> boldStyle = false;
                default -> {
                    if (macro.startsWith("k:")) {
                        appendText(visible, bold, exampleKey(macro.substring(2), locale), boldStyle);
                    }
                }
            }
            start = macros.end();
        }
        appendText(visible, bold, markup.substring(start), boldStyle);

        int lines = 0;
        int offset = 0;
        for (String paragraph : visible.toString().split("\n", -1)) {
            lines += wrappedLines(paragraph, offset, bold, lineBreaks);
            offset += paragraph.length() + 1;
        }
        return lines;
    }

    private static void appendText(StringBuilder text, BitSet bold, String fragment, boolean boldStyle) {
        if (boldStyle) {
            bold.set(text.length(), text.length() + fragment.length());
        }
        text.append(fragment);
    }

    private static int wrappedLines(String paragraph, int offset, BitSet bold, BreakIterator breaks) {
        breaks.setText(paragraph);
        int lines = 1;
        int lineWidth = 0;
        int start = breaks.first();
        for (int end = breaks.next(); end != BreakIterator.DONE; start = end, end = breaks.next()) {
            int wordWidth = 0;
            int wordEnd = end;
            while (wordEnd > start && paragraph.charAt(wordEnd - 1) == ' ') {
                wordEnd--;
            }
            for (int index = start; index < wordEnd; index++) {
                wordWidth += glyphWidth(paragraph.charAt(index)) + (bold.get(offset + index) ? 1 : 0);
            }
            if (lineWidth > 0 && lineWidth + wordWidth > TEXT_WIDTH) {
                lines++;
                lineWidth = 0;
            }
            if (wordWidth > TEXT_WIDTH) {
                // Long runs with no natural break can still wrap between glyphs.
                lines += (wordWidth - 1) / TEXT_WIDTH;
                wordWidth = (wordWidth - 1) % TEXT_WIDTH + 1;
            }
            lineWidth += wordWidth + (end - wordEnd) * glyphWidth(' ');
        }
        return lines;
    }

    private static int glyphWidth(char glyph) {
        return switch (glyph) {
            case '!', '\'', ',', '.', ':', ';', 'i', '|', '·' -> 2;
            case '`', 'l' -> 3;
            case ' ', '"', '(', ')', '*', 'I', '[', ']', 't', '{', '}', '℃' -> 4;
            case '<', '>', 'f', 'k' -> 5;
            case '@', '~' -> 7;
            // ASCII and the symbols Δ, ×, − and ± use 6 pixels. CJK fallback glyphs use 9.
            default -> glyph >= '\u2e80' || glyph == '—' ? 9 : 6;
        };
    }

    private static void assertTitleFits(String title, String source) {
        int width = 0;
        for (int index = 0; index < title.length(); index++) {
            width += glyphWidth(title.charAt(index));
        }
        assertTrue(source + " title is " + width + " pixels wide: " + title, width <= TEXT_WIDTH);
    }

    private static String exampleKey(String key, String locale) {
        boolean chinese = locale.equals("zh_cn");
        return switch (key) {
            case "key.use" -> chinese ? "鼠标右键" : "Right Button";
            case "key.sneak" -> chinese ? "左 Shift" : "Left Shift";
            case "key.jump" -> chinese ? "空格" : "Space";
            case "key.blockspaceprogram.toggle_engines" -> chinese ? "左 Alt" : "Left Alt";
            case "key.blockspaceprogram.toggle_ship_camera", "key.blockspaceprogram.joint_group_1",
                    "key.blockspaceprogram.joint_group_2", "key.blockspaceprogram.joint_group_3",
                    "key.blockspaceprogram.joint_group_4" -> chinese ? "无" : "Not Bound";
            case "key.blockspaceprogram.translate_forward" -> "Page Up";
            case "key.blockspaceprogram.translate_back" -> "Page Down";
            case "key.blockspaceprogram.translate_right" -> chinese ? "右方向键" : "Right Arrow";
            case "key.blockspaceprogram.translate_left" -> chinese ? "左方向键" : "Left Arrow";
            case "key.blockspaceprogram.translate_up" -> chinese ? "上方向键" : "Up Arrow";
            case "key.blockspaceprogram.translate_down" -> chinese ? "下方向键" : "Down Arrow";
            default -> "F10"; // Also leaves room for the common rebinding tested in-game.
        };
    }

    private static void checkRecipe(JsonElement recipeId, JsonObject language, Path chapter) throws IOException {
        if (recipeId == null || !recipeId.getAsString().startsWith(PREFIX)) {
            return;
        }
        var path = DATA.resolve("recipe").resolve(recipeId.getAsString().substring(PREFIX.length()) + ".json");
        assertTrue(chapter + " references missing recipe " + path, Files.isRegularFile(path));
        assertItemsInRecipe(language, read(path), chapter);
    }

    private static void assertItemsInRecipe(JsonObject language, JsonElement node, Path chapter) {
        if (node instanceof JsonObject object) {
            for (var property : object.entrySet()) {
                if (property.getKey().equals("item") || property.getKey().equals("id")) {
                    assertItem(language, property.getValue().getAsString(), chapter);
                } else {
                    assertItemsInRecipe(language, property.getValue(), chapter);
                }
            }
        } else if (node instanceof JsonArray array) {
            array.forEach(element -> assertItemsInRecipe(language, element, chapter));
        }
    }

    private static void assertItem(JsonObject language, String stateOrItem, Path chapter) {
        var matcher = FILE_ID.matcher(stateOrItem);
        if (matcher.matches()) {
            var suffix = "." + NAMESPACE + "." + matcher.group(1).replace('/', '.');
            assertTrue(chapter + " has no language key for " + stateOrItem,
                    language.has("block" + suffix) || language.has("item" + suffix));
        }
    }

    private static Set<String> anchors(Path page) throws IOException {
        Set<String> anchors = new HashSet<>();
        String fence = null;
        for (String line : Files.readAllLines(page)) {
            var marker = FENCE.matcher(line);
            if (marker.matches()) {
                if (fence == null) {
                    fence = marker.group(1);
                    continue;
                }
                if (marker.group(1).startsWith(fence) && marker.group(2).isBlank()) {
                    fence = null;
                    continue;
                }
            }
            var heading = HEADING.matcher(line);
            if (fence == null && heading.matches()) {
                var title = MARKDOWN_LINK.matcher(heading.group(1)).replaceAll("$1").strip().toLowerCase(Locale.ROOT);
                var slug = NON_ANCHOR.matcher(title).replaceAll("").replace(' ', '-');
                String anchor = slug;
                for (int suffix = 1; !anchors.add(anchor); suffix++) {
                    anchor = slug + "-" + suffix;
                }
            }
        }
        return anchors;
    }

    private static List<List<String>> pageDestinations(JsonObject entry) {
        var destinations = new ArrayList<List<String>>();
        for (var page : entry.getAsJsonArray("pages")) {
            var text = page.getAsJsonObject().get("text");
            var links = BOOK_LINK.matcher(text == null ? "" : text.getAsString());
            destinations.add(links.results().map(match -> match.group(1))
                    .filter(link -> !link.contains("://")).sorted().toList());
        }
        return destinations;
    }

    private static List<String> pageTypes(JsonObject entry) {
        List<String> types = new ArrayList<>();
        entry.getAsJsonArray("pages").forEach(page -> types.add(page.getAsJsonObject().get("type").getAsString()));
        return types;
    }

    private static List<String> pageAnchors(JsonObject entry) {
        var anchors = new ArrayList<String>();
        for (var page : entry.getAsJsonArray("pages")) {
            var anchor = page.getAsJsonObject().get("anchor");
            anchors.add(anchor == null ? "" : anchor.getAsString());
        }
        return anchors;
    }

    private static String resourceId(Path jsonFile) {
        var file = jsonFile.toString().replace(java.io.File.separatorChar, '/');
        return PREFIX + file.substring(0, file.length() - ".json".length());
    }

    private static List<Path> jsonFiles(Path directory) throws IOException {
        try (var paths = Files.walk(directory)) {
            return paths.filter(path -> path.toString().endsWith(".json")).map(directory::relativize).sorted().toList();
        }
    }

    private static JsonObject read(Path file) throws IOException {
        try (var reader = Files.newBufferedReader(file)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }
}
