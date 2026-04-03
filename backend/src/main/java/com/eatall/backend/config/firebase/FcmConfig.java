package com.eatall.backend.config.firebase;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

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

            Path path = Path.of(keyPath);
            if (!Files.exists(path)) {
                log.warn("FCM service account key file not found at: {}", keyPath);
                return;
            }

            try (InputStream serviceAccount = Files.newInputStream(path)) {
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
}