package com.caissa.atlas.langchain4j.web;

import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 教程章节 9：Classification（文本分类）。
 *
 * <p>分类不需要单独的分类模型，用「结构化输出 + enum」即可：</p>
 * <ol>
 *   <li>单标签：方法返回 enum，LangChain4j 自动生成 {@code JsonEnumSchema}；</li>
 *   <li>多标签：返回 {@code Set<Enum>} / {@code List<Enum>}；</li>
 *   <li>带置信度：返回包装 POJO，枚举 + 分数 + 理由。</li>
 * </ol>
 *
 * <p>工程实践：分类任务固定 {@code temperature=0}，并把类别定义写进 {@code @SystemMessage}，
 * 准确率与稳定性显著高于自然语言提问。</p>
 *
 * <p>原文：https://docs.langchain4j.dev/tutorials/classification</p>
 */
@RestController
@RequestMapping("/api/classification")
public class Chapter09ClassificationController {

    private final Classifier classifier;

    public Chapter09ClassificationController(ChatModel chatModel) {
        this.classifier = AiServices.builder(Classifier.class)
                .chatModel(chatModel)
                .build();
    }

    public interface Classifier {

        @SystemMessage("判断用户评论的情感倾向，只能从 POSITIVE / NEUTRAL / NEGATIVE 中选一个。")
        Sentiment sentiment(@UserMessage String text);

        @SystemMessage("判断工单所属类别，可选：BILLING（账单计费）、TECHNICAL（技术故障）、"
                + "ACCOUNT（账户权限）、OTHER（其他）。")
        IssueType issueType(@UserMessage String text);

        @SystemMessage("判断工单涉及的所有类别，可能不止一个，返回全部命中的类别。")
        Set<IssueType> issueTypes(@UserMessage String text);

        @SystemMessage("判断工单优先级：P0（线上不可用）、P1（严重影响）、P2（一般）、P3（咨询）。"
                + "同时给出 0~1 的置信度和一句话理由。")
        ClassificationResult classify(@UserMessage String text);
    }

    @PostMapping("/sentiment")
    public Map<String, Object> sentiment(@RequestBody TextRequest request) {
        return Map.of("sentiment", classifier.sentiment(request.text()).name());
    }

    @PostMapping("/issue-type")
    public Map<String, Object> issueType(@RequestBody TextRequest request) {
        return Map.of("issueType", classifier.issueType(request.text()).name());
    }

    @PostMapping("/multi-label")
    public Map<String, Object> multiLabel(@RequestBody TextRequest request) {
        return Map.of("issueTypes", classifier.issueTypes(request.text()).stream().map(Enum::name).toList());
    }

    @PostMapping("/with-confidence")
    public Map<String, Object> withConfidence(@RequestBody TextRequest request) {
        return Map.of("result", classifier.classify(request.text()));
    }

    @GetMapping("/info")
    public Map<String, Object> info() {
        return Map.of(
                "chapter", "Classification",
                "docs", "https://docs.langchain4j.dev/tutorials/classification",
                "labels", Map.of(
                        "Sentiment", List.of("POSITIVE", "NEUTRAL", "NEGATIVE"),
                        "IssueType", List.of("BILLING", "TECHNICAL", "ACCOUNT", "OTHER"),
                        "Priority", List.of("P0", "P1", "P2", "P3")),
                "endpoints", List.of("POST /api/classification/sentiment",
                        "POST /api/classification/issue-type",
                        "POST /api/classification/multi-label",
                        "POST /api/classification/with-confidence"));
    }

    public enum Sentiment {
        POSITIVE, NEUTRAL, NEGATIVE
    }

    public enum IssueType {
        BILLING, TECHNICAL, ACCOUNT, OTHER
    }

    public enum Priority {
        P0, P1, P2, P3
    }

    public record ClassificationResult(Priority priority, Double confidence, String reason) {
    }

    public record TextRequest(String text) {
    }
}
