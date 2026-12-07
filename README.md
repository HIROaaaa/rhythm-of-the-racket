# 方庭球韵 (Rhythm of the Racket)

[![CI 1.20.1](https://github.com/HIROaaaa/rhythm-of-the-racket/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/HIROaaaa/rhythm-of-the-racket/actions/workflows/ci.yml?query=branch%3Amain)
[![CI 1.21.1](https://github.com/HIROaaaa/rhythm-of-the-racket/actions/workflows/ci.yml/badge.svg?branch=mc%2F1.21.1)](https://github.com/HIROaaaa/rhythm-of-the-racket/actions/workflows/ci.yml?query=branch%3Amc%2F1.21.1)

**方庭球韵** 是一款基于服务端权威物理与纯 Java 规则引擎的 Minecraft 体育棋牌模组，涵盖**乒乓球 2.0**、**四规则麻将**、**羽毛球**以及可选的**车万女仆（Touhou Little Maid）**联动对战，未来将会持续更新内容。

---

## 1. 当前维护版本矩阵

| Minecraft 版本 | 支持加载器 | Git 分支 | Java Toolchain | 可选联动（车万女仆） |
| --- | --- | --- | --- | --- |
| **1.20.1** | **Forge** | `main` | JDK 17 | 可选（缺失时自动降级跳过） |
| **1.21.1** | **NeoForge** | `mc/1.21.1` | JDK 21 | 可选（缺失时自动降级跳过） |

> 注：早期单端及旧版本分支已归档并停止维护，当前仅同步维护上述两个版本。**车万女仆（`touhou_little_maid`）** 与 **playerAnimator / bendy-lib** 均为可选扩展依赖，未安装时游戏主玩法可独立正常运行。

---

## 2. 核心玩法速览

- **乒乓球 2.0**：
  - 提供经典乒乓球拍与 **7 款名板 × 5 种胶皮**（反胶 / 正胶 / 生胶 / 长胶 / 防弧胶）自定义粘拍；
  - 支持正反手蓄力攻球、拉弧圈、搓球、削球、必杀暴扣、倒板 与遮挡发球；
  - 车万女仆可直接装备并复用玩家球拍，共享相同的底板/胶皮物理加成、击球冷却、粒子与音效表现，支持单打与双打。
- **四规则麻将**：
  - 内置**四川血战到底**、**国标麻将**、**日本立直麻将**与**香港麻将**四套规则；
  - 3D 自动麻将桌与棋牌室建造核心，内置麻将事件语音，支持玩家与女仆同桌对局。
- **羽毛球**：
  - 模拟了真实弹道、9 档力度击球与跳杀机制，配套单双打标准场馆及女仆 AI 对战。
- **游戏内指南与客户端设置**：
  - 使用《运动指南书》查阅完整玩法与合成配方；按 `Ctrl + ]` 打开客户端设置，每个玩法功能都提供了大量设置来满足个性化需求。

---

## 3. 快捷键速查表

| 按键（可在控制设置中修改） | 功能说明 |
| --- | --- |
| `左键`（按住蓄力松手） | 乒乓球：攻球 / 拉弧圈；羽毛球：正手击球 / 跳杀 |
| `右键`（按住蓄力松手） | 乒乓球：持球上抛发球 / 持拍搓球与削球；潜行右键回收场上旧球 |
| `滚轮` / `Alt + 滚轮` | 调节拍面左右侧偏（侧旋）与俯仰倾角（上旋/下旋）；潜行滚轮切换快捷栏 |
| `C` | 乒乓球：切换正手 / 反手（或发球样式） |
| `V` | 开关击球辅助模式 |
| `R` | 能量满后激活必杀模式 |
| `B` | 定制双面球拍倒板（切换正反手面胶皮） |
| `G` | 开关遮挡发球（隐藏过网前旋转线索） |
| `1` ~ `4` | 羽毛球击球力度档位快捷切换（1~9 档可自定义绑定） |
| `Ctrl + ]` | 打开客户端独立设置界面 |

---

## 4. 跨平台构建说明

项目使用 **Gradle Java Toolchain**（配合 Foojay Resolver）自动解析与下载对应版本 JDK（`main` 为 JDK 17，`mc/1.21.1` 为 JDK 21），无需在仓库内写死本机路径；如需指定本机 JDK 路径，请在个人 `~/.gradle/gradle.properties` 中配置。

> 提示：构建 `mc/1.21.1` 分支需使用 **JDK 21** 启动 Gradle（如先将 `JAVA_HOME` 指向 JDK 21）。

```bash
# 运行核心模块单元测试（85 项纯 Java 规则与物理测试）
./gradlew :common:test

# 构建 MC 1.20.1 Forge 发行包（main 分支）
./gradlew :forge:build

# 构建 MC 1.21.1 NeoForge 发行包（mc/1.21.1 分支）
./gradlew :neoforge:build
```

Windows PowerShell 下将 `./gradlew` 替换为 `.\gradlew.bat` 即可。

---

## 5. 版本策略与相关文档

- 本项目遵循 [语义化版本（SemVer）](https://semver.org/)，测试预发布版使用 `-beta.x` 后缀，已发布的版本号与构建产物绝不覆盖重写。
- 详细版本变更见 [CHANGELOG.md](CHANGELOG.md)，开源许可协议见 [LICENSE](LICENSE)。
