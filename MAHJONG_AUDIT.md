# 麻将核心源码审计报告 (F:\project\Game)

> **审计声明**：本报告基于对 `F:\project\Game` 的**纯只读静态源码审计**产出，未对源目录执行任何修改。报告面向后续**纯 Java（JDK 21，零 Minecraft 依赖）干净重构**，重点剖析架构设计、状态机完备度、四套规则漏洞、核心算法缺陷与工程风险。

---

## 一、源码资产总览

### 1.1 涉及源码文件列表与行数统计

> 注：`F:\project\Game\app\src\tiles.hpp`（9 行）与 `tiles.cpp`（55 行）为**拉斯维加斯（Las Vegas）皇家板块元数据**，与麻将系统无关。麻将核心逻辑全部集中在单一实现文件 `mahjong.cpp` 中。

| 类别 | 文件路径 | 行数 | 字节数 | 核心职责 |
| :--- | :--- | ---: | ---: | :--- |
| C++ 头文件 | `F:\project\Game\app\src\mahjong.hpp` | 14 | 492 | 暴露 `mahjong::init()` 与 `/api/mahjong/*` 分发入口 `mahjong::api()` |
| C++ 核心源码 | `F:\project\Game\app\src\mahjong.cpp` | 968 | 36,856 | 房间管理、牌墙与发牌、摸打/吃碰杠胡状态机、4 套简化规则、胡牌/计番/听牌算法、HTTP JSON 接口 |
| C++ 路由入口 | `F:\project\Game\app\src\main.cpp` | 598 | 24,881 | L337-338 将 `/api/mahjong/*` 在全局锁之前路由给 `mahjong::api`；L576 调用 `mahjong::init()` |
| C++ 单元测试 | `F:\project\Game\app\test\test_mahjong.cpp` | 284 | 11,423 | 直接 `#include "../src/mahjong.cpp"` 测试胡牌、计番、吃碰杠选项、定缺限制、摸牌回归、听牌输出 |
| Node 冒烟测试 | `F:\project\Game\app\test\mahjong_smoke.js` | 82 | 4,055 | 4 人建房、选规则、四川定缺、摸打过牌、国标直接开局流程测试 |
| Node 重连测试 | `F:\project\Game\app\test\test_rejoin.js` | 133 | 6,575 | L39-83 覆盖麻将 `pid` 重进、10.5s 离线同名接管与旧 token 失效 |
| Node 轮询去重 | `F:\project\Game\app\test\test_poll_dedup.js` | 167 | 9,798 | L70-73 覆盖 `/api/mahjong/state` 的 `v` 哈希与 `same` 确认包 |
| 前端页面/脚本 | `F:\project\Game\app\webroot\mahjong\index.html` | 146 | 6,640 | 大厅、规则页、定缺面板、牌桌、操作条、结算面板 |
| 前端逻辑 | `F:\project\Game\app\webroot\mahjong\client.js` | 504 | 19,090 | 1s 轮询状态、手牌/牌河/副露渲染、本地 `chiVariants()` 吃牌预览、立直/定缺/听牌交互 |
| 前端样式 | `F:\project\Game\app\webroot\mahjong\style.css` | 177 | 8,800 | 深色金主题样式 |
| 构建脚本 | `F:\project\Game\app\Makefile` | 87 | 3,489 | 编译 `mahjong.cpp` 与 `test-mahjong` 目标 |
| 牌面资源 | `F:\project\Game\app\webroot\mahjong\tiles\*.png` | 37 个文件 | — | 34 种标准牌 + 3 张未使用的赤宝牌图（`赤五万/赤五条/赤五桶.png`） |

### 1.2 类结构与核心数据流图解

现有 C++ 实现并非面向对象设计，而是全部封装在 `mahjong.cpp` 匿名命名空间内的**面向过程结构体 + 全局 `Mutex g_mu` + `std::map<std::string, MRoom> g_rooms`**：

- **牌张表示（Tile）**：无对象抽象，直接用整数 `0..33` 编码：
  - `0..8`：1-9 万（`suit_of = 0`）
  - `9..17`：1-9 筒（`suit_of = 1`）
  - `18..26`：1-9 条（`suit_of = 2`）
  - `27..30`：东南西北（`suit_of = 3`）
  - `31..33`：中发白（`suit_of = 3`）
  - 无物理牌实例 ID、无赤宝牌（尽管前端资源目录存在赤五图片）、无花牌（春夏秋冬梅兰竹菊）。
- **牌山（Wall）**：`std::vector<int> wall` 一维数组，无王牌区（Dead Wall）隔离，普通摸牌与杠牌补牌均直接 `wall.back(); wall.pop_back()`。
- **手牌与副露（Hand / Meld）**：
  - `int hand[4][34]`：手牌计数直方图（不含刚摸的牌）。
  - `int drawn[4]`：当前摸到的牌（`-1` 表示无）。
  - `std::vector<Meld> melds[4]`：`Meld { int type; vector<int> tiles; int from; }`，其中 `type` 仅支持 `0 吃 / 1 碰 / 2 明杠 / 3 暗杠`，**完全缺失加杠（补杠）**。
  - `std::vector<int> river[4]`：弃牌河。
- **规则配置（Rule）**：静态表 `kRules[4]` 用 8 个布尔/整数字段描述差异：`honors, chi, qidui, shisanyao, xuezhan, dingque, riichi, min_fan`。

```mermaid
flowchart LR
    Wait["phase=0 (wait)<br/>选规则/踢人/转让/4人开局"] -->|"deal_round()<br/>ru.dingque == true"| Queue["phase=1 (queue)<br/>四川定缺选门"]
    Wait -->|"deal_round()<br/>ru.dingque == false"| Play["phase=2 (play)<br/>当前 turn 摸牌->出牌/自摸/暗杠/立直"]
    Queue -->|"4家全选缺门<br/>draw_tile()"| Play
    Play -->|"do_discard()<br/>有他家可吃碰杠胡"| Claim["phase=3 (claim)<br/>收集他家 claim(0过/1吃/2碰/3杠/4胡)"]
    Play -->|"do_discard()<br/>无人可响应"| PlayNext["advance_after_pass()<br/>-> draw_tile()"]
    PlayNext -->|"wall.empty()"| Over["phase=4 (over)<br/>流局/结束"]
    PlayNext -->|"正常摸牌"| Play
    Claim -->|"resolve_claims()<br/>头跳胡且非血战"| Over
    Claim -->|"resolve_claims()<br/>血战胡牌且 active > 1"| Play
    Claim -->|"resolve_claims()<br/>吃/碰/明杠"| Play
    Claim -->|"resolve_claims()<br/>全过"| PlayNext
    Play -->|"tsumo / ting诈胡"| Over
```

---

## 二、四套规则评估矩阵

| 规则类型 | 规则支持度 (%) | 状态机完整度 | 核心 Bug / 漏洞清单 | 缺失功能点 |
| :--- | :---: | :--- | :--- | :--- |
| **四川血战到底** | ~30% | 低（仅骨架：定缺+连续胡牌） | 1. 选定缺后**出牌阶段未限制优先打缺门牌**；<br>2. **暗杠不校验缺门花色**；<br>3. 点炮使用头跳而非一炮多响，且头跳顺序从 `seat=0` 硬遍历而非从 `last_by+1` 顺位；<br>4. 胡牌点数被 `resolve_claims` 忽略移除牌河牌；<br>5. 无“平胡”外的大番倍增，底分线性加减 | 换三张（顺/逆/对家）、刮风下雨实时计分与退税、呼叫转移、查叫、查花猪、海底捞/杠上炮/杠上花、加杠 |
| **日本立直麻将** | ~15% | 极低（仅“门清点立直+自动摸打”） | 1. **立直不检查是否听牌**，非听牌可任意立直；<br>2. **无振听系统**（舍牌/同巡/立直振听全无）；<br>3. `calc_fan` 给所有普通胡牌**无条件送“平胡 1 番”**，导致日麻永远不可能“无役”；<br>4. **暗杠被放进 `melds` 破坏门清**，导致暗杠后无法立直也无门清；<br>5. 四家立直自动摸打形成深度递归链；<br>6. 供托按 `1 分` 扣减且允许负分立直 | 王牌区（14张）严格隔离、宝牌/里宝牌/赤宝牌、一发（及副露破一发）、全套役种与自风/场风、符数与满贯/跳满/倍满/役满切分、连庄/轮庄/本场棒、五种流局判定（荒牌罚符/九种九牌/四风连打/四家立直/四杠散了）、加杠与抢杠 |
| **国标麻将 (MCR)** | ~10% | 极低（仅 136 张+可吃碰） | 1. **`kRules[1].min_fan = 0`，未执行 8 番起和门槛**；<br>2. 仅 11 个简化番种且分值体系错误（如清一色 4 番、十三幺 8 番）；<br>3. 无“不重复/不拆移/套算/就高”核心计番原则；<br>4. 混拆副露导致假胡，副露状态可胡七对/十三幺 | 81 种国标番型体系、花牌（春夏秋冬梅兰竹菊）摸补花与花牌计分、8 番起和严格拦截、全不靠/七星不靠/组合龙等特殊牌型、荒牌无和局轮庄 |
| **香港麻将（清章）** | ~15% | 极低（仅 136 张+3番门槛） | 1. `calc_fan` 保底送 `平胡 1 番`，变相降低 3 番门槛（实为 2 番即胡）；<br>2. 清一色 4 番/对对胡 3 番/混一色 2 番与香港标准番表不符；<br>3. 门清与自摸无条件加 1 番（港麻无门清番）；<br>4. 无封顶与辣度指数计分（`score += fan` 线性计分） | 8 番/10 番封顶（满贯辣度表）、三元/四喜/坎坎胡/花幺九等经典番型、全铳/半铳模式、十二张落地包先打（包牌）防大牌惩罚机制、花牌与门风/圈风 |

### 四套规则逐项核查细节

1. **四川麻将（血战到底）**
   - **定缺机制**：`phase = 1` 强制每人选 `0/1/2` 三门之一（`mahjong.cpp:829-839`），`claim_opts` 禁止吃碰杠胡缺门牌（`L339, L346`），`tsumo` 校验 `que_ok`（`L856`）。**漏洞**：`discard`（`L841-848`）未强制手中仍有缺门牌时必须先打缺门；`ankong`（`L878-897`）未禁止暗杠缺门牌。
   - **换三张**：**完全缺失**（`deal_round` 发牌后直接进 `phase = 1`）。
   - **血战机制**：`settle_win`（`L305-319`）在 `active > 1` 时跳过 `won[nt]` 继续发牌，逻辑骨架存在，但**点炮仅支持单人头跳**（不支持血战一炮多响），且未实现庄家轮转与连庄。
   - **刮风下雨与查叫/查花猪**：**完全缺失**。`ankong` 与 `resolve_claims` 明杠无任何即时计分/退税；`draw_tile` 在 `wall.empty()` 时直接 `r.phase = 4` 结束（`L403`），无任何流局查叫与花猪赔付结算。

2. **日本立直麻将**
   - **牌山与王牌区**：**完全缺失**。`wall` 无 14 张王牌区隔离，开杠补牌直接从 `wall.back()` 抽取（`L500-503, L892-895`），无宝牌/里宝牌翻开与新杠宝牌。
   - **立直与一发**：`action == "riichi"`（`L864-876`）仅检查 `ru.riichi`、`phase==2`、`!riichi_f`、`melds.empty()`，**完全不校验是否听牌、不校验点数（仅扣 1 分进入 `pot`）**；**一发状态机完全缺失**；且立直后在 `draw_tile`（`L408-422`）自动摸打，既不能选择不开胡，也不能立直后暗杠。
   - **振听系统**：**三类振听（舍牌振听、同巡振听、立直振听）全部缺失**。
   - **役种与算分**：仅靠 `calc_fan`（`L222-268`）统计 11 项，且非七对/非十三幺/非对对胡一律判为 `平胡 1 番`（`L249`），使立直 `min_fan = 1` 形同虚设；无符数（`Fu`）、无满贯以上切分、无连庄/本场棒。
   - **流局判定**：仅 `wall.empty()` 荒牌流局（无不听罚符），九种九牌、四风连打、四家立直、四杠散了**全部缺失**。

3. **国标麻将 (MCR)**
   - **81 番型与原则**：**未实现**。无互斥/不重复/不拆移/副露不计/套算等规则引擎。
   - **8 分起和**：**严重配置错误**。`kRules[1]`（`mahjong.cpp:39`）中 `min_fan = 0`，实际允许任意 1 番牌直接胡牌。
   - **花牌处理**：**完全缺失**。牌池仅 136 张，无 8 张花牌及补花循环。

4. **香港麻将**
   - **起和与封顶**：`kRules[3].min_fan = 3`（`L41`），但因 `calc_fan` 兜底送 `平胡 1 番`，实际只需凑够 2 番即可胡；无 8 番/10 番封顶，无鸡胡/三番起和严格隔离。
   - **核心番型**：仅含极简清/混一色、对对胡、字一色、三元牌刻、七对、十三幺。
   - **全铳/半铳与包牌**：**完全缺失**。

---

## 三、关键算法深度剖析

### 3.1 胡牌拆解算法评估（`try_melds` / `win_mode` / `can_win`）

源码位于 `mahjong.cpp:152-218`，采用**直方图回溯法**：枚举雀头（`win_mode` L202-208）后调用 `try_melds(c, 0, only_pong)` 深度优先扣除杠/刻/顺。

1. **算法缺陷 1：副露混入重拆（假胡隐患）**
   - `base_hand`（`L374-379`）将 `r.hand[seat]` 与 `r.melds[seat]` 全部累加进同一个 `c[34]` 数组，再送入 `can_win(c, ru)`。
   - **后果**：已落地的吃/碰副露失去了不可拆分的约束。例如：玩家碰了 `2万2万2万`，手牌有 `1万 3万`（未成顺），混入后 `try_melds` 会把 `123万` 拆成顺子、把碰出来的 `22万` 拆成雀头，从而**非法判胡**。
2. **算法缺陷 2：无约束扣 4 张导致“少面子假胡”**
   - `try_melds`（`L156-160`）对任意 `c[i] >= 4` 直接扣除 4 张当作一组面子，而**不校验该 4 张是否对应已申明的真杠**（以及扣除 4 张的次数是否等于实际杠数）。
   - **后果**：纯手牌 14 张（0 副杠）输入 `{1111万, 2222万, 3333万, 44万}`（共 14 张，实为 3 组暗持 4 张 + 1 对雀头 = **只有 3 副面子**），`win_mode(c, 0)` 会先取 `44万` 作雀头，再在 `try_melds` 中连续 3 次走 `c[i] -= 4` 直达 `i == 34` 返回 `true`，产生**仅 3 面子即胡牌的致命 Bug**！
3. **算法缺陷 3：特殊牌型未校验门清与张数**
   - `win_mode(c, 1)`（七对）与 `win_mode(c, 2)`（十三幺）未检查 `r.melds[seat].empty()`。若玩家碰了 `1万1万1万` 副露，手牌再留 1 张 `1万` 与 5 对（10张）凑齐 14 张，`win_mode(c, 1)` 返回 `true`——**允许副露状态胡龙七对或十三幺**！
4. **特殊牌型缺失与性能特征**
   - 缺失国标“全不靠”、“七星不靠”、“组合龙”等非 `4面子+1雀头` 牌型。
   - 性能上：单一门最多 9 种牌、且带雀头/顺子剪枝，实际递归节点极少，但 `try_melds` **未记录拆分方案**（只返回 `bool`），导致后续无法支持“平胡/一杯口/三暗刻/一般高/三色同顺”等依赖具体面子结构的番型判定。

### 3.2 计番与算分机制评估

- `calc_fan`（`L222-268`）是**硬编码的全局统计函数**，不依赖面子拆解结果，带来以下结构性缺陷：
  1. **平胡兜底逻辑破坏起胡线**：`L249` `else out.push_back({"平胡", 1});` 使任何非七对/非十三幺/非对对胡的杂牌（即使含字牌、嵌张、副露）都获得 1 番，直接击穿日麻无役限制与港麻 3 番门槛。
  2. **条件不一致漏番**：`清一色`（`L251`）显式排除了 `!qidui && !shisanyao`，导致**清一色七对不计清一色**；而紧邻的 `混一色`（`L252`）未排除 `!qidui`，导致混七对可加混一色、清七对反而少 4 番。同理`断幺九`（`L254`）也排除了 `!qidui`。
  3. **暗杠破坏门清**：`has_meld = !r.melds[seat].empty()`（`L225`）把 `type == 3`（暗杠）也视为有副露，导致暗杠后失去 `门清` 番且无法立直（`L868`）。
  4. **计分模型过简**：`settle_win`（`L288-301`）仅做 `score += fan` 线性加减，未实现指数翻倍、符番查表、庄闲差异与供托/本场规则。

### 3.3 向听数、进张与听牌计算现状

- **向听数（Shanten）与有效进张（Ukeire）**：**完全为零（未实现）**，亦无任何 AI 托管或人机对局逻辑。
- **听牌枚举（`tenpai_wait`，`L382-398`）**：
  - 采用暴力枚举 34 种牌 + 复制 `c[34]` + 调用 `can_win` 与 `calc_fan` 的方式。
  - **状态不同步 Bug**：`base_hand` 仅取 `hand + melds`（13 张基础牌），**未考虑 `drawn[seat]`**，导致玩家在摸牌后、出牌前调用 `tenpai_wait`（如点击“点听牌”按钮）结果完全错误（详见第四节 Red Flag）。

### 3.4 多响与截胡逻辑评估

- 在 `resolve_claims`（`L458-468`）中：
  ```cpp
  for (int s = 0; s < 4; s++) {
      if (r.claims[s] == 4) {
          ...
          settle_win(r, s, false, c);
          return;
      }
  }
  ```
  - **强行一刀切“头跳”**：未按规则切换一炮多响（四川血战到底与国标/立直多响模式均无法实现）。
  - **头跳座位优先级 Bug**：循环固定从绝对座位 `s = 0` 遍历到 `3`，而不是从放炮者下家 `(r.last_by + 1) % 4` 按逆时针序检查。例如 `last_by == 2` 时，P3（下家）与 P0（对家）同时点胡，错误地判 **P0 截胡 P3**！

---

## 四、排雷与风险清单 (Red Flag)

以下问题均已从源码中精确定位并验证触发路径：

1. **【严重逻辑反转】房主踢人 `kick` 在未开局时报错、对局中反而成功删人导致座位错乱与越界风险**
   - **位置**：`F:\project\Game\app\src\mahjong.cpp:810-815`
   - **源码片段**：
     ```cpp
     if (action == "kick") {
         if (r.phase == 0) { err = "仅未开局时可以移除玩家"; return V::Obj(); }
         r.players.erase(r.players.begin() + target);
     ```
   - **后果**：条件写反（应为 `r.phase != 0`）。未开局（`phase == 0`）无法踢人；开局后（`phase != 0`）反而能踢出玩家，导致 `r.players.size()` 缩水为 3 甚至更小，而 `hand[4]`、`won[4]`、`claims[4]`、`r.turn` 及 `for (int s = 0; s < 4; s++)` 循环仍按 4 人座位号运行，引发座位与手牌错位、`r.turn >= r.players.size()` 时前端/服务端状态错乱或死局（且其他游戏均在 `test_host_stats.js` 中测试了 `kick`，唯独麻将未覆盖导致漏测）。

2. **【严重内存越界读写】`ankong` 与 `riichi` 动作缺少 `tile` 索引边界检查**
   - **位置**：`F:\project\Game\app\src\mahjong.cpp:869-870`（`riichi`）与 `L880-891`（`ankong`）
   - **源码片段**：
     ```cpp
     // ankong (L880-882)
     int kind = (int)data.get("tile").as_int();
     int have = r.hand[seat][kind] + (r.drawn[seat] == kind ? 1 : 0);
     // riichi (L869-870)
     int kind = (int)data.get("tile").as_int();
     if (!(r.drawn[seat] == kind || r.hand[seat][kind] > 0)) { ... }
     ```
   - **后果**：未像 `discard`（`L844`）那样校验 `kind < 0 || kind > 33`。恶意或异常客户端传入 `tile: -100` 或 `tile: 99999` 会直接造成 `r.hand[seat][kind]` **任意栈/堆内存越界读取与越界减一写破坏**，甚至直接导致服务端进程段错误崩溃。

3. **【严重状态机 Bug】摸牌回合点击“点听牌 (`ting`)”漏算 `drawn[seat]` 导致错判诈胡并强制终局**
   - **位置**：`F:\project\Game\app\src\mahjong.cpp:940-953` 与 `tenpai_wait`（`L382-398`）
   - **触发路径**：玩家在 `phase == 2`（自己回合、刚摸牌尚未打出、`r.drawn[seat] >= 0`）时点击前端右上角始终显示的 `🔔 点听牌` 按钮。`tenpai_wait` 调用 `base_hand` 只统计 `hand + melds`（忽略 `drawn[seat]`）。若玩家依靠刚摸到的牌打出一张后才听牌，服务端会认定 `tenpai_wait` 为空，**直接判该玩家诈胡（`ting[seat] = 2`）、扣分并把整局置为 `r.phase = 4`（血战到底也会全员强制结束）**。
   - **衍生漏洞**：`ting == 1` 后手牌未锁定，玩家可继续换牌打散听牌，状态名存实亡。

4. **【严重规则漏洞】吃/碰后可立即调用 `tsumo` 非法自摸他家点炮**
   - **位置**：`F:\project\Game\app\src\mahjong.cpp:850-862`（`action == "tsumo"`）与 `L506-508`（`resolve_claims`）
   - **触发路径**：`resolve_claims` 执行吃或碰后，`r.phase = 2`、`r.turn = best_seat`、`r.drawn[best_seat] = -1`（此时手牌+副露恰好 14 张）。`action == "tsumo"` **未校验 `r.drawn[seat] >= 0`**，若玩家吃/碰后恰好凑成胡牌型（或借由混拆假胡），可直接提交 `tsumo` 动作，系统按自摸向**其余三家**收分，而非由点炮者赔付。

5. **【严重算法漏洞】`try_melds` 允许未开杠四张直接消去导致“3 面子 1 对 = 14 张少面子假胡”**
   - **位置**：`F:\project\Game\app\src\mahjong.cpp:156-160`
   - **后果**：如 `1111万 2222万 3333万 44万`（14 张，仅 3 组四张 + 1 对），`win_mode(c, 0)` 返回 `true`；且与 `base_hand` 混拆副露叠加，吃/碰后手牌可与副露牌重新拼组形成大量假胡。

6. **【严重算法漏洞】副露状态下可非法胡七对、龙七对与十三幺**
   - **位置**：`F:\project\Game\app\src\mahjong.cpp:213-218`（`can_win`）与 `L226-227`（`calc_fan`）
   - **后果**：`can_win` 只接收 `c[34]` 而不接收 `melds`，因此有吃/碰副露的玩家只要凑够总计 14 张且满足 7 对或十三幺形状即可胡牌。

7. **【流程死锁/相公隐患】牌墙耗尽时明杠/暗杠无牌可补，玩家进入少牌相公态**
   - **位置**：`F:\project\Game\app\src\mahjong.cpp:500-503`（`resolve_claims` 明杠）与 `L892-895`（`ankong`）
   - **源码片段**：
     ```cpp
     if (!r.wall.empty()) {
         r.drawn[seat] = r.wall.back();
         r.wall.pop_back();
     }
     ```
   - **后果**：当 `r.wall.empty()` 时不补牌也不判流局（也不禁止海底开杠），`drawn[seat]` 维持 `-1`，轮到该玩家打出 1 张牌后手牌永久少 1 张（变相公）。

8. **【规则顺位 Bug】截胡（头跳）固定从 0 号位枚举而非放炮者下家顺位**
   - **位置**：`F:\project\Game\app\src\mahjong.cpp:460-468`
   - **后果**：座位靠前的玩家（如 P0）永远优先截胡座位靠后的玩家（如 P3），无视放炮者 `last_by` 的逆时针方位序；且荣和后未清理或标记 `river[last_by]` 末尾被胡牌。

9. **【规则漏洞】`riichi` 不校验听牌且四家立直产生递归推进链**
   - **位置**：`F:\project\Game\app\src\mahjong.cpp:408-422, 864-876`
   - **后果**：未听牌即可立直；暗杠破坏门清不可立直；`draw_tile -> do_discard -> advance_after_pass -> draw_tile` 形成递归，直到有人响应或牌墙摸空。

10. **【伪随机种子缺陷】`g_seed()` 使用按位与 `&` 合并熵源**
    - **位置**：`F:\project\Game\app\src\mahjong.cpp:112-115`
    - **源码片段**：
      ```cpp
      unsigned g_seed() {
          return (unsigned)(std::chrono::high_resolution_clock::now().time_since_epoch().count() &
                            std::random_device{}());
      }
      ```
    - **后果**：应为异或 `^` 而误写为按位与 `&`（与 `main.cpp:54` 一致），把两个随机源的 0 位全部交集清零（平均丢掉一半以上 bit 熵；若 MinGW 下 `random_device` 退化则随机性极差）。

11. **【计番规则不一致】`calc_fan` 兜底“平胡+1”、清一色漏七对、暗杠失门清**
    - **位置**：`F:\project\Game\app\src\mahjong.cpp:225, 249, 251-255`
    - **后果**：如第三节详述，使 4 套规则的起胡番数和番种表彻底失真。

12. **【缺少超时托管与轮转】对局无倒计时、无连庄/轮庄、开局永远 0 号位坐庄**
    - **位置**：`F:\project\Game\app\src\mahjong.cpp:537`（`r.turn = 0;`）与 `claim` 阶段无超时推进。
    - **后果**：任一玩家挂机即导致 `phase = 2` 或 `phase = 3` 永久阻塞；`restart` 后永远座位 0 先摸，无东南西北风圈与庄家轮换。

---

## 五、纯 Java 干净重构建议与技术选型

面向 **Phase 1 纯 Java 核心引擎（JDK 21，零 Minecraft 依赖）**，建议彻底抛弃 C++ 中的过程式整型编码与全局混叠设计，围绕**“数据不可变分离 + 规则策略化 + 确定性有限状态机”**重建。

### 5.1 Phase 1 纯 Java 核心类设计（无 MC 依赖）

建议包结构：`io.github.hiroaaaa.mahjong.core`

```text
core/
├── model/
│   ├── TileKind.java          // 枚举 34 种基础牌 + 8 花牌（含 suit、rank、isTerminalOrHonor 缓存）
│   ├── TileInstance.java      // record: (int instanceId, TileKind kind, boolean redDora) — 严格唯一标识 136/144 张物理牌
│   ├── Meld.java              // record: (MeldType type[CHI,PON,MING_KONG,AN_KONG,ADD_KONG], List<TileInstance> tiles, int fromSeat, int calledTileId)
│   ├── Hand.java              // 严格隔离 closedTiles(List/int[34])、drawnTile(Optional/nullable)、lockedMelds(List<Meld>)、flowers(List<TileInstance>)
│   └── Wall.java              // 分离 liveWall(Deque<TileInstance>) 与 deadWall(14张: doraIndicators, uradoraIndicators, rinshanDraws)
├── rule/
│   ├── RuleVariant.java       // SICHUAN_XUEZHAN, RIICHI, MCR, HONG_KONG
│   ├── RuleProfile.java       // 不可变配置（牌池、花牌、赤宝、王牌区大小、起胡番、封顶、一炮多响策略、定缺/换三张开关）
│   ├── RuleEngine.java        // 策略接口：validateAction / listLegalActions / evaluateWin / settleRound
│   ├── sichuan/               // 换三张 + 定缺强制出牌 + 刮风下雨即时算分/退税 + 呼叫转移 + 一炮多响 + 查叫/花猪
│   ├── riichi/                // 王牌14张 + 宝牌/里宝 + 立直/一发 + 三振听状态机 + 役种/符番算分 + 5种流局 + 本场连庄
│   ├── mcr/                   // 81番型互斥/不重复/不拆移求解器 + 8番起和 + 花牌补花
│   └── hk/                    // 3番起和 + 8/10番封顶辣度表 + 全铳/半铳 + 十二张落地包牌
├── algo/
│   ├── HandDecomposer.java    // 标准牌型拆解（返回所有合法 Decomposition: 雀头 + 4组面子，不混副露）
│   ├── ShantenCalculator.java // 向听数 + 有效进张（Ukeire）计算器
│   └── WinEvaluator.java      // 七对 / 十三幺 / 全不靠 / 标准型统一判胡与最佳番型选择
├── state/
│   ├── GamePhase.java         // WAITING, SWAP_THREE, DINGQUE, TURN_START, PLAY, CLAIM_WINDOW, ROB_KONG_WINDOW, ROUND_OVER
│   ├── PlayerSeatState.java   // 分数、门风、听牌/立直状态、三振听标记(discard/sameTurn/riichi)、弃牌河、missingSuit、wonFlag
│   ├── ClaimDecision.java     // 优先级裁决：多响/头跳顺位(按 (lastBy + offset) % 4)、抢暗杠/抢加杠
│   └── MahjongTable.java      // 纯内存确定性状态机：apply(PlayerAction) -> StateDelta/EventLog（无IO、无定时线程依赖）
└── ai/
    └── MahjongBotPolicy.java  // 基于向听数 + 进张数 + 规则收益的纯 Java AI 决策器
```

**关键重构原则**：
1. **手牌与副露物理隔离**：`Hand` 绝不把 `Meld` 合并进 `closedCounts[34]`，拆解算法只处理剩余封闭手牌（`14 - 3 * lockedMelds.size()` 张，其中杠牌不管明暗均按 3 张面子占位）。
2. **禁止在 `draw` 里递归调用 `discard`**：立直自动摸打或机器人出牌应通过状态机 `step()` 循环驱动（事件队列 / while 循环推进），杜绝深层递归与状态重入。
3. **王牌区与物理实例制**：每张牌具备 `0..135`（或 `0..143`）唯一 `instanceId`，从根本上杜绝多枚赤五、牌河被吃碰回退、里宝牌翻开与抢杠判定时的状态歧义。
4. **振听三态独立追踪**（日麻）：
   - `discardFuriten`：每次听牌变更或出牌后，检查当前听牌集合与自己牌河（含被他家吃碰走的牌）是否相交；
   - `sameTurnFuriten`：在他家打牌可荣和但自己选择 `PASS`（或他人先截胡？注意同巡振听在自己下次摸牌/副露前持续生效）；
   - `riichiFuriten`：立直状态下见逃（包括自家立直后漏过的自摸/荣和）永久置 `true` 直到本局结束。

### 5.2 牌型拆解与向听数算法选型推荐（查表法 vs 回溯法）

针对 Java 服务端及后续 MC 模组多桌并发 + AI 实时决策需求，推荐采用**“按门预计算拆解表 + 轻量级回溯枚举”混合架构**，而非单一暴力回溯或黑盒布尔查表：

| 算法维度 | 纯递归回溯法 | 纯布尔查表法（如 9 进制压缩 Hash） | **推荐：分花色拆解表 + 帕累托 DP（混合方案）** |
| :--- | :--- | :--- | :--- |
| **胡牌判定速度** | ~5–30 µs | ~0.1 µs（O(1) 查表） | **~0.2–0.5 µs**（4 次查表累加） |
| **输出面子结构（用于计番）** | 可输出，但需额外去重 | ❌ 仅返回 true/false，**无法计算平和/三色/一气/暗刻/不重复原则** | ✅ **直接查出该花色下全部合法 `(雀头, 顺子列表, 刻子列表)` 拆解** |
| **向听数 & 进张计算** | ❌ 极慢（指数级爆炸，AI 搜索 14 选 1 不可接受） | ❌ 仅算到听牌，算通用向听需 34^k 爆搜 | ✅ **~2–5 µs/次**（单门 DP 状态 `(面子数, 搭子数, 是否有雀头)` 查表合并） |
| **Java 内存与 GC** | 易产生临时对象 | 静态 `int[]` 表（约数 MB） | 静态 `short[]` / `int[]` 编码表（启动加载 < 2 MB，**计算期零 GC 分配**） |

**具体落地推荐**：
1. **胡牌拆解（`HandDecomposer`）**：
   - 将数牌单花色（9 位数字，每位 `0..4`）编码为 `key`（`5^9 = 1,953,125` 种理论状态，实际合法总张数 `<= 14` 且 `sum % 3 == 0 或 2` 的状态仅几万个）。
   - 启动时用递归预生成单花色表 `SuitDecompTable`：每个合法 `key` 映射为一个紧凑位压缩列表（记录“是否含雀头 + 顺子掩码 + 刻子掩码”）。
   - 判胡与计番时，万/筒/条分别 `O(1)` 查表，字牌直接按计数判定（3 张=刻、2 张=雀头，不允许 1/4 张），对 4 门拆解组合做极小规模笛卡尔积（通常仅 1~4 种合法拆法），既保证**全量合法拆解供 MCR 81 番 / 日麻符数与役种精确计算**，又彻底消灭了 `try_melds` 的四张暗杠假胡与副露混拆漏洞。
2. **向听数计算（`ShantenCalculator`）**：
   - 标准型向听数采用**花色预计算表（`SuitShantenTable`）**：单门花色预计算所有 `(有对子, 无对子)` 下的最大 `2 * 面子数 + 搭子数`（同时保存帕累托前沿 `(m, t)` 以防“5 块原理”搭子超限溢出，因为总块数上限为 `4 - lockedMelds`），合并 3 门数牌 + 字牌即可得出精确标准向听数；
   - 分别与**七对向听数**（`6 - pairs + max(0, 7 - distinctKinds)`，仅无副露时有效）、**国士无双向听数**（`13 - uniqueTerminalsOrHonors - (hasPair ? 1 : 0)`，仅无副露时有效）、**全不靠向听数**（MCR 模式）取最小值。

### 5.3 AI 决策树（向听数 + 有效进张 + 规则偏好）从零搭建建议

在 Phase 1 纯 Java 层即可通过以下 **4 级确定性评估管线** 构建高水平规则感知 AI（无需神经网络训练）：

```mermaid
flowchart TD
    A["当前合法动作集合<br/>(出牌 / 吃碰杠 / 立直 / 胡 / 过)"] --> B{"1. 硬性规则与必选判断"}
    B -->|"可自摸 / 可荣和(满足起胡与振听)"| W["直接和牌<br/>(日麻可额外判断大牌见逃)"]
    B -->|"四川且手牌有定缺花色"| Q["强约束：仅在定缺牌中选安全牌打出"]
    B -->|"已立直 / 听牌锁定"| R["自动摸切或仅在暗杠不改听时暗杠"]
    Q --> C
    B -->|"正常决策"| C["2. 牌效核心：遍历打牌候选<br/>计算 Shanten + Ukeire(扣除场内可见已现数)"]
    C --> D["3. 规则偏好修正打分<br/>(Score = 牌效基分 + 规则番型期望 - 放铳风险)"]
    D --> E["4. 副露决策(Phase=CLAIM_WINDOW)<br/>对比：副露后向听降低收益 vs 失门清/失立直/包牌惩罚"]
```

**各规则下的 AI 偏好权重设计要点**：
1. **公共牌效函数（`evalDiscard(hand, candidate, visibleCounts)`）**：
   - 主关键字：**最小化 `shanten`**（退向听惩罚极重，除非高危防守或做大牌）。
   - 次关键字：**最大化有效进张数 `ukeire`**（统计使 `shanten` 严格减少的牌种剩余枚数：`4 - handCount - riverCount - meldsCount`，含两面 > 边嵌 > 对倒权重）。
   - 改良度（2-step lookahead，仅当多张出牌向听与进张相同时启用）：评估下一巡摸入有效牌后的平均进张扩张量。
2. **四套规则专属启发式（`RuleBias`）**：
   - **四川血战**：`missingSuit` 优先级最高；若两门数量接近则保留对子多/边张少的花色做**清一色/对对胡**倾向；听牌后若场内余牌多且番数高可继续，若接近牌墙见底则优先保证有叫（防查叫扣分）。
   - **日本立直**：严格维护门清（非役牌对子且距听牌 ≥ 2 向听时不轻易吃碰，除非断幺九/役牌速攻）；优先保留**立直 + 断幺 + 平胡 + 宝牌/赤宝**的复合形；当他家立直或出现高番副露时，启用**防守模式（Betaori）**——优先打出他家现物（安全牌）、筋牌（Suji）、壁牌（No-chance/One-chance），当自身向听数 ≥ 2 时主动弃胡避铳。
   - **国标 (MCR)**：在评估中嵌入 **“8 番可达性预算”**——若当前规划路径（如混一色/三色同顺/清龙/碰碰和）预期番数 `< 8`，即使向听数低也要给保留大番核心搭子加分，避免陷入“听牌但不足 8 番无法和牌”的死胡同。
   - **香港麻将**：优先满足 **3 番起和门槛**（对对胡、混一色、清一色、役牌刻组合），并在检测到他家已副露 3 组同色牌（9 张落地）时，强制回避打出同色牌与生张，防范**十二张落地包牌**风险。
