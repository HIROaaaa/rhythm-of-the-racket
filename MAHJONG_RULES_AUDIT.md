# 四套麻将规则深度合规审计与修复档案（MAHJONG_RULES_AUDIT）

> 审计范围：`common/src/main/java/io/github/hiroaaaa/ballsports/mahjong/core/` 下 `MahjongGame.java`、`AgariHelper.java`、`UkeireHelper.java`、`RiichiRule.java`、`SichuanRule.java`、`HongKongRule.java`、`McrRule.java`、`RuleEvalUtil.java`。

---

## 一、审计发现与已修复的关键漏洞清单

| 编号 | 所属规则 / 模块 | 原缺陷描述 | 修复位置与方案 |
|---|---|---|---|
| **BUG-R1** | 日本立直 / `MahjongGame` & `RiichiRule` | 第 4 杠后（单人 4 杠未流局或累计 4 杠）仍允许开第 5 杠，导致王牌/岭上边界风险 | `MahjongGame`（`AN_GANG` / `JIA_GANG` / `canMinGang`）与 `RiichiRule.canDeclareSelfKong` 强制限制 `getTotalKongCount() < 4` |
| **BUG-R2** | 日本立直 / `MahjongGame` | 开杠从 `deadWall.remove(0)` 取岭上牌后直接 `deadWall.add(liveWall.remove(0))` 至末尾，导致尾部 `[4..13]` 的已翻开宝牌与里宝牌指示区整体左移 1 位并互换错位 | `MahjongGame.finishKongAndDrawReplacement` 改为在索引 `3`（岭上 4 张区末尾）补入王牌，严格冻结 `[4..13]` 宝/里宝牌指示区索引 |
| **BUG-R3** | 日本立直 / `MahjongGame` & `RiichiRule` | 完全缺失「食替（Kuikae）」禁止出牌约束：吃/碰后当巡可直接打回同张或另一端等价牌 | 新增 `kuikaeForbidden[34]` 状态机，`executePengClaim` 禁用 `tile`，`executeChiClaim` 禁用 `called` 与顺子另一端外延牌；`RiichiRule.canDiscard` 强制校验（含极端全禁防死锁兜底） |
| **BUG-R4** | 日本立直 / `MahjongGame` | `ActionType.RIICHI` 提交当刻立即扣 1000 点入供托并锁立直，若宣言牌被他家荣和，立直供托未被撤回（违反立直宣言牌放铳立直不成立铁律） | 引入 `pendingRiichiSeat` 挂起态：宣言弃牌若无人荣和再 `finalizePendingRiichi()` 扣点入供托；若被荣和则直接清除挂起，不扣 1000 点 |
| **BUG-R5** | 日本立直 / `RiichiRule` | `canDeclareRiichi` 仅看向听数 `<= 0`，手牌自己抱全 4 张同牌形成的“虚听（0 有效进张）”也会放行立直；且立直后 `canDeclareSelfKong` 未检查是否破坏顺子结构 | `canDeclareRiichi` 改用 `UkeireHelper.findTenpaiWaits` 非空校验剔除虚听；`canDeclareSelfKong` 补充分解遍历，禁止在任意听牌完成形中拆分 `tileId` 所在的顺子 |
| **BUG-R6** | 日本立直 / `RiichiRule` | ① 缺失「二盃口（3番）」判定（两对同顺仅算 1 番一杯口或被拆成 2 番七对）；② `SEVEN_PAIRS` 分支遗漏「混老头（+2番）」；③ 补全「大四喜 / 小四喜」役满判断 | `RiichiRule` 新增 `countIipeikouPairs`（2 对同顺计二盃口 3 番不叠一杯口/七对）、七对加判混老头、补充大四喜/小四喜 |
| **BUG-R7** | 日本立直 / `MahjongGame` | 同巡振听未覆盖「0 役错过荣和」场景（因无 `HU` 选项未进 `eligibleClaimants` 或未点过牌），且立直玩家自摸错过和牌直接摸切未激活立直振听；同时国士抢暗杠未限制仅限 `THIRTEEN_ORPHANS` | `executeDiscard` 增加 `isShapeMatchOnDiscard` 检查并标记同巡/立直振听；`DISCARD` 捕获立直自摸见逃激活 `riichiFuriten`；`canRobAnGangWithThirteenOrphans` 严格限定仅十三幺可抢暗杠 |
| **BUG-S1** | 四川血战 / `SichuanRule` | 弃牌响应点「过」触发过水后，`SichuanRule.evaluateWin` 未拦截 `sameTurnFuriten`，导致同巡内仍可荣和 | `SichuanRule.evaluateWin` 增加 `if (!tsumo && game.isSameTurnFuriten(seat)) return WinEvaluation.invalid();` |
| **BUG-HK1** | 香港清章 / `HongKongRule` | `HongKongRule.evaluateWin` 未同步检查同巡过水标志 `sameTurnFuriten` | `HongKongRule.evaluateWin` 增加同巡过水禁止荣和限制 |
| **BUG-M1** | 国标麻将 / `AgariHelper` & `McrRule` | ① 未支持「组合龙（12番，三花色 147/258/369 交错顺）」拆解；② `缺一门(1)` 误加 `!hasHonors[0]` 限制导致含字牌的缺一门牌型漏判 | `AgariHelper` 新增 `WinShape.COMBINATION_DRAGON` 支持；`McrRule` 补全组合龙计分并修正 `缺一门` 仅检查 `suits == 2` |

---

## 二、四套规则逐项合规对照表

### 1. 日本立直麻将（`RiichiRule` + `MahjongGame`）
| 规则规范条目 | 状态 | 实现说明与代码锚点 |
|---|---|---|
| 136 张无花、14 张王牌隔离、开杠补岭上并保位不移位 | ✅ 合规 | `MahjongGame.buildDeck` / `finishKongAndDrawReplacement` |
| 单局总杠数 <= 4、2 家以上第 4 杠四杠散了、单人 4 杠允许但不准第 5 杠 | ✅ 合规 | `MahjongGame.handleDiscardPhase` / `RiichiRule.checkSpecialRyukyoku` |
| 吃仅限上家、食替（Kuikae）禁打同张与等价边牌、暗杠保门清 | ✅ 合规 | `MahjongGame.executeChiClaim` / `executePengClaim` / `PlayerHand.isMenzen` |
| 立直后暗杠不改听牌且不破坏顺子；仅国士无双可抢暗杠 | ✅ 合规 | `RiichiRule.canDeclareSelfKong` / `MahjongGame.canRobAnGangWithThirteenOrphans` |
| 立直门槛（门清+1000+余牌>=4+非虚听）、宣言牌被荣和不扣千点 | ✅ 合规 | `RiichiRule.canDeclareRiichi` / `MahjongGame.finalizePendingRiichi` |
| 舍牌振听、同巡振听（含无役见逃）、立直振听（含自摸见逃） | ✅ 合规 | `MahjongGame.isFuriten` / `executeDiscard` / `handleDiscardPhase` |
| 0 役 + 宝牌禁和、平和四要件、连风 2 番、严格七对、二盃口不叠一杯口 | ✅ 合规 | `RiichiRule.evaluateDecomposition`（无役 `han==0` 在加宝牌前直接拦截） |
| 符数进十（七对 25 / 平和自摸 20 / 副露平和 30）、满贯切分与庄 1.5 倍零和 | ✅ 合规 | `RiichiRule.calculateFu` / `calculateBasePoints` / `settleWin` / `settleRyukyoku` |

### 2. 四川麻将 · 血战到底（`SichuanRule` + `MahjongGame`）
| 规则规范条目 | 状态 | 实现说明与代码锚点 |
|---|---|---|
| 108 张无字无花、绝对禁止吃牌（`CHI`） | ✅ 合规 | `SichuanRule.allowsChi() == false` |
| 换三张同花色校验、定缺优先打、禁碰杠定缺花色、花猪禁胡 | ✅ 合规 | `MahjongGame.handleExchange` / `SichuanRule.canDiscard` / `canClaimTile` / `evaluateWin` |
| 一炮多响、已胡玩家冻结离场不付后续刮风下雨、血战至剩<=1人或牌尽 | ✅ 合规 | `MahjongGame.executeRonWinners` / `SichuanRule.onKongDeclared` / `settleWin` |
| 刮风下雨即时计分、被抢加杠不收杠钱、荒庄退税、查花猪（16分）、查大叫 | ✅ 合规 | `MahjongGame.resolveRobKongClaims` / `SichuanRule.settleRyukyoku` |
| 龙七对与根、封顶 4 番防失控、同巡过水 | ✅ 合规 | `SichuanRule.scoreDecomposition` / `MAX_FAN_CAP = 4` / `sameTurnFuriten` |

### 3. 香港麻将 · 清章（`HongKongRule` + `MahjongGame`）
| 规则规范条目 | 状态 | 实现说明与代码锚点 |
|---|---|---|
| 136 张无花（不误加无花番）、仅吃上家、关闭七对子、保留十三幺 | ✅ 合规 | `HongKongRule.allowsSevenPairs() == false` / `allowsThirteenOrphans() == true` |
| 平胡不要求门清（允许副露全顺子）、头跳按 `(lastDiscardSeat+1)%4` 截胡 | ✅ 合规 | `HongKongRule.isAllSequences` / `MahjongGame.resolvePendingClaims` |
| 番型互斥（清/混/字一色、大三元/小三元/三元刻、大四喜/风刻/对对胡） | ✅ 合规 | `HongKongRule.scoreDecomposition` |
| 可配置起和番数（0/1/3）与 8/10 番封顶全铳/自摸零和结算 | ✅ 合规 | `HongKongRule.spicyPoints` / `settleWin` |

### 4. 国标麻将 MCR（`McrRule` + `AgariHelper` + `MahjongGame`）
| 规则规范条目 | 状态 | 实现说明与代码锚点 |
|---|---|---|
| 144 张含 8 花、自动补花、花牌番绝不计入 8 番起和门槛 | ✅ 合规 | `MahjongGame.drawTileWithFlowerReplacement` / `McrRule.scoreDecomposition` (`baseFan < 8` 先拦截) |
| 全不靠、七星不靠、组合龙（12 番）、七对、十三幺无假胡漏判 | ✅ 合规 | `AgariHelper` (`ALL_UNRELATED` / `COMBINATION_DRAGON` / `SEVEN_PAIRS` / `THIRTEEN_ORPHANS`) |
| 核心不重复原则（清一色不计无字、大三元/大四喜不叠下位刻、七对不计门前清/不求人） | ✅ 合规 | `McrRule.scoreDecomposition` |
| 缺一门修正（允许含字牌）与 8 分底分全零和计分制 | ✅ 合规 | `McrRule.settleWin`（点炮：放铳 `番+8`，闲家 `8`；自摸：三家各 `番+8`） |
