package com.eatall.backend.config;

import com.eatall.backend.service.ReviewService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.util.unit.DataSize;

import static com.eatall.backend.config.UploadLimitSettings.MAX_FILE_SIZE;
import static com.eatall.backend.config.UploadLimitSettings.MAX_REQUEST_SIZE;
import static com.eatall.backend.config.UploadLimitSettings.MAX_SWALLOW_SIZE;
import static com.eatall.backend.config.UploadLimitSettings.REVIEW_FILE_SIZE;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * #186 운영 설정의 업로드 한도가 '리뷰 사진 최대 10장, 한 장 최대 10MB' 규칙과 맞는지 지킨다.
 * 한도를 바꾸면 이 테스트, ErrorStatus.UPLOAD_SIZE_EXCEEDED 메시지, API 문서 설명, 운영 nginx 한도를 함께 맞춘다.
 */
@DisplayName("업로드 한도 설정 (#186)")
class 업로드_한도_설정_테스트 {

    private static final DataSize 한_장_한도 = DataSize.ofMegabytes(10);
    // 사진 파일 말고 review JSON 파트·multipart 경계 등에 남겨 두는 여유
    private static final DataSize 요청_여유 = DataSize.ofMegabytes(1);

    @Test
    @DisplayName("파일당 multipart 한도는 10MB이고 FileService 검사 한도(FILE400-4)와 같다")
    void 파일당_한도는_10MB() {
        assertThat(UploadLimitSettings.size(MAX_FILE_SIZE)).isEqualTo(한_장_한도);
        assertThat(Long.parseLong(UploadLimitSettings.raw(REVIEW_FILE_SIZE))).isEqualTo(한_장_한도.toBytes());
    }

    @Test
    @DisplayName("요청 전체 multipart 한도는 리뷰 사진 최대 10장(각 10MB)과 review 파트를 함께 받을 수 있다")
    void 요청_한도는_사진_10장을_받는다() {
        DataSize request = UploadLimitSettings.size(MAX_REQUEST_SIZE);
        long 필요한_최소 = 한_장_한도.toBytes() * ReviewService.MAX_REVIEW_IMAGES + 요청_여유.toBytes();

        assertThat(request).isNotNull();
        assertThat(request.toBytes()).isGreaterThanOrEqualTo(필요한_최소);
    }

    @Test
    @DisplayName("Tomcat은 한도를 넘은 요청의 남은 본문을 nginx 여유분(10MB)보다 넉넉히 읽고 JSON 오류를 돌려준다")
    void 남은_본문_읽기_한도() {
        DataSize swallow = UploadLimitSettings.size(MAX_SWALLOW_SIZE);

        assertThat(swallow).isNotNull();
        assertThat(swallow.toBytes()).isGreaterThan(DataSize.ofMegabytes(10).toBytes());
    }
}
