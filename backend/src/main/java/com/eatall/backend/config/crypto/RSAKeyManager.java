package com.eatall.backend.config.crypto;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.CryptoExceptionHandler;
import com.eatall.backend.apiPayload.exception.handler.RedisExceptionHandler;
import com.eatall.backend.config.redis.RedisUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.security.*;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;

@Slf4j
@Component
@RequiredArgsConstructor
public class RSAKeyManager {

    private final RedisUtil redisUtil;

    /**
     * RSA KeyPair(공개키, 개인키) 생성
     * @return 생성된 KeyPair
     */
    public KeyPair generateRsaKeyPair(){
        try {
            KeyPairGenerator keyGen = KeyPairGenerator.getInstance("RSA");
            keyGen.initialize(2048); // 보안 수준 설정
            return keyGen.generateKeyPair();
        }catch (NoSuchAlgorithmException e){
            throw new CryptoExceptionHandler(ErrorStatus.RSA_KEYPAIR_GENERATION_FAILED);
        }

    }

    /**
     * Redis에 저장된 Base64 인코딩 개인키를 복호화하여 PrivateKey 객체로 반환
     * @param sessionId Redis에 저장된 키의 세션 ID
     * @return 복호화된 PrivateKey 객체
     * @throws GeneralSecurityException 복호화 실패 시 예외
     */
    public PrivateKey getPrivateKey(String sessionId){
        try{
            String key = redisUtil.get("RSA:PRIVATE:" + sessionId);
            if (key == null){
                throw new RedisExceptionHandler(ErrorStatus.REDIS_KEY_NOT_FOUND);
            }
            byte[] keyBytes = Base64.getDecoder().decode(key);
            PKCS8EncodedKeySpec spec = new PKCS8EncodedKeySpec(keyBytes);
            KeyFactory kf = KeyFactory.getInstance("RSA");

            return kf.generatePrivate(spec);
        }catch (GeneralSecurityException e){
            throw new CryptoExceptionHandler(ErrorStatus.RSA_PRIVATE_KEY_GENERATION_FAILED);
        }
    }


    /**
     * RSA 공개키를 Base64 문자열로 인코딩
     * @param publicKey RSA PublicKey 객체
     * @return Base64 인코딩된 문자열
     */
    public String encodePublicKeyToBase64(PublicKey publicKey) {
        return Base64.getEncoder().encodeToString(publicKey.getEncoded());
    }

    /**
     * RSA 개인키를 Base64 문자열로 인코딩
     * @param privateKey RSA PrivateKey 객체
     * @return Base64 인코딩된 문자열
     */
    public String encodePrivateKeyToBase64(PrivateKey privateKey) {
        return Base64.getEncoder().encodeToString(privateKey.getEncoded());
    }

}