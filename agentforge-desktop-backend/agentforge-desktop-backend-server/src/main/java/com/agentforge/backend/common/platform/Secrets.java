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

@Component
public class Secrets {
    private final byte[] master, jwt;
    private final ObjectMapper json;
    private final SecureRandom random = new SecureRandom();

    public Secrets(
            @Value("${platform.master-key:}") String master,
            @Value("${platform.jwt-secret:}") String jwt,
            ObjectMapper json) {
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

    public String key() {
        byte[] b = new byte[32];
        random.nextBytes(b);
        return "sk-" + Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    public static String hash(String s) {
        try {
            return hex(
                    MessageDigest.getInstance("SHA-256")
                            .digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public String encrypt(String plain) {
        try {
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

    private String b64(byte[] b) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    private byte[] sign(String s) throws Exception {
        Mac m = Mac.getInstance("HmacSHA256");
        m.init(new SecretKeySpec(jwt, "HmacSHA256"));
        return m.doFinal(s.getBytes(StandardCharsets.UTF_8));
    }

    public String token(long id, int version) {
        try {
            Map<String, Object> claims = new LinkedHashMap<String, Object>();
            claims.put("sub", String.valueOf(id));
            claims.put("ver", version);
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

    private static String hex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }
}
