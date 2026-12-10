package eOne.rettifiche309.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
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
 * Registrazione: un documento materiale per ogni riga OK/AVVISO.
 * Scrive il log riga per riga e, alla fine, l'Excel di esito nella cartella log.
 */
public class Poster
{
    private static final DateTimeFormatter RUN_ID = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");
    private static final DateTimeFormatter HDR_TS = DateTimeFormatter.ofPattern("yyMMddHHmmss");

    /** Dopo questo numero di errori di comunicazione consecutivi l'esecuzione si ferma. */
    private static final int MAX_CONSECUTIVE_COMM_ERRORS = 3;

    public static class RunInput
    {
        public SapSystem system;
        public List<Rettifica> rows;
        public byte[] originalFile;
        public String originalFileName;
        public String fileSha256;
        public String operator;
        public String verifySummary;
    }

    public static class RunResult implements java.io.Serializable
    {
        private static final long serialVersionUID = 1L;
        public String runId;
        public String logFile;
        public String esitoFile;
        public byte[] esitoContent;
        public int registrate, erroriSap, incerte, nonInviate;
        public String abortReason;

        @Override
        public String toString()
        {
            return "Registrate " + registrate + ", errori SAP " + erroriSap
                + (incerte > 0 ? ", ESITO INCERTO " + incerte : "")
                + (nonInviate > 0 ? ", non inviate " + nonInviate : "")
                + (abortReason != null ? " - INTERROTTA: " + abortReason : "");
        }
    }

    public RunResult run(RunInput in, ProgressListener progress) throws IOException
    {
        AppConfig cfg = AppConfig.get();
        RunResult res = new RunResult();
        LocalDateTime start = LocalDateTime.now();
        res.runId = RUN_ID.format(start);
        String hdrStamp = HDR_TS.format(start);

        List<Rettifica> todo = in.rows.stream().filter(r -> r.getStato().isRegistrabile()).collect(Collectors.toList());

        try (RunLogger log = new RunLogger(cfg.getLogDir(), res.runId))
        {
            res.logFile = log.getFile().toString();
            log.separator();
            log.line("RETTIFICHE 309 - esecuzione " + res.runId);
            log.line("Operatore       : " + in.operator);
            log.line("Utente OS/host  : " + System.getProperty("user.name") + " @ " + hostName());
            log.line("Sistema SAP     : " + in.system.describe());
            log.line("File            : " + in.originalFileName);
            log.line("SHA-256 file    : " + in.fileSha256);
            log.line("Righe nel file  : " + in.rows.size() + " - da registrare: " + todo.size());
            log.line("Esito verifica  : " + in.verifySummary);
            log.line("Testo testata   : " + cfg.getHeaderTextPrefix() + " " + hdrStamp + " r<riga Excel>");
            log.separator();

            MaterialDocumentService mdoc = new MaterialDocumentService(new ODataClient(in.system, cfg.getHttpTimeoutSeconds()));
            int n = 0;
            int consecutiveCommErrors = 0;

            for (Rettifica r : todo)
            {
                n++;
                r.setHeaderText(headerText(cfg.getHeaderTextPrefix(), hdrStamp, r.getExcelRow()));
                String prefix = String.format("Riga %4d [%d/%d] %s", r.getExcelRow(), n, todo.size(), r.describe());

                try
                {
                    MaterialDocumentService.Posted p = mdoc.post309(r);
                    r.markPosted(p.materialDocument, p.year, LocalDateTime.now());
                    res.registrate++;
                    consecutiveCommErrors = 0;
                    log.line(prefix + " => OK doc. " + p.materialDocument + "/" + p.year);
                    progress.message("Riga " + r.getExcelRow() + ": OK " + p.materialDocument);
                }
                catch (SapException e)
                {
                    if (e.isUncertain())
                    {
                        r.markUncertain(e.getMessage() + " - cercare in SAP il documento con testo testata '"
                            + r.getHeaderText() + "' prima di ripresentare la riga", LocalDateTime.now());
                        res.incerte++;
                        consecutiveCommErrors++;
                        log.line(prefix + " => ESITO INCERTO: " + e.getMessage() + " [testo testata " + r.getHeaderText() + "]");
                        log.line("      payload: " + MaterialDocumentService.buildPayload(r));
                    }
                    else
                    {
                        r.markSapError(e.getMessage(), LocalDateTime.now());
                        res.erroriSap++;
                        consecutiveCommErrors = e.getHttpStatus() < 0 ? consecutiveCommErrors + 1 : 0;
                        log.line(prefix + " => ERRORE: " + e.getMessage());
                        log.line("      payload: " + MaterialDocumentService.buildPayload(r));
                    }
                    progress.message("Riga " + r.getExcelRow() + ": " + r.getStato().getText());

                    if (e.getHttpStatus() == 401)
                        res.abortReason = "utente di comunicazione non autorizzato (HTTP 401)";
                    else if (consecutiveCommErrors >= MAX_CONSECUTIVE_COMM_ERRORS)
                        res.abortReason = MAX_CONSECUTIVE_COMM_ERRORS + " errori di comunicazione consecutivi";
                }
                catch (RuntimeException e)
                {
                    // errore imprevisto lato nostro: non sappiamo a che punto si e' fermata la richiesta
                    r.markUncertain("Errore imprevisto: " + e, LocalDateTime.now());
                    res.incerte++;
                    log.line(prefix + " => ESITO INCERTO (errore imprevisto): " + e);
                    res.abortReason = "errore imprevisto: " + e;
                }

                if (res.abortReason != null)
                {
                    log.line("ESECUZIONE INTERROTTA: " + res.abortReason);
                    break;
                }
            }

            res.nonInviate = (int) todo.stream().filter(r -> r.getStato().isRegistrabile()).count();

            log.separator();
            log.line("RIEPILOGO: " + res);
            if (res.incerte > 0)
                log.line("ATTENZIONE: righe con esito incerto - verificare in SAP per testo testata prima di ripresentarle");

            // Excel di esito: sempre, anche se l'esecuzione si e' interrotta
            try
            {
                res.esitoContent = new EsitoWriter().write(in.originalFile, in.rows);
                Path esito = cfg.getLogDir().resolve("309_" + res.runId + "_esito.xlsx");
                Files.write(esito, res.esitoContent);
                res.esitoFile = esito.toString();
                log.line("Excel di esito  : " + res.esitoFile);
            }
            catch (IOException | RuntimeException e)
            {
                log.line("ERRORE scrittura Excel di esito: " + e + " - fa fede il presente log");
            }
            log.separator();
        }
        return res;
    }

    /** Max 25 caratteri (MaterialDocumentHeaderText). Es. "R309 261210174012 r123". */
    static String headerText(String prefix, String stamp, int row)
    {
        String s = prefix + " " + stamp + " r" + row;
        if (s.length() > 25)
            s = stamp + " r" + row;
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
