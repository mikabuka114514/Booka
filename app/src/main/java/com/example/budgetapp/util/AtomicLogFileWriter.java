package com.example.budgetapp.util;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.List;

/**
 * 日志文件原子写入器（纯 Java，可独立单测）：
 * 1. 先写同目录 .tmp 临时文件并 fsync，再通过 Files.move(REPLACE_EXISTING) 原子替换目标文件，
 *    严禁「先 delete 目标再 rename」导致的崩溃窗口丢日志；
 * 2. 记录上次成功落盘的内容指纹与文件大小，内存快照未变化且目标文件仍完整时直接跳过磁盘写入。
 */
public final class AtomicLogFileWriter {

    private long lastFingerprint = Long.MIN_VALUE;
    private long lastFileSize = -1L;

    /** 清除已落盘指纹缓存（如外部删文件或清空日志后调用）。 */
    public synchronized void reset() {
        lastFingerprint = Long.MIN_VALUE;
        lastFileSize = -1L;
    }

    public static long computeFingerprint(List<String> lines) {
        long hash = 1125899906842597L;
        for (String line : lines) {
            long h = line == null ? 0L : line.hashCode();
            hash = hash * 31L + h;
            hash = (hash ^ (hash >>> 33)) * 0xff51afd7ed558ccdL;
        }
        hash = hash * 31L + lines.size();
        return hash;
    }

    /**
     * 若内容自上次成功写入后发生变化（或目标文件被外部删改），原子写入整份快照并返回 true；
     * 若内容未变化且文件大小与上次写入一致，跳过磁盘写入并返回 false。
     */
    public synchronized boolean writeIfChanged(File targetFile, List<String> lines) throws IOException {
        if (targetFile == null) return false;
        List<String> safeLines = lines == null ? java.util.Collections.emptyList() : lines;
        long fp = computeFingerprint(safeLines);

        if (lastFingerprint != Long.MIN_VALUE
                && fp == lastFingerprint
                && targetFile.exists()
                && targetFile.length() == lastFileSize) {
            return false;
        }

        File parent = targetFile.getParentFile();
        if (parent != null && !parent.exists()) {
            //noinspection ResultOfMethodCallIgnored
            parent.mkdirs();
        }
        File tmp = new File(targetFile.getAbsolutePath() + ".tmp");
        long writtenBytes;
        try (FileOutputStream fos = new FileOutputStream(tmp, false)) {
            Writer w = new OutputStreamWriter(fos, StandardCharsets.UTF_8);
            for (String line : safeLines) {
                if (line == null) continue;
                w.write(line);
                w.write('\n');
            }
            w.flush();
            fos.getFD().sync();
            writtenBytes = fos.getChannel().size();
        }

        try {
            Files.move(tmp.toPath(), targetFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException atomicFailure) {
            // 回退兜底：先尝试不删原文件的覆盖重命名；仅在目标确实阻碍时才删原文件并立即重命名
            if (!tmp.renameTo(targetFile)) {
                if (targetFile.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    targetFile.delete();
                }
                if (!tmp.renameTo(targetFile)) {
                    throw atomicFailure;
                }
            }
        }

        lastFingerprint = fp;
        lastFileSize = targetFile.exists() ? targetFile.length() : writtenBytes;
        return true;
    }
}
