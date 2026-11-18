package com.caissa.atlas.langchain4j.web;

import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.skills.DefaultSkill;
import dev.langchain4j.skills.FileSystemSkillLoader;
import dev.langchain4j.skills.Skill;
import dev.langchain4j.skills.Skills;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 教程章节 14：Skills。
 *
 * <p>Skill = 一段可被按需激活的专业知识（name + description + content），
 * 与 Tools 的区别：</p>
 * <ul>
 *   <li><b>Tool</b>：可执行的能力（查库、调 API），模型调用后拿到执行结果；</li>
 *   <li><b>Skill</b>：纯知识/流程说明，模型「读完照着做」，不产生副作用。</li>
 * </ul>
 *
 * <p>渐进式披露（progressive disclosure）：默认只把 skill 的 name + description 放进上下文，
 * 模型判断需要时再通过 {@code activateSkill} 工具加载完整 content，从而节省 token。</p>
 *
 * <p>装配方式：{@code Skills.builder().skills(...).build()} 得到 {@code ToolProvider}，
 * 挂到 AI Service 的 {@code toolProvider(...)} 上即可；技能也可以自带 tools。</p>
 *
 * <p>原文：https://docs.langchain4j.dev/tutorials/skills</p>
 */
@RestController
@RequestMapping("/api/skills")
public class Chapter14SkillsController {

    private final ChatModel chatModel;
    private final Path skillDir;

    public Chapter14SkillsController(ChatModel chatModel,
                                     @Value("${app.skills.dir:./data/skills}") String skillDir) {
        this.chatModel = chatModel;
        this.skillDir = Path.of(skillDir);
    }

    /** 代码方式定义 Skill，并挂载到 AI Service。 */
    @PostMapping("/ask")
    public Map<String, Object> ask(@RequestBody PromptRequest request) {
        Skill refundSkill = DefaultSkill.builder()
                .name("refund-policy")
                .description("公司退款政策与处理流程，涉及退款、退货、退款时效的问题时使用")
                .content("""
                        # 退款政策
                        1. 订单签收 7 天内无理由退款，需商品不影响二次销售；
                        2. 生鲜类商品支持签收 24 小时内质量问题退款，需提供图片凭证；
                        3. 退款到账时效：原路退回，银行卡 1~3 个工作日，第三方支付 24 小时内；
                        4. 已开票订单退款后需同步作废发票，否则财务不予放款；
                        5. 单笔超过 5000 元的退款需二级审批。
                        """)
                .build();

        Skill escalationSkill = DefaultSkill.builder()
                .name("escalation")
                .description("投诉升级与人工介入规则，用户情绪激烈或要求赔偿时使用")
                .content("""
                        # 投诉升级规则
                        1. 用户明确要求「找人工」时，不辩解、直接转接，并同步会话摘要；
                        2. 出现「起诉」「曝光」「12315」等关键词，立即升级至高级客服并记录工单；
                        3. 涉及赔付金额时，不得自行承诺，统一回复「将在 24 小时内由专员与您联系」。
                        """)
                .build();

        Skills skills = Skills.builder()
                .skills(refundSkill, escalationSkill)
                .build();

        SupportAssistant assistant = AiServices.builder(SupportAssistant.class)
                .chatModel(chatModel)
                .toolProvider(skills.toolProvider())
                .build();

        return Map.of("answer", assistant.chat(request.prompt()),
                "availableSkills", skills.formatAvailableSkills());
    }

    /** 文件系统加载：演示 SKILL.md 约定（name/description 头 + 正文）。 */
    @PostMapping("/load-from-disk")
    public Map<String, Object> loadFromDisk() throws IOException {
        Path dir = skillDir.resolve("writing-style");
        Files.createDirectories(dir);
        Path skillFile = dir.resolve("SKILL.md");
        Files.writeString(skillFile, """
                ---
                name: writing-style
                description: 短视频口播文案风格规范，写脚本、标题、开场白时使用
                ---

                # 口播文案风格

                - 开头 3 秒必须抛钩子：反常识结论、悬念提问或冲突场景；
                - 单句不超过 20 字，一句一个信息点，避免从句套从句；
                - 每 15 秒设置一个转折或情绪点，防止划走；
                - 结尾给明确动作指令（关注 / 评论关键词 / 点击），不要泛泛收尾；
                - 禁用「赋能」「抓手」「闭环」等抽象词，全部换成具体动作。
                """);

        List<dev.langchain4j.skills.FileSystemSkill> loaded = FileSystemSkillLoader.loadSkills(skillDir);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("skillDir", skillDir.toAbsolutePath().toString());
        body.put("skillFile", skillFile.toAbsolutePath().toString());
        body.put("loaded", loaded.stream().map(Skill::name).toList());
        body.put("note", "SKILL.md 头部为 YAML front matter（name/description），正文即 content");
        return body;
    }

    public interface SupportAssistant {

        @UserMessage("{{it}}")
        String chat(String message);
    }

    @GetMapping("/info")
    public Map<String, Object> info() {
        return Map.of(
                "chapter", "Skills",
                "docs", "https://docs.langchain4j.dev/tutorials/skills",
                "core", List.of("Skill(name, description, content)", "Skills.builder().skills(...).build()",
                        "skills.toolProvider() → AiServices.toolProvider(...)"),
                "progressiveDisclosure", "默认只暴露 name+description，模型需要时调用 activateSkill 加载 content",
                "loaders", List.of("ClassPathSkillLoader", "FileSystemSkillLoader（SKILL.md + YAML front matter）"),
                "endpoints", List.of("POST /api/skills/ask", "POST /api/skills/load-from-disk"));
    }

    public record PromptRequest(String prompt) {
    }
}
