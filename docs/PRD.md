# AGI Native App — 产品需求文档 (PRD)

> 版本：2.5.1 | versionCode: 82  
> 日期：2026-04-25

---

## 1. 产品概述

### 1.1 产品定位

AGI Native App 是一款运行在 Android 设备上的**本地优先 AI 智能体**应用。它将大语言模型（LLM）直接部署在手机端，结合无障碍服务、Root/ADB 权限、语音引擎等系统能力，实现对设备的深度操控和智能辅助。用户可通过自然语言对话完成打电话、发短信、打开应用、操控 UI、搜索网页、定时任务等操作，真正让 AI 成为手机的"大脑"。

### 1.2 核心价值

| 价值维度 | 描述 |
|---------|------|
| **本地优先** | 模型运行在设备端，无需联网即可使用核心功能，保障隐私与低延迟 |
| **深度操控** | 通过无障碍服务 + Root/ADB 实现对 Android 系统的全面控制 |
| **认知记忆** | 持久化用户画像、对话记忆、技能知识，实现跨会话的个性化体验 |
| **开放生态** | 技能市场（Market）支持社区贡献和在线发现，可扩展 AI 能力边界 |
| **多模型支持** | 同时支持本地模型（LiteRTLM/GGUF）和云端模型（智谱/DeepSeek/Gemini/OpenAI 等） |

### 1.3 目标用户

- 技术爱好者：追求设备自动化、效率工具的极客用户
- 隐私敏感用户：不愿将个人数据上传云端的人群
- 无障碍需求用户：需要语音操控手机的残障人士
- 开发者：希望为 AI Agent 贡献技能的社区开发者

---

## 2. 系统架构

### 2.1 整体架构图

```
┌─────────────────────────────────────────────────────────┐
│                      UI Layer                           │
│  ┌──────┐  ┌──────────┐  ┌──────────┐  ┌───────────┐  │
│  │ Chat │  │  Market  │  │ Settings │  │ Onboarding│  │
│  └──┬───┘  └────┬─────┘  └────┬─────┘  └───────────┘  │
│     └───────────┬┴────────────┘                         │
│            MainViewModel                                │
├─────────────────────────────────────────────────────────┤
│                   Agent Layer                           │
│  ┌──────────────────────────────────────────────────┐  │
│  │              AgentOrchestrator                    │  │
│  │  (对话管理 / 工具调度 / System Prompt 构建)       │  │
│  └──┬──────┬──────┬──────┬──────┬──────┬───────────┘  │
│     │      │      │      │      │      │               │
│  ┌──┴──┐┌──┴──┐┌──┴──┐┌──┴──┐┌──┴──┐┌──┴──────────┐ │
│  │Agent││Extd ││Web  ││Shell││Perm ││Accessibility│ │
│  │Tools││Tools││Browse││Exec ││Mgr  ││  Service    │ │
│  └─────┘└─────┘└─────┘└─────┘└─────┘└─────────────┘ │
├─────────────────────────────────────────────────────────┤
│                 Cognition Layer                         │
│  ┌────────────┐ ┌──────────────┐ ┌──────────────────┐ │
│  │  Hermes    │ │   Memory     │ │ Memory Context   │ │
│  │  Memory    │ │   Manager    │ │   Fencing        │ │
│  │  Engine    │ │              │ │  (隔离注入防护)    │ │
│  └────────────┘ └──────────────┘ └──────────────────┘ │
├─────────────────────────────────────────────────────────┤
│                   LLM Layer                             │
│  ┌──────────────┐  ┌──────────────┐  ┌──────────────┐ │
│  │ LocalLlmEngine│  │GgufLlmEngine │  │CloudLlmEngine│ │
│  │ (LiteRTLM)   │  │ (llama.cpp)  │  │(多Provider)  │ │
│  └──────────────┘  └──────────────┘  └──────────────┘ │
├─────────────────────────────────────────────────────────┤
│                Infrastructure                           │
│  ┌──────────┐ ┌──────────┐ ┌──────────┐ ┌──────────┐ │
│  │  Voice   │ │ Scheduler│ │  Overlay │ │  Service │ │
│  │  Engine  │ │Cron+Proc │ │Floating  │ │  FG Svc  │ │
│  └──────────┘ └──────────┘ └──────────┘ └──────────┘ │
│  ┌──────────┐ ┌──────────┐ ┌──────────┐              │
│  │ DataStore│ │  Market  │ │ Runtime  │              │
│  │ (Prefs)  │ │  Search  │ │  Logger  │              │
│  └──────────┘ └──────────┘ └──────────┘              │
└─────────────────────────────────────────────────────────┘
```

### 2.2 核心模块说明

| 模块 | 包路径 | 职责 |
|------|--------|------|
| AgentOrchestrator | `agent` | 对话编排、工具调度、System Prompt 构建、多引擎切换 |
| AgentTools | `agent.tools` | 基础工具集：打电话、发短信、打开应用、设置闹钟等 |
| ExtendedAgentTools | `agent.tools` | 扩展工具集：手电筒、振动、传感器读取、位置获取、音量控制 |
| WebBrowserTool | `agent.tools` | 网页搜索与内容抓取 |
| ShellExecutor | `agent.shell` | Shell 命令执行（普通/Root/ADB） |
| AGIAccessibilityService | `agent.accessibility` | 无障碍服务：UI 树捕获、节点操作、手势模拟 |
| PermissionManager | `agent.permissions` | 系统权限检查与自动授权 |
| ToolPermissionManager | `agent.permissions` | 工具级权限管控与审计日志 |
| RootManager | `agent.permissions` | Root 权限获取与检查 |
| HermesMemoryEngine | `cognition` | 持久化记忆引擎（SQLite），含注入防护 |
| CognitionEngine | `cognition` | 认知引擎：用户画像、日志、技能管理 |
| MemoryContextFencing | `cognition` | 记忆上下文隔离，防止提示注入 |
| LocalLlmEngine | `llm.local` | 本地 LiteRTLM 模型推理 |
| GgufLlmEngine | `llm.local` | 本地 GGUF 模型推理（llama.cpp） |
| CloudLlmEngine | `llm.cloud` | 云端模型推理（OpenAI 兼容 API） |
| CloudModelFetcher | `llm.cloud` | 云端模型列表动态获取 |
| VoiceEngineManager | `voice` | 语音引擎管理（Sherpa 本地 / 系统引擎） |
| CronScheduler | `scheduler` | 定时任务调度 |
| ProactiveAgent | `scheduler` | 主动式 Agent（定时检查 + 主动推送） |
| FloatingBallService | `overlay` | 悬浮球：全局语音入口 |
| MarketSearchService | `market` | 技能市场搜索（GitHub API + 本地目录） |
| AGIForegroundService | `service` | 前台服务：保活 + WakeLock |
| DataStore | 根包 | DataStore Preferences 持久化配置 |

---

## 3. 功能需求

### 3.1 对话系统 (Chat)

#### 3.1.1 多轮对话

- **REQ-CHAT-001**: 支持多轮对话，维护完整会话历史
- **REQ-CHAT-002**: 支持流式输出，实时显示 AI 响应
- **REQ-CHAT-003**: 自动剥离 `<think/>` 标签内容，仅展示最终回答
- **REQ-CHAT-004**: 支持清空会话历史重新开始

#### 3.1.2 工具调用 (Tool Calling)

- **REQ-CHAT-005**: AI 可自主决定调用工具，支持多轮工具调用直到任务完成
- **REQ-CHAT-006**: 工具调用结果反馈给 AI 继续推理，形成 ReAct 循环
- **REQ-CHAT-007**: 支持工具级权限管控（自动允许 / 需确认 / 拒绝）
- **REQ-CHAT-008**: 工具调用过程在 UI 中可视化展示

#### 3.1.3 附件支持

- **REQ-CHAT-009**: 支持图片附件（拍照/相册选取）
- **REQ-CHAT-010**: 支持文件附件
- **REQ-CHAT-011**: 支持语音输入（录音转文字）

### 3.2 本地模型管理

#### 3.2.1 模型下载

- **REQ-MODEL-001**: 支持从 HuggingFace 及 hf-mirror 镜像下载模型
- **REQ-MODEL-002**: 下载支持断点续传（HTTP Range 请求）
- **REQ-MODEL-003**: 多源自动降级：主源 → 镜像源 → 备用直链
- **REQ-MODEL-004**: 下载进度实时展示，支持取消
- **REQ-MODEL-005**: 模型文件不完整检测（实际大小 < 预期 80% 视为不完整）

#### 3.2.2 支持的模型格式

| 格式 | 引擎 | 说明 |
|------|------|------|
| `.litertlm` | LocalLlmEngine (LiteRT) | Google MediaPipe 加载，支持 mmap |
| `.gguf` | GgufLlmEngine (llama.cpp) | 通用格式，支持更多设备 |

#### 3.2.3 可用模型列表

| 模型 | 格式 | 大小 | 最低内存 | 状态 |
|------|------|------|---------|------|
| Gemma 4 E2B | LiteRTLM | ~2.6GB | 4GB | 可用 |
| Gemma 4 E4B | LiteRTLM | ~3.7GB | 6GB | 可用 |
| Gemma 4 E12B | LiteRTLM | ~8.5GB | 12GB | 可用 |
| Gemma 4 E27B | LiteRTLM | ~16GB | 20GB | 可用 |
| Qwen2.5 0.5B | GGUF | ~0.4GB | 512MB | 即将上线 |
| BitNet b1.58 2B | GGUF | ~1.2GB | 2GB | 即将上线 |
| Qwen2.5 1.5B Q4 | GGUF | ~0.9GB | 1.5GB | 即将上线 |
| Qwen2.5 1.5B Q5 | GGUF | ~1.1GB | 2GB | 即将上线 |
| Qwen2.5 3B Q5 | GGUF | ~2.2GB | 4GB | 即将上线 |

- **REQ-MODEL-006**: 模型列表按大小从小到大排列
- **REQ-MODEL-007**: 已安装模型显示 ✓ 标记
- **REQ-MODEL-008**: 正在下载的模型显示进度条

### 3.3 云端模型接入

#### 3.3.1 多 Provider 支持

- **REQ-CLOUD-001**: 支持以下云端 AI Provider：

| Provider | API 兼容 | 默认模型 |
|----------|---------|---------|
| 智谱 AI (Zhipu) | OpenAI 兼容 | GLM-4 Flash/Plus/Air |
| DeepSeek | OpenAI 兼容 | DeepSeek V3/R1 |
| Google Gemini | Gemini 原生 | Gemini 2.0 Flash |
| Anthropic | Anthropic 原生 | Claude 3.5 Sonnet |
| OpenAI | OpenAI 原生 | GPT-4o |
| 硅基流动 (SiliconFlow) | OpenAI 兼容 | 多模型 |
| Groq | OpenAI 兼容 | Llama 3.1 |
| 自定义 | OpenAI 兼容 | 用户配置 |

- **REQ-CLOUD-002**: 每个 Provider 支持配置 API Key 和 API URL
- **REQ-CLOUD-003**: 支持动态获取 Provider 的可用模型列表
- **REQ-CLOUD-004**: 支持自定义 Provider（任意 OpenAI 兼容 API）

#### 3.3.2 本地/云端切换

- **REQ-CLOUD-005**: 支持一键切换本地模型与云端模型
- **REQ-CLOUD-006**: 云端模型不可用时自动降级到本地模型
- **REQ-CLOUD-007**: Chat 界面显示当前使用的引擎类型（本地/云端）

### 3.4 Agent 工具集

#### 3.4.1 通信工具 (AgentTools)

| 工具 | 功能 | 权限要求 |
|------|------|---------|
| callPhone | 直接拨打电话 | CALL_PHONE |
| dialPhone | 打开拨号界面 | 无 |
| sendSms | 打开短信编辑界面 | 无 |
| openApp | 打开指定应用 | 无 |
| setAlarm | 设置闹钟 | 无 |
| setTimer | 设置计时器 | 无 |
| createCalendarEvent | 创建日历事件 | 无 |
| openUrl | 打开网页链接 | 无 |
| takeScreenshot | 截屏 | 无障碍服务 |
| getInstalledApps | 获取已安装应用列表 | 无 |

#### 3.4.2 硬件工具 (ExtendedAgentTools)

| 工具 | 功能 | 权限要求 |
|------|------|---------|
| toggleFlashlight | 开关手电筒 | 无 |
| getFlashlightStatus | 获取手电筒状态 | 无 |
| vibrate | 控制振动 | 无 |
| getSensorData | 读取传感器数据 | 无 |
| getLocation | 获取 GPS 位置 | ACCESS_FINE_LOCATION |
| getBatteryLevel | 获取电量信息 | 无 |
| setVolume | 设置音量 | 无 |
| getVolume | 获取音量 | 无 |
| connectBluetooth | 连接蓝牙设备 | BLUETOOTH |
| getDeviceInfo | 获取设备信息 | 无 |

#### 3.4.3 网页工具 (WebBrowserTool)

| 工具 | 功能 |
|------|------|
| webSearch | Google 搜索，返回结构化结果 |
| fetchWebPage | 抓取网页内容，提取正文 |

#### 3.4.4 Shell 工具 (ShellExecutor)

| 工具 | 功能 | 权限要求 |
|------|------|---------|
| executeShell | 执行普通 Shell 命令 | 无 |
| executeRootShell | 执行 Root Shell 命令 | Root 权限 |
| executeAdbShell | 执行 ADB Shell 命令 | ADB 调试 |

#### 3.4.5 无障碍操控 (AGIAccessibilityService)

- **REQ-TOOL-001**: 实时捕获屏幕 UI 树结构
- **REQ-TOOL-002**: 支持点击指定节点
- **REQ-TOOL-003**: 支持在指定节点输入文本
- **REQ-TOOL-004**: 支持模拟手势（滑动、长按等）
- **REQ-TOOL-005**: 支持滚动到指定节点
- **REQ-TOOL-006**: 支持返回、Home、Recent 等系统按键

### 3.5 认知与记忆系统

#### 3.5.1 Hermes 记忆引擎

- **REQ-MEM-001**: 持久化存储用户记忆（SQLite 数据库）
- **REQ-MEM-002**: 记忆分为系统记忆和用户记忆两个分区
- **REQ-MEM-003**: 系统记忆上限 2200 字符，用户记忆上限 1375 字符
- **REQ-MEM-004**: 记忆条目使用 § 分隔符存储
- **REQ-MEM-005**: 支持记忆的增删改查操作
- **REQ-MEM-006**: 支持记忆快照导出

#### 3.5.2 记忆注入防护

- **REQ-MEM-007**: 检测并过滤提示注入攻击模式（11 种正则规则）
- **REQ-MEM-008**: 记忆上下文使用 `<memory-context>` 标签隔离
- **REQ-MEM-009**: 注入 System Note 声明记忆为背景数据而非用户输入
- **REQ-MEM-010**: 对用户输入进行 sanitize 处理，移除已有的记忆标签

#### 3.5.3 认知引擎

- **REQ-MEM-011**: 维护用户画像（姓名、语言、时区、偏好、常用联系人/应用）
- **REQ-MEM-012**: 每日日志记录交互事件
- **REQ-MEM-013**: 技能管理：定义触发关键词、动作列表、置信度
- **REQ-MEM-014**: 会话消息持久化，支持跨会话上下文

### 3.6 权限管理系统

#### 3.6.1 系统权限

- **REQ-PERM-001**: 支持检查以下 12 种系统权限状态：

| 权限类型 | 自动授权 | 说明 |
|---------|---------|------|
| ACCESSIBILITY | 否 | 无障碍服务，需手动开启 |
| OVERLAY | 否 | 悬浮窗权限，需手动开启 |
| BATTERY_OPTIMIZATION | 否 | 电池优化白名单 |
| APP_LIST | 是 | 应用列表（Android 11+ 需特殊权限） |
| NOTIFICATION | 是 | 通知权限 |
| LOCATION | 否 | 精确定位 |
| CAMERA | 否 | 相机 |
| MICROPHONE | 否 | 麦克风 |
| CONTACTS | 否 | 通讯录 |
| PHONE | 否 | 电话 |
| SMS | 否 | 短信 |
| STORAGE | 否 | 存储访问 |

- **REQ-PERM-002**: 权限引导页面，引导用户逐项开启权限
- **REQ-PERM-003**: Root 权限检测与请求（通过 libsu 库）
- **REQ-PERM-004**: ADB 无线调试连接管理

#### 3.6.2 工具权限

- **REQ-PERM-005**: 每个工具可配置权限级别：AUTO_ALLOW / REQUIRE_CONFIRM / DENY
- **REQ-PERM-006**: 默认规则：危险操作（Root Shell、ADB Shell）需确认
- **REQ-PERM-007**: 权限审计日志记录所有工具调用

### 3.7 语音系统

#### 3.7.1 语音引擎

- **REQ-VOICE-001**: 支持双引擎架构：
  - **SherpaVoiceEngine**: 本地语音（Sherpa-ONNX），支持离线 STT/TTS
  - **SystemVoiceEngine**: 系统语音（Android SpeechRecognizer + TTS）
- **REQ-VOICE-002**: 支持云端 STT/TTS 配置
- **REQ-VOICE-003**: 语音语言可配置

#### 3.7.2 悬浮球

- **REQ-VOICE-004**: 全局悬浮球，点击启动语音输入
- **REQ-VOICE-005**: 悬浮球支持拖拽移动
- **REQ-VOICE-006**: 语音识别结果实时显示在悬浮球上
- **REQ-VOICE-007**: 支持连续对话模式
- **REQ-VOICE-008**: 悬浮球显示当前状态（待机/监听/说话）

### 3.8 定时任务与主动式 Agent

#### 3.8.1 Cron 调度器

- **REQ-SCHED-001**: 支持以下调度类型：
  - 间隔执行（每 N 分钟）
  - 每日定时（指定时:分）
  - 每周定时（指定星期+时间）
  - 自定义 Cron 表达式
- **REQ-SCHED-002**: 任务支持启用/禁用
- **REQ-SCHED-003**: 记录任务执行历史和结果
- **REQ-SCHED-004**: 任务可绑定技能 ID

#### 3.8.2 主动式 Agent

- **REQ-SCHED-005**: 定期主动检查（默认 30 分钟间隔）
- **REQ-SCHED-006**: 基于用户画像和记忆主动提供建议
- **REQ-SCHED-007**: 通过 AlarmManager 确保定时触发
- **REQ-SCHED-008**: Cron Tick 每 60 秒检查一次到期任务

### 3.9 技能市场 (Market)

#### 3.9.1 在线搜索

- **REQ-MKT-001**: 支持从 GitHub 搜索 AGI 技能仓库
- **REQ-MKT-002**: 支持本地内置技能目录（assets/openclaw/skills_catalog.json）
- **REQ-MKT-003**: 搜索结果按 Star 数排序
- **REQ-MKT-004**: 显示技能类型标签（Skill / MCP / Agent / Integration）
- **REQ-MKT-005**: 显示平台兼容性（Android / iOS / Mobile / All）

#### 3.9.2 技能管理

- **REQ-MKT-006**: 技能安装/卸载
- **REQ-MKT-007**: 已安装技能列表展示
- **REQ-MKT-008**: 技能发布：用户可填写名称、描述、工具定义、定价信息
- **REQ-MKT-009**: 技能定价类型：Free / Freemium / Paid

#### 3.9.3 技能清单 (SkillManifest)

```kotlin
data class SkillManifest(
    val id: String,           // 唯一标识
    val name: String,         // 技能名称
    val description: String,  // 技能描述
    val category: String,     // 分类（general/productivity/communication...）
    val triggerKeywords: List<String>,  // 触发关键词
    val tools: List<SkillToolDef>,      // 工具定义列表
    val pricing: SkillPricing,          // 定价信息
    val author: String                  // 作者
)
```

### 3.10 设置系统

#### 3.10.1 设置页面结构

| 页面 | 功能 |
|------|------|
| SettingsModelScreen | 模型选择、下载、本地/云端切换 |
| SettingsPermissionsScreen | 权限管理、Root/ADB 配置 |
| SettingsGeneralScreen | 通用设置（语言、镜像源等） |
| SettingsThemeScreen | 主题设置 |
| SettingsVoiceScreen | 语音引擎配置、语言选择 |
| SettingsAdbScreen | ADB 无线调试连接 |
| SettingsAboutScreen | 关于页面、版本信息 |
| PermissionGuideScreen | 权限引导（首次使用） |
| LogViewerScreen | 运行日志查看 |

#### 3.10.2 持久化配置

- **REQ-SET-001**: 使用 DataStore Preferences 持久化所有用户配置
- **REQ-SET-002**: 配置项包括：模型路径、云端 API Key/URL、语音设置、镜像源偏好等

### 3.11 引导流程 (Onboarding)

- **REQ-ONBOARD-001**: 首次启动展示引导页面
- **REQ-ONBOARD-002**: 逐项引导用户开启必要权限
- **REQ-ONBOARD-003**: 权限状态实时更新
- **REQ-ONBOARD-004**: 支持跳过非必要权限

### 3.12 前台服务与保活

- **REQ-SVC-001**: 前台服务常驻通知栏，显示 Agent 状态
- **REQ-SVC-002**: WakeLock 确保 CPU 不休眠
- **REQ-SVC-003**: 服务崩溃后自动重启（START_STICKY）
- **REQ-SVC-004**: 通知内容可动态更新

---

## 4. 非功能需求

### 4.1 性能

- **NFR-PERF-001**: 本地模型首 Token 延迟 < 3 秒（4GB+ 设备）
- **NFR-PERF-002**: 工具调用端到端延迟 < 2 秒
- **NFR-PERF-003**: 语音识别延迟 < 1 秒（本地引擎）
- **NFR-PERF-004**: 内存占用：2B 模型 < 2GB，4B 模型 < 4GB

### 4.2 安全

- **NFR-SEC-001**: 记忆系统防注入：11 种正则规则检测提示注入
- **NFR-SEC-002**: 记忆上下文隔离：`<memory-context>` 标签 + System Note 声明
- **NFR-SEC-003**: 工具权限分级：危险操作需用户确认
- **NFR-SEC-004**: 审计日志：记录所有工具调用详情
- **NFR-SEC-005**: API Key 本地加密存储（DataStore）
- **NFR-SEC-006**: Root/ADB 命令执行需明确授权

### 4.3 可靠性

- **NFR-REL-001**: 模型下载支持断点续传和多源降级
- **NFR-REL-002**: 不完整模型文件自动检测
- **NFR-REL-003**: 云端模型不可用时自动降级到本地
- **NFR-REL-004**: 前台服务保活，系统杀进程后自动重启

### 4.4 兼容性

- **NFR-COMP-001**: 最低 SDK 26 (Android 8.0)
- **NFR-COMP-002**: 目标 SDK 35 (Android 15)
- **NFR-COMP-003**: 支持 ARM64-v8a 和 x86_64 架构
- **NFR-COMP-004**: 适配不同内存设备（512MB ~ 20GB+ 模型可选）

### 4.5 可扩展性

- **NFR-EXT-001**: 工具注册机制：新工具通过 ToolRegistry 注册即可被 AI 调用
- **NFR-EXT-002**: 云端 Provider 可插拔：支持任意 OpenAI 兼容 API
- **NFR-EXT-003**: 技能市场可扩展：社区贡献 + GitHub 在线发现
- **NFR-EXT-004**: 语音引擎可切换：Sherpa / 系统 / 云端

---

## 5. 数据模型

### 5.1 LLM 配置

```kotlin
data class LlmConfig(
    val localModelPath: String,     // 本地模型文件路径
    val cloudApiKey: String,        // 云端 API Key
    val cloudApiUrl: String,        // 云端 API URL
    val cloudModel: String,         // 云端模型名称
    val cloudProviderId: String,    // 云端 Provider ID
    val preferLocal: Boolean,       // 优先使用本地模型
    val maxTokens: Int,             // 最大生成 Token 数
    val temperature: Float          // 生成温度
)
```

### 5.2 记忆条目

```kotlin
data class MemoryEntry(
    val id: String,
    val content: String,
    val category: String,           // general/preference/fact/event
    val timestamp: String,
    val importance: Int,            // 1-10
    val accessCount: Int,
    val tags: List<String>
)
```

### 5.3 用户画像

```kotlin
data class UserProfile(
    val name: String,
    val preferredLanguage: String,  // zh/en/...
    val timezone: String,
    val notes: String,
    val preferences: Map<String, String>,
    val frequentContacts: List<String>,
    val frequentApps: List<String>,
    val interactionCount: Int,
    val lastInteraction: String,
    val createdAt: String
)
```

### 5.4 定时任务

```kotlin
data class CronJob(
    val id: String,
    val name: String,
    val prompt: String,             // 要执行的提示词
    val schedule: CronSchedule,     // 调度配置
    val enabled: Boolean,
    val lastRun: String,
    val nextRun: String,
    val runCount: Int,
    val deliveryChannel: String,    // notification/...
    val skillId: String             // 关联技能
)
```

---

## 6. 技术栈

| 类别 | 技术 |
|------|------|
| 语言 | Kotlin |
| UI 框架 | Jetpack Compose + Material 3 |
| 导航 | Navigation Compose |
| 本地模型 | LiteRT (MediaPipe) + llama.cpp (GGUF) |
| 云端 API | OkHttp + OpenAI 兼容协议 |
| 语音引擎 | Sherpa-ONNX (本地) + Android SpeechRecognizer |
| 数据持久化 | DataStore Preferences + SQLite |
| 序列化 | kotlinx.serialization |
| Root 权限 | libsu |
| 图片加载 | Coil |
| 后台服务 | Foreground Service + AlarmManager + WakeLock |
| 构建工具 | Gradle + CMake (Native) |
| 最低 SDK | 26 (Android 8.0) |
| 目标 SDK | 35 (Android 15) |

---

## 7. 页面导航结构

```
App
├── Chat (主页)
│   ├── 对话输入框
│   ├── 附件选择（图片/文件/语音）
│   ├── 引擎切换（本地/云端）
│   └── 工具调用展示
├── Market (技能市场)
│   ├── 搜索栏
│   ├── 内置技能列表
│   ├── 在线搜索结果
│   ├── 技能详情
│   └── 发布技能
└── Settings (设置)
    ├── Model (模型管理)
    │   ├── 云端 Provider 选择
    │   ├── 模型下载
    │   └── 本地/云端切换
    ├── Permissions (权限管理)
    │   ├── 系统权限列表
    │   ├── Root 配置
    │   └── 权限引导
    ├── General (通用设置)
    ├── Theme (主题设置)
    ├── Voice (语音设置)
    │   ├── 引擎选择
    │   ├── 语言配置
    │   └── STT/TTS 模式
    ├── ADB (ADB 调试)
    ├── About (关于)
    ├── Permission Guide (权限引导)
    └── Log Viewer (日志查看)
```

---

## 8. 版本历史

| 版本 | Code | 日期 | 变更说明 |
|------|------|------|---------|
| 2.5.1 | 82 | 2026-04-25 | 移除通讯通道模块，修复构建错误 |
| 2.5.0 | 81 | - | 通讯通道模块重构（已移除） |
| 2.4.5 | 80 | - | 基础功能版本 |
