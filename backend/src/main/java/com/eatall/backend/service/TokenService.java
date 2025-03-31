package com.eatall.backend.service;

import com.eatall.backend.config.redis.RedisKeyPrefix;
import com.eatall.backend.config.redis.RedisUtil;
import com.eatall.backend.crypto.RSAKeyManager;
import lombok.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
@RequiredArgsConstructor
public class TokenService {

    private final RSAKeyManager rsaKeyManager;
    private final RedisUtil redisUtil;

    public PublicKeyResponseDTO issuePublicKey() {
        KeyPair keyPair = rsaKeyManager.generateKeyPair();
        String publicKey = rsaKeyManager.getPublicKey(keyPair.getPublic());
        String privateKey = rsaKeyManager.getPrivateKey(keyPair.getPrivate());

        String sessionId = UUID.randomUUID().toString();

        String redisKey = RedisKeyPrefix.RSA_PRIVATE.with(sessionId);

        redisUtil.set(redisKey, privateKey, 2L, TimeUnit.MINUTES);

        return PublicKeyResponseDTO
                .builder()
                .publicKey(publicKey)
                .sessionId(sessionId)
                .build();
    }

    public PrivateKey getPrivateKey(String sessionId) throws GeneralSecurityException {
        String key = redisUtil.get("RSA:PRIVATE:" + sessionId);
        if (key == null){
            throw new IllegalArgumentException("Redis에 저장된 RSA 개인키가 존재하지 않거나, 세션 ID가 유효하지 않습니다.");
        }

        try{
            byte[] keyBytes = Base64.getDecoder().decode(key);
            PKCS8EncodedKeySpec spec = new PKCS8EncodedKeySpec(keyBytes);
            KeyFactory kf = KeyFactory.getInstance("RSA");

            log.info("RSA 개인키 복호화 성공 - 세션 ID [{}]", sessionId);
            return kf.generatePrivate(spec);
        }catch (Exception e){

            log.error("RSA 개인키 복호화 중 예외 발생 - 세션 ID [{}]", sessionId, e);
            throw new GeneralSecurityException("RSA 개인키 복호화에 실패했습니다.");
        }
    }

    public String decryptAESKey(String encryptedAESKey, PrivateKey privateKey) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("RSA");
        cipher.init(Cipher.DECRYPT_MODE, privateKey);
        byte[] decryptedKeyBytes = cipher.doFinal(Base64.getDecoder().decode(encryptedAESKey));
        return new String(decryptedKeyBytes, StandardCharsets.UTF_8);
    }

    public String decryptSocialAccessToken(String encryptedToken, String aesKey) throws GeneralSecurityException {
        SecretKeySpec keySpec = new SecretKeySpec(aesKey.getBytes(StandardCharsets.UTF_8), "AES");
        Cipher cipher = Cipher.getInstance("AES/ECB/PKCS5Padding");
        cipher.init(Cipher.DECRYPT_MODE, keySpec);
        byte[] decrypted = cipher.doFinal(Base64.getDecoder().decode(encryptedToken));
        return new String(decrypted, StandardCharsets.UTF_8);
    }

    @Getter
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    public static class PublicKeyResponseDTO {
        private String sessionId;
        private String publicKey;
    }
}
