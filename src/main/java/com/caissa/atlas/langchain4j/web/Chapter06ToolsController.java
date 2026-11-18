package com.caissa.atlas.langchain4j.web;

import com.caissa.atlas.langchain4j.tools.CalculatorTools;
import com.caissa.atlas.langchain4j.tools.WeatherTools;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.json.JsonObjectSchema;
import dev.langchain4j.model.chat.request.json.JsonStringSchema;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.tool.ToolErrorHandlerResult;
import dev.langchain4j.service.tool.ToolExecutor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 教程章节 6：Tools（Function Calling）。
 *
 * <p>四个层面：</p>
 * <ol>
 *   <li>注解式工具：{@code @Tool} / {@code @P}，直接 {@code .tools(new XxxTools())} 注册；</li>
 *   <li>工具执行异常：{@code toolExecutionErrorHandler} 把异常转成给模型看的文本，
 *       模型可据此换策略重试；</li>
 *   <li>动态工具：{@code .tools(Map<ToolSpecification, ToolExecutor>)} 运行期按需装配；</li>
 *   <li>幻觉工具名：模型编造了不存在的工具时，用 {@code hallucinatedToolNameStrategy} 兜底。</li>
 * </ol>
 *
 * <p>原文：https://docs.langchain4j.dev/tutorials/tools</p>
 */
@RestController
@RequestMapping("/api/tools")
public class Chapter06ToolsController {

    private final ChatModel chatModel;
    private final CalculatorTools calculatorTools;
    private final WeatherTools weatherTools;
    private final ToolAssistant toolAssistant;
    private final AtomicInteger toolCallCount = new AtomicInteger();

    public Chapter06ToolsController(ChatModel chatModel, CalculatorTools calculatorTools, WeatherTools weatherTools) {
        this.chatModel = chatModel;
        this.calculatorTools = calculatorTools;
        this.weatherTools = weatherTools;

        this.toolAssistant = AiServices.builder(ToolAssistant.class)
                .chatModel(chatModel)
                .tools(calculatorTools, weatherTools)
                // 工具执行前/后回调，可用于审计与埋点
                .beforeToolExecution(before -> toolCallCount.incrementAndGet())
                .build();
    }

    public interface ToolAssistant {

        @SystemMessage("你可以调用工具。需要计算或查天气时必须调用工具，不要凭记忆回答。")
        String chat(@UserMessage String message);
    }

    @PostMapping("/chat")
    public Map<String, Object> chat(@RequestBody PromptRequest request) {
        String answer = toolAssistant.chat(request.prompt());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("answer", answer);
        body.put("toolCallCount", toolCallCount.get());
        return body;
    }

    /**
     * 工具异常兜底：divide(1, 0) 会抛 ArithmeticException，
     * 这里用自定义 handler 转成自然语言错误喂回模型，模型能自行纠正。
     */
    @PostMapping("/error-handling")
    public Map<String, Object> errorHandling(@RequestBody PromptRequest request) {
        ToolAssistant assistant = AiServices.builder(ToolAssistant.class)
                .chatModel(chatModel)
                .tools(calculatorTools)
                .toolExecutionErrorHandler((error, context) -> {
                    String toolName = context.toolExecutionRequest().name();
                    return ToolErrorHandlerResult.text(
                            "工具 " + toolName + " 执行失败：" + error.getMessage() + "。请向用户说明原因，不要编造结果。");
                })
                .build();
        return Map.of("answer", assistant.chat(request.prompt()),
                "handler", "自定义 toolExecutionErrorHandler");
    }

    /**
     * 动态工具：不进容器、不写注解，运行期用 Map&lt;ToolSpecification, ToolExecutor&gt; 装配。
     * 适合「按租户/按权限动态开放工具」的场景。
     */
    @PostMapping("/dynamic")
    public Map<String, Object> dynamic(@RequestBody PromptRequest request) {
        ToolSpecification spec = ToolSpecification.builder()
                .name("queryOrderStatus")
                .description("查询订单状态。用户询问订单进度、是否发货时调用。")
                .parameters(JsonObjectSchema.builder()
                        .addProperty("orderNo", JsonStringSchema.builder()
                                .description("订单号，形如 A20260101")
                                .build())
                        .required("orderNo")
                        .build())
                .build();

        ToolExecutor executor = (ToolExecutionRequest toolRequest, Object memoryId) -> {
            String args = toolRequest.arguments();
            String orderNo = args == null ? "" : args.replaceAll(".*\"orderNo\"\\s*:\\s*\"([^\"]*)\".*", "$1");
            return "{\"orderNo\":\"" + orderNo + "\",\"status\":\"已发货\",\"carrier\":\"顺丰\",\"eta\":\"明天 18:00 前\"}";
        };

        ToolAssistant assistant = AiServices.builder(ToolAssistant.class)
                .chatModel(chatModel)
                .tools(Map.of(spec, executor))
                .build();
        return Map.of("answer", assistant.chat(request.prompt()), "source", "动态 ToolSpecification + ToolExecutor");
    }

    /**
     * 幻觉工具名策略：模型请求了一个不存在的工具时，返回一条提示消息让它重新回答。
     */
    @PostMapping("/hallucination")
    public Map<String, Object> hallucination(@RequestBody PromptRequest request) {
        ToolAssistant assistant = AiServices.builder(ToolAssistant.class)
                .chatModel(chatModel)
                .tools(calculatorTools)
                .hallucinatedToolNameStrategy(toolExecutionRequest ->
                        dev.langchain4j.data.message.ToolExecutionResultMessage.from(
                                toolExecutionRequest,
                                "不存在名为 " + toolExecutionRequest.name() + " 的工具，可用工具只有 add/subtract/multiply/divide。"))
                .build();
        return Map.of("answer", assistant.chat(request.prompt()),
                "strategy", "hallucinatedToolNameStrategy");
    }

    @GetMapping("/info")
    public Map<String, Object> info() {
        Map<String, Object> tools = new LinkedHashMap<>();
        tools.put("CalculatorTools", List.of("add", "subtract", "multiply", "divide"));
        tools.put("WeatherTools", List.of("getWeather", "getWeatherBatch", "celsiusToFahrenheit"));
        return Map.of(
                "chapter", "Tools",
                "docs", "https://docs.langchain4j.dev/tutorials/tools",
                "tools", tools,
                "endpoints", List.of("POST /api/tools/chat",
                        "POST /api/tools/error-handling",
                        "POST /api/tools/dynamic",
                        "POST /api/tools/hallucination"));
    }

    public record PromptRequest(String prompt) {
    }
}
