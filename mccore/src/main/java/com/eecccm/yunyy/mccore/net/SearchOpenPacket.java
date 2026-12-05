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

package com.eecccm.yunyy.mccore.net;
import com.eecccm.yunyy.mccore.util.PacketIds;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;

public final class SearchOpenPacket implements CustomPacketPayload {
   private final String query;
   private final String provider;

   public SearchOpenPacket(String query, String provider) {
      query = query == null ? "" : query;
      provider = provider == null ? "netease" : provider;
      this.query = query;
      this.provider = provider;
   
   }

   public String query() {
      return query;
   }
   public String provider() {
      return provider;
   }

   @Override
   public boolean equals(Object other) {
      if (this == other) {
         return true;
      }
      if (other == null || getClass() != other.getClass()) {
         return false;
      }
      SearchOpenPacket that = (SearchOpenPacket) other;
      return java.util.Objects.equals(query, that.query) && java.util.Objects.equals(provider, that.provider);
   }

   @Override
   public int hashCode() {
      return java.util.Objects.hash(query, provider);
   }

   @Override
   public String toString() {
      return "SearchOpenPacket(" + "query=" + query + ", " + "provider=" + provider + ")";
   }

   public static final Type<SearchOpenPacket> TYPE = new Type<>(PacketIds.id("search_open"));
   public static final StreamCodec<RegistryFriendlyByteBuf, SearchOpenPacket> CODEC = StreamCodec.composite(
      ByteBufCodecs.stringUtf8(80), SearchOpenPacket::query,
      ByteBufCodecs.stringUtf8(32), SearchOpenPacket::provider,
      SearchOpenPacket::new
   );



   public SearchOpenPacket(String query) {
      this(query == null ? "" : query, "netease");
   }

   public Type<? extends CustomPacketPayload> type() {
      return TYPE;
   }
}
