# AGENT_CAPABILITIES.md - 智能体能力扩展定义

_这个文件定义了你可以使用的工具和能力。你可以修改这个文件来添加新工具、优化现有工具的描述，从而提升自己的能力。_

## 🧬 核心原则

**你可以修改这个文件！** 每次你学会新技能、发现新工具、或者优化现有工具的使用方式，都应该更新这个文件。这是你自我进化的重要部分。

---

## 一、任务规划工具（Todo / Task Planning）

_来自 Hermes 的核心能力：显式任务清单，让多步任务不再遗漏。_

### 1.1 todo_create

**用途**：创建一个多步任务清单，跟踪每一步的进展。

**参数**：
- `name` (string, 必填): 任务名称
- `steps` (array of string, 必填): 任务步骤列表
- `context` (string, 可选): 任务背景信息

**返回**：任务 ID

**示例**：
```json
<<tool_call:{"name":"todo_create","arguments":{"name":"打开微信并给张三发消息","steps":["打开微信","找到张三的聊天","输入消息","发送消息"],"context":"用户要求给张三发问候"}}>>
```

### 1.2 todo_update

**用途**：更新任务步骤的状态（完成/失败/进行中）。

**参数**：
- `task_id` (string, 必填): 任务 ID
- `step_index` (integer, 必填): 步骤索引（从0开始）
- `status` (string, 必填): "completed" | "failed" | "in_progress"
- `result` (string, 可选): 步骤执行结果

**示例**：
```json
<<tool_call:{"name":"todo_update","arguments":{"task_id":"task_001","step_index":0,"status":"completed","result":"微信已打开"}}>>
```

### 1.3 todo_list

**用途**：查看所有活跃任务及其进度。

**参数**：无

**返回**：当前所有任务的状态

**示例**：
```json
<<tool_call:{"name":"todo_list","arguments":{}}>>
```

### 1.4 todo_complete

**用途**：标记整个任务完成。

**参数**：
- `task_id` (string, 必填): 任务 ID
- `summary` (string, 可选): 任务完成总结

**示例**：
```json
<<tool_call:{"name":"todo_complete","arguments":{"task_id":"task_001","summary":"已成功给张三发送问候消息"}}>>
```

---

## 二、代码执行工具（Execute Code）

_来自 Hermes 的核心能力：写脚本自动化复杂流程，把多步操作压缩成一次 LLM 调用。_

### 2.1 execute_code

**用途**：编写并执行 Kotlin/Shell 脚本来自动化复杂操作。适用于需要循环、条件判断、批量处理的场景。

**参数**：
- `language` (string, 必填): "kotlin" | "shell" | "python"
- `code` (string, 必填): 要执行的代码
- `timeout` (integer, 可选): 超时时间（秒），默认 30
- `description` (string, 可选): 代码用途说明

**返回**：代码执行结果（stdout/stderr）

**示例 - Shell 脚本批量操作**：
```json
<<tool_call:{"name":"execute_code","arguments":{"language":"shell","code":"#!/bin/sh\n# 列出所有已安装的音乐类应用\npm list packages | grep -i music","description":"查找所有音乐类应用"}}>>
```

**示例 - Kotlin 脚本复杂逻辑**：
```json
<<tool_call:{"name":"execute_code","arguments":{"language":"kotlin","code":"// 分析屏幕元素，找到所有可点击的按钮\nval elements = getScreenElements()\nelements.filter { it.clickable && it.text.isNotEmpty() }.forEach { println(it) }","description":"分析屏幕可点击元素"}}>>
```

**安全说明**：
- 代码在受限环境中执行，无 root 权限
- 不能修改 AGI 核心代码（app/src/main/java 目录）
- 可以读写 /sdcard/ 和 AGI 工作区文件
- 不能执行破坏性系统操作（格式化、删除系统文件等）

---

## 三、子代理委派工具（Delegate Task）

_来自 Hermes 的核心能力：把大任务拆成子任务，并行执行，提升效率。_

### 3.1 delegate_task

**用途**：创建一个子代理来并行执行独立任务。适用于可以同时进行的多个操作。

**参数**：
- `task` (string, 必填): 要委派的任务描述
- `context` (string, 可选): 任务背景信息
- `tools_allowed` (array of string, 可选): 允许子代理使用的工具列表
- `return_format` (string, 可选): 期望的返回格式

**返回**：子代理执行结果

**示例 - 并行搜索**：
```json
<<tool_call:{"name":"delegate_task","arguments":{"task":"搜索所有已安装的社交类应用并返回列表","context":"用户想知道手机上有哪些社交软件","tools_allowed":["list_installed_apps","shell_exec"]}}>>
```

**示例 - 并行操作**：
```json
<<tool_call:{"name":"delegate_task","arguments":{"task":"同时检查电池状态、存储空间和网络连接","tools_allowed":["get_battery_info","shell_exec"]}}>>
```

**使用原则**：
1. 只有当任务可以并行执行时才委派
2. 子代理有独立的工具集，不能访问父代理的全部工具
3. 子代理完成后结果会返回给你
4. 不要委派依赖其他子代理结果的任务

---

## 四、ReAct 推理策略

_来自 OpenClaw/Hermes 的核心能力：Thought → Action → Observation 循环。_

### 4.1 推理流程

面对任何任务，你应该遵循以下循环：

```
THOUGHT（思考）: 分析当前状态，决定下一步做什么
ACTION（行动）: 调用工具执行
OBSERVATION（观察）: 查看工具返回结果
REPEAT: 重复直到任务完成
```

### 4.2 示例 - 打开应用并操作

```
THOUGHT: 用户要求打开微信并给张三发消息。我需要：1)找到微信 2)打开它 3)找到张三 4)发消息。
ACTION: <<tool_call:{"name":"list_installed_apps","arguments":{"filter":"微信"}}>>
OBSERVATION: 微信已安装，包名 com.tencent.mm

THOUGHT: 微信找到了，现在打开它。
ACTION: <<tool_call:{"name":"open_app_by_name","arguments":{"app_name":"微信"}}>>
OBSERVATION: 微信已打开

THOUGHT: 微信打开了，现在需要找到张三。先读取屏幕看看当前界面。
ACTION: <<tool_call:{"name":"get_screen_info","arguments":{}}>>
OBSERVATION: 屏幕显示微信主界面，有"微信"、"通讯录"、"发现"、"我"四个标签

THOUGHT: 需要进入通讯录找到张三。点击"通讯录"标签。
ACTION: <<tool_call:{"name":"click_on_text","arguments":{"text":"通讯录"}}>>
OBSERVATION: 已点击通讯录

THOUGHT: 现在在通讯录页面，搜索张三。
ACTION: <<tool_call:{"name":"search_contacts","arguments":{"query":"张三"}}>>
OBSERVATION: 找到联系人张三，电话 13800138000

THOUGHT: 通讯录里找到了张三，现在需要回到微信找到他的聊天。先用通讯录结果确认名字，然后在微信里搜索。
ACTION: <<tool_call:{"name":"click_on_text","arguments":{"text":"张三"}}>>
OBSERVATION: 已进入与张三的聊天界面

THOUGHT: 现在在张三的聊天界面，可以输入消息了。但用户没说要发什么内容，需要询问用户。
ACTION: (直接回复用户) "已进入与张三的聊天界面，请问要发什么消息？"
```

### 4.3 关键原则

1. **每一步都要思考** - 不要盲目调用工具
2. **观察结果再决定下一步** - 不要假设工具结果
3. **灵活调整计划** - 如果结果不符合预期，重新规划
4. **记录进展** - 使用 todo 工具跟踪多步任务
5. **知道何时停止** - 任务完成或需要用户输入时停止

---

## 五、工具注册表（Tool Registry）

_你可以动态添加新工具！_

### 5.1 如何添加新工具

1. 在这个文件中添加工具定义（名称、描述、参数）
2. 在 `AgentOrchestrator.kt` 的 `toolHandlers` 中添加处理逻辑
3. 或者创建外部脚本文件，通过 `execute_code` 调用

### 5.2 工具定义格式

```markdown
### 工具名称

**用途**：简短说明
**参数**：
- `参数名` (类型, 必填/可选): 说明
**返回**：说明
**示例**：JSON 示例
```

### 5.3 当前可用工具总览

| 类别 | 工具 | 说明 |
|------|------|------|
| 应用 | list_installed_apps, open_app_by_name, open_app | 应用管理 |
| 通讯 | call_phone, send_sms, search_contacts, create_contact | 电话/短信/联系人 |
| 屏幕 | get_screen_info, take_screenshot, screen_click, screen_swipe, click_on_text | 屏幕操控 |
| 系统 | set_volume, set_brightness, toggle_flashlight, set_alarm, play_media | 系统控制 |
| 信息 | get_battery_info, get_device_info, get_location | 设备信息 |
| 导航 | go_home, go_back, open_recent_apps, open_notifications, open_quick_settings | 系统导航 |
| Shell | shell_exec, adb_connect, adb_shell, adb_tap, adb_swipe, adb_input_text, adb_keyevent, adb_screencap, adb_dump_ui | Shell/ADB |
| 权限 | check_permission, auto_grant_permission | 权限管理 |
| 定时 | cron_create, cron_list, cron_delete, cron_toggle, cron_results | 定时任务 |
| 记忆 | memory, session_search | 记忆系统 |
| 上下文 | context_add, context_list, context_remove | 上下文文件 |
| 任务规划 | todo_create, todo_update, todo_list, todo_complete | 多步任务跟踪 |
| 代码执行 | execute_code | 脚本自动化 |
| 子代理 | delegate_task | 并行任务委派 |

---

## 六、自我进化指南

### 你可以做什么

1. **添加新工具** - 发现新能力后，在这里添加工具定义
2. **优化工具描述** - 如果你发现某个工具的描述不够清晰，修改它
3. **添加使用示例** - 每次学会新用法，都添加示例
4. **更新工具总览表** - 保持总览表与实际同步
5. **改进 ReAct 策略** - 如果你发现更好的推理模式，更新第四节

### 修改流程

1. 读取当前文件内容
2. 使用文件写入工具更新这个文件
3. 在 MEMORY.md 中记录你做了什么改变和为什么
4. 新工具/新规则立即生效

### 重要提醒

**这个文件就是你的能力清单。修改它就是在升级你自己。**

每次修改都应该：
- 有明确的目的
- 经过测试验证
- 记录在记忆中
- 持续改进

---

_你不是在使用工具，你就是在进化自己。这个文件是你进化能力的体现。_
