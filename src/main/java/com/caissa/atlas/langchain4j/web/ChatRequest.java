package com.caissa.atlas.langchain4j.web;

/**
 * 对话请求体。
 *
 * @param message 用户消息，不能为空
 */
public record ChatRequest(String message) {
}
