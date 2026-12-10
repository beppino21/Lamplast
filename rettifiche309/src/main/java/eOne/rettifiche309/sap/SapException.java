package eOne.rettifiche309.sap;

/**
 * Errore restituito da SAP (risposta HTTP non OK) oppure errore di comunicazione.
 *
 * {@link #isUncertain()} = true quando la richiesta di scrittura potrebbe essere
 * arrivata a SAP ma non abbiamo la risposta (timeout, connessione caduta):
 * in quel caso il documento POTREBBE esistere e la riga NON va reinviata alla cieca.
 */
public class SapException extends Exception
{
    private static final long serialVersionUID = 1L;

    private final int m_httpStatus;
    private final boolean m_uncertain;

    public SapException(int httpStatus, String message)
    {
        super(message);
        m_httpStatus = httpStatus;
        m_uncertain = false;
    }

    public SapException(String message, Throwable cause, boolean uncertain)
    {
        super(message, cause);
        m_httpStatus = -1;
        m_uncertain = uncertain;
    }

    public int getHttpStatus() { return m_httpStatus; }
    public boolean isUncertain() { return m_uncertain; }
}
