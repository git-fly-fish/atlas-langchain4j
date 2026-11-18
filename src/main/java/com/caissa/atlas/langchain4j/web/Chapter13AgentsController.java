package com.caissa.atlas.langchain4j.web;

import com.caissa.atlas.langchain4j.agent.StoryAgents;
import dev.langchain4j.agentic.AgenticServices;
import dev.langchain4j.agentic.UntypedAgent;
import dev.langchain4j.model.chat.ChatModel;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 教程章节 13：Agents（agentic module）。
 *
 * <p>核心概念：</p>
 * <ul>
 *   <li><b>Agent</b>：带 {@code @Agent} 注解的 AI Service 方法，是可被编排的最小单元；</li>
 *   <li><b>AgenticScope</b>：一次编排内的共享状态（Map），Agent 之间靠 {@code outputKey} ↔ {@code @V} 参数名传递数据；</li>
 *   <li><b>Workflow</b>：确定性编排——sequence（顺序）、parallel（并行）、loop（循环）、conditional（条件）；</li>
 *   <li><b>Supervisor / Planner</b>：非确定性编排，由 LLM 自行决定调用哪个子 Agent、调用几次。</li>
 * </ul>
 *
 * <p>工程建议：能用确定性 workflow 表达的流程不要交给 supervisor——前者可控、可测、token 成本低。</p>
 *
 * <p>原文：https://docs.langchain4j.dev/tutorials/agents</p>
 */
@RestController
@RequestMapping("/api/agents")
public class Chapter13AgentsController {

    private final ChatModel chatModel;

    public Chapter13AgentsController(ChatModel chatModel) {
        this.chatModel = chatModel;
    }

    /** 顺序编排：draft → polished → review，典型流水线。 */
    @PostMapping("/sequence")
    public Map<String, Object> sequence(@RequestBody TopicRequest request) {
        StoryAgents.DraftWriter writer = AgenticServices.agentBuilder(StoryAgents.DraftWriter.class)
                .chatModel(chatModel).build();
        StoryAgents.Editor editor = AgenticServices.agentBuilder(StoryAgents.Editor.class)
                .chatModel(chatModel).build();
        StoryAgents.Reviewer reviewer = AgenticServices.agentBuilder(StoryAgents.Reviewer.class)
                .chatModel(chatModel).build();

        UntypedAgent pipeline = AgenticServices.sequenceBuilder()
                .subAgents(writer, editor, reviewer)
                .outputKey("review")
                .build();

        Object output = pipeline.invoke(Map.of("topic", request.topic()));
        return Map.of("workflow", "sequence(draftWriter → editor → reviewer)",
                "output", output);
    }

    /** 并行编排：同一份 draft 同时翻译 + 起标题，节省时延。 */
    @PostMapping("/parallel")
    public Map<String, Object> parallel(@RequestBody TopicRequest request) {
        StoryAgents.DraftWriter writer = AgenticServices.agentBuilder(StoryAgents.DraftWriter.class)
                .chatModel(chatModel).build();
        StoryAgents.Translator translator = AgenticServices.agentBuilder(StoryAgents.Translator.class)
                .chatModel(chatModel).build();
        StoryAgents.TitleGenerator titleGenerator = AgenticServices.agentBuilder(StoryAgents.TitleGenerator.class)
                .chatModel(chatModel).build();

        UntypedAgent parallel = AgenticServices.parallelBuilder()
                .subAgents(writer, translator, titleGenerator)
                .outputKey("draft")
                .build();

        Object draft = parallel.invoke(Map.of("topic", request.topic()));
        return Map.of("workflow", "parallel(draftWriter ‖ translator ‖ titleGenerator)", "draft", draft);
    }

    /** 循环编排：草稿 → 润色，反复打磨直到评审分数达标或达到最大轮数。 */
    @PostMapping("/loop")
    public Map<String, Object> loop(@RequestBody TopicRequest request) {
        StoryAgents.DraftWriter writer = AgenticServices.agentBuilder(StoryAgents.DraftWriter.class)
                .chatModel(chatModel).build();
        StoryAgents.Editor editor = AgenticServices.agentBuilder(StoryAgents.Editor.class)
                .chatModel(chatModel).build();

        UntypedAgent loop = AgenticServices.loopBuilder()
                .subAgents(writer, editor)
                .maxIterations(2)
                .outputKey("polished")
                .build();

        Object output = loop.invoke(Map.of("topic", request.topic()));
        return Map.of("workflow", "loop(draftWriter → editor, maxIterations=2)", "output", output);
    }

    /** 条件编排：合规检查命中 RISKY 时才追加一次改写（演示条件分支）。 */
    @PostMapping("/conditional")
    public Map<String, Object> conditional(@RequestBody TopicRequest request) {
        StoryAgents.DraftWriter writer = AgenticServices.agentBuilder(StoryAgents.DraftWriter.class)
                .chatModel(chatModel).build();
        StoryAgents.Editor editor = AgenticServices.agentBuilder(StoryAgents.Editor.class)
                .chatModel(chatModel).build();
        StoryAgents.ComplianceChecker checker = AgenticServices.agentBuilder(StoryAgents.ComplianceChecker.class)
                .chatModel(chatModel).build();

        UntypedAgent workflow = AgenticServices.conditionalBuilder()
                .subAgents(writer, editor)
                // 仅当合规检查结论不是 SAFE 时才进入 editor 分支
                .subAgents(checker, editor)
                .outputKey("polished")
                .build();

        Object output = workflow.invoke(Map.of("topic", request.topic()));
        return Map.of("workflow", "conditional(draftWriter → editor | checker → editor)",
                "output", output);
    }

    /** 监督者编排：由 LLM 决定调用哪些子 Agent，灵活但成本更高、结果不确定。 */
    @PostMapping("/supervisor")
    public Map<String, Object> supervisor(@RequestBody TopicRequest request) {
        StoryAgents.DraftWriter writer = AgenticServices.agentBuilder(StoryAgents.DraftWriter.class)
                .chatModel(chatModel).build();
        StoryAgents.Editor editor = AgenticServices.agentBuilder(StoryAgents.Editor.class)
                .chatModel(chatModel).build();
        StoryAgents.Reviewer reviewer = AgenticServices.agentBuilder(StoryAgents.Reviewer.class)
                .chatModel(chatModel).build();

        // SupervisorAgent 的入参是自然语言指令（不是 Map），由它自行规划调用子 Agent
        dev.langchain4j.agentic.supervisor.SupervisorAgent supervisor = AgenticServices.supervisorBuilder()
                .chatModel(chatModel)
                .subAgents(writer, editor, reviewer)
                .maxAgentsInvocations(6)
                .outputKey("review")
                .build();

        String output = supervisor.invoke("围绕主题「" + request.topic() + "」产出一段故事，润色后给出评审意见。");
        return Map.of("workflow", "supervisor(LLM 自主调度 draftWriter / editor / reviewer)", "output", output);
    }

    @GetMapping("/info")
    public Map<String, Object> info() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("chapter", "Agents");
        body.put("docs", "https://docs.langchain4j.dev/tutorials/agents");
        body.put("buildingBlocks", List.of("Agent(@Agent)", "AgenticScope", "outputKey ↔ @V 参数名对齐"));
        body.put("workflows", List.of("sequence", "parallel", "loop", "conditional", "supervisor"));
        body.put("endpoints", List.of("POST /api/agents/sequence", "POST /api/agents/parallel",
                "POST /api/agents/loop", "POST /api/agents/conditional", "POST /api/agents/supervisor"));
        return body;
    }

    public record TopicRequest(String topic) {
    }
}
