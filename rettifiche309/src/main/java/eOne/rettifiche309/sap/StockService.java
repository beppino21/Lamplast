package eOne.rettifiche309.sap;

import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * Giacenza libera (tipo stock 01) da API_MATERIAL_STOCK_SRV: senza stock speciale,
 * oppure stock per ordine cliente (speciale E) per un ordine/posizione.
 * Serve solo per la verifica preventiva: SAP resta comunque l'ultimo controllo.
 *
 * Il filtro OData e' solo su Materiale + Divisione; magazzino, partita e tipo stock
 * vengono confrontati in Java. Cosi', se non c'e' corrispondenza, possiamo dire
 * cosa SAP ha restituito (diagnostica) invece di un generico "0".
 */
public class StockService
{
    public static final String SERVICE = "/sap/opu/odata/sap/API_MATERIAL_STOCK_SRV";

    /** Campi ordine cliente di A_MatlStkInAcctMod: DA CONFERMARE sul $metadata del sistema. */
    static final String SO_FIELD = "SDDocument";
    static final String SO_ITEM_FIELD = "SDDocumentItem";

    private final ODataClient m_client;

    public StockService(ODataClient client)
    {
        m_client = client;
    }

    public static class Stock
    {
        /** Giacenza libera che corrisponde esattamente a magazzino/partita richiesti. */
        public final BigDecimal quantity;
        /** UM di base restituita da SAP (null se nessun record corrispondente). */
        public final String baseUnit;
        /** Numero di record restituiti da SAP per materiale + divisione (prima del filtro). */
        public final int recordsForMaterialPlant;
        /** Se quantity = 0: cosa c'e' in SAP per materiale + divisione (max qualche riga). */
        public final String diagnostic;

        Stock(BigDecimal q, String u, int n, String d)
        {
            quantity = q; baseUnit = u; recordsForMaterialPlant = n; diagnostic = d;
        }
    }

    public Stock unrestricted(String material, String plant, String sloc, String batch) throws SapException
    {
        return unrestricted(material, plant, sloc, batch, null, null);
    }

    /**
     * @param salesOrder null/vuoto = stock senza stock speciale; altrimenti stock E di ordine/posizione
     */
    public Stock unrestricted(String material, String plant, String sloc, String batch,
                              String salesOrder, String salesOrderItem) throws SapException
    {
        boolean e = salesOrder != null && !salesOrder.isEmpty();
        String filter = "Material eq " + lit(material) + " and Plant eq " + lit(plant);
        String url = "/A_MatlStkInAcctMod?$format=json"
            + "&$select=StorageLocation,Batch,InventoryStockType,InventorySpecialStockType,"
            + "MatlWrhsStkQtyInMatlBaseUnit,MaterialBaseUnit"
            // i campi dell'ordine cliente solo quando servono: se il nome non fosse giusto,
            // fallisce solo la verifica delle righe di stock E
            + (e ? "," + SO_FIELD + "," + SO_ITEM_FIELD : "")
            + "&$filter=" + URLEncoder.encode(filter, StandardCharsets.UTF_8).replace("+", "%20");

        JsonNode results = m_client.get(SERVICE, url).path("d").path("results");

        BigDecimal sum = BigDecimal.ZERO;
        String unit = null;
        int n = 0;
        List<String> seen = new ArrayList<>();

        if (results.isArray())
        {
            for (JsonNode r : results)
            {
                n++;
                String rSloc  = r.path("StorageLocation").asText("").trim();
                String rBatch = r.path("Batch").asText("").trim();
                String rType  = r.path("InventoryStockType").asText("").trim();
                String rSpec  = r.path("InventorySpecialStockType").asText("").trim();
                BigDecimal q  = new BigDecimal(r.path("MatlWrhsStkQtyInMatlBaseUnit").asText("0").trim());
                String rUnit  = r.path("MaterialBaseUnit").asText("").trim();
                String rSo    = e ? r.path(SO_FIELD).asText("").trim() : "";
                String rSoItm = e ? r.path(SO_ITEM_FIELD).asText("").trim() : "";

                if (seen.size() < 8 && q.signum() != 0)
                    seen.add("mag " + show(rSloc) + " partita " + show(rBatch) + " tipo " + show(rType)
                        + (rSpec.isEmpty() ? "" : " speciale " + rSpec)
                        + (rSo.isEmpty() ? "" : " OdV " + rSo + "/" + rSoItm)
                        + " = " + q.stripTrailingZeros().toPlainString() + " " + rUnit);

                boolean specialOk = e
                    ? "E".equals(rSpec) && stripZeros(rSo).equals(stripZeros(salesOrder)) && stripZeros(rSoItm).equals(stripZeros(salesOrderItem))
                    : rSpec.isEmpty();
                if (rSloc.equalsIgnoreCase(nz(sloc))
                    && rBatch.equalsIgnoreCase(nz(batch))
                    && "01".equals(rType)
                    && specialOk)
                {
                    sum = sum.add(q);
                    if (unit == null && !rUnit.isEmpty())
                        unit = rUnit;
                }
            }
        }

        String diag;
        if (n == 0)
            diag = "SAP non restituisce alcuno stock per materiale " + material + " in divisione " + plant;
        else if (seen.isEmpty())
            diag = "SAP restituisce " + n + " record per " + material + "/" + plant + ", tutti a quantita' zero";
        else
            diag = "in SAP per " + material + "/" + plant + ": " + String.join("; ", seen) + (n > seen.size() ? "; ..." : "");

        return new Stock(sum.stripTrailingZeros(), unit, n, diag);
    }

    private static String lit(String v)
    {
        return "'" + (v == null ? "" : v.replace("'", "''")) + "'";
    }

    private static String stripZeros(String s)
    {
        return s == null ? "" : s.trim().replaceFirst("^0+(?=.)", "");
    }

    private static String nz(String s) { return s == null ? "" : s.trim(); }
    private static String show(String s) { return s.isEmpty() ? "(vuoto)" : s; }
}
