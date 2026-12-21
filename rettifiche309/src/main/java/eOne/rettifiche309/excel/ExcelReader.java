package eOne.rettifiche309.excel;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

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
 * Legge il modello "Modello_caricamento_309" sia in formato .xls sia in formato .xlsx.
 *
 * Le colonne sono riconosciute dal nome dell'intestazione (vedi {@link Colonna}), non dalla
 * posizione. Le colonne Ordine cliente / Posizione OdV sono facoltative.
 *
 * Se il file e' un Excel di esito prodotto da questo programma (intestazione "Esito"),
 * legge anche le colonne di esito e blocca le righe gia' registrate / con esito incerto.
 */
public class ExcelReader
{
    public static final String SHEET_NAME = "Caricamento 309";

    /** Colonne di esito, scritte da EsitoWriter a partire da {@link Result#esitoStartCol}. */
    static final String[] ESITO_HEADERS = { "Esito", "Documento materiale", "Anno", "Messaggio", "Data/ora", "Testo testata SAP" };
    static final int ESITO = 0, DOC = 1, YEAR = 2, MSG = 3, TS = 4, HDRTXT = 5;

    private static final DateTimeFormatter[] DATE_FORMATS = {
        DateTimeFormatter.ofPattern("dd.MM.yyyy"),
        DateTimeFormatter.ofPattern("d.M.yyyy"),
        DateTimeFormatter.ofPattern("dd/MM/yyyy"),
        DateTimeFormatter.ofPattern("d/M/yyyy"),
        DateTimeFormatter.ISO_LOCAL_DATE
    };

    private final DataFormatter m_fmt = new DataFormatter(Locale.ITALY);
    private Map<Colonna, Integer> m_cols;

    public static class Result
    {
        public final List<Rettifica> rows = new ArrayList<>();
        public boolean isEsitoFile;
        public int lockedRows;
        /** Prima colonna (0-based) delle colonne di esito: quella "Esito" se esiste, altrimenti dopo l'ultima intestazione. */
        public int esitoStartCol;
        /** true se il file ha le colonne Ordine cliente / Posizione OdV. */
        public boolean hasSalesOrderColumns;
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
            mapHeader(sh, result);

            for (int r = 1; r <= sh.getLastRowNum(); r++)
            {
                Row row = sh.getRow(r);
                if (isEmpty(row))
                    continue;

                Rettifica x = new Rettifica();
                x.setExcelRow(r + 1);
                x.setPostingDate(date(row, Colonna.DATA, x));
                x.setMaterialFrom(code(row, Colonna.MAT_ORIGINE));
                x.setMaterialTo(code(row, Colonna.MAT_DEST));
                x.setPlantFrom(code(row, Colonna.DIV_ORIGINE));
                x.setSlocFrom(code(row, Colonna.MAG_ORIGINE));
                x.setPlantTo(code(row, Colonna.DIV_DEST));
                x.setSlocTo(code(row, Colonna.MAG_DEST));
                x.setBatchFrom(code(row, Colonna.PARTITA_ORIG));
                x.setBatchTo(code(row, Colonna.PARTITA_DEST));
                x.setQuantity(quantity(row, Colonna.QUANTITA, x));
                x.setUom(code(row, Colonna.UM));
                x.setSapUom(cfg.mapUom(x.getUom()));
                x.setSalesOrder(code(row, Colonna.ORDINE_CLIENTE));
                x.setSalesOrderItem(code(row, Colonna.POS_ODV));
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

    private void mapHeader(Sheet sh, Result result) throws IOException
    {
        Row h = sh.getRow(0);
        if (h == null)
            throw new IOException("Riga di intestazione mancante");

        m_cols = new EnumMap<>(Colonna.class);
        int lastHeaderCol = -1;
        int esitoCol = -1;
        short last = h.getLastCellNum();
        for (int c = 0; c < last; c++)
        {
            String v = text(h, c);
            if (v == null || v.isEmpty())
                continue;
            if (Colonna.normalize(v).equals(Colonna.normalize(ESITO_HEADERS[ESITO])))
            {
                esitoCol = c;
                continue;
            }
            if (esitoCol >= 0)
                continue;   // intestazioni dopo "Esito" sono colonne di esito
            lastHeaderCol = c;
            Colonna col = Colonna.fromHeader(v);
            if (col == null)
                continue;   // colonna non nostra: ignorata
            if (m_cols.containsKey(col))
                throw new IOException("Colonna '" + col.getHeader() + "' presente due volte");
            m_cols.put(col, c);
        }

        List<String> missing = new ArrayList<>();
        for (Colonna c : Colonna.values())
            if (c.isObbligatoria() && !m_cols.containsKey(c))
                missing.add(c.getHeader());
        if (!missing.isEmpty())
            throw new IOException("Colonne mancanti nell'intestazione: " + String.join(", ", missing)
                + ". Usare il template scaricabile dal programma.");

        boolean so = m_cols.containsKey(Colonna.ORDINE_CLIENTE);
        boolean item = m_cols.containsKey(Colonna.POS_ODV);
        if (so != item)
            throw new IOException("Le colonne 'Ordine cliente' e 'Posizione OdV' vanno messe entrambe o nessuna delle due");
        result.hasSalesOrderColumns = so;

        result.isEsitoFile = esitoCol >= 0;
        result.esitoStartCol = esitoCol >= 0 ? esitoCol : lastHeaderCol + 1;
        m_esitoStart = result.esitoStartCol;
    }

    private int m_esitoStart;

    private void applyPreviousEsito(Row row, Rettifica x, Result result)
    {
        Stato prev = Stato.fromEsitoText(text(row, m_esitoStart + ESITO));
        String doc = text(row, m_esitoStart + DOC);
        String year = text(row, m_esitoStart + YEAR);
        String hdr = text(row, m_esitoStart + HDRTXT);
        if (prev == Stato.REGISTRATA || prev == Stato.GIA_REGISTRATA || (doc != null && !doc.isEmpty()))
        {
            x.setMaterialDocument(doc);
            x.setMaterialDocumentYear(year);
            x.setHeaderText(hdr);
            x.lockFromPreviousRun(Stato.GIA_REGISTRATA, "Registrata in esecuzione precedente: doc. " + doc + "/" + year);
            result.lockedRows++;
        }
        else if (prev == Stato.INCERTO)
        {
            x.setHeaderText(hdr);
            x.lockFromPreviousRun(Stato.INCERTO,
                "Esito incerto in esecuzione precedente (testo testata '" + hdr
                + "'): verificare in SAP e, se il documento non esiste, svuotare la colonna Esito per ripresentarla");
            result.lockedRows++;
        }
        // ERRORE_SAP / ERRORE / altro: la riga si ripresenta normalmente
    }

    private boolean isEmpty(Row row)
    {
        if (row == null) return true;
        for (Integer c : m_cols.values())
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
        if (row == null || col < 0) return null;
        Cell c = row.getCell(col);
        if (c == null) return null;
        String v = m_fmt.formatCellValue(c);
        return v == null ? null : v.trim();
    }

    private Cell cell(Row row, Colonna col)
    {
        Integer idx = m_cols.get(col);
        return idx == null ? null : row.getCell(idx);
    }

    /** Codici SAP: trim + maiuscolo; stringa vuota o colonna assente -> null. */
    private String code(Row row, Colonna col)
    {
        Integer idx = m_cols.get(col);
        if (idx == null) return null;
        String v = text(row, idx);
        if (v == null || v.isEmpty()) return null;
        return v.toUpperCase();
    }

    private LocalDate date(Row row, Colonna col, Rettifica x)
    {
        Cell c = cell(row, col);
        if (c == null) return null;
        try
        {
            CellType t = c.getCellType() == CellType.FORMULA ? c.getCachedFormulaResultType() : c.getCellType();
            if (t == CellType.NUMERIC)
            {
                if (DateUtil.isValidExcelDate(c.getNumericCellValue()))
                    return c.getLocalDateTimeCellValue().toLocalDate();
            }
            String s = text(row, m_cols.get(col));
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

    private BigDecimal quantity(Row row, Colonna col, Rettifica x)
    {
        Cell c = cell(row, col);
        if (c == null) return null;
        try
        {
            CellType t = c.getCellType() == CellType.FORMULA ? c.getCachedFormulaResultType() : c.getCellType();
            if (t == CellType.NUMERIC)
                return BigDecimal.valueOf(c.getNumericCellValue()).stripTrailingZeros();
            String s = text(row, m_cols.get(col));
            if (s == null || s.isEmpty()) return null;
            // formato italiano: 1.234,5 -> 1234.5
            String n = s.replace(" ", "");
            if (n.contains(","))
                n = n.replace(".", "").replace(",", ".");
            return new BigDecimal(n).stripTrailingZeros();
        }
        catch (RuntimeException e)
        {
            x.addParseError("Quantita' non numerica: '" + text(row, m_cols.get(col)) + "'");
            return null;
        }
    }
}
