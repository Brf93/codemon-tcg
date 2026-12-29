package ar.edu.utn.frc.tup.piii.shop.service;

import com.mercadopago.client.payment.PaymentClient;
import com.mercadopago.client.preference.PreferenceClient;
import com.mercadopago.client.preference.PreferenceRequest;
import com.mercadopago.core.MPRequestOptions;
import com.mercadopago.exceptions.MPApiException;
import com.mercadopago.exceptions.MPException;
import com.mercadopago.resources.payment.Payment;
import com.mercadopago.resources.preference.Preference;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;

/** Llamadas salientes a la API de Mercado Pago. */
@Component
public class MercadoPagoGateway {

    @Value("${codemon.mercadopago.access-token}")
    private String accessToken;

    public Preference createPreference(PreferenceRequest request) throws MPException, MPApiException {
        return new PreferenceClient().create(request, options());
    }

    public Payment getPayment(Long paymentId) throws MPException, MPApiException {
        return new PaymentClient().get(paymentId, options());
    }

    /** Devuelve el cuerpo de la búsqueda de pagos por referencia. */
    public String searchPayments(String externalReference) throws IOException, InterruptedException {
        String url = "https://api.mercadopago.com/v1/payments/search?external_reference="
                + URLEncoder.encode(externalReference, StandardCharsets.UTF_8);
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .header("Authorization", "Bearer " + accessToken)
                .GET()
                .build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString()).body();
    }

    private MPRequestOptions options() {
        return MPRequestOptions.builder()
                .accessToken(accessToken)
                .build();
    }
}
