package com.dailydevinsight.admin.service;

import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;

/**
 * @date 2026-12-09
 * @desc 크롤링 대상 URL이 외부 HTTP/HTTPS 주소인지 검증해 SSRF를 차단합니다.
 *       (2026-08-10 RssNewsCrawlerClient 내부 검증 로직을 별도 컴포넌트로 분리)
 */
@Component
public class CrawlUrlValidator {

    /**
     * @date 2026-08-10
     * @desc 입력 URL의 프로토콜과 호스트 IP가 외부 HTTP/HTTPS 주소인지 검증합니다.
     */
    public void validate(String sourceUrl) {
        if (sourceUrl == null || sourceUrl.isBlank()) {
            throw new IllegalArgumentException("소스 URL이 비어 있습니다.");
        }
        URI uri = URI.create(sourceUrl.trim());
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase();
        if (!"http".equals(scheme) && !"https".equals(scheme)) {
            throw new IllegalArgumentException("소스 URL은 http 또는 https만 허용됩니다.");
        }

        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("소스 URL의 호스트가 올바르지 않습니다.");
        }

        try {
            InetAddress[] addresses = InetAddress.getAllByName(host);
            for (InetAddress address : addresses) {
                if (isBlockedAddress(address)) {
                    throw new IllegalArgumentException(
                            "내부망 또는 예약된 주소로의 요청은 허용하지 않습니다: " + host
                    );
                }
            }
        } catch (UnknownHostException exception) {
            throw new IllegalArgumentException("소스 URL의 호스트를 확인할 수 없습니다: " + host, exception);
        }
    }

    /**
     * @date 2026-12-09
     * @desc 루프백/링크로컬/사설/와일드카드/멀티캐스트 주소를 차단 대상으로 판단합니다.
     */
    protected boolean isBlockedAddress(InetAddress address) {
        return address.isLoopbackAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isAnyLocalAddress()
                || address.isMulticastAddress();
    }
}
