# 美式学习者 IPA 规范与抽查（2.0.19）

本项目采用以牛津《Oxford Advanced Learner’s Dictionary》英语及学术词典的宽式音位标注为参照的美式 IPA：/r/、/l/、/e/、/iː/、/uː/、/oʊ/、/ɜːr/、/ər/、/ʌ/ 和 /ə/。音节辅音允许显式保留弱读元音，因此本项目 miracle 为 /ˈmɪrəkəl/；剑桥的美式条目给出相同音素序列。与 Oxford Advanced American Dictionary 另一套 /ɛ/、/i/、/u/、/ər/ 表示法不混用。

## 数据和转换

ipa-dict 的美式源继承了 CMU 派生的较窄记法，其中 /ɹ/、/ɫ/、/ɝ/ 本身是合法 IPA，但不符合本项目选定的学习词典惯例；原来的 AH 映射丢失了原始重音差异，因此不能仅替换字符。当前采用固定版本 CMUdict 的 ARPABET 音素序列及 0/1/2 重音数字生成美式宽式 IPA：AH0 用 /ə/，AH1/2 用 /ʌ/；ER0 用 /ər/，ER1/2 用 /ɜːr/。双元音和卷舌辅音按独立音素输出；非重读 IY/UW 使用 /i/、/u/。多音节词的重音位置由最大合法音节首辅音规则推定。原词库首选变体尽可能通过音素序列匹配保留；含同形异音词和缺少 CMU 的词使用项目复核表。原音标另行存档，转换不改学习记录。

自动音节划分和 CMU 原始词条仍可能有错误，29 个常见词抽查并不代表 28,167 个词均已逐词人工校对。英式读音保留其原有独立来源，并非声称已按美式规则转换。关系词中 361 项原美音缺少可复现的 CMU 或项目复核依据，暂不显示其旧美音：279 项可显示明确标注的英音，82 项显示音标待补。

## 常见词核对

下列为实际显示的首选美音。Oxford 英语/学术词典音标指南和词条用于核对；miracle 参考 Cambridge。student 显示包含可选弱读元音的 /ˈstuːdənt/，Oxford 简写为 /ˈstuːdnt/。

| 单词 | 项目美式 IPA |
| --- | --- |
| miracle | /ˈmɪrəkəl/ |
| bird | /bɜːrd/ |
| teacher | /ˈtiːtʃər/ |
| cat | /kæt/ |
| dog | /dɔːɡ/ |
| book | /bʊk/ |
| see | /siː/ |
| sheep | /ʃiːp/ |
| sit | /sɪt/ |
| cup | /kʌp/ |
| about | /əˈbaʊt/ |
| say | /seɪ/ |
| five | /faɪv/ |
| now | /naʊ/ |
| happy | /ˈhæpi/ |
| student | /ˈstuːdənt/ |
| computer | /kəmˈpjuːtər/ |
| love | /lʌv/ |
| but | /bʌt/ |
| good | /ɡʊd/ |
| water | /ˈwɔːtər/ |
| food | /fuːd/ |
| pen | /pen/ |
| red | /red/ |
| sun | /sʌn/ |
| house | /haʊs/ |
| mother | /ˈmʌðər/ |
| man | /mæn/ |
| name | /neɪm/ |

## 参考

- Oxford Learner’s Dictionaries，英语/学术词典音标规范：https://www.oxfordlearnersdictionaries.com/us/about/english/pronunciation_english
- Cambridge Dictionary，miracle 美式发音：https://dictionary.cambridge.org/us/dictionary/essential-american-english/miracle
- 有道词典，miracle 美式音标：https://dict.youdao.com/w/eng/miracle/
- CMU Pronouncing Dictionary 固定版本：https://github.com/cmusphinx/cmudict/tree/74790861f652b15e4ac49015a90074ad62a27690

转换脚本：tools/convert_american_learner_ipa.py；源快照：tools/data/cmudict-74790861.dict；原读音归档：tools/data/original-us-pronunciation-v24.json.gz；项目复核表：tools/american_ipa_learner_overrides.json；机器核查：tools/test_american_learner_ipa.py。
