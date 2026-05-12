/**
 * gguf_inference.cpp - GGUF模型推理引擎的JNI Native实现
 *
 * 基于llama.cpp库，提供GGUF格式大语言模型在Android设备上的加载和推理能力。
 * 通过JNI与Kotlin层(GgufLlmEngine)交互。
 *
 * 核心功能：
 * - initNative: 初始化llama.cpp后端，加载CPU计算后端
 * - loadModelNative: 加载GGUF模型，含内存优化和多策略加载
 * - generateTokenNative: 自回归生成文本token
 * - processSystemPromptNative: 预处理系统提示词到KV缓存
 *
 * 内存优化策略（针对低内存Android设备）：
 * - 加载前释放预分配内存和页面缓存
 * - vocab_only预检验证模型有效性
 * - 预检后malloc_trim归还内存给OS
 * - 优先使用mmap减少内存占用
 * - 根据可用内存动态调整上下文大小
 * - 内存不足时智能跳过no-mmap重试
 */

#include <android/log.h>
#include <jni.h>
#include <string>
#include <vector>
#include <sstream>
#include <unistd.h>
#include <sys/mman.h>
#include <fcntl.h>
#include <malloc.h>

#include "llama.h"
#include "gguf.h"
#include "ggml-cpu.h"
#include "common.h"
#include "sampling.h"
#include "chat.h"

// Android logcat日志宏
#define LOG_TAG "AGI-GGUF"
#define LOGi(...) __android_log_print(ANDROID_LOG_INFO,  LOG_TAG, __VA_ARGS__)
#define LOGw(...) __android_log_print(ANDROID_LOG_WARN,  LOG_TAG, __VA_ARGS__)
#define LOGe(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#define LOGd(...) __android_log_print(ANDROID_LOG_DEBUG, LOG_TAG, __VA_ARGS__)

// ===== 全局状态 =====

static llama_model              * g_model    = nullptr;  // 已加载的模型
static llama_context            * g_context  = nullptr;  // 推理上下文
static llama_batch                g_batch;               // 批处理对象
static common_chat_templates_ptr  g_chat_templates;      // 聊天模板
static common_sampler           * g_sampler  = nullptr;  // 采样器

static std::vector<common_chat_msg> g_chat_msgs;         // 聊天消息历史
static llama_pos g_system_prompt_pos = 0;                // 系统提示词在KV缓存中的位置
static llama_pos g_current_pos       = 0;                // 当前token位置

// JNI回调相关
static JavaVM * g_jvm = nullptr;                         // Java虚拟机指针
static jobject g_engine_obj = nullptr;                   // GgufLlmEngine对象的全局引用
static jmethodID g_on_native_log = nullptr;              // onNativeLog方法ID

/**
 * 原生日志函数，同时输出到logcat和Kotlin层
 *
 * @param level 日志级别：0=INFO, 1=WARN, 2=ERROR
 * @param fmt   printf格式字符串
 */
static void nativeLog(int level, const char * fmt, ...) {
    va_list args;
    va_start(args, fmt);
    char buf[1024];
    vsnprintf(buf, sizeof(buf), fmt, args);
    va_end(args);

    // 输出到Android logcat
    __android_log_print(level >= 2 ? ANDROID_LOG_ERROR : (level >= 1 ? ANDROID_LOG_WARN : ANDROID_LOG_INFO),
                        LOG_TAG, "%s", buf);

    // 回调到Kotlin层的onNativeLog方法
    if (g_jvm && g_engine_obj && g_on_native_log) {
        JNIEnv *env = nullptr;
        bool attached = false;
        int ret = g_jvm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6);
        if (ret == JNI_EDETACHED) {
            // 当前线程未附加到JVM，需要临时附加
            ret = g_jvm->AttachCurrentThread(&env, nullptr);
            attached = (ret == JNI_OK);
        }
        if (env && ret == JNI_OK) {
            jstring jmsg = env->NewStringUTF(buf);
            if (jmsg) {
                env->CallVoidMethod(g_engine_obj, g_on_native_log, level, jmsg);
                env->DeleteLocalRef(jmsg);
            }
            // 临时附加的线程需要分离，避免线程退出时泄漏
            if (attached) g_jvm->DetachCurrentThread();
        }
    }
}

// ===== 常量配置 =====

constexpr int   DEFAULT_CONTEXT_SIZE = 2048;  // 默认上下文窗口大小
constexpr int   BATCH_SIZE           = 512;   // 批处理大小
constexpr int   OVERFLOW_HEADROOM    = 4;     // 上下文溢出预留空间
constexpr float DEFAULT_TEMP         = 0.7f;  // 默认采样温度

/**
 * 从/proc/meminfo读取MemAvailable值
 *
 * Android上sysconf(_SC_AVPHYS_PAGES)仅返回空闲页，不含可回收缓存，
 * 导致8GB设备报告仅150MB可用。MemAvailable包含可回收的缓存和缓冲区，
 * 是Android上判断可用内存的准确指标。
 *
 * @return 可用内存字节数，读取失败返回sysconf兜底值
 */
static long get_available_memory_bytes() {
    FILE *f = fopen("/proc/meminfo", "r");
    if (f) {
        char line[256];
        while (fgets(line, sizeof(line), f)) {
            long value_kb = 0;
            if (sscanf(line, "MemAvailable: %ld kB", &value_kb) == 1) {
                fclose(f);
                return value_kb * 1024L;
            }
        }
        fclose(f);
    }
    return sysconf(_SC_AVPHYS_PAGES) * sysconf(_SC_PAGE_SIZE);
}

static long get_total_memory_bytes() {
    FILE *f = fopen("/proc/meminfo", "r");
    if (f) {
        char line[256];
        while (fgets(line, sizeof(line), f)) {
            long value_kb = 0;
            if (sscanf(line, "MemTotal: %ld kB", &value_kb) == 1) {
                fclose(f);
                return value_kb * 1024L;
            }
        }
        fclose(f);
    }
    return sysconf(_SC_PHYS_PAGES) * sysconf(_SC_PAGE_SIZE);
}

// UTF-8解码缓存，用于处理多字节token的跨token边界问题
static std::string g_cached_token_chars;
static std::ostringstream g_assistant_ss;

// 预分配内存（用于内存压力测试）
static void * g_prealloc_ptr = nullptr;
static size_t g_prealloc_size = 0;

/**
 * 重置推理状态
 *
 * 清空聊天历史、位置计数器和缓存。
 * 可选择是否清空KV缓存（切换话题时清空，重新加载时保留）。
 *
 * @param clear_kv 是否清空KV缓存
 */
static void reset_states(bool clear_kv = true) {
    g_chat_msgs.clear();
    g_system_prompt_pos = 0;
    g_current_pos = 0;
    g_cached_token_chars.clear();
    g_assistant_ss.str("");
    if (clear_kv && g_context) {
        llama_memory_clear(llama_get_memory(g_context), false);
    }
}

/**
 * 上下文窗口滑动（Context Shift）
 *
 * 当token位置接近上下文窗口上限时，丢弃系统提示词之后的一半token，
 * 并将剩余token前移，腾出空间继续生成。
 * 类似滑动窗口机制，保留系统提示词不变。
 */
static void shift_context() {
    const int n_discard = (g_current_pos - g_system_prompt_pos) / 2;
    if (n_discard <= 0) return;
    LOGi("Context shift: discarding %d tokens", n_discard);
    // 删除中间段的KV缓存
    llama_memory_seq_rm(llama_get_memory(g_context), 0, g_system_prompt_pos, g_system_prompt_pos + n_discard);
    // 将后半段前移填补空隙
    llama_memory_seq_add(llama_get_memory(g_context), 0, g_system_prompt_pos + n_discard, g_current_pos, -n_discard);
    g_current_pos -= n_discard;
}

/**
 * 添加聊天消息并使用模板格式化
 *
 * 利用模型自带的chat template（如ChatML、Llama3等）将消息格式化为
 * 模型期望的输入格式。
 *
 * @param role    消息角色：system/user/assistant
 * @param content 消息内容
 * @return        格式化后的字符串
 */
static std::string chat_add_and_format(const std::string &role, const std::string &content) {
    common_chat_msg new_msg;
    new_msg.role = role;
    new_msg.content = content;
    auto formatted = common_chat_format_single(
        g_chat_templates.get(), g_chat_msgs, new_msg, role == "user", false);
    g_chat_msgs.push_back(new_msg);
    return formatted;
}

/**
 * 分批解码token到KV缓存
 *
 * 将token列表按BATCH_SIZE分批送入llama_decode，避免单次解码过多token。
 * 自动处理上下文溢出（触发shift_context）。
 *
 * @param ctx               推理上下文
 * @param batch             批处理对象
 * @param tokens            待解码的token列表
 * @param start_pos         起始位置
 * @param compute_last_logit 是否计算最后一个token的logit（用于生成）
 * @return 0=成功, 1=失败
 */
static int decode_tokens_in_batches(
    llama_context *ctx, llama_batch &batch,
    const llama_tokens &tokens, llama_pos start_pos,
    bool compute_last_logit = false)
{
    for (int i = 0; i < (int)tokens.size(); i += BATCH_SIZE) {
        const int cur_batch_size = std::min((int)tokens.size() - i, BATCH_SIZE);
        common_batch_clear(batch);

        // 检查是否会超出上下文窗口
        if (start_pos + i + cur_batch_size >= DEFAULT_CONTEXT_SIZE - OVERFLOW_HEADROOM) {
            shift_context();
        }

        for (int j = 0; j < cur_batch_size; j++) {
            const llama_token token_id = tokens[i + j];
            const llama_pos position = start_pos + i + j;
            // 只在最后一个token时计算logit（节省计算量）
            const bool want_logit = compute_last_logit && (i + j == (int)tokens.size() - 1);
            common_batch_add(batch, token_id, position, {0}, want_logit);
        }

        if (llama_decode(ctx, batch) != 0) {
            LOGe("llama_decode failed at batch %d", i);
            return 1;
        }
    }
    return 0;
}

/**
 * UTF-8有效性验证
 *
 * 某些token可能是多字节UTF-8字符的部分字节，
 * 需要等待后续token补全后才能输出有效字符。
 * 此函数用于检测缓存的字节序列是否构成有效的UTF-8字符。
 */
static bool is_valid_utf8(const char *s) {
    if (!s) return true;
    const auto *bytes = (const unsigned char *)s;
    while (*bytes != 0x00) {
        int num;
        if ((*bytes & 0x80) == 0x00) num = 1;       // 0xxxxxxx (ASCII)
        else if ((*bytes & 0xE0) == 0xC0) num = 2;   // 110xxxxx
        else if ((*bytes & 0xF0) == 0xE0) num = 3;   // 1110xxxx
        else if ((*bytes & 0xF8) == 0xF0) num = 4;   // 11110xxx
        else return false;
        bytes += 1;
        for (int i = 1; i < num; ++i) {
            if ((*bytes & 0xC0) != 0x80) return false;  // 10xxxxxx
            bytes += 1;
        }
    }
    return true;
}

// ===== JNI接口实现 =====

/**
 * 初始化native层
 *
 * 完成以下工作：
 * 1. 保存JVM引用和GgufLlmEngine对象引用，用于后续日志回调
 * 2. 设置llama.cpp日志回调，将日志转发到Kotlin层
 * 3. 从APK的lib目录加载ggml计算后端（CPU）
 * 4. 如果动态加载失败，手动注册CPU后端
 * 5. 初始化llama后端
 *
 * @param nativeLibDir APK的native库目录路径
 */
extern "C"
JNIEXPORT void JNICALL
Java_ai_agi_nativeapp_llm_local_GgufLlmEngine_initNative(JNIEnv *env, jobject thiz, jstring nativeLibDir) {
    // 保存JNI引用，用于nativeLog回调
    env->GetJavaVM(&g_jvm);
    g_engine_obj = env->NewGlobalRef(thiz);
    jclass cls = env->GetObjectClass(thiz);
    g_on_native_log = env->GetMethodID(cls, "onNativeLog", "(ILjava/lang/String;)V");

    auto ggml_log_cb = [](ggml_log_level level, const char *text, void *) {
        if (text && strlen(text) > 0) {
            std::string msg(text);
            if (!msg.empty() && msg.back() == '\n') msg.pop_back();
            if (level == GGML_LOG_LEVEL_ERROR) nativeLog(2, "ggml: %s", msg.c_str());
            else if (level == GGML_LOG_LEVEL_WARN) nativeLog(1, "ggml: %s", msg.c_str());
            else nativeLog(0, "ggml: %s", msg.c_str());
        }
    };

    llama_log_set(ggml_log_cb, nullptr);
    ggml_log_set(ggml_log_cb, nullptr);

    // 从APK lib目录加载ggml计算后端
    const auto *path = env->GetStringUTFChars(nativeLibDir, 0);
    nativeLog(0, "Native lib dir: %s", path);
    nativeLog(0, "Backends before load_all: %d", (int)ggml_backend_reg_count());

    ggml_backend_load_all_from_path(path);
    env->ReleaseStringUTFChars(nativeLibDir, path);

    nativeLog(0, "Backends after load_all: %d", (int)ggml_backend_reg_count());

    // 动态加载失败时手动注册CPU后端
    if (ggml_backend_reg_count() == 0) {
        nativeLog(1, "No backends loaded dynamically, attempting manual CPU backend registration");
        ggml_backend_reg_t cpu_reg = ggml_backend_cpu_reg();
        if (cpu_reg) {
            ggml_backend_register(cpu_reg);
            nativeLog(0, "CPU backend registered manually, backends now: %d", (int)ggml_backend_reg_count());
        } else {
            nativeLog(2, "CRITICAL: ggml_backend_cpu_reg() returned NULL - CPU backend not available!");
        }
    }

    // 打印已注册的后端信息
    for (size_t i = 0; i < ggml_backend_reg_count(); i++) {
        auto * reg = ggml_backend_reg_get(i);
        if (reg) {
            nativeLog(0, "  backend[%d]: %s (%zu devices)", (int)i, ggml_backend_reg_name(reg), ggml_backend_reg_dev_count(reg));
        }
    }

    llama_backend_init();
    nativeLog(0, "llama backend initialized, total backends: %d", (int)ggml_backend_reg_count());
}

/**
 * 加载GGUF模型文件
 *
 * 多阶段加载策略，针对低内存Android设备优化：
 *
 * 阶段0: 预处理
 *   - 释放预分配内存和页面缓存
 *   - 读取GGUF元数据（架构、量化类型等）
 *
 * 阶段1: vocab_only预检
 *   - 仅加载词汇表，验证模型文件有效性
 *   - 预检后malloc_trim释放内存给OS
 *
 * 阶段2: mmap加载
 *   - 使用内存映射方式加载完整模型
 *   - mmap不占用JVM堆，使用native RAM
 *
 * 阶段3: no-mmap重试（条件性）
 *   - 仅当可用内存 > 模型2/3时才尝试
 *   - 避免在低内存设备上无效重试导致OOM
 *
 * 上下文大小根据可用内存动态调整：
 *   - <128MB: 256 tokens
 *   - <256MB: 512 tokens
 *   - <512MB: 1024 tokens
 *   - >=512MB: 2048 tokens（默认）
 *
 * @param jmodel_path 模型文件绝对路径
 * @return 0=成功, 1=模型加载失败, 2=上下文初始化失败
 */
extern "C"
JNIEXPORT jint JNICALL
Java_ai_agi_nativeapp_llm_local_GgufLlmEngine_loadModelNative(JNIEnv *env, jobject, jstring jmodel_path) {
    nativeLog(0, ">>> loadModelNative ENTERED <<<");

    // 如果已有模型加载，先卸载
    if (g_model) {
        nativeLog(1, "Model already loaded, unloading first");
        if (g_sampler) { common_sampler_free(g_sampler); g_sampler = nullptr; }
        g_chat_templates.reset();
        if (g_context) { llama_batch_free(g_batch); llama_free(g_context); g_context = nullptr; }
        llama_model_free(g_model);
        g_model = nullptr;
    }

    const auto *model_path = env->GetStringUTFChars(jmodel_path, 0);
    nativeLog(0, "Loading model from: %s", model_path);

    FILE *f = fopen(model_path, "rb");
    if (!f) {
        nativeLog(2, "Cannot open model file: %s", model_path);
        env->ReleaseStringUTFChars(jmodel_path, model_path);
        return 1;
    }

    fseek(f, 0, SEEK_END);
    long file_size = ftell(f);
    fclose(f);
    nativeLog(0, "Model file size: %ld bytes (%ld MB)", file_size, file_size / 1024 / 1024);

    if (file_size < 1024) {
        nativeLog(2, "Model file too small (%ld bytes), likely corrupted or incomplete download", file_size);
        env->ReleaseStringUTFChars(jmodel_path, model_path);
        return 1;
    }

    uint32_t magic = 0;
    f = fopen(model_path, "rb");
    if (f) {
        fread(&magic, sizeof(uint32_t), 1, f);
        fclose(f);
        if (magic != 0x46554747 && magic != 0x47475546) {
            nativeLog(2, "Invalid GGUF magic: 0x%08X (expected 0x46554747 for little-endian or 0x47475546 for big-endian)", magic);
            env->ReleaseStringUTFChars(jmodel_path, model_path);
            return 1;
        }
        nativeLog(0, "GGUF magic valid: 0x%08X", magic);
    }

    // 获取设备内存信息（使用MemAvailable，包含可回收缓存）
    long free_mem = get_available_memory_bytes();
    long total_mem = get_total_memory_bytes();
    nativeLog(0, "Device memory: total=%ld MB, available=%ld MB (from /proc/meminfo)", total_mem / 1024 / 1024, free_mem / 1024 / 1024);

    // 释放预分配内存（内存压力测试用）
    if (g_prealloc_ptr) {
        nativeLog(0, "Releasing pre-allocated memory (%ldMB) BEFORE model load to free RAM",
             g_prealloc_size / 1024 / 1024);
        munmap(g_prealloc_ptr, g_prealloc_size);
        g_prealloc_ptr = nullptr;
        g_prealloc_size = 0;
    }

    // 释放Linux页面缓存，腾出更多可用内存
    // 注意：需要root权限，非root设备会静默失败
    {
        int fd = open("/proc/sys/vm/drop_caches", O_WRONLY);
        if (fd >= 0) {
            write(fd, "1\n", 2);
            close(fd);
            nativeLog(0, "Dropped page cache to free RAM");
            usleep(100000);  // 等待100ms让系统完成缓存清理
            free_mem = get_available_memory_bytes();
            nativeLog(0, "After cache drop: available=%ld MB", free_mem / 1024 / 1024);
        }
    }

    // 打印已注册的计算后端
    int n_backends = ggml_backend_reg_count();
    nativeLog(0, "Registered backends: %d", n_backends);
    for (int i = 0; i < n_backends; i++) {
        auto * reg = ggml_backend_reg_get(i);
        if (reg) {
            nativeLog(0, "  backend[%d]: %s", i, ggml_backend_reg_name(reg));
        }
    }

    // 读取GGUF文件元数据，用于诊断
    struct gguf_init_params gguf_params = {
        /*.no_alloc = */ true,   // 不分配张量数据，仅读取元数据
        /*.ctx      = */ nullptr,
    };
    struct gguf_context * gguf_ctx = gguf_init_from_file(model_path, gguf_params);
    if (gguf_ctx) {
        int64_t n_kv = gguf_get_n_kv(gguf_ctx);
        int64_t n_tensors = gguf_get_n_tensors(gguf_ctx);
        nativeLog(0, "GGUF metadata: n_kv=%lld, n_tensors=%lld", (long long)n_kv, (long long)n_tensors);

        // 读取模型架构信息
        int64_t arch_idx = gguf_find_key(gguf_ctx, "general.architecture");
        if (arch_idx >= 0) {
            const char * arch = gguf_get_val_str(gguf_ctx, arch_idx);
            nativeLog(0, "  Architecture: %s", arch ? arch : "(null)");
        }

        int64_t name_idx = gguf_find_key(gguf_ctx, "general.name");
        if (name_idx >= 0) {
            const char * name = gguf_get_val_str(gguf_ctx, name_idx);
            nativeLog(0, "  Model name: %s", name ? name : "(null)");
        }

        int64_t ft_idx = gguf_find_key(gguf_ctx, "general.file_type");
        if (ft_idx >= 0) {
            uint32_t ft = gguf_get_val_u32(gguf_ctx, ft_idx);
            nativeLog(0, "  File type: %u", ft);
        }

        // 检查张量的量化类型，检测不支持的格式
        if (n_tensors > 0) {
            const char * t0_name = gguf_get_tensor_name(gguf_ctx, 0);
            enum ggml_type t0_type = gguf_get_tensor_type(gguf_ctx, 0);
            nativeLog(0, "  First tensor: %s, type=%d (%s)", t0_name ? t0_name : "(null)", t0_type,
                 ggml_type_name(t0_type));

            int count_iq2_s = 0, count_iq1_s = 0, count_iq1_m = 0;
            int count_tq1_0 = 0, count_tq2_0 = 0;
            int count_iq3 = 0, count_iq4 = 0;
            int count_q4 = 0, count_q8 = 0, count_f16 = 0, count_other = 0;
            int scan_limit = (int)(n_tensors < 50 ? n_tensors : 50);
            for (int64_t i = 0; i < scan_limit; i++) {
                enum ggml_type t = gguf_get_tensor_type(gguf_ctx, i);
                const char * tn = gguf_get_tensor_name(gguf_ctx, i);
                if (i < 10) {
                    nativeLog(0, "  tensor[%lld]: %s type=%d (%s)", (long long)i, tn ? tn : "?", t, ggml_type_name(t));
                }
                switch (t) {
                    case GGML_TYPE_IQ2_S:   count_iq2_s++; break;
                    case GGML_TYPE_IQ1_S:   count_iq1_s++; break;
                    case GGML_TYPE_IQ1_M:   count_iq1_m++; break;
                    case GGML_TYPE_TQ1_0:   count_tq1_0++; break;
                    case GGML_TYPE_TQ2_0:   count_tq2_0++; break;
                    case GGML_TYPE_IQ3_XXS: case GGML_TYPE_IQ3_S:
                        count_iq3++; break;
                    case GGML_TYPE_IQ4_NL: case GGML_TYPE_IQ4_XS:
                        count_iq4++; break;
                    case GGML_TYPE_Q4_0: case GGML_TYPE_Q4_1: case GGML_TYPE_Q4_K:
                        count_q4++; break;
                    case GGML_TYPE_Q8_0: case GGML_TYPE_Q8_1: case GGML_TYPE_Q8_K:
                        count_q8++; break;
                    case GGML_TYPE_F16: case GGML_TYPE_BF16:
                        count_f16++; break;
                    default: count_other++; break;
                }
            }
            nativeLog(0, "  Quantization summary (scanned %d/%lld tensors): IQ2_S=%d, IQ1_S=%d, IQ1_M=%d, TQ1_0=%d, TQ2_0=%d, IQ3=%d, IQ4=%d, Q4=%d, Q8=%d, F16=%d, Other=%d",
                 scan_limit, (long long)n_tensors,
                 count_iq2_s, count_iq1_s, count_iq1_m, count_tq1_0, count_tq2_0,
                 count_iq3, count_iq4, count_q4, count_q8, count_f16, count_other);

            bool has_risky_type = (count_iq2_s + count_iq1_s + count_iq1_m + count_tq1_0 + count_tq2_0) > 0;
            if (has_risky_type) {
                nativeLog(1, "  WARNING: Model uses low-bit quantization that may not be fully supported on this device's CPU");
                nativeLog(1, "  IQ2_S=%d, IQ1_S=%d, IQ1_M=%d, TQ1_0=%d, TQ2_0=%d",
                     count_iq2_s, count_iq1_s, count_iq1_m, count_tq1_0, count_tq2_0);
                nativeLog(1, "  If model loading fails, try a model with Q4_K_M or Q5_K_M quantization instead");
            }
        }

        gguf_free(gguf_ctx);
    } else {
        nativeLog(2, "Failed to read GGUF metadata - file may be corrupted");
    }

    // ===== 阶段1: vocab_only预检 =====
    // 仅加载词汇表，验证模型文件是否有效
    // 这比完整加载快得多，且内存占用很小
    nativeLog(0, "Step 1: vocab_only pre-check to validate model file...");
    llama_model_params vocab_params = llama_model_default_params();
    vocab_params.vocab_only = true;
    vocab_params.use_mmap = false;
    llama_model * vocab_model = llama_model_load_from_file(model_path, vocab_params);
    if (!vocab_model) {
        nativeLog(2, "vocab_only pre-check FAILED - model file is invalid or corrupted");
        nativeLog(2, "Model: %ldMB, Avail RAM: %ldMB, Total RAM: %ldMB",
             file_size / 1024 / 1024, free_mem / 1024 / 1024, total_mem / 1024 / 1024);
        env->ReleaseStringUTFChars(jmodel_path, model_path);
        return 1;
    }
    char vocab_desc[256];
    llama_model_desc(vocab_model, vocab_desc, sizeof(vocab_desc));
    nativeLog(0, "vocab_only pre-check PASSED: %s", vocab_desc);
    llama_model_free(vocab_model);
    vocab_model = nullptr;

    // 预检后主动释放内存给OS
    // glibc使用malloc_trim，Android Bionic通过drop_caches释放
    // 这一步对低内存设备至关重要
#if defined(__GLIBC__)
    malloc_trim(0);
    nativeLog(0, "Called malloc_trim(0) to release freed memory back to OS");
#else
    nativeLog(0, "Non-glibc platform, relying on drop_caches for memory reclaim");
#endif

    // 再次释放页面缓存
    {
        int fd = open("/proc/sys/vm/drop_caches", O_WRONLY);
        if (fd >= 0) {
            write(fd, "1\n", 2);
            close(fd);
            nativeLog(0, "Dropped page caches again after vocab check");
            usleep(200000);  // 等待200ms
        }
    }

    free_mem = get_available_memory_bytes();
    nativeLog(0, "After vocab check + memory reclaim, available RAM: %ld MB", free_mem / 1024 / 1024);

    // 内存不足预检：分级检查，返回警告码而非直接拒绝
    // 返回值: 0=正常, 3=内存不足警告(可继续)
    int mem_warning = 0;
    if (file_size > 800L * 1024 * 1024 && free_mem < 600L * 1024 * 1024) {
        mem_warning = 3;
        nativeLog(3, "Low RAM warning (%ldMB available) for large model (%ldMB). May be slow.",
             free_mem / 1024 / 1024, file_size / 1024 / 1024);
    } else if (file_size > 500L * 1024 * 1024 && free_mem < 400L * 1024 * 1024) {
        mem_warning = 3;
        nativeLog(3, "Low RAM warning (%ldMB available) for model (%ldMB). May be slow.",
             free_mem / 1024 / 1024, file_size / 1024 / 1024);
    } else if (file_size > 200L * 1024 * 1024 && free_mem < 200L * 1024 * 1024) {
        mem_warning = 3;
        nativeLog(3, "Low RAM warning (%ldMB available) for model (%ldMB). May be slow.",
             free_mem / 1024 / 1024, file_size / 1024 / 1024);
    }
    if (mem_warning == 0 && free_mem < (long)(file_size * 3 / 10)) {
        mem_warning = 3;
        nativeLog(3, "Low RAM warning (%ldMB available) for model (%ldMB). Less than 30%% of model size.",
             free_mem / 1024 / 1024, file_size / 1024 / 1024);
    }
    if (mem_warning == 3) {
        nativeLog(3, "Model may run slowly. User can choose to continue or use a smaller model.");
        nativeLog(3, "Recommendation: Close other apps to free memory for better performance.");
    }

    // ===== 阶段2: mmap加载 =====
    // 使用内存映射方式加载，模型文件不占用JVM堆
    // mmap让操作系统按需将文件页加载到内存，减少实际内存占用
    nativeLog(0, "Step 2: Full model load with mmap=true (avail=%ldMB, model=%ldMB)...",
         free_mem / 1024 / 1024, file_size / 1024 / 1024);

    llama_model_params model_params = llama_model_default_params();
    model_params.use_mmap = true;    // 启用mmap
    model_params.use_mlock = false;  // 不锁定内存（避免OOM）

    g_model = llama_model_load_from_file(model_path, model_params);

    if (!g_model) {
        free_mem = get_available_memory_bytes();
        nativeLog(1, "mmap load failed, avail RAM after attempt: %ldMB", free_mem / 1024 / 1024);

        if (free_mem < 100L * 1024 * 1024) {
            nativeLog(2, "Likely cause: OUT OF MEMORY - only %ldMB available after mmap attempt", free_mem / 1024 / 1024);
            nativeLog(2, "mmap requires working memory for: GGUF header parsing, vocab allocation, tensor metadata, context creation");
        } else {
            nativeLog(1, "Possible causes: unsupported quantization type, corrupted file, or missing CPU backend kernels");
        }

#if defined(__GLIBC__)
        malloc_trim(0);
#endif
        {
            int fd2 = open("/proc/sys/vm/drop_caches", O_WRONLY);
            if (fd2 >= 0) {
                write(fd2, "1\n", 2);
                close(fd2);
                usleep(200000);
            }
        }
        free_mem = get_available_memory_bytes();
        nativeLog(0, "After memory reclaim, avail RAM: %ldMB", free_mem / 1024 / 1024);

        if (free_mem > (long)(file_size * 2 / 3)) {
            nativeLog(0, "Step 3: Retrying without mmap (avail=%ldMB > 2/3 model size)...",
                 free_mem / 1024 / 1024);
            model_params.use_mmap = false;
            g_model = llama_model_load_from_file(model_path, model_params);
            if (!g_model) {
                nativeLog(2, "no-mmap load also failed - model format is likely incompatible with this build of llama.cpp");
            }
        } else {
            nativeLog(1, "Step 3: Skipping no-mmap retry (avail=%ldMB < 2/3 of model=%ldMB)",
                 free_mem / 1024 / 1024, file_size / 1024 / 1024);
            nativeLog(2, "Not enough RAM for no-mmap fallback (need at least %ldMB)", file_size * 2 / 3 / 1024 / 1024);
        }
    }

    env->ReleaseStringUTFChars(jmodel_path, model_path);

    if (!g_model) {
        nativeLog(2, "All load attempts failed - llama_model_load_from_file returned NULL");
        nativeLog(2, "Model: %ldMB, Total RAM: %ldMB, Avail RAM: %ldMB",
             file_size / 1024 / 1024, total_mem / 1024 / 1024, free_mem / 1024 / 1024);
        nativeLog(2, "Possible solutions:");
        nativeLog(2, "  1. Use a smaller model (Q4_K_M quantization, <1GB)");
        nativeLog(2, "  2. Close other apps to free memory");
        nativeLog(2, "  3. If using BitNet/IQ2_S/TQ models, try Q4_K_M or Q5_K_M quantization instead");
        return 1;
    }

    char desc[256];
    llama_model_desc(g_model, desc, sizeof(desc));
    LOGi("Model loaded: %s", desc);

    // 根据CPU核心数设置线程数（保留2核给系统）
    const int n_threads = std::max(2, std::min(6, (int)sysconf(_SC_NPROCESSORS_ONLN) - 2));
    LOGi("Using %d threads", n_threads);

    // 根据可用内存动态调整上下文大小
    llama_context_params ctx_params = llama_context_default_params();
    const int trained_ctx = llama_model_n_ctx_train(g_model);
    int target_ctx = std::min(DEFAULT_CONTEXT_SIZE, trained_ctx);

    long avail_after_model = get_available_memory_bytes() / 1024 / 1024;
    LOGi("Memory after model load: %ldMB available", avail_after_model);
    if (avail_after_model < 128) {
        target_ctx = std::min(target_ctx, 256);
        LOGi("Critical memory (%ldMB avail), reducing context to %d", avail_after_model, target_ctx);
    } else if (avail_after_model < 256) {
        target_ctx = std::min(target_ctx, 512);
        LOGi("Low memory (%ldMB avail), reducing context to %d", avail_after_model, target_ctx);
    } else if (avail_after_model < 512) {
        target_ctx = std::min(target_ctx, 1024);
        LOGi("Moderate memory (%ldMB avail), reducing context to %d", avail_after_model, target_ctx);
    }

    ctx_params.n_ctx = target_ctx;
    ctx_params.n_batch = BATCH_SIZE;
    ctx_params.n_ubatch = BATCH_SIZE;
    ctx_params.n_threads = n_threads;
    ctx_params.n_threads_batch = n_threads;

    // 创建推理上下文
    g_context = llama_init_from_model(g_model, ctx_params);
    if (!g_context) {
        LOGe("Failed to create context");
        llama_model_free(g_model);
        g_model = nullptr;
        return 2;
    }

    // 初始化批处理、聊天模板和采样器
    g_batch = llama_batch_init(BATCH_SIZE, 0, 1);
    g_chat_templates = common_chat_templates_init(g_model, "");

    common_params_sampling sparams;
    sparams.temp = DEFAULT_TEMP;
    sparams.top_p = 0.95f;
    sparams.top_k = 40;
    sparams.penalty_repeat = 1.1f;
    g_sampler = common_sampler_init(g_model, sparams);

    reset_states();
    LOGi("Model ready, context size: %d", ctx_params.n_ctx);
    return mem_warning;
}

/**
 * 获取已加载模型的系统信息
 *
 * @return 模型描述 + 系统信息字符串
 */
extern "C"
JNIEXPORT jstring JNICALL
Java_ai_agi_nativeapp_llm_local_GgufLlmEngine_systemInfoNative(JNIEnv *env, jobject) {
    if (!g_model) return env->NewStringUTF("No model loaded");
    char desc[256];
    llama_model_desc(g_model, desc, sizeof(desc));
    std::string info = std::string(desc) + " | " + llama_print_system_info();
    return env->NewStringUTF(info.c_str());
}

/**
 * 处理系统提示词
 *
 * 将系统提示词编码到KV缓存中，后续生成时不需要重复处理。
 * 每次调用会重置聊天状态。
 *
 * @param jsystem_prompt 系统提示词内容
 * @return 0=成功, 1=上下文未初始化, 2=解码失败
 */
extern "C"
JNIEXPORT jint JNICALL
Java_ai_agi_nativeapp_llm_local_GgufLlmEngine_processSystemPromptNative(JNIEnv *env, jobject, jstring jsystem_prompt) {
    if (!g_context || !g_model) return 1;

    reset_states();

    const auto *system_prompt = env->GetStringUTFChars(jsystem_prompt, nullptr);
    std::string formatted(system_prompt);

    // 如果模型有chat template，使用模板格式化
    const bool has_template = common_chat_templates_was_explicit(g_chat_templates.get());
    if (has_template && strlen(system_prompt) > 0) {
        formatted = chat_add_and_format("system", system_prompt);
    }
    env->ReleaseStringUTFChars(jsystem_prompt, system_prompt);

    if (formatted.empty()) {
        g_system_prompt_pos = g_current_pos = 0;
        return 0;
    }

    // 分词并解码到KV缓存
    auto tokens = common_tokenize(g_context, formatted, has_template, has_template);
    if (tokens.empty()) {
        g_system_prompt_pos = g_current_pos = 0;
        return 0;
    }

    if (decode_tokens_in_batches(g_context, g_batch, tokens, g_current_pos)) {
        LOGe("Failed to decode system prompt");
        return 2;
    }

    g_system_prompt_pos = g_current_pos = (int)tokens.size();
    LOGi("System prompt processed: %d tokens", (int)tokens.size());
    return 0;
}

/**
 * 自回归生成文本
 *
 * 流程：
 * 1. 格式化用户输入并编码到KV缓存
 * 2. 循环采样并解码新token，直到达到生成上限或遇到结束符
 * 3. 处理UTF-8多字节字符的跨token边界问题
 * 4. 将生成的助手回复添加到聊天历史
 *
 * @param juser_prompt 用户输入
 * @param n_predict    最大生成token数
 * @return             生成的文本，失败返回null
 */
extern "C"
JNIEXPORT jstring JNICALL
Java_ai_agi_nativeapp_llm_local_GgufLlmEngine_generateTokenNative(JNIEnv *env, jobject, jstring juser_prompt, jint n_predict) {
    if (!g_context || !g_model || !g_sampler) {
        return nullptr;
    }

    g_cached_token_chars.clear();
    g_assistant_ss.str("");

    // 处理用户输入
    if (juser_prompt) {
        const auto *user_prompt = env->GetStringUTFChars(juser_prompt, nullptr);
        std::string formatted(user_prompt);

        const bool has_template = common_chat_templates_was_explicit(g_chat_templates.get());
        if (has_template) {
            formatted = chat_add_and_format("user", user_prompt);
        }
        env->ReleaseStringUTFChars(juser_prompt, user_prompt);

        // 分词并解码用户输入
        auto user_tokens = common_tokenize(g_context, formatted, has_template, has_template);
        if (!user_tokens.empty()) {
            if (g_current_pos + (int)user_tokens.size() >= DEFAULT_CONTEXT_SIZE - OVERFLOW_HEADROOM) {
                shift_context();
            }
            // compute_last_logit=true: 需要计算最后一个token的logit用于采样
            if (decode_tokens_in_batches(g_context, g_batch, user_tokens, g_current_pos, true)) {
                LOGe("Failed to decode user prompt");
                return nullptr;
            }
            g_current_pos += (int)user_tokens.size();
        }
    }

    // 自回归生成循环
    std::ostringstream result;
    const llama_pos stop_pos = g_current_pos + n_predict;

    for (int i = 0; i < n_predict; i++) {
        // 检查上下文窗口是否需要滑动
        if (g_current_pos >= DEFAULT_CONTEXT_SIZE - OVERFLOW_HEADROOM) {
            shift_context();
        }
        if (g_current_pos >= stop_pos) break;

        // 采样下一个token
        const auto new_token_id = common_sampler_sample(g_sampler, g_context, -1);
        common_sampler_accept(g_sampler, new_token_id, true);

        // 检查是否为结束符（EOS/EOT等）
        if (llama_vocab_is_eog(llama_model_get_vocab(g_model), new_token_id)) {
            break;
        }

        // 解码新token（更新KV缓存）
        common_batch_clear(g_batch);
        common_batch_add(g_batch, new_token_id, g_current_pos, {0}, true);
        if (llama_decode(g_context, g_batch) != 0) {
            LOGe("llama_decode failed for generated token");
            break;
        }
        g_current_pos++;

        // 将token ID转换为文本
        auto new_token_chars = common_token_to_piece(g_context, new_token_id);
        g_cached_token_chars += new_token_chars;

        // 验证缓存字节是否构成有效UTF-8
        // 多字节UTF-8字符可能被拆分到多个token中
        if (is_valid_utf8(g_cached_token_chars.c_str())) {
            result << g_cached_token_chars;
            g_cached_token_chars.clear();
        }
    }

    // 将助手回复添加到聊天历史（用于多轮对话的模板格式化）
    std::string assistant_response = result.str();
    if (!assistant_response.empty()) {
        chat_add_and_format("assistant", assistant_response);
    }

    return env->NewStringUTF(assistant_response.c_str());
}

/** 卸载模型，释放所有推理相关资源 */
extern "C"
JNIEXPORT void JNICALL
Java_ai_agi_nativeapp_llm_local_GgufLlmEngine_unloadModelNative(JNIEnv *, jobject) {
    reset_states();
    if (g_sampler) { common_sampler_free(g_sampler); g_sampler = nullptr; }
    g_chat_templates.reset();
    if (g_context) { llama_batch_free(g_batch); llama_free(g_context); g_context = nullptr; }
    if (g_model) { llama_model_free(g_model); g_model = nullptr; }
    LOGi("Model unloaded");
}

/** 关闭llama.cpp后端，释放全局资源 */
extern "C"
JNIEXPORT void JNICALL
Java_ai_agi_nativeapp_llm_local_GgufLlmEngine_shutdownNative(JNIEnv *, jobject) {
    llama_backend_free();
    LOGi("Backend shutdown");
}

/**
 * 预分配指定大小的native内存
 *
 * 使用mmap分配匿名内存页，用于内存压力测试。
 * 预分配的内存会在模型加载前自动释放。
 *
 * @param sizeMB 预分配大小（MB）
 * @return JNI_TRUE=成功, JNI_FALSE=失败
 */
extern "C"
JNIEXPORT jboolean JNICALL
Java_ai_agi_nativeapp_llm_local_GgufLlmEngine_preAllocateNative(JNIEnv *env, jobject, jint sizeMB) {
    size_t size = (size_t)sizeMB * 1024 * 1024;
    LOGi("Pre-allocating %d MB native memory...", sizeMB);

    // 释放之前的预分配
    if (g_prealloc_ptr) {
        munmap(g_prealloc_ptr, g_prealloc_size);
        g_prealloc_ptr = nullptr;
        g_prealloc_size = 0;
    }

    void *ptr = mmap(nullptr, size, PROT_READ | PROT_WRITE, MAP_PRIVATE | MAP_ANONYMOUS, -1, 0);
    if (ptr == MAP_FAILED) {
        LOGe("Pre-allocation failed for %d MB", sizeMB);
        return JNI_FALSE;
    }

    // 触发物理内存分配（否则只是虚拟地址空间保留）
    memset(ptr, 0, size);
    g_prealloc_ptr = ptr;
    g_prealloc_size = size;
    LOGi("Pre-allocated %d MB native memory (held until model load)", sizeMB);
    return JNI_TRUE;
}

/** 释放预分配的native内存 */
extern "C"
JNIEXPORT void JNICALL
Java_ai_agi_nativeapp_llm_local_GgufLlmEngine_releasePreAllocatedNative(JNIEnv *, jobject) {
    if (g_prealloc_ptr) {
        LOGi("Releasing pre-allocated %zu MB native memory", g_prealloc_size / 1024 / 1024);
        munmap(g_prealloc_ptr, g_prealloc_size);
        g_prealloc_ptr = nullptr;
        g_prealloc_size = 0;
    }
}

/**
 * 获取当前可用的native内存大小
 *
 * 通过/proc/meminfo的MemAvailable读取可用物理内存。
 * MemAvailable包含可回收的缓存和缓冲区，比sysconf(_SC_AVPHYS_PAGES)更准确。
 * mmap使用的是native RAM，不占用JVM堆。
 *
 * @return 可用内存大小（MB）
 */
extern "C"
JNIEXPORT jlong JNICALL
Java_ai_agi_nativeapp_llm_local_GgufLlmEngine_getAvailableNativeMemoryMB(JNIEnv *env, jobject) {
    long avail_bytes = get_available_memory_bytes();
    long avail_mb = avail_bytes / 1024 / 1024;

    long total_bytes = get_total_memory_bytes();
    long total_mb = total_bytes / 1024 / 1024;

    LOGi("Memory: total=%ldMB, available=%ldMB (from /proc/meminfo)", total_mb, avail_mb);
    return (jlong)avail_mb;
}
