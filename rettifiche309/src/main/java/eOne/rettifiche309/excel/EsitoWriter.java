package eOne.rettifiche309.excel;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.format.DateTimeFormatter;
import java.util.List;

import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;

import eOne.rettifiche309.model.Rettifica;
import eOne.rettifiche309.model.Stato;

/**
 * Produce l'Excel di esito, SEMPRE in formato .xls (Excel 97-2003): copia del file caricato
 * (colonne di dati intatte) con in piu' le colonne di esito, dopo l'ultima colonna di dati.
 * Ricaricato nel programma, le righe con documento vengono saltate.
 *
 * Se il file caricato e' gia' .xls viene copiato cosi' com'e' (formattazione compresa).
 * Se e' .xlsx viene ricreato in .xls riportando i valori delle celle del foglio dati:
 * la formattazione originale e i commenti si perdono, i dati no.
 */
public class EsitoWriter
{
    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm:ss");

    public byte[] write(byte[] originalContent, List<Rettifica> rows, int esitoStartCol) throws IOException
    {
        try (Workbook wb = toXls(originalContent);
             ByteArrayOutputStream out = new ByteArrayOutputStream())
        {
            Sheet sh = wb.getSheet(ExcelReader.SHEET_NAME);
            if (sh == null)
                sh = wb.getSheetAt(0);

            CellStyle head = wb.createCellStyle();
            Font bold = wb.createFont();
            bold.setBold(true);
            head.setFont(bold);
            head.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            head.setFillPattern(FillPatternType.SOLID_FOREGROUND);

            CellStyle ok = fill(wb, IndexedColors.LIGHT_GREEN);
            CellStyle ko = fill(wb, IndexedColors.ROSE);
            CellStyle warn = fill(wb, IndexedColors.LIGHT_YELLOW);

            Row h = sh.getRow(0);
            for (int i = 0; i < ExcelReader.ESITO_HEADERS.length; i++)
            {
                Cell c = h.getCell(esitoStartCol + i);
                if (c == null) c = h.createCell(esitoStartCol + i);
                c.setCellValue(ExcelReader.ESITO_HEADERS[i]);
                c.setCellStyle(head);
            }

            for (Rettifica x : rows)
            {
                Row r = sh.getRow(x.getExcelRow() - 1);
                if (r == null) r = sh.createRow(x.getExcelRow() - 1);

                Stato s = x.getStato();
                Cell esito = set(r, esitoStartCol + ExcelReader.ESITO, s.getText());
                switch (s)
                {
                    case REGISTRATA: case GIA_REGISTRATA: esito.setCellStyle(ok); break;
                    case ERRORE: case ERRORE_SAP: case INCERTO: esito.setCellStyle(ko); break;
                    case AVVISO: esito.setCellStyle(warn); break;
                    default: break;
                }
                set(r, esitoStartCol + ExcelReader.DOC, x.getMaterialDocument());
                set(r, esitoStartCol + ExcelReader.YEAR, x.getMaterialDocumentYear());
                set(r, esitoStartCol + ExcelReader.MSG, x.getMessageText());
                set(r, esitoStartCol + ExcelReader.TS, x.getTimestamp() == null ? null : TS.format(x.getTimestamp()));
                set(r, esitoStartCol + ExcelReader.HDRTXT, x.getHeaderText());
            }

            for (int i = 0; i < ExcelReader.ESITO_HEADERS.length; i++)
                sh.setColumnWidth(esitoStartCol + i, i == 3 ? 80 * 256 : 20 * 256);

            wb.write(out);
            return out.toByteArray();
        }
    }

    /** Il file caricato come .xls: se lo e' gia' lo riusa, altrimenti copia i valori del foglio dati. */
    static Workbook toXls(byte[] originalContent) throws IOException
    {
        Workbook src = WorkbookFactory.create(new ByteArrayInputStream(originalContent));
        if (src instanceof HSSFWorkbook)
            return src;

        try (Workbook in = src)
        {
            Sheet from = in.getSheet(ExcelReader.SHEET_NAME);
            if (from == null)
                from = in.getSheetAt(0);

            HSSFWorkbook wb = new HSSFWorkbook();
            Sheet to = wb.createSheet(ExcelReader.SHEET_NAME);
            CellStyle date = wb.createCellStyle();
            date.setDataFormat(wb.createDataFormat().getFormat("dd.mm.yyyy"));
            CellStyle text = wb.createCellStyle();
            text.setDataFormat(wb.createDataFormat().getFormat("@"));

            int maxCol = 0;
            for (int r = 0; r <= from.getLastRowNum(); r++)
            {
                Row fr = from.getRow(r);
                if (fr == null) continue;
                Row tr = to.createRow(r);
                for (int c = 0; c < fr.getLastCellNum(); c++)
                {
                    Cell fc = fr.getCell(c);
                    if (fc == null) continue;
                    maxCol = Math.max(maxCol, c);
                    Cell tc = tr.createCell(c);
                    CellType t = fc.getCellType() == CellType.FORMULA ? fc.getCachedFormulaResultType() : fc.getCellType();
                    switch (t)
                    {
                        case NUMERIC:
                            if (DateUtil.isCellDateFormatted(fc))
                            {
                                tc.setCellValue(fc.getLocalDateTimeCellValue());
                                tc.setCellStyle(date);
                            }
                            else
                                tc.setCellValue(fc.getNumericCellValue());
                            break;
                        case STRING:
                            // testo resta testo: niente perdita di zeri iniziali (partite, materiali)
                            tc.setCellValue(fc.getStringCellValue());
                            tc.setCellStyle(text);
                            break;
                        case BOOLEAN:
                            tc.setCellValue(fc.getBooleanCellValue());
                            break;
                        default:
                            break;
                    }
                }
            }
            for (int c = 0; c <= maxCol; c++)
                to.setColumnWidth(c, Math.min(from.getColumnWidth(c), 255 * 256));
            return wb;
        }
    }

    private static Cell set(Row r, int col, String value)
    {
        Cell c = r.getCell(col);
        if (c == null) c = r.createCell(col);
        if (value == null || value.isEmpty())
            c.setBlank();
        else
            c.setCellValue(value);
        return c;
    }

    private static CellStyle fill(Workbook wb, IndexedColors color)
    {
        CellStyle s = wb.createCellStyle();
        s.setFillForegroundColor(color.getIndex());
        s.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        return s;
    }
}
