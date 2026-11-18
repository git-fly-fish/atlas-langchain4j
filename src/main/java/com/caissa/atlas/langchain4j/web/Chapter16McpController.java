package com.caissa.atlas.langchain4j.web;

import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.mcp.McpToolProvider;
import dev.langchain4j.mcp.client.DefaultMcpClient;
import dev.langchain4j.mcp.client.McpClient;
import dev.langchain4j.mcp.client.transport.McpTransport;
import dev.langchain4j.mcp.client.transport.http.StreamableHttpMcpTransport;
import dev.langchain4j.mcp.client.transport.stdio.StdioMcpTransport;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.UserMessage;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 教程章节 16：MCP（Model Context Protocol）。
 *
 * <p>MCP 解决「工具从哪来」的问题：工具由独立的 MCP Server 提供（进程内 or 远程），
 * 客户端通过标准协议发现并调用，业务代码不再为每个系统写适配器。</p>
 *
 * <p>LangChain4j 侧三段式：</p>
 * <pre>
 * McpTransport（stdio / streamable-http / websocket）
 *      → McpClient（连接、listTools、executeTool）
 *      → McpToolProvider（转成 LangChain4j 的 ToolProvider，挂到 AiServices）
 * </pre>
 *
 * <p>安全约束：本示例只允许白名单内的 stdio 命令，绝不接受请求方传入的任意命令，
 * 否则等同于远程命令执行。</p>
 *
 * <p>原文：https://docs.langchain4j.dev/tutorials/mcp</p>
 */
@RestController
@RequestMapping("/api/mcp")
public class Chapter16McpController {

    /** 白名单：server key → stdio 启动命令。 */
    private static final Map<String, List<String>> STDIO_SERVERS = Map.of(
            "filesystem", List.of("npx", "-y", "@modelcontextprotocol/server-filesystem", "/tmp"),
            "time", List.of("npx", "-y", "@modelcontextprotocol/server-time")
    );

    private final ChatModel chatModel;
    private final Map<String, McpClient> clients = new ConcurrentHashMap<>();

    public Chapter16McpController(ChatModel chatModel) {
        this.chatModel = chatModel;
    }

    public interface McpAssistant {

        @UserMessage("{{it}}")
        String chat(String message);
    }

    /** 建立连接并列出该 MCP Server 暴露的工具。 */
    @PostMapping("/connect")
    public Map<String, Object> connect(@RequestParam String server) {
        try {
            McpClient client = clients.computeIfAbsent(server, this::createClient);
            List<Map<String, String>> tools = client.listTools().stream()
                    .map((ToolSpecification t) -> Map.of("name", t.name(),
                            "description", t.description() == null ? "" : t.description()))
                    .toList();
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("server", server);
            body.put("key", client.key());
            body.put("toolCount", tools.size());
            body.put("tools", tools);
            return body;
        } catch (Exception e) {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("server", server);
            body.put("error", e.getClass().getSimpleName() + ": " + e.getMessage());
            body.put("hint", "stdio 方式需要本机可执行 npx（Node.js）。若不可用，请改用 /connect-http 连接远程 MCP Server。");
            return body;
        }
    }

    /** 连接远程 Streamable HTTP MCP Server（需自行提供可信任的 URL）。 */
    @PostMapping("/connect-http")
    public Map<String, Object> connectHttp(@RequestBody HttpMcpRequest request) {
        String key = "http:" + request.url();
        try {
            McpClient client = clients.computeIfAbsent(key, k -> {
                McpTransport transport = new StreamableHttpMcpTransport.Builder()
                        .url(request.url())
                        .timeout(Duration.ofSeconds(60))
                        .build();
                return DefaultMcpClient.builder()
                        .key(k)
                        .transport(transport)
                        .toolExecutionTimeout(Duration.ofSeconds(60))
                        .build();
            });
            List<String> tools = new ArrayList<>();
            client.listTools().forEach(t -> tools.add(t.name()));
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("key", key);
            body.put("tools", tools);
            return body;
        } catch (Exception e) {
            return Map.of("key", key, "error", e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    /** 用 MCP 工具驱动一次对话：模型自主选择工具并执行。 */
    @PostMapping("/ask")
    public Map<String, Object> ask(@RequestBody McpAskRequest request) {
        if (request.server() == null || request.prompt() == null) {
            return Map.of("error", "server 与 prompt 均为必填",
                    "example", "{\"server\":\"http://localhost:8081/mcp\",\"prompt\":\"查 GW-001 设备状态\"}",
                    "connected", clients.keySet());
        }
        McpClient client = clients.get(request.server());
        if (client == null) {
            return Map.of("error", "尚未连接 MCP Server: " + request.server(), "hint", "先调用 POST /api/mcp/connect?server=" + request.server());
        }
        McpAssistant assistant = AiServices.builder(McpAssistant.class)
                .chatModel(chatModel)
                .toolProvider(McpToolProvider.builder().mcpClients(client).build())
                .build();

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("server", request.server());
        body.put("answer", assistant.chat(request.prompt()));
        return body;
    }

    @PostMapping("/disconnect")
    public Map<String, Object> disconnect(@RequestParam(required = false) String server) throws Exception {
        if (server == null) {
            for (McpClient client : clients.values()) {
                client.close();
            }
            clients.clear();
            return Map.of("closed", "all");
        }
        McpClient client = clients.remove(server);
        if (client != null) {
            client.close();
        }
        return Map.of("closed", server);
    }

    @GetMapping("/info")
    public Map<String, Object> info() {
        return Map.of(
                "chapter", "MCP",
                "docs", "https://docs.langchain4j.dev/tutorials/mcp",
                "pipeline", List.of("McpTransport", "McpClient", "McpToolProvider", "AiServices"),
                "whitelistedServers", STDIO_SERVERS.keySet(),
                "connected", clients.keySet(),
                "endpoints", List.of("POST /api/mcp/connect?server=filesystem",
                        "POST /api/mcp/connect-http",
                        "POST /api/mcp/ask",
                        "POST /api/mcp/disconnect"));
    }

    private McpClient createClient(String server) {
        List<String> command = STDIO_SERVERS.get(server);
        if (command == null) {
            throw new IllegalArgumentException("不允许的 server key: " + server + "，可选：" + STDIO_SERVERS.keySet());
        }
        McpTransport transport = new StdioMcpTransport.Builder()
                .command(command)
                .build();
        return DefaultMcpClient.builder()
                .key(server)
                .transport(transport)
                .toolExecutionTimeout(Duration.ofSeconds(60))
                .build();
    }

    public record HttpMcpRequest(String url) {
    }

    public record McpAskRequest(String server, String prompt) {
    }
}
