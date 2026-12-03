package eOne.conditionsSD.s4client;

import com.fasterxml.jackson.databind.JsonNode;

import java.math.BigDecimal;

/**
 * Lettura e scrittura dei numeri decimali (Edm.Decimal) nei servizi OData V4 custom.
 * Il servizio puo' restituire il decimale come numero JSON o come stringa: si gestiscono entrambi.
 */
public final class ODataNum {

    private ODataNum() {
    }

    /** Valore decimale del campo, oppure null se assente, nullo o vuoto. */
    public static BigDecimal decimalOrNull(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        String t = node.asText("").trim();
        return t.isEmpty() ? null : new BigDecimal(t);
    }

    /** Rappresentazione JSON: numero con il punto decimale, oppure null. */
    public static String toJson(BigDecimal v) {
        return v == null ? "null" : v.toPlainString();
    }
}
