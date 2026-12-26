package com.example.budgetapp.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * P2-7 日志原子写入器回归测试（纯 JVM，操作隔离临时目录）。
 */
public class AtomicLogFileWriterTest {

    @Test
    public void writeIfChanged_writesAtomicallyAndSkipsUnchangedContent() throws Exception {
        File dir = Files.createTempDirectory("booka_log_writer_test").toFile();
        try {
            File target = new File(dir, "app_logs.jsonl");
            AtomicLogFileWriter writer = new AtomicLogFileWriter();

            List<String> batch1 = Arrays.asList("{\"m\":\"line1\"}", "{\"m\":\"line2\"}");
            assertTrue(writer.writeIfChanged(target, batch1));
            assertTrue(target.exists());
            List<String> read1 = Files.readAllLines(target.toPath(), StandardCharsets.UTF_8);
            assertEquals(batch1, read1);

            long mtime1 = target.lastModified();
            assertFalse("Unchanged snapshot must skip disk rewrite", writer.writeIfChanged(target, new ArrayList<>(batch1)));
            assertEquals(mtime1, target.lastModified());
            assertFalse("Temp file must not remain after atomic move", new File(dir, "app_logs.jsonl.tmp").exists());

            List<String> batch2 = new ArrayList<>(batch1);
            batch2.add("{\"m\":\"line3-new\"}");
            assertTrue(writer.writeIfChanged(target, batch2));
            assertEquals(batch2, Files.readAllLines(target.toPath(), StandardCharsets.UTF_8));

            // 外部删除目标文件后，即便内容未变也应恢复写入
            assertTrue(target.delete());
            assertTrue(writer.writeIfChanged(target, batch2));
            assertEquals(batch2, Files.readAllLines(target.toPath(), StandardCharsets.UTF_8));

            // reset 后强制重写与清空写空快照
            writer.reset();
            assertTrue(writer.writeIfChanged(target, batch2));
            assertTrue(writer.writeIfChanged(target, java.util.Collections.emptyList()));
            assertEquals(0L, target.length());
        } finally {
            for (File f : dir.listFiles()) f.delete();
            dir.delete();
        }
    }
}
