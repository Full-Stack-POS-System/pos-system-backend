package com.pos.backend.i18n;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/i18n")
@RequiredArgsConstructor
public class I18nController {

    private final I18nService i18nService;

    @GetMapping
    public ResponseEntity<Map<String, Object>> getBundle(
        @RequestParam(value = "lang", required = false) String lang,
        @RequestHeader(value = "Accept-Language", required = false) String acceptLanguage
    ) {
        String resolved = i18nService.normalizeLang(lang != null ? lang : acceptLanguage);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("lang", resolved);
        body.put("messages", i18nService.getMessages(resolved));
        return ResponseEntity.ok(body);
    }

    @GetMapping("/languages")
    public List<Map<String, String>> getLanguages() {
        return i18nService.getSupportedLanguages();
    }
}
