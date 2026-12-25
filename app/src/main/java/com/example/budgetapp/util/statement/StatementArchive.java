package com.example.budgetapp.util.statement;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * 微信 / 支付宝官方账单压缩包（.zip）解包。
 *
 * <p>两家「账单流水文件 / 流水证明」下载下来的都是一层 ZIP，里面才是 CSV，
 * 且默认用 ZIP 传统加密（ZipCrypto）加密码保护：</p>
 * <ul>
 *   <li>微信：`微信支付账单流水文件(20260101-20260131)-xxx.zip`，解压密码见微信支付下发的消息；</li>
 *   <li>支付宝：流水证明 ZIP，解压密码见申请时填写的邮箱。</li>
 * </ul>
 *
 * <p>xlsx 也是 ZIP，不能用同一套逻辑当压缩包处理；调用方需先用 {@link #looksLikeXlsx(byte[])} 排除。</p>
 */
public final class StatementArchive {

    /** 文件是加密压缩包，需要用户输入解压密码。 */
    public static class PasswordRequiredException extends IOException {
        public PasswordRequiredException(String message) {
            super(message);
        }
    }

    /** 解压密码错误。 */
    public static class WrongPasswordException extends IOException {
        public WrongPasswordException(String message) {
            super(message);
        }
    }

    private static final int EOCD_SIG = 0x06054b50;
    private static final int CEN_SIG = 0x02014b50;
    private static final int LOC_SIG = 0x04034b50;

    private static final long[] CRC_TABLE = new long[256];

    static {
        for (int i = 0; i < 256; i++) {
            long c = i;
            for (int k = 0; k < 8; k++) {
                c = (c & 1) != 0 ? (0xEDB88320L ^ (c >>> 1)) : (c >>> 1);
            }
            CRC_TABLE[i] = c & 0xFFFFFFFFL;
        }
    }

    private StatementArchive() {
    }

    /** 是否为 ZIP 容器（含空压缩包）。 */
    public static boolean isZip(byte[] data) {
        if (data == null || data.length < 4) return false;
        int sig = readInt(data, 0);
        return sig == LOC_SIG || sig == EOCD_SIG;
    }

    /** ZIP 是否其实是 xlsx（Excel 工作簿），这类文件交给 POI 解析。 */
    public static boolean looksLikeXlsx(byte[] data) {
        if (!isZip(data)) return false;
        for (Entry e : readCentralDirectory(data)) {
            String n = e.name == null ? "" : e.name;
            if (n.startsWith("xl/") || n.equals("[Content_Types].xml")) return true;
        }
        return false;
    }

    /**
     * 从官方账单压缩包里取出 CSV 明文字节。
     *
     * @param password 解压密码，未加密压缩包可传 null
     * @throws PasswordRequiredException 加密但未提供密码
     * @throws WrongPasswordException    密码错误 / 文件损坏
     */
    public static byte[] extractCsv(byte[] data, String password) throws IOException {
        if (!isZip(data)) throw new IOException("不是 ZIP 压缩包");
        List<Entry> entries = readCentralDirectory(data);
        if (entries.isEmpty()) throw new IOException("压缩包为空或已损坏");

        Entry target = null;
        for (Entry e : entries) {
            if (e.isDirectory()) continue;
            if (e.name != null && e.name.toLowerCase(java.util.Locale.ROOT).endsWith(".csv")) {
                target = e;
                break;
            }
        }
        if (target == null) throw new IOException("压缩包里没有 CSV 账单文件");

        if (target.isAes()) {
            throw new IOException("暂不支持 AES 加密的压缩包，请解压后选择 CSV 文件导入");
        }
        if (target.encrypted && (password == null || password.isEmpty())) {
            throw new PasswordRequiredException("账单压缩包已加密，请输入解压密码");
        }
        byte[] payload = readEntryData(data, target, target.encrypted ? password : null);
        return payload;
    }

    // ------------------------------------------------------------------ zip 结构

    private static final class Entry {
        String name = "";
        int method;
        int flags;
        long crc;
        long compressedSize;
        long size;
        long localOffset;

        boolean encrypted;

        boolean isDirectory() {
            return name != null && name.endsWith("/");
        }

        /** WinZip AES（method 99）需要专门实现，官方账单不会用到。 */
        boolean isAes() {
            return method == 99;
        }
    }

    private static List<Entry> readCentralDirectory(byte[] data) {
        List<Entry> out = new ArrayList<>();
        if (data == null || data.length < 22) return out;
        int eocd = -1;
        // EOCD 最长 22 + 65535 注释，从尾部往回找
        int start = Math.max(0, data.length - 22 - 0xFFFF);
        for (int i = data.length - 22; i >= start; i--) {
            if (readInt(data, i) == EOCD_SIG) {
                eocd = i;
                break;
            }
        }
        if (eocd < 0) return out;
        int count = readShort(data, eocd + 10);
        int cdOffset = readInt(data, eocd + 16);
        if (cdOffset < 0 || cdOffset >= data.length) return out;
        int p = cdOffset;
        for (int i = 0; i < count && p >= 0 && p + 46 <= data.length; i++) {
            if (readInt(data, p) != CEN_SIG) break;
            Entry e = new Entry();
            e.flags = readShort(data, p + 8);
            e.method = readShort(data, p + 10);
            e.crc = readInt(data, p + 16) & 0xFFFFFFFFL;
            e.compressedSize = readInt(data, p + 20) & 0xFFFFFFFFL;
            e.size = readInt(data, p + 24) & 0xFFFFFFFFL;
            int nameLen = readShort(data, p + 28);
            int extraLen = readShort(data, p + 30);
            int commentLen = readShort(data, p + 32);
            e.localOffset = readInt(data, p + 42) & 0xFFFFFFFFL;
            e.encrypted = (e.flags & 0x1) != 0;
            if (p + 46 + nameLen <= data.length) {
                e.name = new String(data, p + 46, nameLen, StandardCharsets.UTF_8);
            }
            out.add(e);
            p += 46 + nameLen + extraLen + commentLen;
        }
        return out;
    }

    private static final int MAX_ENTRY_UNCOMPRESSED_BYTES = 64 * 1024 * 1024;
    private static final int MAX_INITIAL_BUFFER_BYTES = 1024 * 1024;

    private static byte[] readEntryData(byte[] data, Entry entry, String password) throws IOException {
        if (entry.localOffset < 0 || entry.localOffset >= data.length) {
            throw new IOException("压缩包局部文件头偏移无效");
        }
        int p = (int) entry.localOffset;
        if (p + 30 > data.length || readInt(data, p) != LOC_SIG) {
            throw new IOException("压缩包局部文件头损坏");
        }
        int flags = readShort(data, p + 6);
        int method = readShort(data, p + 8);
        int modTime = readShort(data, p + 10);
        int nameLen = readShort(data, p + 26);
        int extraLen = readShort(data, p + 28);
        long dataStartLong = (long) p + 30L + nameLen + extraLen;
        if (dataStartLong < 0 || dataStartLong > data.length) {
            throw new IOException("压缩包数据区偏移无效");
        }
        int dataStart = (int) dataStartLong;
        long compSize = entry.compressedSize;
        if (compSize <= 0) compSize = readInt(data, p + 18) & 0xFFFFFFFFL;
        if (compSize <= 0 || dataStart + compSize > data.length) {
            // 有些导出工具把大小写在 data descriptor 里，退回「到下一个文件头」
            compSize = data.length - dataStart;
        }
        int len = (int) Math.min(compSize, data.length - dataStart);
        if (len < 0) {
            throw new IOException("压缩包数据长度无效");
        }
        byte[] raw = new byte[len];
        System.arraycopy(data, dataStart, raw, 0, len);

        byte[] payload;
        if ((flags & 0x1) != 0) {
            if (password == null || password.isEmpty()) {
                throw new PasswordRequiredException("账单压缩包已加密，请输入解压密码");
            }
            payload = decryptZipCrypto(raw, password, entry, modTime);
        } else {
            payload = raw;
        }

        if (method == 8) {
            return inflate(payload, entry.size);
        }
        if (method == 0) {
            if (payload.length > MAX_ENTRY_UNCOMPRESSED_BYTES) {
                throw new IOException("压缩包内容超出安全上限");
            }
            return payload;
        }
        throw new IOException("不支持的压缩方式：" + method);
    }

    private static byte[] inflate(byte[] deflated, long expectedSize) throws IOException {
        Inflater inflater = new Inflater(true);
        try {
            inflater.setInput(deflated);
            int initCap = expectedSize > 0
                    ? (int) Math.min(expectedSize, MAX_INITIAL_BUFFER_BYTES)
                    : (int) Math.min(Math.max(64L, deflated.length * 4L), MAX_INITIAL_BUFFER_BYTES);
            ByteArrayOutputStream out = new ByteArrayOutputStream(initCap);
            byte[] buf = new byte[16 * 1024];
            long total = 0L;
            while (!inflater.finished()) {
                int n = inflater.inflate(buf);
                if (n == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) break;
                }
                total += n;
                if (total > MAX_ENTRY_UNCOMPRESSED_BYTES) {
                    throw new IOException("账单压缩包解压体积超出安全上限");
                }
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        } catch (DataFormatException e) {
            throw new IOException("账单压缩包解压失败，请确认密码是否正确", e);
        } finally {
            inflater.end();
        }
    }

    // ------------------------------------------------------------------ ZipCrypto

    private static final class Keys {
        long k0 = 0x12345678L;
        long k1 = 0x23456789L;
        long k2 = 0x34567890L;

        Keys(String password) {
            byte[] pwd = password.getBytes(StandardCharsets.UTF_8);
            for (byte b : pwd) {
                update(b & 0xFF);
            }
        }

        void update(int c) {
            k0 = ((k0 >>> 8) ^ CRC_TABLE[(int) ((k0 ^ c) & 0xFF)]) & 0xFFFFFFFFL;
            k1 = (k1 + (k0 & 0xFF)) & 0xFFFFFFFFL;
            k1 = (k1 * 134775813L + 1) & 0xFFFFFFFFL;
            long hi = (k1 >>> 24) & 0xFF;
            k2 = ((k2 >>> 8) ^ CRC_TABLE[(int) ((k2 ^ hi) & 0xFF)]) & 0xFFFFFFFFL;
        }

        int decryptByte() {
            long temp = (k2 | 2) & 0xFFFF;
            return (int) (((temp * (temp ^ 1)) >>> 8) & 0xFF);
        }
    }

    private static byte[] decryptZipCrypto(byte[] raw, String password, Entry entry, int modTime) throws IOException {
        if (raw.length < 12) throw new WrongPasswordException("解压密码不正确");
        Keys keys = new Keys(password);
        byte[] check = new byte[12];
        for (int i = 0; i < 12; i++) {
            int c = (raw[i] ^ keys.decryptByte()) & 0xFF;
            check[i] = (byte) c;
            keys.update(c);
        }
        // 校验字节：未设置 data descriptor 时是 CRC 高字节，否则是 DOS 时间高字节
        int expected = (entry.flags & 0x8) != 0
                ? ((modTime >>> 8) & 0xFF)
                : (int) ((entry.crc >>> 24) & 0xFF);
        if ((check[11] & 0xFF) != expected) {
            throw new WrongPasswordException("解压密码不正确");
        }
        byte[] out = new byte[raw.length - 12];
        for (int i = 0; i < out.length; i++) {
            int c = (raw[i + 12] ^ keys.decryptByte()) & 0xFF;
            out[i] = (byte) c;
            keys.update(c);
        }
        return out;
    }

    // ------------------------------------------------------------------ 小端读取

    private static int readShort(byte[] b, int off) {
        if (off + 2 > b.length) return 0;
        return (b[off] & 0xFF) | ((b[off + 1] & 0xFF) << 8);
    }

    private static int readInt(byte[] b, int off) {
        if (off + 4 > b.length) return 0;
        return (b[off] & 0xFF) | ((b[off + 1] & 0xFF) << 8)
                | ((b[off + 2] & 0xFF) << 16) | ((b[off + 3] & 0xFF) << 24);
    }
}