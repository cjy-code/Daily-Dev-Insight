package com.dailydevinsight.admin.service;

import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestTemplate;

import java.net.http.HttpClient;
import java.time.Duration;

/**
 * @date 2026-12-09
 * @desc OpenAI 호출용 RestTemplate을 연결/읽기 타임아웃과 함께 생성합니다.
 *       - 타임아웃이 없으면 OpenAI가 응답하지 않을 때 호출 스레드(스케줄러 포함)가 계속 멈춰 있게 됩니다.
 *       - 기본 HttpURLConnection은 스트리밍 모드에서 401 응답 본문을 버려 invalid_api_key 같은 오류 코드를
 *         읽을 수 없으므로 java.net.http.HttpClient 기반 팩토리를 사용합니다.
 */
final class OpenAiRestTemplates {

    private OpenAiRestTemplates() {
    }

    static RestTemplate withTimeouts(Duration connectTimeout, Duration readTimeout) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(requirePositive(connectTimeout))
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(requirePositive(readTimeout));
        return new RestTemplate(requestFactory);
    }

    private static Duration requirePositive(Duration timeout) {
        if (timeout == null || timeout.isZero() || timeout.isNegative()) {
            throw new IllegalArgumentException("OpenAI 타임아웃은 0보다 커야 합니다: " + timeout);
        }
        return timeout;
    }
}
