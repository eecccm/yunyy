/*
 * Copyright (C) 2026 eecccm
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * As a special exception, the copyright holders give you permission to link this program with the Minecraft client and server, and to distribute the resulting combined work under the terms of your choice, provided that the terms of the GNU General Public License are also met for the parts of the program that are not linked with the Minecraft client and server.
 *
 * 本文件由 eecccm 与 AI 协作完成。
 */

package com.eecccm.yunyy.core.util;

import java.util.concurrent.CompletableFuture;

/**
 * {@link CompletableFuture} 的兼容性辅助方法。
 *
 * <p>{@code CompletableFuture.failedFuture} 是 Java 9 才引入的 API，而本模组的 core 层要保证 Java 8
 * 可编译与可加载（见 README 的分层说明）。这里用「先建一个未完成的 future，再让它异常结束」的等价写法，
 * 语义与 {@code failedFuture} 完全一致：返回的 future 已处于异常完成状态，不抛出，交给调用方链式处理。
 */
public final class Futures {

   private Futures() {
   }

   /**
    * 返回一个已用指定异常完成的 future，等价于 Java 9 的 {@code com.eecccm.yunyy.core.util.Futures.failed(cause)}。
    */
   public static <T> CompletableFuture<T> failed(Throwable cause) {
      CompletableFuture<T> future = new CompletableFuture<T>();
      future.completeExceptionally(cause);
      return future;
   }
}
