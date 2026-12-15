package com.dailydevinsight.admin.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CrawlUrlValidatorTest {

    private final CrawlUrlValidator crawlUrlValidator = new CrawlUrlValidator();

    @Test
    @DisplayName("공개 IP의 http/https URL은 검증을 통과한다")
    void validate_allowsPublicAddress() {
        // when & then
        assertThatCode(() -> crawlUrlValidator.validate("https://8.8.8.8/rss")).doesNotThrowAnyException();
        assertThatCode(() -> crawlUrlValidator.validate("http://1.1.1.1/feed.xml")).doesNotThrowAnyException();
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {
            "http://127.0.0.1/rss",
            "http://169.254.169.254/latest/meta-data",
            "http://10.0.0.1/rss",
            "http://172.16.0.1/rss",
            "http://192.168.0.1/rss",
            "http://0.0.0.0/rss",
            "http://224.0.0.1/rss",
            "http://[::1]/rss"
    })
    @DisplayName("루프백·링크로컬·사설·와일드카드·멀티캐스트 주소는 SSRF 방지를 위해 거부한다")
    void validate_rejectsInternalAddress(String internalUrl) {
        // when & then
        assertThatThrownBy(() -> crawlUrlValidator.validate(internalUrl))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("내부망 또는 예약된 주소");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    @DisplayName("URL이 비어 있으면 예외가 발생한다")
    void validate_rejectsBlankUrl(String blankUrl) {
        // when & then
        assertThatThrownBy(() -> crawlUrlValidator.validate(blankUrl))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("소스 URL이 비어 있습니다.");
    }

    @ParameterizedTest
    @ValueSource(strings = {"ftp://8.8.8.8/rss", "file:///etc/passwd", "gopher://8.8.8.8/", "8.8.8.8/rss"})
    @DisplayName("http/https가 아닌 스킴은 거부한다")
    void validate_rejectsNonHttpScheme(String url) {
        // when & then
        assertThatThrownBy(() -> crawlUrlValidator.validate(url))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("소스 URL은 http 또는 https만 허용됩니다.");
    }

    @Test
    @DisplayName("호스트가 없는 URL은 거부한다")
    void validate_rejectsMissingHost() {
        // when & then
        assertThatThrownBy(() -> crawlUrlValidator.validate("http:///rss"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("소스 URL의 호스트가 올바르지 않습니다.");
    }
}
