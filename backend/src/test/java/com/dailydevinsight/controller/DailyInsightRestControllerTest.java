package com.dailydevinsight.controller;

import com.dailydevinsight.config.SecurityConfig;
import com.dailydevinsight.dto.DailyInsightResponseDTO;
import com.dailydevinsight.service.DailyInsightService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(DailyInsightRestController.class)
@Import(SecurityConfig.class)
@WithMockUser
class DailyInsightRestControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private DailyInsightService dailyInsightService;

    @MockBean
    private UserDetailsService userDetailsService;

    /**
     * @date 2026-04-22
     * @desc 미래 date 파라미터 요청 시 오늘 날짜로 보정하여 서비스에 전달하는지 검증합니다.
     */
    @Test
    @DisplayName("미래 date 파라미터 요청 시 오늘 날짜로 보정하여 서비스에 전달한다")
    void getInsights_ShouldClampFutureDateToToday() throws Exception {
        DailyInsightResponseDTO response = DailyInsightResponseDTO.builder()
                .date(LocalDate.now())
                .dailyKnowledgeList(Collections.emptyList())
                .techNewsList(Collections.emptyList())
                .top10List(Collections.emptyList())
                .top5List(Collections.emptyList())
                .newsList(List.of())
                .build();
        given(dailyInsightService.getInsightsByDate(any(LocalDate.class))).willReturn(response);

        LocalDate today = LocalDate.now();
        LocalDate futureDate = today.plusDays(4);

        mockMvc.perform(get("/api/insights")
                        .param("date", futureDate.toString()))
                .andExpect(status().isOk());

        ArgumentCaptor<LocalDate> targetDateCaptor = ArgumentCaptor.forClass(LocalDate.class);
        verify(dailyInsightService).getInsightsByDate(targetDateCaptor.capture());
        org.junit.jupiter.api.Assertions.assertEquals(today, targetDateCaptor.getValue());
    }

    @Test
    @DisplayName("date 파라미터가 없으면 오늘 날짜로 조회한다")
    void getInsights_withoutDate_usesToday() throws Exception {
        // given
        given(dailyInsightService.getInsightsByDate(any(LocalDate.class))).willReturn(emptyResponse());

        // when
        mockMvc.perform(get("/api/insights"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));

        // then
        verify(dailyInsightService).getInsightsByDate(LocalDate.now());
    }

    @Test
    @DisplayName("과거 날짜는 보정 없이 그대로 서비스에 전달한다")
    void getInsights_pastDate_isPassedThrough() throws Exception {
        // given
        LocalDate pastDate = LocalDate.of(2026, 1, 15);
        given(dailyInsightService.getInsightsByDate(pastDate)).willReturn(emptyResponse());

        // when & then
        mockMvc.perform(get("/api/insights").param("date", "2026-01-15"))
                .andExpect(status().isOk());
        verify(dailyInsightService).getInsightsByDate(pastDate);
    }

    @ParameterizedTest(name = "[{index}] date={0} → 400")
    @ValueSource(strings = {"2026/01/15", "20260115", "2026-13-01", "2026-02-30", "yesterday"})
    @DisplayName("ISO 형식(yyyy-MM-dd)이 아니거나 존재하지 않는 날짜면 400으로 응답하고 서비스를 호출하지 않는다")
    void getInsights_invalidDate_isBadRequest(String invalidDate) throws Exception {
        mockMvc.perform(get("/api/insights").param("date", invalidDate))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(dailyInsightService);
    }

    private DailyInsightResponseDTO emptyResponse() {
        return DailyInsightResponseDTO.builder()
                .date(LocalDate.now())
                .dailyKnowledgeList(Collections.emptyList())
                .techNewsList(Collections.emptyList())
                .top10List(Collections.emptyList())
                .top5List(Collections.emptyList())
                .newsList(List.of())
                .build();
    }
}
