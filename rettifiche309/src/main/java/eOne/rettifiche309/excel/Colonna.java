package eOne.rettifiche309.excel;

/**
 * Colonne del modello Excel. Il programma le riconosce dal NOME dell'intestazione,
 * non dalla posizione: l'ordine delle colonne nel file e' libero.
 *
 * L'ordine dell'enum e' quello usato per generare il template.
 */
public enum Colonna
{
    DATA          ("Data registrazione",        true,  Tipo.DATA,
                   "Data con cui registrare il documento materiale in SAP. Formato gg.mm.aaaa."),
    MAT_ORIGINE   ("Materiale origine",         true,  Tipo.TESTO,
                   "Codice del materiale dal quale viene prelevata la quantità."),
    MAT_DEST      ("Materiale destinazione",    true,  Tipo.TESTO,
                   "Codice del materiale che riceve la quantità."),
    DIV_ORIGINE   ("Divisione di partenza",     true,  Tipo.TESTO,
                   "Divisione SAP di origine (Plant)."),
    MAG_ORIGINE   ("Magazzino di partenza",     true,  Tipo.TESTO,
                   "Magazzino SAP di origine (Storage Location)."),
    DIV_DEST      ("Divisione di destinazione", true,  Tipo.TESTO,
                   "Divisione SAP di destinazione (Plant)."),
    MAG_DEST      ("Magazzino di destinazione", true,  Tipo.TESTO,
                   "Magazzino SAP di destinazione (Storage Location)."),
    PARTITA_ORIG  ("Partita di partenza",       true,  Tipo.TESTO,
                   "Partita del materiale di origine. Vuota se il materiale non è gestito a partite."),
    PARTITA_DEST  ("Partita di destinazione",   true,  Tipo.TESTO,
                   "Partita del materiale di destinazione. Può coincidere con quella di partenza, se previsto dal processo."),
    QUANTITA      ("Quantità",                  true,  Tipo.NUMERO,
                   "Quantità da trasferire, sempre positiva."),
    UM            ("UM",                        true,  Tipo.TESTO,
                   "Unità di misura di inserimento, ad esempio PZ o KG."),
    ORDINE_CLIENTE("Ordine cliente",            false, Tipo.TESTO,
                   "Solo per stock per ordine cliente (stock speciale E): numero dell'ordine. Vuoto = stock libero. "
                   + "Vale per origine e destinazione (il 309 non cambia ordine)."),
    POS_ODV       ("Posizione OdV",             false, Tipo.TESTO,
                   "Solo per stock speciale E: posizione dell'ordine cliente. Da compilare insieme a Ordine cliente.");

    public enum Tipo { TESTO, DATA, NUMERO }

    private final String m_header;
    private final boolean m_obbligatoria;
    private final Tipo m_tipo;
    private final String m_descrizione;

    Colonna(String header, boolean obbligatoria, Tipo tipo, String descrizione)
    {
        m_header = header;
        m_obbligatoria = obbligatoria;
        m_tipo = tipo;
        m_descrizione = descrizione;
    }

    public String getHeader() { return m_header; }
    /** Colonna che deve esistere nel file (il valore puo' comunque essere vuoto, es. partite). */
    public boolean isObbligatoria() { return m_obbligatoria; }
    public Tipo getTipo() { return m_tipo; }
    public String getDescrizione() { return m_descrizione; }

    /** Confronto tollerante su maiuscole, spazi e "à"/"a'". */
    public static String normalize(String s)
    {
        if (s == null) return "";
        return s.trim().toLowerCase().replace("à", "a").replace("a'", "a").replaceAll("\\s+", " ");
    }

    public static Colonna fromHeader(String header)
    {
        String n = normalize(header);
        for (Colonna c : values())
            if (normalize(c.m_header).equals(n))
                return c;
        return null;
    }
}
