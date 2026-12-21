package dev.vansham.mcp.tools;

/**
 * A tool-level failure that should be returned to the model as a structured
 * tool result (isError=true), not as a transport/protocol error. The message
 * is written for the model: it says what was wrong and how to fix the call.
 */
public class ToolException extends RuntimeException {

    public ToolException(String message) {
        super(message);
    }
}
