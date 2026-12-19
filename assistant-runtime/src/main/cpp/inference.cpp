#include "llama.h"
#include <jni.h>
#include <algorithm>
#include <cstdio>
#include <memory>
#include <mutex>
#include <stdexcept>
#include <string>
#include <vector>

namespace {
std::string bytes(JNIEnv *env, jbyteArray array) {
    std::string value(env->GetArrayLength(array), '\0');
    env->GetByteArrayRegion(array, 0, value.size(), reinterpret_cast<jbyte *>(value.data()));
    return value;
}

using Model = std::unique_ptr<llama_model, decltype(&llama_model_free)>;
using Context = std::unique_ptr<llama_context, decltype(&llama_free)>;
using Sampler = std::unique_ptr<llama_sampler, decltype(&llama_sampler_free)>;

// Java serializes inference. Keep weights mapped between turns and free the KV cache each turn.
std::mutex inference_mutex;
Model model(nullptr, llama_model_free);

struct Cancellation {
    JNIEnv *env;
    jobject flag;
    jmethodID get;
    void check() const {
        if (env->CallBooleanMethod(flag, get)) throw std::runtime_error("Verarbeitung abgebrochen.");
    }
};

std::string generate(const std::string &path, const std::string &prompt, const std::string &grammar,
                     const Cancellation &cancel) {
    std::lock_guard<std::mutex> lock(inference_mutex);
    cancel.check();
    if (!model) {
        static std::once_flag init;
        std::call_once(init, llama_backend_init);
        auto params = llama_model_default_params();
        params.n_gpu_layers = 0;
        model.reset(llama_model_load_from_file(path.c_str(), params));
        if (!model) throw std::runtime_error("Das mitgelieferte Modell konnte nicht geladen werden.");
    }
    const auto *vocab = llama_model_get_vocab(model.get());
    constexpr int context_size = 4096;
    constexpr int output_limit = 896;
    std::vector<llama_token> tokens(context_size);
    int count = llama_tokenize(vocab, prompt.data(), prompt.size(), tokens.data(), tokens.size(), false, true);
    if (count <= 0 || count + output_limit > context_size)
        throw std::runtime_error("Die Anfrage ist zu lang. Bitte formuliere sie kürzer.");
    auto params = llama_context_default_params();
    params.n_ctx = context_size;
    params.n_batch = 256;
    params.n_threads = 4;
    params.n_threads_batch = 4;
    Context context(llama_init_from_model(model.get(), params), llama_free);
    if (!context) throw std::runtime_error("Zu wenig Speicher für den lokalen Assistenten.");
    Sampler sampler(llama_sampler_chain_init(llama_sampler_chain_default_params()), llama_sampler_free);
    auto *constraint = llama_sampler_init_grammar(vocab, grammar.c_str(), "root");
    if (!constraint) throw std::runtime_error("Das Antwortformat konnte nicht vorbereitet werden.");
    llama_sampler_chain_add(sampler.get(), constraint);
    llama_sampler_chain_add(sampler.get(), llama_sampler_init_greedy());
    for (int offset = 0; offset < count; offset += params.n_batch) {
        cancel.check();
        int length = std::min(count - offset, static_cast<int>(params.n_batch));
        if (llama_decode(context.get(), llama_batch_get_one(tokens.data() + offset, length)))
            throw std::runtime_error("Der lokale Assistent konnte die Frage nicht lesen.");
    }
    std::string output;
    for (int i = 0; i < output_limit; ++i) {
        cancel.check();
        llama_token token = llama_sampler_sample(sampler.get(), context.get(), -1);
        if (llama_vocab_is_eog(vocab, token)) return output;
        char chunk[256];
        int size = llama_token_to_piece(vocab, token, chunk, sizeof(chunk), 0, false);
        if (size < 0) {
            std::vector<char> larger(-size);
            size = llama_token_to_piece(vocab, token, larger.data(), larger.size(), 0, false);
            if (size < 0) throw std::runtime_error("Ein Antwortzeichen konnte nicht gelesen werden.");
            output.append(larger.data(), size);
        } else {
            output.append(chunk, size);
        }
        if (llama_decode(context.get(), llama_batch_get_one(&token, 1)))
            throw std::runtime_error("Der lokale Assistent konnte die Antwort nicht abschließen.");
    }
    throw std::runtime_error("Die Antwort war zu lang. Bitte grenze die Frage ein.");
}
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_de_thonktank_autosecretary_agent_NativeInference_generate(
        JNIEnv *env, jclass, jbyteArray path, jbyteArray prompt, jbyteArray grammar, jobject flag) {
    try {
        auto get = env->GetMethodID(env->GetObjectClass(flag), "get", "()Z");
        if (!get) return nullptr;
        auto output = generate(bytes(env, path), bytes(env, prompt), bytes(env, grammar), {env, flag, get});
        auto result = env->NewByteArray(output.size());
        if (result) env->SetByteArrayRegion(result, 0, output.size(),
                reinterpret_cast<const jbyte *>(output.data()));
        return result;
    } catch (const std::exception &error) {
        env->ThrowNew(env->FindClass("java/lang/IllegalStateException"), error.what());
        return nullptr;
    }
}
