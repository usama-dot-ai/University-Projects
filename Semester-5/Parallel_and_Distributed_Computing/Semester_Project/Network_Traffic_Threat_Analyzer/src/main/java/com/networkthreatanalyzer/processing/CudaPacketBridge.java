package com.networkthreatanalyzer.processing;

/**
 * JNI Bridge connecting Java 21 to native CUDA GPU processing
 * when libpacket_cuda.so / packet_cuda.dll is available on an NVIDIA GPU host.
 */
public class CudaPacketBridge {

    public static final int PACKET_FIELDS = 7;
    public static final int RESULT_FIELDS = 3;

    private static final boolean LIBRARY_LOADED;
    private static final String LOAD_ERROR;

    static {
        boolean loaded = false;
        String err = null;
        try {
            System.loadLibrary("packet_cuda");
            loaded = true;
        } catch (UnsatisfiedLinkError e) {
            err = e.getMessage();
        }
        LIBRARY_LOADED = loaded;
        LOAD_ERROR = err;
    }

    public static boolean isGpuLibraryLoaded() {
        return LIBRARY_LOADED;
    }

    public static String getLoadError() {
        return LOAD_ERROR;
    }

    public static native String getGpuDeviceName();
    public static native int[] analyzePacketsOnGpu(int[] packedPackets, int packetCount);
}