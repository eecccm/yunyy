import os, sys, json, time, urllib.request
from concurrent.futures import ThreadPoolExecutor, as_completed
sys.stdout.reconfigure(encoding="utf-8", errors="replace")
ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
OUT = os.path.join(ROOT, ".cache", "authoritative")
os.makedirs(OUT, exist_ok=True)
UA = "Mozilla/5.0 (compatible; yunyy-build-matrix/1.0)"

URLS = {
 "forgegradle-metadata.xml": "https://maven.minecraftforge.net/net/minecraftforge/gradle/ForgeGradle/maven-metadata.xml",
 "fabric-loom-marker-metadata.xml": "https://maven.fabricmc.net/fabric-loom/fabric-loom.gradle.plugin/maven-metadata.xml",
 "fabric-loom-artifact-metadata.xml": "https://maven.fabricmc.net/net/fabricmc/fabric-loom/maven-metadata.xml",
 "legacy-looming-metadata.xml": "https://maven.legacyfabric.net/net/legacyfabric/legacy-looming/maven-metadata.xml",
 "legacy-looming-marker-metadata.xml": "https://maven.legacyfabric.net/legacy-looming/legacy-looming.gradle.plugin/maven-metadata.xml",
 "forge-promotions-slim.json": "https://files.minecraftforge.net/net/minecraftforge/forge/promotions_slim.json",
 "mojang-manifest-v2.json": "https://launchermeta.mojang.com/mc/game/version_manifest_v2.json",
 "fabric-game.json": "https://meta.fabricmc.net/v2/versions/game",
 "fabric-yarn.json": "https://meta.fabricmc.net/v2/versions/yarn",
 "fabric-intermediary.json": "https://meta.fabricmc.net/v2/versions/intermediary",
 "fabric-loader.json": "https://meta.fabricmc.net/v2/versions/loader",
 "legacyfabric-game.json": "https://meta.legacyfabric.net/v2/versions/game",
 "neoforge-metadata.xml": "https://maven.neoforged.net/releases/net/neoforged/neoforge/maven-metadata.xml",
 "moddev-gradle-marker-metadata.xml": "https://maven.neoforged.net/net/neoforged/moddev/gradle/net.neoforged.moddev.gradle.gradle.plugin/maven-metadata.xml",
 "neoforge-github-releases.json": "https://api.github.com/repos/neoforged/NeoForge/releases?per_page=100",
 "forgegradle-github-tags.json": "https://api.github.com/repos/MinecraftForge/ForgeGradle/tags?per_page=100",
 "fabric-loom-github-tags.json": "https://api.github.com/repos/FabricMC/fabric-loom/tags?per_page=100",
}

def fetch(name, url, timeout=30):
    rec = {"name": name, "url": url}
    t0 = time.time()
    try:
        req = urllib.request.Request(url, headers={"User-Agent": UA, "Accept-Encoding": "identity"})
        with urllib.request.urlopen(req, timeout=timeout) as r:
            data = r.read()
            rec["status"] = r.status
            rec["bytes"] = len(data)
            rec["ctype"] = r.headers.get("Content-Type")
        with open(os.path.join(OUT, name), "wb") as f:
            f.write(data)
        rec["file"] = name
        rec["ok"] = True
    except Exception as e:
        rec["ok"] = False
        rec["error"] = repr(e)[:300]
    rec["seconds"] = round(time.time() - t0, 2)
    return rec

results = []
with ThreadPoolExecutor(max_workers=8) as ex:
    futs = {ex.submit(fetch, n, u): n for n, u in URLS.items()}
    for f in as_completed(futs):
        r = f.result()
        results.append(r)
        print(("OK  " if r["ok"] else "FAIL") + " %-45s %9s %6ss %s" % (r["name"], r.get("bytes", 0), r["seconds"], r.get("error", "")), flush=True)

# per-version Mojang facts (mappings availability + java version)
facts = {}
mf = os.path.join(OUT, "mojang-manifest-v2.json")
if os.path.exists(mf):
    man = json.load(open(mf, encoding="utf-8"))
    vers = [v for v in man["versions"] if v.get("type") == "release"]
    names = [v["id"] for v in vers]
    if "1.12.2" in names:
        vers = vers[names.index("1.12.2"):]
    vdir = os.path.join(OUT, "mojang-versions")
    os.makedirs(vdir, exist_ok=True)
    def one(v):
        vid, url = v["id"], v["url"]
        rec = {"id": vid, "url": url}
        try:
            req = urllib.request.Request(url, headers={"User-Agent": UA, "Accept-Encoding": "identity"})
            with urllib.request.urlopen(req, timeout=30) as r:
                data = r.read()
            with open(os.path.join(vdir, vid + ".json"), "wb") as f:
                f.write(data)
            j = json.loads(data)
            dl = j.get("downloads", {}) or {}
            rec["download_keys"] = sorted(dl.keys())
            rec["has_client_mappings"] = "client_mappings" in dl
            rec["has_server_mappings"] = "server_mappings" in dl
            rec["java"] = (j.get("javaVersion") or {}).get("majorVersion")
            rec["ok"] = True
        except Exception as e:
            rec["ok"] = False
            rec["error"] = repr(e)[:200]
        return rec
    with ThreadPoolExecutor(max_workers=8) as ex:
        for r in ex.map(one, vers):
            facts[r["id"]] = r
    json.dump(facts, open(os.path.join(OUT, "mojang-version-facts.json"), "w", encoding="utf-8"), indent=2, ensure_ascii=False)
    print("mojang version facts: %d, with client_mappings: %d" % (len(facts), sum(1 for r in facts.values() if r.get("has_client_mappings"))), flush=True)

json.dump(results, open(os.path.join(OUT, "_index.json"), "w", encoding="utf-8"), indent=2, ensure_ascii=False)
print("DONE authoritative fetch", flush=True)
