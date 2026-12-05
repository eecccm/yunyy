# -*- coding: utf-8 -*-
"""把 zhengli/common 层源码从 Java 16 语言级别降到 Java 8（eecccm 与 AI 协作）。

一次性、可重复运行（幂等：已转换过的文件不会再动）。
只做语法/API 等价替换，不改业务逻辑。

覆盖的 Java 9+ 阻断项：
  - String.isBlank()（11）           -> codePoints().allMatch(Character::isWhitespace)
  - Stream.toList()（16）            -> collect(Collectors.toList())
  - Files.readString/writeString（11）-> readAllBytes / write
  - List.of / Set.of / Map.of（9）    -> Collections.empty* / singleton* / unmodifiable*
  - List.copyOf（10）                -> Collections.unmodifiableList(new ArrayList<>(x))
  - URLEncoder.encode(s, Charset)（10）-> SecretCipher.urlEncode(s)
  - String.formatted（15）           -> String.format
  - ProxySelector.of（9）            -> ProxySelector 子类（tools/Java8ProxySelector 内联）
  - CompletableFuture.failedFuture（9）-> Futures.failed
  - record（16）                     -> final class（显式构造器 + 访问器 + equals/hashCode/toString）
  - instanceof 模式匹配（16）         -> 显式转换
  - switch 表达式 / 箭头 case（14）    -> 语句 switch
"""
import glob
import os
import re

ROOT = r"C:/Users/Administrator/Desktop/cloudmusic-sync-1.2/work/zhengli/common/src/main/java"
FILES = sorted(glob.glob(os.path.join(ROOT, "**", "*.java"), recursive=True))

# ------------------------------------------------------------------ 通用替换
# lambda 形参用独特名字，避免与外层已有变量（如 StringBuilder c）冲突。
SIMPLE = [
    # String.isBlank() 是 Java 11；String.codePoints() 是 Java 8，语义等价（空串亦为 blank）。
    # ⚠ 形参名必须独特：早期用 c，与 KugouGateway.deviceCookie() 里的 StringBuilder c 冲突。
    (".isBlank()", ".codePoints().allMatch(__cp -> Character.isWhitespace(__cp))"),
    # Stream.toList() 是 Java 16；负向前瞻避免误伤 Collectors.toList()
    (re.compile(r"(?<!Collectors)\.toList\(\)"),
     ".collect(java.util.stream.Collectors.toList())"),
    # Files.readString/writeString 是 Java 11
    (re.compile(r"Files\.readString\((\w+), StandardCharsets\.UTF_8\)"),
     r"new String(Files.readAllBytes(\1), StandardCharsets.UTF_8)"),
    (re.compile(r"Files\.writeString\((\w+), (\w+), StandardCharsets\.UTF_8\)"),
     r"Files.write(\1, \2.getBytes(StandardCharsets.UTF_8))"),
    # 集合工厂（Java 9）
    ("List.of()", "java.util.Collections.emptyList()"),
    ("List.of(entry)", "java.util.Collections.singletonList(entry)"),
    ("Map.of()", "java.util.Collections.emptyMap()"),
    ('Set.of("MUSIC_U", "MUSIC_A", "__csrf", "NMTID", "__remember_me")',
     'java.util.Collections.unmodifiableSet(new java.util.HashSet<String>('
     'java.util.Arrays.asList("MUSIC_U", "MUSIC_A", "__csrf", "NMTID", "__remember_me")))'),
    ("Set.of(20017, 20018, 20006, 8821)",
     "java.util.Collections.unmodifiableSet(new java.util.HashSet<Integer>("
     "java.util.Arrays.asList(20017, 20018, 20006, 8821)))"),
    # List.copyOf 是 Java 10：语义是「不可变副本」，且对 null 元素抛 NPE。
    # 等价替换：先拷贝再包不可变视图（与 copyOf 一样不共享底层数组）。
    (re.compile(r"\bList\.copyOf\(([^()]*(?:\([^()]*\))?[^()]*)\)"),
     r"java.util.Collections.unmodifiableList(new java.util.ArrayList<>(\1))"),
    # URLEncoder.encode(String, Charset) 是 Java 10，Java 8 的重载会抛受检异常。
    # 项目已有 SecretCipher.urlEncode(String)（内部同一调用 + null 保护），直接复用。
    (re.compile(r"URLEncoder\.encode\(([^;]*?), StandardCharsets\.UTF_8\)"),
     r"com.eecccm.yunyy.core.crypto.SecretCipher.urlEncode(\1)"),
    # String.formatted 是 Java 15。参数允许包含一层括号（如 RANDOM.nextInt(10000)），
    # 但不能贪婪吞掉外层调用的右括号，否则会多出一个 ")"。
    (re.compile(r'"([^"\\]*)"\.formatted\(((?:[^();]|\([^();]*\))*)\)'),
     r'String.format("\1", \2)'),
    # CompletableFuture.failedFuture 是 Java 9
    ("CompletableFuture.failedFuture(", "com.eecccm.yunyy.core.util.Futures.failed("),
]

# ProxySelector.of 的结果必须挂在可复用的类型上；Java 8 用匿名子类。
PROXY_OF = re.compile(
    r"(?m)^(?P<ind>[ \t]*)return ProxySelector\.of\(InetSocketAddress\.createUnresolved\((?P<h>\w+), (?P<p>\w+)\)\);")

PROXY_REPL = """%(ind)sreturn new ProxySelector() {
%(ind)s   @Override
%(ind)s   public java.util.List<Proxy> select(java.net.URI uri) {
%(ind)s      return java.util.Collections.singletonList(
%(ind)s            new Proxy(Proxy.Type.HTTP, InetSocketAddress.createUnresolved(%(h)s, %(p)s)));
%(ind)s   }
%(ind)s
%(ind)s   @Override
%(ind)s   public void connectFailed(java.net.URI uri, java.net.SocketAddress address, java.io.IOException failure) {
%(ind)s      TraceLog.warn("音频代理不可用，已跳过：" + address, failure);
%(ind)s   }
%(ind)s};"""

# SecretCipher.urlEncode 是 URLEncoder 的唯一封装点，必须自己改成 Java 8 能编译的形态：
# Java 8 只有 encode(String, String)，且声明抛出 UnsupportedEncodingException。
SECRET_OLD = """   public static String urlEncode(String value) {
      return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
   }"""
SECRET_NEW = """   public static String urlEncode(String value) {
      try {
         return URLEncoder.encode(value == null ? "" : value, "UTF-8");
      } catch (UnsupportedEncodingException impossible) {
         // UTF-8 是 JVM 规范强制支持的编码，这个分支不可达。
         throw new IllegalStateException(impossible);
      }
   }"""

# ------------------------------------------------------------------ instanceof 模式匹配
# 正向：if (expr instanceof Type var) {  /  } else if (expr instanceof Type var) {
POS = re.compile(
    r"(?m)^(?P<ind>[ \t]*)(?P<pre>(?:\}\s*)?(?:else\s+)?if\s*)"
    r"\((?P<e>[A-Za-z_]\w*)\s+instanceof\s+(?P<T>[A-Za-z_]\w*)\s+(?P<v>[A-Za-z_]\w*)\)\s*\{")


def pos_repl(m):
    ind = m.group("ind")
    return (ind + m.group("pre") + "(" + m.group("e") + " instanceof " + m.group("T") + ") {\n"
            + ind + "   " + m.group("T") + " " + m.group("v") + " = (" + m.group("T") + ") "
            + m.group("e") + ";")


# 负向早返回：if (!(g instanceof KugouGateway kg)) { return false; }
NEG = re.compile(
    r"(?m)^(?P<ind>[ \t]*)if \(!\((?P<e>\w+) instanceof (?P<T>\w+) (?P<v>\w+)\)\) \{\n"
    r"(?P<i2>[ \t]*)return false;\n(?P<i3>[ \t]*)\}")


def neg_repl(m):
    ind, e, T, v = m.group("ind"), m.group("e"), m.group("T"), m.group("v")
    return (ind + "if (!(" + e + " instanceof " + T + ")) {\n"
            + m.group("i2") + "return false;\n" + m.group("i3") + "}\n"
            + ind + T + " " + v + " = (" + T + ") " + e + ";")


# ------------------------------------------------------------------ switch 表达式
SW_MILLIS_OLD = """               millis = switch (fraction.length()) {
                  case 1 -> Long.parseLong(fraction) * 100L;
                  case 2 -> Long.parseLong(fraction) * 10L;
                  default -> Long.parseLong(fraction.substring(0, 3));
               };"""
SW_MILLIS_NEW = """               switch (fraction.length()) {
                  case 1:
                     millis = Long.parseLong(fraction) * 100L;
                     break;
                  case 2:
                     millis = Long.parseLong(fraction) * 10L;
                     break;
                  default:
                     millis = Long.parseLong(fraction.substring(0, 3));
                     break;
               }"""

SW_QR_OLD = """      PollResult result = switch (code) {
         case 801 -> PollResult.waiting();
         case 802 -> PollResult.scanned();
         case 803 -> PollResult.success(cookieLine());
         case 800 -> PollResult.expired();
         default -> PollResult.failed(VendorError.UNKNOWN);
      };"""
SW_QR_NEW = """      PollResult result;
      switch (code) {
         case 801:
            result = PollResult.waiting();
            break;
         case 802:
            result = PollResult.scanned();
            break;
         case 803:
            result = PollResult.success(cookieLine());
            break;
         case 800:
            result = PollResult.expired();
            break;
         default:
            result = PollResult.failed(VendorError.UNKNOWN);
            break;
      }"""

SW_GW_OLD = """      return GATEWAYS.computeIfAbsent(vendor, v -> switch (v) {
         case NETEASE -> new NeteaseGateway();
         case KUGOU -> new KugouGateway(MusicVendor.KUGOU);
         case QQ -> new QQMusicGateway(MusicVendor.QQ);
      });"""
SW_GW_NEW = """      return GATEWAYS.computeIfAbsent(vendor, v -> {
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
      });"""

# ------------------------------------------------------------------ record -> class
HEAD = re.compile(
    r"(?m)^(?P<indent>[ \t]*)(?P<mods>(?:(?:public|private|protected|static|final|abstract|strictfp)\s+)*)"
    r"record\s+(?P<name>[A-Za-z_]\w*)(?P<gen><[^>]*>)?\s*\(")

PRIMITIVES = {"int", "long", "boolean", "short", "byte", "char", "float", "double"}


def match_brace(text, start):
    """text[start]=='{'，返回配对 '}' 的下标（忽略字符串/字符/注释）。"""
    depth, i, n = 0, start, len(text)
    while i < n:
        c = text[i]
        if c == '"' or c == "'":
            q, i = c, i + 1
            while i < n:
                if text[i] == "\\":
                    i += 2
                    continue
                if text[i] == q:
                    i += 1
                    break
                i += 1
            continue
        if c == "/" and i + 1 < n and text[i + 1] == "/":
            j = text.find("\n", i)
            i = n if j < 0 else j
            continue
        if c == "/" and i + 1 < n and text[i + 1] == "*":
            j = text.find("*/", i + 2)
            i = n if j < 0 else j + 2
            continue
        if c == "{":
            depth += 1
        elif c == "}":
            depth -= 1
            if depth == 0:
                return i
        i += 1
    return -1


def split_params(params):
    """按顶层逗号拆 record 组件，返回 [(type, name), ...]。"""
    out, depth, cur = [], 0, ""
    for ch in params:
        if ch in "(<[":
            depth += 1
        elif ch in ")>]":
            depth -= 1
        if ch == "," and depth == 0:
            out.append(cur.strip())
            cur = ""
        else:
            cur += ch
    if cur.strip():
        out.append(cur.strip())
    comps = []
    for item in out:
        item = re.sub(r"@\w+(\([^)]*\))?\s*", "", item).strip()
        parts = item.rsplit(None, 1)
        if len(parts) != 2:
            continue
        typ, name = parts[0].strip(), parts[1].strip()
        # 去掉可变参数标记，保留数组语义
        if name.endswith("..."):
            name = name[:-3]
            typ = typ + "[]"
        comps.append((typ, name))
    return comps


def convert_records(text):
    """把 record 声明原地改写成等价 final class，返回 (新文本, 转换个数)。"""
    count, pos = 0, 0
    while True:
        m = HEAD.search(text, pos)
        if not m:
            break
        name = m.group("name")
        gen = m.group("gen") or ""
        indent = m.group("indent")
        mods = m.group("mods").strip()
        open_paren = m.end() - 1
        # 找到组件列表的收尾 ')'
        depth, i = 0, open_paren
        while i < len(text):
            c = text[i]
            if c == '"' or c == "'":
                q, i = c, i + 1
                while i < len(text):
                    if text[i] == "\\":
                        i += 2
                        continue
                    if text[i] == q:
                        break
                    i += 1
            elif c == "(":
                depth += 1
            elif c == ")":
                depth -= 1
                if depth == 0:
                    break
            i += 1
        params = text[open_paren + 1:i]
        # 组件列表后允许显式 implements / 空白，然后是 '{'
        j = i + 1
        while j < len(text) and text[j] in " \t\r\n":
            j += 1
        impl = ""
        if text.startswith("implements", j):
            k = text.find("{", j)
            impl = " " + text[j:k].strip()
            j = k
        if j >= len(text) or text[j] != "{":
            pos = i + 1
            continue
        close = match_brace(text, j)
        if close < 0:
            pos = i + 1
            continue
        body = text[j + 1:close]
        comps = split_params(params)
        nested = indent != ""
        cls_mods = []
        for w in mods.split():
            if w != "record":
                cls_mods.append(w)
        if "public" not in cls_mods and "private" not in cls_mods and "protected" not in cls_mods:
            cls_mods.insert(0, "public" if nested else "public")
        if nested and "static" not in cls_mods:
            cls_mods.append("static")
        if "final" not in cls_mods and "abstract" not in cls_mods:
            cls_mods.append("final")
        mods_str = " ".join(cls_mods)

        # 紧凑构造器：public Name { ... }  -> 并入显式构造器体
        compact = re.search(
            r"(?m)^(?P<ind>[ \t]*)(?:public\s+|private\s+|protected\s+)?" + re.escape(name) + r"\s*\{",
            body)
        compact_body = ""
        if compact:
            cstart = body.index("{", compact.end() - 1)
            cclose = match_brace(body, cstart)
            compact_body = body[cstart + 1:cclose]
            body = body[:compact.start()] + body[cclose + 1:]

        fields, ctor_params, ctor_assigns, accessors = [], [], [], []
        for typ, fname in comps:
            fields.append(indent + "   private final %s %s;" % (typ, fname))
            ctor_params.append("%s %s" % (typ, fname))
            ctor_assigns.append(indent + "      this.%s = %s;" % (fname, fname))
            accessors.append(
                indent + "   public %s %s() {\n%s      return %s;\n%s   }" % (typ, fname, indent, fname, indent))

        eq = []
        eq.append(indent + "   @Override")
        eq.append(indent + "   public boolean equals(Object other) {")
        eq.append(indent + "      if (this == other) {")
        eq.append(indent + "         return true;")
        eq.append(indent + "      }")
        eq.append(indent + "      if (other == null || getClass() != other.getClass()) {")
        eq.append(indent + "         return false;")
        eq.append(indent + "      }")
        if comps:
            # 泛型类必须用 <?> 通配转换，裸类型会触发 [rawtypes] 警告；
            # 非泛型类保持原样转换，语义与 record 自动生成的 equals 一致。
            that_type = (name + "<?>") if gen else name
            eq.append(indent + "      %s that = (%s) other;" % (that_type, that_type))
            conds = []
            for typ, fname in comps:
                if typ in PRIMITIVES:
                    if typ == "float":
                        conds.append("Float.compare(that.%s, %s) == 0" % (fname, fname))
                    elif typ == "double":
                        conds.append("Double.compare(that.%s, %s) == 0" % (fname, fname))
                    else:
                        conds.append("%s == that.%s" % (fname, fname))
                else:
                    conds.append("java.util.Objects.equals(%s, that.%s)" % (fname, fname))
            eq.append(indent + "      return " + " && ".join(conds) + ";")
        else:
            eq.append(indent + "      return true;")
        eq.append(indent + "   }")

        hc = []
        hc.append(indent + "   @Override")
        hc.append(indent + "   public int hashCode() {")
        if comps:
            hc.append(indent + "      return java.util.Objects.hash("
                      + ", ".join(f for _, f in comps) + ");")
        else:
            hc.append(indent + "      return 0;")
        hc.append(indent + "   }")

        ts = []
        ts.append(indent + "   @Override")
        ts.append(indent + "   public String toString() {")
        if comps:
            parts = " + \", \" + ".join(
                ['"%s=" + %s' % (f, f) for _, f in comps])
            ts.append(indent + "      return \"%s(\" + %s + \")\";" % (name, parts))
        else:
            ts.append(indent + "      return \"%s()\";" % name)
        ts.append(indent + "   }")

        pieces = [indent + mods_str + " class " + name + gen + impl + " {"]
        pieces.extend(fields)
        if fields:
            pieces.append("")
        pieces.append(indent + "   public " + name + "(" + ", ".join(ctor_params) + ") {")
        if compact_body.strip():
            for line in compact_body.strip("\n").splitlines():
                pieces.append(line)
        pieces.extend(ctor_assigns)
        pieces.append(indent + "   }")
        if accessors:
            pieces.append("")
            pieces.extend(accessors)
        pieces.append("")
        pieces.extend(eq)
        pieces.append("")
        pieces.extend(hc)
        pieces.append("")
        pieces.extend(ts)
        if body.strip():
            pieces.append(body.rstrip("\n"))
        pieces.append(indent + "}")
        new_decl = "\n".join(pieces)
        text = text[:m.start()] + new_decl + text[close + 1:]
        count += 1
        pos = m.start() + len(new_decl)
    return text, count


# ------------------------------------------------------------------ 主流程
changed = []
records_total = 0
for path in FILES:
    with open(path, "r", encoding="utf-8") as f:
        orig = f.read()
    text = orig
    is_secret = os.path.basename(path) == "SecretCipher.java"
    for pat, rep in SIMPLE:
        # SecretCipher.urlEncode 自身就是 URLEncoder 的封装；替换成自己会变成无限递归，
        # 该文件单独处理（改成 Java 8 的 String 编码重载 + 受检异常兜底）。
        if is_secret and "SecretCipher.urlEncode" in str(rep):
            continue
        text = pat.sub(rep, text) if hasattr(pat, "sub") else text.replace(pat, rep)
    text = PROXY_OF.sub(
        lambda m: PROXY_REPL % {"ind": m.group("ind"), "h": m.group("h"), "p": m.group("p")}, text)
    text = POS.sub(pos_repl, text)
    text = NEG.sub(neg_repl, text)
    text = text.replace(SW_MILLIS_OLD, SW_MILLIS_NEW)
    text = text.replace(SW_QR_OLD, SW_QR_NEW)
    text = text.replace(SW_GW_OLD, SW_GW_NEW)
    if is_secret:
        text = text.replace(SECRET_OLD, SECRET_NEW)
        if "import java.io.UnsupportedEncodingException;" not in text:
            text = text.replace("import java.math.BigInteger;",
                                "import java.io.UnsupportedEncodingException;\nimport java.math.BigInteger;")
    text, n = convert_records(text)
    records_total += n
    if text != orig:
        with open(path, "w", encoding="utf-8", newline="\n") as f:
            f.write(text)
        changed.append(os.path.relpath(path, ROOT).replace("\\", "/"))

print("files:", len(FILES), " records converted:", records_total, " changed:", len(changed))
for c in changed:
    print("  ", c)
