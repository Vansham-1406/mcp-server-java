package dev.vansham.mcp.audit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Audit trail for every tool call: which tool, a hash of the arguments
 * (never the raw arguments — they may contain customer data), how long it
 * took, and whether it succeeded. This is the record you want when someone
 * asks "what did the AI actually do, and when?"
 */
@Component
public class AuditLogger {

    private static final Logger log = LoggerFactory.getLogger("mcp.audit");

    public void toolCall(String tool, String argumentsJson, long durationMs, boolean success, String detail) {
        log.info("tool_call tool={} args_sha256={} duration_ms={} outcome={} detail={}",
                tool, sha256(argumentsJson), durationMs, success ? "ok" : "error", detail);
    }

    static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest((value == null ? "" : value).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            // SHA-256 is guaranteed on every JVM; this cannot happen in practice.
            throw new IllegalStateException(e);
        }
    }
}
