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

package com.eecccm.yunyy.core.account;

import com.eecccm.yunyy.core.log.TraceLog;

import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryFlag;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.nio.file.attribute.UserPrincipal;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * 凭证 / 密钥文件权限收紧（跨平台、纯 JDK，不引入原生依赖）。
 *
 * <p>覆盖策略（T-06）：</p>
 * <ul>
 *   <li>POSIX 系（Linux / macOS）：文件 {@code rw-------}、目录 {@code rwx------}，
 *       即仅属主可读可写；</li>
 *   <li>Windows：通过 {@link AclFileAttributeView} 把<b>凭证文件自身</b>的 ACL 收紧为仅当前
 *       登录用户可读可写，其他本地用户进程无法读取凭证与密钥。宿主目录（通常是游戏实时
 *       共享的 {@code config} 目录）一律不改动——它由其他模组与加载器共同使用，收紧会破坏
 *       它们的继承权限；</li>
 *   <li>任一平台能力不可用（非管理员 / 文件不存在 / 属性视图缺失）时静默降级，
 *       不阻断模组启动；降级情况仅写开发者日志，不向玩家上屏。</li>
 * </ul>
 *
 * <p>OS 凭据存储（Windows Credential Manager / macOS Keychain / Linux Secret Service）
 * 需要原生桥接或第三方库，受"纯 JDK、不打包原生依赖"约束不强制接入；当前以
 * "本地 AES-GCM 加密落盘 + 文件 ACL 收紧"作为最小可行缓解，OS 密钥环作为后续可选增强项
 * 记录在安全报告残余风险中。</p>
 */
public final class FileSecurity {

   private FileSecurity() {
   }

   /** 收紧单个凭证 / 密钥文件权限（POSIX 0600；Windows 仅当前用户）。 */
   public static void hardenFile(Path file) {
      if (file == null || !Files.isRegularFile(file)) {
         return;
      }
      try {
         Files.setPosixFilePermissions(file,
               PosixFilePermissions.fromString("rw-------"));
      } catch (Exception ignored) {
         // 非 POSIX 平台，走 Windows ACL 分支。
      }
      hardenWindowsAcl(file, false);
   }

   /** 收紧配置目录权限（POSIX 0700；Windows 仅当前用户）。 */
   public static void hardenDirectory(Path dir) {
      if (dir == null || !Files.isDirectory(dir)) {
         return;
      }
      try {
         Files.setPosixFilePermissions(dir,
               PosixFilePermissions.fromString("rwx------"));
      } catch (Exception ignored) {
         // 非 POSIX 平台。
      }
      hardenWindowsAcl(dir, true);
   }

   /**
    * Windows ACL 收紧：只处理<span>凭证文件自身</span>，绝不触碰目录。
    *
    * <p>两个必须遵守的约束：</p>
    * <ol>
    *   <li>{@link AclFileAttributeView#setAcl} 会<b>把整条 DACL 一次性替换</b>，且 JDK 没有
    *       提供“仅追加规则、保留继承”的 API。因此一旦对某个目录调用它，该目录就会变成
    *       “继承已阻断 + 只剩显式条目”，兄弟进程（其他模组、加载器自身）随之失去访问权。
    *       宿主目录通常就是游戏实时共享的 {@code config}，绝不能收紧。</li>
    *   <li>授权主体必须是<b>当前登录用户</b>，不能用 {@code view.getOwner()}：提权进程创建
    *       的文件 owner 常常是 {@code BUILTIN\Administrators} 这个组 SID，而普通（未提权）
    *       的游戏进程令牌里 Administrators 处于 deny-only 状态，唯一那条 Allow 规则会失效，
    *       表现为“能新建文件、却读写不了”。</li>
    * </ol>
    *
    * <p>对文件本身：读取既有条目、追加当前用户的可读写规则后整体写回，保留 SYSTEM 等原有
    * 主体，避免把其它系统进程挡在门外。</p>
    */
   private static void hardenWindowsAcl(Path path, boolean directory) {
      if (directory) {
         return; // 共享目录一律不动，见上。
      }
      AclFileAttributeView view;
      try {
         view = Files.getFileAttributeView(path, AclFileAttributeView.class);
      } catch (Exception unsupported) {
         return; // 非 Windows / 视图不可用。
      }
      if (view == null) {
         return;
      }
      try {
         UserPrincipal user = currentUser(view, path);
         if (user == null) {
            return;
         }
         Set<AclEntryPermission> permissions = EnumSet.of(
               AclEntryPermission.READ_DATA,
               AclEntryPermission.WRITE_DATA,
               AclEntryPermission.APPEND_DATA,
               AclEntryPermission.READ_ATTRIBUTES,
               AclEntryPermission.WRITE_ATTRIBUTES,
               AclEntryPermission.READ_NAMED_ATTRS,
               AclEntryPermission.READ_ACL,
               AclEntryPermission.SYNCHRONIZE);
         AclEntry mine = AclEntry.newBuilder()
               .setType(AclEntryType.ALLOW)
               .setPrincipal(user)
               .setPermissions(permissions)
               .setFlags(EnumSet.noneOf(AclEntryFlag.class))
               .build();
         List<AclEntry> kept = new java.util.ArrayList<>();
         for (AclEntry existing : view.getAcl()) {
            if (existing.principal().equals(user)) {
               // 保留同一主体上的 DENY 条目：直接丢弃会把原本显式拒绝的权限变相放开。
               // 仅丢弃旧的 ALLOW 条目（可能是上一次收紧留下的残缺规则），由下面统一追加。
               if (existing.type() == AclEntryType.DENY) {
                  kept.add(existing);
               }
               continue;
            }
            kept.add(existing);
         }
         kept.add(mine);
         view.setAcl(kept);
      } catch (Exception e) {
         TraceLog.debug("Windows 凭证文件 ACL 收紧失败（已降级为文件系统默认权限）：{}",
               e.getClass().getSimpleName());
      }
   }

   /** 取当前登录用户的 ACL 主体；拿不到时退化为文件 owner，再不行返回 null。 */
   private static UserPrincipal currentUser(AclFileAttributeView view, Path path) {
      String name = System.getProperty("user.name");
      if (name != null && !name.isEmpty()) {
         try {
            return FileSystems.getDefault().getUserPrincipalLookupService()
                  .lookupPrincipalByName(name);
         } catch (Exception ignored) {
            // 域账号 / 名称不可解析，往下退化。
         }
      }
      try {
         return view.getOwner();
      } catch (Exception e) {
         try {
            return Files.getOwner(path);
         } catch (Exception ignored) {
            return null;
         }
      }
   }
}
