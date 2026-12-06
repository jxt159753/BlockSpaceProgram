package io.github.jxt159753.blockspaceprogram.guide;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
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
    private static final Pattern FILE_ID = Pattern.compile("blockspaceprogram:([a-z0-9_./-]+)(?:\\[.*])?");
    private static final Pattern BOOK_WIKI_LINK = Pattern.compile("\\$\\(l:(https://github\\.com" + WIKI_PATH + "[^)]+)\\)");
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
        assertEquals(jsonFiles(english.resolve("categories")), jsonFiles(chinese.resolve("categories")));
        var chapters = jsonFiles(english.resolve("entries"));
        assertEquals(chapters, jsonFiles(chinese.resolve("entries")));
        assertFalse(chapters.isEmpty());
        for (var chapter : chapters) {
            var en = read(english.resolve("entries").resolve(chapter));
            var zh = read(chinese.resolve("entries").resolve(chapter));
            assertEquals(chapter.toString(), en.get("category"), zh.get("category"));
            assertEquals(chapter.toString(), en.get("sortnum"), zh.get("sortnum"));
            assertEquals(chapter.toString(), pageTypes(en), pageTypes(zh));
        }
        var book = read(DATA.resolve("patchouli_books/guide/book.json"));
        for (var locale : List.of("en_us", "zh_cn")) {
            var language = read(ASSETS.resolve("lang/" + locale + ".json"));
            for (var key : List.of("name", "landing_text")) {
                assertTrue(locale + " missing " + book.get(key), language.has(book.get(key).getAsString()));
            }
        }
    }

    @Test
    public void recipesAndItemsResolveInBothLocales() throws IOException {
        var language = read(ASSETS.resolve("lang/en_us.json"));
        for (var locale : List.of("en_us", "zh_cn")) {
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
                        case "patchouli:crafting" -> {
                            checkRecipe(page.get("recipe"), language, path);
                            checkRecipe(page.get("recipe2"), language, path);
                        }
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
    public void wikiLinksResolveToPagesAndHeadings() throws IOException {
        for (var locale : List.of("en_us", "zh_cn")) {
            var entries = GUIDE.resolve(locale).resolve("entries");
            for (var path : jsonFiles(entries)) {
                var pages = read(entries.resolve(path)).getAsJsonArray("pages");
                for (int i = 0; i < pages.size(); i++) {
                    var page = pages.get(i).getAsJsonObject();
                    var text = page.has("text") ? page.get("text").getAsString() : "";
                    var links = BOOK_WIKI_LINK.matcher(text).results().map(match -> match.group(1)).toList();
                    if (i == pages.size() - 1) {
                        assertFalse(path + " must end with a Wiki link", links.isEmpty());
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
        try (var paths = Files.list(IMAGES)) {
            for (var path : paths.filter(Files::isRegularFile).toList()) {
                var image = ImageIO.read(path.toFile());
                assertNotNull(path.toString(), image);
                assertEquals(path.toString(), 256, image.getWidth());
                assertEquals(path.toString(), 256, image.getHeight());
                bytes += Files.size(path);
            }
        }
        assertTrue("Guide screenshots occupy " + bytes + " bytes", bytes <= 1024 * 1024);
        for (var locale : List.of("en_us", "zh_cn")) {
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

    private static List<String> pageTypes(JsonObject entry) {
        List<String> types = new ArrayList<>();
        entry.getAsJsonArray("pages").forEach(page -> types.add(page.getAsJsonObject().get("type").getAsString()));
        return types;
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
