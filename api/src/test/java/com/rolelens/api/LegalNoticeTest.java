package com.rolelens.api;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The name and the address in the notice. The words around them are in web/legal.html. */
class LegalNoticeTest {

    private static String notice(String page, String name, String email) throws IOException {
        return new LegalNotice(new ByteArrayResource(page.getBytes(StandardCharsets.UTF_8)), name, email).page();
    }

    @Test
    void writesTheNameAndTheAddressWhereverThePageHasRoomForThem() throws Exception {
        String notice = notice("<b>{{name}}</b> · {{name}}, <a href=\"mailto:{{email}}\">{{email}}</a>",
                "Zoé Martin", " zoe@example.com ");

        assertThat(notice).isEqualTo(
                "<b>Zoé Martin</b> · Zoé Martin, <a href=\"mailto:zoe@example.com\">zoe@example.com</a>");
    }

    @Test
    void writesThemAsTextNotAsHtml() throws Exception {
        String notice = notice("{{name}} <a href=\"mailto:{{email}}\">", "Tom & <b>Co</b>", "\"onclick=\"x");

        assertThat(notice).isEqualTo("Tom &amp; &lt;b&gt;Co&lt;/b&gt; <a href=\"mailto:&quot;onclick=&quot;x\">");
    }

    @ParameterizedTest
    @ValueSource(strings = {"{{name}} runs it.", "Write to {{email}}."})
    void refusesAPageThatWouldNotSayWhoRunsItOrWhereToWrite(String page) {
        assertThatThrownBy(() -> notice(page, "Jane Doe", "jane@example.com"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageStartingWith("The legal notice has no place for {{");
    }

    @Test
    void refusesToStartWithoutThePage() {
        assertThatThrownBy(() -> new LegalNotice(new ClassPathResource("static/not-there.html"), "Jane Doe",
                "jane@example.com")).isInstanceOf(IOException.class);
    }
}
