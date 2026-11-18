package com.caissa.atlas.langchain4j.web;

import dev.langchain4j.data.image.Image;
import dev.langchain4j.model.image.ImageModel;
import dev.langchain4j.model.output.Response;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 教程章节 11：Image Models。
 *
 * <p>模型抽象：{@link ImageModel#generate(String)} 返回 {@code Response<Image>}，
 * 与文本模型是两套完全独立的接口，互不依赖。</p>
 *
 * <p>Image 的两种承载方式：</p>
 * <ul>
 *   <li>{@code url()}：模型返回可访问的公网 URL（有有效期，生产建议立刻转存）；</li>
 *   <li>{@code base64Data()}：内联 base64，无外链依赖，适合直接落盘。</li>
 * </ul>
 *
 * <p>本工程默认不启用图像模型（文本供应商通常不带图像能力），
 * 配置 {@code app.image.enabled=true} 并提供 OpenAI 兼容端点后即可使用。</p>
 *
 * <p>原文：https://docs.langchain4j.dev/tutorials/image-models</p>
 */
@RestController
@RequestMapping("/api/image-models")
public class Chapter11ImageModelsController {

    private final ObjectProvider<ImageModel> imageModelProvider;
    private final Path outputDir;

    public Chapter11ImageModelsController(ObjectProvider<ImageModel> imageModelProvider,
                                          @Value("${app.image.output-dir:./data/images}") String outputDir) {
        this.imageModelProvider = imageModelProvider;
        this.outputDir = Path.of(outputDir);
    }

    @PostMapping("/generate")
    public Map<String, Object> generate(@RequestBody ImageRequest request) {
        ImageModel imageModel = imageModelProvider.getIfAvailable();
        Map<String, Object> body = new LinkedHashMap<>();
        if (imageModel == null) {
            body.put("enabled", false);
            body.put("message", "未启用图像模型。请设置 app.image.enabled=true 并配置 app.image.base-url / api-key / model-name。");
            return body;
        }

        Response<Image> response = imageModel.generate(request.prompt());
        Image image = response.content();
        body.put("enabled", true);
        body.put("revisedPrompt", image.revisedPrompt());
        body.put("url", image.url() == null ? null : image.url().toString());
        if (image.base64Data() != null) {
            body.put("savedFile", saveToDisk(image));
        }
        body.put("tokenUsage", response.tokenUsage());
        return body;
    }

    private String saveToDisk(Image image) {
        try {
            Files.createDirectories(outputDir);
            // 不同供应商返回的 base64 可能带 data URI 前缀，先剥离
            String base64 = image.base64Data();
            int comma = base64.indexOf(',');
            if (base64.startsWith("data:") && comma > 0) {
                base64 = base64.substring(comma + 1);
            }
            byte[] bytes = Base64.getDecoder().decode(base64);
            Path file = outputDir.resolve("image-" + UUID.randomUUID().toString().substring(0, 8) + ".png");
            Files.write(file, bytes);
            return file.toAbsolutePath().toString();
        } catch (IOException | IllegalArgumentException e) {
            return "保存失败：" + e.getMessage();
        }
    }

    @GetMapping("/info")
    public Map<String, Object> info() {
        boolean enabled = imageModelProvider.getIfAvailable() != null;
        return Map.of(
                "chapter", "Image Models",
                "docs", "https://docs.langchain4j.dev/tutorials/image-models",
                "enabled", enabled,
                "endpoint", "POST /api/image-models/generate",
                "asis", List.of("ImageModel#generate(String)", "ImageModel#generate(String, int)", "ImageModel#edit(Image, String)"),
                "hint", "文本供应商（DeepSeek 等）无图像能力，需单独配置图像模型服务");
    }

    public record ImageRequest(String prompt) {
    }
}
