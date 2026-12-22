#!/usr/bin/env python3
"""
官网政策中心生成器：从数据库 legal_documents 表（App 内显示的同一份文字）生成官网三语页面，
保证官网与 App 的政策版本、编号、正文完全一致。只用 Python 标准库。

用法（任选一种数据来源）：
  # 1. 直接读线上数据库（legal_documents 对未登录用户只读公开，用 anon key 即可）
  SUPABASE_URL=https://<ref>.supabase.co SUPABASE_ANON_KEY=<anon key> \
    python3 tools/official-site/gen_policies.py --out /path/to/transit-official-site

  # 2. 从导出的 JSON（legal_documents 的行数组）生成
  python3 tools/official-site/gen_policies.py --json legal_documents.json --out /path/to/site

输出：<out>/policies/{,en/,ms/}<slug>.html、各语言的 index.html、manuals/index.html。
旧网址保持不变（例如 /policies/provider-privacy.html）；别名页 cookie-policy.html / platform-privacy.html 不会被改动。
"""
import argparse
import html
import json
import os
import re
import sys
import urllib.request

# 数据库 code → 官网文件名（沿用原有网址）
SLUGS = {
    "subscription_agreement": "enterprise-agreement",
    "dpa": "dpa",
    "sla": "sla",
    "tenant_security": "tenant-isolation",
    "data_export": "data-export-deletion",
    "content_compliance": "content-compliance",
    "acceptable_use": "acceptable-use",
    "support": "technical-support",
    "admin_privacy": "provider-privacy",
    "cookie": "cookies",
    "ip": "ip",
    "subscription_payment": "subscription-payment",
    "security_incident": "security-incident",
    "third_parties": "third-party-vendors",
    "end_user_privacy": "end-user-privacy",
    "eula": "eula",
    "marketing_consent": "marketing-consent",
    "company_selection_notice": "company-selection-notice",
    "manual_admin": "admin-manual",
    "manual_driver": "driver-manual",
    "manual_passenger": "passenger-manual",
}
AGREEMENTS = {"subscription_agreement", "dpa", "sla", "eula"}

ENTITY = "Stellar Elite Enterprise"
SSM = "202603215560"
SITE = "https://www.app.stellarelite-xingyuzhenlv.com"

L = {
    "zh": dict(
        html_lang="zh-CN", prefix="/policies/", brand="途脉 Transit Pulse",
        nav=[("/#services", "平台服务"), ("/#about", "关于途脉"), ("/policies/", "政策中心"), ("/client/", "下载 App")],
        home="首页", center="政策中心", kind={"agreement": "协议", "policy": "政策", "manual": "手册"},
        version="版本", effective="生效日期", entity="适用主体", back="← 返回政策中心", next="下一篇：",
        foot_center="政策中心", foot_dl="下载中心", foot_site="返回官网",
        groups={"company": "入驻企业", "end_user": "终端用户", "public": "公开政策", "manual": "使用手册"},
        lead="途脉平台面向入驻企业、终端用户的协议、政策与使用手册，与 App 内“协议与联系我们”显示的内容完全一致。文件更新时同步修订版本号与生效日期；需同意的文件改版后，用户会在 App 内被要求重新同意。",
        count=lambda n, d: f"共 {n} 份文件 · 最近更新 {d}",
        subject=[("主体名称", ENTITY), ("SSM 编号", SSM), ("通讯地址", f"{ENTITY}, Johor, Malaysia"),
                 ("资料保护主任（DPO）", "info@stellartechstudio.com"),
                 ("客服邮箱", "info@stellartechstudio.com（通用）、support@stellartechstudio.com（投诉 / 技术支持）"),
                 ("紧急 WhatsApp（仅全平台故障）", "+601167936058"), ("官网", SITE), ("时区", "UTC+8")],
        privacy_note="个人用户可在 App“我的 → 隐私与个人资料”查看保存期限、导出本人资料、提交查阅 / 更正 / 删除等请求（21 天内答复）。",
        manuals_title="使用手册", manuals_lead="途脉各端使用手册，提供中文 / English / Bahasa Melayu。",
        desc=lambda t, k, v, d: f"{t}（{k}，版本 {v}，生效日期 {d}）— 途脉 Transit Pulse 政策中心。",
        title_suffix="途脉 Transit Pulse",
    ),
    "en": dict(
        html_lang="en", prefix="/policies/en/", brand="Transit Pulse",
        nav=[("/#services", "Platform Services"), ("/#about", "About"), ("/policies/en/", "Policies"), ("/client/", "Download App")],
        home="Home", center="Policy Centre", kind={"agreement": "Agreement", "policy": "Policy", "manual": "Manual"},
        version="Version", effective="Effective", entity="Entity", back="← Back to Policy Centre", next="Next: ",
        foot_center="Policies", foot_dl="Downloads", foot_site="Back to website",
        groups={"company": "For companies", "end_user": "For end users", "public": "Public policies", "manual": "Manuals"},
        lead="Agreements, policies and user manuals for onboarded companies and end users — identical to what the apps show under \"Policies & contact\". When a document changes, its version and effective date are updated; users are asked in the app to accept documents that require consent again.",
        count=lambda n, d: f"{n} documents · Last updated {d}",
        subject=[("Entity", ENTITY), ("SSM Registration No.", SSM), ("Address", f"{ENTITY}, Johor, Malaysia"),
                 ("Data Protection Officer (DPO)", "info@stellartechstudio.com"),
                 ("Customer service", "info@stellartechstudio.com (general); support@stellartechstudio.com (complaints / support)"),
                 ("Emergency WhatsApp (platform outages only)", "+601167936058"), ("Website", SITE), ("Time zone", "UTC+8")],
        privacy_note="Individual users can view retention periods, export their data and submit access, correction or deletion requests in the app under \"Me → Privacy & personal data\" (reply within 21 days).",
        manuals_title="User Manuals", manuals_lead="User manuals for each Transit Pulse app, in 中文 / English / Bahasa Melayu.",
        desc=lambda t, k, v, d: f"{t} ({k}, version {v}, effective {d}) — Transit Pulse Policy Centre.",
        title_suffix="Transit Pulse",
    ),
    "ms": dict(
        html_lang="ms", prefix="/policies/ms/", brand="Transit Pulse",
        nav=[("/#services", "Perkhidmatan Platform"), ("/#about", "Tentang"), ("/policies/ms/", "Polisi"), ("/client/", "Muat Turun App")],
        home="Laman Utama", center="Pusat Polisi", kind={"agreement": "Perjanjian", "policy": "Polisi", "manual": "Manual"},
        version="Versi", effective="Berkuat kuasa", entity="Entiti", back="← Kembali ke Pusat Polisi", next="Seterusnya: ",
        foot_center="Polisi", foot_dl="Muat Turun", foot_site="Kembali ke laman web",
        groups={"company": "Untuk syarikat", "end_user": "Untuk pengguna akhir", "public": "Polisi awam", "manual": "Manual"},
        lead="Perjanjian, polisi dan manual pengguna untuk syarikat yang menyertai platform dan pengguna akhir — sama seperti yang dipaparkan dalam aplikasi di \"Dasar & hubungan\". Apabila dokumen berubah, versi dan tarikh kuat kuasa dikemas kini; pengguna akan diminta dalam aplikasi untuk menerima semula dokumen yang memerlukan persetujuan.",
        count=lambda n, d: f"{n} dokumen · Dikemas kini {d}",
        subject=[("Entiti", ENTITY), ("No. Pendaftaran SSM", SSM), ("Alamat", f"{ENTITY}, Johor, Malaysia"),
                 ("Pegawai Perlindungan Data (DPO)", "info@stellartechstudio.com"),
                 ("Khidmat pelanggan", "info@stellartechstudio.com (umum); support@stellartechstudio.com (aduan / sokongan)"),
                 ("WhatsApp kecemasan (gangguan platform sahaja)", "+601167936058"), ("Laman web", SITE), ("Zon masa", "UTC+8")],
        privacy_note="Pengguna individu boleh melihat tempoh penyimpanan, mengeksport data dan menghantar permintaan akses, pembetulan atau pemadaman dalam aplikasi di \"Saya → Privasi & data peribadi\" (jawapan dalam 21 hari).",
        manuals_title="Manual Pengguna", manuals_lead="Manual pengguna bagi setiap aplikasi Transit Pulse, dalam 中文 / English / Bahasa Melayu.",
        desc=lambda t, k, v, d: f"{t} ({k}, versi {v}, berkuat kuasa {d}) — Pusat Polisi Transit Pulse.",
        title_suffix="Transit Pulse",
    ),
}
LANGS = ["zh", "en", "ms"]
LANG_LABEL = {"zh": "中文", "en": "English", "ms": "Bahasa Melayu"}

BASE_CSS = """:root{--bg:#020F38;--line:#22408F;--sky:#5DB8F5;--orange:#F59E1B;--text:#F5F7FB;--muted:#A9BBE3}
*{box-sizing:border-box}
body{margin:0;background:radial-gradient(900px 480px at 85% -10%,rgba(21,90,220,.28),transparent 60%),var(--bg);color:var(--text);font-family:-apple-system,BlinkMacSystemFont,"PingFang SC","Hiragino Sans GB","Microsoft YaHei","Segoe UI",Roboto,"Noto Sans",sans-serif;line-height:1.8;-webkit-font-smoothing:antialiased}
a{color:inherit;text-decoration:none}
.container{max-width:1060px;margin:0 auto;padding:0 22px}
.nav{position:sticky;top:0;z-index:20;background:rgba(2,15,56,.78);backdrop-filter:blur(14px);border-bottom:1px solid rgba(34,64,143,.5)}
.nav-inner{display:flex;align-items:center;justify-content:space-between;height:62px;gap:16px}
.brand{display:flex;align-items:center;gap:9px;font-weight:800;font-size:16px}
.brand img{width:30px;height:30px;border-radius:8px}
.brand small{display:block;font-size:9px;letter-spacing:.16em;color:var(--muted);font-weight:600;line-height:1.2}
.nav nav{display:flex;gap:20px;font-size:13.5px;color:var(--muted)}
.nav nav a:hover,.nav nav a.on{color:#fff}
.langs a{color:var(--sky);border:1px solid rgba(93,184,245,.4);border-radius:999px;padding:3px 10px;margin-left:6px;font-size:11px;white-space:nowrap}
footer{border-top:1px solid rgba(34,64,143,.5);padding:24px 0 40px;color:var(--muted);font-size:12px}
.foot{display:flex;flex-wrap:wrap;gap:10px;justify-content:space-between}
.foot a{color:var(--sky)}
@media(max-width:720px){.nav nav a:not(.on){display:none}}
"""
DOC_CSS = """main{max-width:820px;margin:0 auto;padding:44px 22px 70px}
.crumb{font-size:12px;color:var(--muted);margin-bottom:18px}
.crumb a{color:var(--sky)}
.badge{display:inline-block;font-size:11px;letter-spacing:.12em;color:var(--sky);border:1px solid rgba(93,184,245,.4);border-radius:999px;padding:3px 10px;margin-right:8px}
h1{font-size:clamp(26px,4vw,34px);margin:12px 0 8px;line-height:1.35}
.meta{display:flex;flex-wrap:wrap;gap:14px;align-items:center;font-size:12px;color:var(--muted);border-top:1px solid var(--line);border-bottom:1px solid var(--line);padding:12px 0;margin:18px 0 26px}
.meta .langs{margin-left:auto}
h2{font-size:19px;margin:34px 0 10px;padding-left:12px;border-left:3px solid var(--orange)}
p{margin:0 0 12px;color:#DCE6FA;font-size:15px}
ul,ol{margin:0 0 14px;padding-left:22px;color:#DCE6FA;font-size:15px}
li{margin:4px 0}
blockquote{margin:0 0 12px;padding:10px 14px;border-left:3px solid var(--line);color:var(--muted);font-size:13.5px}
strong{color:#fff}
.pn{display:flex;justify-content:space-between;gap:14px;margin-top:38px;font-size:13px;color:var(--sky)}
"""
INDEX_CSS = """main{padding:48px 0 70px}
.kicker{font-size:11px;letter-spacing:.24em;font-weight:800;color:var(--orange);text-transform:uppercase}
h1{font-size:clamp(28px,4vw,38px);margin:10px 0 10px}
.lead{color:var(--muted);max-width:760px;margin:0 0 8px;font-size:15px}
.count{font-size:12px;color:var(--sky)}
.subject{margin:22px 0 6px;border:1px solid var(--line);border-radius:16px;padding:18px 20px;background:rgba(8,24,70,.55);display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:6px 18px;font-size:12.5px;color:var(--muted)}
.subject b{color:var(--text);font-weight:600}
h2{font-size:18px;margin:40px 0 14px;padding-left:12px;border-left:3px solid var(--orange)}
.grid{display:grid;grid-template-columns:repeat(2,1fr);gap:12px}
.item{display:flex;gap:14px;align-items:flex-start;background:linear-gradient(180deg,rgba(12,38,112,.66),rgba(6,26,85,.5));border:1px solid var(--line);border-radius:14px;padding:16px 18px;transition:transform .18s,border-color .18s}
.item:hover{transform:translateY(-2px);border-color:rgba(93,184,245,.55)}
.num{font-size:11px;font-weight:800;color:var(--orange);min-width:22px;padding-top:3px}
.item b{display:block;font-size:15px;margin-bottom:3px}
.item span{font-size:12px;color:var(--muted);display:block}
.note{margin-top:18px;padding:14px 16px;border:1px dashed var(--line);border-radius:12px;color:var(--muted);font-size:12.5px}
@media(max-width:720px){.grid{grid-template-columns:1fr}.subject{grid-template-columns:1fr}}
"""

esc = html.escape


def inline(text):
    """**粗体** 与 Markdown 反斜杠转义 → HTML。"""
    t = re.sub(r"\\([\\`*_{}\[\]()#+\-.!])", r"\1", text)
    parts = t.split("**")
    return "".join(f"<strong>{esc(p)}</strong>" if i % 2 else esc(p) for i, p in enumerate(parts))


def markdown(body):
    """与 App 的 MarkdownText 相同的简单语法：### 标题、- 列表、1. 列表、> 引用、段落、**粗体**。"""
    out, lst = [], None

    def close():
        nonlocal lst
        if lst:
            out.append(f"</{lst}>")
            lst = None

    for raw in body.splitlines():
        line = raw.rstrip()
        if not line.strip():
            close()
            continue
        m_h = re.match(r"^(#{1,3}) (.*)$", line)
        m_ul = re.match(r"^\s*- (.*)$", line)
        m_ol = re.match(r"^\s*\d+\. (.*)$", line)
        if m_h:
            close()
            out.append(f"<h2>{inline(m_h.group(2))}</h2>")
        elif m_ul or m_ol:
            kind = "ul" if m_ul else "ol"
            if lst != kind:
                close()
                out.append(f"<{kind}>")
                lst = kind
            out.append(f"<li>{inline((m_ul or m_ol).group(1))}</li>")
        elif line.startswith("> "):
            close()
            out.append(f"<blockquote>{inline(line[2:])}</blockquote>")
        else:
            close()
            out.append(f"<p>{inline(line)}</p>")
    close()
    return "\n".join(out)


def kind_of(code):
    if code.startswith("manual_"):
        return "manual"
    return "agreement" if code in AGREEMENTS else "policy"


def page(lang, title, css, body, active):
    t = L[lang]
    on = ' class="on"'
    nav = "".join(f'<a{on if href == active else ""} href="{href}">{esc(label)}</a>' for href, label in t["nav"])
    return f"""<!doctype html>
<html lang="{t['html_lang']}">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>{esc(title)}</title>
{{DESC}}<meta name="theme-color" content="#020F38">
<link rel="icon" type="image/png" sizes="32x32" href="/official/favicon-32.png">
<link rel="apple-touch-icon" href="/official/apple-touch-icon.png">
<style>
{BASE_CSS}{css}</style>
</head>
<body>
<header class="nav"><div class="container nav-inner">
<a class="brand" href="/"><img src="/official/logo.png" alt="Transit Pulse"><span>途脉<small>TRANSIT PULSE</small></span></a>
<nav>{nav}</nav>
</div></header>
{body}
<footer><div class="container foot"><span>© <span id="y">2026</span> {esc(t['brand'])} · {ENTITY} (SSM {SSM})</span><span><a href="{t['prefix']}">{esc(t['foot_center'])}</a> · <a href="/">{esc(t['foot_site'])}</a></span></div></footer>
<script>document.getElementById('y').textContent=new Date().getFullYear();</script>
<script src="/official/consent.js" defer></script>
</body>
</html>
"""


def lang_links(current, path_for):
    return '<span class="langs">' + "".join(
        f'<a href="{path_for(l)}">{LANG_LABEL[l]}</a>' for l in LANGS if l != current) + "</span>"


def body_of(doc, lang):
    """该语言正文；没有时退回英文 / 中文。"""
    return (doc.get(f"body_{lang}") or doc.get("body_en") or doc.get("body_zh") or "").strip()


def title_of(doc, lang):
    return (doc.get(f"title_{lang}") or doc.get("title_en") or doc.get("title_zh") or doc["code"]).strip()


def write(path, text):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as f:
        f.write(text)


def generate(docs, out):
    docs = sorted((d for d in docs if d["code"] in SLUGS), key=lambda d: d["doc_no"])
    missing = set(SLUGS) - {d["code"] for d in docs}
    if missing:
        sys.exit(f"缺少文件：{sorted(missing)}")
    latest = max(str(d["effective_on"]) for d in docs)
    for lang in LANGS:
        t = L[lang]
        pre = t["prefix"]
        for i, d in enumerate(docs):
            slug = SLUGS[d["code"]]
            title = title_of(d, lang)
            kind = t["kind"][kind_of(d["code"])]
            v, eff = d["version"], str(d["effective_on"])
            sep = "：" if lang == "zh" else ": "
            nxt = docs[i + 1] if i + 1 < len(docs) else None
            nxt_html = f'<a href="{pre}{SLUGS[nxt["code"]]}.html">{esc(t["next"])}{esc(title_of(nxt, lang))} →</a>' if nxt else "<span></span>"
            main = f"""<main>
<div class="crumb"><a href="/">{esc(t['home'])}</a> / <a href="{pre}">{esc(t['center'])}</a> / {esc(title)}</div>
<span class="badge">{esc(kind)}</span><span class="badge">{esc(t['version'])} {esc(v)}</span>
<h1>{d['doc_no']:02d}. {esc(title)}</h1>
<div class="meta"><span>{esc(t['version'])}{sep}{esc(v)}</span><span>{esc(t['effective'])}{sep}{esc(eff)}</span><span>{esc(t['entity'])}{sep}{ENTITY}</span>{lang_links(lang, lambda l: L[l]['prefix'] + slug + '.html')}</div>
{markdown(body_of(d, lang))}
<div class="pn"><a href="{pre}">{esc(t['back'])}</a>{nxt_html}</div>
</main>"""
            html_text = page(lang, f"{title} · {t['title_suffix']}", DOC_CSS, main, pre)
            html_text = html_text.replace("{DESC}", f'<meta name="description" content="{esc(t["desc"](title, kind, v, eff))}">\n')
            write(os.path.join(out, pre.strip("/"), f"{slug}.html"), html_text)

        # 索引页：按 App 相同的分组
        groups = []
        for key in ["company", "end_user", "public", "manual"]:
            items = [d for d in docs if d.get("audience") == key]
            if not items:
                continue
            cards = "\n".join(
                f'<a class="item" href="{pre}{SLUGS[d["code"]]}.html"><span class="num">{d["doc_no"]:02d}</span><span><b>{esc(title_of(d, lang))}</b>'
                f'<span>{esc(t["kind"][kind_of(d["code"])])} · {esc(t["version"])} {esc(d["version"])} · {esc(str(d["effective_on"]))}</span></span></a>'
                for d in items)
            groups.append(f'<h2>{esc(t["groups"][key])}（{len(items)}）</h2>\n<div class="grid">\n{cards}\n</div>'.replace("（", " (" if lang != "zh" else "（").replace("）", ")" if lang != "zh" else "）"))
        subject = "".join(f"<div><b>{esc(k)}</b><br>{esc(v)}</div>" for k, v in t["subject"])
        main = f"""<main><div class="container">
<span class="kicker">Policies · Manuals · Agreements</span>
<h1>{esc(t['center'])}</h1>
<p class="lead">{esc(t['lead'])}</p>
<p class="count">{esc(t['count'](len(docs), latest))}{lang_links(lang, lambda l: L[l]['prefix'])}</p>
<div class="subject">{subject}</div>
{chr(10).join(groups)}
<div class="note">{esc(t['privacy_note'])}</div>
</div></main>"""
        html_text = page(lang, f"{t['center']} · {t['title_suffix']}", INDEX_CSS, main, pre)
        html_text = html_text.replace("{DESC}", f'<meta name="description" content="{esc(t["lead"])}">\n')
        write(os.path.join(out, pre.strip("/"), "index.html"), html_text)

    # 手册索引（三语链接）
    manuals = [d for d in docs if d["code"].startswith("manual_")]
    t = L["zh"]
    cards = "\n".join(
        f'<div class="item"><span class="num">{d["doc_no"]:02d}</span><span><b>{esc(title_of(d, "zh"))}</b><span>{esc(title_of(d, "en"))}</span>'
        f'<span>' + " · ".join(f'<a style="color:var(--sky)" href="{L[l]["prefix"]}{SLUGS[d["code"]]}.html">{LANG_LABEL[l]}</a>' for l in LANGS) + "</span></span></div>"
        for d in manuals)
    main = f"""<main><div class="container">
<span class="kicker">Manuals</span>
<h1>{esc(t['manuals_title'])}</h1>
<p class="lead">{esc(t['manuals_lead'])}</p>
<div class="grid">
{cards}
</div>
</div></main>"""
    html_text = page("zh", f"{t['manuals_title']} · {t['title_suffix']}", INDEX_CSS, main, "/policies/")
    write(os.path.join(out, "policies", "manuals", "index.html"), html_text.replace("{DESC}", ""))
    return len(docs)


def fetch(url, key):
    req = urllib.request.Request(
        url.rstrip("/") + "/rest/v1/legal_documents?select=*&order=doc_no",
        headers={"apikey": key, "Authorization": f"Bearer {key}"})
    with urllib.request.urlopen(req, timeout=30) as r:
        return json.load(r)


def main():
    ap = argparse.ArgumentParser(description="从 legal_documents 生成官网政策中心")
    ap.add_argument("--out", required=True, help="官网源码根目录（会写入 policies/）")
    ap.add_argument("--json", help="legal_documents 的 JSON 导出文件；不填则用 SUPABASE_URL / SUPABASE_ANON_KEY 读取")
    a = ap.parse_args()
    if a.json:
        with open(a.json, encoding="utf-8") as f:
            docs = json.load(f)
    else:
        url, key = os.environ.get("SUPABASE_URL"), os.environ.get("SUPABASE_ANON_KEY")
        if not url or not key:
            sys.exit("请提供 --json，或设置 SUPABASE_URL 与 SUPABASE_ANON_KEY")
        docs = fetch(url, key)
    n = generate(docs, a.out)
    print(f"已生成 {n} 份文件 × 3 种语言 → {os.path.join(a.out, 'policies')}")


if __name__ == "__main__":
    main()
