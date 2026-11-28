package com.opticsappbg.opticsapp.stocktake.service;

import com.opticsappbg.opticsapp.stocktake.model.Stocktake;
import com.opticsappbg.opticsapp.stocktake.model.StocktakeItem;
import com.opticsappbg.opticsapp.stocktake.repository.StocktakeRepository;
import lombok.RequiredArgsConstructor;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ExcelStocktakeExportService {

    private final StocktakeRepository stocktakeRepository;

    @Transactional(readOnly = true)
    public byte[] exportExcel(Long stocktakeId, boolean canViewPurchasePrice) throws IOException {

        Stocktake stocktake = stocktakeRepository
                .findWithItemsAndProductsById(stocktakeId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Не е намерена складова ревизия с ID: " + stocktakeId
                ));

        List<String> headers = new ArrayList<>(List.of(
                "ID на продукт",
                "Категория",
                "Продукт",
                "Баркод",
                "Размер / Диаметър",
                "SPH / CYL / ADD / Призма",
                "Начална наличност",
                "Преброено количество",
                "Разлика"
        ));

        if (canViewPurchasePrice) {
            headers.add("Доставна цена");
        }
        headers.add("Цена на дребно");
        if (canViewPurchasePrice) {
            headers.add("Доставна стойност на преброеното");
        }
        headers.add("Продажна стойност на преброеното");
        if (canViewPurchasePrice) {
            headers.add("Доставна стойност на разликата");
        }
        headers.add("Стойност на разликата по цена на дребно");

        try (Workbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {

            Sheet sheet = workbook.createSheet("Складова ревизия");

            CellStyle headerStyle = workbook.createCellStyle();
            Font headerFont = workbook.createFont();
            headerFont.setBold(true);
            headerStyle.setFont(headerFont);
            headerStyle.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);

            CellStyle moneyStyle = workbook.createCellStyle();
            moneyStyle.setDataFormat(workbook.createDataFormat().getFormat("#,##0.00"));

            Row headerRow = sheet.createRow(0);
            for (int i = 0; i < headers.size(); i++) {
                Cell cell = headerRow.createCell(i);
                cell.setCellValue(headers.get(i));
                cell.setCellStyle(headerStyle);
            }

            int rowIndex = 1;
            for (StocktakeItem item : stocktake.getItems()) {
                var product = item.getProduct();
                Row row = sheet.createRow(rowIndex);
                int column = 0;

                row.createCell(column++).setCellValue(product.getId());
                setText(row, column++, product.getCategory() != null
                        ? product.getCategory().getDisplayName() : null);

                String productName = ((product.getBrand() != null ? product.getBrand() : "")
                        + " " + (product.getModel() != null ? product.getModel() : "")).trim();
                setText(row, column++, productName);
                setText(row, column++, product.getBarcode());
                setText(row, column++, product.getSizeOrDiameter());

                String characteristics = formatCharacteristic("sph", product.getSph(), true)
                        + formatCharacteristic("cyl", product.getCyl(), false)
                        + formatCharacteristic("add", product.getAddPower(), false)
                        + formatCharacteristic("prism", product.getPrism(), false);
                setText(row, column++, characteristics.trim());

                row.createCell(column++).setCellValue(item.getInitialQuantity());

                // Запазваме вече въведеното преброяване; празните количества остават за попълване.
                Cell countedCell = row.createCell(column++);
                if (item.getCountedQuantity() != null) {
                    countedCell.setCellValue(item.getCountedQuantity());
                }

                Cell differenceCell = row.createCell(column++);
                differenceCell.setCellFormula("IF(H" + (rowIndex + 1)
                        + "=\"\",\"\",H" + (rowIndex + 1) + "-G" + (rowIndex + 1) + ")");

                int purchasePriceColumn = -1;
                if (canViewPurchasePrice) {
                    purchasePriceColumn = column;
                    setMoney(row, column++, item.getPurchasePriceAtStocktake(), moneyStyle);
                }

                int retailPriceColumn = column;
                setMoney(row, column++, item.getRetailPriceAtStocktake(), moneyStyle);

                if (canViewPurchasePrice) {
                    setFormula(row, column++, valueFormula(rowIndex, purchasePriceColumn), moneyStyle);
                }
                setFormula(row, column++, valueFormula(rowIndex, retailPriceColumn), moneyStyle);

                if (canViewPurchasePrice) {
                    setFormula(row, column++, differenceValueFormula(rowIndex, purchasePriceColumn), moneyStyle);
                }
                setFormula(row, column, differenceValueFormula(rowIndex, retailPriceColumn), moneyStyle);

                rowIndex++;
            }

            for (int i = 0; i < headers.size(); i++) {
                sheet.autoSizeColumn(i);
                if (sheet.getColumnWidth(i) > 18000) {
                    sheet.setColumnWidth(i, 18000);
                }
            }

            sheet.createFreezePane(0, 1);
            workbook.setForceFormulaRecalculation(true);
            workbook.write(outputStream);
            return outputStream.toByteArray();
        }
    }

    private String valueFormula(int zeroBasedRow, int priceColumn) {
        int excelRow = zeroBasedRow + 1;
        String price = columnName(priceColumn) + excelRow;
        String counted = "H" + excelRow;
        return "IF(OR(" + counted + "=\"\"," + price + "=\"\"),\"\"," + counted + "*" + price + ")";
    }

    private String differenceValueFormula(int zeroBasedRow, int priceColumn) {
        int excelRow = zeroBasedRow + 1;
        String price = columnName(priceColumn) + excelRow;
        String difference = columnName(8) + excelRow;
        return "IF(OR(" + difference + "=\"\"," + price + "=\"\"),\"\"," + difference + "*" + price + ")";
    }

    private void setFormula(Row row, int column, String formula, CellStyle style) {
        Cell cell = row.createCell(column);
        cell.setCellFormula(formula);
        cell.setCellStyle(style);
    }

    private void setMoney(Row row, int column, BigDecimal value, CellStyle style) {
        Cell cell = row.createCell(column);
        if (value != null) {
            cell.setCellValue(value.doubleValue());
            cell.setCellStyle(style);
        }
    }

    private String columnName(int zeroBasedColumn) {
        int value = zeroBasedColumn + 1;
        StringBuilder result = new StringBuilder();
        while (value > 0) {
            int remainder = (value - 1) % 26;
            result.insert(0, (char) ('A' + remainder));
            value = (value - 1) / 26;
        }
        return result.toString();
    }

    private void setText(Row row, int columnIndex, String value) {
        Cell cell = row.createCell(columnIndex);
        if (value != null) {
            cell.setCellValue(value);
        }
    }

    private String formatCharacteristic(String label, BigDecimal value, boolean alwaysShow) {
        if (value == null || (!alwaysShow && value.compareTo(BigDecimal.ZERO) == 0)) {
            return "";
        }
        return label + ": " + value.stripTrailingZeros().toPlainString() + "  ";
    }
}
