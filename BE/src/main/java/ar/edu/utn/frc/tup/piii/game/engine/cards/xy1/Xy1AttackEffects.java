package ar.edu.utn.frc.tup.piii.game.engine.cards.xy1;

import ar.edu.utn.frc.tup.piii.cards.entity.Card;
import ar.edu.utn.frc.tup.piii.game.engine.GameContext;
import ar.edu.utn.frc.tup.piii.game.engine.GameEvent;
import ar.edu.utn.frc.tup.piii.game.engine.cards.CardHandler;
import ar.edu.utn.frc.tup.piii.game.engine.model.AttackRequest;
import ar.edu.utn.frc.tup.piii.game.engine.model.CoinResult;
import ar.edu.utn.frc.tup.piii.game.engine.model.InPlayPokemon;
import ar.edu.utn.frc.tup.piii.game.engine.model.PlayerBoard;
import ar.edu.utn.frc.tup.piii.game.engine.service.AttachedEnergies;
import ar.edu.utn.frc.tup.piii.game.engine.SecureShuffle;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.ToIntFunction;

/**
 * Attacks whose text belongs to a single card and resolves without asking the player anything.
 * Effects shared by several cards are data: see AttackEffectParser.
 */
public final class Xy1AttackEffects {

    private static final BiConsumer<AttackRequest, GameContext> NOTHING = (request, ctx) -> { };

    private Xy1AttackEffects() {
    }

    public static List<CardHandler> all() {
        return List.of(
            // --- more damage when something is true ---
            bonus("xy1-3", "Leaf Munch", r -> isType(r.getDefender(), "Grass") ? 20 : 0),
            bonus("xy1-17", "Colorful Wind", r -> 30 * basicEnergyTypes(r)),
            bonus("xy1-34", "Core Splash",
                r -> AttachedEnergies.has(r.getAttacker(), "Psychic", r.getContext()) ? 30 : 0),
            bonus("xy1-64", "Cosmic Spin", r -> hasOnBench(r, "Lunatone") ? 30 : 0),
            bonus("xy1-80", "Tailspin Piledriver", r -> r.getDefender().getDamage() > 0 ? 40 : 0),
            bonus("xy1-145", "Tailspin Piledriver", r -> r.getDefender().getDamage() > 0 ? 40 : 0),
            bonus("xy1-99", "Rage", r -> r.getAttacker().getDamage()),
            bonus("xy1-101", "Second Bite", r -> r.getDefender().getDamage()),
            new Effect("xy1-67", "Wake-Up Slap",
                (r, ctx) -> addDamage(r, r.getDefender().getStatusConditions().isEmpty() ? 0 : 60),
                (r, ctx) -> r.getDefender().getStatusConditions().clear()),

            // --- before damage ---
            new Effect("xy1-80", "Joust", Xy1AttackEffects::discardDefenderTool, NOTHING),
            new Effect("xy1-145", "Joust", Xy1AttackEffects::discardDefenderTool, NOTHING),

            // --- after damage ---
            after("xy1-28", "Devastating Wind", Xy1AttackEffects::newHandForOpponent),
            after("xy1-54", "Astonish", Xy1AttackEffects::randomHandCardToDeck),
            after("xy1-57", "Spirit Scream", (r, ctx) -> {
                leaveAtTenHp(r, r.getDefender());
                leaveAtTenHp(r, r.getAttacker());
            }),
            after("xy1-60", "Dig Out", Xy1AttackEffects::digOut),
            after("xy1-61", "Mad Mountain", (r, ctx) -> {
                if (flipTwoHeads(r, ctx)) {
                    discardTopCards(opponent(r), r.getAttacker().getDamage() / 10);
                }
            }),
            after("xy1-66", "Hammer Arm", (r, ctx) -> discardTopCards(opponent(r), 1)),

            new DelphoxMysticalFireHandler()
        );
    }

    private static CardHandler bonus(String cardId, String attack, ToIntFunction<AttackRequest> amount) {
        return new Effect(cardId, attack, (request, ctx) -> addDamage(request, amount.applyAsInt(request)), NOTHING);
    }

    private static CardHandler after(String cardId, String attack, BiConsumer<AttackRequest, GameContext> effect) {
        return new Effect(cardId, attack, NOTHING, effect);
    }

    private static void addDamage(AttackRequest request, int amount) {
        request.setBonusDamage(request.getBonusDamage() + amount);
    }

    private static boolean isType(InPlayPokemon pokemon, String type) {
        return pokemon.getTypes() != null && pokemon.getTypes().contains(type);
    }

    private static int basicEnergyTypes(AttackRequest request) {
        Map<String, Card> cards = request.getContext().getCardLookup();
        return (int) request.getAttacker().getAttachedEnergies().stream()
            .map(cards::get)
            .filter(card -> card != null && card.getSubtypes() != null && card.getSubtypes().contains("Basic"))
            .map(Card::getName)
            .distinct()
            .count();
    }

    private static boolean hasOnBench(AttackRequest request, String name) {
        return attacker(request).getBench().stream().anyMatch(pokemon -> name.equals(pokemon.getName()));
    }

    private static void discardDefenderTool(AttackRequest request, GameContext ctx) {
        InPlayPokemon defender = request.getDefender();
        if (defender.getAttachedTool() != null) {
            opponent(request).getDiscardPile().add(defender.getAttachedTool());
            defender.setAttachedTool(null);
        }
    }

    /** The opponent shuffles the hand into the deck and draws 4 cards. */
    private static void newHandForOpponent(AttackRequest request, GameContext ctx) {
        PlayerBoard board = opponent(request);
        board.getDeck().addAll(board.getHand());
        board.getHand().clear();
        SecureShuffle.shuffle(board.getDeck());
        draw(ctx, board, 4);
    }

    private static void randomHandCardToDeck(AttackRequest request, GameContext ctx) {
        PlayerBoard board = opponent(request);
        if (board.getHand().isEmpty()) {
            return;
        }
        List<String> hand = new ArrayList<>(board.getHand());
        SecureShuffle.shuffle(hand);
        board.getHand().remove(hand.get(0));
        board.getDeck().add(hand.get(0));
        SecureShuffle.shuffle(board.getDeck());
        Xy1ChoiceCards.reveal(ctx, board, request.getAttackerCardId(), "Astonish", "SHUFFLED_FROM_HAND", List.of(hand.get(0)));
    }

    /** Puts damage counters until the remaining HP is 10; a Pokémon that already has 10 or less stays the same. */
    private static void leaveAtTenHp(AttackRequest request, InPlayPokemon target) {
        int amount = target.getCurrentHp() - 10;
        if (amount <= 0) {
            return;
        }
        target.applyDamage(amount);
        request.getContext().enqueueEvent(GameEvent.builder()
            .eventType("DAMAGE_DEALT")
            .gameId(request.getContext().getGameId())
            .payload(Map.of(
                "attackerId", request.getAttacker().getInstanceId(),
                "defenderId", target.getInstanceId(),
                "baseDamage", 0,
                "bonusDamage", 0,
                "weaknessApplied", false,
                "resistanceApplied", false,
                "finalDamage", amount,
                "direct", true))
            .build());
    }

    private static void digOut(AttackRequest request, GameContext ctx) {
        PlayerBoard board = attacker(request);
        if (board.getDeck().isEmpty()) {
            return;
        }
        String cardId = board.getDeck().remove(0);
        Card card = ctx.getCardLookup().get(cardId);
        if (card == null || !"Fighting Energy".equals(card.getName())) {
            board.getDiscardPile().add(cardId);
            return;
        }
        request.getAttacker().getAttachedEnergies().add(cardId);
        ctx.enqueueEvent(GameEvent.builder()
            .eventType("ENERGY_ATTACHED")
            .gameId(ctx.getGameId())
            .payload(Map.of("playerId", board.getUserId(), "cardId", cardId,
                "targetInstanceId", request.getAttacker().getInstanceId()))
            .build());
    }

    private static boolean flipTwoHeads(AttackRequest request, GameContext ctx) {
        CoinResult first = ctx.getRandomizer().flipCoin();
        CoinResult second = ctx.getRandomizer().flipCoin();
        long heads = List.of(first, second).stream().filter(c -> c == CoinResult.HEADS).count();
        ctx.enqueueEvent(GameEvent.builder()
            .eventType("COIN_FLIP")
            .gameId(ctx.getGameId())
            .payload(Map.of(
                "context", "ATTACK_EFFECT",
                "reason", "FLIP_COINS_TIMES_DAMAGE",
                "actorPlayerId", request.getAttackerPlayerId(),
                "attackName", request.getAttack().getName(),
                "results", List.of(first.name(), second.name()),
                "headsCount", heads,
                "coins", 2))
            .build());
        return heads == 2;
    }

    private static void discardTopCards(PlayerBoard board, int count) {
        for (int i = 0; i < count && !board.getDeck().isEmpty(); i++) {
            board.getDiscardPile().add(board.getDeck().remove(0));
        }
    }

    static void draw(GameContext ctx, PlayerBoard board, int count) {
        List<String> drawn = new ArrayList<>();
        while (drawn.size() < count && !board.getDeck().isEmpty()) {
            drawn.add(board.getDeck().remove(0));
        }
        board.getHand().addAll(drawn);
        ctx.enqueueEvent(GameEvent.builder()
            .eventType("CARD_DRAWN")
            .gameId(ctx.getGameId())
            .privateEvent(true)
            .privateTargetUserId(board.getUserId())
            .payload(Map.of("playerId", board.getUserId(), "cardIds", drawn, "remainingDeck", board.getDeck().size()))
            .build());
    }

    private static PlayerBoard attacker(AttackRequest request) {
        return request.getContext().getPlayerBoard(request.getAttackerPlayerId());
    }

    private static PlayerBoard opponent(AttackRequest request) {
        return request.getContext().getOpponentBoard(request.getAttackerPlayerId());
    }

    private static final class Effect extends Xy1CardHandler {

        private final String cardId;
        private final String attack;
        private final BiConsumer<AttackRequest, GameContext> beforeDamage;
        private final BiConsumer<AttackRequest, GameContext> afterDamage;

        private Effect(String cardId, String attack, BiConsumer<AttackRequest, GameContext> beforeDamage,
                       BiConsumer<AttackRequest, GameContext> afterDamage) {
            this.cardId = cardId;
            this.attack = attack;
            this.beforeDamage = beforeDamage;
            this.afterDamage = afterDamage;
        }

        @Override
        public String getCardId() {
            return cardId;
        }

        @Override
        public void onBeforeWeaknessCalculation(AttackRequest request, GameContext ctx) {
            if (isThisAttack(request, attack)) {
                beforeDamage.accept(request, ctx);
            }
        }

        @Override
        public void onAfterDamageApplied(AttackRequest request, GameContext ctx) {
            if (isThisAttack(request, attack)) {
                afterDamage.accept(request, ctx);
            }
        }
    }
}
