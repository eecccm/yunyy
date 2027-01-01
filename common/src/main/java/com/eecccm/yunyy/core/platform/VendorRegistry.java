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
 * Based on cloudmusic-sync © doorbi (MIT)
 */

package com.eecccm.yunyy.core.platform;

import com.eecccm.yunyy.core.account.FileSecurity;
import com.eecccm.yunyy.core.cache.BusinessCache;
import com.eecccm.yunyy.core.config.FeatureSwitch;
import com.eecccm.yunyy.core.crypto.LocalVault;
import com.eecccm.yunyy.core.crypto.SecretCipher;
import com.eecccm.yunyy.core.crypto.VaultHub;
import com.eecccm.yunyy.core.log.TraceLog;
import com.eecccm.yunyy.core.model.AccountProfile;
import com.eecccm.yunyy.core.model.PlaylistContents;
import com.eecccm.yunyy.core.model.PlaylistFolder;
import com.eecccm.yunyy.core.model.SongEntry;
import com.eecccm.yunyy.core.path.StorageLocations;
import com.eecccm.yunyy.core.platform.kugou.KugouGateway;
import com.eecccm.yunyy.core.platform.netease.NeteaseGateway;
import com.eecccm.yunyy.core.platform.qqmusic.QQMusicGateway;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 平台总调度：当前服务商切换 + 各平台登录凭证持久化 + 能力路由。
 *
 * <p>凭证加密存储：本地密钥文件 + AES-GCM；读取时兼容旧 ECB/明文并自动迁移。
 * 酷狗设备指纹（dfid/mid/guid/mac/webgl）随会话一并加密持久化。</p>
 */
public final class VendorRegistry {

   private static final Path SESSIONS_FILE =
         StorageLocations.configDir().resolve("yunyy-providers.properties");

   /**
    * 网关实例表。并发访问（搜索、歌词、歌单各自在不同 CompletableFuture 线程上取网关），
    * 必须用并发容器：EnumMap 的 get 与 put 并发会重分配底层数组，既可能丢条目，
    * 也可能让两个线程各自 new 一份网关——网关持有 token / userid / dfid 等会话语义状态，
    * 后建实例覆盖先建实例等于把刚登录的会话静默丢弃。
    */
   private static final Map<MusicVendor, VendorGateway> GATEWAYS = new ConcurrentHashMap<>();

   private static volatile MusicVendor current = MusicVendor.NETEASE;
   /** 显示 VIP 状态开关（默认关；关闭时账号检查只返回昵称，不生成、不保存设备指纹）。 */
   private static volatile boolean vipProbe = false;
   /** VIP 开关持久化格式版本：旧文件里的 on 来自程序默认值而非用户选择，需一次性重置为关。 */
   private static final String VIP_SCHEMA_KEY = "vipcheck.schema";
   private static final String VIP_SCHEMA = "3";
   /** 解密失败字段：persist 必须保留其磁盘原值，绝不覆盖（W9）。 */
   private static final java.util.Set<String> FAILED_FIELDS =
         java.util.Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());

   private VendorRegistry() {
   }

   static {
      load();
   }

   private static VendorGateway gatewayFor(MusicVendor vendor) {
      return GATEWAYS.computeIfAbsent(vendor, v -> {
         switch (v) {
            case NETEASE:
               return new NeteaseGateway();
            case KUGOU:
               return new KugouGateway(MusicVendor.KUGOU);
            case QQ:
               return new QQMusicGateway(MusicVendor.QQ);
            default:
               throw new AssertionError(v);
         }
      });
   }

   /** 当前激活服务商的网关。 */
   public static VendorGateway gateway() {
      return gatewayFor(current);
   }

   public static MusicVendor activeVendor() {
      return current;
   }

   /** 切换当前服务商并持久化。 */
   public static void activate(MusicVendor vendor) {
      current = vendor;
      persist();
   }

   public static boolean hasSession() {
      return gateway().authenticated();
   }

   public static String accountName() {
      return gateway().accountName();
   }

   public static VendorGateway gateway(MusicVendor vendor) {
      return gatewayFor(vendor);
   }

   // ---- 能力路由（转发到当前网关；公开业务结果按分组 TTL 缓存）----

   @SuppressWarnings("unchecked")
   public static CompletableFuture<List<SongEntry>> search(String keyword, int page) {
      MusicVendor vendor = current;
      String normalized = keyword == null ? "" : keyword.trim();
      String cacheKey = vendor.tag + ":search:" + normalized.toLowerCase() + ":" + page;
      // 搜索公开结果在免费模式下同样允许缓存；仅缓存非空成功结果。
      List<SongEntry> cached = BusinessCache.get(BusinessCache.Group.SEARCH, cacheKey, List.class);
      if (cached != null) {
         return CompletableFuture.completedFuture(cached);
      }
      return gateway().search(keyword, page).thenApply(list -> {
         if (list != null && !list.isEmpty()) {
            BusinessCache.put(BusinessCache.Group.SEARCH, cacheKey, java.util.Collections.unmodifiableList(new java.util.ArrayList<>(list)));
         }
         return list;
      });
   }

   @SuppressWarnings("unchecked")
   public static CompletableFuture<List<PlaylistFolder>> fetchPlaylists() {
      MusicVendor vendor = current;
      String cacheKey = vendor.tag + ":playlists";
      if (!FeatureSwitch.freeOnly) {
         List<PlaylistFolder> cached = BusinessCache.get(BusinessCache.Group.PLAYLISTS, cacheKey, List.class);
         if (cached != null) {
            return CompletableFuture.completedFuture(cached);
         }
      }
      return gateway().fetchPlaylists().thenApply(list -> {
         if (!FeatureSwitch.freeOnly && list != null && !list.isEmpty()) {
            BusinessCache.put(BusinessCache.Group.PLAYLISTS, cacheKey, java.util.Collections.unmodifiableList(new java.util.ArrayList<>(list)));
         }
         return list;
      });
   }

   @SuppressWarnings("unchecked")
   public static CompletableFuture<PlaylistContents> fetchPlaylistSongs(String folderId) {
      MusicVendor vendor = current;
      String cacheKey = vendor.tag + ":songs:" + folderId;
      if (!FeatureSwitch.freeOnly) {
         PlaylistContents cached = BusinessCache.get(BusinessCache.Group.PLAYLIST_SONGS, cacheKey,
               PlaylistContents.class);
         if (cached != null && !cached.tracks().isEmpty()) {
            return CompletableFuture.completedFuture(cached);
         }
      }
      return gateway().fetchPlaylistSongs(folderId).thenApply(contents -> {
         if (!FeatureSwitch.freeOnly && contents != null && !contents.tracks().isEmpty()) {
            BusinessCache.put(BusinessCache.Group.PLAYLIST_SONGS, cacheKey, contents);
         }
         return contents;
      });
   }

   public static String resolveStreamUrl(MusicVendor vendor, String songId, String fallback) {
      return gatewayFor(vendor).resolveStreamUrl(songId, fallback);
   }

   public static CompletableFuture<String> fetchLyrics(MusicVendor vendor, String songId) {
      return gatewayFor(vendor).fetchLyrics(songId);
   }

   public static CompletableFuture<AccountProfile> verifyAccount() {
      MusicVendor vendor = current;
      String cacheKey = vendor.tag + ":profile";
      if (!FeatureSwitch.freeOnly) {
         AccountProfile cached = BusinessCache.get(BusinessCache.Group.PROFILE, cacheKey, AccountProfile.class);
         if (cached != null && cached.active()) {
            return CompletableFuture.completedFuture(
                  vipProbe ? cached : AccountProfile.copyWithoutNote(cached));
         }
      }
      return gateway().verifyAccount().thenApply(p -> {
         // 只缓存成功登录档案；失败 / 未登录 / 风控结果不缓存，避免掩盖登录态变化。
         if (!FeatureSwitch.freeOnly && p != null && p.active()) {
            BusinessCache.put(BusinessCache.Group.PROFILE, cacheKey, p);
         }
         return vipProbe ? p : AccountProfile.copyWithoutNote(p);
      });
   }

   public static CompletableFuture<AccountProfile> importCredential(String raw) {
      MusicVendor vendor = current;
      return gateway().importCredential(raw).thenApply(p -> {
         // 新凭证成功后旧账号下的歌单、歌曲与档案全部失效，整组清除。
         BusinessCache.clearGroup(BusinessCache.Group.PLAYLISTS, vendor);
         BusinessCache.clearGroup(BusinessCache.Group.PLAYLIST_SONGS, vendor);
         BusinessCache.clearGroup(BusinessCache.Group.PROFILE, vendor);
         return vipProbe ? p : AccountProfile.copyWithoutNote(p);
      });
   }

   public static CompletableFuture<AccountProfile> signInByPassword(String account, String password) {
      MusicVendor vendor = current;
      return gateway().signInByPassword(account, password).thenApply(p -> {
         BusinessCache.clearGroup(BusinessCache.Group.PLAYLISTS, vendor);
         BusinessCache.clearGroup(BusinessCache.Group.PLAYLIST_SONGS, vendor);
         BusinessCache.clearGroup(BusinessCache.Group.PROFILE, vendor);
         return vipProbe ? p : AccountProfile.copyWithoutNote(p);
      });
   }

   public static void signOut() {
      BusinessCache.clearVendor(current);
      gateway().signOut();
      persist();
   }

   public static VendorGateway.QrInit createQr() throws Exception {
      return gateway().createQr();
   }

   public static VendorGateway.QrPoll pollQr(String sessionKey) throws Exception {
      return gateway().pollQr(sessionKey);
   }

   /**
    * 代理刷新占位（三端客户端启动时调用，保持接口兼容）。
    * 凭证 / 账号通道始终直连；音频 CDN 与封面下载由各自通道按 AudioBridgeOptions 显式挂代理。
    */
   public static void syncProxy() {
   }

   public static boolean vipProbeEnabled() {
      return vipProbe;
   }

   public static void setVipProbeEnabled(boolean on) {
      vipProbe = on;
      VendorGateway g = gatewayFor(MusicVendor.KUGOU);
      if (g instanceof KugouGateway) {
         KugouGateway kg = (KugouGateway) g;
         kg.setVipProbe(on);
      }
      persist();
   }

   /** 保存酷狗完整设备指纹（可手动粘贴酷狗客户端指纹覆盖；空值保留原值）。 */
   public static void setFingerprint(String dfid, String mid, String guid, String mac, String webgl) {
      VendorGateway g = gatewayFor(MusicVendor.KUGOU);
      if (g instanceof KugouGateway) {
         KugouGateway kg = (KugouGateway) g;
         kg.setFingerprint(dfid, mid, guid, mac, webgl);
         persist();
      }
   }

   /** 当前酷狗设备指纹：[dfid, mid, guid, mac, webgl]。 */
   public static String[] fingerprint() {
      VendorGateway g = gatewayFor(MusicVendor.KUGOU);
      if (g instanceof KugouGateway) {
         KugouGateway kg = (KugouGateway) g;
         return new String[]{kg.dfid(), kg.mid(), kg.guid(), kg.mac(), kg.webglHash()};
      }
      return new String[]{"", "", "", "", ""};
   }

   /**
    * 生成/补齐酷狗设备指纹并落盘（模组自包含，不依赖任何外部软件）。
    *
    * <p>调用方必须是用户的明确动作（点击"获取设备指纹"、确认开启 VIP 显示），
    * 不得在打开界面或启动时静默调用：生成并保存设备标识属于需要用户同意的采集行为。</p>
    */
   public static boolean ensureLocalFingerprint() {
      VendorGateway g = gatewayFor(MusicVendor.KUGOU);
      if (!(g instanceof KugouGateway)) {
         return false;
      }
      KugouGateway kg = (KugouGateway) g;
      try {
         kg.ensureDeviceFingerprint();
         // 用户已授权生成本机指纹，此后可用于 VIP 校验（T-01B 的可信来源之一）。
         kg.markFingerprintTrusted();
         persist();
         return true;
      } catch (Exception e) {
         return false;
      }
   }

   // ---------------- 持久化 ----------------

   private static void load() {
      FAILED_FIELDS.clear();
      boolean migrated = false;
      if (!Files.isRegularFile(SESSIONS_FILE)) {
         return;
      }
      try (BufferedReader reader = Files.newBufferedReader(SESSIONS_FILE, StandardCharsets.UTF_8)) {
         Properties p = new Properties();
         p.load(reader);
         current = MusicVendor.byTag(p.getProperty("active", "netease"));
         String vc = p.getProperty("vipcheck", "off");
         // 一次性复位：仅当已存 schema < 3 时重置为关。
         // 写死 3 而非与当前 VIP_SCHEMA 比较：降级装回旧 jar(2)、或将来升到 4/5，
         // 都不得再触发迁移，否则会把用户手动开启的 on 静默覆盖为 off。
         int storedSchema = 0;
         try { storedSchema = Integer.parseInt(p.getProperty(VIP_SCHEMA_KEY, "0").trim()); }
         catch (NumberFormatException ignored) { }
         if (storedSchema < 3) {
            vc = "off";
            migrated = true;
         }
         vipProbe = !"off".equalsIgnoreCase(vc);
         VendorGateway ka = gatewayFor(MusicVendor.KUGOU);
         if (ka instanceof KugouGateway) {
            KugouGateway kg0 = (KugouGateway) ka;
            kg0.setVipProbe(vipProbe);
         }
         for (MusicVendor t : MusicVendor.values()) {
            String cred = decryptProperty(p, t.tag + ".credentialEnc");
            if (cred.codePoints().allMatch(__cp -> Character.isWhitespace(__cp))) {
               continue;
            }
            try {
               VendorGateway a = gatewayFor(t);
               if (a instanceof KugouGateway) {
                  KugouGateway kg = (KugouGateway) a;
                  String[] parts = cred.split(";");
                  String tk = "";
                  String uid = "";
                  String nick = "";
                  String dfid = "";
                  for (String part : parts) {
                     int eq = part.indexOf('=');
                     if (eq > 0) {
                        String k = part.substring(0, eq).trim();
                        String v = part.substring(eq + 1).trim();
                        if (k.equals("token")) {
                           tk = v;
                        } else if (k.equals("userid")) {
                           uid = v;
                        } else if (k.equals("nickname")) {
                           nick = v;
                        } else if (k.equals("dfid")) {
                           dfid = v;
                        }
                     }
                  }
                  kg.restoreSession(tk, uid, nick, dfid);
                  String fpMid = decryptProperty(p, t.tag + ".fp_midEnc");
                  String fpGuid = decryptProperty(p, t.tag + ".fp_guidEnc");
                  String fpMac = decryptProperty(p, t.tag + ".fp_macEnc");
                  String fpWebgl = decryptProperty(p, t.tag + ".fp_webglEnc");
                  if (!fpMid.codePoints().allMatch(__cp -> Character.isWhitespace(__cp)) || !fpGuid.codePoints().allMatch(__cp -> Character.isWhitespace(__cp)) || !fpMac.codePoints().allMatch(__cp -> Character.isWhitespace(__cp)) || !fpWebgl.codePoints().allMatch(__cp -> Character.isWhitespace(__cp))) {
                     kg.restoreFingerprint(dfid, fpMid, fpGuid, fpMac, fpWebgl, vipProbe);
                  }
                  kg.setVipProbe(vipProbe);
               } else if (a instanceof QQMusicGateway) {
                  QQMusicGateway qq = (QQMusicGateway) a;
                  qq.restoreSession(cred);
               }
            } catch (Exception e) {
               TraceLog.warn("恢复平台会话失败：{}", t.tag, e);
            }
         }
      } catch (Exception e) {
         TraceLog.warn("无法读取平台登录状态", e);
      }
      if (migrated) {
         persist();
      }
   }


   /**
    * 解密一个凭证/指纹字段：只接受 YNV1 新格式；解密失败进 FAILED_FIELDS，
    * persist 保留磁盘原值，绝不覆盖（W9）。
    * purpose/recordId 从字段名稳定推导，跨版本不变。
    */
   private static String decryptProperty(Properties p, String encKey) {
      String enc = p.getProperty(encKey, "");
      String recordId = encKey.endsWith("Enc") ? encKey.substring(0, encKey.length() - 3) : encKey;
      String purpose = recordId.endsWith(".credential") ? "credential" : "fingerprint";
      if (enc.codePoints().allMatch(__cp -> Character.isWhitespace(__cp))) {
         return "";
      }
      LocalVault vault;
      try {
         vault = VaultHub.instance();
      } catch (Exception e) {
         FAILED_FIELDS.add(encKey);
         TraceLog.warn("保险箱不可用，字段保留原值：{}", encKey);
         return "";
      }
      try {
         return vault.decrypt(enc, purpose, recordId);
      } catch (Exception e) {
         FAILED_FIELDS.add(encKey);
         TraceLog.warn("凭据与本机不匹配或已损坏，请重新登录：{}", encKey);
         return "";
      }
   }

   private static String encrypt(String plain, String purpose, String recordId) {
      if (plain.codePoints().allMatch(__cp -> Character.isWhitespace(__cp))) {
         return "";
      }
      try {
         return VaultHub.instance().encrypt(plain, purpose, recordId);
      } catch (Exception e) {
         TraceLog.warn("凭证加密失败，字段不会写入");
         return "";
      }
   }

   private static void persist() {
      try {
         Files.createDirectories(SESSIONS_FILE.getParent());
         // 只有保险箱不可用时凭证/指纹才会被静默丢弃，这里显式留痕。
         boolean vaultReady;
         try {
            vaultReady = VaultHub.instance() != null;
         } catch (Exception vaultUnavailable) {
            vaultReady = false;
         }
         if (!vaultReady) {
            TraceLog.warn("保险箱不可用，平台会话与设备指纹不会写入磁盘（重启后需重新登录）");
         }
         Properties p = new Properties();
         if (Files.isRegularFile(SESSIONS_FILE)) {
            try (BufferedReader rd = Files.newBufferedReader(SESSIONS_FILE, StandardCharsets.UTF_8)) {
               p.load(rd);   // 保留 FAILED_FIELDS 的磁盘原值，避免解密失败被覆盖（W9）
            } catch (Exception ignored) {
            }
         }
         p.setProperty("active", current.tag);
         p.setProperty("vipcheck", vipProbe ? "on" : "off");
         p.setProperty(VIP_SCHEMA_KEY, VIP_SCHEMA);
         for (MusicVendor t : MusicVendor.values()) {
            VendorGateway a = gatewayFor(t);
            String cred = "";
            if (a instanceof KugouGateway) {
               KugouGateway kg = (KugouGateway) a;
               cred = "token=" + kg.token() + ";userid=" + kg.userId()
                     + ";nickname=" + kg.accountName() + ";dfid=" + kg.dfid();
                     // 凭证存在标志：平台返回了真实凭证（未登录时 gateway 为空，此处不会进入）。
                     if (kg.token() != null && !kg.token().isEmpty()) {
                     }
               // 落盘条件：指纹可信 —— 手动粘贴、用户确认开启 VIP 时授权生成、或平台 register_dev 下发。
               // 随机生成的指纹不落盘，避免「未同意即采集」与「随机值落盘→读回洗成可信」（T-01B）。
               // dfid 已随上面的 credential 串保存，登录态不依赖这些键。
               if (kg.fingerprintTrusted()) {
                  // W9：解密失败的指纹字段保留磁盘原值，绝不被空串覆盖
                  if (!FAILED_FIELDS.contains(t.tag + ".fp_midEnc")) {
                     p.setProperty(t.tag + ".fp_midEnc", encrypt(kg.mid(), "fingerprint", t.tag + ".fp_mid"));
                  }
                  // W9：解密失败的指纹字段保留磁盘原值，绝不被空串覆盖
                  if (!FAILED_FIELDS.contains(t.tag + ".fp_guidEnc")) {
                     p.setProperty(t.tag + ".fp_guidEnc", encrypt(kg.guid(), "fingerprint", t.tag + ".fp_guid"));
                  }
                  // W9：解密失败的指纹字段保留磁盘原值，绝不被空串覆盖
                  if (!FAILED_FIELDS.contains(t.tag + ".fp_macEnc")) {
                     p.setProperty(t.tag + ".fp_macEnc", encrypt(kg.mac(), "fingerprint", t.tag + ".fp_mac"));
                  }
                  // W9：解密失败的指纹字段保留磁盘原值，绝不被空串覆盖
                  if (!FAILED_FIELDS.contains(t.tag + ".fp_webglEnc")) {
                     p.setProperty(t.tag + ".fp_webglEnc", encrypt(kg.webglHash(), "fingerprint", t.tag + ".fp_webgl"));
                  }
               }
            } else if (a instanceof QQMusicGateway) {
               QQMusicGateway qq = (QQMusicGateway) a;
               // QQ 凭证即原始 Cookie 字符串（含 uin / qm_keyst / qqmusic_key 等），本地密钥加密存储
               cred = qq.cookieSnapshot();
               if (cred != null && !cred.isEmpty()) {
               }
            }
            // W9：解密失败的凭证字段保留磁盘原值（p.load 已读回），绝不被空串覆盖
            if (!FAILED_FIELDS.contains(t.tag + ".credentialEnc")) {
               p.setProperty(t.tag + ".credentialEnc", encrypt(cred, "credential", t.tag + ".credential"));
               p.remove(t.tag + ".credential");   // 明文键迁移后移除（失败字段的 Enc 已由 p.load 保留）
            }
         }
         java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
         try (java.io.OutputStreamWriter writer = new java.io.OutputStreamWriter(bos, StandardCharsets.UTF_8)) {
            p.store(writer, "yunyy platform sessions - encrypted with vault, keep private");
         }
         VaultHub.atomicWrite(SESSIONS_FILE, bos.toByteArray());
         FileSecurity.hardenFile(SESSIONS_FILE);
         FileSecurity.hardenDirectory(SESSIONS_FILE.getParent());
      } catch (IOException e) {
         TraceLog.warn("保存平台登录状态失败", e);
      }
   }
}
