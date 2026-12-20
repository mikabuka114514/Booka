package com.example.budgetapp.importbatch;

import com.example.budgetapp.database.Transaction;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.Assume;
import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 对外部公开 PDF 样本做只读探针：用与 parsePdf 相同的 Apache PDFBox 2.0.27 文本抽取参数，
 * 再把文本交给纯解析层 parseLines，并将逐文件结果写成 JSON，便于统计与人工核对。
 *
 * <p>仅在环境变量 TALLY_PDF_CORPUS_DIR 指向样本目录时运行，默认单测自动跳过。
 * TALLY_PDF_CORPUS_OUT 指定 JSON 报告路径；TALLY_PDF_CORPUS_TEXT_DIR 指定抽取文本输出目录。</p>
 */
public class BankStatementPdfCorpusProbeTest {

    @Test
    public void probeExternalCorpus() throws Exception {
        String corpusDir = System.getenv("TALLY_PDF_CORPUS_DIR");
        Assume.assumeTrue("TALLY_PDF_CORPUS_DIR 未设置，跳过外部样本探针",
                corpusDir != null && !corpusDir.trim().isEmpty());
        Path root = Paths.get(corpusDir).toAbsolutePath().normalize();
        String outPath = System.getenv("TALLY_PDF_CORPUS_OUT");
        Path reportPath = (outPath == null || outPath.trim().isEmpty()
                ? root.resolveSibling("corpus-probe-report.json")
                : Paths.get(outPath)).toAbsolutePath().normalize();
        String textDirValue = System.getenv("TALLY_PDF_CORPUS_TEXT_DIR");
        Path textDir = textDirValue == null || textDirValue.trim().isEmpty()
                ? null : Paths.get(textDirValue).toAbsolutePath().normalize();

        List<Path> pdfFiles;
        try (Stream<Path> stream = Files.walk(root)) {
            pdfFiles = stream.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".pdf"))
                    .sorted()
                    .collect(Collectors.toList());
        }
        if (reportPath.getParent() != null) {
            Files.createDirectories(reportPath.getParent());
        }
        if (textDir != null) {
            Files.createDirectories(textDir);
        }

        List<String> entries = new ArrayList<>();
        for (Path pdf : pdfFiles) {
            String relative = root.relativize(pdf).toString().replace('\\', '/');
            entries.add(probeOne(pdf, relative, textDir));
        }
        String json = "[\n" + String.join(",\n", entries) + "\n]\n";
        Files.write(reportPath, json.getBytes(StandardCharsets.UTF_8));
        System.out.println("PDF_CORPUS_PROBE files=" + pdfFiles.size() + " report=" + reportPath);
    }

    private static String probeOne(Path pdf, String relative, Path textDir) {
        Fields f = new Fields();
        f.put("file", relative);
        f.put("bytes", String.valueOf(sizeOf(pdf)));

        String extractedText = null;
        String alternateText = null;
        try (PDDocument document = PDDocument.load(pdf.toFile())) {
            f.put("pages", String.valueOf(document.getNumberOfPages()));
            f.put("encrypted", String.valueOf(document.isEncrypted()));
            if (document.getNumberOfPages() <= 0) {
                f.put("status", "SCANNED_OR_EMPTY");
                f.put("transactionCount", "0");
                return f.toJson();
            }
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            stripper.setLineSeparator("\n");
            extractedText = stripper.getText(document);

            // 对照：部分生成器的内容流顺序与视觉排序不同；只记录结果，不改当前 parsePdf 行为。
            PDFTextStripper alternate = new PDFTextStripper();
            alternate.setSortByPosition(false);
            alternate.setLineSeparator("\n");
            alternateText = alternate.getText(document);
        } catch (InvalidPasswordException e) {
            f.put("status", "PASSWORD_REQUIRED");
            f.put("error", e.getClass().getSimpleName() + ": " + e.getMessage());
            return f.toJson();
        } catch (IOException e) {
            f.put("status", "ERROR");
            f.put("error", e.getClass().getSimpleName() + ": " + e.getMessage());
            return f.toJson();
        } catch (Throwable t) {
            f.put("status", "ERROR");
            f.put("error", t.getClass().getSimpleName() + ": " + t.getMessage());
            return f.toJson();
        }

        int textChars = extractedText == null ? 0 : extractedText.trim().length();
        f.put("textChars", String.valueOf(textChars));
        int altChars = alternateText == null ? 0 : alternateText.trim().length();
        f.put("alternateTextChars", String.valueOf(altChars));
        if (alternateText != null && textDir != null) {
            try {
                Path altDest = textDir.resolve(relative.replace("/", "__") + ".unsorted.txt");
                Files.createDirectories(altDest.getParent());
                Files.write(altDest, alternateText.getBytes(StandardCharsets.UTF_8));
            } catch (IOException ignored) {
            }
        }
        String mainText = extractedText;
        boolean usedAlternateAsMain = false;
        if (extractedText == null || textChars < 20) {
            if (alternateText != null && alternateText.trim().length() > textChars) {
                mainText = alternateText;
                usedAlternateAsMain = true;
            } else {
                f.put("status", "SCANNED_OR_EMPTY");
                f.put("transactionCount", "0");
                return f.toJson();
            }
        }
        List<String> lines = Arrays.asList(mainText.split("\\r?\\n"));
        f.put("textLines", String.valueOf(lines.size()));
        if (textDir != null) {
            try {
                Path dest = textDir.resolve(relative.replace("/", "__") + ".txt");
                Files.createDirectories(dest.getParent());
                Files.write(dest, mainText.getBytes(StandardCharsets.UTF_8));
                f.put("textFile", dest.toString());
            } catch (IOException ignored) {
            }
        }

        String fileName = pdf.getFileName().toString();
        BankStatementPdfParser.ParseResult sortedResult = BankStatementPdfParser.parseLines(lines, fileName);
        BankStatementPdfParser.ParseResult effective = sortedResult;
        BankStatementPdfParser.ParseResult alternateResult = null;
        if (!usedAlternateAsMain && alternateText != null && alternateText.trim().length() >= 20
                && !alternateText.equals(mainText)) {
            alternateResult = BankStatementPdfParser.parseLines(
                    Arrays.asList(alternateText.split("\\r?\\n")), fileName);
            if (sortedResult.status == BankStatementPdfParser.Status.OK
                    && sortedResult.transactions.size() < 5) {
                effective = BankStatementPdfParser.choosePreferredResult(sortedResult, alternateResult);
            }
        }
        f.put("status", effective.status.name());
        f.put("bankName", effective.bankName);
        f.put("accountHint", effective.accountHint);
        f.put("currencySymbol", effective.currencySymbol);
        f.put("transactionCount", String.valueOf(effective.transactions.size()));
        f.put("skippedLines", String.valueOf(effective.skippedLines));
        f.put("warnings", strings(effective.warnings));
        f.put("error", effective.errorMessage == null ? "" : effective.errorMessage);
        if (!usedAlternateAsMain) {
            f.put("sortedTransactionCount", String.valueOf(sortedResult.transactions.size()));
        }
        f.put("usedAlternateAsMain", String.valueOf(usedAlternateAsMain));

        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT);
        fmt.setTimeZone(TimeZone.getTimeZone("Asia/Shanghai"));
        List<String> txs = new ArrayList<>();
        for (Transaction tx : effective.transactions) {
            Fields t = new Fields();
            t.put("date", fmt.format(new Date(tx.date)));
            t.put("type", String.valueOf(tx.type));
            t.put("amount", String.format(Locale.ROOT, "%.2f", tx.amount));
            t.put("currency", tx.currencySymbol == null ? "" : tx.currencySymbol);
            t.put("note", tx.note == null ? "" : tx.note);
            t.put("remark", tx.remark == null ? "" : tx.remark);
            txs.add(t.toJson());
        }
        f.putRaw("transactions", "[" + String.join(",", txs) + "]");
        if (alternateResult != null) {
            writeSummary(f, "alt", alternateResult);
        }
        return f.toJson();
    }

    private static void writeSummary(Fields f, String prefix, BankStatementPdfParser.ParseResult result) {
        f.put(prefix + "Status", result.status.name());
        f.put(prefix + "BankName", result.bankName);
        f.put(prefix + "AccountHint", result.accountHint);
        f.put(prefix + "CurrencySymbol", result.currencySymbol);
        f.put(prefix + "TransactionCount", String.valueOf(result.transactions.size()));
    }

    private static long sizeOf(Path p) {
        try {
            return Files.size(p);
        } catch (IOException e) {
            return -1L;
        }
    }

    private static String strings(List<String> values) {
        List<String> quoted = new ArrayList<>();
        for (String value : values == null ? Collections.<String>emptyList() : values) {
            quoted.add(quote(value));
        }
        return "[" + String.join(",", quoted) + "]";
    }

    /** 极简有序 JSON 对象，不引入生产依赖。 */
    private static final class Fields {
        private final List<String> parts = new ArrayList<>();

        void put(String key, String value) {
            parts.add(quote(key) + ":" + quote(value == null ? "" : value));
        }

        void putRaw(String key, String rawJson) {
            parts.add(quote(key) + ":" + rawJson);
        }

        String toJson() {
            return "{" + String.join(",", parts) + "}";
        }
    }

    private static String quote(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 0x20) {
                        sb.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        return sb.append('"').toString();
    }
}
