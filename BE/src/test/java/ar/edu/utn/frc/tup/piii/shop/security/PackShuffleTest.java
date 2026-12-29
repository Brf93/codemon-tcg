package ar.edu.utn.frc.tup.piii.shop.security;

import ar.edu.utn.frc.tup.piii.auth.entity.User;
import ar.edu.utn.frc.tup.piii.auth.repository.UserRepository;
import ar.edu.utn.frc.tup.piii.booster.service.CardGenerationService;
import ar.edu.utn.frc.tup.piii.cards.repository.UserCollectionRepository;
import ar.edu.utn.frc.tup.piii.shared.metrics.CodemonMetrics;
import ar.edu.utn.frc.tup.piii.shop.repository.BoosterPackRepository;
import ar.edu.utn.frc.tup.piii.shop.repository.CoinPackageRepository;
import ar.edu.utn.frc.tup.piii.shop.repository.MpPaymentRepository;
import ar.edu.utn.frc.tup.piii.shop.repository.UserBoosterPackRepository;
import ar.edu.utn.frc.tup.piii.shop.repository.WalletTransactionRepository;
import ar.edu.utn.frc.tup.piii.shop.service.ShopServiceImpl;
import ar.edu.utn.frc.tup.piii.cards.repository.CardRepository;
import ar.edu.utn.frc.tup.piii.game.engine.port.RandomizerPort;
import ar.edu.utn.frc.tup.piii.shop.entity.BoosterPack;
import ar.edu.utn.frc.tup.piii.shop.entity.BoosterPackCard;
import ar.edu.utn.frc.tup.piii.shop.repository.BoosterPackCardRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;


class PackShuffleTest {

    @Test
    void packDraw_usesSecureRandom() throws Exception {
        BoosterPackCardRepository packCards = mock(BoosterPackCardRepository.class);
        BoosterPack pack = new BoosterPack();
        pack.setId(1L);
        pack.setCardsPerPack(1);
        pack.setRarityDistribution(new ObjectMapper().readTree("{\"Common\":1}"));
        when(packCards.findByBoosterPackIdAndRarity(1L, "Common"))
                .thenReturn(new ArrayList<>(List.of(new BoosterPackCard())));
        CardGenerationService service = new CardGenerationService(packCards, mock(CardRepository.class));
        RandomizerPort randomizer = mock(RandomizerPort.class);
        ReflectionTestUtils.setField(service, "randomizer", randomizer);

        service.generate(pack);

        // El repositorio de cartas no devuelve nada, así que sortea la rareza y después el respaldo.
        verify(randomizer, times(2)).shuffle(anyList());
    }

    @Test
    void shopDraw_usesSecureRandom() throws Exception {
        BoosterPackRepository packs = mock(BoosterPackRepository.class);
        BoosterPackCardRepository packCards = mock(BoosterPackCardRepository.class);
        UserRepository users = mock(UserRepository.class);
        BoosterPack pack = new BoosterPack();
        pack.setId(1L);
        pack.setRarityDistribution(new ObjectMapper().readTree("{\"Common\":1}"));
        when(packs.findById(1L)).thenReturn(Optional.of(pack));
        when(users.findByIdForUpdate(1L)).thenReturn(Optional.of(User.builder().id(1L).build()));
        when(packCards.findByBoosterPackIdAndRarity(1L, "Common"))
                .thenReturn(new ArrayList<>(List.of(new BoosterPackCard())));
        ShopServiceImpl service = new ShopServiceImpl(packs, packCards, mock(UserBoosterPackRepository.class),
                mock(WalletTransactionRepository.class), users, mock(UserCollectionRepository.class),
                mock(CardRepository.class), mock(MpPaymentRepository.class), mock(CoinPackageRepository.class),
                mock(CodemonMetrics.class));
        RandomizerPort randomizer = mock(RandomizerPort.class);
        ReflectionTestUtils.setField(service, "randomizer", randomizer);

        service.openPacks(1L, 1L, 1);

        verify(randomizer, times(2)).shuffle(anyList());
    }
}
