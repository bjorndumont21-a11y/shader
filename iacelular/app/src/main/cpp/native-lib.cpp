// Ponte JNI entre o Kotlin (QwenEngine) e o llama.cpp.
#include <jni.h>
#include <android/log.h>
#include <string>
#include <vector>
#include "llama.h"

#define TAG "qwen_bridge"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

struct Handle {
    llama_model *model = nullptr;
    int threads = 4;
};

static bool g_backend = false;

// Converte jstring <-> std::string (UTF-8 padrao, com emoji) via String.getBytes / new String(bytes).
static std::string from_jstring(JNIEnv *env, jstring s) {
    jclass sc = env->FindClass("java/lang/String");
    jmethodID gb = env->GetMethodID(sc, "getBytes", "(Ljava/lang/String;)[B");
    jstring cs = env->NewStringUTF("UTF-8");
    jbyteArray arr = (jbyteArray) env->CallObjectMethod(s, gb, cs);
    jsize n = env->GetArrayLength(arr);
    std::string out(n, '\0');
    env->GetByteArrayRegion(arr, 0, n, (jbyte *) &out[0]);
    env->DeleteLocalRef(arr); env->DeleteLocalRef(cs); env->DeleteLocalRef(sc);
    return out;
}

static jstring to_jstring(JNIEnv *env, const std::string &s) {
    jclass sc = env->FindClass("java/lang/String");
    jmethodID ctor = env->GetMethodID(sc, "<init>", "([BLjava/lang/String;)V");
    jbyteArray arr = env->NewByteArray((jsize) s.size());
    env->SetByteArrayRegion(arr, 0, (jsize) s.size(), (const jbyte *) s.data());
    jstring cs = env->NewStringUTF("UTF-8");
    jstring r = (jstring) env->NewObject(sc, ctor, arr, cs);
    env->DeleteLocalRef(arr); env->DeleteLocalRef(cs); env->DeleteLocalRef(sc);
    return r;
}

// Tamanho do maior prefixo que termina em fronteira de caractere UTF-8.
static size_t safe_len(const std::string &s) {
    size_t n = s.size();
    size_t i = n;
    int back = 0;
    while (i > 0 && back < 4) {
        unsigned char c = (unsigned char) s[i - 1];
        if ((c & 0xC0) == 0x80) { i--; back++; continue; }
        size_t need = (c >= 0xF0) ? 4 : (c >= 0xE0) ? 3 : (c >= 0xC0) ? 2 : 1;
        size_t have = n - (i - 1);
        return have >= need ? n : (i - 1);
    }
    return n;
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_user_iacelular_QwenEngine_nativeLoadModel(JNIEnv *env, jobject, jstring jpath, jint nThreads) {
    if (!g_backend) { llama_backend_init(); g_backend = true; }
    std::string path = from_jstring(env, jpath);
    llama_model_params mp = llama_model_default_params();
    mp.n_gpu_layers = 0;
    mp.use_mmap = true;
    llama_model *m = llama_model_load_from_file(path.c_str(), mp);
    if (!m) { LOGE("falha ao carregar %s", path.c_str()); return 0; }
    Handle *h = new Handle();
    h->model = m;
    h->threads = nThreads > 0 ? nThreads : 4;
    LOGI("modelo carregado");
    return (jlong) h;
}

extern "C" JNIEXPORT void JNICALL
Java_com_user_iacelular_QwenEngine_nativeFreeModel(JNIEnv *, jobject, jlong handle) {
    Handle *h = (Handle *) handle;
    if (!h) return;
    if (h->model) llama_model_free(h->model);
    delete h;
}

extern "C" JNIEXPORT void JNICALL
Java_com_user_iacelular_QwenEngine_nativeGenerate(JNIEnv *env, jobject, jlong handle, jstring jprompt,
                                                  jint maxTokens, jobject cb) {
    Handle *h = (Handle *) handle;
    if (!h || !h->model) return;
    std::string prompt = from_jstring(env, jprompt);
    const llama_vocab *vocab = llama_model_get_vocab(h->model);

    const int n_ctx = 2048;
    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = n_ctx;
    cp.n_batch = 512;
    cp.n_threads = h->threads;
    cp.n_threads_batch = h->threads;
    llama_context *ctx = llama_init_from_model(h->model, cp);
    if (!ctx) { LOGE("falha ao criar contexto"); return; }

    int n = -llama_tokenize(vocab, prompt.c_str(), (int32_t) prompt.size(), nullptr, 0, true, true);
    if (n <= 0) { llama_free(ctx); return; }
    std::vector<llama_token> toks(n);
    if (llama_tokenize(vocab, prompt.c_str(), (int32_t) prompt.size(), toks.data(), (int32_t) toks.size(), true, true) < 0) {
        llama_free(ctx); return;
    }
    int room = n_ctx - 16;
    if ((int) toks.size() > room) toks.erase(toks.begin(), toks.begin() + ((int) toks.size() - room));
    int maxGen = maxTokens;
    if ((int) toks.size() + maxGen > n_ctx) maxGen = n_ctx - (int) toks.size();

    llama_sampler *smpl = llama_sampler_chain_init(llama_sampler_chain_default_params());
    llama_sampler_chain_add(smpl, llama_sampler_init_top_k(40));
    llama_sampler_chain_add(smpl, llama_sampler_init_top_p(0.9f, 1));
    llama_sampler_chain_add(smpl, llama_sampler_init_temp(0.7f));
    llama_sampler_chain_add(smpl, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));

    jclass cbc = env->GetObjectClass(cb);
    jmethodID onToken = env->GetMethodID(cbc, "onToken", "(Ljava/lang/String;)Z");

    // prefill em blocos
    bool ok = true;
    for (size_t i = 0; i < toks.size() && ok; i += cp.n_batch) {
        int cnt = (int) std::min<size_t>(cp.n_batch, toks.size() - i);
        llama_batch b = llama_batch_get_one(toks.data() + i, cnt);
        if (llama_decode(ctx, b) != 0) { LOGE("decode falhou no prefill"); ok = false; }
    }

    std::string pending;
    for (int i = 0; i < maxGen && ok; i++) {
        llama_token tok = llama_sampler_sample(smpl, ctx, -1);
        if (llama_vocab_is_eog(vocab, tok)) break;
        char buf[256];
        int len = llama_token_to_piece(vocab, tok, buf, sizeof(buf), 0, true);
        if (len > 0) pending.append(buf, len);
        size_t sl = safe_len(pending);
        if (sl > 0) {
            jstring js = to_jstring(env, pending.substr(0, sl));
            jboolean go = env->CallBooleanMethod(cb, onToken, js);
            env->DeleteLocalRef(js);
            pending.erase(0, sl);
            if (env->ExceptionCheck()) { env->ExceptionClear(); break; }
            if (!go) break;
        }
        llama_batch b = llama_batch_get_one(&tok, 1);
        if (llama_decode(ctx, b) != 0) break;
    }

    llama_sampler_free(smpl);
    llama_free(ctx);
}
