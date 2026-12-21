package eOne.rettifiche309.view.managedbeans;

import java.io.IOException;
import java.io.Serializable;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.eclnt.editor.annotations.CCGenClass;
import org.eclnt.jsfserver.base.faces.event.ActionEvent;
import org.eclnt.jsfserver.bufferedcontent.BufferedContentMgr;
import org.eclnt.jsfserver.bufferedcontent.DefaultBufferedContent;
import org.eclnt.jsfserver.defaultscreens.Statusbar;
import org.eclnt.jsfserver.defaultscreens.YESNOPopup;
import org.eclnt.jsfserver.defaultscreens.YESNOPopup.IYesNoListener;
import org.eclnt.jsfserver.elements.events.BaseActionEventUpload;
import org.eclnt.jsfserver.elements.impl.FIXGRIDItem;
import org.eclnt.jsfserver.elements.impl.FIXGRIDListBinding;
import org.eclnt.jsfserver.elements.util.ValidValuesBinding;
import org.eclnt.jsfserver.pagebean.PageBean;
import org.eclnt.jsfserver.polling.LongOperationWithObserverPopup;
import org.eclnt.util.log.IObserver;

import eOne.rettifiche309.config.AppConfig;
import eOne.rettifiche309.config.SapSystem;
import eOne.rettifiche309.excel.ExcelReader;
import eOne.rettifiche309.excel.TemplateWriter;
import eOne.rettifiche309.model.Rettifica;
import eOne.rettifiche309.model.Stato;
import eOne.rettifiche309.service.Poster;
import eOne.rettifiche309.service.Verifier;

/**
 * Dialogo unico: Carica Excel -> Verifica -> Registra -> Scarica esito/log.
 */
@CCGenClass (expressionBase="#{d.Rettifiche309UI}")
public class Rettifiche309UI
    extends PageBean
    implements Serializable
{
    private static final long serialVersionUID = 1L;
    private static final DateTimeFormatter DF = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private static final String XLS = "application/vnd.ms-excel";

    // ------------------------------------------------------------------------
    // inner classes
    // ------------------------------------------------------------------------

    public class GridItem extends FIXGRIDItem implements Serializable
    {
        private static final long serialVersionUID = 1L;
        final Rettifica i_bean;

        public GridItem(Rettifica bean) { i_bean = bean; }

        public Rettifica getBean() { return i_bean; }
        public String getStatoText() { return i_bean.getStato().getText(); }
        public String getStatoColor() { return i_bean.getStato().getColor(); }
        public String getDataText() { return i_bean.getPostingDate() == null ? "" : DF.format(i_bean.getPostingDate()); }
        public String getOrigine() { return join(i_bean.getPlantFrom(), i_bean.getSlocFrom()); }
        public String getDestinazione() { return join(i_bean.getPlantTo(), i_bean.getSlocTo()); }
        public String getQuantitaText() { return i_bean.getQuantity() == null ? "" : i_bean.getQuantity().toPlainString(); }
        public String getDocumento()
        {
            return i_bean.getMaterialDocument() == null ? "" : i_bean.getMaterialDocument() + "/" + i_bean.getMaterialDocumentYear();
        }
        public String getMessaggio() { return i_bean.getMessageText(); }
        public String getOdv()
        {
            return i_bean.isSalesOrderStock() ? i_bean.getSalesOrder() + " / " + (i_bean.getSalesOrderItem() == null ? "" : i_bean.getSalesOrderItem()) : "";
        }

        private String join(String a, String b) { return (a == null ? "" : a) + " / " + (b == null ? "" : b); }
    }

    /** Download di contenuto in memoria (Excel di esito). */
    static class BytesDownload extends DefaultBufferedContent
    {
        private static final long serialVersionUID = 1L;
        private final byte[] i_content;
        private final String i_type;
        BytesDownload(byte[] content, String fileName, String type) { i_content = content; i_type = type; setFileName(fileName); }
        @Override public byte[] getContent() { return i_content; }
        @Override public String getContentType() { return i_type; }
    }

    /** Download del file di log, letto da disco al momento del click. */
    static class FileDownload extends DefaultBufferedContent
    {
        private static final long serialVersionUID = 1L;
        private final String i_path;
        FileDownload(Path path) { i_path = path.toString(); setFileName(path.getFileName().toString()); }
        @Override public byte[] getContent()
        {
            try { return Files.readAllBytes(Path.of(i_path)); }
            catch (IOException e) { return ("Log non leggibile: " + e.getMessage()).getBytes(); }
        }
        @Override public String getContentType() { return "text/plain; charset=UTF-8"; }
    }

    /** Modello Excel vuoto, generato al momento del click. */
    static class TemplateDownload extends DefaultBufferedContent
    {
        private static final long serialVersionUID = 1L;
        TemplateDownload() { setFileName(TemplateWriter.FILE_NAME); }
        @Override public byte[] getContent()
        {
            try { return new TemplateWriter().write(); }
            catch (IOException e) { throw new IllegalStateException("Generazione modello non riuscita: " + e.getMessage(), e); }
        }
        @Override public String getContentType() { return XLS; }
    }

    // ------------------------------------------------------------------------
    // members
    // ------------------------------------------------------------------------

    private final FIXGRIDListBinding<GridItem> m_grid = new FIXGRIDListBinding<>();
    private final ValidValuesBinding m_systemsVvb = new ValidValuesBinding();
    private String m_systemId;
    private String m_operator;
    private Integer m_maxPerDoc = 1;
    private String m_configError;

    private byte[] m_fileContent;
    private String m_fileName;
    private String m_fileHash;
    private List<Rettifica> m_rows = new ArrayList<>();
    private String m_loadInfo;
    private int m_esitoStartCol;

    private boolean m_verified;
    private String m_verifySummary;

    private Poster.RunResult m_lastRun;
    private BytesDownload m_esitoDownload;
    private FileDownload m_logDownload;
    private TemplateDownload m_templateDownload;

    /** Errore avvenuto nel thread dell'operazione lunga, mostrato al termine. */
    private transient Throwable m_asyncError;
    private transient Verifier.Summary m_asyncSummary;

    // ------------------------------------------------------------------------
    // constructors & initialization
    // ------------------------------------------------------------------------

    public Rettifiche309UI()
    {
        try
        {
            AppConfig cfg = AppConfig.reload();
            m_maxPerDoc = cfg.getMaxItemsDefault();
            for (SapSystem s : cfg.getSystems())
                m_systemsVvb.addValidValue(s.getId(), s.getId() + " - " + s.getName() + (s.isProductive() ? "  [PRODUTTIVO]" : ""));
            // default: primo sistema NON produttivo, per prudenza
            m_systemId = cfg.getSystems().stream().filter(s -> !s.isProductive()).map(SapSystem::getId)
                .findFirst().orElse(cfg.getSystems().get(0).getId());
        }
        catch (RuntimeException e)
        {
            m_configError = "Configurazione non valida: " + e.getMessage();
        }
    }

    public String getPageName() { return "/eOne/rettifiche309/ui/rettifiche309.xml"; }
    public String getRootExpressionUsedInPage() { return "#{d.Rettifiche309UI}"; }

    // ------------------------------------------------------------------------
    // properties
    // ------------------------------------------------------------------------

    public FIXGRIDListBinding<GridItem> getGrid() { return m_grid; }
    public ValidValuesBinding getSystemsVvb() { return m_systemsVvb; }

    public String getSystemId() { return m_systemId; }
    public void setSystemId(String value)
    {
        if (!Objects.equals(value, m_systemId))
        {
            m_systemId = value;
            invalidateVerification();
        }
    }

    public String getOperator() { return m_operator; }
    public void setOperator(String value) { m_operator = value == null ? null : value.trim(); }

    /** Numero massimo di posizioni (righe) per documento materiale: 1..999, default 1. */
    public Integer getMaxPerDoc() { return m_maxPerDoc; }
    public void setMaxPerDoc(Integer value) { m_maxPerDoc = value; }

    /** Testo di aiuto accanto al campo, con il massimo da configurazione. */
    public String getMaxPerDocHint()
    {
        return "1 = un documento per riga (max " + maxPerDocLimit() + ")";
    }

    private int maxPerDocLimit()
    {
        return m_configError == null ? AppConfig.get().getMaxItemsLimit() : 1;
    }

    public String getConfigError() { return m_configError; }
    public boolean getRenderedConfigError() { return m_configError != null; }

    public boolean getProductive()
    {
        SapSystem s = currentSystem();
        return s != null && s.isProductive();
    }

    public String getFileInfo()
    {
        if (m_fileName == null) return "Nessun file caricato";
        return m_fileName + " - " + m_loadInfo;
    }

    public String getVerifyInfo()
    {
        if (m_fileName == null) return "";
        if (!m_verified) return "Verifica non eseguita";
        return "Verifica: " + m_verifySummary;
    }

    public String getRunInfo()
    {
        if (m_lastRun == null) return "";
        return "Ultima esecuzione " + m_lastRun.runId + ": " + m_lastRun + " - log: " + m_lastRun.logFile;
    }

    public boolean getEnabledVerify() { return m_configError == null && !m_rows.isEmpty(); }
    public boolean getEnabledRegister() { return m_verified && Poster.countRegistrabili(m_rows) > 0; }

    public String getTemplateUrl()
    {
        if (m_templateDownload == null)
        {
            m_templateDownload = new TemplateDownload();
            BufferedContentMgr.add(m_templateDownload);
        }
        return m_templateDownload.getURL();
    }

    public String getEsitoUrl() { return m_esitoDownload == null ? null : m_esitoDownload.getURL(); }
    public String getLogUrl() { return m_logDownload == null ? null : m_logDownload.getURL(); }
    public boolean getRenderedDownloads() { return m_lastRun != null; }

    // ------------------------------------------------------------------------
    // actions
    // ------------------------------------------------------------------------

    public void onUpload(ActionEvent event)
    {
        if (!(event instanceof BaseActionEventUpload))
            return;
        BaseActionEventUpload up = (BaseActionEventUpload) event;
        byte[] content = up.getHexBytes();
        String name = up.getClientFileName();

        ExcelReader.Result r;
        try
        {
            r = new ExcelReader().read(content);
        }
        catch (IOException | RuntimeException e)
        {
            Statusbar.outputError("Lettura Excel non riuscita", e.getMessage());
            return;
        }

        m_fileContent = content;
        m_fileName = name;
        m_fileHash = Poster.sha256(content);
        m_rows = r.rows;
        m_esitoStartCol = r.esitoStartCol;
        m_lastRun = null;
        removeDownloads();
        m_verified = false;
        m_verifySummary = null;

        long parseErr = m_rows.stream().filter(Rettifica::hasParseErrors).count();
        long stockE = m_rows.stream().filter(Rettifica::isSalesOrderStock).count();
        m_loadInfo = m_rows.size() + " righe"
            + (r.isEsitoFile ? " (Excel di esito: " + r.lockedRows + " gia' trattate, saltate)" : "")
            + (stockE > 0 ? ", di cui " + stockE + " su stock per ordine cliente (E)" : "")
            + (parseErr > 0 ? ", " + parseErr + " con errori di lettura" : "");
        refreshGrid();

        if (m_rows.isEmpty())
            Statusbar.outputWarning("Il file non contiene righe da elaborare");
        else
            Statusbar.outputSuccess("Caricate " + m_rows.size() + " righe da " + name + ". Eseguire la verifica.");
    }

    public void onVerify(ActionEvent event)
    {
        final SapSystem system = currentSystem();
        if (system == null || m_rows.isEmpty())
            return;

        final List<Rettifica> rows = m_rows;
        m_asyncError = null;
        m_asyncSummary = null;
        final IObserver observer = LongOperationWithObserverPopup.prepare("Verifica su " + system.getId());
        LongOperationWithObserverPopup.run(
            () ->
            {
                try
                {
                    m_asyncSummary = new Verifier().verify(rows, system, observer::addMessage);
                }
                catch (Throwable t)
                {
                    m_asyncError = t;
                }
            },
            () ->
            {
                refreshGrid();
                if (m_asyncError != null)
                {
                    m_verified = false;
                    Statusbar.outputError("Verifica non riuscita", String.valueOf(m_asyncError));
                    return;
                }
                m_verified = true;
                m_verifySummary = m_asyncSummary.toString();
                if (m_asyncSummary.errori > 0 || m_asyncSummary.avvisi > 0)
                    Statusbar.outputWarning("Verifica completata: " + m_verifySummary);
                else
                    Statusbar.outputSuccess("Verifica completata: " + m_verifySummary);
            });
    }

    public void onRegister(ActionEvent event)
    {
        final SapSystem system = currentSystem();
        if (system == null || !m_verified)
        {
            Statusbar.outputError("Eseguire prima la verifica");
            return;
        }
        if (m_operator == null || m_operator.isEmpty())
        {
            Statusbar.outputError("Indicare l'operatore (viene scritto nel log)");
            return;
        }
        if (m_maxPerDoc == null || m_maxPerDoc < 1 || m_maxPerDoc > maxPerDocLimit())
        {
            Statusbar.outputError("Max movimenti per documento: indicare un valore da 1 a " + maxPerDocLimit());
            return;
        }
        long n = Poster.countRegistrabili(m_rows);
        long err = m_rows.stream().filter(r -> r.getStato() == Stato.ERRORE).count();
        String text = "Registrare " + n + " movimenti 309 "
            + (m_maxPerDoc == 1 ? "(un documento per riga)" : "(fino a " + m_maxPerDoc + " per documento, raggruppati per data)")
            + " sul sistema\n\n"
            + system.describe() + "\n\n"
            + (err > 0 ? err + " righe in errore NON verranno inviate.\n\n" : "")
            + (system.isProductive() ? "ATTENZIONE: SISTEMA PRODUTTIVO.\n\n" : "")
            + "L'operazione non e' annullabile da questo programma.";
        YESNOPopup.createInstance("Conferma registrazione", text, new IYesNoListener()
        {
            @Override public void reactOnYes() { startPosting(system); }
            @Override public void reactOnNo() { }
        });
    }

    private void startPosting(final SapSystem system)
    {
        final Poster.RunInput in = new Poster.RunInput();
        in.system = system;
        in.rows = m_rows;
        in.originalFile = m_fileContent;
        in.originalFileName = m_fileName;
        in.fileSha256 = m_fileHash;
        in.operator = m_operator;
        in.verifySummary = m_verifySummary;
        in.maxItemsPerDocument = m_maxPerDoc;
        in.esitoStartCol = m_esitoStartCol;

        final Poster.RunResult[] holder = new Poster.RunResult[1];
        m_asyncError = null;
        final IObserver observer = LongOperationWithObserverPopup.prepare("Registrazione 309 su " + system.getId());
        LongOperationWithObserverPopup.run(
            () ->
            {
                try
                {
                    holder[0] = new Poster().run(in, observer::addMessage);
                }
                catch (Throwable t)
                {
                    m_asyncError = t;
                }
            },
            () ->
            {
                // dopo una registrazione si riparte dalla verifica (eventuali righe rimaste vanno ricontrollate)
                m_verified = false;
                refreshGrid();
                if (m_asyncError != null)
                {
                    Statusbar.outputAlert("Registrazione interrotta da un errore: " + m_asyncError
                        + "\nControllare il log nella cartella " + AppConfig.get().getLogDir(), "Errore");
                    return;
                }
                m_lastRun = holder[0];
                prepareDownloads();
                if (m_lastRun.incerte > 0 || m_lastRun.abortReason != null)
                    Statusbar.outputAlert(m_lastRun.toString()
                        + "\n\nLe righe con esito incerto vanno controllate in SAP (testo testata del documento) prima di ripresentarle.",
                        "Registrazione con anomalie");
                else if (m_lastRun.erroriSap > 0)
                    Statusbar.outputWarning(m_lastRun.toString());
                else
                    Statusbar.outputSuccess(m_lastRun.toString());
            });
    }

    // ------------------------------------------------------------------------
    // private usage
    // ------------------------------------------------------------------------

    private SapSystem currentSystem()
    {
        if (m_configError != null || m_systemId == null) return null;
        return AppConfig.get().getSystem(m_systemId);
    }

    private void invalidateVerification()
    {
        m_verified = false;
        m_verifySummary = null;
        for (Rettifica r : m_rows)
            if (r.getStato() == Stato.OK || r.getStato() == Stato.AVVISO || r.getStato() == Stato.ERRORE)
                r.resetVerification();
        refreshGrid();
    }

    private void refreshGrid()
    {
        m_grid.getItems().clear();
        for (Rettifica r : m_rows)
            m_grid.getItems().add(new GridItem(r));
    }

    private void prepareDownloads()
    {
        removeDownloads();
        if (m_lastRun.esitoContent != null)
        {
            m_esitoDownload = new BytesDownload(m_lastRun.esitoContent, "309_" + m_lastRun.runId + "_esito.xls", XLS);
            BufferedContentMgr.add(m_esitoDownload);
        }
        if (m_lastRun.logFile != null)
        {
            m_logDownload = new FileDownload(Path.of(m_lastRun.logFile));
            BufferedContentMgr.add(m_logDownload);
        }
    }

    private void removeDownloads()
    {
        if (m_esitoDownload != null) BufferedContentMgr.remove(m_esitoDownload);
        if (m_logDownload != null) BufferedContentMgr.remove(m_logDownload);
        m_esitoDownload = null;
        m_logDownload = null;
    }
}
