package com.eatall.backend.service;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.AdminExceptionHandler;
import com.eatall.backend.config.jwt.JwtToken;
import com.eatall.backend.config.jwt.JwtTokenProvider;
import com.eatall.backend.converter.AdminConverter;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.web.dto.adminDto.AdminRequestDTO;
import com.eatall.backend.web.dto.adminDto.AdminResponseDTO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class AdminService {
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;

    public AdminResponseDTO.Login login(AdminRequestDTO.Login requestDto){
        User user = userRepository.findByNickname(requestDto.getAdminName())
                .orElseThrow(() -> {
                    log.warn("[AdminService - login] 로그인 실패: 존재하지 않는 관리자 adminName={}", requestDto.getAdminName());
                    return new AdminExceptionHandler(ErrorStatus.ADMIN_NOT_EXISTS);
                });

        if (!passwordEncoder.matches(requestDto.getPassword(), user.getPassword())) {
            log.warn("[AdminService - login] 로그인 실패 - adminName={}, 입력된 비밀번호={}, DB에 저장된 암호화 비밀번호={}",
                    requestDto.getAdminName(), requestDto.getPassword(), user.getPassword());
            throw new AdminExceptionHandler(ErrorStatus.ADMIN_INVALID_PASSWORD);
        }

        JwtToken jwtToken = jwtTokenProvider.generateToken(user.getId(), List.of(user.getRoleName().name()));

        log.info("[AdminService - login] 로그인 성공: adminName={}, adminId={}", requestDto.getAdminName(), user.getId());
        return AdminConverter.toLoginDTO(jwtToken);
    }
}
