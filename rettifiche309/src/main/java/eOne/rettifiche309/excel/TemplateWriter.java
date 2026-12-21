package eOne.rettifiche309.excel;

import java.io.ByteArrayOutputStream;
import java.io.IOException;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.ClientAnchor;
import org.apache.poi.ss.usermodel.Comment;
import org.apache.poi.ss.usermodel.CreationHelper;
import org.apache.poi.ss.usermodel.DataFormat;
import org.apache.poi.ss.usermodel.Drawing;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;

/**
 * Genera il modello vuoto "Modello_caricamento_309.xls" (Excel 97-2003) dalle colonne definite in
 * {@link Colonna}, le stesse che {@link ExcelReader} riconosce: modello e programma restano allineati.
 *
 * Le colonne dei codici (materiali, divisioni, magazzini, partite, UM) sono in formato
 * Testo, cosi' Excel non toglie gli zeri iniziali (es. partita 0000000100).
 */
public class TemplateWriter
{
    public static final String FILE_NAME = "Modello_caricamento_309.xls";

    private static final int PREFORMATTED_ROWS = 500;

    public byte[] write() throws IOException
    {
        try (Workbook wb = new HSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream())
        {
            DataFormat df = wb.createDataFormat();

            Font bold = wb.createFont();
            bold.setBold(true);
            CellStyle head = wb.createCellStyle();
            head.setFont(bold);
            head.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            head.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            head.setWrapText(true);

            CellStyle text = wb.createCellStyle();
            text.setDataFormat(df.getFormat("@"));
            CellStyle date = wb.createCellStyle();
            date.setDataFormat(df.getFormat("dd.mm.yyyy"));
            CellStyle qty = wb.createCellStyle();
            qty.setDataFormat(df.getFormat("#,##0.000"));

            // --- foglio dati ---------------------------------------------------
            Sheet sh = wb.createSheet(ExcelReader.SHEET_NAME);
            CreationHelper factory = wb.getCreationHelper();
            Drawing<?> drawing = sh.createDrawingPatriarch();

            Row h = sh.createRow(0);
            h.setHeightInPoints(30);
            Colonna[] cols = Colonna.values();
            for (int c = 0; c < cols.length; c++)
            {
                Colonna col = cols[c];
                Cell cell = h.createCell(c);
                cell.setCellValue(col.getHeader());
                cell.setCellStyle(head);

                ClientAnchor anchor = factory.createClientAnchor();
                anchor.setCol1(c);
                anchor.setCol2(c + 3);
                anchor.setRow1(0);
                anchor.setRow2(4);
                Comment comment = drawing.createCellComment(anchor);
                comment.setString(factory.createRichTextString(col.getDescrizione()));
                cell.setCellComment(comment);

                CellStyle colStyle = col.getTipo() == Colonna.Tipo.DATA ? date : col.getTipo() == Colonna.Tipo.NUMERO ? qty : text;
                sh.setDefaultColumnStyle(c, colStyle);
                sh.setColumnWidth(c, (col.getTipo() != Colonna.Tipo.TESTO || col == Colonna.UM || col == Colonna.POS_ODV ? 14 : 20) * 256);

                // il default di colonna non basta per le celle gia' esistenti: le prime righe le formatto esplicitamente
                for (int r = 1; r <= PREFORMATTED_ROWS; r++)
                {
                    Row row = sh.getRow(r);
                    if (row == null) row = sh.createRow(r);
                    row.createCell(c).setCellStyle(colStyle);
                }
            }
            sh.createFreezePane(0, 1);

            // --- foglio istruzioni ---------------------------------------------
            Sheet ist = wb.createSheet("Istruzioni");
            Row t = ist.createRow(0);
            Cell title = t.createCell(0);
            title.setCellValue("MODELLO EXCEL – CARICAMENTO MOVIMENTI 309");
            title.setCellStyle(head);
            Row ih = ist.createRow(2);
            ih.createCell(0).setCellValue("Colonna");
            ih.createCell(1).setCellValue("Istruzioni");
            ih.getCell(0).setCellStyle(head);
            ih.getCell(1).setCellStyle(head);
            for (int c = 0; c < cols.length; c++)
            {
                Row r = ist.createRow(3 + c);
                r.createCell(0).setCellValue(cols[c].getHeader() + (cols[c].isObbligatoria() ? "" : " (facoltativa)"));
                r.createCell(1).setCellValue(cols[c].getDescrizione());
            }
            int n = 3 + cols.length + 1;
            ist.createRow(n).createCell(0).setCellValue("Note");
            ist.getRow(n).getCell(0).setCellStyle(head);
            ist.createRow(n + 1).createCell(0).setCellValue(
                "Le colonne dei codici sono in formato Testo: non convertirle in numero, altrimenti si perdono gli zeri iniziali.");
            ist.createRow(n + 2).createCell(0).setCellValue(
                "Una riga = un movimento 309. Le righe vuote vengono ignorate. Non modificare il testo delle intestazioni: "
                + "il programma riconosce le colonne dal nome, l'ordine è libero.");
            ist.setColumnWidth(0, 28 * 256);
            ist.setColumnWidth(1, 100 * 256);

            wb.setActiveSheet(0);
            wb.write(out);
            return out.toByteArray();
        }
    }
}
