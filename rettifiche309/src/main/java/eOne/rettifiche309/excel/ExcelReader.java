package eOne.rettifiche309.excel;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;

import eOne.rettifiche309.config.AppConfig;
import eOne.rettifiche309.model.Rettifica;
import eOne.rettifiche309.model.Stato;

/**
 * Legge il "Modello_caricamento_309.xlsx".
 *
 * Colonne A..K come da modello. Se il file e' un Excel di esito prodotto da
 * questo programma, legge anche le colonne di esito (L..P) e blocca le righe
 * gia' registrate / con esito incerto.
 */
public class ExcelReader
{
    public static final String SHEET_NAME = "Caricamento 309";

    public static final String[] HEADERS = {
        "Data registrazione", "Materiale origine", "Materiale destinazione",
        "Divisione di partenza", "Magazzino di partenza",
        "Divisione di destinazione", "Magazzino di destinazione",
        "Partita di partenza", "Partita di destinazione", "Quantità", "UM"
    };

    static final int COL_DATE = 0, COL_MAT_FROM = 1, COL_MAT_TO = 2, COL_PLANT_FROM = 3, COL_SLOC_FROM = 4,
                     COL_PLANT_TO = 5, COL_SLOC_TO = 6, COL_BATCH_FROM = 7, COL_BATCH_TO = 8,
                     COL_QTY = 9, COL_UOM = 10;

    // colonne di esito (scritte da EsitoWriter)
    static final int COL_ESITO = 11, COL_DOC = 12, COL_YEAR = 13, COL_MSG = 14, COL_TS = 15, COL_HDRTXT = 16;
    static final String[] ESITO_HEADERS = { "Esito", "Documento materiale", "Anno", "Messaggio", "Data/ora", "Testo testata SAP" };

    private static final DateTimeFormatter[] DATE_FORMATS = {
        DateTimeFormatter.ofPattern("dd.MM.yyyy"),
        DateTimeFormatter.ofPattern("d.M.yyyy"),
        DateTimeFormatter.ofPattern("dd/MM/yyyy"),
        DateTimeFormatter.ofPattern("d/M/yyyy"),
        DateTimeFormatter.ISO_LOCAL_DATE
    };

    private final DataFormatter m_fmt = new DataFormatter(Locale.ITALY);

    public static class Result
    {
        public final List<Rettifica> rows = new ArrayList<>();
        public boolean isEsitoFile;
        public int lockedRows;
    }

    public Result read(byte[] content) throws IOException
    {
        AppConfig cfg = AppConfig.get();
        Result result = new Result();
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(content)))
        {
            Sheet sh = wb.getSheet(SHEET_NAME);
            if (sh == null)
                sh = wb.getSheetAt(0);
            checkHeader(sh);
            result.isEsitoFile = ESITO_HEADERS[0].equalsIgnoreCase(text(sh.getRow(0), COL_ESITO));

            for (int r = 1; r <= sh.getLastRowNum(); r++)
            {
                Row row = sh.getRow(r);
                if (isEmpty(row))
                    continue;

                Rettifica x = new Rettifica();
                x.setExcelRow(r + 1);
                x.setPostingDate(date(row, COL_DATE, x));
                x.setMaterialFrom(code(row, COL_MAT_FROM));
                x.setMaterialTo(code(row, COL_MAT_TO));
                x.setPlantFrom(code(row, COL_PLANT_FROM));
                x.setSlocFrom(code(row, COL_SLOC_FROM));
                x.setPlantTo(code(row, COL_PLANT_TO));
                x.setSlocTo(code(row, COL_SLOC_TO));
                x.setBatchFrom(code(row, COL_BATCH_FROM));
                x.setBatchTo(code(row, COL_BATCH_TO));
                x.setQuantity(quantity(row, COL_QTY, x));
                x.setUom(code(row, COL_UOM));
                x.setSapUom(cfg.mapUom(x.getUom()));
                x.resetVerification();

                if (result.isEsitoFile)
                    applyPreviousEsito(row, x, result);

                result.rows.add(x);
            }
        }
        catch (org.apache.poi.EmptyFileException | org.apache.poi.openxml4j.exceptions.NotOfficeXmlFileException e)
        {
            throw new IOException("Il file non e' un Excel valido: " + e.getMessage(), e);
        }
        return result;
    }

    // ------------------------------------------------------------------------

    private void applyPreviousEsito(Row row, Rettifica x, Result result)
    {
        Stato prev = Stato.fromEsitoText(text(row, COL_ESITO));
        String doc = text(row, COL_DOC);
        if (prev == Stato.REGISTRATA || prev == Stato.GIA_REGISTRATA || (doc != null && !doc.isEmpty()))
        {
            x.setMaterialDocument(doc);
            x.setMaterialDocumentYear(text(row, COL_YEAR));
            x.setHeaderText(text(row, COL_HDRTXT));
            x.lockFromPreviousRun(Stato.GIA_REGISTRATA, "Registrata in esecuzione precedente: doc. " + doc + "/" + text(row, COL_YEAR));
            result.lockedRows++;
        }
        else if (prev == Stato.INCERTO)
        {
            x.setHeaderText(text(row, COL_HDRTXT));
            x.lockFromPreviousRun(Stato.INCERTO,
                "Esito incerto in esecuzione precedente (testo testata '" + text(row, COL_HDRTXT)
                + "'): verificare in SAP e, se il documento non esiste, svuotare la colonna Esito per ripresentarla");
            result.lockedRows++;
        }
        // ERRORE_SAP / ERRORE / altro: la riga si ripresenta normalmente
    }

    private void checkHeader(Sheet sh) throws IOException
    {
        Row h = sh.getRow(0);
        if (h == null)
            throw new IOException("Riga di intestazione mancante");
        for (int c = 0; c < HEADERS.length; c++)
        {
            String v = text(h, c);
            if (v == null || !normalize(v).equals(normalize(HEADERS[c])))
                throw new IOException("Intestazione inattesa in colonna " + (char) ('A' + c) + ": trovato '" + v
                    + "', atteso '" + HEADERS[c] + "'. Usare il modello Modello_caricamento_309.xlsx");
        }
    }

    private static String normalize(String s)
    {
        return s.trim().toLowerCase().replace("à", "a").replace("a'", "a");
    }

    private boolean isEmpty(Row row)
    {
        if (row == null) return true;
        for (int c = 0; c < HEADERS.length; c++)
        {
            String v = text(row, c);
            if (v != null && !v.isEmpty())
                return false;
        }
        return true;
    }

    /** Testo della cella cosi' come lo vede l'utente (gestisce codici numerici senza ".0"). */
    private String text(Row row, int col)
    {
        if (row == null) return null;
        Cell c = row.getCell(col);
        if (c == null) return null;
        String v = m_fmt.formatCellValue(c);
        return v == null ? null : v.trim();
    }

    /** Codici SAP: trim + maiuscolo; stringa vuota -> null. */
    private String code(Row row, int col)
    {
        String v = text(row, col);
        if (v == null || v.isEmpty()) return null;
        return v.toUpperCase();
    }

    private LocalDate date(Row row, int col, Rettifica x)
    {
        Cell c = row.getCell(col);
        if (c == null) return null;
        try
        {
            CellType t = c.getCellType() == CellType.FORMULA ? c.getCachedFormulaResultType() : c.getCellType();
            if (t == CellType.NUMERIC)
            {
                if (DateUtil.isValidExcelDate(c.getNumericCellValue()))
                    return c.getLocalDateTimeCellValue().toLocalDate();
            }
            String s = text(row, col);
            if (s == null || s.isEmpty()) return null;
            for (DateTimeFormatter f : DATE_FORMATS)
            {
                try { return LocalDate.parse(s, f); }
                catch (DateTimeParseException ignore) { }
            }
            x.addParseError("Data registrazione non interpretabile: '" + s + "' (usare gg.mm.aaaa)");
        }
        catch (RuntimeException e)
        {
            x.addParseError("Data registrazione non leggibile: " + e.getMessage());
        }
        return null;
    }

    private BigDecimal quantity(Row row, int col, Rettifica x)
    {
        Cell c = row.getCell(col);
        if (c == null) return null;
        try
        {
            CellType t = c.getCellType() == CellType.FORMULA ? c.getCachedFormulaResultType() : c.getCellType();
            if (t == CellType.NUMERIC)
                return BigDecimal.valueOf(c.getNumericCellValue()).stripTrailingZeros();
            String s = text(row, col);
            if (s == null || s.isEmpty()) return null;
            // formato italiano: 1.234,5 -> 1234.5
            String n = s.replace(" ", "");
            if (n.contains(","))
                n = n.replace(".", "").replace(",", ".");
            return new BigDecimal(n).stripTrailingZeros();
        }
        catch (RuntimeException e)
        {
            x.addParseError("Quantita' non numerica: '" + text(row, col) + "'");
            return null;
        }
    }
}
