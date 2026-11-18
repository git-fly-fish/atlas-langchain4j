package com.caissa.atlas.langchain4j.mcpserver;

import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 教程章节 19：Building a Java MCP server（HTTP 传输）。
 *
 * <p>把本系统能力暴露为标准 MCP Server，任何 MCP 客户端（Claude Desktop、IDE 插件、
 * LangChain4j 的 {@code McpClient}）都能直接对接，无需为每个客户端写适配。</p>
 *
 * <p>端点：{@code POST /mcp}，遵循 JSON-RPC 2.0；
 * 客户端可用 {@code StreamableHttpMcpTransport} 指向 {@code http://localhost:8081/mcp}。</p>
 *
 * <p>协议细节见 {@link McpJsonRpcHandler}；stdio 传输见 {@link McpStdioServerMain}。</p>
 *
 * <p>原文：https://docs.langchain4j.dev/tutorials/mcp-server</p>
 */
@RestController
@RequestMapping("/mcp")
public class Chapter19McpServerController {

    private final McpJsonRpcHandler handler = new McpJsonRpcHandler();

    /**
     * MCP Streamable HTTP 入口。
     *
     * <p>规范要求客户端声明 {@code Accept: application/json, text/event-stream}，
     * 本实现统一以 {@code application/json} 应答（协议允许）。</p>
     */
    @PostMapping
    public ResponseEntity<String> rpc(@RequestBody String body, HttpServletRequest request) throws Exception {
        ObjectNode json = (ObjectNode) handler.mapper().readTree(body);
        ObjectNode response = handler.handle(json);
        if (response == null) {
            // 通知类消息（如 notifications/initialized）无需响应体
            return ResponseEntity.accepted().build();
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .body(handler.mapper().writeValueAsString(response));
    }

    /** MCP 规范的可选 SSE 通道：本实现不主动推送，仅返回空流说明。 */
    @GetMapping(produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public String sse() {
        return ": atlas-langchain4j mcp server, use POST /mcp for JSON-RPC\n\n";
    }

    @GetMapping("/info")
    public Map<String, Object> info() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("chapter", "Building a Java MCP server");
        body.put("docs", "https://docs.langchain4j.dev/tutorials/mcp-server");
        body.put("endpoint", "POST http://localhost:8081/mcp");
        body.put("protocolVersion", McpJsonRpcHandler.PROTOCOL_VERSION);
        body.put("tools", handler.toolNames());
        body.put("howToConnect", List.of(
                "LangChain4j: new StreamableHttpMcpTransport.Builder().url(\"http://localhost:8081/mcp\").build()",
                "POST /api/mcp/connect-http {\"url\":\"http://localhost:8081/mcp\"}",
                "stdio 模式: java -cp target/classes:libs/* com.caissa.atlas.langchain4j.mcpserver.McpStdioServerMain"));
        body.put("note", "官方 io.modelcontextprotocol.sdk:mcp 2.x 与 Boot 3.2.5 依赖冲突（reactor 3.9.0-RC1 / servlet 6.1 / jackson 2.22），故按规范手写最小实现，协议行为一致");
        return body;
    }
}
