package ar.edu.utn.frc.tup.piii.shop.service;

import ar.edu.utn.frc.tup.piii.shop.dto.CoinPackageResponse;
import ar.edu.utn.frc.tup.piii.shop.dto.CreatePreferenceResponse;
import ar.edu.utn.frc.tup.piii.shop.dto.PaymentHistoryResponse;
import ar.edu.utn.frc.tup.piii.shop.entity.CoinPackage;
import ar.edu.utn.frc.tup.piii.shop.entity.MpPayment;
import ar.edu.utn.frc.tup.piii.shop.entity.MpPaymentReview;
import ar.edu.utn.frc.tup.piii.shop.repository.MpPaymentReviewRepository;
import ar.edu.utn.frc.tup.piii.shop.repository.CoinPackageRepository;
import ar.edu.utn.frc.tup.piii.shared.metrics.CodemonMetrics;
import ar.edu.utn.frc.tup.piii.shop.repository.MpPaymentRepository;
import com.mercadopago.client.preference.PreferenceBackUrlsRequest;
import com.mercadopago.client.preference.PreferenceItemRequest;
import com.mercadopago.client.preference.PreferenceRequest;
import com.mercadopago.exceptions.MPApiException;
import com.mercadopago.exceptions.MPException;
import com.mercadopago.resources.payment.Payment;
import com.mercadopago.resources.preference.Preference;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class MpPaymentServiceImpl implements MpPaymentService {

    private static final String STATUS_PENDING = "PENDING";
    private static final String STATUS_APPROVED = "APPROVED";
    private static final String STATUS_REJECTED = "REJECTED";
    private static final String MP_STATUS_APPROVED = "approved";
    private static final String CURRENCY_ARS = "ARS";
    private static final String REFERENCE_PREFIX = "cdm-";

    /** Estados de una compra cuyas monedas ya se entregaron. */
    private static final Set<String> CREDITED_STATUSES = Set.of(STATUS_APPROVED, "REFUNDED", "CHARGED_BACK");
    /** Estado de Mercado Pago que anula el pago, y el estado local que le corresponde. */
    private static final Map<String, String> REVERSALS =
            Map.of("refunded", "REFUNDED", "charged_back", "CHARGED_BACK");

    private static final String REVIEW_NO_PURCHASE = "NO_PURCHASE";
    private static final String REVIEW_MISMATCH = "MISMATCH";
    private static final String REVIEW_DUPLICATE = "DUPLICATE_PAYMENT";
    private static final String REVIEW_PARTIAL_REFUND = "PARTIAL_REFUND";
    private static final String REVIEW_APPROVED_AGAIN = "APPROVED_AFTER_REVERSAL";

    private final CoinPackageRepository coinPackageRepository;
    private final MpPaymentRepository mpPaymentRepository;
    private final ShopService shopService;
    private final CodemonMetrics metrics;
    private final MercadoPagoGateway gateway;
    private final MpPaymentReviewRepository reviewRepository;

    @Value("${codemon.mercadopago.sandbox:true}")
    private boolean sandbox;

    // Must point to the FRONTEND origin (e.g. http://localhost:4200), not the backend.
    // MP redirects the browser here after checkout — Spring Boot has no /shop route.
    @Value("${codemon.mercadopago.back-url-base:http://localhost:4200}")
    private String backUrlBase;

    @Override
    public List<CoinPackageResponse> getCoinPackages() {
        return coinPackageRepository.findAllByActiveTrue().stream()
                .map(p -> new CoinPackageResponse(p.getId(), p.getName(), p.getCoins(), p.getPriceArs()))
                .toList();
    }

    @Override
    @Transactional
    public CreatePreferenceResponse createPreference(Long userId, String coinPackageId) {
        CoinPackage pkg = coinPackageRepository.findById(coinPackageId)
                .filter(CoinPackage::isActive)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Coin package not found: " + coinPackageId));

        // Aleatoria: otra base con el mismo token de Mercado Pago no genera la misma.
        String reference = REFERENCE_PREFIX + UUID.randomUUID();

        MpPayment pending = mpPaymentRepository.save(MpPayment.builder()
                .externalReference(reference)
                .userId(userId)
                .coinPackageId(pkg.getId())
                .status(STATUS_PENDING)
                .coinsAmount(pkg.getCoins())
                .priceArs(pkg.getPriceArs())
                .build());

        try {
            PreferenceItemRequest item = PreferenceItemRequest.builder()
                    .title(pkg.getName() + " — " + pkg.getCoins() + " coins")
                    .quantity(1)
                    .unitPrice(pkg.getPriceArs())
                    .currencyId(CURRENCY_ARS)
                    .build();

            PreferenceBackUrlsRequest backUrls = PreferenceBackUrlsRequest.builder()
                    .success(backUrlBase + "/shop?payment=success")
                    .pending(backUrlBase + "/shop?payment=pending")
                    .failure(backUrlBase + "/shop?payment=failure")
                    .build();

            PreferenceRequest request = PreferenceRequest.builder()
                    .items(List.of(item))
                    .backUrls(backUrls)
                    .externalReference(reference)
                    .build();

            Preference preference = gateway.createPreference(request);

            pending.setMpPreferenceId(preference.getId());
            mpPaymentRepository.save(pending);

            String checkoutUrl = sandbox
                    ? preference.getSandboxInitPoint()
                    : preference.getInitPoint();

            log.info("MP preference created for user={} package={} preferenceId={}",
                    userId, coinPackageId, preference.getId());

            return new CreatePreferenceResponse(checkoutUrl, pending.getId());

        } catch (MPApiException e) {
            String detail = mercadoPagoErrorDetail(e);
            log.error("Failed to create MP preference for user={} package={}: {}",
                    userId, coinPackageId, detail);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not create payment preference");
        } catch (MPException e) {
            log.error("Failed to create MP preference for user={} package={}: {}",
                    userId, coinPackageId, e.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not create payment preference");
        }
    }

    @Override
    @Transactional
    public void handleWebhook(Long mpPaymentId) {
        processPayment(mpPaymentId, null);
    }

    @Override
    @Transactional
    public void confirmPayment(Long userId, Long mpPaymentId) {
        processPayment(mpPaymentId, userId);
    }

    /**
     * Consulta el pago en Mercado Pago y aplica su estado a la compra local.
     * Con {@code requesterId}, solo actúa si la compra es de ese usuario.
     */
    private void processPayment(Long mpPaymentId, Long requesterId) {
        try {
            Payment payment = gateway.getPayment(mpPaymentId);

            Optional<MpPayment> found = payment == null
                    ? Optional.empty()
                    : mpPaymentRepository.findByMpPaymentId(mpPaymentId)
                            .or(() -> findByReference(payment.getExternalReference()));

            if (requesterId != null && found.filter(p -> p.getUserId().equals(requesterId)).isEmpty()) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Payment not found");
            }
            if (payment == null) {
                log.warn("Webhook received for unknown MP payment id={}", mpPaymentId);
                return;
            }
            if (found.isEmpty()) {
                review(null, mpPaymentId, REVIEW_NO_PURCHASE, payment);
                return;
            }

            // Se relee con la fila bloqueada: otro aviso puede haberla cambiado mientras tanto.
            Long purchaseId = found.get().getId();
            mpPaymentRepository.lockById(purchaseId);
            MpPayment record = mpPaymentRepository.findById(purchaseId).orElseThrow();

            if (CREDITED_STATUSES.contains(record.getStatus())) {
                applyToCredited(record, mpPaymentId, payment);
            } else {
                applyToUncredited(record, mpPaymentId, payment);
            }

        } catch (MPApiException e) {
            log.error("Error processing webhook for MP payment id={}: {}", mpPaymentId, mercadoPagoErrorDetail(e));
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Webhook processing failed");
        } catch (MPException e) {
            log.error("Error processing webhook for MP payment id={}: {}", mpPaymentId, e.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Webhook processing failed");
        }
    }

    private void applyToUncredited(MpPayment record, Long mpPaymentId, Payment payment) {
        if (!MP_STATUS_APPROVED.equals(payment.getStatus())) {
            record.setMpPaymentId(mpPaymentId);
            record.setStatus(STATUS_REJECTED);
            mpPaymentRepository.save(record);
            log.info("MP payment not approved: status={} paymentId={}", payment.getStatus(), mpPaymentId);
            return;
        }

        if (!matches(record, payment)) {
            review(record.getId(), mpPaymentId, REVIEW_MISMATCH, payment);
            return;
        }

        record.setMpPaymentId(mpPaymentId);
        record.setStatus(STATUS_APPROVED);
        mpPaymentRepository.save(record);
        shopService.addMpCoins(record.getUserId(), record.getCoinsAmount(), record.getId());
        metrics.recordCoinsPurchased(record.getCoinsAmount());
        metrics.recordRevenueArs(record.getPriceArs().doubleValue());
        log.info("MP payment approved: user={} coins={} paymentId={}",
                record.getUserId(), record.getCoinsAmount(), mpPaymentId);
        reviewIfPartiallyRefunded(record, mpPaymentId, payment);
    }

    private void applyToCredited(MpPayment record, Long mpPaymentId, Payment payment) {
        boolean approved = MP_STATUS_APPROVED.equals(payment.getStatus());

        if (!mpPaymentId.equals(record.getMpPaymentId())) {
            // Otro pago aprobado para una compra ya acreditada: el jugador pagó de más.
            if (approved) {
                review(record.getId(), mpPaymentId, REVIEW_DUPLICATE, payment);
            }
            return;
        }

        String reversal = REVERSALS.get(String.valueOf(payment.getStatus()));
        if (reversal != null) {
            if (STATUS_APPROVED.equals(record.getStatus())) {
                record.setStatus(reversal);
                mpPaymentRepository.save(record);
                shopService.revokeMpCoins(record.getUserId(), record.getCoinsAmount(), record.getId());
            }
            return;
        }

        if (approved) {
            if (!STATUS_APPROVED.equals(record.getStatus())) {
                review(record.getId(), mpPaymentId, REVIEW_APPROVED_AGAIN, payment);
            }
            reviewIfPartiallyRefunded(record, mpPaymentId, payment);
        }
    }

    private void reviewIfPartiallyRefunded(MpPayment record, Long mpPaymentId, Payment payment) {
        if ("partially_refunded".equals(payment.getStatusDetail())) {
            review(record.getId(), mpPaymentId, REVIEW_PARTIAL_REFUND, payment);
        }
    }

    private boolean matches(MpPayment record, Payment payment) {
        String expectedReference = record.getExternalReference() != null
                ? record.getExternalReference()
                : String.valueOf(record.getId());
        return payment.getTransactionAmount() != null
                && payment.getTransactionAmount().compareTo(record.getPriceArs()) == 0
                && CURRENCY_ARS.equals(payment.getCurrencyId())
                && expectedReference.equals(payment.getExternalReference());
    }

    private Optional<MpPayment> findByReference(String reference) {
        if (reference == null) {
            return Optional.empty();
        }
        return mpPaymentRepository.findByExternalReference(reference)
                .or(() -> {
                    try {
                        // Solo las compras sin referencia propia se identifican por su id.
                        return mpPaymentRepository.findById(Long.parseLong(reference))
                                .filter(p -> p.getExternalReference() == null);
                    } catch (NumberFormatException e) {
                        return Optional.empty();
                    }
                });
    }

    private void review(Long purchaseId, Long mpPaymentId, String reason, Payment payment) {
        log.warn("MP payment needs review: reason={} paymentId={} purchase={} amount={} currency={}",
                reason, mpPaymentId, purchaseId, payment.getTransactionAmount(), payment.getCurrencyId());
        if (reviewRepository.existsByMpPaymentIdAndReason(mpPaymentId, reason)) {
            return;
        }
        reviewRepository.save(MpPaymentReview.builder()
                .mpPaymentId(mpPaymentId)
                .purchaseId(purchaseId)
                .reason(reason)
                .amount(payment.getTransactionAmount())
                .currency(payment.getCurrencyId())
                .externalReference(payment.getExternalReference())
                .build());
    }

    @Override
    @Transactional
    public void confirmByExternalRef(Long userId, Long localPaymentId) {
        MpPayment record = mpPaymentRepository.findById(localPaymentId)
                .filter(p -> p.getUserId().equals(userId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Payment not found"));

        if (STATUS_APPROVED.equals(record.getStatus())) {
            log.info("Local payment id={} already approved", localPaymentId);
            return;
        }

        if (record.getMpPaymentId() != null) {
            processPayment(record.getMpPaymentId(), null);
            return;
        }

        try {
            String reference = record.getExternalReference() != null
                    ? record.getExternalReference()
                    : localPaymentId.toString();
            JsonNode root = new ObjectMapper().readTree(gateway.searchPayments(reference));
            JsonNode results = root.get("results");

            if (results == null || results.isEmpty()) {
                log.warn("No MP payment found yet for localPaymentId={}", localPaymentId);
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Payment not found in Mercado Pago yet");
            }

            // Se miran todos: puede haber un intento rechazado y otro aprobado, o dos aprobados.
            for (JsonNode result : results) {
                processPayment(result.get("id").asLong(), null);
            }

        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error searching MP payment for localPaymentId={}: {}", localPaymentId, e.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not search payment");
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<PaymentHistoryResponse> getPaymentHistory(Long userId) {
        java.util.Map<String, String> packageNames = buildPackageNameMap();
        return mpPaymentRepository.findByUserIdAndStatusOrderByCreatedAtDesc(userId, STATUS_APPROVED)
                .stream()
                .map(p -> toHistoryResponse(p, packageNames))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Page<PaymentHistoryResponse> getPaymentHistory(Long userId, Pageable pageable) {
        java.util.Map<String, String> packageNames = buildPackageNameMap();
        return mpPaymentRepository
                .findByUserIdAndStatusOrderByCreatedAtDesc(userId, STATUS_APPROVED, pageable)
                .map(p -> toHistoryResponse(p, packageNames));
    }

    private java.util.Map<String, String> buildPackageNameMap() {
        return coinPackageRepository.findAll().stream()
                .collect(java.util.stream.Collectors.toMap(
                        CoinPackage::getId,
                        CoinPackage::getName,
                        (a, b) -> a));
    }

    private PaymentHistoryResponse toHistoryResponse(MpPayment p, java.util.Map<String, String> packageNames) {
        return new PaymentHistoryResponse(
                p.getId(),
                packageNames.getOrDefault(p.getCoinPackageId(), p.getCoinPackageId()),
                p.getCoinsAmount(),
                p.getPriceArs(),
                p.getCreatedAt());
    }

    private String mercadoPagoErrorDetail(MPApiException e) {
        String content = e.getApiResponse() != null ? e.getApiResponse().getContent() : null;
        if (content == null || content.isBlank()) {
            return e.getMessage();
        }
        return "status " + e.getStatusCode() + " - " + content;
    }
}
