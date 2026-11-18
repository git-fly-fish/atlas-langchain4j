package com.caissa.atlas.langchain4j.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 统一异常处理。
 *
 * <p>示例工程默认不强制配置真实 API Key，因此各章节接口在缺少凭证/网络不可达时会抛出异常。
 * 这里统一包装成可读的 JSON，避免返回一坨栈信息。</p>
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> handle(Exception ex) {
        log.warn("接口执行失败: {}", ex.toString());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("success", false);
        body.put("error", ex.getClass().getSimpleName());
        body.put("message", ex.getMessage());
        body.put("hint", "多数章节需要真实模型调用。请先 export LLM_BASE_URL / LLM_API_KEY / LLM_MODEL_NAME；"
                + "本地向量化章节则不依赖 API Key。");
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(body);
    }
}
