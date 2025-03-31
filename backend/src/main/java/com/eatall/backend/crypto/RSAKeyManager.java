package com.eatall.backend.crypto;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.security.*;
import java.util.Base64;

@Component
@RequiredArgsConstructor
public class RSAKeyManager {
    public KeyPair generateKeyPair() {
        try{
            KeyPairGenerator keyGen = KeyPairGenerator.getInstance("RSA");
            keyGen.initialize(2048); // 보안 수준 설정
            return keyGen.generateKeyPair();

        }catch (NoSuchAlgorithmException e){
            throw new RuntimeException("RSA 키 생성 실패", e);
        }
    }

    public String getPublicKey(PublicKey publicKey) {
        return Base64.getEncoder().encodeToString(publicKey.getEncoded());
    }

    public String getPrivateKey(PrivateKey privateKey) {
        return Base64.getEncoder().encodeToString(privateKey.getEncoded());
    }
}