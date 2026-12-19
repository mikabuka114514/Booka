package com.example.budgetapp.mcp;

/**
 * MCP 工具层的可展示错误：会被转换为 tools/call 的 isError=true 文本结果，
 * message 直接面向调用方（AI 客户端 / 用户）展示。
 */
final class McpToolException extends Exception {
    private static final long serialVersionUID = 1L;

    McpToolException(String message) {
        super(message);
    }
}