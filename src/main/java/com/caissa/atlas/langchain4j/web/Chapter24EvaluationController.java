package com.caissa.atlas.langchain4j.web;

import dev.langchain4j.model.chat.ChatModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 教程章节 24：Testing and Evaluation（评估部分）。
 *
 * <p>测试回答「代码是否按预期工作」，评估回答「模型输出质量是否达标」。评估不追求绝对正确，
 * 而是把主观判断变成可重复运行的分数，常见手段分两类：</p>
 *
 * <ol>
 *   <li><b>确定性指标</b>（无需模型，可进 CI 门禁）：</li>
 *   <ul>
 *     <li>exact match：答案必须等于期望值；</li>
 *     <li>contains / keyword recall：必须包含关键事实；</li>
 *     <li>forbidden：不能出现指定违禁词（幻觉、越权承诺）；</li>
 *     <li>length / format：长度、JSON 可解析、字段齐全等结构约束。</li>
 *   </ul>
 *   <li><b>LLM-as-judge</b>（主观质量）：给评委模型评分标准 + 参考答案，让它打分并说明理由。
 *       要点：评分标准写细、要理由不要只要分、温度设 0、固定评委模型版本，否则分数不可比。</li>
 * </ol>
 *
 * <p><b>依赖说明</b>：官方 {@code langchain4j-evals} 目前在 Maven Central / 阿里云镜像
 * 均无 1.24.0 对应版本（Unresolved），故本章按同样思路自实现评估器，
 * 后续该库发布稳定版可平替，接口语义一致。详见 {@code docs/TUTORIAL-NOTES.md}。</p>
 *
 * <p>原文：https://docs.langchain4j.dev/tutorials/testing-and-evaluation</p>
 */
@RestController
@RequestMapping("/api/evaluation")
public class Chapter24EvaluationController {

    private final ObjectProvider<ChatModel> chatModelProvider;

    public Chapter24EvaluationController(ObjectProvider<ChatModel> chatModelProvider) {
        this.chatModelProvider = chatModelProvider;
    }

    /** 评估用例定义。 */
    public record Case(String id, String question, String expected, List<String> mustContain,
                       List<String> forbidden) {
    }

    public record CaseResult(String id, boolean passed, Map<String, Object> metrics, String answer) {
    }

    /** 跑确定性指标：不做模型打分，可放进 CI 作为回归门禁。 */
    @PostMapping("/run-cases")
    public Map<String, Object> runCases(@RequestBody EvalRequest request) {
        List<Case> cases = request.cases() == null || request.cases().isEmpty() ? defaultCases() : request.cases();
        Map<String, String> answers = request.answers() == null ? Map.of() : request.answers();

        List<CaseResult> results = new ArrayList<>();
        int passed = 0;
        for (Case c : cases) {
            String answer = answers.getOrDefault(c.id(), "");
            Map<String, Object> metrics = deterministicMetrics(c, answer);
            boolean ok = Boolean.TRUE.equals(metrics.get("pass"));
            if (ok) {
                passed++;
            }
            results.add(new CaseResult(c.id(), ok, metrics, answer));
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("total", cases.size());
        body.put("passed", passed);
        body.put("passRate", cases.isEmpty() ? 0d : Math.round(passed * 10000d / cases.size()) / 100d);
        body.put("results", results);
        return body;
    }

    /** LLM-as-judge：评委模型按评分标准打分，返回分数 + 理由。 */
    @PostMapping("/judge")
    public Map<String, Object> judge(@RequestBody JudgeRequest request) {
        ChatModel chatModel = chatModelProvider.getIfAvailable();
        if (chatModel == null) {
            return Map.of("enabled", false, "reason", "未配置 ChatModel");
        }
        String criteria = request.criteria() == null || request.criteria().isBlank()
                ? "1. 事实正确、无编造；2. 直接回答问题不跑题；3. 结构清晰、无冗余"
                : request.criteria();

        String prompt = """
                你是严格的评审，请按下面的评分标准评估【待评答案】，对照【参考答案】。
                评分标准：
                %s

                用户问题：%s
                参考答案：%s
                待评答案：%s

                只输出两行：
                第一行 SCORE: <0-100 的整数>
                第二行 REASON: <不超过 80 字的主要扣分点>
                """.formatted(criteria, request.question(), nullSafe(request.reference()), request.answer());

        String raw = chatModel.chat(prompt);
        int score = extractInt(raw);
        String reason = raw.lines()
                .filter(l -> l.trim().toUpperCase(Locale.ROOT).startsWith("REASON:"))
                .map(l -> l.substring(7).trim())
                .findFirst()
                .orElse(raw);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("score", score);
        body.put("reason", reason);
        body.put("raw", raw);
        body.put("criteria", criteria);
        body.put("warning", "评委分数只用于横向对比与回归，不等同人工验收；固定评委模型与提示词版本");
        return body;
    }

    @GetMapping("/info")
    public Map<String, Object> info() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("chapter", "Testing and Evaluation");
        body.put("docs", "https://docs.langchain4j.dev/tutorials/testing-and-evaluation");
        body.put("deterministicMetrics", List.of("exactMatch", "containsAll", "forbiddenFree", "lengthInRange"));
        body.put("llmAsJudgeTips", List.of("评分标准写成可判定的条目", "要求输出理由，便于定位扣分点",
                "评委温度设 0、锁定模型版本", "抽样人工复核，防止评委偏置"));
        body.put("endpoints", List.of("POST /api/evaluation/run-cases", "POST /api/evaluation/judge",
                "Chapter17TestingTest（MockChatModel 单元测试）"));
        body.put("note", "langchain4j-evals 无 1.24.0 可用版本，本章为等价自实现，见 docs/TUTORIAL-NOTES.md");
        return body;
    }

    private Map<String, Object> deterministicMetrics(Case c, String answer) {
        String normalized = answer == null ? "" : answer.trim();
        Map<String, Object> metrics = new LinkedHashMap<>();

        boolean exact = c.expected() != null && !c.expected().isBlank()
                && normalized.equalsIgnoreCase(c.expected().trim());
        metrics.put("exactMatch", exact);

        List<String> mustContain = c.mustContain() == null ? List.of() : c.mustContain();
        List<String> missing = mustContain.stream()
                .filter(k -> !normalized.toLowerCase(Locale.ROOT).contains(k.toLowerCase(Locale.ROOT)))
                .toList();
        metrics.put("mustContainTotal", mustContain.size());
        metrics.put("missingKeywords", missing);

        List<String> forbidden = c.forbidden() == null ? List.of() : c.forbidden();
        List<String> hits = forbidden.stream()
                .filter(k -> normalized.toLowerCase(Locale.ROOT).contains(k.toLowerCase(Locale.ROOT)))
                .toList();
        metrics.put("forbiddenHits", hits);

        boolean pass = !normalized.isBlank() && missing.isEmpty() && hits.isEmpty()
                && (c.expected() == null || c.expected().isBlank() || exact);
        metrics.put("pass", pass);
        return metrics;
    }

    private static int extractInt(String raw) {
        try {
            return raw.lines()
                    .map(String::trim)
                    .filter(l -> l.toUpperCase(Locale.ROOT).startsWith("SCORE:"))
                    .map(l -> l.substring(6).replaceAll("[^0-9]", "").trim())
                    .filter(s -> !s.isEmpty())
                    .mapToInt(Integer::parseInt)
                    .findFirst()
                    .orElse(-1);
        } catch (Exception e) {
            return -1;
        }
    }

    private static List<Case> defaultCases() {
        return List.of(
                new Case("c1", "网关默认限流是多少？", "每秒 1000 请求",
                        List.of("1000"), List.of("无限")),
                new Case("c2", "退款超过多少需要二级审批？", "5000 元",
                        List.of("5000"), List.of("无需审批")),
                new Case("c3", "订单失败会重试几次？", "3 次",
                        List.of("3"), List.of("不重试")));
    }

    private static String nullSafe(String value) {
        return value == null ? "（无）" : value;
    }

    public record EvalRequest(List<Case> cases, Map<String, String> answers) {
    }

    public record JudgeRequest(String question, String answer, String reference, String criteria) {
    }
}
