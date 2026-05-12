# OpenClaw vs Hermes — 深度对比与融合方案

> 目标：吸收两者优点，让 AGI 项目兼具 OpenClaw 的社区生态和 Hermes 的稳定进化能力。

---

## 一、核心定位对比

| 维度 | OpenClaw | Hermes Agent |
|------|----------|-------------|
| **定位** | 个人 AI 助手，Local-first | 自我进化的 AI Agent |
| **语言** | TypeScript / Node.js | Python |
| **核心理念** | Gateway 是控制面，产品是助手 | 闭环学习循环，自我改进 |
| **最大卖点** | 多通道 + 本地优先 + 丰富生态 | 自我进化 + 技能自动创建 + 记忆系统 |
| **社区** | Discord 145k+，OpenAI/GitHub/NVIDIA 赞助 | Nous Research 学术背景，Discord 活跃 |
| **许可证** | MIT | MIT |

---

## 二、架构深度对比

### 2.1 整体架构

| 维度 | OpenClaw | Hermes |
|------|----------|--------|
| **核心进程** | Gateway（HTTP/WS 控制面） | AIAgent（同步对话循环） |
| **多通道** | 25+ 通道（WhatsApp/Telegram/Slack/Discord/Signal/iMessage/微信/QQ 等） | 12+ 通道（Telegram/Discord/Slack/WhatsApp/Signal/Email/企业微信/飞书等） |
| **多 Agent** | 路由隔离，每个 Agent 独立 workspace + sessions | 子 Agent 派生，并行工作流 |
| **沙箱** | Docker/SSH/OpenShell，默认非 main 会话沙箱化 | Docker/SSH/Daytona/Modal/Singularity，6 种后端 |
| **部署** | macOS/Linux/Windows(WSL2)，npm/pnpm/bun | Linux/macOS/WSL2/Termux，$5 VPS 可跑 |

### 2.2 记忆系统

| 维度 | OpenClaw | Hermes | ✅ 胜出 |
|------|----------|--------|---------|
| **短期记忆** | `memory/YYYY-MM-DD.md` 日志 | SQLite FTS5 全文搜索 | Hermes（结构化搜索） |
| **长期记忆** | `MEMORY.md` 手动维护 | `MEMORY.md` + 外部插件 | 平手 |
| **用户建模** | `USER.md` 手动 | Honcho 辩证用户建模 | Hermes（自动化） |
| **记忆插件** | 无 | Honcho/Hindsight/Mem0/RetainDB | Hermes |
| **记忆围栏** | 无 | `<memory-context>` 标签隔离 | Hermes |
| **跨会话搜索** | 无 | FTS5 + LLM 摘要 | Hermes |

**结论**：Hermes 的记忆系统远胜 OpenClaw，但 OpenClaw 的简单文件记忆更易被 AGI 自我修改。

### 2.3 技能系统

| 维度 | OpenClaw | Hermes | ✅ 胜出 |
|------|----------|--------|---------|
| **技能格式** | `SKILL.md` + frontmatter | `SKILL.md` + YAML | 平手 |
| **技能来源** | 内置 / 管理 / workspace 三层 | 内置 / 可选 / 用户 / Hub | 平手 |
| **技能发现** | 动态扫描 + 配置过滤 | 自动发现 + 注册表 | 平手 |
| **技能安装** | brew/pnpm/npm/yarn 偏好配置 | Skills Hub 在线安装 | Hermes |
| **技能自我创建** | 无 | Agent 从经验自动创建技能 | **Hermes** |
| **技能自我改进** | 无 | 使用中自动改进 | **Hermes** |
| **技能标准** | 自有格式 | agentskills.io 开放标准 | Hermes |
| **社区生态** | ClawHub，社区活跃 | Skills Hub，学术驱动 | OpenClaw |

**结论**：Hermes 的技能自进化是杀手级特性，OpenClaw 的社区技能生态更广。

### 2.4 上下文管理

| 维度 | OpenClaw | Hermes | ✅ 胜出 |
|------|----------|--------|---------|
| **压缩策略** | 摘要式压缩，保留标识符 | ContextCompressor 插件化 | 平手 |
| **上下文引擎** | 插件注册，legacy 回退 | 抽象基类，可替换 | Hermes（更抽象） |
| **Token 追踪** | 内置 | 内置 + 成本估算 | Hermes |
| **提示缓存** | 无 | Anthropic/Gemini 提示缓存 | Hermes |

### 2.5 配置系统

| 维度 | OpenClaw | Hermes | ✅ 胜出 |
|------|----------|--------|---------|
| **配置格式** | JSON5 / openclaw.json | YAML config.yaml + .env | 平手 |
| **配置验证** | Zod schema 强验证 | 版本化 deep-merge | OpenClaw（类型安全） |
| **配置恢复** | Last-known-good 快照恢复 | 无 | **OpenClaw** |
| **运行时刷新** | 支持，带写监听器 | 需重启 | **OpenClaw** |
| **配置加载器** | 统一 IO 层 | 3 个加载器（CLI/Gateway/直接） | OpenClaw |
| **环境变量** | 保留模式 | 分类管理（provider/tool/messaging/setting） | Hermes |

**结论**：OpenClaw 的配置系统更健壮，Hermes 的配置分类更清晰。

### 2.6 工具系统

| 维度 | OpenClaw | Hermes | ✅ 胜出 |
|------|----------|--------|---------|
| **工具注册** | 工具目录 + 策略 | 注册表自动发现 | 平手 |
| **工具策略** | 细粒度权限（allow/deny per tool） | 工具集（toolsets）分组 | OpenClaw |
| **工具数量** | 核心工具 + 技能工具 | 40+ 内置工具 | Hermes |
| **MCP 支持** | HTTP + stdio | MCP 服务器连接 | 平手 |
| **浏览器工具** | 内置 | 无 | **OpenClaw** |
| **Canvas 工具** | A2UI 可视化画布 | 无 | **OpenClaw** |
| **Cron 调度** | 内置 cron 服务 | 内置 cron + 多平台投递 | 平手 |

### 2.7 语音交互

| 维度 | OpenClaw | Hermes | ✅ 胜出 |
|------|----------|--------|---------|
| **唤醒词** | Voice Wake（macOS/iOS） | 无 | **OpenClaw** |
| **语音模式** | Talk Mode（ElevenLabs + TTS） | 语音备忘录转录 | **OpenClaw** |
| **平台支持** | macOS/iOS/Android | 无原生语音 | **OpenClaw** |

### 2.8 可观测性

| 维度 | OpenClaw | Hermes | ✅ 胜出 |
|------|----------|--------|---------|
| **日志** | 子系统日志 | agent.log / errors.log / gateway.log | 平手 |
| **Insights** | 无 | Session Insights（成本/用量/模式分析） | **Hermes** |
| **Trajectory** | 无 | 轨迹采样 + RL 训练 | **Hermes** |
| **Doctor** | `openclaw doctor` | `hermes doctor` | 平手 |
| **Dashboard** | 无 | Web Dashboard + TUI 嵌入 | **Hermes** |

### 2.9 安全模型

| 维度 | OpenClaw | Hermes | ✅ 胜出 |
|------|----------|--------|---------|
| **DM 策略** | pairing / open 可配置 | 配对 + 命令白名单 | 平手 |
| **沙箱默认** | 非 main 会话默认沙箱 | 需手动配置 | **OpenClaw** |
| **路径策略** | 细粒度路径策略 | 文件安全检查 | OpenClaw |
| **Secret 管理** | 配置内嵌 | .env 分离 | Hermes |

---

## 三、核心优势总结

### OpenClaw 的核心优势（社区广）

1. **多通道覆盖最广** — 25+ 通道，包括微信/QQ/飞书等中文生态
2. ** companion 应用** — macOS 菜单栏 + iOS/Android 节点
3. **语音交互** — Voice Wake + Talk Mode
4. **Canvas 可视化** — A2UI 画布
5. **配置健壮性** — Zod 验证 + 快照恢复 + 运行时刷新
6. **安全默认** — 沙箱默认开启，细粒度权限
7. **社区生态** — ClawHub 技能市场，大厂赞助

### Hermes 的核心优势（稳定 + 进化）

1. **自我进化闭环** — 从经验自动创建技能，使用中自我改进
2. **记忆系统** — FTS5 搜索 + Honcho 用户建模 + 多插件
3. **Insights 分析** — 成本估算 + 用量分析 + 模式统计
4. **Trajectory 系统** — 轨迹采样 + RL 训练环境
5. **插件系统** — 4 层来源 + 生命周期钩子 + 工具注册
6. **上下文引擎** — 可插拔，提示缓存支持
7. **部署灵活** — $5 VPS 可跑，6 种终端后端
8. **TUI 体验** — React Ink + PTY 桥接 + 皮肤引擎

---

## 四、融合方案 — 让 AGI 吸收两者优点

### 4.1 从 OpenClaw 吸收

| 特性 | 如何融入 | 优先级 |
|------|----------|--------|
| **Zod 式配置验证** | 为 workspace 配置文件添加 schema 验证 | 高 |
| **配置快照恢复** | 配置文件写前快照 + last-known-good 恢复 | 高 |
| **细粒度工具权限** | 工具 allow/deny 策略 | 中 |
| **路径策略** | 限制 AGI 可访问的文件路径 | 高 |
| **多通道架构思路** | 未来扩展微信/QQ 等通道 | 低 |

### 4.2 从 Hermes 吸收

| 特性 | 如何融入 | 优先级 |
|------|----------|--------|
| **技能自进化** | AGI 从经验自动创建/改进 skills | 高 |
| **FTS5 记忆搜索** | 为 memory/ 目录添加全文索引 | 高 |
| **Insights 分析** | 定期生成用量/成本报告 | 中 |
| **Trajectory 记录** | 记录 AGI 决策轨迹用于训练 | 中 |
| **插件生命周期钩子** | pre_tool_call / post_tool_call 等钩子 | 高 |
| **上下文引擎抽象** | 可替换的上下文管理策略 | 中 |
| **Honcho 用户建模** | 自动构建用户画像 | 低 |
| **皮肤引擎思路** | 可配置的 UI 主题 | 低 |

---

## 五、落地优先级

### 第一阶段（立即）

1. ✅ **SELF_EVOLUTION.md** — 已创建，让 AGI 认识自我修复能力
2. ✅ **配置快照恢复** — 借鉴 OpenClaw 的 last-known-good 机制
3. 🔄 **技能自进化** — 借鉴 Hermes 的自动创建/改进技能闭环
4. 🔄 **插件钩子** — 添加 pre/post 工具调用钩子

### 第二阶段（短期）

5. **FTS5 记忆搜索** — 为 memory/ 添加全文索引
6. **Zod 式配置验证** — workspace 配置文件 schema 验证
7. **Insights 分析** — 定期生成 AGI 用量报告

### 第三阶段（中期）

8. **Trajectory 记录** — 决策轨迹采样
9. **上下文引擎抽象** — 可替换策略
10. **用户建模** — 自动构建用户画像

---

## 六、三者优劣对比表（OpenClaw vs Hermes vs 我们的 AGI）

### 6.1 总览

| 维度 | OpenClaw 🦞 | Hermes ☤ | 我们的 AGI 🧬 |
|------|-------------|----------|--------------|
| **定位** | 个人 AI 助手 | 自我进化 Agent | 移动端自我进化 AGI |
| **语言** | TypeScript/Node.js | Python | Kotlin + Android |
| **运行平台** | macOS/Linux/WSL2 | Linux/macOS/Termux | **Android 原生** |
| **核心理念** | Gateway 控制面 | 闭环学习循环 | **外部化 + 自我修复** |
| **最大卖点** | 25+ 通道 + 生态 | 技能自进化 + 记忆 | **APK 即框架，一切可进化** |
| **社区** | ⭐⭐⭐⭐⭐ 大厂赞助 | ⭐⭐⭐⭐ 学术背景 | ⭐ 个人项目 |
| **部署门槛** | npm install | curl 一键安装 | **APK 安装即用** |

### 6.2 核心能力对比

| 能力 | OpenClaw 🦞 | Hermes ☤ | 我们的 AGI 🧬 | 🏆 最佳 |
|------|-------------|----------|--------------|---------|
| **多通道** | 25+ 通道 | 12+ 通道 | 语音 + 悬浮球 + 聊天 | OpenClaw |
| **语音交互** | Voice Wake + Talk Mode | 语音备忘录 | **Sherpa-ONNX 离线语音** | 我们的 AGI |
| **记忆系统** | 文件日志 | FTS5 + Honcho | **文件记忆 + 自我进化** | Hermes |
| **技能系统** | ClawHub 市场 | 自动创建 + 改进 | **外部技能 + 自我创建** | Hermes |
| **自我进化** | ❌ 无 | ✅ 技能自进化 | ✅ **全文件可外部化** | **我们的 AGI** |
| **配置健壮性** | ✅ Zod + 快照恢复 | 版本化 deep-merge | ⚠️ 待实现 | OpenClaw |
| **插件系统** | 技能三层 | 4 层 + 生命周期钩子 | ⚠️ 待实现 | Hermes |
| **沙箱安全** | ✅ 默认沙箱 | 手动配置 | ⚠️ 待实现 | OpenClaw |
| **可观测性** | 子系统日志 | Insights + Trajectory | RuntimeLogger | Hermes |
| **UI 体验** | WebChat + Canvas | TUI + Dashboard + 皮肤 | **悬浮球 + 原生 UI** | 各有千秋 |
| **离线能力** | ❌ 依赖云端 | ❌ 依赖云端 | ✅ **Sherpa-ONNX 离线 STT** | **我们的 AGI** |
| **移动端原生** | iOS/Android 节点 | ❌ 无 | ✅ **Android 原生 APK** | **我们的 AGI** |

### 6.3 记忆与进化对比

| 维度 | OpenClaw 🦞 | Hermes ☤ | 我们的 AGI 🧬 |
|------|-------------|----------|--------------|
| **短期记忆** | `memory/YYYY-MM-DD.md` | SQLite FTS5 搜索 | `memory/YYYY-MM-DD.md` |
| **长期记忆** | `MEMORY.md` 手动 | `MEMORY.md` + 插件 | `MEMORY.md` + 自我进化 |
| **用户建模** | `USER.md` 手动 | Honcho 自动建模 | `USER.md` + 待自动 |
| **自我修复** | ❌ 无 | ❌ 仅技能 | ✅ **SELF_EVOLUTION.md** |
| **技能自创建** | ❌ 无 | ✅ 经验自动创建 | ⚠️ 待实现 |
| **技能自改进** | ❌ 无 | ✅ 使用中改进 | ⚠️ 待实现 |
| **配置自修改** | ❌ 需手动 | ❌ 需手动 | ✅ **外部化配置** |
| **模型自管理** | ❌ 固定 | ❌ 固定 | ✅ **voice/stt/ 动态扫描** |

### 6.4 架构设计对比

| 维度 | OpenClaw 🦞 | Hermes ☤ | 我们的 AGI 🧬 |
|------|-------------|----------|--------------|
| **核心架构** | Gateway 中心 | AIAgent 循环 | **APK 框架 + 外部文件** |
| **配置存储** | openclaw.json | config.yaml + .env | **workspace/*.md** |
| **工具发现** | 目录扫描 + 策略 | 注册表自动发现 | ⚠️ 待实现 |
| **上下文管理** | 摘要压缩 | 可插拔引擎 | ⚠️ 待实现 |
| **资源管理** | 云端为主 | 云端为主 | **voice/models/ 外部** |
| **热更新** | 运行时刷新 | 需重启 | ✅ **文件监控热加载** |
| **自举能力** | ❌ 无 | ❌ 无 | ✅ **BOOTSTRAP.md** |

### 6.5 优劣势总结

#### OpenClaw 🦞

| ✅ 优势 | ❌ 劣势 |
|---------|---------|
| 25+ 通道覆盖最广 | 无自我进化能力 |
| 大厂赞助，社区活跃 | 依赖云端 API |
| 配置健壮（Zod + 快照） | 移动端仅节点，非原生 |
| 安全默认（沙箱） | 无离线能力 |
| Canvas 可视化 | 记忆系统简单 |

#### Hermes ☤

| ✅ 优势 | ❌ 劣势 |
|---------|---------|
| 技能自进化闭环 | 无自我修复能力 |
| FTS5 + Honcho 记忆 | 依赖云端 API |
| Insights + Trajectory | 通道覆盖较少 |
| 4 层插件系统 | 无移动端原生 |
| $5 VPS 可部署 | 配置需重启生效 |

#### 我们的 AGI 🧬

| ✅ 优势 | ❌ 劣势 |
|---------|---------|
| **全文件外部化，可自我修复** | 社区为零（个人项目） |
| **Android 原生 APK** | 通道单一（语音 + 聊天） |
| **Sherpa-ONNX 离线语音** | 无沙箱安全 |
| **热更新 + 文件监控** | 无插件系统 |
| **BOOTSTRAP.md 自举** | 无技能自创建 |
| **SELF_EVOLUTION.md 指导** | 配置验证待实现 |

---

## 七、关键洞察

> **OpenClaw 是"基础设施"** — 它把通道、工具、安全、配置做得极其扎实。
> 
> **Hermes 是"大脑"** — 它把记忆、学习、进化、分析做得极其深入。
> 
> **我们的 AGI 是"身体"** — 它把自我修复、外部化、移动端原生做到极致。
> 
> **终极形态 = OpenClaw 的骨架 + Hermes 的大脑 + 我们的身体**

### 最该学的三件事

1. **从 Hermes 学自我进化** — 技能自动创建、使用中改进、记忆闭环
2. **从 OpenClaw 学配置健壮性** — 快照恢复、Zod 验证、运行时刷新
3. **从两者学插件系统** — OpenClaw 的技能三层 + Hermes 的插件四层 + 生命周期钩子
