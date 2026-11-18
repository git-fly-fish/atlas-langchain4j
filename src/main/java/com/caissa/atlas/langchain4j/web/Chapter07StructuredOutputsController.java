package com.caissa.atlas.langchain4j.web;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.request.ChatRequestParameters;
import dev.langchain4j.model.chat.request.ResponseFormat;
import dev.langchain4j.model.chat.request.json.JsonArraySchema;
import dev.langchain4j.model.chat.request.json.JsonSchema;
import dev.langchain4j.model.chat.request.json.JsonIntegerSchema;
import dev.langchain4j.model.chat.request.json.JsonObjectSchema;
import dev.langchain4j.model.chat.request.json.JsonStringSchema;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 教程章节 7：Structured Outputs（结构化输出）。
 *
 * <p>两条路线：</p>
 * <ol>
 *   <li><b>低层</b>：手写 JsonSchema → 塞进 {@code ResponseFormat} → 自己反序列化。
 *       控制力最强，适合 schema 动态生成的场景；</li>
 *   <li><b>AI Service</b>：方法返回 POJO / List&lt;POJO&gt; / enum，LangChain4j 自动生成 schema 并反序列化。
 *       工程里优先用这条。</li>
 * </ol>
 *
 * <p>已知限制（需实际模型能力配合）：schema 的 strict 约束是否被上游真正执行取决于服务商实现，
 * DeepSeek 等 OpenAI 兼容服务对 {@code json_schema} 的支持程度不一，必要时退化为 {@code ResponseFormat.JSON}。</p>
 *
 * <p>原文：https://docs.langchain4j.dev/tutorials/structured-outputs</p>
 */
@RestController
@RequestMapping("/api/structured-outputs")
public class Chapter07StructuredOutputsController {

    private final ChatModel chatModel;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final ExtractionAssistant extractionAssistant;

    public Chapter07StructuredOutputsController(ChatModel chatModel) {
        this.chatModel = chatModel;
        this.extractionAssistant = AiServices.builder(ExtractionAssistant.class)
                .chatModel(chatModel)
                .build();
    }

    /** 高层：返回 POJO 自动反序列化。 */
    public interface ExtractionAssistant {

        @SystemMessage("你是信息抽取器，只输出符合要求的结构化数据，不要额外解释。")
        Person extractPerson(@UserMessage String text);

        @SystemMessage("你是信息抽取器，从文本中抽取出所有人物，返回 JSON 数组。")
        List<Person> extractPersons(@UserMessage String text);

        @SystemMessage("你是情感分析器，判断文本情感倾向。")
        Sentiment analyzeSentiment(@UserMessage String text);
    }

    /** 低层：手写 schema，完全掌控字段与约束。 */
    @PostMapping("/low-level")
    public Map<String, Object> lowLevel(@RequestBody TextRequest request) throws Exception {
        JsonObjectSchema personSchema = JsonObjectSchema.builder()
                .description("从文本中抽取的人物信息")
                .addProperty("name", JsonStringSchema.builder().description("姓名").build())
                .addProperty("age", JsonIntegerSchema.builder().description("年龄，未知填 -1").build())
                .addProperty("city", JsonStringSchema.builder().description("所在城市，未知填空字符串").build())
                .addProperty("skills", JsonArraySchema.builder()
                        .description("技能列表")
                        .items(JsonStringSchema.builder().description("技能名").build())
                        .build())
                .required("name", "age", "city", "skills")
                .build();

        ChatRequest chatRequest = ChatRequest.builder()
                .messages(dev.langchain4j.data.message.SystemMessage.from("你是信息抽取器，只输出 JSON。"),
                        dev.langchain4j.data.message.UserMessage.from(request.text()))
                .parameters(ChatRequestParameters.builder()
                        .responseFormat(ResponseFormat.builder()
                                .type(dev.langchain4j.model.chat.request.ResponseFormatType.JSON)
                                .jsonSchema(JsonSchema.builder()
                                        .name("Person")
                                        .rootElement(personSchema)
                                        .build())
                                .build())
                        .build())
                .build();

        ChatResponse response = chatModel.chat(chatRequest);
        String raw = response.aiMessage().text();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("rawJson", raw);
        body.put("parsed", objectMapper.readValue(raw, new TypeReference<Map<String, Object>>() {
        }));
        return body;
    }

    /** 高层：返回 POJO。 */
    @PostMapping("/pojo")
    public Map<String, Object> pojo(@RequestBody TextRequest request) {
        Person person = extractionAssistant.extractPerson(request.text());
        return Map.of("result", person);
    }

    /** 高层：返回 List&lt;POJO&gt;。 */
    @PostMapping("/list")
    public Map<String, Object> list(@RequestBody TextRequest request) {
        List<Person> persons = extractionAssistant.extractPersons(request.text());
        return Map.of("count", persons.size(), "result", persons);
    }

    /** 高层：返回带 enum 字段的 POJO。 */
    @PostMapping("/enum")
    public Map<String, Object> enumType(@RequestBody TextRequest request) {
        Sentiment sentiment = extractionAssistant.analyzeSentiment(request.text());
        return Map.of("result", sentiment);
    }

    @GetMapping("/info")
    public Map<String, Object> info() {
        return Map.of(
                "chapter", "Structured Outputs",
                "docs", "https://docs.langchain4j.dev/tutorials/structured-outputs",
                "endpoints", List.of("POST /api/structured-outputs/low-level",
                        "POST /api/structured-outputs/pojo",
                        "POST /api/structured-outputs/list",
                        "POST /api/structured-outputs/enum"),
                "schemaTypes", List.of("JsonObjectSchema", "JsonArraySchema", "JsonStringSchema",
                        "JsonIntegerSchema", "JsonNumberSchema", "JsonBooleanSchema", "JsonEnumSchema", "JsonAnyOfSchema"));
    }

    public record TextRequest(String text) {
    }

    public record Person(String name, Integer age, String city, List<String> skills) {
    }

    public record Sentiment(SentimentLabel label, Double confidence, String reason) {
    }

    public enum SentimentLabel {
        POSITIVE, NEUTRAL, NEGATIVE
    }
}
