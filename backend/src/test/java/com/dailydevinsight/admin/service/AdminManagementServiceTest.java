package com.dailydevinsight.admin.service;

import com.dailydevinsight.admin.repository.GenerationHistoryRepository;
import com.dailydevinsight.entity.DailyKnowledge;
import com.dailydevinsight.repository.DailyKnowledgeRepository;
import com.dailydevinsight.repository.InsightBookmarkRepository;
import com.dailydevinsight.repository.TechNewsRepository;
import com.dailydevinsight.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AdminManagementServiceTest {

    @TempDir
    Path tempDirectory;

    private DailyKnowledgeRepository dailyKnowledgeRepository;
    private TechNewsRepository techNewsRepository;
    private UserRepository userRepository;
    private GenerationHistoryRepository generationHistoryRepository;
    private InsightBookmarkRepository insightBookmarkRepository;
    private AdminManagementService adminManagementService;

    @BeforeEach
    void setUp() {
        dailyKnowledgeRepository = mock(DailyKnowledgeRepository.class);
        techNewsRepository = mock(TechNewsRepository.class);
        userRepository = mock(UserRepository.class);
        generationHistoryRepository = mock(GenerationHistoryRepository.class);
        insightBookmarkRepository = mock(InsightBookmarkRepository.class);

        adminManagementService = new AdminManagementService(
                dailyKnowledgeRepository,
                techNewsRepository,
                userRepository,
                generationHistoryRepository,
                insightBookmarkRepository
        );
        ReflectionTestUtils.setField(
                adminManagementService,
                "thumbnailUploadDirectory",
                tempDirectory.resolve("uploads").toString()
        );
    }

    /**
     * @date 2026-04-22
     * @desc 일일 지식 썸네일 업로드 시 공개 경로가 저장되는지 검증합니다.
     */
    @Test
    @DisplayName("일일 지식 썸네일 업로드 시 공개 경로가 저장된다")
    void updateKnowledgeThumbnail_ShouldSavePublicPath() {
        DailyKnowledge originalPost = createKnowledge(24L, "/uploads/knowledge/20260421/old.png");
        when(dailyKnowledgeRepository.findById(24L)).thenReturn(Optional.of(originalPost));

        MockMultipartFile thumbnailFile = new MockMultipartFile(
                "thumbnailFile",
                "new.png",
                "image/png",
                "new-image-content".getBytes()
        );

        adminManagementService.updateKnowledgeThumbnail(24L, thumbnailFile);

        ArgumentCaptor<DailyKnowledge> captor = ArgumentCaptor.forClass(DailyKnowledge.class);
        verify(dailyKnowledgeRepository).save(captor.capture());
        String storedPath = captor.getValue().getAttachmentImagePath();
        assertTrue(storedPath.startsWith("/uploads/knowledge/"));
        assertTrue(storedPath.endsWith(".png"));
    }

    /**
     * @date 2026-04-22
     * @desc 허용되지 않은 확장자 업로드 요청을 차단하는지 검증합니다.
     */
    @Test
    @DisplayName("허용되지 않은 확장자 업로드 요청을 차단한다")
    void updateKnowledgeThumbnail_ShouldRejectInvalidExtension() {
        DailyKnowledge originalPost = createKnowledge(24L, null);
        when(dailyKnowledgeRepository.findById(24L)).thenReturn(Optional.of(originalPost));

        MockMultipartFile thumbnailFile = new MockMultipartFile(
                "thumbnailFile",
                "bad.txt",
                "text/plain",
                "bad-content".getBytes()
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> adminManagementService.updateKnowledgeThumbnail(24L, thumbnailFile)
        );
    }

    /**
     * @date 2026-04-22
     * @desc 썸네일 삭제 시 DB null 처리와 파일 삭제 시도 로직이 동작하는지 검증합니다.
     */
    @Test
    @DisplayName("썸네일 삭제 시 DB null 처리와 파일 삭제 시도 로직이 동작한다")
    void deleteKnowledgeThumbnail_ShouldDeleteFileAndSaveNullPath() throws Exception {
        Path uploadRoot = tempDirectory.resolve("uploads");
        Path existingFile = uploadRoot.resolve("knowledge/20260422/existing.png");
        Files.createDirectories(existingFile.getParent());
        Files.writeString(existingFile, "existing");

        DailyKnowledge originalPost = createKnowledge(24L, "/uploads/knowledge/20260422/existing.png");
        when(dailyKnowledgeRepository.findById(24L)).thenReturn(Optional.of(originalPost));

        assertDoesNotThrow(() -> adminManagementService.deleteKnowledgeThumbnail(24L));

        ArgumentCaptor<DailyKnowledge> captor = ArgumentCaptor.forClass(DailyKnowledge.class);
        verify(dailyKnowledgeRepository).save(captor.capture());
        assertTrue(captor.getValue().getAttachmentImagePath() == null);
        assertTrue(Files.notExists(existingFile));
    }

    /**
     * @date 2026-08-12
     * @desc 일일 지식 삭제 시 참조 중인 생성 이력의 참조가 먼저 해제되는지 검증합니다.
     */
    @Test
    @DisplayName("일일 지식 삭제 시 참조 중인 생성 이력의 참조가 먼저 해제된다")
    void deleteKnowledgePost_ShouldClearGenerationHistoryReferenceBeforeDelete() {
        when(dailyKnowledgeRepository.existsById(24L)).thenReturn(true);

        adminManagementService.deleteKnowledgePost(24L);

        verify(generationHistoryRepository).clearCreatedKnowledgeId(24L);
        verify(dailyKnowledgeRepository).deleteById(24L);
    }

    /**
     * @date 2026-08-12
     * @desc 존재하지 않는 게시물 삭제 요청 시 예외가 발생하고 이력 참조 해제는 시도하지 않는지 검증합니다.
     */
    @Test
    @DisplayName("존재하지 않는 게시물 삭제 요청 시 예외가 발생하고 이력 참조 해제는 시도하지 않는다")
    void deleteKnowledgePost_ShouldThrowWhenPostNotFound() {
        when(dailyKnowledgeRepository.existsById(99L)).thenReturn(false);

        assertThrows(
                IllegalArgumentException.class,
                () -> adminManagementService.deleteKnowledgePost(99L)
        );

        verify(generationHistoryRepository, org.mockito.Mockito.never()).clearCreatedKnowledgeId(org.mockito.ArgumentMatchers.any());
    }

    /**
     * @date 2026-04-22
     * @desc 테스트용 일일 지식 엔티티를 생성합니다.
     */
    private DailyKnowledge createKnowledge(Long id, String attachmentImagePath) {
        return DailyKnowledge.builder()
                .id(id)
                .knowledgeDate(LocalDate.of(2026, 4, 22))
                .category("Backend")
                .title("테스트")
                .attachmentImagePath(attachmentImagePath)
                .summary("요약")
                .detail("상세")
                .viewCount(0L)
                .createdAt(LocalDateTime.now())
                .build();
    }

    @Test
    @DisplayName("회원 권한 변경 시 ADMIN_VIEWER는 허용하고 알 수 없는 권한은 거부한다")
    void updateUser_ShouldAcceptViewerRoleAndRejectUnknownRole() {
        com.dailydevinsight.entity.User user = com.dailydevinsight.entity.User.builder().id(1L).userId("viewer").build();
        when(userRepository.findById(1L)).thenReturn(java.util.Optional.of(user));

        adminManagementService.updateUser(1L, "admin_viewer", "ACTIVE");

        verify(userRepository).save(org.mockito.ArgumentMatchers.argThat(saved -> "ADMIN_VIEWER".equals(saved.getRole())));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> adminManagementService.updateUser(1L, "SUPER", "ACTIVE"));
    }

    @Test
    @DisplayName("D15: 회원 권한 변경 시 DEMO(대소문자 무관)를 허용한다")
    void updateUser_ShouldAcceptDemoRole() {
        com.dailydevinsight.entity.User user = com.dailydevinsight.entity.User.builder().id(2L).userId("demo").build();
        when(userRepository.findById(2L)).thenReturn(java.util.Optional.of(user));

        adminManagementService.updateUser(2L, "demo", "ACTIVE");

        verify(userRepository).save(org.mockito.ArgumentMatchers.argThat(saved -> "DEMO".equals(saved.getRole())));
    }
}
