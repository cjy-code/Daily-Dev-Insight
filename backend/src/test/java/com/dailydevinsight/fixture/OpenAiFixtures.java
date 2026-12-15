package com.dailydevinsight.fixture;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;

/**
 * OpenAI Chat Completions / Images API 응답 JSON을 만드는 헬퍼입니다.
 */
public final class OpenAiFixtures {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private OpenAiFixtures() {
    }

    /** choices[0].message.content에 모델이 생성한 문자열을 넣은 응답 */
    public static String chatCompletion(String content) {
        return toJson(Map.of(
                "id", "chatcmpl-test",
                "object", "chat.completion",
                "choices", List.of(Map.of(
                        "index", 0,
                        "message", Map.of("role", "assistant", "content", content),
                        "finish_reason", "stop"
                ))
        ));
    }

    /** 모델 출력(JSON 객체)을 문자열로 담은 응답 */
    public static String chatCompletionWithJson(Map<String, Object> generatedJson) {
        return chatCompletion(toJson(generatedJson));
    }

    public static String emptyChoices() {
        return toJson(Map.of("id", "chatcmpl-test", "choices", List.of()));
    }

    public static String error(String code, String type, String message) {
        return toJson(Map.of("error", Map.of("code", code, "type", type, "message", message)));
    }

    public static String imageB64(String base64) {
        return toJson(Map.of("data", List.of(Map.of("b64_json", base64))));
    }

    public static String imageUrl(String url) {
        return toJson(Map.of("data", List.of(Map.of("url", url))));
    }

    public static String toJson(Object value) {
        try {
            return OBJECT_MAPPER.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
