package com.iminling.script.autoconfigure;

import com.iminling.common.crypto.AESUtils;
import com.iminling.common.crypto.RSAUtils;
import com.iminling.script.api.ScriptCrypto;

import org.apache.commons.codec.binary.Base64;
import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.codec.digest.HmacAlgorithms;
import org.apache.commons.codec.digest.HmacUtils;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

/** 基于 iminling-common 的加解密实现。 */
class DefaultScriptCrypto implements ScriptCrypto {
    @Override
    public String md5Hex(String text) {
        return DigestUtils.md5Hex(text);
    }

    @Override
    public String sha256Hex(String text) {
        return DigestUtils.sha256Hex(text);
    }

    @Override
    public String hmacSha1Base64(String text, String key) {
        return Base64.encodeBase64String(new HmacUtils(HmacAlgorithms.HMAC_SHA_1, key).hmac(text));
    }

    @Override
    public String hmacSha256Hex(String text, String key) {
        return new HmacUtils(HmacAlgorithms.HMAC_SHA_256, key).hmacHex(text);
    }

    @Override
    public String hmacSha256Base64(String text, String key) {
        return Base64.encodeBase64String(
                new HmacUtils(HmacAlgorithms.HMAC_SHA_256, key).hmac(text));
    }

    @Override
    public String base64Encode(String text) {
        return Base64.encodeBase64String(text.getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public String base64Decode(String text) {
        return new String(Base64.decodeBase64(text), StandardCharsets.UTF_8);
    }

    @Override
    public String aesEcbEncrypt(String text, String key) {
        return call(() -> AESUtils.encryptECB(text, key));
    }

    @Override
    public String aesEcbDecrypt(String text, String key) {
        return call(() -> AESUtils.decryptECB(text, key));
    }

    // AESUtils 的字符串重载将明文按 Base64 解码，这里使用字节重载处理普通文本
    @Override
    public String aesCbcEncrypt(String text, String key, String iv) {
        return call(
                () ->
                        AESUtils.encryptCBC(
                                text.getBytes(StandardCharsets.UTF_8),
                                Base64.decodeBase64(key),
                                Base64.decodeBase64(iv)));
    }

    @Override
    public String aesCbcDecrypt(String text, String key, String iv) {
        return call(() -> AESUtils.decryptCBC(text, key, iv));
    }

    @Override
    public String rsaSign(String text, String privateKey) {
        return call(() -> RSAUtils.sign(text, privateKey));
    }

    @Override
    public boolean rsaVerify(String text, String sign, String publicKey) {
        return RSAUtils.check(text, sign, publicKey);
    }

    @Override
    public String rsaEncrypt(String text, String publicKey) {
        return call(() -> RSAUtils.encrypt(text, publicKey));
    }

    @Override
    public String rsaDecrypt(String text, String privateKey) {
        return call(() -> RSAUtils.decrypt(text, privateKey));
    }

    @Override
    public String md5Sorted(Map<String, ?> params, String suffix) {
        String text =
                new TreeMap<>(params)
                        .entrySet().stream()
                                .filter(entry -> entry.getValue() != null)
                                .filter(entry -> !entry.getValue().toString().isEmpty())
                                .map(entry -> entry.getKey() + "=" + entry.getValue())
                                .collect(Collectors.joining("&"));
        return DigestUtils.md5Hex(text + suffix);
    }

    // RSAUtils 失败时记录日志并返回 null，统一转换为异常
    private static String call(CryptoCall action) {
        try {
            String result = action.run();
            if (result == null) throw new IllegalStateException("加解密失败");
            return result;
        } catch (GeneralSecurityException error) {
            throw new IllegalStateException("加解密失败", error);
        }
    }

    @FunctionalInterface
    private interface CryptoCall {
        String run() throws GeneralSecurityException;
    }
}
