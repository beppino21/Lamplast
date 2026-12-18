package eOne.rettifiche309.model;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** Una riga dell'Excel = un movimento 309 = un documento materiale. */
public class Rettifica implements Serializable
{
    private static final long serialVersionUID = 1L;

    private int m_excelRow;                 // numero riga come lo vede l'utente in Excel (1-based)

    private LocalDate m_postingDate;
    private String m_materialFrom;
    private String m_materialTo;
    private String m_plantFrom;
    private String m_slocFrom;
    private String m_plantTo;
    private String m_slocTo;
    private String m_batchFrom;
    private String m_batchTo;
    private BigDecimal m_quantity;
    private String m_uom;                   // come scritta in Excel
    private String m_sapUom;                // dopo la conversione da config
    private String m_salesOrder;            // solo stock speciale E (vale per origine e destinazione)
    private String m_salesOrderItem;

    private Stato m_stato = Stato.DA_VERIFICARE;
    private final List<String> m_messages = new ArrayList<>();
    private String m_materialDocument;
    private String m_materialDocumentYear;
    private String m_headerText;            // testo testata inviato a SAP (identifica esecuzione + riga)
    private LocalDateTime m_timestamp;

    // ------------------------------------------------------------------------
    // messaggi / stato
    // ------------------------------------------------------------------------

    /** Errori di lettura dell'Excel: restano anche dopo una nuova verifica. */
    private final List<String> m_parseErrors = new ArrayList<>();

    public void addParseError(String msg) { m_parseErrors.add(msg); }
    public boolean hasParseErrors() { return !m_parseErrors.isEmpty(); }
    public List<String> getParseErrors() { return m_parseErrors; }

    /**
     * Righe bloccate da un'esecuzione precedente (Excel di esito ricaricato):
     * gia' registrate oppure con esito incerto. Non vengono mai reinviate.
     * Per ripresentare una riga INCERTO: verificare in SAP e svuotare a mano la colonna Esito.
     */
    private boolean m_locked;

    public boolean isLocked() { return m_locked; }

    public void lockFromPreviousRun(Stato stato, String msg)
    {
        m_locked = true;
        m_stato = stato;
        m_messages.clear();
        if (msg != null && !msg.isEmpty())
            m_messages.add(msg);
    }

    public void resetVerification()
    {
        if (m_locked) return;
        m_messages.clear();
        m_messages.addAll(m_parseErrors);
        m_stato = hasParseErrors() ? Stato.ERRORE : Stato.DA_VERIFICARE;
    }

    public void addError(String msg)
    {
        m_messages.add(msg);
        m_stato = Stato.ERRORE;
    }

    public void addWarning(String msg)
    {
        m_messages.add(msg);
        if (m_stato != Stato.ERRORE)
            m_stato = Stato.AVVISO;
    }

    public void markVerifiedIfClean()
    {
        if (m_stato == Stato.DA_VERIFICARE)
            m_stato = Stato.OK;
    }

    public void markPosted(String matDoc, String year, LocalDateTime ts)
    {
        m_stato = Stato.REGISTRATA;
        m_materialDocument = matDoc;
        m_materialDocumentYear = year;
        m_timestamp = ts;
        m_messages.clear();
    }

    public void markSapError(String msg, LocalDateTime ts)
    {
        m_stato = Stato.ERRORE_SAP;
        m_timestamp = ts;
        m_messages.clear();
        m_messages.add(msg);
    }

    public void markUncertain(String msg, LocalDateTime ts)
    {
        m_stato = Stato.INCERTO;
        m_timestamp = ts;
        m_messages.clear();
        m_messages.add(msg);
    }

    public String getMessageText() { return String.join(" | ", m_messages); }
    public List<String> getMessages() { return m_messages; }

    // ------------------------------------------------------------------------
    // chiavi
    // ------------------------------------------------------------------------

    /** true = stock per ordine cliente (stock speciale E). */
    public boolean isSalesOrderStock()
    {
        return m_salesOrder != null && !m_salesOrder.isEmpty();
    }

    /** Posizione OdV senza zeri iniziali, per i confronti ("000010" = "10"). */
    public String salesOrderItemNormalized()
    {
        if (m_salesOrderItem == null) return "";
        String s = m_salesOrderItem.replaceFirst("^0+(?=.)", "");
        return s;
    }

    /** Chiave dello stock di partenza (per aggregare le quantita' richieste). */
    public String sourceStockKey()
    {
        return nz(m_materialFrom) + "|" + nz(m_plantFrom) + "|" + nz(m_slocFrom) + "|" + nz(m_batchFrom)
            + "|" + nz(m_salesOrder) + "|" + salesOrderItemNormalized();
    }

    /** Chiave "contenuto" della riga, per individuare righe identiche. */
    public String contentKey()
    {
        return m_postingDate + "|" + sourceStockKey() + "|" + nz(m_materialTo) + "|" + nz(m_plantTo) + "|"
             + nz(m_slocTo) + "|" + nz(m_batchTo) + "|" + (m_quantity == null ? "" : m_quantity.stripTrailingZeros().toPlainString())
             + "|" + nz(m_uom);
    }

    private static String nz(String s) { return s == null ? "" : s; }

    /** Riga compatta per log e messaggi. */
    public String describe()
    {
        return String.format("%s %s/%s/%s/%s -> %s/%s/%s/%s %s %s%s",
            m_postingDate,
            nz(m_materialFrom), nz(m_plantFrom), nz(m_slocFrom), nz(m_batchFrom),
            nz(m_materialTo), nz(m_plantTo), nz(m_slocTo), nz(m_batchTo),
            m_quantity == null ? "?" : m_quantity.toPlainString(), nz(m_uom),
            isSalesOrderStock() ? " [stock E OdV " + m_salesOrder + "/" + nz(m_salesOrderItem) + "]" : "");
    }

    // ------------------------------------------------------------------------
    // getter / setter
    // ------------------------------------------------------------------------

    public int getExcelRow() { return m_excelRow; }
    public void setExcelRow(int v) { m_excelRow = v; }
    public LocalDate getPostingDate() { return m_postingDate; }
    public void setPostingDate(LocalDate v) { m_postingDate = v; }
    public String getMaterialFrom() { return m_materialFrom; }
    public void setMaterialFrom(String v) { m_materialFrom = v; }
    public String getMaterialTo() { return m_materialTo; }
    public void setMaterialTo(String v) { m_materialTo = v; }
    public String getPlantFrom() { return m_plantFrom; }
    public void setPlantFrom(String v) { m_plantFrom = v; }
    public String getSlocFrom() { return m_slocFrom; }
    public void setSlocFrom(String v) { m_slocFrom = v; }
    public String getPlantTo() { return m_plantTo; }
    public void setPlantTo(String v) { m_plantTo = v; }
    public String getSlocTo() { return m_slocTo; }
    public void setSlocTo(String v) { m_slocTo = v; }
    public String getBatchFrom() { return m_batchFrom; }
    public void setBatchFrom(String v) { m_batchFrom = v; }
    public String getBatchTo() { return m_batchTo; }
    public void setBatchTo(String v) { m_batchTo = v; }
    public BigDecimal getQuantity() { return m_quantity; }
    public void setQuantity(BigDecimal v) { m_quantity = v; }
    public String getUom() { return m_uom; }
    public void setUom(String v) { m_uom = v; }
    public String getSapUom() { return m_sapUom; }
    public void setSapUom(String v) { m_sapUom = v; }
    public String getSalesOrder() { return m_salesOrder; }
    public void setSalesOrder(String v) { m_salesOrder = v; }
    public String getSalesOrderItem() { return m_salesOrderItem; }
    public void setSalesOrderItem(String v) { m_salesOrderItem = v; }
    public Stato getStato() { return m_stato; }
    public void setStato(Stato v) { m_stato = v; }
    public String getMaterialDocument() { return m_materialDocument; }
    public void setMaterialDocument(String v) { m_materialDocument = v; }
    public String getMaterialDocumentYear() { return m_materialDocumentYear; }
    public void setMaterialDocumentYear(String v) { m_materialDocumentYear = v; }
    public String getHeaderText() { return m_headerText; }
    public void setHeaderText(String v) { m_headerText = v; }
    public LocalDateTime getTimestamp() { return m_timestamp; }
    public void setTimestamp(LocalDateTime v) { m_timestamp = v; }
}
