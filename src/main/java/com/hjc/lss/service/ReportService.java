package com.hjc.lss.service;

import com.hjc.lss.domain.entity.Alarm;
import com.hjc.lss.domain.entity.Device;
import com.hjc.lss.domain.entity.Metric;
import com.hjc.lss.domain.enums.AlarmLevel;
import com.hjc.lss.domain.enums.AlarmStatus;
import com.hjc.lss.domain.vo.AlarmSummaryVO;
import com.hjc.lss.mapper.DeviceMapper;
import com.hjc.lss.mapper.MetricMapper;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

/**
 * 告警报表导出（FR-M05-002）。
 *
 * <p>输出三张表：告警明细（可追溯到测点与阈值快照）、等级分布、实验室分布。
 * 用 XSSF（.xlsx）而不是 CSV，原因有两点：中文 CSV 在 Excel 里默认乱码，
 * 且报表需要表头加粗与列宽自适应这类格式能力。</p>
 *
 * <p>导出属于敏感操作，调用方 Controller 必须带 {@code report:export} 权限，
 * 并在导出后写审计日志（SRS 4.2（6）要求“数据导出”留痕）。</p>
 */
@Service
public class ReportService {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter NAME_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final StatService statService;
    private final MetricMapper metricMapper;
    private final DeviceMapper deviceMapper;

    public ReportService(StatService statService, MetricMapper metricMapper, DeviceMapper deviceMapper) {
        this.statService = statService;
        this.metricMapper = metricMapper;
        this.deviceMapper = deviceMapper;
    }

    /**
     * 生成告警报表。
     *
     * @param labId 实验室；为空表示当前用户可见的全部实验室
     * @return 文件名与二进制内容，由 Controller 写入响应流
     */
    public ReportFile exportExcel(Long labId, LocalDateTime from, LocalDateTime to) {
        List<Alarm> alarms = statService.listAlarms(labId, from, to);
        AlarmSummaryVO summary = statService.alarmSummary(labId, from, to);
        Map<Long, String> labNames = statService.labNameMap();
        Map<Long, Metric> metrics = metricMapper.selectList(null).stream()
                .collect(Collectors.toMap(Metric::getId, Function.identity()));
        Map<Long, Device> devices = deviceMapper.selectList(null).stream()
                .collect(Collectors.toMap(Device::getId, Function.identity()));

        try (XSSFWorkbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CellStyle header = headerStyle(workbook);

            Sheet detail = workbook.createSheet("告警明细");
            writeRow(detail, 0, header, "告警编号", "实验室", "设备", "测点", "等级", "触发值", "阈值",
                    "触发时间", "状态", "重复次数", "通知结果");
            int rowIndex = 1;
            for (Alarm alarm : alarms) {
                Metric metric = metrics.get(alarm.getMetricId());
                Device device = metric == null ? null : devices.get(metric.getDevId());
                Row row = detail.createRow(rowIndex++);
                set(row, 0, alarm.getAlarmNo());
                set(row, 1, labNames.getOrDefault(alarm.getLabId(), "-"));
                set(row, 2, device == null ? "-" : device.getDevCode());
                set(row, 3, metric == null ? "网关离线" : metric.getName());
                set(row, 4, AlarmLevel.of(alarm.getAlarmLevel()).getLabel());
                set(row, 5, alarm.getTriggerValue() == null ? "-" : alarm.getTriggerValue().toPlainString());
                set(row, 6, alarm.getThresholdValue() == null ? "-" : alarm.getThresholdValue().toPlainString());
                set(row, 7, alarm.getAlarmTime() == null ? "-" : alarm.getAlarmTime().format(TIME_FMT));
                set(row, 8, AlarmStatus.of(alarm.getStatus()).getLabel());
                set(row, 9, alarm.getRepeatCount() == null ? "0" : String.valueOf(alarm.getRepeatCount()));
                set(row, 10, alarm.getNotifyResult());
            }
            autoWidth(detail, 11);

            Sheet levelSheet = workbook.createSheet("等级分布");
            writeRow(levelSheet, 0, header, "等级", "告警数");
            int lv = 1;
            for (Map.Entry<String, Long> entry : summary.byLevel().entrySet()) {
                Row row = levelSheet.createRow(lv++);
                set(row, 0, entry.getKey());
                set(row, 1, String.valueOf(entry.getValue()));
            }
            autoWidth(levelSheet, 2);

            Sheet labSheet = workbook.createSheet("实验室分布");
            writeRow(labSheet, 0, header, "实验室", "告警数", "平均处置时长(秒)");
            int li = 1;
            for (AlarmSummaryVO.LabStat stat : summary.byLab()) {
                Row row = labSheet.createRow(li++);
                set(row, 0, stat.labName());
                set(row, 1, String.valueOf(stat.count()));
                set(row, 2, String.valueOf(stat.avgHandleSec()));
            }
            autoWidth(labSheet, 3);

            workbook.write(out);
            String name = "实验室安全告警报表_" + LocalDateTime.now().format(NAME_FMT) + ".xlsx";
            return new ReportFile(name, out.toByteArray());
        } catch (IOException e) {
            throw new IllegalStateException("生成 Excel 报表失败", e);
        }
    }

    /** 报表文件：文件名 + 内容，避免在 service 层接触 HttpServletResponse */
    public record ReportFile(String filename, byte[] content) {
    }

    /** 表头样式：加粗 + 居中 */
    private CellStyle headerStyle(XSSFWorkbook workbook) {
        CellStyle style = workbook.createCellStyle();
        Font font = workbook.createFont();
        font.setBold(true);
        style.setFont(font);
        style.setAlignment(HorizontalAlignment.CENTER);
        return style;
    }

    private void writeRow(Sheet sheet, int index, CellStyle style, String... values) {
        Row row = sheet.createRow(index);
        for (int i = 0; i < values.length; i++) {
            Cell cell = row.createCell(i);
            cell.setCellValue(values[i]);
            cell.setCellStyle(style);
        }
    }

    private void set(Row row, int index, String value) {
        row.createCell(index).setCellValue(value == null ? "" : value);
    }

    /** 列宽自适应（POI 只能按字符数估算，加 2 留白） */
    private void autoWidth(Sheet sheet, int columns) {
        for (int i = 0; i < columns; i++) {
            sheet.autoSizeColumn(i);
            sheet.setColumnWidth(i, Math.min(sheet.getColumnWidth(i) + 1024, 12000));
        }
    }
}
