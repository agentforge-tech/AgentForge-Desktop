package com.agentforge.backend.common.platform;

import com.fasterxml.jackson.databind.ObjectMapper;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * 平台凭据工具：负责登录 Token、用户 API Key 和上游渠道 Key 的底层处理。
 *
 * <p>登录 Token 由服务端签发，用于控制面接口；用户 API Key 由后台生成，用于网关识别用户和扣积分，
 * 数据库只保存其哈希；上游渠道 Key 由管理员配置，加密存储后由网关解密使用，不下发客户端。
 *
 * <p>服务端加密主密钥与 JWT 签名密钥统一从 Spring 配置读取，不自动生成或读写密钥文件。
 */
@Component
public class Secrets {
    /** master 用于渠道 Key 的 AES 加解密；jwt 用于登录 Token 的 HMAC 签名与校验。 */
    private final byte[] master, jwt;
    /** 序列化和解析 JWT 载荷。 */
    private final ObjectMapper json;
    /** 为用户 API Key 和渠道加密 IV 提供安全随机数。 */
    private final SecureRandom random = new SecureRandom();

    /**
     * 读取并校验服务端密钥，配置缺失或非法时启动失败。
     *
     * @param masterEnv 渠道加密主密钥，Base64 解码后必须为 32 字节；需保持稳定以解密已有数据
     * @param jwtEnv JWT 签名密钥，至少 32 个字符；更换后既有登录 Token 将无法通过验签
     * @param json JWT 载荷使用的 JSON 转换器
     */
    public Secrets(
            @Value("${platform.master-key:}") String masterEnv,
            @Value("${platform.jwt-secret:}") String jwtEnv,
            ObjectMapper json) {
        String master = masterEnv == null ? "" : masterEnv.trim();
        String jwt = jwtEnv == null ? "" : jwtEnv.trim();
        try {
            this.master = Base64.getDecoder().decode(master);
        } catch (Exception e) {
            throw new IllegalStateException("PLATFORM_MASTER_KEY must be base64");
        }
        if (this.master.length != 32 || jwt.length() < 32) {
            throw new IllegalStateException(
                    "Configure PLATFORM_MASTER_KEY (32 random bytes, base64) and"
                            + " PLATFORM_JWT_SECRET (at least 32 characters)");
        }
        this.jwt = jwt.getBytes(StandardCharsets.UTF_8);
        this.json = json;
    }

    /**
     * 生成用户 API Key：sk- 前缀加 32 字节随机数的 Base64URL 编码。
     * 调用方将明文在创建或重置时返回一次，并保存哈希用于后续鉴权。
     */
    public String key() {
        byte[] b = new byte[32];
        random.nextBytes(b);
        return "sk-" + Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    /** 计算用户 API Key 的 SHA-256 十六进制哈希，用于入库及网关查询；哈希不可解密。 */
    public static String hash(String s) {
        try {
            return hex(
                    MessageDigest.getInstance("SHA-256")
                            .digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * 使用 AES-GCM 加密上游渠道 Key，不用于用户 API Key 或登录密码。
     * 返回 Base64(12 字节 IV + 密文 + 认证标签)，供数据库保存。
     */
    public String encrypt(String plain) {
        try {
            // 每次加密生成独立的 96 位 IV，GCM 认证标签长度为 128 位。
            byte[] iv = new byte[12];
            random.nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(
                    Cipher.ENCRYPT_MODE,
                    new SecretKeySpec(master, "AES"),
                    new GCMParameterSpec(128, iv));
            byte[] data = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] out = new byte[iv.length + data.length];
            System.arraycopy(iv, 0, out, 0, 12);
            System.arraycopy(data, 0, out, 12, data.length);
            return Base64.getEncoder().encodeToString(out);
        } catch (Exception e) {
            throw new IllegalStateException("Cannot encrypt credential");
        }
    }

    /** 解密渠道 Key 并校验 GCM 认证标签，供网关调用上游；密钥不匹配或数据被篡改时抛出异常。 */
    public String decrypt(String encoded) {
        try {
            byte[] b = Base64.getDecoder().decode(encoded);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(
                    Cipher.DECRYPT_MODE,
                    new SecretKeySpec(master, "AES"),
                    new GCMParameterSpec(128, b, 0, 12));
            return new String(c.doFinal(b, 12, b.length - 12), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("Cannot decrypt credential");
        }
    }

    /** JWT 各段使用无填充的 Base64URL 编码；编码本身不提供加密保护。 */
    private String b64(byte[] b) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    /** 对 JWT 的 header.payload 计算 HMAC-SHA256 签名，防止载荷被篡改。 */
    private byte[] sign(String s) throws Exception {
        Mac m = Mac.getInstance("HmacSHA256");
        m.init(new SecretKeySpec(jwt, "HmacSHA256"));
        return m.doFinal(s.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 签发有效期为 86400 秒的 HS256 登录 Token，载荷可解码，不应放入敏感信息。
     *
     * @param id 用户 ID，写入 sub 声明
     */
    public String token(long id) {
        try {
            Map<String, Object> claims = new LinkedHashMap<String, Object>();
            claims.put("sub", String.valueOf(id));
            claims.put("exp", System.currentTimeMillis() / 1000 + 86400);
            String body =
                    b64("{\"alg\":\"HS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8))
                            + "."
                            + b64(json.writeValueAsBytes(claims));
            return body + "." + b64(sign(body));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * 校验 Token 的签名和过期时间，返回 sub、exp 等声明；失败统一返回 401。
     * 用户是否存在、是否禁用，由调用方继续校验；重置密码不会吊销已签发的 Token。
     */
    public Map<String, Object> verify(String token) {
        try {
            String[] p = token.split("\\.");
            if (p.length != 3
                    || !MessageDigest.isEqual(
                            sign(p[0] + "." + p[1]), Base64.getUrlDecoder().decode(p[2]))) {
                throw new Exception();
            }
            Map<String, Object> claims =
                    json.readValue(Base64.getUrlDecoder().decode(p[1]), Map.class);
            if (((Number) claims.get("exp")).longValue()
                    <= System.currentTimeMillis() / 1000) {
                throw new Exception();
            }
            return claims;
        } catch (Exception e) {
            throw new PlatformException(401, "UNAUTHORIZED", "登录已过期，请重新登录");
        }
    }

    /** 将字节数组转为小写十六进制字符串，保留每个字节的前导零。 */
    private static String hex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }
}
