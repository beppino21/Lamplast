package eOne.conditionsSD.logic;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/**
 * Calcoli di peso dell'imballo, da ZIMBAL_1 (collo: sacco, saccone, octabin...)
 * e ZIMBAL_2 (bancale allestito: bancale + cappucci, fascette...).
 *
 *   tara collo            = tara ZIMBAL_1
 *   tara bancale          = tara ZIMBAL_2 (per bancale, gia' allestito)
 *   tara imballo totale   = numerosita * tara collo + tara bancale
 *   lordo bancale pieno   = numerosita * (quantita per collo + tara collo) + tara bancale
 *
 * Regola: una tara mancante (null) o a zero NON vale zero. Il risultato e' null
 * e la UI mostra "mancante": un peso credibile ma sbagliato e' peggio di un buco evidente.
 * Stessa regola della classe ABAP ZCL_PESO_IMBALLO usata per l'ordine di vendita.
 */
public final class PesoImballo {

    public static final String MANCANTE = "mancante";

    private PesoImballo() {
    }

    /** true se la tara e' utilizzabile per un calcolo. */
    public static boolean taraValida(BigDecimal tara) {
        return tara != null && tara.signum() > 0;
    }

    /**
     * Peso complessivo dell'imballo di un bancale pieno (solo imballo, senza merce), in kg:
     * numerosita' colli * tara collo + tara bancale. Non dipende dall'UM della quantita'.
     * Null se manca la numerosita' o una delle due tare.
     */
    public static BigDecimal taraImballoTotale(int numerosita, BigDecimal taraCollo, BigDecimal taraBancale) {
        if (numerosita <= 0 || !taraValida(taraCollo) || !taraValida(taraBancale)) {
            return null;
        }
        return taraCollo.multiply(BigDecimal.valueOf(numerosita))
                .add(taraBancale)
                .setScale(3, RoundingMode.HALF_UP);
    }

    /**
     * Peso lordo di un bancale pieno, in kg. Null se manca un dato o se la
     * quantita' per collo non e' espressa in KG (in quel caso il netto in kg non e' noto).
     */
    public static BigDecimal lordoBancalePieno(BigDecimal quantitaPerCollo, String meins, int numerosita,
                                               BigDecimal taraCollo, BigDecimal taraBancale) {
        if (quantitaPerCollo == null || quantitaPerCollo.signum() <= 0 || numerosita <= 0
                || !"KG".equalsIgnoreCase(meins == null ? "" : meins.trim())
                || !taraValida(taraCollo) || !taraValida(taraBancale)) {
            return null;
        }
        return quantitaPerCollo.add(taraCollo)
                .multiply(BigDecimal.valueOf(numerosita))
                .add(taraBancale)
                .setScale(3, RoundingMode.HALF_UP);
    }

    /** Valore in kg formattato all'italiana (es. 1.234,5), oppure "mancante". */
    public static String formatKg(BigDecimal kg) {
        if (kg == null) {
            return MANCANTE;
        }
        DecimalFormat f = new DecimalFormat("#,##0.###", DecimalFormatSymbols.getInstance(Locale.ITALY));
        return f.format(kg);
    }

    /** Tara formattata, oppure "mancante" se null o zero. */
    public static String formatTara(BigDecimal tara) {
        return taraValida(tara) ? formatKg(tara) : MANCANTE;
    }

    /**
     * Interpreta una tara inserita dall'utente ("0,150", "25", "1.025,5").
     * Stringa vuota = null (tara non ancora compilata).
     *
     * @throws NumberFormatException se il testo non e' un numero, e' negativo o ha piu' di 3 decimali
     */
    public static BigDecimal parseTara(String testo) {
        if (testo == null || testo.isBlank()) {
            return null;
        }
        String t = testo.trim();
        // formato italiano: punto = migliaia, virgola = decimali
        if (t.contains(",")) {
            t = t.replace(".", "").replace(',', '.');
        }
        BigDecimal v = new BigDecimal(t);
        if (v.signum() < 0) {
            throw new NumberFormatException("la tara non puo' essere negativa");
        }
        if (v.stripTrailingZeros().scale() > 3) {
            throw new NumberFormatException("massimo 3 decimali");
        }
        return v.setScale(3, RoundingMode.UNNECESSARY);
    }
}
