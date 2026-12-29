package ar.edu.utn.frc.tup.piii.game.adapter.observer;

import ar.edu.utn.frc.tup.piii.game.engine.GameEvent;
import ar.edu.utn.frc.tup.piii.game.persistence.GameEventLogRepository;
import ar.edu.utn.frc.tup.piii.game.persistence.entity.GameEventLog;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.TransactionDefinition;

import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

/** Publica con el contexto de Spring real: lo que importa es cuando se llama al registro. */
@SpringJUnitConfig(GameLogEventPersistenceTest.Config.class)
class GameLogEventPersistenceTest {

    @Autowired private GameEventPublisher publisher;
    @Autowired private GameEventLogRepository repository;
    @Autowired private PlatformTransactionManager transactionManager;

    @BeforeEach
    void setUp() {
        reset(repository);
    }

    @Test
    void eventOfAnAction_isSavedWithoutATransaction() {
        publisher.publish(event("ACTIVE_POKEMON_ENTERED"));

        verify(repository, timeout(3000)).saveAndFlush(argThat(this::isActiveEntry));
    }

    @Test
    void eventOfGameCreation_isSavedAfterCommit() {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            publisher.publish(event("ACTIVE_POKEMON_ENTERED"));
            verify(repository, after(200).never()).saveAndFlush(any());
        });

        verify(repository, timeout(3000)).saveAndFlush(argThat(this::isActiveEntry));
    }

    @Test
    void eventOfARolledBackCreation_isNotSaved() {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            publisher.publish(event("ACTIVE_POKEMON_ENTERED"));
            status.setRollbackOnly();
        });

        verify(repository, after(300).never()).saveAndFlush(any());
    }

    @Test
    void fullStateIsNotRepeatedInTheLog() {
        publisher.publish(event("STATE_SYNC"));

        verify(repository, after(300).never()).saveAndFlush(any());
    }

    private boolean isActiveEntry(GameEventLog entry) {
        return entry != null && entry.getGameId() == 7L
                && "ACTIVE_POKEMON_ENTERED".equals(entry.getEventType())
                && entry.getPayload().contains("xy1-42");
    }

    private GameEvent event(String type) {
        return GameEvent.builder().eventType(type).gameId(7L).payload(Map.of("cardId", "xy1-42")).build();
    }

    @Configuration
    @EnableAsync
    @EnableTransactionManagement
    @Import({GameEventPublisher.class, GameLogEventListener.class})
    static class Config {
        @Bean SimpMessagingTemplate messagingTemplate() {
            return mock(SimpMessagingTemplate.class);
        }

        @Bean GameEventLogRepository repository() {
            return mock(GameEventLogRepository.class);
        }

        @Bean ObjectMapper objectMapper() {
            return new ObjectMapper();
        }

        @Bean PlatformTransactionManager transactionManager() {
            return new AbstractPlatformTransactionManager() {
                @Override protected Object doGetTransaction() {
                    return new Object();
                }

                @Override protected void doBegin(Object transaction, TransactionDefinition definition) {
                }

                @Override protected void doCommit(DefaultTransactionStatus status) {
                }

                @Override protected void doRollback(DefaultTransactionStatus status) {
                }
            };
        }
    }
}
