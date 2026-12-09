package com.dailydevinsight.fixture;

import com.dailydevinsight.entity.DailyKnowledge;
import com.dailydevinsight.entity.InsightBookmark;
import com.dailydevinsight.entity.InsightLike;
import com.dailydevinsight.entity.TechNews;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 인사이트 콘텐츠(개발 지식, 기술 뉴스)와 사용자 반응(북마크, 좋아요) 테스트 데이터입니다.
 */
public final class ContentFixtures {

    private ContentFixtures() {
    }

    public static DailyKnowledge knowledge(Long id, LocalDate date, String title, long viewCount) {
        return DailyKnowledge.builder()
                .id(id)
                .knowledgeDate(date)
                .category("Backend")
                .title(title)
                .summary(title + " 요약")
                .detail("## " + title)
                .attachmentImagePath("/uploads/knowledge/" + id + ".png")
                .viewCount(viewCount)
                .createdAt(date.atTime(9, 0))
                .build();
    }

    public static TechNews news(Long id, LocalDate date, String title, String url, long viewCount) {
        return TechNews.builder()
                .id(id)
                .newsDate(date)
                .source("TestSource")
                .title(title)
                .url(url)
                .summary(title + " 요약")
                .attachmentImagePath("/uploads/news/" + id + ".png")
                .viewCount(viewCount)
                .createdAt(date.atTime(9, 0))
                .build();
    }

    public static InsightBookmark bookmark(String contentType, Long contentId, Long userId, LocalDateTime createdAt) {
        return InsightBookmark.builder()
                .contentType(contentType)
                .contentId(contentId)
                .userId(userId)
                .createdAt(createdAt)
                .build();
    }

    public static InsightLike like(String contentType, Long contentId, Long userId, LocalDateTime createdAt) {
        return InsightLike.builder()
                .contentType(contentType)
                .contentId(contentId)
                .userId(userId)
                .createdAt(createdAt)
                .build();
    }
}
