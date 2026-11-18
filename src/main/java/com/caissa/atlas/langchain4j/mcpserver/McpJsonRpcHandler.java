package com.caissa.atlas.langchain4j.mcpserver;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * 极简 MCP Server 协议实现（JSON-RPC 2.0）。
 *
 * <p>教程「Building a Java MCP server」的核心是让业务系统对外暴露 MCP 能力。
 * 官方推荐使用 {@code io.modelcontextprotocol.sdk:mcp}，但其 2.x 传递依赖
 * （reactor 3.9.0-RC1 / jakarta.servlet 6.1 / jackson 2.22）与本项目 Boot 3.2.5 冲突，
 * 故此处<b>不引入该 SDK</b>，按 MCP 规范手写最小实现，协议行为与官方一致：</p>
 *
 * <pre>
 * initialize            → 返回 protocolVersion / capabilities / serverInfo
 * notifications/initialized → 通知，无需响应
 * tools/list            → 返回工具清单（name / description / inputSchema）
 * tools/call            → 执行工具，返回 content 数组
 * ping                  → 存活探测
 * </pre>
 *
 * <p>传输层同时支持：HTTP（POST /mcp，见 {@code Chapter19McpServerController}）
 * 与 stdio（见 {@link McpStdioServerMain}）。</p>
 */
public class McpJsonRpcHandler {

    /** 规范版本：一个客户端/服务端都能接受的较新版本。 */
    public static final String PROTOCOL_VERSION = "2025-06-18";

    private final ObjectMapper mapper = new ObjectMapper();
    private final Map<String, McpTool> tools = new LinkedHashMap<>();

    public record McpTool(String name, String description, ObjectNode inputSchema,
                          Function<JsonNode, String> executor) {
    }

    public McpJsonRpcHandler() {
        registerTools();
    }

    public ObjectMapper mapper() {
        return mapper;
    }

    /** 工具清单：这里用「设备巡检」场景演示，可替换成任何业务能力。 */
    private void registerTools() {
        ObjectNode deviceSchema = mapper.createObjectNode();
        deviceSchema.put("type", "object");
        ObjectNode props = deviceSchema.putObject("properties");
        props.putObject("deviceId").put("type", "string").put("description", "设备编号，例如 GW-001");
        ArrayNode required = deviceSchema.putArray("required");
        required.add("deviceId");

        register(new McpTool("get_device_status", "查询网关/设备当前运行状态与最近告警",
                deviceSchema, args -> {
                    String deviceId = args.path("deviceId").asText("UNKNOWN");
                    boolean healthy = !deviceId.endsWith("0");
                    return String.format("设备 %s：%s，最近告警：%s，查询时间 %s",
                            deviceId,
                            healthy ? "在线，CPU 32%，内存 58%" : "离线超过 10 分钟",
                            healthy ? "无" : "CPU 持续 100% 触发告警",
                            LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
                }));

        ObjectNode mathSchema = mapper.createObjectNode();
        mathSchema.put("type", "object");
        ObjectNode mathProps = mathSchema.putObject("properties");
        mathProps.putObject("expression").put("type", "string").put("description", "四则运算表达式，如 (2+3)*4");
        mathSchema.putArray("required").add("expression");

        register(new McpTool("calculate", "计算四则运算表达式", mathSchema,
                args -> "结果：" + safeEval(args.path("expression").asText("0"))));

        ObjectNode listSchema = mapper.createObjectNode();
        listSchema.put("type", "object");
        listSchema.putObject("properties");

        register(new McpTool("list_capabilities", "列出本 MCP Server 提供的工具与用途", listSchema,
                args -> tools.keySet().stream().map(n -> n + " → " + tools.get(n).description())
                        .reduce((a, b) -> a + "\n" + b).orElse("")));
    }

    public void register(McpTool tool) {
        tools.put(tool.name(), tool);
    }

    /**
     * 处理单条 JSON-RPC 请求。
     *
     * @return 响应 JSON；对通知类请求返回 null（调用方应回 202）
     */
    public ObjectNode handle(ObjectNode request) {
        String id = request.hasNonNull("id") ? request.get("id").toString() : null;
        String method = request.path("method").asText("");
        JsonNode params = request.path("params");

        if (method.startsWith("notifications/")) {
            return null;
        }

        try {
            ObjectNode result = switch (method) {
                case "initialize" -> initializeResult();
                case "ping" -> mapper.createObjectNode();
                case "tools/list" -> toolsListResult();
                case "tools/call" -> toolsCallResult(params);
                default -> null;
            };
            if (result == null) {
                return error(id, -32601, "Method not found: " + method);
            }
            return success(id, result);
        } catch (Exception e) {
            return error(id, -32603, e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    private ObjectNode initializeResult() {
        ObjectNode result = mapper.createObjectNode();
        result.put("protocolVersion", PROTOCOL_VERSION);
        ObjectNode capabilities = result.putObject("capabilities");
        capabilities.putObject("tools");
        ObjectNode serverInfo = result.putObject("serverInfo");
        serverInfo.put("name", "atlas-langchain4j-mcp-server");
        serverInfo.put("version", "1.0.0");
        return result;
    }

    private ObjectNode toolsListResult() {
        ObjectNode result = mapper.createObjectNode();
        ArrayNode array = result.putArray("tools");
        for (McpTool tool : tools.values()) {
            ObjectNode node = array.addObject();
            node.put("name", tool.name());
            node.put("description", tool.description());
            node.set("inputSchema", tool.inputSchema());
        }
        return result;
    }

    private ObjectNode toolsCallResult(JsonNode params) {
        String name = params.path("name").asText("");
        JsonNode arguments = params.path("arguments");
        McpTool tool = tools.get(name);

        ObjectNode result = mapper.createObjectNode();
        ArrayNode content = result.putArray("content");
        if (tool == null) {
            content.addObject().put("type", "text").put("text", "未知工具: " + name);
            result.put("isError", true);
            return result;
        }
        String output;
        try {
            output = tool.executor().apply(arguments);
        } catch (Exception e) {
            output = "工具执行失败: " + e.getMessage();
            result.put("isError", true);
        }
        content.addObject().put("type", "text").put("text", output);
        return result;
    }

    private ObjectNode success(String id, ObjectNode result) {
        ObjectNode response = mapper.createObjectNode();
        response.put("jsonrpc", "2.0");
        response.set("id", idNode(id));
        response.set("result", result);
        return response;
    }

    private ObjectNode error(String id, int code, String message) {
        ObjectNode response = mapper.createObjectNode();
        response.put("jsonrpc", "2.0");
        response.set("id", idNode(id));
        ObjectNode error = response.putObject("error");
        error.put("code", code);
        error.put("message", message);
        return response;
    }

    /** id 原样穿透：字符串/数字都可，解析失败时退化为字符串节点。 */
    private com.fasterxml.jackson.databind.JsonNode idNode(String id) {
        if (id == null) {
            return mapper.getNodeFactory().nullNode();
        }
        try {
            return mapper.readTree(id);
        } catch (Exception e) {
            return mapper.getNodeFactory().textNode(id);
        }
    }

    /** 仅支持 + - * / 与括号的极简求值，避免使用脚本引擎。 */
    static double safeEval(String expression) {
        String cleaned = expression.replaceAll("[^0-9+\\-*/().\\s]", "");
        return new ExpressionParser(cleaned).parse();
    }

    public List<String> toolNames() {
        return List.copyOf(tools.keySet());
    }

    /** 递归下降解析器：表达式 → 项 → 因子。 */
    private static final class ExpressionParser {
        private final String src;
        private int pos;

        ExpressionParser(String src) {
            this.src = src;
        }

        double parse() {
            double value = parseExpression();
            return value;
        }

        private double parseExpression() {
            double value = parseTerm();
            while (pos < src.length()) {
                char c = src.charAt(pos);
                if (c == '+') {
                    pos++;
                    value += parseTerm();
                } else if (c == '-') {
                    pos++;
                    value -= parseTerm();
                } else {
                    break;
                }
            }
            return value;
        }

        private double parseTerm() {
            double value = parseFactor();
            while (pos < src.length()) {
                char c = src.charAt(pos);
                if (c == '*') {
                    pos++;
                    value *= parseFactor();
                } else if (c == '/') {
                    pos++;
                    value /= parseFactor();
                } else {
                    break;
                }
            }
            return value;
        }

        private double parseFactor() {
            skipSpaces();
            if (pos < src.length() && src.charAt(pos) == '(') {
                pos++;
                double value = parseExpression();
                skipSpaces();
                if (pos < src.length() && src.charAt(pos) == ')') {
                    pos++;
                }
                return value;
            }
            int start = pos;
            while (pos < src.length() && (Character.isDigit(src.charAt(pos)) || src.charAt(pos) == '.')) {
                pos++;
            }
            if (start == pos) {
                return 0;
            }
            return Double.parseDouble(src.substring(start, pos));
        }

        private void skipSpaces() {
            while (pos < src.length() && Character.isWhitespace(src.charAt(pos))) {
                pos++;
            }
        }
    }
}
