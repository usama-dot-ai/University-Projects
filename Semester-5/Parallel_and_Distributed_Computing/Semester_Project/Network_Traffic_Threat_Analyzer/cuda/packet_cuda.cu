#include <jni.h>
#include <cuda_runtime.h>
#include <new>
#include <vector>

namespace {
constexpr int packetFields = 7;
constexpr int resultFields = 3;

__global__ void classify(const jint* packets, jint* results, int count) {
    unsigned int index = blockIdx.x * blockDim.x + threadIdx.x;
    if (index >= static_cast<unsigned int>(count)) return;

    const jint* packet = packets + index * packetFields;
    jint* result = results + index * resultFields;
    const int port = packet[2];
    const int flags = packet[5];

    // These predicates and bit values mirror PacketCodec.evaluateEncodedPacket.
    int mask = 0;
    if (port == 23 || port == 445 || port == 3389 || port == 4444) mask |= 1;
    if (packet[4] > 1500) mask |= 2;
    if (static_cast<unsigned int>(packet[1]) == 0xcb007142u) mask |= 4;
    if ((flags != -1 && (flags & 3) == 3) || packet[6] == 2) mask |= 8;

    result[0] = packet[0];
    result[1] = mask != 0;
    result[2] = mask;
}

struct DeviceBuffer {
    jint* data = nullptr;
    ~DeviceBuffer() { if (data != nullptr) cudaFree(data); }
};

void raise(JNIEnv* env, const char* type, const char* message) {
    jclass exception = env->FindClass(type);
    if (exception != nullptr) env->ThrowNew(exception, message);
}

bool check(JNIEnv* env, cudaError_t status) {
    if (status == cudaSuccess) return true;
    raise(env, "java/lang/IllegalStateException", cudaGetErrorString(status));
    return false;
}
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_networkthreatanalyzer_processing_CudaPacketBridge_getGpuDeviceName(JNIEnv* env, jclass) {
    int device = 0;
    cudaDeviceProp properties{};
    if (!check(env, cudaGetDevice(&device))
            || !check(env, cudaGetDeviceProperties(&properties, device))) return nullptr;
    return env->NewStringUTF(properties.name);
}

extern "C" JNIEXPORT jintArray JNICALL
Java_com_networkthreatanalyzer_processing_CudaPacketBridge_analyzePacketsOnGpu(
        JNIEnv* env, jclass, jintArray packed, jint count) {
    if (packed == nullptr || count < 0 || count > env->GetArrayLength(packed) / packetFields) {
        raise(env, "java/lang/IllegalArgumentException", "Invalid packed packet count");
        return nullptr;
    }
    const int inputLength = count * packetFields;
    const int outputLength = count * resultFields;
    jintArray output = env->NewIntArray(outputLength);
    if (output == nullptr || count == 0) return output;

    try {
        std::vector<jint> hostInput(inputLength);
        std::vector<jint> hostOutput(outputLength);
        env->GetIntArrayRegion(packed, 0, inputLength, hostInput.data());
        if (env->ExceptionCheck()) return nullptr;

        DeviceBuffer deviceInput;
        DeviceBuffer deviceOutput;
        const size_t inputBytes = hostInput.size() * sizeof(jint);
        const size_t outputBytes = hostOutput.size() * sizeof(jint);
        if (!check(env, cudaMalloc(reinterpret_cast<void**>(&deviceInput.data), inputBytes))
                || !check(env, cudaMalloc(reinterpret_cast<void**>(&deviceOutput.data), outputBytes))
                || !check(env, cudaMemcpy(deviceInput.data, hostInput.data(),
                                          inputBytes, cudaMemcpyHostToDevice))) return nullptr;

        constexpr int threadsPerBlock = 256;
        int blocks = (count + threadsPerBlock - 1) / threadsPerBlock;
        classify<<<blocks, threadsPerBlock>>>(deviceInput.data, deviceOutput.data, count);
        if (!check(env, cudaGetLastError())
                || !check(env, cudaMemcpy(hostOutput.data(), deviceOutput.data,
                                          outputBytes, cudaMemcpyDeviceToHost))) return nullptr;

        env->SetIntArrayRegion(output, 0, outputLength, hostOutput.data());
        return output;
    } catch (const std::bad_alloc&) {
        raise(env, "java/lang/OutOfMemoryError", "Could not allocate CUDA staging buffers");
        return nullptr;
    }
}

