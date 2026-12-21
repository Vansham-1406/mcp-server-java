package dev.vansham.mcp.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Bearer-token auth for the /mcp endpoint.
 *
 * <p>Demo-grade on purpose: one shared token from the environment, compared
 * in constant time. The production upgrade path (see README) is an OAuth2
 * resource server validating JWTs from your identity provider, with scopes
 * mapped to tools — e.g. {@code inventory:read} for these tools, and a
 * separate, approval-gated scope for any future write tool.
 */
@Component
public class BearerTokenFilter extends OncePerRequestFilter {

    private final byte[] expectedToken;

    public BearerTokenFilter(@Value("${mcp.auth.token}") String token) {
        this.expectedToken = token.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/mcp");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        String presented = (header != null && header.startsWith("Bearer "))
                ? header.substring("Bearer ".length())
                : "";

        boolean ok = MessageDigest.isEqual(
                presented.getBytes(StandardCharsets.UTF_8), expectedToken);

        if (!ok) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType("application/json");
            response.getWriter().write(
                    "{\"jsonrpc\":\"2.0\",\"id\":null,\"error\":{\"code\":-32001,"
                            + "\"message\":\"Unauthorized: send Authorization: Bearer <token>\"}}");
            return;
        }
        chain.doFilter(request, response);
    }
}
