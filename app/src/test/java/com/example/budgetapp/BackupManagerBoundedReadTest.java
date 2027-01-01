package com.example.budgetapp;

import org.junit.Test;

import java.io.IOException;
import java.io.StringReader;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * {@link BackupManager#readBoundedText} 边界与异常类型单测。
 */
public class BackupManagerBoundedReadTest {

    @Test
    public void readBoundedText_readsWithinLimitWithoutClosingReader() throws IOException {
        AtomicBoolean closed = new AtomicBoolean(false);
        StringReader reader = new StringReader("hello-booka") {
            @Override
            public void close() {
                closed.set(true);
                super.close();
            }
        };

        String text = BackupManager.readBoundedText(reader, "测试文件 ", 64);

        assertEquals("hello-booka", text);
        assertFalse("调用方负责关闭底层流，readBoundedText 不应提前关闭", closed.get());
    }

    @Test
    public void readBoundedText_throwsDedicatedExceptionWhenOverLimit() {
        StringReader reader = new StringReader("0123456789abcdef");
        try {
            BackupManager.readBoundedText(reader, "测试备份 ", 8);
            fail("预期抛出 BackupTooLargeException");
        } catch (IOException e) {
            assertTrue(BackupManager.isBackupTooLarge(e));
            assertTrue(e instanceof BackupManager.BackupTooLargeException);
        }
    }

    @Test
    public void isBackupTooLarge_rejectsGenericIoExceptionWithSimilarMessage() {
        assertFalse(BackupManager.isBackupTooLarge(new IOException("已超过安全上限")));
        assertFalse(BackupManager.isBackupTooLarge(null));
    }
}
