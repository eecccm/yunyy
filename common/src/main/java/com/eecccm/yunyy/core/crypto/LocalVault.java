/*
 * 云音乐（yunyy）— Minecraft 模组
 * Copyright (C) 2026 eecccm
 * 本文件由 eecccm 与 AI 协作完成，部分内容经由 AI 辅助生成。
 *
 * 本程序是自由软件：你可以根据自由软件基金会发布的 GNU 通用公共许可证
 * （版本 3，或（按你的选择）任何更高版本）的条款重新分发和/或修改它。
 *
 * 本程序分发的目的是希望它有用，但没有任何担保；甚至没有适销性或
 * 特定用途适用性的隐含担保。详见 GNU 通用公共许可证。
 *
 * 你应当已经收到一份 GNU 通用公共许可证的副本；如果没有，请见
 * <https://www.gnu.org/licenses/>。
 *
 * 附加许可（依据 GPL-3.0 第 7 条）：本模组适用“链接例外”，允许本模组与
 * Minecraft 及 Forge / Fabric / NeoForge 等运行时链接，而无需使这些运行时
 * 或任何组合作品整体受到 GPL 约束。GPL-3.0 仅约束本模组自身代码。
 */

package com.eecccm.yunyy.core.crypto;

import com.eecccm.yunyy.core.account.FileSecurity;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.concurrent.TimeUnit;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * 本地凭证保险箱（Phase 1）：单一属主密钥 + 自描述 YNV1 信封 + AAD 域分隔。
 *
 * <p>对应 ENCRYPTION-DESIGN-PROMPT.md 第七节签名（用户已确认按 Java 8 目标实现）：</p>
 * <ul>
 *   <li>{@link #open(Path, Path...)} 读/初始化 root.secret 并持有独占锁；</li>
 *   <li>{@link #encrypt(String, String, String)} / {@link #decrypt(String, String, String)}
 *       —— purpose/recordId 进 AAD；</li>
 *   <li>{@link #rotateKey()} 轮换主密钥（数据文件重加密由 Phase 2 集成层完成）；</li>
 *   <li>{@link #describeFailure()} UI/日志可读原因。</li>
 * </ul>
 *
 * <p>纯 JDK、无 native、无 ProcessBuilder、不要求口令、跨平台。实现只用 Java 8 API；
 * HKDF-SHA256 用 {@code javax.crypto.Mac("HmacSHA256")} 手工 extract/expand（Java 8 无内置 KDF）。</p>
 *
 * <p>W9 红线：解密失败抛异常且绝不写任何文件；原文件字节保持不动。</p>
 */
public final class LocalVault implements AutoCloseable {

   /** AAD 不匹配（purpose/recordId 与加密时不一致）——独立于密文篡改的专门异常。 */
   public static final class AadMismatchException extends GeneralSecurityException {
      private static final long serialVersionUID = 1L;

      public AadMismatchException(String message) {
         super(message);
      }
   }

   /** 解密失败（密文/tag 篡改、密钥错配、信封损坏）。 */
   public static final class DecryptFailedException extends GeneralSecurityException {
      private static final long serialVersionUID = 1L;

      public DecryptFailedException(String message, Throwable cause) {
         super(message, cause);
      }
   }

   private static final int ROOT_LEN = 32;
   private static final int GCM_TAG_BITS = 128;
   /** 单一属主锁等待上限：超时即快速失败，不无限阻塞（W5）。 */
   private static final long LOCK_TIMEOUT_SECONDS = 10L;
   /** 域分隔前缀；实际 HKDF info = 前缀 + \0 + machineTag，使密钥与本机设备码绑定。 */
   private static final String INFO_ENC_PREFIX = "yunyy/enc/v1";
   private static final String INFO_AAD_PREFIX = "yunyy/aad/v1";
   private static final int AADTAG_LEN = 16;

   private static final SecureRandom RNG = new SecureRandom();

   private static volatile String lastFailure = "";

   private final Path keyFile;
   private final FileChannel lockChannel;
   private final FileLock lock;
   private final byte[] encKey;
   private final byte[] aadKey;
   /** 本机设备码（64 hex）；参与 HKDF info，决定密钥能否在本机派生。 */
   private final String machineTag;
   private byte[] rootSecret;
   private boolean closed;

   private LocalVault(Path keyFile, FileChannel lockChannel, FileLock lock,
                      byte[] rootSecret, byte[] encKey, byte[] aadKey, String machineTag) {
      this.keyFile = keyFile;
      this.lockChannel = lockChannel;
      this.lock = lock;
      this.rootSecret = rootSecret;
      this.encKey = encKey;
      this.aadKey = aadKey;
      this.machineTag = machineTag;
   }

   /**
    * 打开（或首次初始化）保险箱。对 keyFile 同目录的 {@code .vault.lock} 持有独占锁，
    * 保证同一时刻只有一个进程写密钥；调用方必须 {@link #close()} 释放。
    *
    * @param keyFile   保险文件路径（用户确认：{@code <config>/vault/root.secret}），内容为 64 hex
    * @param dataFiles 受管数据文件列表（本阶段仅记录，迁移与重加密由 Phase 2 集成层完成）
    */
   public static LocalVault open(Path keyFile, Path... dataFiles)
         throws IOException, GeneralSecurityException {
      if (keyFile == null) {
         throw new IllegalArgumentException("keyFile is null");
      }
      Path abs = keyFile.toAbsolutePath();
      Path dir = abs.getParent();
      if (dir == null) {
         throw new IllegalArgumentException("keyFile has no parent directory");
      }
      Files.createDirectories(dir);
      FileSecurity.hardenDirectory(dir);

      Path lockFile = dir.resolve(".vault.lock");
      FileChannel ch = FileChannel.open(lockFile,
            StandardOpenOption.CREATE, StandardOpenOption.WRITE);
      // 锁文件本身也收紧权限（POSIX 0600 / Windows 仅当前用户）。hardenFile 内部吞异常。
      FileSecurity.hardenFile(lockFile);
      // Java 8 的 FileChannel 没有 tryLock(long,TimeUnit)（那是 Java 9+ API）。
      // 用非阻塞 tryLock() + 自己计 deadline 轮询实现"带超时的独占锁"：
      //   - 跨进程被占 → tryLock() 返回 null，睡 50ms 再试，超时快速失败；
      //   - 同 JVM 重复 open → OverlappingFileLockException(RuntimeException)，立即失败不重试。
      FileLock fl = null;
      long deadline = System.nanoTime()
            + TimeUnit.SECONDS.toNanos(LOCK_TIMEOUT_SECONDS);
      try {
         while (fl == null) {
            fl = ch.tryLock();
            if (fl == null) {
               if (System.nanoTime() >= deadline) {
                  break;   // 超时，下面统一抛 IOException
               }
               try {
                  Thread.sleep(50L);
               } catch (InterruptedException ie) {
                  Thread.currentThread().interrupt();   // 恢复中断标志
                  throw new IOException("interrupted while acquiring vault lock", ie);
               }
            }
         }
      } catch (IOException e) {
         closeQuietly(ch);
         throw e;
      } catch (RuntimeException e) {
         // OverlappingFileLockException 等同 JVM 冲突：两条路径都关闭通道，避免句柄泄漏。
         closeQuietly(ch);
         throw e;
      }
      if (fl == null) {
         // 超时未拿到锁：另一进程仍持有，快速失败，绝不降级为"无锁运行"。
         closeQuietly(ch);
         throw new IOException("vault lock busy after " + LOCK_TIMEOUT_SECONDS
               + "s (another process holds it): " + lockFile);
      }

      // 设备码必须在派生密钥之前取得：它参与 HKDF info，决定 encKey/aadKey。
      // 采集失败 fail-closed：拒绝打开保险箱，绝不退化为"设备码为空"的无绑定状态。
      String tag = MachineBinding.machineTag();
      if (tag == null || tag.isEmpty()) {
         releaseQuietly(fl, ch);
         throw new GeneralSecurityException(
               "无法获取本机设备码，已拒绝打开凭证保险箱；请检查系统信息是否可读");
      }

      byte[] root;
      try {
         if (Files.isRegularFile(abs)) {
            String hex = new String(Files.readAllBytes(abs), StandardCharsets.US_ASCII).trim();
            root = hexToBytes(hex);
            if (root.length != ROOT_LEN) {
               throw new IOException("invalid root.secret length: " + root.length);
            }
         } else {
            root = new byte[ROOT_LEN];
            RNG.nextBytes(root);
            atomicWrite(abs, bytesToHex(root).getBytes(StandardCharsets.US_ASCII));
            FileSecurity.hardenFile(abs);
         }
      } catch (IOException e) {
         releaseQuietly(fl, ch);
         throw e;
      } catch (RuntimeException e) {
         releaseQuietly(fl, ch);
         throw e;
      }

      byte[] enc;
      byte[] aad;
      try {
         enc = hkdf(root, deriveInfo(INFO_ENC_PREFIX, tag), 32);
         aad = hkdf(root, deriveInfo(INFO_AAD_PREFIX, tag), 32);
      } catch (GeneralSecurityException e) {
         releaseQuietly(fl, ch);
         throw e;
      }
      lastFailure = "";
      return new LocalVault(abs, ch, fl, root, enc, aad, tag);
   }

   /**
    * 构造绑定设备码的 HKDF info：前缀 + \\0 + machineTag。
    * \\0 分隔防止「yunyy/enc/v1abc」与「yunyy/enc/v1\\0abc」这类拼接歧义。
    */
   private static byte[] deriveInfo(String prefix, String machineTag) {
      String s = prefix + (char) 0 + machineTag;
      return s.getBytes(StandardCharsets.UTF_8);
   }

   /** 加密：purpose/recordId 参与 AAD（域分隔），返回 Base64(YNV1 信封)。 */
   public String encrypt(String plain, String purpose, String recordId)
         throws GeneralSecurityException {
      ensureOpen();
      if (plain == null) {
         throw new IllegalArgumentException("plain is null");
      }
      byte[] aad = Envelope.aad(purpose, recordId, Envelope.VERSION, Envelope.ALG_AES256_GCM);
      byte[] aadTag = Arrays.copyOf(hmac(aadKey, aad), AADTAG_LEN);

      byte[] iv = new byte[12];
      RNG.nextBytes(iv);
      try {
         Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
         c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(encKey, "AES"),
               new GCMParameterSpec(GCM_TAG_BITS, iv));
         c.updateAAD(aad);
         byte[] ctAndTag = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
         byte[] env = Envelope.pack(ctAndTag, iv, aadTag);
         return Base64.getEncoder().encodeToString(env);
      } finally {
         Arrays.fill(iv, (byte) 0);
      }
   }

   /**
    * 解密：先验 aadTag（AAD 错抛 {@link AadMismatchException}），再 GCM 解密。
    * 任何失败都不写文件、不修改原字节（W9）。
    */
   public String decrypt(String blob, String purpose, String recordId)
         throws GeneralSecurityException {
      ensureOpen();
      Envelope env;
      try {
         env = Envelope.unpack(blob);
      } catch (RuntimeException e) {
         lastFailure = "invalid envelope: " + e.getMessage();
         throw new DecryptFailedException(lastFailure, e);
      }
      byte[] aad = Envelope.aad(purpose, recordId, env.version, env.algId);
      byte[] expect = Arrays.copyOf(hmac(aadKey, aad), AADTAG_LEN);
      if (!MessageDigestEquals.constantTimeEquals(expect, env.aadTag)) {
         lastFailure = "AAD mismatch (purpose/recordId not identical to encryption time)";
         throw new AadMismatchException(lastFailure);
      }
      try {
         Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
         c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(encKey, "AES"),
               new GCMParameterSpec(GCM_TAG_BITS, env.iv));
         c.updateAAD(aad);
         byte[] plain = c.doFinal(env.ctAndTag);
         lastFailure = "";
         return new String(plain, StandardCharsets.UTF_8);
      } catch (GeneralSecurityException e) {
         lastFailure = "decrypt failed: " + e.getMessage();
         throw new DecryptFailedException(lastFailure, e);
      }
   }

   /**
    * 轮换主密钥：生成新 root 并把旧 root 备份为 {@code root.secret.old}，随后原子写新 root。
    * <p>Phase 1 边界：仅轮换密钥本身，不重写数据文件；调用方（Phase 2 集成层）需据
    * {@link #describeFailure()} 的 KEY_ROTATED 提示遍历数据文件 decrypt→encrypt 重加密。
    * 本方法绝不删除/清空任何数据文件（W9）。</p>
    */
   public void rotateKey() throws IOException, GeneralSecurityException {
      ensureOpen();
      byte[] fresh = new byte[ROOT_LEN];
      RNG.nextBytes(fresh);
      Path old = keyFile.resolveSibling(keyFile.getFileName().toString() + ".old");
      atomicWrite(old, bytesToHex(rootSecret).getBytes(StandardCharsets.US_ASCII));
      FileSecurity.hardenFile(old);
      atomicWrite(keyFile, bytesToHex(fresh).getBytes(StandardCharsets.US_ASCII));
      FileSecurity.hardenFile(keyFile);
      wipe(rootSecret);
      rootSecret = fresh;
      byte[] ne = hkdf(fresh, deriveInfo(INFO_ENC_PREFIX, machineTag), 32);
      byte[] na = hkdf(fresh, deriveInfo(INFO_AAD_PREFIX, machineTag), 32);
      System.arraycopy(ne, 0, encKey, 0, 32);
      System.arraycopy(na, 0, aadKey, 0, 32);
      wipe(ne);
      wipe(na);
      lastFailure = "KEY_ROTATED: data files must be re-encrypted by integration layer";
   }

   /**
    * Phase 3 设备绑定：从 rootSecret 派生子密钥（package-private，仅 crypto 包内使用）。
    *
    * <p>rootSecret 始终留在保险箱内、不外泄；调用方拿到的是派生出的独立子密钥，
    * 用完须自行 wipe。info 由调用方按域分隔语义构造（如 {@code yunyy/binding/v1/<machineTag>}），
    * 与 {@link #INFO_ENC_PREFIX}/{@link #INFO_AAD_PREFIX} 派生的 credKey 在域上分离。</p>
    */
   byte[] deriveKey(byte[] info) throws GeneralSecurityException {
      ensureOpen();
      if (info == null) {
         throw new IllegalArgumentException("deriveKey info is null");
      }
      return hkdf(rootSecret, info, 32);
   }

   /** 供 UI/日志展示的最近一次失败原因（空串表示无失败）。 */
   public static String describeFailure() {
      return lastFailure;
   }

   @Override
   public void close() {
      if (closed) {
         return;
      }
      closed = true;
      releaseQuietly(lock, lockChannel);
      wipe(rootSecret);
      wipe(encKey);
      wipe(aadKey);
   }

   private void ensureOpen() {
      if (closed) {
         throw new IllegalStateException("LocalVault is closed");
      }
   }

   // ---- HKDF-SHA256（RFC 5869，纯 Java 8）----

   private static byte[] hkdf(byte[] ikm, byte[] info, int outLen)
         throws GeneralSecurityException {
      byte[] prk = hmac(new byte[32], ikm);           // extract(salt=32*0x00)
      Mac mac = Mac.getInstance("HmacSHA256");
      mac.init(new SecretKeySpec(prk, "HmacSHA256"));
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      byte[] prev = new byte[0];
      int counter = 1;
      while (out.size() < outLen) {
         mac.update(prev);
         mac.update(info);
         byte[] t = mac.doFinal(new byte[]{(byte) counter});
         int n = Math.min(t.length, outLen - out.size());
         out.write(t, 0, n);
         prev = t;
         counter++;
      }
      wipe(prk);
      return out.toByteArray();
   }

   private static byte[] hmac(byte[] key, byte[] data) throws GeneralSecurityException {
      Mac mac = Mac.getInstance("HmacSHA256");
      mac.init(new SecretKeySpec(key, "HmacSHA256"));
      return mac.doFinal(data);
   }

   // ---- 文件与工具 ----

   /** 原子写：临时文件 + fsync + ATOMIC_MOVE（不支持则 REPLACE_EXISTING 降级）。包内复用。 */
   static void atomicWrite(Path target, byte[] data) throws IOException {
      String suffix = ".tmp" + Long.toHexString(RNG.nextLong());
      Path tmp = target.resolveSibling(target.getFileName().toString() + suffix);
      try {
         FileChannel fc = FileChannel.open(tmp,
               StandardOpenOption.CREATE, StandardOpenOption.WRITE,
               StandardOpenOption.TRUNCATE_EXISTING);
         try {
            ByteBuffer bb = ByteBuffer.wrap(data);
            while (bb.hasRemaining()) {
               fc.write(bb);
            }
            fc.force(true);
         } finally {
            fc.close();
         }
         FileSecurity.hardenFile(tmp);
         try {
            Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE,
                  StandardCopyOption.REPLACE_EXISTING);
         } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
         }
      } finally {
         Files.deleteIfExists(tmp);
      }
   }

   private static void releaseQuietly(FileLock lock, FileChannel ch) {
      if (lock != null) {
         try {
            lock.release();
         } catch (IOException ignored) {
            // best effort
         }
      }
      closeQuietly(ch);
   }

   private static void closeQuietly(FileChannel ch) {
      if (ch != null) {
         try {
            ch.close();
         } catch (IOException ignored) {
            // best effort
         }
      }
   }

   private static void wipe(byte[] b) {
      if (b != null) {
         Arrays.fill(b, (byte) 0);
      }
   }

   private static byte[] hexToBytes(String hex) {
      if (hex == null || (hex.length() & 1) != 0) {
         throw new IllegalArgumentException("invalid hex");
      }
      byte[] out = new byte[hex.length() / 2];
      for (int i = 0; i < out.length; i++) {
         int hi = Character.digit(hex.charAt(i * 2), 16);
         int lo = Character.digit(hex.charAt(i * 2 + 1), 16);
         if (hi < 0 || lo < 0) {
            throw new IllegalArgumentException("invalid hex char");
         }
         out[i] = (byte) ((hi << 4) | lo);
      }
      return out;
   }

   private static String bytesToHex(byte[] b) {
      char[] digits = "0123456789abcdef".toCharArray();
      char[] out = new char[b.length * 2];
      for (int i = 0; i < b.length; i++) {
         int v = b[i] & 0xFF;
         out[i * 2] = digits[v >>> 4];
         out[i * 2 + 1] = digits[v & 0x0F];
      }
      return new String(out);
   }

   /** 常量时间比较，避免时序侧信道。 */
   private static final class MessageDigestEquals {
      static boolean constantTimeEquals(byte[] a, byte[] b) {
         if (a == null || b == null || a.length != b.length) {
            return false;
         }
         int diff = 0;
         for (int i = 0; i < a.length; i++) {
            diff |= a[i] ^ b[i];
         }
         return diff == 0;
      }
   }
}
