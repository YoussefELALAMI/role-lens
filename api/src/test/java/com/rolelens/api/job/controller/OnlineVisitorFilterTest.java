package com.rolelens.api.job.controller;

import com.rolelens.api.job.dto.Visitor;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockCookie;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

/** The cookie that opens a private space. What the space protects is in OnlineIT. */
class OnlineVisitorFilterTest {

    private static final String SECRET = "0123456789abcdef".repeat(4);

    private final OnlineVisitorFilter filter = new OnlineVisitorFilter();
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    private MockCookie cookieGivenFor(String path, Cookie... cookies) throws Exception {
        request = new MockHttpServletRequest("GET", path);
        request.setCookies(cookies);
        response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return (MockCookie) response.getCookie(OnlineVisitorFilter.COOKIE);
    }

    private Visitor visitor() {
        return (Visitor) request.getAttribute("visitor");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/", "/index.html", "/api/cv/current", "/api/postings"})
    void givesACookieWithThePageAndWithEveryAnswerOfTheApi(String path) throws Exception {
        MockCookie cookie = cookieGivenFor(path);

        assertThat(cookie.getValue()).matches("[0-9a-f]{64}");
        assertThat(visitor()).isEqualTo(OnlineVisitorFilter.visitorWith(cookie.getValue()));
    }

    @Test
    void keepsTheCookieAwayFromScriptsFromOtherSitesAndFromPlainHttp() throws Exception {
        MockCookie cookie = cookieGivenFor("/");

        // Without these three, the browser would refuse the prefix of the name.
        assertThat(cookie.getName()).startsWith("__Host-");
        assertThat(cookie.getSecure()).isTrue();
        assertThat(cookie.getPath()).isEqualTo("/");
        assertThat(cookie.getDomain()).isNull();

        assertThat(cookie.isHttpOnly()).isTrue();
        assertThat(cookie.getSameSite()).isEqualTo("Lax");
    }

    @Test
    void neverLetsACacheKeepTheAnswerThatHoldsTheCookie() throws Exception {
        cookieGivenFor("/");

        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
    }

    @Test
    void sendsTheSameCookieAgainSoThatItLastsLongerThanTheSpace() throws Exception {
        MockCookie cookie = cookieGivenFor("/api/postings", new Cookie(OnlineVisitorFilter.COOKIE, SECRET));

        assertThat(cookie.getValue()).isEqualTo(SECRET);
        assertThat(cookie.getMaxAge()).isGreaterThan(24 * 60 * 60);
        assertThat(visitor()).isEqualTo(OnlineVisitorFilter.visitorWith(SECRET));
    }

    @Test
    void neverGivesTheSameSecretTwice() throws Exception {
        assertThat(cookieGivenFor("/").getValue()).isNotEqualTo(cookieGivenFor("/").getValue());
    }

    @Test
    void neverStoresTheSecretItself() {
        assertThat(OnlineVisitorFilter.visitorWith(SECRET).id()).doesNotContain(SECRET);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "local", "0123", "0123456789ABCDEF0123456789ABCDEF0123456789ABCDEF0123456789ABCDEF"})
    void replacesASecretThatItNeverGave(String value) throws Exception {
        MockCookie cookie = cookieGivenFor("/api/postings", new Cookie(OnlineVisitorFilter.COOKIE, value));

        assertThat(cookie.getValue()).isNotEqualTo(value).matches("[0-9a-f]{64}");
        assertThat(visitor()).isNotEqualTo(Visitor.LOCAL);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/assets/index-B1x2.js", "/favicon.svg", "/legal.html", "/actuator/health"})
    void leavesTheOtherFilesWithoutACookie(String path) throws Exception {
        assertThat(cookieGivenFor(path)).isNull();
        assertThat(response.getHeader("Cache-Control")).isNull();
        // Without a visitor, a controller would refuse to answer.
        assertThat(visitor()).isNull();
    }
}
