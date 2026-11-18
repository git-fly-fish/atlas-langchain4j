package com.caissa.atlas.langchain4j.web;

import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.ChatRequestOptions;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.router.ChatModelRoute;
import dev.langchain4j.model.chat.router.RoutingChatModel;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 教程章节 15：Model Routing（按任务选模型）。
 *
 * <p>三类路由策略：</p>
 * <ol>
 *   <li><b>静态路由</b>：业务代码已知任务类型，直接选模型 Bean（最简单、最可控）；</li>
 *   <li><b>显式路由键</b>：{@link RoutingChatModel} 按 {@code ROUTE_ATTRIBUTE} 属性分发，
 *       路由键可通过 {@link ChatRequestOptions#listenerAttributes()} 透传；</li>
 *   <li><b>智能路由</b>：自定义 {@code ChatModelRouter}，由小模型或规则判断问题难度后
 *       选择大/小模型，兼顾成本与效果。</li>
 * </ol>
 *
 * <p>原文：https://docs.langchain4j.dev/tutorials/model-routing</p>
 */
@RestController
@RequestMapping("/api/model-routing")
public class Chapter15ModelRoutingController {

    private final ChatModel chatModel;
    private final ChatModel cheapChatModel;
    private final RoutingChatModel routingChatModel;

    public Chapter15ModelRoutingController(ChatModel chatModel,
                                           @Qualifier("cheapChatModel") ChatModel cheapChatModel,
                                           RoutingChatModel routingChatModel) {
        this.chatModel = chatModel;
        this.cheapChatModel = cheapChatModel;
        this.routingChatModel = routingChatModel;
    }

    @PostConstruct
    void logRoutes() {
        // 仅用于启动时确认路由表已注册
        routingChatModel.routes().forEach(r -> { });
    }

    /** 策略一：静态路由——按业务语义直接注入目标模型。 */
    @PostMapping("/static")
    public Map<String, Object> staticRouting(@RequestBody PromptRequest request) {
        boolean simple = request.prompt() != null && request.prompt().length() < 40;
        ChatModel chosen = simple ? cheapChatModel : chatModel;
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("strategy", "static");
        body.put("chosen", simple ? "cheap(temperature=0)" : "default");
        body.put("answer", chosen.chat(request.prompt()));
        return body;
    }

    /** 策略二：显式路由键——通过 listenerAttributes 指定 route。 */
    @PostMapping("/route-key")
    public Map<String, Object> routeKey(@RequestBody RouteRequest request) {
        String route = request.route() == null ? "default" : request.route();
        ChatRequest chatRequest = ChatRequest.builder()
                .messages(UserMessage.from(request.prompt()))
                .build();
        ChatRequestOptions options = ChatRequestOptions.builder()
                .addListenerAttribute(RoutingChatModel.ROUTE_ATTRIBUTE, route)
                .build();

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("strategy", "route-key");
        body.put("route", route);
        body.put("answer", routingChatModel.chat(chatRequest, options).aiMessage().text());
        return body;
    }

    @GetMapping("/info")
    public Map<String, Object> info() {
        List<Map<String, String>> routes = routingChatModel.routes().stream()
                .map((ChatModelRoute r) -> Map.of("name", r.name(), "descriptions", String.join(" / ", r.descriptions())))
                .toList();
        return Map.of(
                "chapter", "Model Routing",
                "docs", "https://docs.langchain4j.dev/tutorials/model-routing",
                "routeAttributeKey", RoutingChatModel.ROUTE_ATTRIBUTE,
                "routes", routes,
                "defaultRoute", routingChatModel.defaultRoute(),
                "endpoints", List.of("POST /api/model-routing/static", "POST /api/model-routing/route-key"));
    }

    public record PromptRequest(String prompt) {
    }

    public record RouteRequest(String prompt, String route) {
    }
}
