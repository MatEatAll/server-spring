package com.eatall.backend.config.crypto;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.CryptoExceptionHandler;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;


public class CryptoUtil {
//    /**
//     * AES 키로 암호화된 문자열을 복호화하여 원래 평문을 반환
//     */
//    public static String decryptWithAES(String base64EncryptedText, String base64AesKey) throws Exception {
//        byte[] aesKeyBytes = Base64.getDecoder().decode(base64AesKey);
//        SecretKeySpec keySpec = new SecretKeySpec(aesKeyBytes, "AES");
//        Cipher cipher = Cipher.getInstance("AES/ECB/PKCS5Padding");
//        cipher.init(Cipher.DECRYPT_MODE, keySpec);
//        byte[] decrypted = cipher.doFinal(Base64.getDecoder().decode(base64EncryptedText));
//        return new String(decrypted, StandardCharsets.UTF_8);
//    }

    public static String decryptAESKey(String encryptedAESKey, PrivateKey privateKey){
        try{
            Cipher cipher = Cipher.getInstance("RSA");
            cipher.init(Cipher.DECRYPT_MODE, privateKey);
            byte[] decryptedKeyBytes = cipher.doFinal(Base64.getDecoder().decode(encryptedAESKey));
            return Base64.getEncoder().encodeToString(decryptedKeyBytes);
        }catch(GeneralSecurityException e){
            throw new CryptoExceptionHandler(ErrorStatus.AES_DECRYPTION_FAILED);
        }

    }

    public static String decryptSocialAccessToken(String encryptedToken, String aesKey){
        try{
            byte[] aesKeyBytes = Base64.getDecoder().decode(aesKey);
            SecretKeySpec keySpec = new SecretKeySpec(aesKeyBytes, "AES");

            Cipher cipher = Cipher.getInstance("AES/ECB/PKCS5Padding");
            cipher.init(Cipher.DECRYPT_MODE, keySpec);
            byte[] decrypted = cipher.doFinal(Base64.getDecoder().decode(encryptedToken));
            return new String(decrypted, StandardCharsets.UTF_8);
        }catch(GeneralSecurityException e){
            throw new CryptoExceptionHandler(ErrorStatus.SOCIAL_TOKEN_DECRYPTION_FAILED);
        }

    }

    /**
     * 테스트에서 사용되는 함수
     * 128비트 AES 키를 생성하고 Base64 인코딩하여 반환
     */
    public static String generateBase64AESKey() throws Exception {
        KeyGenerator keyGen = KeyGenerator.getInstance("AES");
        keyGen.init(128); // 16 bytes
        SecretKey secretKey = keyGen.generateKey();
        return Base64.getEncoder().encodeToString(secretKey.getEncoded());
    }

    /**
     * 테스트에서 사용되는 함수
     * Base64로 인코딩된 AES 키 문자열을 RSA 공개키로 암호화한 후 Base64로 인코딩
     */
    public static String encryptWithRSA(String base64AesKey, String base64PublicKey) throws Exception {
        PublicKey publicKey = loadPublicKeyFromBase64(base64PublicKey);
        Cipher cipher = Cipher.getInstance("RSA");
        cipher.init(Cipher.ENCRYPT_MODE, publicKey);
        byte[] encrypted = cipher.doFinal(Base64.getDecoder().decode(base64AesKey));
        return Base64.getEncoder().encodeToString(encrypted);
    }

    /**
     * 테스트에서 사용되는 함수
     * AES 키로 평문 문자열을 암호화한 후 Base64 인코딩하여 반환
     */
    public static String encryptWithAES(String plainText, String base64AesKey) throws Exception {
        byte[] aesKeyBytes = Base64.getDecoder().decode(base64AesKey);
        SecretKeySpec keySpec = new SecretKeySpec(aesKeyBytes, "AES");
        Cipher cipher = Cipher.getInstance("AES/ECB/PKCS5Padding");
        cipher.init(Cipher.ENCRYPT_MODE, keySpec);
        byte[] encryptedBytes = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));
        return Base64.getEncoder().encodeToString(encryptedBytes);
    }

    /**
     * 테스트에서 사용되는 함수
     * Base64로 인코딩된 RSA 공개키 문자열을 PublicKey 객체로 변환
     */
    public static PublicKey loadPublicKeyFromBase64(String base64PublicKey) throws Exception {
        byte[] decodedKey = Base64.getDecoder().decode(base64PublicKey);
        X509EncodedKeySpec keySpec = new X509EncodedKeySpec(decodedKey);
        KeyFactory keyFactory = KeyFactory.getInstance("RSA");
        return keyFactory.generatePublic(keySpec);
    }
}
