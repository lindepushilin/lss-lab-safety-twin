package com.hjc.lss.controller;

import com.hjc.lss.security.RequirePermission;
import com.hjc.lss.security.UserContext;
import com.hjc.lss.service.AuditService;
import com.hjc.lss.service.ReportService;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 报表导出接口（FR-M05-002）。
 *
 * <p>导出直接返回文件流而不是 JSON 里的下载链接：报表是一次性产物，
 * 没必要落盘占空间；同时文件名用 RFC 5987 的 {@code filename*} 编码，
 * 保证中文名在 Chrome/Edge 下不乱码。</p>
 *
 * <p>导出属于敏感操作，成功后写审计日志（操作人 + 时间范围 + 实验室）。</p>
 */
@RestController
@RequestMapping("/api/report")
public class ReportController {

    private final ReportService reportService;
    private final AuditService auditService;

    public ReportController(ReportService reportService, AuditService auditService) {
        this.reportService = reportService;
        this.auditService = auditService;
    }

    /** 导出告警报表（.xlsx） */
    @GetMapping("/alarm")
    @RequirePermission("report:export")
    public ResponseEntity<byte[]> exportAlarm(
            @RequestParam(required = false) Long labId,
            @RequestParam(required = false)
            @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime from,
            @RequestParam(required = false)
            @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime to) {
        LocalDateTime end = to == null ? LocalDateTime.now() : to;
        LocalDateTime start = from == null ? end.minusDays(7) : from;

        ReportService.ReportFile file = reportService.exportExcel(labId, start, end);
        auditService.record(UserContext.require(), "EXPORT", "report:alarm",
                "SUCCESS", "导出 " + start + " — " + end + " 的告警报表");

        String encoded = URLEncoder.encode(file.filename(), StandardCharsets.UTF_8).replace("+", "%20");
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType(
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"));
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename(encoded).build());
        headers.set(HttpHeaders.CONTENT_DISPOSITION,
                "attachment; filename*=UTF-8''" + encoded);
        return ResponseEntity.ok().headers(headers).body(file.content());
    }
}
