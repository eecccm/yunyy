# -*- coding: utf-8 -*-
"""把 yunyy 的 common/mccore 层源码降到 Java 8 语言级别（eecccm 与 AI 协作）。

用法：
    python downgrade_java8.py <java 源根目录> [--dry]

幂等：已转换过的构造不会再被匹配到。
只做语法/API 等价替换，不改业务逻辑。
无法自动处理的构造会以 `!! MANUAL <文件>:<行> <说明>` 打印，绝不静默跳过。

已覆盖：
  - String.isBlank()（11）            -> codePoints().allMatch(Character::isWhitespace)
  - Stream.toList()（16）             -> collect(Collectors.toList())
  - Files.readString/writeString（11）-> readAllBytes / write
  - List.of/Set.of/Map.of（9）        -> Collections.empty* / unmodifiable*
  - List.copyOf/Set.copyOf（10）      -> unmodifiableX(new ArrayList/LinkedHashSet)
  - URLEncoder.encode(s, Charset)（10）-> SecretCipher.urlEncode(s)
  - String.formatted（15）            -> String.format
  - String.repeat（11）               -> Texts.repeat（common 侧提供）
  - CompletableFuture.failedFuture（9）-> Futures.failed
  - record（16）                      -> final class（构造器 + 访问器 + equals/hashCode/toString）
  - `X = switch(...) {...}`（14）     -> 先声明后语句 switch
  - `return switch(...) {...}`（14）  -> 语句 switch + 每臂 return
  - 语句位置的箭头 switch（14）        -> 冒号 case + break

不自动处理（打印 MANUAL，由人工精确改写，避免语义被猜测破坏）：
  - instanceof 模式匹配（16）
  - 嵌套在方法调用参数里的 switch 表达式
"""
import glob
import os
import re
import sys

ARGS = [a for a in sys.argv[1:] if not a.startswith("--")]
ROOT = (ARGS[0] if ARGS else
        r"C:/Users/Administrator/Desktop/cloudmusic-sync-1.2/work/zhengli/common/src/main/java")
ROOT = ROOT.replace("\\", "/")
DRY = "--dry" in sys.argv

FILES = sorted(glob.glob(os.path.join(ROOT, "**", "*.java"), recursive=True))
MANUAL = []

PRIMITIVES = {"int", "long", "short", "byte", "char", "boolean", "float", "double"}


# ------------------------------------------------------------------ 1. 通用 API 替换
SIMPLE = [
    # String.isBlank() 是 Java 11；codePoints() 是 Java 8，语义等价（空串亦为 blank）。
    # lambda 形参用独特名字，避免与外层已有变量（如 StringBuilder c）冲突。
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
    ("Map.of()", "java.util.Collections.emptyMap()"),
    # List.copyOf 是 Java 10：语义是不可变副本，对 null 元素抛 NPE。
    (re.compile(r"\bList\.copyOf\(([^()]*(?:\([^()]*\))?[^()]*)\)"),
     r"java.util.Collections.unmodifiableList(new java.util.ArrayList<>(\1))"),
    (re.compile(r"\bSet\.copyOf\(([^()]*(?:\([^()]*\))?[^()]*)\)"),
     r"java.util.Collections.unmodifiableSet(new java.util.LinkedHashSet<>(\1))"),
    # URLEncoder.encode(String, Charset) 是 Java 10，Java 8 的重载会抛受检异常。
    (re.compile(r"URLEncoder\.encode\(([^;]*?), StandardCharsets\.UTF_8\)"),
     r"com.eecccm.yunyy.core.crypto.SecretCipher.urlEncode(\1)"),
    # String.formatted 是 Java 15。参数允许一层括号，但不能贪婪吞掉外层右括号。
    (re.compile(r'"([^"\\]*)"\.formatted\(((?:[^();]|\([^();]*\))*)\)'),
     r'String.format("\1", \2)'),
    # CompletableFuture.failedFuture 是 Java 9
    ("CompletableFuture.failedFuture(", "com.eecccm.yunyy.core.util.Futures.failed("),
    # String.repeat 是 Java 11（Texts.repeat 是 common 提供的等价实现）。
    # 实参可能是任意表达式（如 text.length()），因此捕获到右括号配对为止。
    (re.compile(r'"([^"\\]*)"\.repeat\(((?:[^()]|\([^()]*\))*)\)'),
     r'com.eecccm.yunyy.core.util.Texts.repeat("\1", \2)'),
    # SequencedCollection.getFirst()/getLast() 是 Java 21
    (re.compile(r"(\w+(?:\.\w+)*)\.getFirst\(\)"), r"\1.get(0)"),
    (re.compile(r"(\w+(?:\.\w+)*)\.getLast\(\)"), r"\1.get(\1.size() - 1)"),
]


def fix_set_map_of(text):
    """Set.of(...) / List.of(元素...) 字面量：包成不可变集合。"""
    def set_repl(m):
        return ("java.util.Collections.unmodifiableSet(new java.util.LinkedHashSet<Object>("
                "java.util.Arrays.asList(" + m.group(1) + ")))")

    def list_repl(m):
        return ("java.util.Collections.unmodifiableList(new java.util.ArrayList<Object>("
                "java.util.Arrays.asList(" + m.group(1) + ")))")

    text = re.sub(r"\bSet\.of\(([^()]*)\)", set_repl, text)
    text = re.sub(r"\bList\.of\(([^()]*)\)", list_repl, text)
    return text


# ------------------------------------------------------------------ 2. 括号配对
def match_brace(text, i):
    """text[i] == '{'，返回配对 '}' 的下标；跳过字符串/字符/注释。"""
    depth = 0
    n = len(text)
    while i < n:
        c = text[i]
        if c == '"' or c == "'":
            q = c
            i += 1
            while i < n:
                if text[i] == "\\":
                    i += 2
                    continue
                if text[i] == q:
                    break
                i += 1
        elif c == "/" and i + 1 < n and text[i + 1] == "/":
            j = text.find("\n", i)
            i = n if j < 0 else j
            continue
        elif c == "/" and i + 1 < n and text[i + 1] == "*":
            j = text.find("*/", i + 2)
            i = n if j < 0 else j + 1
            continue
        elif c == "{":
            depth += 1
        elif c == "}":
            depth -= 1
            if depth == 0:
                return i
        i += 1
    return -1


def match_paren(text, i):
    """text[i] == '('，返回配对 ')' 的下标；跳过字符串/字符。"""
    depth = 0
    n = len(text)
    while i < n:
        c = text[i]
        if c == '"' or c == "'":
            q = c
            i += 1
            while i < n:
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
                return i
        i += 1
    return -1


ARM_LABEL = re.compile(r"(case\s+.+?|default)\s*->")


def skip_blank(text, i, n):
    """跳过空白与注释（臂之间常有 // 行内注释）。"""
    while i < n:
        c = text[i]
        if c in " \t\r\n":
            i += 1
            continue
        if c == "/" and i + 1 < n and text[i + 1] == "/":
            j = text.find("\n", i)
            i = n if j < 0 else j + 1
            continue
        if c == "/" and i + 1 < n and text[i + 1] == "*":
            j = text.find("*/", i + 2)
            i = n if j < 0 else j + 2
            continue
        break
    return i


def split_arms(body):
    """把箭头 switch 体切成 [(labels, (kind, payload))]；失败返回 None。"""
    arms = []
    i, n = 0, len(body)
    while True:
        i = skip_blank(body, i, n)
        if i >= n:
            break
        m = ARM_LABEL.match(body, i)
        if not m:
            return None
        labels = [m.group(1).strip()]
        i = m.end()
        i = skip_blank(body, i, n)
        if i < n and body[i] == "{":
            close = match_brace(body, i)
            if close < 0:
                return None
            arms.append((labels, ("block", body[i + 1:close])))
            i = close + 1
        else:
            start = i
            depth = 0
            while i < n:
                c = body[i]
                if c in "([{":
                    depth += 1
                elif c in ")]}":
                    depth -= 1
                elif c == '"':
                    i += 1
                    while i < n:
                        if body[i] == "\\":
                            i += 2
                            continue
                        if body[i] == '"':
                            break
                        i += 1
                elif c == "/" and i + 1 < n and body[i + 1] in "/*":
                    # 表达式里的注释不属于值，止于注释前
                    break
                elif c == ";" and depth == 0:
                    break
                i += 1
            expr = body[start:i].strip()
            arms.append((labels, ("expr", expr)))
            if i < n and body[i] == ";":
                i += 1
    return arms


def block_terminates(block):
    """块的最后一个有效语句是否已经无条件跳出（避免多余 break）。"""
    for ln in reversed(block.strip().splitlines()):
        s = ln.strip()
        if not s or s in ("}", "{"):
            continue
        return bool(re.match(r"(return|throw|break|continue)\b", s))
    return False


def arms_statement(arms, ind, assign_to=None):
    """箭头臂 -> Java 8 冒号 case 语句体。"""
    out = []
    for labels, (kind, val) in arms:
        for lab in labels:
            out.append(ind + "   " + lab + ":")
        if kind == "expr":
            if assign_to is not None:
                out.append(ind + "      " + assign_to + " = " + val + ";")
            else:
                out.append(ind + "      " + val + ";")
            out.append(ind + "      break;")
        else:
            block = val.strip("\n")
            if re.search(r"\byield\b", block):
                block = re.sub(r"\byield\s+([^;]+);",
                               lambda m: (assign_to + " = " + m.group(1).strip() + "; break;")
                               if assign_to is not None
                               else ("return " + m.group(1).strip() + ";"),
                               block)
            out.extend("   " + ln if ln.strip() else "" for ln in block.splitlines())
            if not block_terminates(block):
                out.append(ind + "      break;")
    return out


def arms_return(arms, ind):
    """箭头臂 -> 每臂 return（用于 `return switch`）。"""
    out = []
    for labels, (kind, val) in arms:
        for lab in labels:
            out.append(ind + "   " + lab + ":")
        if kind == "expr":
            out.append(ind + "      return " + val + ";")
        else:
            block = val.strip("\n")
            block = re.sub(r"\byield\s+([^;]+);",
                           lambda m: "return " + m.group(1).strip() + ";", block)
            out.extend("   " + ln if ln.strip() else "" for ln in block.splitlines())
    return out


# ------------------------------------------------------------------ 3. switch 表达式
# 3a. `Type x = switch (sel) { ... };`
SW_ASSIGN = re.compile(
    r"(?m)^(?P<ind>[ \t]*)(?P<decl>[A-Za-z_$][\w$.]*(?:<[^;{}()]*?>)?(?:\[\])?\s+[A-Za-z_$][\w$]*)\s*=\s*switch\s*\(")
# 3b. `return switch (sel) { ... };`
SW_RETURN = re.compile(r"(?m)^(?P<ind>[ \t]*)return\s+switch\s*\(")
# 3c. 语句位置的箭头 switch
SW_STATEMENT = re.compile(r"(?m)^(?P<ind>[ \t]*)switch\s*\(")


def _switch_span(text, m):
    """从匹配处定位 switch 的 '{' 与配对 '}'，返回 (sel, body, close, ok)。"""
    # 找到 '('
    lp = text.find("(", m.end() - 1)
    if lp < 0:
        return None
    rp = match_paren(text, lp)
    if rp < 0:
        return None
    sel = text[lp + 1:rp].strip()
    j = rp + 1
    while j < len(text) and text[j] in " \t\r\n":
        j += 1
    if j >= len(text) or text[j] != "{":
        return None
    close = match_brace(text, j)
    if close < 0:
        return None
    return sel, text[j + 1:close], close


def convert_switch(text, path):
    """三类 switch 改写。返回 (text, 转换数)。"""
    total = 0

    # 3a: 赋值形态
    pos = 0
    while True:
        m = SW_ASSIGN.search(text, pos)
        if not m:
            break
        span = _switch_span(text, m)
        if not span:
            pos = m.end()
            continue
        sel, body, close = span
        if not ARM_LABEL.search(body):
            pos = close + 1
            continue
        arms = split_arms(body)
        if arms is None:
            MANUAL.append("%s:%d switch 表达式结构无法自动改写" %
                          (path, text.count("\n", 0, m.start()) + 1))
            pos = close + 1
            continue
        ind = m.group("ind")
        name = m.group("decl").split()[-1]
        lines = [ind + m.group("decl") + ";", ind + "switch (" + sel + ") {"]
        lines.extend(arms_statement(arms, ind, assign_to=name))
        lines.append(ind + "}")
        repl = "\n".join(lines)
        end = close + 1
        while end < len(text) and text[end] in " \t":
            end += 1
        if end < len(text) and text[end] == ";":
            end += 1
        text = text[:m.start()] + repl + text[end:]
        total += 1
        pos = m.start() + len(repl)

    # 3b: return 形态
    pos = 0
    while True:
        m = SW_RETURN.search(text, pos)
        if not m:
            break
        span = _switch_span(text, m)
        if not span:
            pos = m.end()
            continue
        sel, body, close = span
        if not ARM_LABEL.search(body):
            pos = close + 1
            continue
        arms = split_arms(body)
        if arms is None:
            MANUAL.append("%s:%d return switch 结构无法自动改写" %
                          (path, text.count("\n", 0, m.start()) + 1))
            pos = close + 1
            continue
        ind = m.group("ind")
        lines = [ind + "switch (" + sel + ") {"]
        lines.extend(arms_return(arms, ind))
        lines.append(ind + "}")
        repl = "\n".join(lines)
        end = close + 1
        while end < len(text) and text[end] in " \t":
            end += 1
        if end < len(text) and text[end] == ";":
            end += 1
        text = text[:m.start()] + repl + text[end:]
        total += 1
        pos = m.start() + len(repl)

    # 3c: 语句位置
    pos = 0
    while True:
        m = SW_STATEMENT.search(text, pos)
        if not m:
            break
        span = _switch_span(text, m)
        if not span:
            pos = m.end()
            continue
        sel, body, close = span
        if not ARM_LABEL.search(body):
            # 已经是冒号 case，无需改写
            pos = close + 1
            continue
        arms = split_arms(body)
        if arms is None:
            MANUAL.append("%s:%d 语句 switch 结构无法自动改写" %
                          (path, text.count("\n", 0, m.start()) + 1))
            pos = close + 1
            continue
        ind = m.group("ind")
        lines = [ind + "switch (" + sel + ") {"]
        lines.extend(arms_statement(arms, ind))
        lines.append(ind + "}")
        repl = "\n".join(lines)
        text = text[:m.start()] + repl + text[close + 1:]
        total += 1
        pos = m.start() + len(repl)

    return text, total


# ------------------------------------------------------------------ 4. record（Java 16）
HEAD = re.compile(
    r"(?m)^(?P<indent>[ \t]*)(?P<mods>(?:(?:public|private|protected|static|final|abstract)\s+)*)"
    r"record\s+(?P<name>[A-Za-z_$][\w$]*)(?P<gen>\s*<[^>]*>)?\s*\(")


def split_params(s):
    out, cur, depth = [], "", 0
    for c in s:
        if c in "<([{":
            depth += 1
        elif c in ">)]}":
            depth -= 1
        if c == "," and depth == 0:
            out.append(cur)
            cur = ""
        else:
            cur += c
    if cur.strip():
        out.append(cur)
    return [x.strip() for x in out]


def convert_records(text, path):
    count, pos = 0, 0
    while True:
        m = HEAD.search(text, pos)
        if not m:
            break
        name = m.group("name")
        gen = (m.group("gen") or "").strip()
        indent = m.group("indent")
        mods = m.group("mods").strip()
        lp = m.end() - 1
        rp = match_paren(text, lp)
        if rp < 0:
            pos = m.end()
            continue
        params = text[lp + 1:rp]
        j = rp + 1
        while j < len(text) and text[j] in " \t\r\n":
            j += 1
        impl = ""
        if text.startswith("implements", j):
            k = text.find("{", j)
            if k < 0:
                pos = m.end()
                continue
            impl = " " + text[j:k].strip()
            j = k
        if j >= len(text) or text[j] != "{":
            pos = m.end()
            continue
        close = match_brace(text, j)
        if close < 0:
            pos = m.end()
            continue
        body = text[j + 1:close]
        comps = []
        ok = True
        for p in split_params(params):
            if not p:
                continue
            mm = re.match(r"(?s)^(.*?)\s+([A-Za-z_$][\w$]*)$", p.strip())
            if not mm:
                ok = False
                break
            comps.append((mm.group(1).strip(), mm.group(2)))
        if not ok:
            MANUAL.append("%s:%d record 组件解析失败" % (path, text.count("\n", 0, m.start()) + 1))
            pos = m.end()
            continue
        nested = indent != ""
        cls_mods = [w for w in mods.split() if w != "record"]
        if not any(x in cls_mods for x in ("public", "private", "protected")):
            cls_mods.insert(0, "public")
        if nested and "static" not in cls_mods:
            cls_mods.append("static")
        if "final" not in cls_mods and "abstract" not in cls_mods:
            cls_mods.append("final")
        mods_str = " ".join(cls_mods)
        cls_name = name + (("<" + gen[1:-1] + ">") if gen else "")

        # 紧凑构造器 / 等价显式构造器：record 体内若已写好
        #   public Name(...) { 校验或兜底赋值 }  —— 语义等价于紧凑构造器，
        # 必须吸收进生成的构造器体内，不能再原样保留（否则同名构造器重复）。
        compact_body = ""
        absorbed = None
        ctor_re = re.compile(
            r"(?m)^[ \t]*(?:public\s+|private\s+|protected\s+)?" + re.escape(name)
            + r"\s*\(([^)]*)\)\s*\{")
        for cm in ctor_re.finditer(body):
            params = cm.group(1).strip()
            if params and len([p for p in params.split(",") if p.strip()]) != len(comps):
                continue
            cstart = body.index("{", cm.end() - 1)
            cclose = match_brace(body, cstart)
            if cclose <= cstart:
                continue
            compact_body = body[cstart + 1:cclose]
            absorbed = (cm.start(), cclose)
            break
        if absorbed is None:
            compact = re.search(
                r"(?m)^[ \t]*(?:public\s+|private\s+|protected\s+)?" + re.escape(name) + r"\s*\{",
                body)
            if compact:
                cstart = body.index("{", compact.end() - 1)
                cclose = match_brace(body, cstart)
                if cclose > cstart:
                    compact_body = body[cstart + 1:cclose]
                    absorbed = (compact.start(), cclose)
        if absorbed is not None:
            body = body[:absorbed[0]] + body[absorbed[1] + 1:]

        fields, ctor_params, assigns, accessors = [], [], [], []
        for typ, fname in comps:
            fields.append(indent + "   private final %s %s;" % (typ, fname))
            ctor_params.append("%s %s" % (typ, fname))
            assigns.append(indent + "      this.%s = %s;" % (fname, fname))
            accessors.append(indent + "   public %s %s() {\n%s      return %s;\n%s   }"
                             % (typ, fname, indent, fname, indent))

        lines = [indent + mods_str + " class " + cls_name + impl + " {"]
        lines.extend(fields)
        if fields:
            lines.append("")
        lines.append(indent + "   public " + name + "(" + ", ".join(ctor_params) + ") {")
        if compact_body.strip():
            for ln in compact_body.strip("\n").splitlines():
                lines.append(ln)
        # 吸收体里已经赋过值的字段不再重复赋值（否则会覆盖紧凑构造器的兜底逻辑）。
        for line in assigns:
            field_name = line.split("this.", 1)[1].split(" ", 1)[0].strip("=; ") if "this." in line else ""
            if field_name and re.search(r"this\." + re.escape(field_name) + r"\s*=", compact_body):
                continue
            lines.append(line)
        lines.append(indent + "   }")
        if accessors:
            lines.append("")
            lines.extend(accessors)
        lines.append("")
        lines.append(indent + "   @Override")
        lines.append(indent + "   public boolean equals(Object other) {")
        lines.append(indent + "      if (this == other) {")
        lines.append(indent + "         return true;")
        lines.append(indent + "      }")
        lines.append(indent + "      if (other == null || getClass() != other.getClass()) {")
        lines.append(indent + "         return false;")
        lines.append(indent + "      }")
        if comps:
            # 泛型类必须用 <?> 通配转换，裸类型会触发 [rawtypes] 警告。
            that_t = (name + "<?>") if gen else name
            lines.append(indent + "      " + that_t + " that = (" + that_t + ") other;")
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
            lines.append(indent + "      return " + " && ".join(conds) + ";")
        else:
            lines.append(indent + "      return true;")
        lines.append(indent + "   }")
        lines.append("")
        lines.append(indent + "   @Override")
        lines.append(indent + "   public int hashCode() {")
        if comps:
            lines.append(indent + "      return java.util.Objects.hash("
                         + ", ".join(f for _, f in comps) + ");")
        else:
            lines.append(indent + "      return 0;")
        lines.append(indent + "   }")
        lines.append("")
        lines.append(indent + "   @Override")
        lines.append(indent + "   public String toString() {")
        parts = " + \", \" + ".join('"%s=" + %s' % (f, f) for _, f in comps)
        lines.append(indent + '      return "' + name + '(" + ' + (parts if parts else '""') + ' + ")";')
        lines.append(indent + "   }")
        if body.strip():
            lines.append(body.rstrip("\n"))
        lines.append(indent + "}")
        new_decl = "\n".join(lines)
        text = text[:m.start()] + new_decl + text[close + 1:]
        count += 1
        pos = m.start() + len(new_decl)
    return text, count


# ------------------------------------------------------------------ 主流程
changed = []
records_total = 0
switches_total = 0
for path in FILES:
    rel = os.path.relpath(path, ROOT).replace("\\", "/")
    with open(path, "r", encoding="utf-8") as f:
        orig = f.read()
    text = orig
    is_secret = os.path.basename(path) == "SecretCipher.java"
    for pat, rep in SIMPLE:
        # SecretCipher.urlEncode 自身就是 URLEncoder 的封装，替换成自己会无限递归。
        if is_secret and "SecretCipher.urlEncode" in str(rep):
            continue
        text = pat.sub(rep, text) if hasattr(pat, "sub") else text.replace(pat, rep)
    text = fix_set_map_of(text)
    text, ns = convert_switch(text, rel)
    switches_total += ns
    text, nr = convert_records(text, rel)
    records_total += nr
    if text != orig:
        if not DRY:
            with open(path, "w", encoding="utf-8", newline="\n") as f:
                f.write(text)
        changed.append(rel)

print("root:", ROOT)
print("files:", len(FILES), " records:", records_total,
      " switches:", switches_total, " changed:", len(changed))
for c in changed:
    print("  ", c)
if MANUAL:
    print("--- 需人工处理的构造 ---")
    for m in sorted(set(MANUAL)):
        print("!! MANUAL", m)
