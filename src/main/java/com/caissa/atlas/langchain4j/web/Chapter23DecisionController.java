package com.caissa.atlas.langchain4j.web;

import dev.langchain4j.model.decision.DecisionModel;
import dev.langchain4j.model.decision.request.ChoiceQuestion;
import dev.langchain4j.model.decision.request.DecisionRequest;
import dev.langchain4j.model.decision.request.ScaleQuestion;
import dev.langchain4j.model.decision.request.TextInput;
import dev.langchain4j.model.decision.request.YesNoQuestion;
import dev.langchain4j.model.decision.response.ChoiceAnswer;
import dev.langchain4j.model.decision.response.DecisionResponse;
import dev.langchain4j.model.decision.response.ScaleAnswer;
import dev.langchain4j.model.decision.response.YesNoAnswer;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 教程章节 23：Decision Models / Decision Services。
 *
 * <p><b>与对话模型的区别</b>：对话模型「生成文本」，决策模型「回答问题」。
 * 一次请求可提交多个问题（是/否题、选择题、量表题），服务端直接返回概率分布，
 * 无自由文本、无需解析、可设阈值，延迟与成本都更低，适合做分类、路由、风控、审核。</p>
 *
 * <p><b>三种题型</b>：</p>
 * <ul>
 *   <li>{@link YesNoQuestion}：是/否 + 概率，配 {@code yesWhen / noWhen} 提升一致性；</li>
 *   <li>{@link ChoiceQuestion}：多分类，返回各选项概率（可看 margin / confidence）；</li>
 *   <li>{@link ScaleQuestion}：量表打 1..N 档，返回均值与各档概率。</li>
 * </ul>
 *
 * <p><b>输入形态</b>：{@link TextInput}（纯文本）、{@code FieldsInput}（结构化字段）、
 * {@code MessagesInput}（多轮消息）。</p>
 *
 * <p><b>关于声明式 Decision Services</b>：教程里的「接口 + 注解」写法在本版本对应
 * {@code dev.langchain4j.agentic.agent.DecisionAgentBuilder}（langchain4j-agentic beta），
 * 需额外引入 agentic 依赖；本章先用底层 {@link DecisionModel} 直调，
 * 声明式封装见 {@code docs/TUTORIAL-NOTES.md} 的待办记录。</p>
 *
 * <p>原文：https://docs.langchain4j.dev/tutorials/decision-models</p>
 */
@RestController
@RequestMapping("/api/decision")
public class Chapter23DecisionController {

    private final ObjectProvider<DecisionModel> decisionModelProvider;

    public Chapter23DecisionController(ObjectProvider<DecisionModel> decisionModelProvider) {
        this.decisionModelProvider = decisionModelProvider;
    }

    /** 场景一：评论审核（是/否题）。 */
    @PostMapping("/moderate")
    public Map<String, Object> moderate(@RequestBody CommentRequest request) {
        DecisionModel model = decisionModelProvider.getIfAvailable();
        if (model == null) {
            return notEnabled();
        }

        DecisionRequest decisionRequest = DecisionRequest.builder()
                .input(TextInput.from(request.comment()))
                .question("is_spam", YesNoQuestion.builder()
                        .text("这条评论是否为垃圾广告？")
                        .yesWhen("包含推广链接、引流话术、二维码、无实质内容的刷屏")
                        .noWhen("真实用户对产品或内容的具体评价")
                        .build())
                .question("needs_human", YesNoQuestion.of("是否需要人工复核？"))
                .build();

        DecisionResponse response = model.decide(decisionRequest);
        YesNoAnswer spam = response.yesNo("is_spam");
        YesNoAnswer human = response.yesNo("needs_human");

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("comment", request.comment());
        body.put("isSpam", spam != null && spam.isYes(0.5));
        body.put("spamProbability", spam == null ? null : round(spam.probability()));
        body.put("needsHuman", human != null && human.isYes(0.5));
        body.put("needsHumanProbability", human == null ? null : round(human.probability()));
        body.put("tokenUsage", response.tokenUsage());
        return body;
    }

    /** 场景二：工单分诊（选择题 + 量表题，一次请求拿多维度结果）。 */
    @PostMapping("/triage")
    public Map<String, Object> triage(@RequestBody TicketRequest request) {
        DecisionModel model = decisionModelProvider.getIfAvailable();
        if (model == null) {
            return notEnabled();
        }

        DecisionRequest decisionRequest = DecisionRequest.builder()
                .input(TextInput.from(request.ticket()))
                .question("team", ChoiceQuestion.of("应由哪个团队处理？",
                        Map.of("BILLING", "账单、发票、扣费争议",
                                "TECH_SUPPORT", "功能异常、报错、性能问题",
                                "SALES", "采购、报价、合同",
                                "RISK", "欺诈、风控、合规")))
                .question("urgency", ScaleQuestion.of("工单紧急程度（1 最低，5 最高）",
                        List.of("1", "2", "3", "4", "5")))
                .question("refund", YesNoQuestion.of("客户是否要求退款？"))
                .build();

        DecisionResponse response = model.decide(decisionRequest);
        ChoiceAnswer team = response.choice("team");
        ScaleAnswer urgency = response.scale("urgency");
        YesNoAnswer refund = response.yesNo("refund");

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ticket", request.ticket());
        body.put("team", team == null ? null : team.value());
        body.put("teamProbabilities", team == null ? null : team.probabilities());
        body.put("teamConfidence", team == null ? null : round(team.confidence()));
        body.put("urgencyMean", urgency == null ? null : round(urgency.mean()));
        body.put("refundRequested", refund != null && refund.isYes(0.5));
        body.put("tokenUsage", response.tokenUsage());
        return body;
    }

    @GetMapping("/info")
    public Map<String, Object> info() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("chapter", "Decision Models / Decision Services");
        body.put("docs", List.of("https://docs.langchain4j.dev/tutorials/decision-models",
                "https://docs.langchain4j.dev/tutorials/decision-services"));
        body.put("enabled", decisionModelProvider.getIfAvailable() != null);
        body.put("questionTypes", List.of("YesNoQuestion（概率 + yesWhen/noWhen）",
                "ChoiceQuestion（多分类，看 probabilities / margin / confidence）",
                "ScaleQuestion（1..N 量表，看 mean / 各档概率）"));
        body.put("inputTypes", List.of("TextInput", "FieldsInput", "MessagesInput"));
        body.put("endpoints", List.of("POST /api/decision/moderate", "POST /api/decision/triage"));
        body.put("limitation", "OpenAiDecisionModel 走 OpenAI 原生决策端点，DeepSeek/通义等兼容网关不支持；"
                + "需 app.decision.enabled=true 且 app.decision.api-key 为官方 Key");
        body.put("declarativeNote", "声明式 Decision Services 在本版本对应 dev.langchain4j.agentic.agent.DecisionAgentBuilder，"
                + "需引入 langchain4j-agentic(beta)，见 docs/TUTORIAL-NOTES.md");
        return body;
    }

    private Map<String, Object> notEnabled() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("enabled", false);
        body.put("reason", "决策模型未启用（第三方 OpenAI 兼容网关不支持决策端点）");
        body.put("howToEnable", List.of(
                "application-local.yml: app.decision.enabled=true / app.decision.api-key=sk-xxx",
                "启动参数: -Dapp.decision.enabled=true -Dapp.decision.api-key=sk-xxx"));
        body.put("stillUsable", "决策能力可用第 1 章的结构化输出（@UserMessage + POJO）近似替代");
        return body;
    }

    private static double round(Double value) {
        return value == null ? 0d : Math.round(value * 10000d) / 10000d;
    }

    public record CommentRequest(String comment) {
    }

    public record TicketRequest(String ticket) {
    }
}
