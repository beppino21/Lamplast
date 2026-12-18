package eOne.rettifiche309.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import eOne.rettifiche309.config.AppConfig;
import eOne.rettifiche309.config.SapSystem;
import eOne.rettifiche309.model.Rettifica;
import eOne.rettifiche309.model.Stato;
import eOne.rettifiche309.sap.ODataClient;
import eOne.rettifiche309.sap.SapException;
import eOne.rettifiche309.sap.StockService;

/**
 * Verifica preventiva: controlli formali, righe duplicate, giacenza libera di partenza.
 * Non scrive nulla in SAP.
 */
public class Verifier
{
    public static class Summary
    {
        public int ok, avvisi, errori, bloccate;
        public String stockCheckNote;

        @Override
        public String toString()
        {
            return "OK " + ok + ", avvisi " + avvisi + ", errori " + errori
                + (bloccate > 0 ? ", gia' trattate " + bloccate : "")
                + (stockCheckNote != null ? " - " + stockCheckNote : "");
        }
    }

    public Summary verify(List<Rettifica> rows, SapSystem system, ProgressListener progress)
    {
        AppConfig cfg = AppConfig.get();
        Summary sum = new Summary();

        List<Rettifica> active = rows.stream().filter(r -> !r.isLocked()).collect(Collectors.toList());
        active.forEach(Rettifica::resetVerification);

        progress.message("Controlli formali su " + active.size() + " righe...");
        for (Rettifica r : active)
            formalChecks(r);

        duplicates(active);

        if (cfg.isStockCheckEnabled())
            sum.stockCheckNote = stockCheck(active, system, cfg, progress);
        else
            sum.stockCheckNote = "controllo giacenza disattivato da configurazione";

        for (Rettifica r : rows)
        {
            r.markVerifiedIfClean();
            if (r.isLocked()) sum.bloccate++;
            else if (r.getStato() == Stato.OK) sum.ok++;
            else if (r.getStato() == Stato.AVVISO) sum.avvisi++;
            else sum.errori++;
        }
        return sum;
    }

    // ------------------------------------------------------------------------

    private void formalChecks(Rettifica r)
    {
        if (r.getPostingDate() == null && !r.hasParseErrors())
            r.addError("Data registrazione mancante");
        required(r, r.getMaterialFrom(), "Materiale origine");
        required(r, r.getMaterialTo(), "Materiale destinazione");
        required(r, r.getPlantFrom(), "Divisione di partenza");
        required(r, r.getSlocFrom(), "Magazzino di partenza");
        required(r, r.getPlantTo(), "Divisione di destinazione");
        required(r, r.getSlocTo(), "Magazzino di destinazione");
        required(r, r.getUom(), "UM");

        if (r.getQuantity() == null)
        {
            if (!r.hasParseErrors())
                r.addError("Quantita' mancante");
        }
        else if (r.getQuantity().signum() <= 0)
            r.addError("Quantita' deve essere positiva");
        else if (r.getQuantity().scale() > 3)
            r.addError("Quantita' con piu' di 3 decimali");

        if (isBlank(r.getSalesOrder()) != isBlank(r.getSalesOrderItem()))
            r.addError("Ordine cliente e Posizione OdV vanno compilati entrambi (stock E) o nessuno dei due (stock libero)");
        else if (!isBlank(r.getSalesOrderItem()) && !r.getSalesOrderItem().matches("\\d{1,6}"))
            r.addError("Posizione OdV non numerica: '" + r.getSalesOrderItem() + "'");

        if (isBlank(r.getBatchFrom()) != isBlank(r.getBatchTo()))
            r.addWarning("Partita indicata solo su uno dei due lati: SAP rifiutera' la riga se il materiale e' gestito a partite");

        if (eq(r.getMaterialFrom(), r.getMaterialTo()) && eq(r.getPlantFrom(), r.getPlantTo())
            && eq(r.getSlocFrom(), r.getSlocTo()) && eq(r.getBatchFrom(), r.getBatchTo()))
            r.addError("Origine e destinazione coincidono: il movimento non avrebbe effetto");

        if (!eq(r.getPlantFrom(), r.getPlantTo()) && !isBlank(r.getPlantFrom()) && !isBlank(r.getPlantTo()))
            r.addWarning("Divisioni diverse: 309 tra divisioni, verificare che sia voluto");

        if (r.getPostingDate() != null && r.getPostingDate().isAfter(java.time.LocalDate.now()))
            r.addWarning("Data registrazione nel futuro");

        if (r.getUom() != null && !r.getUom().equals(r.getSapUom()))
            r.getMessages().add("UM " + r.getUom() + " inviata a SAP come " + r.getSapUom());
    }

    private void duplicates(List<Rettifica> active)
    {
        Map<String, List<Rettifica>> byKey = new HashMap<>();
        for (Rettifica r : active)
            byKey.computeIfAbsent(r.contentKey(), k -> new ArrayList<>()).add(r);
        for (List<Rettifica> group : byKey.values())
        {
            if (group.size() < 2) continue;
            String righe = group.stream().map(x -> String.valueOf(x.getExcelRow())).collect(Collectors.joining(", "));
            for (Rettifica r : group)
                r.addWarning("Riga identica ad altre (righe " + righe + "): verranno registrate tutte");
        }
    }

    /**
     * Somma le quantita' richieste per stock di partenza e le confronta con la giacenza libera.
     * Restituisce una nota per il riepilogo (null se tutto regolare).
     */
    private String stockCheck(List<Rettifica> active, SapSystem system, AppConfig cfg, ProgressListener progress)
    {
        Map<String, List<Rettifica>> byStock = new LinkedHashMap<>();
        for (Rettifica r : active)
        {
            if (r.getStato() == Stato.ERRORE) continue;
            byStock.computeIfAbsent(r.sourceStockKey(), k -> new ArrayList<>()).add(r);
        }
        if (byStock.isEmpty())
            return null;

        StockService stock = new StockService(new ODataClient(system, cfg.getHttpTimeoutSeconds()));
        int n = 0;
        for (List<Rettifica> group : byStock.values())
        {
            n++;
            Rettifica first = group.get(0);
            if (n % 10 == 1)
                progress.message("Giacenze: " + n + "/" + byStock.size() + "...");

            String righe = group.stream().map(x -> String.valueOf(x.getExcelRow())).collect(Collectors.joining(", "));
            StockService.Stock s;
            try
            {
                s = stock.unrestricted(first.getMaterialFrom(), first.getPlantFrom(), first.getSlocFrom(), first.getBatchFrom(),
                    first.getSalesOrder(), first.getSalesOrderItem());
            }
            catch (SapException e)
            {
                if (e.getHttpStatus() == 401 || e.getHttpStatus() == 403 || e.getHttpStatus() == 404)
                {
                    // servizio non raggiungibile (arrangement mancante?): non ha senso insistere
                    String note = "controllo giacenza NON eseguito: " + e.getMessage();
                    for (Rettifica r : active)
                        if (r.getStato() != Stato.ERRORE)
                            r.addWarning("Giacenza non verificata (API_MATERIAL_STOCK_SRV non disponibile)");
                    return note;
                }
                for (Rettifica r : group)
                    r.addWarning("Giacenza non verificata: " + e.getMessage());
                continue;
            }

            boolean sameUom = group.stream().allMatch(r -> eq(r.getSapUom(), first.getSapUom()));
            if (!sameUom || s.baseUnit != null && !s.baseUnit.equalsIgnoreCase(first.getSapUom()))
            {
                for (Rettifica r : group)
                    r.addWarning("Giacenza libera " + s.quantity.toPlainString() + " " + nz(s.baseUnit)
                        + " in UM di base: confronto non eseguito perche' l'UM della riga e' diversa");
                continue;
            }

            BigDecimal required = group.stream().map(Rettifica::getQuantity).reduce(BigDecimal.ZERO, BigDecimal::add);
            if (s.quantity.compareTo(required) < 0)
            {
                String msg;
                if (s.baseUnit == null)
                    msg = "Nessuna giacenza libera trovata per " + first.getMaterialFrom() + " / " + first.getPlantFrom()
                        + " / mag " + first.getSlocFrom() + " / partita " + nz(first.getBatchFrom())
                        + (first.isSalesOrderStock() ? " / OdV " + first.getSalesOrder() + "/" + first.getSalesOrderItem() : "")
                        + " (richiesto " + required.toPlainString() + ") - " + s.diagnostic;
                else
                    msg = "Giacenza libera insufficiente: disponibile " + s.quantity.toPlainString() + " " + s.baseUnit
                        + ", richiesto " + required.toPlainString()
                        + (group.size() > 1 ? " (somma righe " + righe + ")" : "");
                for (Rettifica r : group)
                    r.addError(msg);
            }
        }
        return null;
    }

    // ------------------------------------------------------------------------

    private static void required(Rettifica r, String value, String field)
    {
        if (isBlank(value))
            r.addError(field + " mancante");
    }

    private static boolean isBlank(String s) { return s == null || s.isEmpty(); }
    private static boolean eq(String a, String b) { return (a == null ? "" : a).equals(b == null ? "" : b); }
    private static String nz(String s) { return s == null ? "" : s; }
}
