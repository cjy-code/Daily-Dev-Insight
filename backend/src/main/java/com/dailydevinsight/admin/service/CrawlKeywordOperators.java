package com.dailydevinsight.admin.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * @date 2026-12-09
 * @desc 포함 키워드별 AND/OR 연산자 입력값을 정리합니다.
 *       연산자는 키워드 순서와 1:1로 대응하므로 키워드 목록과 달리 중복을 제거하면 안 됩니다.
 *       (기존에는 distinct가 적용되어 "A AND B AND C"가 "A OR B OR C"로 평가되던 버그가 있었음)
 */
final class CrawlKeywordOperators {

    private CrawlKeywordOperators() {
    }

    /**
     * @date 2026-12-09
     * @desc 빈 값을 제거하고 앞뒤 공백 제거 후 대문자로 바꾼 가변 목록을 반환합니다. 순서와 중복은 유지합니다.
     */
    static List<String> normalizeTokens(List<String> operators) {
        List<String> normalizedOperators = new ArrayList<>();
        if (operators == null) {
            return normalizedOperators;
        }
        for (String operator : operators) {
            if (operator != null && !operator.isBlank()) {
                normalizedOperators.add(operator.trim().toUpperCase(Locale.ROOT));
            }
        }
        return normalizedOperators;
    }
}
