package com.caissa.atlas.langchain4j.mcpserver;

import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

/**
 * 教程章节 19 补充：MCP Server 的 stdio 传输。
 *
 * <p>stdio 模式下，MCP 客户端把本进程当作子进程启动，通过 stdin/stdout 交换
 * 换行分隔的 JSON-RPC 消息；日志必须写 stderr，否则会污染协议通道。</p>
 *
 * <p>运行方式（可被 Claude Desktop / IDE 作为 command 配置）：</p>
 * <pre>
 * java -cp target/classes:$(cat cp.txt) com.caissa.atlas.langchain4j.mcpserver.McpStdioServerMain
 * </pre>
 *
 * <p>已验证路径：HTTP 传输（{@code POST /mcp}）可被 LangChain4j
 * {@code StreamableHttpMcpTransport} 正常初始化并列出工具。</p>
 */
public final class McpStdioServerMain {

    private McpStdioServerMain() {
    }

    public static void main(String[] args) throws Exception {
        McpJsonRpcHandler handler = new McpJsonRpcHandler();
        PrintStream out = new PrintStream(System.out, true, StandardCharsets.UTF_8);
        System.err.println("[atlas-mcp-server] stdio ready, protocolVersion=" + McpJsonRpcHandler.PROTOCOL_VERSION);

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                try {
                    ObjectNode request = (ObjectNode) handler.mapper().readTree(line);
                    ObjectNode response = handler.handle(request);
                    if (response != null) {
                        out.println(handler.mapper().writeValueAsString(response));
                    }
                } catch (Exception e) {
                    System.err.println("[atlas-mcp-server] bad request: " + e.getMessage());
                }
            }
        }
        System.err.println("[atlas-mcp-server] stdin closed, exit");
    }
}
