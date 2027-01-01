/*
 * 云音乐（yunyy）— 专属全量日志
 * 由 TraceLog.emit 在脱敏之后调用；latest.log / debug.log 只保留重要行。
 */
package com.eecccm.yunyy.core.log;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPOutputStream;

public final class YunyyFileLog {
   private static final long MAX_BYTES = 5L * 1024 * 1024;
   private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
   private static Path file;
   private static final List<String> pending = new ArrayList<String>();
   private static boolean disabled = false;
   private static int writes;

   private YunyyFileLog() {}

   /** 绑定日志目录；bind 之前的消息先缓冲，绑定后一次性 flush。 */
   public static synchronized String bind(Path logDir) {
      try {
         Files.createDirectories(logDir);
         file = logDir.resolve("yunyy.log");
         rollIfNeeded();
         writeLine("===== yunyy session " + now() + " =====");
         for (String s : pending) { writeLine(s); }
         pending.clear();
         return file.toAbsolutePath().toString();
      } catch (Exception e) {
         return "(yunyy.log unavailable: " + e.getClass().getSimpleName() + ")";
      }
   }

   public static synchronized void append(int level, String message, Throwable thrown) {
      if (disabled) { return; }
      String lvl = level >= LogSink.ERROR ? "ERROR"
                 : level >= LogSink.WARN  ? "WARN"
                 : level >= LogSink.INFO  ? "INFO" : "DEBUG";
      StringBuilder sb = new StringBuilder();
      sb.append('[').append(now()).append("] [").append(lvl).append("] ").append(message);
      if (thrown != null) {
         sb.append(" | ").append(thrown.getClass().getName()).append(": ").append(thrown.getMessage());
      }
      String line = sb.toString();
      if (file == null) {
         pending.add(line);
         if (pending.size() > 5000) { pending.clear(); pending.add("[WARN] 缓冲区溢出，早期日志已丢弃"); }
         return;
      }
      try {
         rollIfNeeded();
         writeLine(line);
      } catch (Exception e) {
         disabled = true;
         pending.add("[ERROR] yunyy.log 写入失败，后续日志仅缓冲: " + e);
      }
   }

   private static String now() { return LocalDateTime.now().format(FMT); }

   private static void writeLine(String s) throws IOException {
      Files.write(file, (s + System.lineSeparator()).getBytes(StandardCharsets.UTF_8),
            StandardOpenOption.CREATE, StandardOpenOption.APPEND);
   }

   private static void rollIfNeeded() throws IOException {
      if (file == null || !Files.exists(file) || Files.size(file) < MAX_BYTES) { return; }
      Path p2 = file.resolveSibling("yunyy.2.log.gz");
      Path p1 = file.resolveSibling("yunyy.1.log.gz");
      Files.deleteIfExists(p2);
      if (Files.exists(p1)) { Files.move(p1, p2, StandardCopyOption.REPLACE_EXISTING); }
      try (OutputStream out = new GZIPOutputStream(Files.newOutputStream(p1));
           InputStream in = Files.newInputStream(file)) {
         byte[] buf = new byte[8192];
         int n;
         while ((n = in.read(buf)) > 0) { out.write(buf, 0, n); }
      }
      Files.delete(file);
      writes = 0;
   }
}
