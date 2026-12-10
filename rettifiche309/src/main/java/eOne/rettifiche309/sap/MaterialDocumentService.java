package eOne.rettifiche309.sap;

import java.time.LocalDate;
import java.time.ZoneOffset;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import eOne.rettifiche309.model.Rettifica;

/**
 * Registrazione del 309 con API_MATERIAL_DOCUMENT_SRV (OData V2, SAP_COM_0108).
 *
 * Testata: GoodsMovementCode 04 (trasferimento), data registrazione = data documento.
 * Posizione: 309 con origine in Material/Plant/StorageLocation/Batch e destinazione
 * nei campi IssgOrRcvg* / IssuingOrReceiving*.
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

    public Posted post309(Rettifica x) throws SapException
    {
        JsonNode d = m_client.post(SERVICE, ENTITY, buildPayload(x));
        String doc = d.path("MaterialDocument").asText("");
        String year = d.path("MaterialDocumentYear").asText("");
        if (doc.isEmpty())
            // HTTP 201 senza numero: improbabile, ma non possiamo dire che NON sia registrato
            throw new SapException("SAP ha risposto OK ma senza numero documento", null, true);
        return new Posted(doc, year);
    }

    /** Pubblico per poterlo loggare / testare senza inviarlo. */
    public static ObjectNode buildPayload(Rettifica x)
    {
        ObjectNode h = ODataClient.json().createObjectNode();
        String date = odataDate(x.getPostingDate());
        h.put("PostingDate", date);
        h.put("DocumentDate", date);
        h.put("GoodsMovementCode", "04");
        if (x.getHeaderText() != null)
            h.put("MaterialDocumentHeaderText", x.getHeaderText());

        ObjectNode i = ODataClient.json().createObjectNode();
        i.put("GoodsMovementType", "309");
        i.put("Material", x.getMaterialFrom());
        i.put("Plant", x.getPlantFrom());
        i.put("StorageLocation", x.getSlocFrom());
        putIfNotEmpty(i, "Batch", x.getBatchFrom());
        i.put("IssgOrRcvgMaterial", x.getMaterialTo());
        i.put("IssuingOrReceivingPlant", x.getPlantTo());
        i.put("IssuingOrReceivingStorageLoc", x.getSlocTo());
        putIfNotEmpty(i, "IssgOrRcvgBatch", x.getBatchTo());
        i.put("QuantityInEntryUnit", x.getQuantity().toPlainString());
        i.put("EntryUnit", x.getSapUom());
        i.put("MaterialDocumentItemText", "Rettifica 309 - riga Excel " + x.getExcelRow());

        ObjectNode items = h.putObject("to_MaterialDocumentItem");
        ArrayNode results = items.putArray("results");
        results.add(i);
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
