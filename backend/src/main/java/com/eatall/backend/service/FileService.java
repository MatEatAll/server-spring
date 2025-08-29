package com.eatall.backend.service;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.FileExceptionHandler;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.IOException;
import java.net.MalformedURLException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@Service
public class FileService {

    @Value("${file.upload.path}")
    private String uploadPath;

    @Value("${file.upload.base-url}")
    private String baseUrl;

    @Value("${file.upload.allowed-extensions}")
    private String allowedExtensions;

    @Value("${file.upload.max-file-size}")
    private long maxFileSize;

    private List<String> allowedExtensionList;

    @PostConstruct
    public void init(){
        // 허용된 확장자 리스트 초기화
       allowedExtensionList = Arrays.stream(allowedExtensions.split(","))
                .map(String::trim)
                .map(String::toLowerCase)
                .collect(Collectors.toList());

        // 업로드 폴더 생성
        createUploadDirectory();

        log.info("[FileService - init] - FileService 초기화 완료 - 업로드 경로: {}, 허용 확장자: {}", uploadPath, allowedExtensionList);

    }

    // 업로드 폴더 생성
    private void createUploadDirectory() {
        try {
            Path uploadDir = Paths.get(uploadPath);
            if (!Files.exists(uploadDir)) {
                Files.createDirectories(uploadDir);
                log.info("[FileService - createUploadDirectory] - 업로드 폴더 생성: {}", uploadPath);
            }
        } catch (IOException e) {
            log.error("[FileService - createUploadDirectory] - 업로드 폴더 생성 실패: {}", uploadPath, e);
            throw new FileExceptionHandler(ErrorStatus.UPLOAD_FOLDER_CREATE_FAILED);
        }
    }

    // 단일 이미지 파일 저장
    public String saveImage(MultipartFile file) {
        validateFile(file);

        String fileName = generateFileName(file.getOriginalFilename());
        String filePath = uploadPath + File.separator + fileName;

        try {
            file.transferTo(new File(filePath));
            String webUrl = baseUrl + "/" + fileName;

            log.debug("[FileService - saveImage] - 파일 저장 완료 - 원본명: {}, 저장명: {}, URL: {}",
                    file.getOriginalFilename(), filePath, webUrl);

            return webUrl;
        } catch (IOException e) {
            log.error("[FileService - saveImage] - 파일 저장 실패 - 파일명: {}, 경로: {}", fileName, filePath, e);
            throw new FileExceptionHandler(ErrorStatus.FILE_SAVE_FAILED);
        }
    }

    // 여러 이미지 파일들 저장
    public List<String> saveImages(List<MultipartFile> files) {
        if (files == null || files.isEmpty()) {
            return List.of();
        }

        return files.stream()
                .filter(file -> !file.isEmpty())
                .map(this::saveImage)
                .collect(Collectors.toList());
    }

    // 파일 검증
    private void validateFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new FileExceptionHandler(ErrorStatus.EMPTY_FILE);
        }

        // 파일 크기 검증
        if (file.getSize() > maxFileSize) {
            throw new FileExceptionHandler(ErrorStatus.TOO_BIG_FILE);
        }

        // 파일 확장자 검증
        String originalFilename = file.getOriginalFilename();
        if (originalFilename == null || !originalFilename.contains(".")) {
            throw new FileExceptionHandler(ErrorStatus.INVALID_FILE_NAME);
        }

        String extentsion = getFileExtension(originalFilename);
        if (!allowedExtensionList.contains(extentsion)) {
            throw new FileExceptionHandler(ErrorStatus.INVALID_FILE_EXTENSION);
        }

        log.debug("[FileService - validateFile] - 파일 검증 통과 - 파일명: {}, 크기: {} bytes, 확장자: {}",
                originalFilename, file.getSize(), extentsion);
    }

    // 고유한 파일명 생성
    private String generateFileName(String originalFilename) {
        String extenstion = getFileExtension(originalFilename);
        return UUID.randomUUID().toString() + "." + extenstion.toLowerCase();
    }

    // 파일 확장자 추출
    private String getFileExtension(String filename) {
        return filename.substring(filename.lastIndexOf(".") + 1);
    }

    // 파일 삭제
    public boolean deleteFile(String fileUrl) {
        try {
            String fileName = fileUrl.substring(fileUrl.lastIndexOf("/") + 1);
            Path filePath = Paths.get(uploadPath, fileName);

            boolean deleted = Files.deleteIfExists(filePath);

            if (deleted) {
                log.debug("[FileService - deleteFile] - 파일 삭제 완료: {}", fileName);
            } else {
                log.warn("[FileService - deleteFile] - 파일이 존재하지 않음: {}", fileName);
            }
            return deleted;
        } catch (Exception e) {
            log.error("[FileService - deleteFile] - 파일 삭제 실패: {}", fileUrl, e);
            return false;
        }
    }

    // 파일 존재 여부 확인
    public boolean fileExists(String fileUrl) {
        try {
            String fileName = fileUrl.substring(fileUrl.lastIndexOf("/") + 1);
            Path filePath = Paths.get(uploadPath, fileName);
            return Files.exists(filePath);
        } catch (Exception e) {
            log.error("[FileService - deleteFile] - 파일 존재 확인 실패: {}", fileUrl, e);
            return false;
        }
    }

    /**
     * 이미지 파일 조회 (Resource 반환)
     */
    public Resource getImageResource(String filename) {
        try {
            Path filePath = Paths.get(uploadPath).resolve(filename).normalize();
            Resource resource = new UrlResource(filePath.toUri());

            if (resource.exists() && resource.isReadable()) {
                log.debug("[FileService - getImageResource] - 이미지 조회 성공: {}", filename);
                return resource;
            } else {
                log.warn("[FileService - getImageResource] - 이미지 파일을 찾을 수 없음: {}", filename);
                throw new FileExceptionHandler(ErrorStatus.FILE_NOT_FOUND);
            }
        } catch (MalformedURLException e) {
            log.error("[FileService - getImageResource] - 잘못된 파일 경로: {}", filename, e);
            throw new FileExceptionHandler(ErrorStatus.INVALID_FILE_NAME);
        } catch (Exception e) {
            log.error("[FileService - getImageResource] - 이미지 조회 중 오류 발생: {}", filename, e);
            throw new FileExceptionHandler(ErrorStatus.FILE_ACCESS_FAILED);
        }
    }
}