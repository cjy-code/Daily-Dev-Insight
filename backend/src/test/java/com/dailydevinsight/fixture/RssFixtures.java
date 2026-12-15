package com.dailydevinsight.fixture;

import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * RSS XML / 기사 상세 HTML 테스트 데이터를 만드는 헬퍼입니다.
 */
public final class RssFixtures {

    private RssFixtures() {
    }

    public static String rss(String... itemXmls) {
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0" xmlns:media="http://search.yahoo.com/mrss/">
                    <channel>
                        <title>Test Feed</title>
                        %s
                    </channel>
                </rss>
                """.formatted(Arrays.stream(itemXmls).collect(Collectors.joining("\n")));
    }

    public static String item(String title, String link, String description) {
        return "<item><title>%s</title><link>%s</link><description><![CDATA[%s]]></description></item>"
                .formatted(title, link, description);
    }

    public static String itemWithMediaImage(String title, String link, String description, String imageUrl) {
        return ("<item><title>%s</title><link>%s</link><description><![CDATA[%s]]></description>"
                + "<media:content url=\"%s\" medium=\"image\"/></item>")
                .formatted(title, link, description, imageUrl);
    }

    public static String articleHtml(String ogTitle, String metaDescription, String ogImage, String articleBody) {
        return """
                <html>
                <head>
                    <title>fallback title</title>
                    <meta property="og:title" content="%s">
                    <meta name="description" content="%s">
                    <meta property="og:image" content="%s">
                </head>
                <body><nav>menu</nav><article>%s</article></body>
                </html>
                """.formatted(ogTitle, metaDescription, ogImage, articleBody);
    }
}
