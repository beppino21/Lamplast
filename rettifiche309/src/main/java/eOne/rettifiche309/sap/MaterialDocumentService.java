package eOne.rettifiche309.sap;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import eOne.rettifiche309.model.Rettifica;

/**
 * Registrazione del 309 con API_MATERIAL_DOCUMENT_SRV (OData V2, SAP_COM_0108).
 *
 * Testata: GoodsMovementCode 04 (trasferimento), data registrazione = data documento.
 * Posizioni: una per riga Excel, 309 con origine in Material/Plant/StorageLocation/Batch
 * e destinazione nei campi IssgOrRcvg* / IssuingOrReceiving*.
 *
 * Un documento con piu' posizioni e' "tutto o niente": se SAP rifiuta una posizione,
 * non registra nessuna delle altre.
 */
public class MaterialDocumentService
{
    public static final String SERVICE = "/sap/opu/odata/sap/API_MATERIAL_DOCUMENT_SRV";
    public static final String ENTITY  = "A_MaterialDocumentHeader";

    private final ODataClient m_client;

    public MaterialDocumentService(ODataClient client)
    {
        m_client = client;
    }

    public static class Posted
    {
        public final String materialDocument;
        public final String year;
        Posted(String doc, String year) { this.materialDocument = doc; this.year = year; }
    }

    /**
     * Registra un documento con una posizione per ogni riga.
     * Tutte le righe devono avere la stessa data di registrazione (garantito dal chiamante).
     */
    public Posted post309(List<Rettifica> rows, String headerText) throws SapException
    {
        JsonNode d = m_client.post(SERVICE, ENTITY, buildPayload(rows, headerText));
        String doc = d.path("MaterialDocument").asText("");
        String year = d.path("MaterialDocumentYear").asText("");
        if (doc.isEmpty())
            // HTTP 201 senza numero: improbabile, ma non possiamo dire che NON sia registrato
            throw new SapException("SAP ha risposto OK ma senza numero documento", null, true);
        return new Posted(doc, year);
    }

    /** Pubblico per poterlo loggare / testare senza inviarlo. */
    public static ObjectNode buildPayload(List<Rettifica> rows, String headerText)
    {
        Rettifica first = rows.get(0);
        ObjectNode h = ODataClient.json().createObjectNode();
        String date = odataDate(first.getPostingDate());
        h.put("PostingDate", date);
        h.put("DocumentDate", date);
        h.put("GoodsMovementCode", "04");
        if (headerText != null)
            h.put("MaterialDocumentHeaderText", headerText);

        ArrayNode results = h.putObject("to_MaterialDocumentItem").putArray("results");
        for (Rettifica x : rows)
        {
            ObjectNode i = results.addObject();
            i.put("GoodsMovementType", "309");
            i.put("Material", x.getMaterialFrom());
            i.put("Plant", x.getPlantFrom());
            i.put("StorageLocation", x.getSlocFrom());
            putIfNotEmpty(i, "Batch", x.getBatchFrom());
            i.put("IssgOrRcvgMaterial", x.getMaterialTo());
            i.put("IssuingOrReceivingPlant", x.getPlantTo());
            i.put("IssuingOrReceivingStorageLoc", x.getSlocTo());
            putIfNotEmpty(i, "IssgOrRcvgBatch", x.getBatchTo());
            if (x.isSalesOrderStock())
            {
                // 309 su stock per ordine cliente: stesso ordine/posizione in origine e destinazione.
                // L'indicatore speciale della destinazione NON va passato: SAP lo rifiuta e lo deduce dall'origine.
                i.put("InventorySpecialStockType", "E");
                i.put("SpecialStockIdfgSalesOrder", x.getSalesOrder());
                i.put("SpecialStockIdfgSalesOrderItem", x.getSalesOrderItem());
            }
            i.put("QuantityInEntryUnit", x.getQuantity().toPlainString());
            i.put("EntryUnit", x.getSapUom());
            // identifica la riga Excel anche quando il documento ha piu' posizioni
            i.put("MaterialDocumentItemText", "Rettifica 309 - riga Excel " + x.getExcelRow());
        }
        return h;
    }

    /** Edm.DateTime OData V2: /Date(millisecondi UTC a mezzanotte)/ */
    static String odataDate(LocalDate d)
    {
        long ms = d.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
        return "/Date(" + ms + ")/";
    }

    private static void putIfNotEmpty(ObjectNode n, String field, String value)
    {
        if (value != null && !value.isEmpty())
            n.put(field, value);
    }
}
