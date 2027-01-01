package com.example.budgetapp.importbatch;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;

import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;

public class BankStatementPdfSuiteTest {

    /**
     * 合成账单样本目录：通过系统属性 {@code -Dtally.bank.pdf.suite.dir=...} 或
     * 环境变量 {@code TALLY_BANK_PDF_SUITE_DIR} 指定；未配置时使用占位相对路径，
     * 各样本会输出 {@code [MISSING]} 而不影响其他单测。
     */
    private static final String SUITE_DIR = resolveSuiteDir();

    private static String resolveSuiteDir() {
        String dir = System.getProperty("tally.bank.pdf.suite.dir");
        if (dir == null || dir.trim().isEmpty()) {
            dir = System.getenv("TALLY_BANK_PDF_SUITE_DIR");
        }
        if (dir == null || dir.trim().isEmpty()) {
            dir = "tools/pdf-corpus/suite";
        }
        return dir.trim();
    }

    private static final class Case {
        final String file;
        final int expectedCount;
        final String password;
        final String note;

        Case(String file, int expectedCount, String password, String note) {
            this.file = file;
            this.expectedCount = expectedCount;
            this.password = password;
            this.note = note;
        }
    }

    @Test
    public void runEntireSuiteReport() {
        List<Case> cases = Arrays.asList(
                new Case("01_cmb_debit_normal.pdf", 10, null, "招行标准10笔"),
                new Case("02_icbc_debit_multipage.pdf", 42, null, "工行42笔跨2页"),
                new Case("03_ccb_credit_card.pdf", 8, null, "建行信用卡8笔(CNY/USD)"),
                new Case("04_boc_debit_encrypted.pdf", 4, "123456", "中行加密4笔(正确密码)"),
                new Case("05_abc_debit_edge_cases.pdf", 5, null, "农行边界5笔"),
                new Case("06_wechat_pay_statement.pdf", 6, null, "微信支付6笔"),
                new Case("07_alipay_statement.pdf", 5, null, "支付宝横向5笔"),
                new Case("08_scanned_image_only.pdf", 0, null, "扫描件无文本层"),
                new Case("09_empty_period_statement.pdf", 0, null, "空账单0笔"),
                new Case("10_corrupted_truncated.pdf", -1, null, "损坏截断PDF")
        );

        System.out.println("========== Bank PDF Test Suite Report ==========");
        for (Case c : cases) {
            File f = new File(SUITE_DIR, c.file);
            if (!f.exists()) {
                System.out.println("[MISSING] " + c.file);
                continue;
            }
            try (PDDocument doc = (c.password != null && !c.password.isEmpty())
                    ? PDDocument.load(f, c.password)
                    : PDDocument.load(f)) {
                PDFTextStripper stripper = new PDFTextStripper();
                stripper.setSortByPosition(true);
                stripper.setLineSeparator("\n");
                String text = stripper.getText(doc);
                if (text == null || text.trim().length() < 20) {
                    System.out.printf("[SCANNED/EMPTY] %-32s | pages=%d | textLen=%d | %s%n",
                            c.file, doc.getNumberOfPages(), text == null ? 0 : text.trim().length(), c.note);
                    continue;
                }
                List<String> lines = Arrays.asList(text.split("\\r?\\n"));
                BankStatementPdfParser.ParseResult r = BankStatementPdfParser.parseLines(lines, c.file);
                String status = (r.transactions.size() == c.expectedCount) ? "PASS" : "DIFF";
                System.out.printf("[%s] %-32s | bank=%-6s | got=%2d / exp=%2d | skipped=%d | %s%n",
                        status, c.file, r.bankName, r.transactions.size(), c.expectedCount, r.skippedLines, c.note);
                if (!"PASS".equals(status) || c.file.startsWith("07_")) {
                    System.out.println("  --- sample lines for " + c.file + " ---");
                    for (int i = 0; i < Math.min(lines.size(), 12); i++) {
                        System.out.println("  [" + i + "] " + lines.get(i));
                    }
                }
            } catch (InvalidPasswordException e) {
                System.out.printf("[PASSWORD_ERROR] %-32s | %s%n", c.file, c.note);
            } catch (IOException e) {
                System.out.printf("[IO_ERROR/CORRUPT] %-32s | %s | %s%n", c.file, e.getClass().getSimpleName(), c.note);
            } catch (Throwable t) {
                System.out.printf("[THROWABLE] %-32s | %s: %s%n", c.file, t.getClass().getSimpleName(), t.getMessage());
            }
        }
        System.out.println("================================================");
    }

    @Test
    public void encryptedPdfEmptyAndWrongPasswordPaths() {
        File f = new File(SUITE_DIR, "04_boc_debit_encrypted.pdf");
        if (!f.exists()) {
            return;
        }
        // 1. 空密码 -> 必须触发 InvalidPasswordException（对应 Status.PASSWORD_REQUIRED）
        boolean emptyTriggered = false;
        try (PDDocument ignored = PDDocument.load(f)) {
            org.junit.Assert.fail("预期加密 PDF 在无密码时抛出 InvalidPasswordException");
        } catch (InvalidPasswordException e) {
            emptyTriggered = true;
        } catch (IOException e) {
            org.junit.Assert.fail("意外 IOException: " + e.getMessage());
        }
        org.junit.Assert.assertTrue(emptyTriggered);

        // 2. 错误密码 -> 必须触发 InvalidPasswordException（对应 Status.WRONG_PASSWORD）
        boolean wrongTriggered = false;
        try (PDDocument ignored = PDDocument.load(f, "000000")) {
            org.junit.Assert.fail("预期加密 PDF 在错误密码时抛出 InvalidPasswordException");
        } catch (InvalidPasswordException e) {
            wrongTriggered = true;
        } catch (IOException e) {
            org.junit.Assert.fail("意外 IOException: " + e.getMessage());
        }
        org.junit.Assert.assertTrue(wrongTriggered);
    }
}
