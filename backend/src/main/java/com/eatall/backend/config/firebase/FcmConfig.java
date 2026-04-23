package com.eatall.backend.config.firebase;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

@Slf4j
@Configuration
public class FcmConfig {
    @Value("${fcm.account-file}")
    private String keyPath;

    @PostConstruct
    public void initialize() {
        try {
            if (keyPath == null || keyPath.isBlank()) {
                log.warn("FCM service account key path is not configured. Skipping FCM initialization.");
                return;
            }

            try (InputStream serviceAccount = getServiceAccountInputStream()) {
                if (serviceAccount == null) {
                    return;
                }

                FirebaseOptions options = FirebaseOptions.builder()
                        .setCredentials(GoogleCredentials.fromStream(serviceAccount))
                        .build();

                if (FirebaseApp.getApps().isEmpty()) {
                    FirebaseApp.initializeApp(options);
                    log.info("FCM initialization successful.");
                }
            }
        } catch (Exception e) {
            log.error("FCM initialization failed", e);
        }
    }

    private InputStream getServiceAccountInputStream() throws Exception {
        if (keyPath.startsWith("classpath:")) {
            String resourcePath = keyPath.substring("classpath:".length());
            ClassPathResource resource = new ClassPathResource(resourcePath);
            if (!resource.exists()) {
                log.warn("FCM service account resource not found in classpath: {}", keyPath);
                return null;
            }
            return resource.getInputStream();
        }

        Path path = Path.of(keyPath);
        if (!Files.exists(path)) {
            log.warn("FCM service account key file not found at: {}", keyPath);
            return null;
        }
        return Files.newInputStream(path);
    }
}