package eOne.rettifiche309.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import eOne.rettifiche309.config.AppConfig;
import eOne.rettifiche309.config.SapSystem;
import eOne.rettifiche309.excel.EsitoWriter;
import eOne.rettifiche309.log.RunLogger;
import eOne.rettifiche309.model.Rettifica;
import eOne.rettifiche309.sap.MaterialDocumentService;
import eOne.rettifiche309.sap.ODataClient;
import eOne.rettifiche309.sap.SapException;

/**
 * Registrazione delle righe OK/AVVISO.
 *
 * Le righe vengono raggruppate per data di registrazione (nell'ordine dell'Excel) e spezzate
 * in documenti di al massimo {@link RunInput#maxItemsPerDocument} posizioni.
 *
 * Un documento con piu' posizioni e' "tutto o niente". Se SAP lo rifiuta con un errore
 * applicativo (nulla e' stato registrato), le sue righe vengono ritentate una per una,
 * cosi' una riga sbagliata non blocca le altre.
 *
 * Scrive il log riga per riga e, alla fine, l'Excel di esito nella cartella log.
 */
public class Poster
{
    private static final DateTimeFormatter RUN_ID = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");
    private static final DateTimeFormatter HDR_TS = DateTimeFormatter.ofPattern("yyMMddHHmmss");

    /** Dopo questo numero di errori di comunicazione consecutivi l'esecuzione si ferma. */
    private static final int MAX_CONSECUTIVE_COMM_ERRORS = 3;

    public static final int MAX_ITEMS_LIMIT = 999;

    public static class RunInput
    {
        public SapSystem system;
        public List<Rettifica> rows;
        public byte[] originalFile;
        public String originalFileName;
        public String fileSha256;
        public String operator;
        public String verifySummary;
        /** 1..999, default 1 = un documento per riga. */
        public int maxItemsPerDocument = 1;
        /** Da ExcelReader.Result: dove scrivere le colonne di esito. */
        public int esitoStartCol;
    }

    public static class RunResult implements java.io.Serializable
    {
        private static final long serialVersionUID = 1L;
        public String runId;
        public String logFile;
        public String esitoFile;
        public byte[] esitoContent;
        public int documenti, registrate, erroriSap, incerte, nonInviate;
        public String abortReason;

        @Override
        public String toString()
        {
            return "Registrate " + registrate + " righe in " + documenti + " documenti, errori SAP " + erroriSap
                + (incerte > 0 ? ", ESITO INCERTO " + incerte : "")
                + (nonInviate > 0 ? ", non inviate " + nonInviate : "")
                + (abortReason != null ? " - INTERROTTA: " + abortReason : "");
        }
    }

    private enum Outcome { OK, BUSINESS_ERROR, ERROR, UNCERTAIN }

    // stato dell'esecuzione corrente
    private RunLogger m_log;
    private RunResult m_res;
    private MaterialDocumentService m_mdoc;
    private ProgressListener m_progress;
    private int m_consecutiveCommErrors;

    public RunResult run(RunInput in, ProgressListener progress) throws IOException
    {
        AppConfig cfg = AppConfig.get();
        int max = Math.max(1, Math.min(MAX_ITEMS_LIMIT, in.maxItemsPerDocument));
        m_res = new RunResult();
        m_progress = progress;
        m_consecutiveCommErrors = 0;
        LocalDateTime start = LocalDateTime.now();
        m_res.runId = RUN_ID.format(start);
        String stamp = HDR_TS.format(start);
        String prefix = cfg.getHeaderTextPrefix();

        List<Rettifica> todo = in.rows.stream().filter(r -> r.getStato().isRegistrabile()).collect(Collectors.toList());
        List<List<Rettifica>> documents = buildDocuments(todo, max);

        try (RunLogger log = new RunLogger(cfg.getLogDir(), m_res.runId))
        {
            m_log = log;
            m_res.logFile = log.getFile().toString();
            log.separator();
            log.line("RETTIFICHE 309 - esecuzione " + m_res.runId);
            log.line("Operatore       : " + in.operator);
            log.line("Utente OS/host  : " + System.getProperty("user.name") + " @ " + hostName());
            log.line("Sistema SAP     : " + in.system.describe());
            log.line("File            : " + in.originalFileName);
            log.line("SHA-256 file    : " + in.fileSha256);
            log.line("Righe nel file  : " + in.rows.size() + " - da registrare: " + todo.size());
            log.line("Esito verifica  : " + in.verifySummary);
            log.line("Max pos./doc.   : " + max + " - documenti previsti: " + documents.size());
            log.line("Testo testata   : " + prefix + " " + stamp + " d<n. documento>  (r<riga Excel> se documento di una riga)");
            log.separator();

            m_mdoc = new MaterialDocumentService(new ODataClient(in.system, cfg.getHttpTimeoutSeconds()));

            int seq = 0;
            for (List<Rettifica> doc : documents)
            {
                seq++;
                String ht = doc.size() == 1
                    ? headerText(prefix, stamp, "r" + doc.get(0).getExcelRow())
                    : headerText(prefix, stamp, "d" + seq);
                String label = String.format("Documento %d/%d (%d pos., data %s)", seq, documents.size(), doc.size(),
                    doc.get(0).getPostingDate());

                Outcome o = postDocument(doc, ht, label);

                if (o == Outcome.BUSINESS_ERROR && doc.size() > 1 && m_res.abortReason == null)
                {
                    // il documento e' stato rifiutato per intero: nulla e' registrato, si ritenta riga per riga
                    log.line("      documento rifiutato per intero: ritento le " + doc.size() + " righe una per una");
                    progress.message("Documento " + seq + " rifiutato: ritento riga per riga...");
                    for (Rettifica r : doc)
                    {
                        postDocument(Collections.singletonList(r), headerText(prefix, stamp, "r" + r.getExcelRow()),
                            "  singola");
                        if (m_res.abortReason != null) break;
                    }
                }

                if (m_res.abortReason != null)
                {
                    log.line("ESECUZIONE INTERROTTA: " + m_res.abortReason);
                    break;
                }
            }

            m_res.nonInviate = (int) todo.stream().filter(r -> r.getStato().isRegistrabile()).count();

            log.separator();
            log.line("RIEPILOGO: " + m_res);
            if (m_res.incerte > 0)
                log.line("ATTENZIONE: righe con esito incerto - verificare in SAP per testo testata prima di ripresentarle");

            // Excel di esito: sempre, anche se l'esecuzione si e' interrotta
            try
            {
                m_res.esitoContent = new EsitoWriter().write(in.originalFile, in.rows, in.esitoStartCol);
                Path esito = cfg.getLogDir().resolve("309_" + m_res.runId + "_esito.xlsx");
                Files.write(esito, m_res.esitoContent);
                m_res.esitoFile = esito.toString();
                log.line("Excel di esito  : " + m_res.esitoFile);
            }
            catch (IOException | RuntimeException e)
            {
                log.line("ERRORE scrittura Excel di esito: " + e + " - fa fede il presente log");
            }
            log.separator();
        }
        finally
        {
            m_log = null;
            m_mdoc = null;
        }
        return m_res;
    }

    /**
     * Invia un documento, aggiorna le righe, scrive il log. Non lancia eccezioni SAP.
     * BUSINESS_ERROR = SAP ha rifiutato il documento (HTTP 4xx tranne 401): nulla registrato.
     */
    private Outcome postDocument(List<Rettifica> doc, String headerText, String label)
    {
        for (Rettifica r : doc)
            r.setHeaderText(headerText);
        m_log.line(label + " [testo testata " + headerText + "]");
        for (Rettifica r : doc)
            m_log.line(String.format("      riga %4d  %s", r.getExcelRow(), r.describe()));

        try
        {
            MaterialDocumentService.Posted p = m_mdoc.post309(doc, headerText);
            LocalDateTime now = LocalDateTime.now();
            for (Rettifica r : doc)
                r.markPosted(p.materialDocument, p.year, now);
            m_res.documenti++;
            m_res.registrate += doc.size();
            m_consecutiveCommErrors = 0;
            m_log.line("      => OK doc. " + p.materialDocument + "/" + p.year);
            m_progress.message("Doc. " + p.materialDocument + ": " + doc.size() + " righe registrate");
            return Outcome.OK;
        }
        catch (SapException e)
        {
            LocalDateTime now = LocalDateTime.now();
            Outcome o;
            if (e.isUncertain())
            {
                for (Rettifica r : doc)
                    r.markUncertain(e.getMessage() + " - cercare in SAP il documento con testo testata '"
                        + headerText + "' prima di ripresentare la riga", now);
                m_res.incerte += doc.size();
                m_consecutiveCommErrors++;
                m_log.line("      => ESITO INCERTO: " + e.getMessage());
                o = Outcome.UNCERTAIN;
            }
            else
            {
                String msg = doc.size() > 1 ? "Documento rifiutato: " + e.getMessage() : e.getMessage();
                for (Rettifica r : doc)
                    r.markSapError(msg, now);
                boolean business = e.getHttpStatus() >= 400 && e.getHttpStatus() < 500 && e.getHttpStatus() != 401;
                // le righe di un documento che verra' ritentato non si contano qui
                if (!(business && doc.size() > 1))
                    m_res.erroriSap += doc.size();
                m_consecutiveCommErrors = e.getHttpStatus() < 0 ? m_consecutiveCommErrors + 1 : 0;
                m_log.line("      => ERRORE: " + e.getMessage());
                o = business ? Outcome.BUSINESS_ERROR : Outcome.ERROR;
            }
            m_log.line("      payload: " + MaterialDocumentService.buildPayload(doc, headerText));

            if (e.getHttpStatus() == 401)
                m_res.abortReason = "utente di comunicazione non autorizzato (HTTP 401)";
            else if (m_consecutiveCommErrors >= MAX_CONSECUTIVE_COMM_ERRORS)
                m_res.abortReason = MAX_CONSECUTIVE_COMM_ERRORS + " errori di comunicazione consecutivi";

            // un documento multiplo in errore NON applicativo (5xx, comunicazione): le righe restano in errore
            if (o == Outcome.ERROR && doc.size() > 1)
                m_log.line("      (errore non applicativo: le righe non vengono ritentate singolarmente)");
            return o;
        }
        catch (RuntimeException e)
        {
            // errore imprevisto lato nostro: non sappiamo a che punto si e' fermata la richiesta
            LocalDateTime now = LocalDateTime.now();
            for (Rettifica r : doc)
                r.markUncertain("Errore imprevisto: " + e, now);
            m_res.incerte += doc.size();
            m_log.line("      => ESITO INCERTO (errore imprevisto): " + e);
            m_res.abortReason = "errore imprevisto: " + e;
            return Outcome.UNCERTAIN;
        }
    }

    /**
     * Raggruppa per data di registrazione (stessa testata) mantenendo l'ordine dell'Excel,
     * poi spezza in blocchi di al massimo max righe.
     */
    static List<List<Rettifica>> buildDocuments(List<Rettifica> todo, int max)
    {
        Map<LocalDate, List<Rettifica>> byDate = new LinkedHashMap<>();
        for (Rettifica r : todo)
            byDate.computeIfAbsent(r.getPostingDate(), k -> new ArrayList<>()).add(r);

        List<List<Rettifica>> docs = new ArrayList<>();
        for (List<Rettifica> group : byDate.values())
            for (int i = 0; i < group.size(); i += max)
                docs.add(new ArrayList<>(group.subList(i, Math.min(i + max, group.size()))));
        return docs;
    }

    /** Max 25 caratteri (MaterialDocumentHeaderText). Es. "R309 261211100112 d12". */
    static String headerText(String prefix, String stamp, String suffix)
    {
        String s = prefix + " " + stamp + " " + suffix;
        if (s.length() > 25)
            s = stamp + " " + suffix;
        return s;
    }

    private static String hostName()
    {
        try { return java.net.InetAddress.getLocalHost().getHostName(); }
        catch (Exception e) { return "?"; }
    }

    /** Usato anche dalla UI per mostrare/loggare l'impronta del file caricato. */
    public static String sha256(byte[] content)
    {
        try
        {
            byte[] h = java.security.MessageDigest.getInstance("SHA-256").digest(content);
            StringBuilder sb = new StringBuilder();
            for (byte b : h) sb.append(String.format("%02x", b));
            return sb.toString();
        }
        catch (java.security.NoSuchAlgorithmException e)
        {
            throw new IllegalStateException(e);
        }
    }

    /** Righe bloccate dall'esecuzione precedente non vengono contate tra le registrabili. */
    public static long countRegistrabili(List<Rettifica> rows)
    {
        return rows.stream().filter(r -> r.getStato().isRegistrabile()).count();
    }
}
