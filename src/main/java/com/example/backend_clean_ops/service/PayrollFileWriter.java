package com.example.backend_clean_ops.service;

import com.example.backend_clean_ops.service.PayrollExportService.Report;
import com.example.backend_clean_ops.enums.PayrollField.Type;
import org.apache.commons.csv.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Component
public class PayrollFileWriter {
    public byte[] csv(Report report) throws IOException {
        var out = new StringWriter();
        try (var printer = new CSVPrinter(out, CSVFormat.RFC4180)) {
            printer.printRecord(report.columns().stream().map(PayrollExportService.Header::header).toList());
            for (var row : report.rows()) {
                for (var v : row) printer.print(v instanceof LocalDateTime t ? t.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME) : v);
                printer.println();
            }
        }
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }

    public byte[] excel(Report report) throws IOException {
        try (var book = new XSSFWorkbook(); var out = new ByteArrayOutputStream()) {
            var sheet = book.createSheet("Payroll");
            sheet.createFreezePane(0, 1);
            var headings = sheet.createRow(0);
            var bold = book.createFont();
            bold.setBold(true);
            var headingStyle = book.createCellStyle();
            headingStyle.setFont(bold);
            var styles = new EnumMap<Type, CellStyle>(Type.class);
            var formats = book.createDataFormat();
            Map.of(Type.DATE, "yyyy-mm-dd", Type.DATETIME, "yyyy-mm-dd hh:mm:ss", Type.DECIMAL, "0.00")
                    .forEach((type, pattern) -> {
                        var style = book.createCellStyle();
                        style.setDataFormat(formats.getFormat(pattern));
                        styles.put(type, style);
                    });
            for (int i = 0; i < report.columns().size(); i++) {
                var column = report.columns().get(i);
                var cell = headings.createCell(i);
                cell.setCellValue(column.header());
                cell.setCellStyle(headingStyle);
                int width = switch (column.type()) {
                    case DATETIME -> 23;
                    case TEXT -> 38;
                    default -> 15;
                };
                sheet.setColumnWidth(i, Math.max(width, column.header().length() + 3) * 256);
            }
            int index = 1;
            for (var values : report.rows()) {
                var row = sheet.createRow(index++);
                for (int i = 0; i < values.size(); i++) {
                    var cell = row.createCell(i);
                    switch (values.get(i)) {
                        case null -> cell.setBlank();
                        case LocalDate d -> cell.setCellValue(d);
                        case LocalDateTime t -> cell.setCellValue(t);
                        case Number n -> cell.setCellValue(n.doubleValue());
                        default -> cell.setCellValue(values.get(i).toString());
                    }
                    var style = styles.get(report.columns().get(i).type());
                    if (style != null) cell.setCellStyle(style);
                }
            }
            book.write(out);
            return out.toByteArray();
        }
    }
}
