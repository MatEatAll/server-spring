package com.eatall.backend.service;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.UserExceptionHandler;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.entity.UserTermsAgreement;
import com.eatall.backend.domain.enums.TermsType;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.repository.UserTermsAgreementRepository;
import com.eatall.backend.web.dto.termsdto.TermsAgreementRequestDTO;
import com.eatall.backend.web.dto.termsdto.TermsAgreementResponseDTO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Objects;

/**
 * 약관 동의 저장·조회 (#204, 안 T2). 가입·로그인 흐름과 따로 있으며, 동의가 없어도 다른 API를 막지 않는다
 * (구버전 앱은 이 API를 부르지 않는다). 약관 글은 서버에 두지 않고 판 문자열과 서버 시각만 저장한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TermsAgreementService {

    // 종류별 '가장 최근' 기준: 동의 시각 → 행 번호(같은 요청에서 같은 종류의 다른 판은 뒤에 저장된 것)
    private static final Comparator<UserTermsAgreement> LATEST_ORDER = Comparator
            .comparing(UserTermsAgreement::getAgreedAt)
            .thenComparing(UserTermsAgreement::getId, Comparator.nullsLast(Comparator.naturalOrder()));

    private final UserTermsAgreementRepository termsAgreementRepository;
    private final UserRepository userRepository;

    /**
     * 동의를 저장한다. 같은 (종류, 판)이 이미 있으면 새 행 없이 처음 시각을 유지하고, 판이 다르면 새 행을 더한다.
     * 종류가 하나라도 틀리면 아무것도 저장하지 않고 TERMS400-1.
     */
    @Transactional
    public TermsAgreementResponseDTO.Agreements agree(Long userId, TermsAgreementRequestDTO.Agree request) {
        User user = findUser(userId);

        // 저장 전에 모두 검사한다(일부만 저장되지 않게)
        List<Parsed> parsed = request.getAgreements().stream()
                .map(item -> new Parsed(
                        TermsType.from(item.getType())
                                .orElseThrow(() -> new UserExceptionHandler(ErrorStatus.TERMS_TYPE_INVALID)),
                        item.getVersion().strip()))
                .distinct()
                .toList();

        List<UserTermsAgreement> rows = new ArrayList<>(termsAgreementRepository.findAllByUserId(userId));
        LocalDateTime now = LocalDateTime.now();
        int saved = 0;
        for (Parsed agreement : parsed) {
            boolean exists = rows.stream().anyMatch(row -> row.getTermsType() == agreement.type()
                    && Objects.equals(row.getVersion(), agreement.version()));
            if (exists) {
                continue;
            }
            UserTermsAgreement row = termsAgreementRepository.save(UserTermsAgreement.builder()
                    .user(user)
                    .termsType(agreement.type())
                    .version(agreement.version())
                    .agreedAt(now)
                    .build());
            rows.add(row);
            saved++;
        }
        log.info("[TermsAgreementService - agree] userId: {}, 받은 동의 {}건, 새로 저장 {}건", userId, parsed.size(), saved);

        return toLatest(rows);
    }

    @Transactional(readOnly = true)
    public TermsAgreementResponseDTO.Agreements getMyAgreements(Long userId) {
        findUser(userId);
        return toLatest(termsAgreementRepository.findAllByUserId(userId));
    }

    private User findUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new UserExceptionHandler(ErrorStatus.USER_NOT_EXISTS));
    }

    private static TermsAgreementResponseDTO.Agreements toLatest(List<UserTermsAgreement> rows) {
        EnumMap<TermsType, UserTermsAgreement> latest = new EnumMap<>(TermsType.class);
        for (UserTermsAgreement row : rows) {
            latest.merge(row.getTermsType(), row, (a, b) -> LATEST_ORDER.compare(a, b) >= 0 ? a : b);
        }
        // EnumMap은 enum 선언 순서로 돈다 → 응답 순서가 늘 같다
        List<TermsAgreementResponseDTO.Agreement> agreements = latest.values().stream()
                .map(row -> TermsAgreementResponseDTO.Agreement.builder()
                        .type(row.getTermsType())
                        .version(row.getVersion())
                        .agreedAt(row.getAgreedAt())
                        .build())
                .toList();
        return TermsAgreementResponseDTO.Agreements.builder().agreements(agreements).build();
    }

    private record Parsed(TermsType type, String version) {
    }
}
