package com.example.budgetapp.hyperai;

/**
 * Tally 主进程与 com.xiaomi.aicr 进程内桥接 Binder 之间的私有通信协议。
 *
 * <p>请求/响应均通过 {@code IBinder.transact} 的 Parcel 直接读写，不依赖系统
 * AIDL 描述符，避免随 HyperOS 版本变化而失配。</p>
 */
public final class HyperAiProtocol {
    public static final String DESCRIPTOR = "com.example.budgetapp.hyperai.IBridge";

    /** 探活：返回状态字符串 */
    public static final int TRANSACT_PING = 1;
    /** 兼容旧版 OCR：请求 int width + int height + byte[] jpeg；响应 String(JSON) */
    public static final int TRANSACT_OCR = 2;
    /** 诊断：返回已捕获服务的方法签名转储 */
    public static final int TRANSACT_DIAG = 3;
    /** 无损 OCR：请求 int origW + int origH + Bitmap(ARGB_8888, <=1920)；响应 String(JSON) */
    public static final int TRANSACT_OCR_BITMAP = 4;

    private HyperAiProtocol() {
    }
}
