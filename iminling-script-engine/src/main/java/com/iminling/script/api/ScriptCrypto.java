package com.iminling.script.api;

import java.util.Map;

/** 加解密与签名能力；文本按 UTF-8 处理，AES、RSA 的密钥、向量和密文为 Base64，失败时抛出异常。 */
public interface ScriptCrypto {
    String md5Hex(String text);

    String sha256Hex(String text);

    String hmacSha1Base64(String text, String key);

    String hmacSha256Hex(String text, String key);

    String hmacSha256Base64(String text, String key);

    String base64Encode(String text);

    String base64Decode(String text);

    /** AES/ECB/PKCS5Padding。 */
    String aesEcbEncrypt(String text, String key);

    String aesEcbDecrypt(String text, String key);

    /** AES/CBC/PKCS7Padding。 */
    String aesCbcEncrypt(String text, String key, String iv);

    String aesCbcDecrypt(String text, String key, String iv);

    String rsaSign(String text, String privateKey);

    boolean rsaVerify(String text, String sign, String publicKey);

    String rsaEncrypt(String text, String publicKey);

    String rsaDecrypt(String text, String privateKey);

    /** 参数按名称升序拼成 {@code a=1&b=2}，忽略 null 和空字符串，末尾追加 suffix 后取 MD5 小写十六进制。 */
    String md5Sorted(Map<String, ?> params, String suffix);
}
