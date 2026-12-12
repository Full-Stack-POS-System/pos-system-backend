package com.pos.backend.i18n;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import java.io.InputStream;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class I18nService {

    private final ObjectMapper objectMapper;
    private final Map<String, Map<String, String>> bundles = new LinkedHashMap<>();

    @PostConstruct
    public void loadBundles() {
        bundles.put("en", loadJson("i18n/messages_en.json"));
        bundles.put("km", loadJson("i18n/messages_km.json"));
    }

    private Map<String, String> loadJson(String path) {
        try (InputStream is = new ClassPathResource(path).getInputStream()) {
            return objectMapper.readValue(is, new TypeReference<>() {});
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load i18n bundle: " + path, e);
        }
    }

    public String normalizeLang(String lang) {
        if (lang == null || lang.isBlank()) {
            return "en";
        }
        String lower = lang.trim().toLowerCase();
        if (lower.startsWith("km") || lower.contains("khmer")) {
            return "km";
        }
        return "en";
    }

    public Map<String, String> getMessages(String lang) {
        return Collections.unmodifiableMap(bundles.getOrDefault(normalizeLang(lang), bundles.get("en")));
    }

    public String translate(String lang, String key) {
        Map<String, String> msgs = getMessages(lang);
        return msgs.getOrDefault(key, bundles.get("en").getOrDefault(key, key));
    }

    public List<Map<String, String>> getSupportedLanguages() {
        return List.of(
            Map.of("code", "en", "label", "English", "nativeLabel", "English"),
            Map.of("code", "km", "label", "Khmer", "nativeLabel", "ភាសាខ្មែរ")
        );
    }
}
