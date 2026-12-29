package com.rolelens.api.job.controller;

import com.rolelens.api.job.dto.Visitor;
import com.rolelens.api.job.utilities.ContentHasher;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.WebUtils;

import java.io.IOException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.HexFormat;
import java.util.regex.Pattern;

/**
 * Online, gives each browser a space of its own, without an account: its cookie holds a random secret, and
 * whoever has the secret has the space.
 * <p>
 * The page itself brings the cookie. If the API were the first to give it, a visitor who sends a CV and an ad
 * at the same time would get two spaces, one for each.
 */
@Component
@Profile("online")
class OnlineVisitorFilter extends OncePerRequestFilter {

    /** The browser itself refuses a cookie with this prefix when it comes without HTTPS, or from another site. */
    static final String COOKIE = "__Host-visitor";

    /** Longer than a space lasts, and sent again with every answer: a cookie never ends before what it opens. */
    static final Duration COOKIE_LIFE = Duration.ofDays(2);

    private static final int SECRET_BYTES = 32;
    private static final Pattern SECRET = Pattern.compile("[0-9a-f]{64}");

    private final SecureRandom random = new SecureRandom();

    /** Only the page and the API need a visitor. The other files are the same for everybody. */
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return !path.startsWith("/api/") && !path.equals("/") && !path.equals("/index.html");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Cookie cookie = WebUtils.getCookie(request, COOKIE);
        String secret = cookie != null && SECRET.matcher(cookie.getValue()).matches()
                ? cookie.getValue()
                : newSecret();

        request.setAttribute("visitor", visitorWith(secret));
        // Lax and not Strict: with Strict, a visitor who comes back through a link would lose their space.
        response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(COOKIE, secret)
                .path("/").httpOnly(true).secure(true).sameSite("Lax").maxAge(COOKIE_LIFE)
                .build().toString());
        // A cache that kept this answer would give the same space to two people.
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");

        chain.doFilter(request, response);
    }

    /** Only the fingerprint of the secret goes further than this class. */
    static Visitor visitorWith(String secret) {
        return new Visitor(ContentHasher.sha256(secret));
    }

    private String newSecret() {
        byte[] secret = new byte[SECRET_BYTES];
        random.nextBytes(secret);
        return HexFormat.of().formatHex(secret);
    }
}
