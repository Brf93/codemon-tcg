package ar.edu.utn.frc.tup.piii.shop.service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Locale;

/**
 * Verifica la cabecera {@code x-signature} de los avisos de Mercado Pago:
 * HMAC-SHA256 en hexadecimal de {@code id:<data.id>;request-id:<x-request-id>;ts:<ts>;},
 * omitiendo las partes que no llegaron.
 *
 * @see <a href="https://www.mercadopago.com.ar/developers/en/docs/checkout-pro-preferences/optional-notifications">
 *      Documentación de Mercado Pago</a>
 */
public final class MpWebhookSignature {

    private static final String ALGORITHM = "HmacSHA256";

    private MpWebhookSignature() {
    }

    public static boolean isValid(String secret, String signatureHeader, String requestId, String dataId) {
        if (signatureHeader == null) {
            return false;
        }
        String ts = null;
        String v1 = null;
        for (String part : signatureHeader.split(",")) {
            String[] pair = part.split("=", 2);
            if (pair.length != 2) {
                continue;
            }
            String key = pair[0].trim();
            if ("ts".equals(key)) {
                ts = pair[1].trim();
            } else if ("v1".equals(key)) {
                v1 = pair[1].trim();
            }
        }
        if (ts == null || v1 == null) {
            return false;
        }

        StringBuilder manifest = new StringBuilder();
        if (dataId != null && !dataId.isBlank()) {
            // Mercado Pago pide en minúsculas los id alfanuméricos.
            manifest.append("id:").append(dataId.toLowerCase(Locale.ROOT)).append(';');
        }
        if (requestId != null && !requestId.isBlank()) {
            manifest.append("request-id:").append(requestId).append(';');
        }
        manifest.append("ts:").append(ts).append(';');

        return MessageDigest.isEqual(
                hmac(secret, manifest.toString()).getBytes(StandardCharsets.UTF_8),
                v1.getBytes(StandardCharsets.UTF_8));
    }

    private static String hmac(String secret, String message) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), ALGORITHM));
            return HexFormat.of().formatHex(mac.doFinal(message.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
