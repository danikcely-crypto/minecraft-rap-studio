package com.danikcely.mrs.localization;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocalizationConsistencyTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Path LANG_DIR = Path.of("src/main/resources/assets/mrs/lang");
    private static final Path CLIENT_DIR = Path.of("src/client/java/com/danikcely/mrs/client");
    private static final Set<String> LOCALES = Set.of("en_us", "ru_ru", "be_by");
    private static final Pattern TRANSLATION_KEY =
            Pattern.compile("(?:Component\\.translatable|translatable)\\(\\s*\"([^\"]+)\"");

    @Test
    void allSupportedLocalesContainTheSameKeys() throws IOException {
        Set<String> reference = null;
        for (String locale : LOCALES) {
            JsonNode root = JSON.readTree(Files.readString(LANG_DIR.resolve(locale + ".json")));
            Set<String> keys = new HashSet<>();
            root.fieldNames().forEachRemaining(keys::add);
            assertTrue(root.isObject(), locale + " locale must be a JSON object");
            if (reference == null) reference = keys;
            else assertEquals(reference, keys, locale + " has missing or extra translation keys");
        }
    }

    @Test
    void everyLiteralClientTranslationKeyExistsInEnglishLocale() throws IOException {
        JsonNode english = JSON.readTree(Files.readString(LANG_DIR.resolve("en_us.json")));
        try (var files = Files.list(CLIENT_DIR)) {
            for (Path source : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                String code = Files.readString(source);
                Matcher matcher = TRANSLATION_KEY.matcher(code);
                while (matcher.find()) {
                    String key = matcher.group(1);
                    assertTrue(english.has(key), source.getFileName() + " references missing key " + key);
                }
            }
        }
    }
}
