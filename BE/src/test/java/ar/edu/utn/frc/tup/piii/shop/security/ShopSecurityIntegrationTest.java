package ar.edu.utn.frc.tup.piii.shop.security;

import ar.edu.utn.frc.tup.piii.auth.entity.User;
import ar.edu.utn.frc.tup.piii.auth.repository.UserRepository;
import ar.edu.utn.frc.tup.piii.booster.service.BoosterPackService;
import ar.edu.utn.frc.tup.piii.booster.service.CardGenerationService;
import ar.edu.utn.frc.tup.piii.cards.repository.CardRepository;
import ar.edu.utn.frc.tup.piii.shared.metrics.CodemonMetrics;
import ar.edu.utn.frc.tup.piii.shared.redis.RedisKeyBuilder;
import ar.edu.utn.frc.tup.piii.shop.controller.MpPaymentController;
import ar.edu.utn.frc.tup.piii.shop.entity.BoosterPack;
import ar.edu.utn.frc.tup.piii.shop.entity.CoinPackage;
import ar.edu.utn.frc.tup.piii.shop.entity.MpPayment;
import ar.edu.utn.frc.tup.piii.shop.repository.BoosterPackCardRepository;
import ar.edu.utn.frc.tup.piii.shop.repository.BoosterPackRepository;
import ar.edu.utn.frc.tup.piii.shop.repository.CoinPackageRepository;
import ar.edu.utn.frc.tup.piii.shop.repository.MpPaymentRepository;
import ar.edu.utn.frc.tup.piii.shop.service.MercadoPagoGateway;
import ar.edu.utn.frc.tup.piii.shop.service.MpPaymentService;
import ar.edu.utn.frc.tup.piii.shop.service.MpPaymentServiceImpl;
import ar.edu.utn.frc.tup.piii.shop.service.ShopService;
import ar.edu.utn.frc.tup.piii.shop.service.ShopServiceImpl;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mercadopago.client.preference.PreferenceRequest;
import com.mercadopago.exceptions.MPApiException;
import com.mercadopago.net.MPResponse;
import com.mercadopago.resources.payment.Payment;
import com.mercadopago.resources.preference.Preference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Servicios reales sobre H2 con transacciones que confirman de verdad. Mercado Pago está simulado.
 */
@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:shopsec;MODE=PostgreSQL;LOCK_TIMEOUT=10000;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.flyway.enabled=false",
        "codemon.mercadopago.access-token=TEST-TOKEN",
        "codemon.mercadopago.webhook-secret=secreto-de-prueba"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ShopServiceImpl.class, MpPaymentServiceImpl.class, BoosterPackService.class, MpPaymentController.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ShopSecurityIntegrationTest {

    @Autowired private ShopService shopService;
    @Autowired private MpPaymentService mpPaymentService;
    @Autowired private BoosterPackService boosterPackService;
    @Autowired private MpPaymentController controller;
    @Autowired private MpPaymentRepository mpPaymentRepository;
    @Autowired private CoinPackageRepository coinPackageRepository;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PlatformTransactionManager transactionManager;

    @SpyBean private UserRepository userRepository;
    @MockBean private MercadoPagoGateway gateway;
    @MockBean private BoosterPackRepository boosterPackRepository;
    @MockBean private BoosterPackCardRepository boosterPackCardRepository;
    @MockBean private CardRepository cardRepository;
    @MockBean private CardGenerationService cardGenerationService;
    @MockBean private CodemonMetrics metrics;
    @MockBean private RedisTemplate<String, String> redisTemplate;
    @MockBean private RedisKeyBuilder redisKeyBuilder;

    private final Map<String, String> redis = new ConcurrentHashMap<>();
    private User user;
    private MockMvc mvc;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        // Flyway crea estos valores por defecto; Hibernate no.
        for (String column : List.of("mp_payments.created_at", "mp_payments.updated_at",
                "wallet_transactions.created_at")) {
            String[] parts = column.split("\\.");
            jdbc.execute("alter table " + parts[0] + " alter column " + parts[1]
                    + " set default current_timestamp");
        }
        user = newUser("jugador", 100);
        coinPackageRepository.save(new CoinPackage("starter", "Starter", 150, new BigDecimal("1000.00"), true));

        BoosterPack pack = new BoosterPack();
        pack.setId(1L);
        pack.setName("Base");
        pack.setPriceCoins(100);
        pack.setCardsPerPack(1);
        pack.setRarityDistribution(new ObjectMapper().createObjectNode());
        when(boosterPackRepository.findById(1L)).thenReturn(Optional.of(pack));

        when(redisKeyBuilder.build(any(String[].class))).thenReturn("cooldown");
        when(redisTemplate.hasKey("cooldown")).thenAnswer(i -> redis.containsKey("cooldown"));
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(ops);
        org.mockito.Mockito.doAnswer(i -> redis.put(i.getArgument(0), i.getArgument(1)))
                .when(ops).set(any(), any(), any(Duration.class));

        mvc = MockMvcBuilders.standaloneSetup(controller)
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .build();
    }

    @AfterEach
    void clean() {
        SecurityContextHolder.clearContext();
        for (String table : List.of("wallet_transactions", "mp_payments", "coin_packages",
                "user_booster_packs", "users")) {
            jdbc.update("delete from " + table);
        }
        jdbc.update("delete from mp_payment_reviews");
    }

    // ── concurrencia ────────────────────────────────────────────────────

    @Test
    void twoSimultaneousPurchases_spendTheBalanceOnlyOnce() throws Exception {
        slowDownUserReads();

        List<Throwable> errors = together(
                () -> shopService.openPacks(1L, user.getId(), 1),
                () -> shopService.openPacks(1L, user.getId(), 1));

        assertThat(errors).hasSize(1);
        assertThat(balance()).isZero();
        assertThat(count("user_booster_packs")).isEqualTo(1);
        assertThat(count("wallet_transactions")).isEqualTo(1);
    }

    @Test
    void purchaseAndCreditAtTheSameTime_keepBothMovements() throws Exception {
        slowDownUserReads();

        List<Throwable> errors = together(
                () -> shopService.openPacks(1L, user.getId(), 1),
                () -> shopService.addMpCoins(user.getId(), 150, 77L));

        assertThat(errors).isEmpty();
        assertThat(balance()).isEqualTo(150);
    }

    @Test
    void profileChangeDuringAPurchase_keepsTheBalance() {
        TransactionTemplate profileChange = new TransactionTemplate(transactionManager);
        TransactionTemplate purchase = new TransactionTemplate(transactionManager);
        purchase.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        profileChange.executeWithoutResult(tx -> {
            User loaded = userRepository.findById(user.getId()).orElseThrow();
            purchase.executeWithoutResult(inner -> shopService.openPacks(1L, user.getId(), 1));
            loaded.setAvatarUrl("nuevo-avatar");
            userRepository.save(loaded);
        });

        assertThat(balance()).isZero();
        assertThat(jdbc.queryForObject("select avatar_url from users where id = ?", String.class, user.getId()))
                .isEqualTo("nuevo-avatar");
    }

    @Test
    void twoSimultaneousDailyOpens_openOnlyOnePack() throws Exception {
        when(cardGenerationService.generate(any())).thenAnswer(i -> {
            Thread.sleep(400);
            return List.of();
        });

        List<Throwable> errors = together(
                () -> boosterPackService.openBoosterPack(user.getId(), 1L),
                () -> boosterPackService.openBoosterPack(user.getId(), 1L));

        assertThat(errors).hasSize(1);
        assertThat(count("user_booster_packs")).isEqualTo(1);
    }

    @Test
    void twoSimultaneousNotices_creditThePurchaseOnce() throws Exception {
        MpPayment purchase = purchase();
        slowDownUserReads();
        Payment payment = payment("approved", purchase);

        together(() -> notice(900L, payment), () -> notice(900L, payment));

        assertThat(balance()).isEqualTo(250);
        assertThat(count("wallet_transactions")).isEqualTo(1);
    }

    // ── importe, moneda y referencia ────────────────────────────────────

    @Test
    void paymentWithAnotherAmount_isNotCreditedAndIsRecorded() {
        MpPayment purchase = purchase();
        Payment payment = payment("approved", purchase);
        when(payment.getTransactionAmount()).thenReturn(new BigDecimal("1.00"));

        notice(900L, payment);

        assertThat(balance()).isEqualTo(100);
        assertThat(reviews()).containsExactly("MISMATCH");
    }

    @Test
    void paymentInAnotherCurrency_isNotCredited() {
        MpPayment purchase = purchase();
        Payment payment = payment("approved", purchase);
        when(payment.getCurrencyId()).thenReturn("CLP");

        notice(900L, payment);

        assertThat(balance()).isEqualTo(100);
    }

    @Test
    void newPurchase_sendsAReferenceThatIsNotTheLocalId() throws Exception {
        when(gateway.createPreference(any())).thenReturn(mock(Preference.class));

        Long localId = mpPaymentService.createPreference(user.getId(), "starter").localPaymentId();

        ArgumentCaptor<PreferenceRequest> request = ArgumentCaptor.forClass(PreferenceRequest.class);
        verify(gateway).createPreference(request.capture());
        assertThat(request.getValue().getExternalReference())
                .isNotEqualTo(localId.toString())
                .hasSizeGreaterThan(32);
    }

    // ── devoluciones ────────────────────────────────────────────────────

    @Test
    void refund_takesTheCoinsBackOnlyOnce() {
        MpPayment purchase = purchase();
        notice(900L, payment("approved", purchase));

        notice(900L, payment("refunded", purchase));
        notice(900L, payment("refunded", purchase));

        assertThat(balance()).isEqualTo(100);
        assertThat(jdbc.queryForList("select delta from wallet_transactions where reason = 'REFUND'", Long.class))
                .containsExactly(-150L);
        assertThat(status(purchase)).isEqualTo("REFUNDED");
    }

    @Test
    void chargebackWithSpentCoins_doesNotLeaveANegativeBalance() {
        MpPayment purchase = purchase();
        notice(900L, payment("approved", purchase));
        jdbc.update("update users set virtual_currency_balance = 0");

        notice(900L, payment("charged_back", purchase));

        assertThat(balance()).isZero();
        assertThat(jdbc.queryForList("select delta from wallet_transactions where reason = 'REFUND'", Long.class))
                .containsExactly(0L);
        assertThat(status(purchase)).isEqualTo("CHARGED_BACK");
    }

    @Test
    void secondApprovedPayment_isRecordedForReview() {
        MpPayment purchase = purchase();
        notice(900L, payment("approved", purchase));

        notice(901L, payment("approved", purchase));
        notice(901L, payment("refunded", purchase));

        assertThat(balance()).isEqualTo(250);
        assertThat(reviews()).containsExactly("DUPLICATE_PAYMENT");
    }

    @Test
    void confirmPending_searchesByTheStoredReferenceAndReviewsEveryResult() throws Exception {
        MpPayment purchase = purchase();
        purchase.setExternalReference("cdm-referencia");
        mpPaymentRepository.save(purchase);
        Payment payment = payment("approved", purchase);
        when(payment.getExternalReference()).thenReturn("cdm-referencia");
        paymentAnswers(900L, payment);
        paymentAnswers(901L, payment);
        when(gateway.searchPayments("cdm-referencia"))
                .thenReturn("{\"results\":[{\"id\":900},{\"id\":901}]}");

        mpPaymentService.confirmByExternalRef(user.getId(), purchase.getId());

        assertThat(balance()).isEqualTo(250);
        assertThat(reviews()).containsExactly("DUPLICATE_PAYMENT");
    }

    @Test
    void paymentWithTheLocalId_doesNotCreditAPurchaseThatHasItsOwnReference() {
        MpPayment purchase = purchase();
        purchase.setExternalReference("cdm-referencia");
        mpPaymentRepository.save(purchase);

        notice(900L, payment("approved", purchase));

        assertThat(balance()).isEqualTo(100);
        assertThat(reviews()).containsExactly("NO_PURCHASE");
    }

    // ── firma, dueño y errores ──────────────────────────────────────────

    @Test
    void noticeWithoutValidSignature_isRejected() throws Exception {
        MpPayment purchase = purchase();
        paymentAnswers(900L, payment("approved", purchase));

        int unsigned = mvc.perform(post("/api/payments/webhook?type=payment&data.id=900"))
                .andReturn().getResponse().getStatus();
        int forged = mvc.perform(post("/api/payments/webhook?type=payment&data.id=900")
                        .header("x-request-id", "req-1")
                        .header("x-signature", "ts=1,v1=00"))
                .andReturn().getResponse().getStatus();

        assertThat(unsigned).isEqualTo(401);
        assertThat(forged).isEqualTo(401);
        assertThat(balance()).isEqualTo(100);
    }

    @Test
    void noticeWithValidSignature_isProcessed() throws Exception {
        MpPayment purchase = purchase();
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec("secreto-de-prueba".getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String hash = HexFormat.of().formatHex(
                mac.doFinal("id:900;request-id:req-1;ts:1742505638683;".getBytes(StandardCharsets.UTF_8)));

        paymentAnswers(900L, payment("approved", purchase));
        int status = mvc.perform(post("/api/payments/webhook?type=payment&data.id=900")
                        .header("x-request-id", "req-1")
                        .header("x-signature", "ts=1742505638683,v1=" + hash))
                .andReturn().getResponse().getStatus();

        assertThat(status).isEqualTo(200);
        assertThat(balance()).isEqualTo(250);
    }

    @Test
    void confirm_rejectsAPaymentOfAnotherUser() throws Exception {
        MpPayment purchase = purchase();
        User other = newUser("otro", 0);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(other, null, other.getAuthorities()));

        paymentAnswers(900L, payment("approved", purchase));
        int status = mvc.perform(post("/api/payments/confirm?paymentId=900"))
                .andReturn().getResponse().getStatus();

        assertThat(status).isEqualTo(404);
        assertThat(balance()).isEqualTo(100);
    }

    @Test
    void mercadoPagoErrorText_doesNotReachTheClient() throws Exception {
        when(gateway.createPreference(any())).thenThrow(new MPApiException("fallo",
                new MPResponse(400, Map.of(), "{\"interno\":\"detalle-privado\"}")));

        Throwable error = catchThrowable(() -> mpPaymentService.createPreference(user.getId(), "starter"));

        assertThat(error).isInstanceOf(ResponseStatusException.class);
        assertThat(((ResponseStatusException) error).getReason()).doesNotContain("detalle-privado");
    }

    // ── apoyo ───────────────────────────────────────────────────────────

    private User newUser(String name, long coins) {
        return userRepository.save(User.builder()
                .username(name).email(name + "@example.test")
                .emailVerified(true).virtualCurrencyBalance(coins).build());
    }

    private MpPayment purchase() {
        return mpPaymentRepository.save(MpPayment.builder()
                .userId(user.getId()).coinPackageId("starter").status("PENDING")
                .coinsAmount(150).priceArs(new BigDecimal("1000.00")).build());
    }

    private Payment payment(String status, MpPayment purchase) {
        Payment payment = mock(Payment.class);
        when(payment.getStatus()).thenReturn(status);
        when(payment.getTransactionAmount()).thenReturn(new BigDecimal("1000"));
        when(payment.getCurrencyId()).thenReturn("ARS");
        when(payment.getExternalReference()).thenReturn(purchase.getId().toString());
        return payment;
    }

    private void paymentAnswers(Long id, Payment payment) {
        try {
            org.mockito.Mockito.doReturn(payment).when(gateway).getPayment(id);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private Object notice(Long id, Payment payment) {
        paymentAnswers(id, payment);
        mpPaymentService.handleWebhook(id);
        return null;
    }

    /** Alarga la ventana entre leer el saldo y escribirlo para que los dos pedidos se crucen. */
    private void slowDownUserReads() {
        org.mockito.stubbing.Answer<Object> slow = invocation -> {
            Object result = org.mockito.Mockito.mockingDetails(userRepository)
                    .getMockCreationSettings().getDefaultAnswer().answer(invocation);
            Thread.sleep(400);
            return result;
        };
        org.mockito.Mockito.doAnswer(slow).when(userRepository).findById(any());
        org.mockito.Mockito.doAnswer(slow).when(userRepository).findByIdForUpdate(any());
    }

    private List<Throwable> together(Callable<?> first, Callable<?> second) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Throwable>> futures = java.util.stream.Stream.of(first, second)
                    .map(task -> pool.submit(() -> {
                        start.await();
                        return catchThrowable(task::call);
                    }))
                    .toList();
            start.countDown();
            List<Throwable> errors = new java.util.ArrayList<>();
            for (Future<Throwable> future : futures) {
                Throwable error = future.get(30, TimeUnit.SECONDS);
                if (error != null) {
                    errors.add(error);
                }
            }
            return errors;
        } finally {
            pool.shutdownNow();
        }
    }

    private long balance() {
        return jdbc.queryForObject("select virtual_currency_balance from users where id = ?",
                Long.class, user.getId());
    }

    private int count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Integer.class);
    }

    private String status(MpPayment purchase) {
        return jdbc.queryForObject("select status from mp_payments where id = ?", String.class, purchase.getId());
    }

    private List<String> reviews() {
        return jdbc.queryForList("select reason from mp_payment_reviews order by id", String.class);
    }
}
