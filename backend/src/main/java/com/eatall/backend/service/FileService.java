package com.eatall.backend.service;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.FileExceptionHandler;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.http.MediaType;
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
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Slf4j
@Service
public class FileService {

    @Value("${file.review-upload.path}")
    private String uploadPath;

    @Value("${file.review-upload.base-url}")
    private String baseUrl;

    @Value("${file.profile-upload.path}")
    private String profileUploadPath;

    @Value("${file.profile-upload.base-url}")
    private String profileBaseUrl;

    @Value("${file.review-upload.allowed-extensions}")
    private String allowedExtensions;

    @Value("${file.review-upload.max-file-size}")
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
        createUploadDirectory(uploadPath);
        createUploadDirectory(profileUploadPath);

        log.info("[FileService - init] - FileService 초기화 완료 - 리뷰 업로드 경로: {}, 프로필 업로드 경로: {}, 허용 확장자: {}",
                uploadPath, profileUploadPath, allowedExtensionList);

    }

    // 업로드 폴더 생성
    private void createUploadDirectory(String targetPath) {
        try {
            Path uploadDir = Paths.get(targetPath);
            if (!Files.exists(uploadDir)) {
                Files.createDirectories(uploadDir);
                log.info("[FileService - createUploadDirectory] - 업로드 폴더 생성: {}", targetPath);
            }
        } catch (IOException e) {
            log.error("[FileService - createUploadDirectory] - 업로드 폴더 생성 실패: {}", targetPath, e);
            throw new FileExceptionHandler(ErrorStatus.UPLOAD_FOLDER_CREATE_FAILED);
        }
    }

    // 단일 이미지 파일 저장
    public String saveImage(MultipartFile file) {
        return saveImage(file, uploadPath, baseUrl);
    }

    // 단일 프로필 이미지 파일 저장
    public String saveProfileImage(MultipartFile file) {
        return saveImage(file, profileUploadPath, profileBaseUrl);
    }

    /**
     * 지도 대표 사진 저장 (#197). 리뷰 사진과 같은 폴더·주소(file.review-upload.*)에 저장하고,
     * 운영에서 리뷰 사진과 구분할 수 있게 파일명 앞에 MAP_THUMBNAIL_FILE_PREFIX를 붙인다. 검사 규칙은 리뷰 사진과 같다.
     */
    public String saveMapThumbnail(MultipartFile file) {
        return saveImage(file, uploadPath, baseUrl, MAP_THUMBNAIL_FILE_PREFIX);
    }

    public static final String MAP_THUMBNAIL_FILE_PREFIX = "map_";

    /**
     * 공지 변화 그림 저장 (#214). 지도 사진과 같이 리뷰 사진 폴더·주소에 저장하고 파일명 앞에 NOTICE_IMAGE_FILE_PREFIX를 붙인다.
     * 검사 규칙(크기·확장자)은 리뷰 사진과 같다.
     */
    public String saveNoticeImage(MultipartFile file) {
        return saveImage(file, uploadPath, baseUrl, NOTICE_IMAGE_FILE_PREFIX);
    }

    public static final String NOTICE_IMAGE_FILE_PREFIX = "notice_";

    // saveImage가 만드는 이름: 접두어 + UUID + "." + 소문자 확장자 (슬래시·".." 없음)
    private static final Pattern NOTICE_IMAGE_FILE_NAME = Pattern.compile(
            Pattern.quote(NOTICE_IMAGE_FILE_PREFIX) + "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.[a-z0-9]{1,10}");

    /**
     * 이 서버가 올린 공지 그림 주소인지 본다 (#214): 리뷰 사진 base-url + "/" + notice_UUID.확장자 형식이고 그 파일이 저장소에 있어야 true.
     * 다른 사이트 주소, 리뷰·지도 사진 주소, 오타·경로 조작 주소는 false.
     */
    public boolean isStoredNoticeImageUrl(String url) {
        if (url == null || !url.startsWith(baseUrl + "/")) {
            return false;
        }
        String fileName = url.substring(baseUrl.length() + 1);
        if (!NOTICE_IMAGE_FILE_NAME.matcher(fileName).matches()) {
            return false;
        }
        Path uploadDir = Paths.get(uploadPath).toAbsolutePath().normalize();
        Path filePath = uploadDir.resolve(fileName).normalize();
        return filePath.startsWith(uploadDir) && Files.isRegularFile(filePath);
    }

    private String saveImage(MultipartFile file, String targetPath, String targetBaseUrl) {
        return saveImage(file, targetPath, targetBaseUrl, "");
    }

    private String saveImage(MultipartFile file, String targetPath, String targetBaseUrl, String fileNamePrefix) {
        validateFile(file);

        String fileName = fileNamePrefix + generateFileName(file.getOriginalFilename());
        String filePath = targetPath + File.separator + fileName;

        try {
            file.transferTo(new File(filePath));
            String webUrl = targetBaseUrl + "/" + fileName;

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

    // 파일 삭제
    public boolean deleteFile(String fileUrl) {
        return deleteFile(fileUrl, uploadPath);
    }

    public boolean deleteProfileImage(String fileUrl) {
        if (fileUrl == null || !fileUrl.startsWith(profileBaseUrl + "/")) {
            return false;
        }
        return deleteFile(fileUrl, profileUploadPath);
    }

    private boolean deleteFile(String fileUrl, String targetPath) {
        try {
            String fileName = fileUrl.substring(fileUrl.lastIndexOf("/") + 1);
            Path uploadDir = Paths.get(targetPath).toAbsolutePath().normalize();
            Path filePath = uploadDir.resolve(fileName).normalize();

            if (!filePath.startsWith(uploadDir)) {
                log.warn("[FileService - deleteFile] - 허용되지 않은 파일 경로: {}", fileUrl);
                return false;
            }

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

    // 파일 확장자 추출
    private String getFileExtension(String filename) {
        return filename.substring(filename.lastIndexOf(".") + 1);
    }

    /**
     * 이미지 파일 조회 (Resource 반환)
     */
    public Resource getImageResource(String filename) {
        return getImageResource(filename, uploadPath);
    }

    public Resource getProfileImageResource(String filename) {
        return getImageResource(filename, profileUploadPath);
    }

    public MediaType getMediaType(String filename) {
        String extension = getFileExtension(filename).toLowerCase();

        return switch (extension) {
            case "jpg", "jpeg" -> MediaType.IMAGE_JPEG;
            case "png" -> MediaType.IMAGE_PNG;
            case "gif" -> MediaType.IMAGE_GIF;
            case "webp" -> MediaType.parseMediaType("image/webp");
            default -> MediaType.APPLICATION_OCTET_STREAM;
        };
    }

    private Resource getImageResource(String filename, String targetPath) {
        try {
            Path uploadDir = Paths.get(targetPath).toAbsolutePath().normalize();
            Path filePath = uploadDir.resolve(filename).normalize();

            if (!filePath.startsWith(uploadDir)) {
                log.warn("[FileService - getImageResource] - 허용되지 않은 파일 경로: {}", filename);
                throw new FileExceptionHandler(ErrorStatus.INVALID_FILE_NAME);
            }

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
