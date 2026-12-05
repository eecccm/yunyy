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

package com.eecccm.yunyy.core.model;

/**
 * 歌单的概要信息。
 *
 * @param folderId   平台内歌单唯一标识
 * @param folderName 歌单名称
 * @param songCount  歌单歌曲数（平台侧统计）
 */
public final class PlaylistFolder {
   private final String folderId;
   private final String folderName;
   private final int songCount;

   public PlaylistFolder(String folderId, String folderName, int songCount) {
      this.folderId = folderId;
      this.folderName = folderName;
      this.songCount = songCount;
   }

   public String folderId() {
      return folderId;
   }
   public String folderName() {
      return folderName;
   }
   public int songCount() {
      return songCount;
   }

   @Override
   public boolean equals(Object other) {
      if (this == other) {
         return true;
      }
      if (other == null || getClass() != other.getClass()) {
         return false;
      }
      PlaylistFolder that = (PlaylistFolder) other;
      return java.util.Objects.equals(folderId, that.folderId) && java.util.Objects.equals(folderName, that.folderName) && songCount == that.songCount;
   }

   @Override
   public int hashCode() {
      return java.util.Objects.hash(folderId, folderName, songCount);
   }

   @Override
   public String toString() {
      return "PlaylistFolder(" + "folderId=" + folderId + ", " + "folderName=" + folderName + ", " + "songCount=" + songCount + ")";
   }
}
