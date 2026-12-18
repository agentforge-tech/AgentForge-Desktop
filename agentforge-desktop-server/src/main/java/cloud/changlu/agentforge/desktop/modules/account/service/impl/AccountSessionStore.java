package cloud.changlu.agentforge.desktop.modules.account.service.impl;

import cloud.changlu.agentforge.desktop.config.DesktopProperties;

import com.fasterxml.jackson.databind.ObjectMapper;

import javax.crypto.*;
import javax.crypto.spec.*;

import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.*;

/**
 * 平台账号会话持久化：session.enc 以 local.key 做 AES-GCM 加密， 文件与目录收紧为当前用户可读写，写入走临时文件 + 原子替换。
 *
 * @author changlu
 * @date 2026-12-10
 */
class AccountSessionStore {
    private final DesktopProperties properties;
    private final ObjectMapper json;

    AccountSessionStore(DesktopProperties properties, ObjectMapper json) {
        this.properties = properties;
        this.json = json;
    }

    private Path file() {
        return properties.rootPath().resolve("account").resolve("session.enc");
    }

    /** 反序列化解密读取会话；文件缺失或密文损坏返回 null（视为未登录）。 */
    AccountSession read() {
        try {
            if (!Files.exists(file())) return null;
            byte[] key = master(), b = Files.readAllBytes(file());
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(
                    Cipher.DECRYPT_MODE,
                    new SecretKeySpec(key, "AES"),
                    new GCMParameterSpec(128, b, 0, 12));
            return json.readValue(c.doFinal(b, 12, b.length - 12), AccountSession.class);
        } catch (Exception e) {
            return null;
        }
    }

    /** 会话加密落盘：随机 IV、临时文件、原子替换，避免半写状态。 */
    void write(AccountSession session) {
        try {
            byte[] key = master(), iv = new byte[12];
            new SecureRandom().nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(
                    Cipher.ENCRYPT_MODE,
                    new SecretKeySpec(key, "AES"),
                    new GCMParameterSpec(128, iv));
            byte[] data = c.doFinal(json.writeValueAsBytes(session)),
                    out = new byte[12 + data.length];
            System.arraycopy(iv, 0, out, 0, 12);
            System.arraycopy(data, 0, out, 12, data.length);
            Path temp = file().resolveSibling("session.tmp");
            if (!Files.exists(temp)) Files.createFile(temp);
            privateFile(temp);
            Files.write(temp, out);
            Files.move(temp, file(), StandardCopyOption.REPLACE_EXISTING);
            privateFile(file());
        } catch (Exception e) {
            throw new IllegalArgumentException("无法安全保存账号凭证");
        }
    }

    /** 删除本地会话文件（登出）。 */
    void clear() {
        try {
            Files.deleteIfExists(file());
        } catch (Exception e) {
            throw new IllegalArgumentException("无法清除本地账号凭证");
        }
    }

    /** 读取（不存在则生成）本地 AES 主密钥，用于 session.enc 的加解密。 */
    private byte[] master() throws Exception {
        Path dir = file().getParent();
        Files.createDirectories(dir);
        privateFile(dir);
        Path key = dir.resolve("local.key");
        if (!Files.exists(key)) {
            byte[] b = new byte[32];
            new SecureRandom().nextBytes(b);
            Files.createFile(key);
            privateFile(key);
            Files.write(key, b);
        }
        privateFile(key);
        return Files.readAllBytes(key);
    }

    /** 收紧文件/目录权限为当前用户独享；文件系统不支持 POSIX 时回退 java.io.File 权限。 */
    private void privateFile(Path p) throws Exception {
        try {
            Files.setPosixFilePermissions(
                    p,
                    PosixFilePermissions.fromString(
                            Files.isDirectory(p) ? "rwx------" : "rw-------"));
        } catch (UnsupportedOperationException e) {
            java.io.File f = p.toFile();
            if (!f.setReadable(false, false)
                    || !f.setWritable(false, false)
                    || !f.setReadable(true, true)
                    || !f.setWritable(true, true))
                throw new java.io.IOException("Cannot protect account credentials");
        }
    }
}
