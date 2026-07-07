package com.aicopilot.api.service;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;

import lombok.extern.slf4j.Slf4j;

/**
 * 附件内容提取 — 文本/Excel 等可读文件由工程侧先读取，再注入 Prompt。
 */
@Slf4j
@Service
public class AttachmentContentService {

    private static final Set<String> TEXT_EXTENSIONS = Set.of(
            "txt", "md", "markdown", "json", "csv", "xml", "html", "htm", "js", "ts", "tsx", "jsx",
            "css", "yaml", "yml", "log", "sql", "properties", "ini", "toml");
    private static final Set<String> EXCEL_EXTENSIONS = Set.of("xlsx", "xls");
    private static final Set<String> VIDEO_EXTENSIONS = Set.of(
            "mp4", "webm", "mov", "avi", "mkv", "m4v");

    private static final int MAX_FILE_CHARS = 8000;
    private static final int MAX_TOTAL_CHARS = 24000;

    private final WebClient webClient = WebClient.builder()
            .codecs(c -> c.defaultCodecs().maxInMemorySize(16 * 1024 * 1024))
            .build();

    /**
     * 判断 URL 是否指向视频文件
     */
    public boolean isVideoUrl(String url) {
        return VIDEO_EXTENSIONS.contains(extensionFromUrl(url));
    }

    /**
     * 从可读附件 URL 列表提取文本（跳过视频）
     */
    public String extractTextContents(List<String> fileUrls) {
        if (fileUrls == null || fileUrls.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        int total = 0;
        for (String url : fileUrls) {
            if (url == null || url.isBlank()) continue;
            if (isVideoUrl(url)) continue;
            try {
                String fileName = fileNameFromUrl(url);
                String content = readFileContent(url, fileName);
                if (content == null || content.isBlank()) continue;
                if (content.length() > MAX_FILE_CHARS) {
                    content = content.substring(0, MAX_FILE_CHARS) + "\n...(内容已截断)";
                }
                String block = "### 附件: " + fileName + "\n```\n" + content + "\n```\n\n";
                if (total + block.length() > MAX_TOTAL_CHARS) {
                    sb.append("...(更多附件内容已省略)\n");
                    break;
                }
                sb.append(block);
                total += block.length();
            } catch (Exception e) {
                log.warn("读取附件失败 url={}: {}", url, e.getMessage());
                sb.append("### 附件读取失败: ").append(url).append("\n\n");
            }
        }
        return sb.toString().trim();
    }

    private String readFileContent(String url, String fileName) throws Exception {
        String ext = extensionFromName(fileName);
        byte[] bytes = webClient.get().uri(URI.create(url)).retrieve().bodyToMono(byte[].class).block();
        if (bytes == null || bytes.length == 0) return "";

        if (TEXT_EXTENSIONS.contains(ext)) {
            return new String(bytes, StandardCharsets.UTF_8);
        }
        if (EXCEL_EXTENSIONS.contains(ext)) {
            return readExcel(bytes);
        }
        // 未知类型尝试按文本读取
        if (isMostlyText(bytes)) {
            return new String(bytes, StandardCharsets.UTF_8);
        }
        return "[不支持的文件类型: " + ext + "，请用户在消息中描述文件要点]";
    }

    private String readExcel(byte[] bytes) throws Exception {
        StringBuilder sb = new StringBuilder();
        DataFormatter formatter = new DataFormatter();
        try (InputStream is = new ByteArrayInputStream(bytes);
                Workbook workbook = WorkbookFactory.create(is)) {
            int sheetCount = Math.min(workbook.getNumberOfSheets(), 3);
            for (int s = 0; s < sheetCount; s++) {
                Sheet sheet = workbook.getSheetAt(s);
                sb.append("## Sheet: ").append(sheet.getSheetName()).append("\n");
                int maxRows = Math.min(sheet.getLastRowNum() + 1, 100);
                for (int r = 0; r < maxRows; r++) {
                    Row row = sheet.getRow(r);
                    if (row == null) continue;
                    StringBuilder line = new StringBuilder();
                    int maxCols = Math.min(row.getLastCellNum(), 20);
                    for (int c = 0; c < maxCols; c++) {
                        Cell cell = row.getCell(c);
                        if (c > 0) line.append('\t');
                        line.append(cell != null ? formatter.formatCellValue(cell) : "");
                    }
                    sb.append(line).append('\n');
                }
                sb.append('\n');
            }
        }
        return sb.toString().trim();
    }

    private boolean isMostlyText(byte[] bytes) {
        int sample = Math.min(bytes.length, 512);
        int printable = 0;
        for (int i = 0; i < sample; i++) {
            int b = bytes[i] & 0xFF;
            if (b == 9 || b == 10 || b == 13 || (b >= 32 && b < 127)) printable++;
        }
        return sample == 0 || printable * 100 / sample > 85;
    }

    private String fileNameFromUrl(String url) {
        String path = URI.create(url).getPath();
        int slash = path.lastIndexOf('/');
        return slash >= 0 ? path.substring(slash + 1) : path;
    }

    private String extensionFromUrl(String url) {
        return extensionFromName(fileNameFromUrl(url));
    }

    private String extensionFromName(String name) {
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) return "";
        return name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }
}
