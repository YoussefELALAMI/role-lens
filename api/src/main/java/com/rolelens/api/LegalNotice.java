package com.rolelens.api;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.Resource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.HtmlUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * The legal notice of the online version. Its text is a page of the web application, web/legal.html, with two blanks:
 * the name and the address of the person who runs RoleLens. The code is public and they don't have to be, so the host
 * gives them, and they are written in once, when the application starts. Without its notice, RoleLens doesn't start.
 */
@RestController
@Profile("online")
class LegalNotice {

    static final String NAME = "{{name}}";
    static final String EMAIL = "{{email}}";

    private final String page;

    LegalNotice(@Value("classpath:/static/legal.html") Resource page,
                @Value("${NOTICE_NAME}") String name,
                @Value("${NOTICE_EMAIL}") String email) throws IOException {
        this.page = fill(EMAIL, email, fill(NAME, name, page.getContentAsString(StandardCharsets.UTF_8)));
    }

    /** At the address of the file itself: otherwise Spring Boot would also give the page with its blanks. */
    @GetMapping(value = "/legal.html", produces = "text/html;charset=UTF-8")
    String page() {
        return page;
    }

    private static String fill(String blank, String value, String page) {
        if (!page.contains(blank)) {
            throw new IllegalStateException("The legal notice has no place for " + blank);
        }
        return page.replace(blank, HtmlUtils.htmlEscape(value.strip(), StandardCharsets.UTF_8.name()));
    }
}
