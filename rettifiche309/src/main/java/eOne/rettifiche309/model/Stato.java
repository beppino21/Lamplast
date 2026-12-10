package eOne.rettifiche309.model;

/** Stato di una riga dell'Excel lungo il ciclo Carica -> Verifica -> Registra. */
public enum Stato
{
    DA_VERIFICARE   ("Da verificare",   false, "#606060"),
    OK              ("OK",              true,  "#1a7f37"),
    AVVISO          ("Avviso",          true,  "#b26b00"),
    ERRORE          ("Errore",          false, "#c00000"),
    REGISTRATA      ("Registrata",      false, "#1a7f37"),
    ERRORE_SAP      ("Errore SAP",      false, "#c00000"),
    /** Timeout o errore di comunicazione dopo l'invio: il documento POTREBBE esistere in SAP. */
    INCERTO         ("Esito incerto",   false, "#c00000"),
    /** Riga gia' registrata in un'esecuzione precedente (letta dall'Excel di esito). */
    GIA_REGISTRATA  ("Gia' registrata", false, "#606060");

    private final String m_text;
    private final boolean m_registrabile;
    private final String m_color;

    Stato(String text, boolean registrabile, String color)
    {
        m_text = text;
        m_registrabile = registrabile;
        m_color = color;
    }

    public String getText() { return m_text; }
    /** Solo le righe OK e AVVISO vengono inviate a SAP. */
    public boolean isRegistrabile() { return m_registrabile; }
    public String getColor() { return m_color; }

    /** Riconosce lo stato scritto nella colonna "Esito" di un Excel di esito precedente. */
    public static Stato fromEsitoText(String text)
    {
        if (text == null) return null;
        String t = text.trim();
        for (Stato s : values())
            if (s.m_text.equalsIgnoreCase(t))
                return s;
        return null;
    }
}
