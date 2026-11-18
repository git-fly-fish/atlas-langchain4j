package com.caissa.atlas.langchain4j.agent;

import dev.langchain4j.agentic.Agent;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;

/**
 * Agentic 章节的子 Agent（声明式 AI Service）。
 *
 * <p>关键点：{@code @Agent} 决定该 Agent 在 agentic 系统中的 name / description / outputKey，
 * 而 {@code @V} 的参数名决定它从共享的 {@code AgenticScope} 里读取哪个上游产物。
 * 上下游靠「outputKey ↔ 参数名」自动对齐，无需手工拼提示词。</p>
 */
public interface StoryAgents {

    /** 创作：读取 topic，产出 draft。 */
    interface DraftWriter {

        @UserMessage("你是一位小说家。围绕主题「{{topic}}」写一段不超过 3 句话的短篇故事草稿，中文。")
        @Agent(name = "draftWriter", description = "根据主题创作故事草稿", outputKey = "draft")
        String writeDraft(@V("topic") String topic);
    }

    /** 润色：读取 draft，产出 polished。 */
    interface Editor {

        @UserMessage("请润色以下故事草稿，语言更精炼、更有画面感，保持 3 句话以内：\n{{draft}}")
        @Agent(name = "editor", description = "润色故事草稿", outputKey = "polished")
        String polish(@V("draft") String draft);
    }

    /** 评审：读取 polished，给出评分与改进意见。 */
    interface Reviewer {

        @UserMessage("请以严苛的文学编辑视角评审这段故事，给出 1~10 分和一条改进意见：\n{{polished}}")
        @Agent(name = "reviewer", description = "评审故事并打分", outputKey = "review")
        String review(@V("polished") String polished);
    }

    /** 翻译：用于并行编排演示。 */
    interface Translator {

        @UserMessage("把下面内容翻译成英文，只输出译文：\n{{draft}}")
        @Agent(name = "translator", description = "把故事草稿翻译成英文", outputKey = "translation")
        String translate(@V("draft") String draft);
    }

    /** 标题生成：用于并行编排演示。 */
    interface TitleGenerator {

        @UserMessage("为下面这个故事起 3 个有吸引力的中文标题，用顿号分隔：\n{{draft}}")
        @Agent(name = "titleGenerator", description = "为故事生成标题", outputKey = "titles")
        String titles(@V("draft") String draft);
    }

    /** 审核：用于条件编排演示。 */
    interface ComplianceChecker {

        @UserMessage("判断下面文本是否存在违规风险（涉政、色情、暴力、歧视）。只回答 SAFE 或 RISKY，并按「判定: 风险类型」格式给出：\n{{polished}}")
        @Agent(name = "complianceChecker", description = "内容合规检查", outputKey = "compliance")
        String check(@V("polished") String polished);
    }
}
