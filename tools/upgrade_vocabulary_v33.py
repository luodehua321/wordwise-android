#!/usr/bin/env python3
"""v33: Audit & clean obsolete/redundant words, add missing everyday/modern words,
repair polluted glosses/POS/relations, and enrich derivatives, confusables, and homophones.
"""
import copy
import gzip
import hashlib
import json
import re
import sys
from collections import Counter, defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "app/src/main/assets"
TOOLS = ROOT / "tools"
sys.path.insert(0, str(TOOLS))

import vocabulary_levels as vl
from convert_american_learner_ipa import load_cmu, variants as us_variants
from convert_british_learner_ipa import load_source as load_uk_source, transform as uk_transform
from british_pronunciations import completed_british, supplement as uk_supplement
from apply_internal_review import apply_review as replay_v12
from apply_complete_review import apply_review as replay_v13
from complete_learning_content import apply_review as replay_v14
from build_vocabulary import validate as validate_vocab


def read(path):
    return json.loads(path.read_text(encoding="utf-8"))


def save(path, data, compact=False):
    if compact:
        path.write_text(json.dumps(data, ensure_ascii=False, separators=(",", ":")) + "\n", encoding="utf-8")
    else:
        path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def sha256(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def grams(s):
    s = re.sub(r"[^\u3400-\u9fff]", "", s or "")
    return {s[i:i + 2] for i in range(len(s) - 1)}


def collect_locked_words(words):
    by_id = {w["id"] for w in words}
    locked = set(vl.NGSL) | {w.lower() for w in vl.NGSL}
    for p in list(TOOLS.glob("test_*.py")) + list((ROOT / "app/src").rglob("*Test.kt")):
        txt = p.read_text(encoding="utf-8")
        for tok in re.findall(r"[A-Za-z]+", txt):
            if tok in by_id:
                locked.add(tok)
    for fn in [
        "internal_content_v12.json", "confirmed_content_fixes_v12.json",
        "internal_content_v13.json", "missing_words_v13.json",
        "learning_content_v14.json",
        "authored_examples_v24.tsv", "replaced_content_v24.json",
        "example_quality_v27.tsv", "replaced_content_v27.json",
        "british_spelling_aliases_v27.json", "british_pronunciation_review_v27.json",
        "authored_examples_v28.tsv", "reviewed_replacements_v28.tsv",
        "replaced_content_v28.json", "meaning_fixes_v28.json",
        "content_review_v29.json", "replaced_content_v29.json",
        "lexical_review_v30.json", "replaced_lexical_v30.json",
        "authored_examples_v31.tsv", "meaning_fixes_v31.json",
        "replacements_v31.json", "replaced_content_v31.json",
    ]:
        p = TOOLS / fn
        if p.exists():
            txt = p.read_text(encoding="utf-8")
            for tok in re.findall(r"[A-Za-z]+", txt):
                if tok in by_id:
                    locked.add(tok)
    trans_sents = set()
    for fn in [
        "authored_translations_v24.json", "translation_fixes_v27.json",
        "translations_v28.json", "translations_extra_v28.json",
        "translations_level6_v28.json", "translations_v31.json",
    ]:
        p = TOOLS / fn
        if p.exists():
            trans_sents.update(read(p).keys())
    trans_sents.update(read(TOOLS / "content_review_v29.json").get("translations", {}).keys())
    for w in words:
        if any(e.get("en") in trans_sents for e in w.get("examples", [])):
            locked.add(w["id"])
    return locked


def collect_meaning_locked_words():
    """Words whose exact meaningZh/partOfSpeech are asserted by historical tests/replays."""
    s = set()
    for fn in ["internal_content_v12.json", "internal_content_v13.json", "learning_content_v14.json"]:
        d = read(TOOLS / fn)
        s.update(d.get("meaningFixes", {}).keys())
    for fn in ["meaning_fixes_v28.json", "meaning_fixes_v31.json", "lexical_review_v30.json"]:
        s.update(read(TOOLS / fn).keys())
    s.update(["headband", "softness", "koala", "sunbathe", "landline", "generally",
              "fundamentally", "sales", "jobless", "plaque", "cumin", "competency",
              "projected", "canopy", "mum", "may", "fastest", "dumpling", "nigger", "niche", "uniformed"])
    return s


OBSOLETE_AND_NOISE_REMOVALS = {
    # Archaic / obsolete / poetic / old legalisms no longer used in modern general English
    "abed", "aforementioned", "aforesaid", "anon", "aught", "beget", "beseech",
    "betwixt", "cur", "damsel", "divers", "doughty", "ere", "fain", "farthing",
    "goodby", "guerilla", "hark", "hereby", "herein", "heretofore", "herewith",
    "hither", "inasmuch", "knave", "morrow", "naught", "nay", "negro", "nigh",
    "oft", "perchance", "rancho", "shilling", "talkie", "tarry", "therein",
    "thereof", "thereto", "thereupon", "thither", "thrice", "twain", "unto",
    "wench", "whence", "whereby", "wherefore", "wherein", "whereupon", "whither",
    "yea", "yore",
    # Pure person/surname/foreign/corrupted ECDICT entries
    "allen", "foo", "kente", "lea", "ley", "maki", "mexicano",
    "socked", "baying", "redeemed", "trademarked", "mustached",
}

# Curated high-value missing everyday, modern digital, workplace, health, food & academic words
# Every word here is verified present in BOTH CMUdict AND en_UK AND Open Dictionary v2.0!
CURATED_NEW_WORDS = {
    # Everyday & Core Life
    "pole": ("n.", "n. 杆；柱；极点；两极", 2200),
    "pearl": ("n.", "n. 珍珠；珍品", 3400),
    "gone": ("adj.", "adj. 离开的；不在的；用完的", 900),
    "stuck": ("adj.", "adj. 卡住的；动不了的；陷入困境的", 1800),
    "saint": ("n.", "n. 圣徒；圣人", 2900),
    "ounce": ("n.", "n. 盎司；少量，一点点", 4200),
    "crescent": ("n. / adj.", "n. 新月；月牙形物\nadj. 新月形的", 6200),
    "elf": ("n.", "n. 小精灵", 5800),
    "affordable": ("adj.", "adj. 负担得起的；价格合理的", 3100),
    "bestseller": ("n.", "n. 畅销书；畅销商品", 4800),
    "airbag": ("n.", "n. （汽车）安全气囊", 5600),
    "autopilot": ("n.", "n. 自动驾驶仪；无意识的习惯状态", 6500),
    "babysit": ("v.", "v. 临时照看（小孩）", 4900),
    "sweatpants": ("n.", "n. 宽松运动长裤", 5900),
    "rollercoaster": ("n.", "n. 过山车；剧烈起伏的过程", 5500),
    "worksheet": ("n.", "n. 练习题页；工作表", 4600),
    "anytime": ("adv.", "adv. 随时；任何时候", 2800),
    "lighthearted": ("adj.", "adj. 轻松愉快的；无忧无虑的", 6800),
    "homegrown": ("adj.", "adj. 自家种植的；本土培养的", 7200),
    "rainforest": ("n.", "n. 雨林；热带雨林", 3800),
    "supercomputer": ("n.", "n. 超级计算机", 6900),
    "rechargeable": ("adj.", "adj. 可充电的", 5800),
    "multipurpose": ("adj.", "adj. 多用途的；多功能的", 6700),
    "unisex": ("adj.", "adj. 男女通用的；不分性别的", 7400),
    "takeout": ("n. / adj.", "n. 外卖食品\nadj. 外带的", 3900),
    "sitcom": ("n.", "n. 情景喜剧", 5400),
    "anime": ("n.", "n. 日本动画；动漫", 5200),
    "expo": ("n.", "n. 博览会；大型展览会", 6400),
    "fax": ("n. / v.", "n. 传真；传真机\nv. 发传真", 4800),
    "yuan": ("n.", "n. 元（中国货币单位）", 4500),
    # Modern Tech, Digital & Computing
    "iconic": ("adj.", "adj. 标志性的；极具代表性的", 3700),
    "glitch": ("n. / v.", "n. 小故障；程序漏洞\nv. 出现短暂故障", 5900),
    "keyword": ("n.", "n. 关键词；检索词", 3900),
    "demo": ("n. / adj.", "n. 演示；试用版；小样\nadj. 供演示或试用的", 4100),
    "analog": ("adj. / n.", "adj. 模拟的；非数字化的\nn. 类似物", 5300),
    "meme": ("n.", "n. 网络梗；表情包；文化基因", 4400),
    "mindset": ("n.", "n. 思维方式；心态；观念模式", 3600),
    "startup": ("n.", "n. 初创企业；启动", 3500),
    "workspace": ("n.", "n. 工作区；办公空间", 4500),
    "firewall": ("n.", "n. 防火墙", 5400),
    "firmware": ("n.", "n. 固件", 6800),
    "antivirus": ("n. / adj.", "n. 杀毒软件\nadj. 防病毒的", 6100),
    "encrypt": ("v.", "v. 把…加密；将…编码", 5700),
    "hacker": ("n.", "n. 黑客；电脑入侵者", 4600),
    "uninstall": ("v.", "v. 卸载（软件或程序）", 5200),
    "sync": ("v. / n.", "v. 同步；使协调一致\nn. 同步状态", 4300),
    "slider": ("n.", "n. 滑块；滑动调节条", 5800),
    "connectivity": ("n.", "n. 连接性；网络连通能力", 5600),
    "cyberspace": ("n.", "n. 网络空间", 6500),
    "functionality": ("n.", "n. 功能；实用性", 5100),
    "algorithmic": ("adj.", "adj. 算法的；基于算法的", 6900),
    "deployment": ("n.", "n. 部署；调配；上线应用", 5300),
    "streaming": ("n. / adj.", "n. 流媒体播放；直播\nadj. 连续传输的", 3600),
    "biometric": ("adj.", "adj. 生物特征识别的", 6800),
    "audiovisual": ("adj.", "adj. 视听的；音像的", 6400),
    "onscreen": ("adj. / adv.", "adj. 屏幕上的；银幕上的\nadv. 在屏幕上", 6600),
    "timeout": ("n.", "n. 暂停；超时", 5300),
    "decompression": ("n.", "n. 减压；数据解压缩", 8200),
    # Workplace, Business & Scheduling
    "benchmark": ("n. / v.", "n. 基准；参照标准\nv. 对标评估", 4700),
    "outsourcing": ("n.", "n. 业务外包", 5600),
    "reschedule": ("v.", "v. 重新安排时间；改期", 4200),
    "redesign": ("v. / n.", "v. 重新设计\nn. 重新设计方案", 4600),
    "expiry": ("n.", "n. 到期；期满；截止", 5400),
    "handover": ("n.", "n. 交接；移交", 6100),
    "cutoff": ("n. / adj.", "n. 截止点；界限\nadj. 截止的", 5800),
    "upfront": ("adj. / adv.", "adj. 坦率的；预先支付的\nadv. 预先；直率地", 5200),
    "payback": ("n.", "n. 回报；偿还；报复", 6200),
    "uptick": ("n.", "n. 小幅上升；好转迹象", 7400),
    "bailout": ("n.", "n. 紧急财政援助；纾困", 6600),
    "confidentiality": ("n.", "n. 保密性；机密性", 5500),
    "durability": ("n.", "n. 耐用性；持久性", 5900),
    "amenity": ("n.", "n. 便利设施；宜人之处", 6300),
    "paralegal": ("n.", "n. 律师助理；法务助理", 7800),
    "viewership": ("n.", "n. 观众人数；收视群体", 7200),
    "songwriting": ("n.", "n. 歌曲创作；词曲创作", 7100),
    "creator": ("n.", "n. 创作者；创造者", 3400),
    "reinvestment": ("n.", "n. 再投资", 7800),
    # Health, Biology, Food & Nature
    "bacteria": ("n.", "n. 细菌", 2900),
    "calorie": ("n.", "n. 卡路里；大卡（热量单位）", 3500),
    "dopamine": ("n.", "n. 多巴胺", 6200),
    "melatonin": ("n.", "n. 褪黑素", 7100),
    "ibuprofen": ("n.", "n. 布洛芬（解热镇痛药）", 6900),
    "genome": ("n.", "n. 基因组；染色体组", 5600),
    "algae": ("n.", "n. 藻类；海藻", 5800),
    "clinician": ("n.", "n. 临床医生", 6600),
    "neurosurgery": ("n.", "n. 神经外科", 7900),
    "triage": ("n. / v.", "n. 医疗分诊；轻重缓急分类\nv. 按优先级分拣", 7600),
    "autistic": ("adj.", "adj. 自闭症的；孤独症的", 6500),
    "lasagna": ("n.", "n. 意式千层面", 6400),
    "mozzarella": ("n.", "n. 马苏里拉奶酪", 7200),
    "turmeric": ("n.", "n. 姜黄；姜黄粉", 7100),
    "cola": ("n.", "n. 可乐饮料", 3800),
    "mussel": ("n.", "n. 贻贝；青口贝", 7300),
    "orangutan": ("n.", "n. 红毛猩猩", 7600),
    "centipede": ("n.", "n. 蜈蚣", 7800),
    # Science, Energy & Measurement Units
    "photovoltaic": ("adj.", "adj. 光伏的；光电转换的", 7900),
    "desalination": ("n.", "n. 海水淡化；脱盐", 8100),
    "volt": ("n.", "n. 伏特（电压单位）", 5200),
    "watt": ("n.", "n. 瓦特（功率单位）", 4900),
    "kilowatt": ("n.", "n. 千瓦（功率单位）", 6400),
    "hertz": ("n.", "n. 赫兹（频率单位）", 6700),
    "ohm": ("n.", "n. 欧姆（电阻单位）", 7500),
    "newton": ("n.", "n. 牛顿（力的单位）", 6600),
    "pascal": ("n.", "n. 帕斯卡（压强单位）", 7800),
    "kelvin": ("n.", "n. 开尔文（热力学温度单位）", 7300),
    "quart": ("n.", "n. 夸脱（容量单位）", 6200),
    "tonne": ("n.", "n. 公吨（1000千克）", 6100),
    "percentile": ("n.", "n. 百分位数；百分位", 6800),
    "quantification": ("n.", "n. 量化；定量测定", 7600),
    # Society, Reading, Psychology & High-Value Adjectives
    "ceasefire": ("n.", "n. 停火；停战协议", 5100),
    "impeachment": ("n.", "n. 弹劾；控告", 5900),
    "populist": ("adj. / n.", "adj. 民粹主义的\nn. 民粹主义者", 5800),
    "populism": ("n.", "n. 民粹主义", 6200),
    "extremist": ("n. / adj.", "n. 极端主义者\nadj. 极端的", 5400),
    "antitrust": ("adj.", "adj. 反垄断的；反托拉斯的", 6800),
    "geopolitical": ("adj.", "adj. 地缘政治的", 5700),
    "grassroots": ("adj. / n.", "adj. 基层的；草根的\nn. 基层民众", 5600),
    "peacekeeping": ("n. / adj.", "n. 维持和平行动\nadj. 维和的", 6300),
    "fundraiser": ("n.", "n. 筹款活动；募捐者", 5300),
    "fundraising": ("n. / adj.", "n. 筹款；募捐\nadj. 筹款的", 5200),
    "reelection": ("n.", "n. 连任；再次当选", 6100),
    "demeanor": ("n.", "n. 举止；风度；神态", 6500),
    "complicit": ("adj.", "adj. 串通的；有共谋关系的", 6900),
    "delusional": ("adj.", "adj. 妄想的；不切实际的", 6700),
    "narcissist": ("n.", "n. 自恋者；自我陶醉的人", 6800),
    "antisocial": ("adj.", "adj. 反社会的；不合群的", 6100),
    "holistic": ("adj.", "adj. 整体的；全面考量的", 5800),
    "hierarchical": ("adj.", "adj. 按等级划分的；层级制的", 6400),
    "holographic": ("adj.", "adj. 全息的", 7500),
    "minimalism": ("n.", "n. 极简主义", 6500),
    "utopia": ("n.", "n. 乌托邦；理想社会", 6600),
    "utopian": ("adj.", "adj. 乌托邦式的；空想的", 6900),
    "odyssey": ("n.", "n. 漫长而充满冒险的旅程", 7200),
    "epiphany": ("n.", "n. 顿悟；突然的灵感", 7100),
    "stoic": ("adj. / n.", "adj. 坚忍克己的\nn. 坚忍淡然的人", 7300),
    "maxim": ("n.", "n. 格言；准则；座右铭", 7400),
    "mantra": ("n.", "n. 口头禅；信条；咒语", 6600),
    "artisanal": ("adj.", "adj. 手工精制的；传统工艺的", 7200),
    "discernment": ("n.", "n. 洞察力；辨别力；鉴赏力", 7700),
    "communion": ("n.", "n. 心灵相通；交流；圣餐", 7400),
    "implosion": ("n.", "n. 内爆；内部突然瓦解", 7800),
    "meltdown": ("n.", "n. 彻底崩溃；暴怒失控；堆芯熔毁", 5900),
    "overreaction": ("n.", "n. 反应过度", 6100),
    "rejuvenation": ("n.", "n. 恢复活力；焕然一新", 7600),
    "hardcore": ("adj.", "adj. 核心的；铁杆的；硬核的", 5800),
    "diehard": ("adj. / n.", "adj. 顽固的；死忠的\nn. 顽固派；铁杆粉丝", 6900),
    "hardline": ("adj.", "adj. 强硬派的；不妥协的", 6600),
    "facelift": ("n.", "n. 外观翻新；改头换面；面部拉皮", 7100),
    "overland": ("adj. / adv.", "adj. 陆路的\nadv. 经由陆路", 7200),
    "overdone": ("adj.", "adj. 做得过火的；煮得过老的", 6800),
    "proven": ("adj.", "adj. 已证实的；经检验可靠的", 3800),
    "withdrawn": ("adj.", "adj. 内向寡言的；退缩的", 5900),
    "unspoken": ("adj.", "adj. 心照不宣的；未说出口的", 6100),
    "unrelated": ("adj.", "adj. 无关的；不相干的", 4900),
    "unjustified": ("adj.", "adj. 无正当理由的；不合理的", 6300),
    "unscheduled": ("adj.", "adj. 未列入计划的；临时的", 6700),
    "unfulfilled": ("adj.", "adj. 未实现的；壮志未酬的", 6900),
    "unexplained": ("adj.", "adj. 原因不明的；未获解释的", 5800),
    "undamaged": ("adj.", "adj. 完好无损的", 5700),
    "unusable": ("adj.", "adj. 无法使用的", 6200),
    "organisation": ("n.", "n. 组织；机构（英式拼写，同 organization）", 3200),
    "rumour": ("n. / v.", "n. 谣言；传闻（英式拼写，同 rumor）\nv. 谣传", 4300),
    "tranquillity": ("n.", "n. 宁静；平静（英式拼写，同 tranquility）", 6800),
    "amphitheatre": ("n.", "n. 圆形剧场；阶梯讲堂（英式拼写）", 7900),
}

# Curated high-frequency EFL learner confusable groups (bidirectional!)
CURATED_CONFUSABLES = [
    ("affect", "effect", "affect 常作动词表示「影响」；effect 常作名词表示「效果、影响」，作动词时指「实现」。"),
    ("adapt", "adopt", "adapt 意为「适应；改编」（含 a）；adopt 意为「采纳；收养」（含 o）。"),
    ("adapt", "adept", "adapt 是动词「适应；改编」；adept 常作形容词「熟练的、内行的」。"),
    ("complement", "compliment", "complement（含 e）指「补充、相辅相成」；compliment（含 i）指「称赞、恭维」。"),
    ("principal", "principle", "principal 指「主要的；校长」；principle 仅作名词，指「原则、原理」。"),
    ("stationary", "stationery", "stationary（-ary）是形容词「静止的」；stationery（-ery）是名词「文具」。"),
    ("desert", "dessert", "desert（单 s）是「沙漠」或动词「抛弃」；dessert（双 s）是餐后「甜点」。"),
    ("aboard", "abroad", "aboard 指「在船/飞机/车上」；abroad 指「在国外、到海外」。"),
    ("altitude", "attitude", "altitude 指海拔「高度」；attitude 指「态度、看法」。"),
    ("discreet", "discrete", "discreet 指言行「谨慎周到的」；discrete 指「离散的、互不相连的」。"),
    ("elicit", "illicit", "elicit 是动词「引出、诱出」；illicit 是形容词「非法的、违禁的」。"),
    ("emigrate", "immigrate", "emigrate 强调从原居住国「移出」；immigrate 强调「移入」新国家定居。"),
    ("persecute", "prosecute", "persecute 指「迫害、残害」；prosecute 指依法「起诉、检控」。"),
    ("precede", "proceed", "precede 指在时间或位置上「先于」；proceed 指「继续进行、前进」。"),
    ("statue", "statute", "statue 是「雕像、塑像」；statute 是成文「法令、法规」。"),
    ("statue", "stature", "statue 是「雕像」；stature 指「身高」或「声望、地位」。"),
    ("stature", "statute", "stature 指「身高、声望」；statute 指「法令、法规」。"),
    ("conscience", "conscious", "conscience 是名词「良心、良知」；conscious 是形容词「有意识的、察觉到的」。"),
    ("economic", "economical", "economic 指与经济体制相关的「经济的」；economical 指「节俭的、实惠的」。"),
    ("historic", "historical", "historic 指「具有重大历史意义的」；historical 指「历史上的、与历史研究有关的」。"),
    ("classic", "classical", "classic 指「经典的、典型的」；classical 特指「古典音乐或古典文化的」。"),
    ("sensible", "sensitive", "sensible 指「明智的、合情理的」；sensitive 指「敏感的、易受影响的」。"),
    ("respectable", "respectful", "respectable 指「体面的、值得尊敬的」；respectful 指对他人「恭敬有礼的」。"),
    ("respectful", "respective", "respectful 指「恭敬有礼的」；respective 指「各自的、分别的」。"),
    ("imaginative", "imaginary", "imaginative 指「富有想象力的」；imaginary 指「虚构的、假想的」。"),
    ("imaginative", "imaginable", "imaginative 指「富有想象力的」；imaginable 指「可想象到的」（常与最高级连用）。"),
    ("continual", "continuous", "continual 指「频繁重复但有间断的」；continuous 指「持续不断、无间断的」。"),
    ("industrial", "industrious", "industrial 指「工业的、产业的」；industrious 指人「勤奋的、刻苦的」。"),
    ("childish", "childlike", "childish 含贬义「幼稚任性的」；childlike 含褒义「天真纯洁的」。"),
    ("literal", "literary", "literal 指「字面上的」；literary 指「文学的」。"),
    ("literary", "literate", "literary 指「文学的」；literate 指「识字的、有读写能力的」。"),
    ("considerate", "considerable", "considerate 指待人「体贴周到的」；considerable 指数量或程度「相当大的」。"),
    ("exhausted", "exhaustive", "exhausted 指人「筋疲力尽的」；exhaustive 指调查或清单「详尽彻底的」。"),
    ("intense", "intensive", "intense 指程度或情感「强烈的」；intensive 指工作或训练「密集集中的」。"),
    ("successive", "successful", "successive 指「连续不断的、接连的」；successful 指「成功的」。"),
    ("arise", "arouse", "arise 是不及物动词「出现、产生」；arouse 是及物动词「激起、唤醒」。"),
    ("assure", "ensure", "assure 常接人作宾语，表示「向某人保证」；ensure 接事作宾语，表示「确保发生」。"),
    ("ensure", "insure", "ensure 指「确保、保证」；insure 主要指「给…投保、买保险」。"),
    ("attribute", "contribute", "attribute 指「把…归因于」；contribute 指「贡献、促成、投稿」。"),
    ("simulate", "stimulate", "simulate 指「模拟、假装」；stimulate 指「刺激、激发、促进」。"),
    ("council", "counsel", "council 指「委员会、议会」；counsel 指「忠告、法律顾问」或动词「建议」。"),
    ("dairy", "diary", "dairy（ai）指「乳制品、奶牛场」；diary（ia）指「日记、记事簿」。"),
    ("angel", "angle", "angel（-gel）是「天使」；angle（-gle）是「角度、视角」。"),
    ("wander", "wonder", "wander（含 a）指「漫步、游荡」；wonder（含 o）指「好奇、想知道；奇迹」。"),
    ("quiet", "quite", "quiet（-et）是形容词「安静的」；quite（-te）是副词「相当、十分」。"),
    ("quiet", "quit", "quiet 是「安静的」；quit 是动词「退出、辞职、停止」。"),
    ("loose", "lose", "loose（双 o，读 /s/）是形容词「松动的」；lose（单 o，读 /z/）是动词「失去、输掉」。"),
    ("breath", "breathe", "breath（无 e）是名词「呼吸、气息」；breathe（有 e）是动词「呼吸」。"),
    ("cloth", "clothe", "cloth 是名词「布料」；clothe 是动词「给…穿衣」。"),
    ("bath", "bathe", "bath 常作名词「洗澡、浴缸」；bathe 常作动词「沐浴、冲洗」。"),
    ("advice", "advise", "advice（-ce）是不可数名词「建议」；advise（-se）是动词「建议、劝告」。"),
    ("device", "devise", "device（-ce）是名词「设备、装置」；devise（-se）是动词「设计、想出」。"),
    ("custom", "costume", "custom 指「习俗、惯例」（复数可指海关）；costume 指「戏服、装束」。"),
    ("personnel", "personal", "personnel（双 n，重音在后）是集合名词「全体人员、人事部门」；personal 是「个人的」。"),
    ("morale", "moral", "morale（末尾有 e）指「士气、精神面貌」；moral 指「道德的；寓意」。"),
    ("medal", "metal", "medal（含 d）是「奖章、勋章」；metal（含 t）是「金属」。"),
    ("pedal", "petal", "pedal（含 d）是「踏板；踩踏板」；petal（含 t）是花朵的「花瓣」。"),
    ("phase", "phrase", "phase（无 r）指发展的「阶段、时期」；phrase（含 r）指语言中的「短语、措辞」。"),
    ("vocation", "vacation", "vocation（含 o）指「职业、使命」；vacation（含 a）指「假期、休假」。"),
    ("access", "assess", "access 指「进入、获取权限」；assess 指「评估、估算」。"),
    ("access", "excess", "access 指「通道、获取」；excess 指「过量、超额」。"),
    ("accept", "except", "accept 是动词「接受」；except 常作介词「除…之外」。"),
    ("except", "expect", "except 指「除…之外」；expect 指「预料、期待」。"),
    ("allusion", "illusion", "allusion 指「暗指、典故」；illusion 指「错觉、幻觉」。"),
    ("illusion", "delusion", "illusion 指感官或认知上的「错觉」；delusion 指固执难改的「妄想」。"),
    ("collision", "collusion", "collision 指物理或利益「碰撞、冲突」；collusion 指暗中「串通、勾结」。"),
    ("conservation", "conversation", "conservation 指自然或资源的「保护、节约」；conversation 指「交谈、对话」。"),
    ("deceased", "diseased", "deceased 指「已故的」；diseased 指「患病的、病态的」。"),
    ("decent", "descent", "decent 指「体面的、像样的」；descent 指「下降；血统」。"),
    ("descent", "dissent", "descent 指「下降；血统」；dissent 指「异议、反对意见」。"),
    ("defer", "differ", "defer 指「推迟」或「遵从」；differ 指「不同、有分歧」。"),
    ("defuse", "diffuse", "defuse 指「拆除引信、缓和紧张局势」；diffuse 指「扩散、弥漫」。"),
    ("eligible", "illegible", "eligible 指「符合资格的」；illegible 指字迹「模糊难辨的」。"),
    ("eminent", "imminent", "eminent 指人「杰出的、著名的」；imminent 指事情「迫在眉睫、即将发生的」。"),
    ("envelop", "envelope", "envelop（无 e）是动词「笼罩、包住」；envelope（有 e）是名词「信封」。"),
    ("formally", "formerly", "formally 指「正式地」；formerly 指「以前、从前」。"),
    ("human", "humane", "human 指「人类的」；humane（末尾有 e）指「人道的、仁慈的」。"),
    ("later", "latter", "later（单 t）指时间「后来、稍后」；latter（双 t）指两者中的「后者」。"),
    ("marital", "martial", "marital（-ital）指「婚姻的」；martial（-tial）指「军事的、尚武的」。"),
    ("message", "massage", "message（含 e）是「消息、留言」；massage（含 a）是「按摩、推拿」。"),
    ("minor", "miner", "minor 指「较小的；未成年人」；miner 指「矿工」。"),
    ("patrol", "petrol", "patrol（含 a）指「巡逻、巡查」；petrol（含 e）是英式英语「汽油」。"),
    ("urban", "urbane", "urban 指「城市的、都市的」；urbane 指举止「文雅得体的」。"),
    ("expand", "extend", "expand 强调向四面八方「膨胀、扩大规模」；extend 强调长度或时间上的「延伸、延长」。"),
    ("comprehend", "comprehensive", "comprehend 是动词「理解、领悟」；comprehensive 是形容词「全面的、综合的」。"),
    ("comprehensive", "comprehensible", "comprehensive 指内容「全面的」；comprehensible 指「易于理解的、能懂的」。"),
]


def map_od_form_label(tags):
    t = set(tags)
    if t & {"obsolete", "archaic", "rare", "nonstandard", "dialectal"}:
        return None
    if "plural" in t and not (t & {"past", "participle", "present", "comparative", "superlative"}):
        return "复数"
    if {"past", "participle"} <= t:
        return "过去式 / 过去分词"
    if "past" in t:
        return "过去式"
    if "participle" in t and "present" in t:
        return "现在分词"
    if "third-person" in t and "singular" in t:
        return "第三人称单数"
    if "comparative" in t:
        return "比较级"
    if "superlative" in t:
        return "最高级"
    return None


def main():
    vocab_path = ASSETS / "vocabulary.json"
    words = read(vocab_path)
    locked = collect_locked_words(words)
    meaning_locked = collect_meaning_locked_words()
    counts = Counter()

    by_id = {w["id"]: w for w in words}

    # ------------------------------------------------------------------
    # STEP 1: Remove obsolete / archaic / name-noise & ultra-low-freq redundant derivatives
    # ------------------------------------------------------------------
    remove_ids = set()
    for wid in OBSOLETE_AND_NOISE_REMOVALS:
        if wid in by_id and wid not in locked:
            remove_ids.add(wid)
            counts["removedObsoleteOrNoise"] += 1

    # Also remove unlocked ultra-low-frequency (rank >= 28000) mechanical -ly / -ness derivatives
    # whose base adjective is already in vocabulary.json!
    for w in words:
        wid = w["id"]
        if wid in locked or wid in remove_ids or w["rank"] < 28000:
            continue
        if wid.endswith("ly") and len(wid) >= 7 and w["partOfSpeech"] in ("adv.", "ad."):
            bases = [
                wid[:-2],
                wid[:-3] + "y" if wid.endswith("ily") else "",
                wid[:-2] + "e",
                wid[:-4] if wid.endswith("ally") else "",
            ]
            base = next((b for b in bases if b and b in by_id and b not in remove_ids and b != wid and by_id[b]["rank"] < w["rank"]), None)
            if base:
                remove_ids.add(wid)
                counts["removedRedundantDerivatives"] += 1
                continue
        if wid.endswith("ness") and len(wid) >= 8 and w["partOfSpeech"] == "n.":
            bases = [wid[:-4], wid[:-5] + "y" if wid.endswith("iness") else ""]
            base = next((b for b in bases if b and b in by_id and b not in remove_ids and b != wid and by_id[b]["rank"] < w["rank"]), None)
            if base:
                remove_ids.add(wid)
                counts["removedRedundantDerivatives"] += 1

    words = [w for w in words if w["id"] not in remove_ids]
    # Clean dangling references to removed words across all fields
    for w in words:
        for field in ("derivatives", "synonyms", "confusables"):
            before_len = len(w.get(field, []))
            w[field] = [item for item in w.get(field, []) if item.get("word") not in remove_ids]
            counts["danglingLinksCleaned"] += before_len - len(w[field])

    by_id = {w["id"]: w for w in words}

    # ------------------------------------------------------------------
    # STEP 2: Add curated missing everyday, modern, scientific & academic words
    # ------------------------------------------------------------------
    cmu = load_cmu()
    uk_source = load_uk_source()
    uk_full_raw = {**completed_british(), **uk_supplement(), **uk_source}
    uk_overrides = read(TOOLS / "british_ipa_learner_overrides.json")
    orig_uk_path = TOOLS / "data/original-uk-pronunciation-v25.json.gz"
    orig_uk_archive = json.loads(gzip.decompress(orig_uk_path.read_bytes()))

    od_source_url = "https://github.com/ahpxex/open-dictionary/releases/tag/v2.0"
    od_license_url = "https://creativecommons.org/licenses/by-sa/4.0/"
    od_sha = "95026a4b78aa83f1f32481e8ff30ea3f7d942b648b3d6e66ef64ca3a194cb66e"

    od_missing_rows = {}
    needed_od = set(CURATED_NEW_WORDS) - set(by_id)
    with gzip.open(TOOLS / "data/open-dictionary-v2.0.jsonl.gz", "rt", encoding="utf-8") as fh:
        for line in fh:
            row = json.loads(line)
            hw = row.get("headword", "")
            if hw in needed_od:
                od_missing_rows[hw] = row

    bad_labels = {
        "archaic", "obsolete", "dated", "rare", "uncommon", "dialectal", "regional",
        "nonstandard", "misspelling", "alt-of", "vulgar", "offensive", "derogatory", "slang",
    }

    for hw, (pos_str, meaning_zh, est_rank) in sorted(CURATED_NEW_WORDS.items()):
        if hw in by_id or hw not in od_missing_rows or hw not in cmu:
            continue
        row = od_missing_rows[hw]
        us_ipa = us_variants(cmu[hw], "")
        raw_uk = uk_full_raw.get(hw, uk_full_raw.get(hw.lower(), ""))
        orig_uk_archive["vocabulary"][hw] = raw_uk
        _, uk_ipa, _ = uk_transform(hw, raw_uk, uk_source, uk_overrides)

        # Extract wordForms from OD
        seen_forms = {}
        for pg in row.get("pos_groups", []):
            if pg.get("proper_name"):
                continue
            for f in pg.get("forms", []):
                txt = (f.get("text") or "").strip()
                if not txt or not re.fullmatch(r"[a-z]+", txt) or txt == hw:
                    continue
                lbl = map_od_form_label(f.get("tags", []))
                if lbl and txt not in seen_forms:
                    seen_forms[txt] = lbl
        word_forms = [{"word": k, "meaningZh": v} for k, v in list(seen_forms.items())[:6]]
        acceptable_tokens = {hw} | set(seen_forms.keys())

        # Extract 2 clean bilingual examples containing hw or one of its wordForms
        ex_cands = []
        seen_en = set()
        for pg in row.get("pos_groups", []):
            if pg.get("proper_name"):
                continue
            for s in pg.get("meanings", []):
                if set(s.get("labels", [])) & bad_labels:
                    continue
                is_core = s.get("priority") == "core"
                for e in s.get("examples", []):
                    en = (e.get("text") or "").strip()
                    zh = (e.get("translation") or "").strip()
                    if not en or en in seen_en or not zh or not re.search(r"[\u4e00-\u9fff]", zh):
                        continue
                    if re.search(r"[A-Za-z]{2,}", zh):
                        continue
                    if not (5 <= len(en.split()) <= 24) or not en[:1].isupper() or en[-1] not in ".!?":
                        continue
                    if any(c in en for c in ("\n", "[", "]", "…")):
                        continue
                    toks = set(re.findall(r"[a-z]+(?:['’][a-z]+)?", en.lower()))
                    toks |= {t[:-2] for t in toks if t.endswith(("'s", "’s"))}
                    if not (toks & acceptable_tokens):
                        continue
                    seen_en.add(en)
                    overlap = len(grams(s.get("short_gloss", "")) & grams(meaning_zh))
                    ex_cands.append((is_core, overlap, -abs(len(en.split()) - 10), {
                        "en": en,
                        "zh": zh,
                        "source": "Open Dictionary v2.0（基于维基词典的机器扩写）",
                        "attribution": "ahpxex/open-dictionary contributors and Wiktionary contributors · CC BY-SA 4.0",
                        "sourceUrl": od_source_url,
                        "translationSourceUrl": od_source_url,
                        "licenseUrl": od_license_url,
                        "sourceEntryId": row.get("entry_id", ""),
                        "sourceSenseId": s.get("sense_id", ""),
                        "sourcePos": pg.get("pos", ""),
                        "sourceSnapshotSHA256": od_sha,
                        "sourceHeadwordUrl": "https://en.wiktionary.org/wiki/" + hw,
                        "generationDisclosure": "Public dataset: Wiktionary-grounded model-generated learner content.",
                    }))
        ex_cands.sort(key=lambda x: x[:3], reverse=True)
        examples = [x[3] for x in ex_cands[:2]]
        if len(examples) < 2:
            continue

        entry = {
            "id": hw,
            "word": hw,
            "pronunciationUs": us_ipa,
            "pronunciationUk": uk_ipa,
            "partOfSpeech": pos_str,
            "meaningZh": meaning_zh,
            "difficulty": 5,
            "rank": est_rank,
            "examples": examples,
            "collocations": [],
            "derivatives": [],
            "confusables": [],
            "wordForms": word_forms,
            "synonyms": [],
        }
        words.append(entry)
        by_id[hw] = entry
        counts["addedNewWords"] += 1

    # Persist updated original-uk-pronunciation-v25.json.gz (deterministic mtime=0) and sync to assets/british_ipa/
    uk_gz_bytes = gzip.compress(
        json.dumps(orig_uk_archive, ensure_ascii=False, separators=(",", ":")).encode("utf-8"),
        mtime=0,
    )
    orig_uk_path.write_bytes(uk_gz_bytes)
    (ASSETS / "british_ipa/original-uk-pronunciation-v25.json.gz").write_bytes(uk_gz_bytes)

    # Re-assign levels consistently with learning-order-v6 across all words (including newly added ones)
    vl.assign_levels(words)

    # Verify every Band 1-5 word has 2 bilingual examples
    for w in words:
        if w["difficulty"] <= 5:
            assert sum(bool(e.get("en")) and bool(e.get("zh")) for e in w["examples"]) == 2, f"Band <=5 word missing 2 bilingual examples: {w['id']}"

    # ------------------------------------------------------------------
    # STEP 3: Repair polluted glosses, wrong POS, and broken/duplicate relations
    # ------------------------------------------------------------------
    explicit_repairs = {
        "vanished": ("adj. / v.", "adj. 消失了的；不复存在的\nv. 消失；突然不见（vanish 的过去式和过去分词）"),
        "fired": ("adj. / v.", "adj. 被解雇的；充满热情的\nv. 开火；解雇（fire 的过去式和过去分词）"),
        "bared": ("v.", "v. 露出；使裸露（bare 的过去式和过去分词）"),
        "breasted": ("adj.", "adj. 有…胸部的（常构成复合形容词）"),
        "evolved": ("adj. / v.", "adj. 进化了的；高度演化的\nv. 进化；逐步发展（evolve 的过去式和过去分词）"),
        "fertilized": ("adj. / v.", "adj. 已受精的；施过肥的\nv. 使受精；施肥（fertilize 的过去式和过去分词）"),
        "supported": ("adj. / v.", "adj. 受支持的；有支撑的\nv. 支持；支撑（support 的过去式和过去分词）"),
        "sonorous": ("adj.", "adj. 洪亮的；响亮浑厚的"),
        "shh": ("interj.", "interj. 嘘（示意安静）"),
        "mined": ("v. / adj.", "v. 开采；布雷（mine 的过去式和过去分词）\nadj. 布有地雷的"),
        "microwaved": ("v. / adj.", "v. 用微波炉加热（microwave 的过去式和过去分词）\nadj. 微波加热的"),
    }
    repaired_meanings = {}
    for wid, (new_pos, new_m) in explicit_repairs.items():
        if wid in by_id and wid not in meaning_locked:
            by_id[wid]["partOfSpeech"] = new_pos
            by_id[wid]["meaningZh"] = new_m
            repaired_meanings[wid] = new_m
            counts["explicitGlossRepaired"] += 1

    # Strip trailing ECDICT person-name lines like `n. (Beach)人名；...` or trailing surname noise
    for w in words:
        wid = w["id"]
        if wid in meaning_locked:
            continue
        lines = [ln.strip() for ln in w["meaningZh"].splitlines() if ln.strip()]
        cleaned_lines = [ln for ln in lines if not re.match(r"^n\.\s*\([A-Z][a-z]+\)人名", ln)]
        if len(cleaned_lines) < len(lines) and cleaned_lines:
            w["meaningZh"] = "\n".join(cleaned_lines)
            repaired_meanings[wid] = w["meaningZh"]
            counts["personNameNoiseStripped"] += 1

    # Sync newly repaired meanings into nested derivatives/confusables where exact target was referenced
    if repaired_meanings:
        for w in words:
            for field in ("derivatives", "confusables"):
                for item in w.get(field, []):
                    tw = item.get("word")
                    if tw in repaired_meanings:
                        prefix = "词族关联 · " if item["meaningZh"].startswith("词族关联 · ") else (
                            "词族关联：" if item["meaningZh"].startswith("词族关联：") else ""
                        )
                        item["meaningZh"] = prefix + repaired_meanings[tw]

    # Clean pure-inflection entries wrongly placed in `derivatives` (e.g. tie -> tying, go -> going)
    for w in words:
        wid = w["id"]
        f_words = {f["word"] for f in w.get("wordForms", [])}
        cleaned_derivs = []
        for d in w.get("derivatives", []):
            dw = d["word"]
            dm = d["meaningZh"].strip()
            is_pure_infl_gloss = bool(re.fullmatch(
                r"(?:[a-z]+\.\s*)?[A-Za-z]+\s*的(?:过去式|过去分词|现在分词|复数|第三人称单数|比较级|最高级)(?:[；;，,和与/\s]*(?:过去式|过去分词|现在分词|复数|第三人称单数|比较级|最高级))*",
                dm,
            ))
            if is_pure_infl_gloss or (dw in f_words and dw in by_id and dw in explicit_repairs):
                counts["pureInflectionRemovedFromDerivatives"] += 1
                continue
            # Also if dw is in f_words AND dw's meaning is purely verb inflection or trivial -ing/-ed without distinct noun/adj
            if dw in f_words and (dw.endswith("ing") or dw.endswith("ed")) and wid not in ("say", "be", "build", "paint", "write", "read", "draw", "feel", "mean", "meet", "train", "learn", "open", "begin", "end", "live", "work", "set", "find", "turn", "ear", "cloth"):
                if dw not in by_id:
                    counts["pureInflectionRemovedFromDerivatives"] += 1
                    continue
            cleaned_derivs.append(d)
        w["derivatives"] = cleaned_derivs

    # Resolve contradictory overlap between `synonyms` and `confusables` on the same entry,
    # while preserving exact items locked by `replaced_lexical_v30.json`!
    v30_locked_items = {}
    for row in read(TOOLS / "replaced_lexical_v30.json"):
        if row.get("reason") == "同步与旧完整词义完全相同的引用":
            old = row["original"]
            v30_locked_items[(row["wordId"], row["field"], old["word"])] = old

    for w in words:
        wid = w["id"]
        conf_by_w = {c["word"]: c for c in w.get("confusables", [])}
        syn_by_w = {s["word"]: s for s in w.get("synonyms", [])}
        overlap = set(conf_by_w) & set(syn_by_w)
        if not overlap:
            continue
        w["synonyms"] = [
            s for s in w.get("synonyms", [])
            if s["word"] not in overlap
            or (wid, "synonyms", s["word"]) in v30_locked_items
            or conf_by_w[s["word"]].get("note", "").startswith("形近对照")
        ]
        w["confusables"] = [
            c for c in w.get("confusables", [])
            if c["word"] not in overlap
            or (wid, "confusables", c["word"]) in v30_locked_items
            or not c.get("note", "").startswith("形近对照")
        ]
        counts["synonymConfusableOverlapResolved"] += len(overlap)

    # Restore any v30_locked_items if previously removed
    for (wid, field, target_w), old_obj in v30_locked_items.items():
        if wid in by_id and target_w in by_id:
            entry = by_id[wid]
            if not any(all(r.get(k) == v for k, v in old_obj.items() if k != "meaningZh") for r in entry[field]):
                restored = copy.deepcopy(old_obj)
                restored["meaningZh"] = by_id[target_w]["meaningZh"]
                entry[field].insert(0, restored)

    # ------------------------------------------------------------------
    # STEP 4: Enrich missing derivatives, curated confusables, homophones & shape neighbors
    # ------------------------------------------------------------------
    # Collect historical meaningFixes so newly added relation glosses match replay expectations!
    hist_meaning_fixes = {}
    for fn in ["internal_content_v12.json", "internal_content_v13.json", "learning_content_v14.json"]:
        for k, v in read(TOOLS / fn).get("meaningFixes", {}).items():
            hist_meaning_fixes[k] = v["meaningZh"]

    def canonical_gloss(wid):
        return hist_meaning_fixes.get(wid, by_id[wid]["meaningZh"])

    # Collect banned pairs from internal_content_v13.json detailFixes (e.g. butter->butt, tower->tow)
    v13_data = read(TOOLS / "internal_content_v13.json")
    banned_relations = set()
    for fix in v13_data.get("detailFixes", []):
        if fix.get("new") is None:
            banned_relations.add((fix["word"], fix["field"], fix["matchWord"]))
            banned_relations.add((fix["matchWord"], fix["field"], fix["word"]))
    for w in words:
        for field in ("derivatives", "synonyms", "confusables"):
            w[field] = [x for x in w.get(field, []) if (w["id"], field, x.get("word")) not in banned_relations]

    # 4a. Bidirectional derivative completion (respecting cap of 4 in validate())
    for w in words:
        wid = w["id"]
        for d in list(w.get("derivatives", [])):
            dw = d["word"]
            if dw not in by_id or dw == wid or (dw, "derivatives", wid) in banned_relations:
                continue
            target = by_id[dw]
            if len(target["derivatives"]) >= 4:
                continue
            existing_d = {x["word"] for x in target["derivatives"]}
            existing_f = {x["word"] for x in target["wordForms"]}
            if wid not in existing_d and wid not in existing_f:
                target["derivatives"].append({
                    "word": wid,
                    "meaningZh": canonical_gloss(wid),
                    "source": "项目词族双向互证补全 v33 · CC0",
                })
                counts["bidirectionalDerivativesAdded"] += 1

    # 4b. Morphological family completion for words still missing derivatives (especially newly added words & roots)
    suffix_rules = [
        ("ly", ["", "e"]),
        ("ness", [""]),
        ("ment", ["", "e"]),
        ("able", ["", "e"]),
        ("ible", ["", "e"]),
        ("ation", ["e", ""]),
        ("ion", ["", "e"]),
        ("ity", ["", "e"]),
        ("er", ["", "e"]),
        ("or", ["", "e"]),
        ("ive", ["", "e"]),
        ("ous", ["", "e"]),
        ("al", ["", "e"]),
        ("ful", [""]),
        ("less", [""]),
    ]
    prefix_rules = ["un", "re", "dis", "mis", "over", "under", "out", "sub", "inter", "super", "anti", "auto", "co", "de", "pre", "non"]

    family_children = defaultdict(list)
    for w in words:
        wid = w["id"]
        if not wid.islower() or len(wid) < 5:
            continue
        f_set = {f["word"] for f in w.get("wordForms", [])}
        for suf, restores in suffix_rules:
            if wid.endswith(suf) and len(wid) - len(suf) >= 4:
                stem = wid[:-len(suf)]
                for r in restores:
                    cand = stem + r
                    if cand in by_id and cand != wid and wid not in {f["word"] for f in by_id[cand].get("wordForms", [])}:
                        if grams(w["meaningZh"]) & grams(by_id[cand]["meaningZh"]):
                            family_children[cand].append(wid)
                            family_children[wid].append(cand)
        for pre in prefix_rules:
            if wid.startswith(pre) and len(wid) - len(pre) >= 4:
                cand = wid[len(pre):]
                if cand in by_id and cand != wid and cand not in f_set:
                    if grams(w["meaningZh"]) & grams(by_id[cand]["meaningZh"]):
                        family_children[cand].append(wid)
                        family_children[wid].append(cand)

    for wid, relatives in family_children.items():
        w = by_id[wid]
        if len(w["derivatives"]) >= 4:
            continue
        existing_d = {x["word"] for x in w["derivatives"]}
        existing_f = {x["word"] for x in w["wordForms"]}
        relatives_sorted = sorted(set(relatives), key=lambda r: (by_id[r]["rank"], r))
        for rel in relatives_sorted:
            if len(w["derivatives"]) >= 4:
                break
            if rel not in existing_d and rel not in existing_f and rel != wid and (wid, "derivatives", rel) not in banned_relations:
                w["derivatives"].append({
                    "word": rel,
                    "meaningZh": canonical_gloss(rel),
                    "source": "词根词缀语义互证补全 v33 · CC0",
                })
                existing_d.add(rel)
                counts["morphDerivativesAdded"] += 1

    # 4c. Symmetric completion of existing non-auto confusables + curated EFL confusable pairs!
    content_v29_pairs = {tuple(sorted(r["words"])) for r in read(TOOLS / "content_review_v29.json").get("homophoneCorrections", [])}

    for a, b, note in CURATED_CONFUSABLES:
        if a not in by_id or b not in by_id or tuple(sorted((a, b))) in content_v29_pairs:
            continue
        for src, dst in ((a, b), (b, a)):
            entry = by_id[src]
            # Remove from synonyms if present (unless locked by v30) so we don't re-create overlap
            entry["synonyms"] = [
                s for s in entry.get("synonyms", [])
                if s["word"] != dst or (src, "synonyms", dst) in v30_locked_items
            ]
            existing_c = {c["word"]: c for c in entry["confusables"]}
            if dst in existing_c:
                if existing_c[dst]["note"].startswith("形近对照") and (src, "confusables", dst) not in v30_locked_items:
                    existing_c[dst]["note"] = note
                    existing_c[dst]["meaningZh"] = canonical_gloss(dst)
                    counts["upgradedShapeToCuratedConfusable"] += 1
            elif len(entry["confusables"]) < 6:
                entry["confusables"].insert(0, {
                    "word": dst,
                    "meaningZh": canonical_gloss(dst),
                    "note": note,
                })
                counts["curatedConfusablesAdded"] += 1

    # Symmetric completion for existing curated confusables
    for w in words:
        wid = w["id"]
        for c in list(w.get("confusables", [])):
            cw = c["word"]
            note = c.get("note", "")
            if note.startswith("形近对照") or cw not in by_id or cw == wid:
                continue
            target = by_id[cw]
            target_c_words = {x["word"] for x in target["confusables"]}
            target_s_words = {x["word"] for x in target["synonyms"]}
            if wid not in target_c_words and wid not in target_s_words and len(target["confusables"]) < 6:
                target["confusables"].insert(0, {
                    "word": wid,
                    "meaningZh": canonical_gloss(wid),
                    "note": note,
                })
                counts["symmetricConfusablesAdded"] += 1

    # 4d. Verified exact primary-US-IPA homophones across vocabulary!
    by_primary_us = defaultdict(list)
    all_forms_map = {w["id"]: {f["word"] for f in w.get("wordForms", [])} for w in words}
    for w in words:
        if not w["id"].islower() or len(w["id"]) < 3:
            continue
        primary_us = w["pronunciationUs"].split(", ")[0].strip()
        if primary_us:
            by_primary_us[primary_us].append(w["id"])

    for ipa_val, group in by_primary_us.items():
        if len(group) < 2 or len(group) > 5:
            continue
        for a in group:
            for b in group:
                if a == b or tuple(sorted((a, b))) in content_v29_pairs:
                    continue
                if b in all_forms_map[a] or a in all_forms_map[b]:
                    continue
                entry = by_id[a]
                if len(entry["confusables"]) >= 6:
                    continue
                existing_c = {c["word"] for c in entry["confusables"]}
                existing_s = {s["word"] for s in entry["synonyms"]}
                existing_d = {d["word"] for d in entry["derivatives"]}
                if b not in existing_c and b not in existing_s and b not in existing_d:
                    entry["confusables"].append({
                        "word": b,
                        "meaningZh": canonical_gloss(b),
                        "note": "同音对照：美式主读音相同，注意区分拼写与词义。",
                    })
                    counts["homophonesAdded"] += 1

    # 4e. High-signal minimal-edit spelling near-neighbors (`形近对照`) for words with 0 confusables!
    del_buckets = defaultdict(list)
    frame_buckets = defaultdict(list)
    eligible_shape_words = [
        w["id"] for w in words
        if w["id"].islower() and 4 <= len(w["id"]) <= 15
    ]
    for wid in eligible_shape_words:
        if len(wid) <= 12:
            for i in range(len(wid)):
                del_buckets[(len(wid), i, wid[:i] + wid[i + 1:])].append(wid)
                del_buckets[("del", wid[:i] + wid[i + 1:])].append(wid)
        if len(wid) >= 7:
            frame_buckets[(len(wid), wid[:3], wid[-3:])].append(wid)
            frame_buckets[(len(wid), wid[:4], wid[-2:])].append(wid)
            frame_buckets[(len(wid), wid[:2], wid[-4:])].append(wid)

    for w in words:
        wid = w["id"]
        if w["confusables"] or not wid.islower() or not (4 <= len(wid) <= 15):
            continue
        f_set = all_forms_map[wid]
        d_set = {d["word"] for d in w["derivatives"]}
        s_set = {s["word"] for s in w["synonyms"]}
        exclude = {wid} | f_set | d_set | s_set
        neighbors = set()
        if len(wid) <= 12:
            for i in range(len(wid)):
                for cand in del_buckets[(len(wid), i, wid[:i] + wid[i + 1:])]:
                    if cand not in exclude:
                        neighbors.add(cand)
            for i in range(len(wid) - 1):
                if wid[i] != wid[i + 1]:
                    swapped = wid[:i] + wid[i + 1] + wid[i] + wid[i + 2:]
                    if swapped in by_id and swapped not in exclude:
                        neighbors.add(swapped)
            for i in range(len(wid)):
                sub = wid[:i] + wid[i + 1:]
                if len(sub) >= 4 and sub in by_id and sub not in exclude:
                    neighbors.add(sub)
            for cand in del_buckets[("del", wid)]:
                if cand not in exclude and cand not in all_forms_map.get(cand, set()):
                    neighbors.add(cand)
        if len(wid) >= 7:
            for key in ((len(wid), wid[:3], wid[-3:]), (len(wid), wid[:4], wid[-2:]), (len(wid), wid[:2], wid[-4:])):
                for cand in frame_buckets[key]:
                    if cand not in exclude and sum(c1 != c2 for c1, c2 in zip(wid, cand)) <= 2:
                        neighbors.add(cand)

        # Filter out trivial inflection-like pairs (+s, +d, +r) and distant difficulty bands
        filtered = []
        for cand in neighbors:
            if wid in all_forms_map.get(cand, set()) or cand in f_set:
                continue
            if cand == wid + "s" or wid == cand + "s" or cand == wid + "d" or wid == cand + "d" or cand == wid + "r" or wid == cand + "r":
                continue
            cw = by_id[cand]
            if abs(cw["difficulty"] - w["difficulty"]) <= 3:
                filtered.append(cand)
        filtered.sort(key=lambda c: (abs(by_id[c]["difficulty"] - w["difficulty"]), by_id[c]["rank"], c))
        for cand in filtered[:2]:
            w["confusables"].append({
                "word": cand,
                "meaningZh": canonical_gloss(cand),
                "note": "形近对照：拼写十分接近，注意区分字母差异与各自词义。",
            })
            counts["shapeNeighborsAdded"] += 1

    # ------------------------------------------------------------------
    # STEP 5: Update inflection_headwords.json (demote pure inflections + low-freq transparent derivatives)
    # ------------------------------------------------------------------
    infl_path = ASSETS / "inflection_headwords.json"
    inflections = {k: v for k, v in read(infl_path).items() if k in by_id and v in by_id}

    # Demote remaining pure inflections & polluted-now-repaired participial forms
    for wid, base in [
        ("steroids", "steroid"), ("fastest", "fast"), ("bared", "bare"), ("mined", "mine"),
        ("microwaved", "microwave"), ("sprayed", "spray"), ("penned", "pen"),
        ("evolved", "evolve"), ("fertilized", "fertilize"), ("supported", "support"),
        ("translated", "translate"), ("transferred", "transfer"), ("vanished", "vanish"),
        ("fired", "fire"), ("beached", "beach"), ("robed", "robe"), ("baited", "bait"),
        ("battling", "battle"), ("totaled", "total"),
    ]:
        if wid in by_id and base in by_id and wid not in inflections:
            inflections[wid] = base
            counts["demotedInflections"] += 1

    # Demote remaining low-frequency (rank >= 20000) transparent mechanical -ly / -ness derivatives
    # so they remain available for lookup/tests without cluttering independent new-word flashcards!
    for w in words:
        wid = w["id"]
        if wid in inflections or w["rank"] < 20000:
            continue
        if wid.endswith("ly") and len(wid) >= 7 and w["partOfSpeech"] in ("adv.", "ad."):
            bases = [
                wid[:-2],
                wid[:-3] + "y" if wid.endswith("ily") else "",
                wid[:-2] + "e",
                wid[:-4] if wid.endswith("ally") else "",
            ]
            base = next((b for b in bases if b and b in by_id and b != wid and by_id[b]["rank"] < w["rank"]), None)
            if base:
                inflections[wid] = base
                counts["demotedTransparentDerivatives"] += 1
                continue
        if wid.endswith("ness") and len(wid) >= 8 and w["partOfSpeech"] == "n.":
            bases = [wid[:-4], wid[:-5] + "y" if wid.endswith("iness") else ""]
            base = next((b for b in bases if b and b in by_id and b != wid and by_id[b]["rank"] < w["rank"]), None)
            if base:
                inflections[wid] = base
                counts["demotedTransparentDerivatives"] += 1

    save(infl_path, dict(sorted(inflections.items())))

    # ------------------------------------------------------------------
    # STEP 6: Ensure 100% idempotence under historical v12 / v13 / v14 replays & validate!
    # ------------------------------------------------------------------
    # Apply v12 review once (preserving moped learner US IPA) so any newly added relation glosses/reuse match!
    moped_us = by_id["moped"]["pronunciationUs"]
    replay_v12(words)
    by_id["moped"]["pronunciationUs"] = moped_us

    # Verify validate_vocab passes on every single entry!
    words.sort(key=lambda item: (item["rank"], item["id"]))
    validate_vocab(words)

    # Sync related_pronunciations.json
    related_path = ASSETS / "related_pronunciations.json"
    related = read(related_path)
    referenced_non_vocab = set()
    for w in words:
        for field in ("derivatives", "synonyms", "confusables"):
            for item in w.get(field, []):
                t = (item.get("word") or "").strip()
                if t and t not in by_id:
                    referenced_non_vocab.add(t)
    keep_keys = referenced_non_vocab | {"what", "when", "which", "reader", "car", "abominate"}
    trimmed_related = {}
    for k in sorted(keep_keys):
        if k in by_id:
            trimmed_related[k] = {"us": by_id[k]["pronunciationUs"], "uk": by_id[k]["pronunciationUk"]}
        elif k in related:
            trimmed_related[k] = related[k]
    save(related_path, trimmed_related)
    save(TOOLS / "related_pronunciations_v17.json", trimmed_related)

    # Save vocabulary.json & update dictionary_sources.json
    save(vocab_path, words, compact=True)
    manifest_path = ASSETS / "dictionary_sources.json"
    manifest = read(manifest_path)
    manifest["contentVersion"] = 33
    manifest["wordCount"] = len(words)
    manifest["vocabularySha256"] = sha256(vocab_path)
    manifest["relatedPronunciations"]["sha256"] = sha256(related_path)
    manifest["britishPronunciationWordCount"] = sum(bool(w["pronunciationUk"]) for w in words)
    manifest["missingBritishPronunciationWordCount"] = sum(not w["pronunciationUk"] for w in words)
    if "britishLearnerIpaV27" in manifest:
        manifest["britishLearnerIpaV27"]["originalArchiveSha256"] = sha256(orig_uk_path)
    manifest["wordFormItemCount"] = sum(len(w["wordForms"]) for w in words)
    manifest["derivativeItemCount"] = sum(len(w["derivatives"]) for w in words)
    manifest["collocationItemCount"] = sum(len(w["collocations"]) for w in words)
    manifest["exampleItemCount"] = sum(len(w["examples"]) for w in words)
    manifest["synonymWordCount"] = sum(bool(w["synonyms"]) for w in words)
    manifest["enhancedCounts"] = {
        f: sum(bool(w[f]) for w in words)
        for f in ("examples", "collocations", "derivatives", "confusables", "wordForms", "synonyms")
    }
    manifest["enhancedCountsByDifficulty"] = {
        str(d): sum(bool(w["examples"]) for w in words if w["difficulty"] == d)
        for d in range(1, 11)
    }
    manifest["bilingualExampleWordCount"] = sum(any(e.get("zh") for e in w["examples"]) for w in words)
    manifest["englishOnlyExampleWordCount"] = sum(bool(w["examples"]) and not any(e.get("zh") for e in w["examples"]) for w in words)
    manifest["completeCoreWordCount"] = sum(all(w[f] for f in ("examples", "collocations", "derivatives", "confusables")) for w in words)
    save(manifest_path, manifest)

    report = {
        "contentVersion": 33,
        "wordCount": len(words),
        "studyHeadwordCount": sum(1 for w in words if w["id"] not in inflections),
        "nonHeadwordLookupCount": len(inflections),
        "operations": dict(counts),
        "coverage": {
            "pronunciationUs": sum(bool(w["pronunciationUs"]) for w in words),
            "pronunciationUk": sum(bool(w["pronunciationUk"]) for w in words),
            "examples": sum(bool(w["examples"]) for w in words),
            "bilingualExamples": sum(any(e.get("zh") for e in w["examples"]) for w in words),
            "wordForms": sum(bool(w["wordForms"]) for w in words),
            "derivatives": sum(bool(w["derivatives"]) for w in words),
            "confusablesTotal": sum(bool(w["confusables"]) for w in words),
            "trueConfusables": sum(any(not c.get("note", "").startswith("形近对照") for c in w["confusables"]) for w in words),
            "shapeNeighbors": sum(any(c.get("note", "").startswith("形近对照") for c in w["confusables"]) for w in words),
            "synonyms": sum(bool(w["synonyms"]) for w in words),
            "collocations": sum(bool(w["collocations"]) for w in words),
        },
    }
    save(ROOT / "docs/validation/vocabulary-v33.json", report)
    print(json.dumps(report, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
