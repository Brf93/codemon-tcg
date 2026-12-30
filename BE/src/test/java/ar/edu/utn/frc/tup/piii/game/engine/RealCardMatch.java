package ar.edu.utn.frc.tup.piii.game.engine;

import ar.edu.utn.frc.tup.piii.cards.entity.Card;
import ar.edu.utn.frc.tup.piii.configs.GameEngineConfig;
import ar.edu.utn.frc.tup.piii.game.engine.cards.CardHandlerRegistry;
import ar.edu.utn.frc.tup.piii.game.engine.cards.importer.AttackEffectParser;
import ar.edu.utn.frc.tup.piii.game.engine.model.CardMapper;
import ar.edu.utn.frc.tup.piii.game.engine.model.CoinResult;
import ar.edu.utn.frc.tup.piii.game.engine.model.GameBoard;
import ar.edu.utn.frc.tup.piii.game.engine.model.InPlayPokemon;
import ar.edu.utn.frc.tup.piii.game.engine.model.PlayerBoard;
import ar.edu.utn.frc.tup.piii.game.engine.model.energy.EnergyProfileMapper;
import ar.edu.utn.frc.tup.piii.game.engine.pipeline.AttackPipeline;
import ar.edu.utn.frc.tup.piii.game.engine.port.AttackEffectRepositoryPort;
import ar.edu.utn.frc.tup.piii.game.engine.port.RandomizerPort;
import ar.edu.utn.frc.tup.piii.game.engine.service.StatusEffectManager;
import ar.edu.utn.frc.tup.piii.game.engine.state.MainPhaseState;
import ar.edu.utn.frc.tup.piii.game.persistence.entity.AttackEffect;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * A match in the middle of player 1's third turn, played with the real cards of the game
 * (seed/cards.json), their real effects and handlers, and coins decided by the test.
 */
final class RealCardMatch {

    static final Long P1 = 1L;
    static final Long P2 = 2L;
    static final Map<String, Card> CARDS = new HashMap<>();
    private static final Map<String, List<AttackEffect>> EFFECTS = new HashMap<>();
    private static final Map<String, String> BASIC_ENERGY = new HashMap<>();

    static {
        ObjectMapper json = new ObjectMapper();
        AttackEffectParser parser = new AttackEffectParser(json);
        try (InputStream in = RealCardMatch.class.getClassLoader().getResourceAsStream("seed/cards.json")) {
            for (JsonNode node : json.readTree(in)) {
                Card card = toCard(json, node);
                CARDS.put(card.getId(), card);
                parser.parse(card.getId(), card.getAttacks()).forEach(e ->
                    EFFECTS.computeIfAbsent(e.cardId(), k -> new ArrayList<>()).add(AttackEffect.builder()
                        .cardId(e.cardId()).attackName(e.attackName())
                        .effectType(e.effectType()).params(e.params()).build()));
                if ("Energy".equals(card.getSupertype()) && card.getSubtypes().contains("Basic")) {
                    BASIC_ENERGY.put(card.getName().replace(" Energy", ""), card.getId());
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    final GameContext ctx;
    final PlayerBoard mine;
    final PlayerBoard theirs;
    final Deque<CoinResult> coins = new ArrayDeque<>();
    private final CardMapper mapper = new CardMapper();

    RealCardMatch(String myActive, String theirActive) {
        CardHandlerRegistry registry = new GameEngineConfig().cardHandlerRegistry();
        RandomizerPort randomizer = new RandomizerPort() {
            @Override public void shuffle(List<?> list) { }
            @Override public CoinResult flipCoin() {
                if (coins.isEmpty()) {
                    throw new AssertionError("The attack flipped a coin the card does not ask for");
                }
                return coins.poll();
            }
        };
        mine = board(P1, myActive);
        theirs = board(P2, theirActive);
        ctx = GameContext.builder()
            .gameId(1L).player1Id(P1).player2Id(P2).currentTurnPlayerId(P1).turnNumber(3)
            .randomizer(randomizer)
            .board(GameBoard.builder().player1Board(mine).player2Board(theirs).build())
            .cardLookup(CARDS)
            .energyProfileLookup(EnergyProfileMapper.buildLookup(CARDS))
            .attackPipeline(new AttackPipeline(registry, effects(), randomizer))
            .build();
        ctx.transitionTo(new MainPhaseState(mapper, registry, new StatusEffectManager(randomizer, registry)));
    }

    /** Pays the exact cost of the attack and declares it. */
    RealCardMatch attack(String name, CoinResult... results) {
        for (JsonNode attack : CARDS.get(mine.getActive().getCardId()).getAttacks()) {
            if (name.equals(attack.path("name").asText())) {
                attack.path("cost").forEach(c -> mine.getActive().getAttachedEnergies().add(energy(c.asText())));
            }
        }
        coins.addAll(List.of(results));
        act(new GameAction(ActionType.DECLARE_ATTACK, P1, null, null, name, null));
        if (!coins.isEmpty()) {
            throw new AssertionError("The attack did not flip every coin the card asks for: " + coins);
        }
        return this;
    }

    void act(GameAction action) {
        ctx.handleAction(action);
        if (!ctx.getLastResult().success()) {
            throw new AssertionError(action.type() + " rejected: " + ctx.getLastResult().error());
        }
    }

    InPlayPokemon inPlay(String cardId) {
        InPlayPokemon pokemon = mapper.toInPlay(CARDS.get(cardId));
        pokemon.setTurnsInPlay(2);
        return pokemon;
    }

    long events(String type) {
        return ctx.getPendingEvents().stream().filter(e -> type.equals(e.getEventType())).count();
    }

    static String energy(String type) {
        return BASIC_ENERGY.get("Colorless".equals(type) ? "Fire" : type);
    }

    private PlayerBoard board(Long player, String active) {
        PlayerBoard board = PlayerBoard.builder().userId(player).active(inPlay(active)).prizesCount(6).build();
        for (int i = 0; i < 6; i++) {
            board.getPrizes().add(energy("Metal"));
        }
        for (int i = 0; i < 20; i++) {
            board.getDeck().add(energy("Metal"));
        }
        return board;
    }

    private static AttackEffectRepositoryPort effects() {
        return new AttackEffectRepositoryPort() {
            @Override public List<AttackEffect> findByCardId(String cardId) {
                return EFFECTS.getOrDefault(cardId, List.of());
            }
            @Override public Optional<AttackEffect> findByCardIdAndAttackNameAndEffectType(
                    String cardId, String attack, String type) {
                return findByCardId(cardId).stream()
                    .filter(e -> attack.equals(e.getAttackName()) && type.equals(e.getEffectType())).findFirst();
            }
        };
    }

    private static Card toCard(ObjectMapper json, JsonNode node) {
        ObjectNode copy = node.deepCopy();
        copy.retain("id", "name", "supertype", "subtypes", "hp", "types", "evolvesFrom", "attacks", "abilities",
            "weaknesses", "resistances", "convertedRetreatCost", "rules", "energyProfile");
        return json.convertValue(copy, Card.class);
    }
}
