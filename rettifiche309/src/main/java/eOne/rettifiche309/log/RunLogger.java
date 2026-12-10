package eOne.rettifiche309.log;

import java.io.BufferedWriter;
import java.io.Closeable;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * File di log di un'esecuzione. Ogni riga viene scritta e subito "flushata":
 * se Tomcat si ferma a meta', il log contiene tutto quello che e' stato inviato a SAP.
 */
public class RunLogger implements Closeable
{
    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final Path m_file;
    private final BufferedWriter m_out;

    public RunLogger(Path dir, String runId) throws IOException
    {
        Files.createDirectories(dir);
        m_file = dir.resolve("309_" + runId + ".log");
        m_out = Files.newBufferedWriter(m_file, StandardCharsets.UTF_8,
            StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }

    public Path getFile() { return m_file; }

    public synchronized void line(String text)
    {
        try
        {
            m_out.write(TS.format(LocalDateTime.now()));
            m_out.write("  ");
            m_out.write(text);
            m_out.newLine();
            m_out.flush();
        }
        catch (IOException e)
        {
            // il log e' la traccia dell'operazione: se non si riesce a scrivere, meglio fermarsi
            throw new IllegalStateException("Impossibile scrivere il log " + m_file + ": " + e.getMessage(), e);
        }
    }

    public void separator()
    {
        line("------------------------------------------------------------------------------------------");
    }

    @Override
    public synchronized void close()
    {
        try { m_out.close(); }
        catch (IOException ignore) { }
    }
}
