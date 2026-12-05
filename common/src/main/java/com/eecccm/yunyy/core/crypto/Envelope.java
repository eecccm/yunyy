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

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;

/**
 * YNV1 自描述信封：魔数 + 版本 + 算法 ID + KDF ID + IV + AAD tag + 密文。
 *
 * <p>纯数据结构 + 字节布局，不含加解密（加解密在 {@link LocalVault}）。</p>
 *
 * <p>精确字节布局（对齐 DEVICE-BINDING-DESIGN.md 4.2，增加 16 字节 aadTag 以支撑
 * 测试向量「AAD 不匹配」的专门判定——纯 GCM 无法区分 AAD 错与密文篡改）：</p>
 * <pre>
 * 偏移  长度  字段
 * 0     4     magic = "YNV1" (0x59 0x4E 0x56 0x31)
 * 4     1     version = 1
 * 5     1     algId   = 1 (AES-256-GCM)
 * 6     1     kdfId   = 1 (HKDF-SHA256)
 * 7     12    iv
 * 19    16    aadTag  = HMAC(aadKey, AAD) 前 16 字节
 * 35    N     ct||tag (tag 16B，由 GCM 产生)
 * </pre>
 *
 * <p>Java 8 源码目标：只用 java.nio/java.util/java.nio.charset，无 Java 9+ API。</p>
 */
public final class Envelope {

   public static final int VERSION = 1;
   public static final int ALG_AES256_GCM = 1;
   public static final int KDF_HKDF_SHA256 = 1;

   private static final byte M0 = 'Y';
   private static final byte M1 = 'N';
   private static final byte M2 = 'V';
   private static final byte M3 = '1';

   private static final int IV_OFF = 7;
   private static final int IV_LEN = 12;
   private static final int AADTAG_OFF = 19;
   private static final int AADTAG_LEN = 16;
   private static final int CT_OFF = 35;
   private static final int GCM_TAG_LEN = 16;
   public static final int HEADER_LEN = CT_OFF;

   public final int version;
   public final int algId;
   public final int kdfId;
   public final byte[] iv;
   public final byte[] aadTag;
   public final byte[] ctAndTag;

   private Envelope(int version, int algId, int kdfId, byte[] iv, byte[] aadTag, byte[] ctAndTag) {
      this.version = version;
      this.algId = algId;
      this.kdfId = kdfId;
      this.iv = iv;
      this.aadTag = aadTag;
      this.ctAndTag = ctAndTag;
   }

   /** 按 v1 布局封包。iv 必须 12 字节，aadTag 必须 16 字节，ctAndTag 至少 16 字节。 */
   public static byte[] pack(byte[] ctAndTag, byte[] iv, byte[] aadTag) {
      if (iv == null || iv.length != IV_LEN) {
         throw new IllegalArgumentException("invalid iv length");
      }
      if (aadTag == null || aadTag.length != AADTAG_LEN) {
         throw new IllegalArgumentException("invalid aadTag length");
      }
      if (ctAndTag == null || ctAndTag.length < GCM_TAG_LEN) {
         throw new IllegalArgumentException("invalid ct length");
      }
      byte[] out = new byte[HEADER_LEN + ctAndTag.length];
      out[0] = M0;
      out[1] = M1;
      out[2] = M2;
      out[3] = M3;
      out[4] = (byte) VERSION;
      out[5] = (byte) ALG_AES256_GCM;
      out[6] = (byte) KDF_HKDF_SHA256;
      System.arraycopy(iv, 0, out, IV_OFF, IV_LEN);
      System.arraycopy(aadTag, 0, out, AADTAG_OFF, AADTAG_LEN);
      System.arraycopy(ctAndTag, 0, out, CT_OFF, ctAndTag.length);
      return out;
   }

   /** 解包并校验魔数/版本/算法/KDF；任何不合法都抛 IllegalArgumentException。 */
   public static Envelope unpack(byte[] all) {
      if (all == null || all.length < HEADER_LEN + GCM_TAG_LEN) {
         throw new IllegalArgumentException("invalid envelope: too short");
      }
      if (all[0] != M0 || all[1] != M1 || all[2] != M2 || all[3] != M3) {
         throw new IllegalArgumentException("invalid envelope magic");
      }
      int v = all[4] & 0xFF;
      if (v != VERSION) {
         throw new IllegalArgumentException("unknown envelope version: " + v);
      }
      int alg = all[5] & 0xFF;
      if (alg != ALG_AES256_GCM) {
         throw new IllegalArgumentException("unknown algId: " + alg);
      }
      int kdf = all[6] & 0xFF;
      if (kdf != KDF_HKDF_SHA256) {
         throw new IllegalArgumentException("unknown kdfId: " + kdf);
      }
      byte[] iv = Arrays.copyOfRange(all, IV_OFF, IV_OFF + IV_LEN);
      byte[] aadTag = Arrays.copyOfRange(all, AADTAG_OFF, AADTAG_OFF + AADTAG_LEN);
      byte[] ct = Arrays.copyOfRange(all, CT_OFF, all.length);
      if (ct.length < GCM_TAG_LEN) {
         throw new IllegalArgumentException("invalid envelope: no gcm tag");
      }
      return new Envelope(v, alg, kdf, iv, aadTag, ct);
   }

   /** 便捷解包：从 Base64 字符串解出信封。 */
   public static Envelope unpack(String blob) {
      byte[] all;
      try {
         all = Base64.getDecoder().decode(blob);
      } catch (Exception e) {
         throw new IllegalArgumentException("invalid envelope base64", e);
      }
      return unpack(all);
   }

   /**
    * 构造 AAD：域分隔串 + \0 + 文件名 + \0 + 记录键 + \0 + 版本 + \0 + 算法。
    * \0 分隔防止「a|bc」与「ab|c」拼接歧义（W2 调换防护）。
    */
   public static byte[] aad(String fileName, String recordKey, int version, int algId) {
      String s = "yunyy/aad/v1" + '\0'
            + nullToEmpty(fileName) + '\0'
            + nullToEmpty(recordKey) + '\0'
            + version + '\0' + algId;
      return s.getBytes(StandardCharsets.UTF_8);
   }

   private static String nullToEmpty(String s) {
      return s == null ? "" : s;
   }
}
