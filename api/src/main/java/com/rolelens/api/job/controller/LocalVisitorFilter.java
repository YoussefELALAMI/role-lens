package com.rolelens.api.job.controller;

import com.rolelens.api.job.dto.Visitor;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/** On your own computer, every request belongs to the same visitor, and there is no cookie. */
@Component
@Profile("!online")
class LocalVisitorFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        request.setAttribute("visitor", Visitor.LOCAL);
        chain.doFilter(request, response);
    }
}
