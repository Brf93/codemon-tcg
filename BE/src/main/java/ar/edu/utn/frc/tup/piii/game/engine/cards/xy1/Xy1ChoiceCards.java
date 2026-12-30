package ar.edu.utn.frc.tup.piii.game.engine.cards.xy1;

import ar.edu.utn.frc.tup.piii.cards.entity.Card;
import ar.edu.utn.frc.tup.piii.game.engine.ActivePokemonEventFactory;
import ar.edu.utn.frc.tup.piii.game.engine.GameContext;
import ar.edu.utn.frc.tup.piii.game.engine.GameEvent;
import ar.edu.utn.frc.tup.piii.game.engine.SecureShuffle;
import ar.edu.utn.frc.tup.piii.game.engine.cards.CardHandler;
import ar.edu.utn.frc.tup.piii.game.engine.cards.ChoiceMade;
import ar.edu.utn.frc.tup.piii.game.engine.cards.context.UseAbilityContext;
import ar.edu.utn.frc.tup.piii.game.engine.model.AttackRequest;
import ar.edu.utn.frc.tup.piii.game.engine.model.CoinResult;
import ar.edu.utn.frc.tup.piii.game.engine.model.InPlayPokemon;
import ar.edu.utn.frc.tup.piii.game.engine.model.PendingChoice;
import ar.edu.utn.frc.tup.piii.game.engine.model.PendingChoice.ChoiceOption;
import ar.edu.utn.frc.tup.piii.game.engine.model.PlayerBoard;
import ar.edu.utn.frc.tup.piii.game.engine.model.StatusCondition;
import ar.edu.utn.frc.tup.piii.game.engine.service.AttachedEnergies;
import ar.edu.utn.frc.tup.piii.game.engine.service.DamageNarration;
import ar.edu.utn.frc.tup.piii.game.engine.service.Evolution;
import ar.edu.utn.frc.tup.piii.game.engine.service.EvosodaRules;
import ar.edu.utn.frc.tup.piii.shared.exception.GameActionBlockedException;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;

/** Attacks and Abilities of a single card that ask a player to choose something. */
public final class Xy1ChoiceCards {

    private Xy1ChoiceCards() {
    }

    public static List<CardHandler> all() {
        return List.of(
            new ConversionPowder(),
            new GogoatLead(),
            new BonusForDamage(),
            new MagmaMantle(),
            new ClairvoyantEye(),
            new Recycle(),
            new WaterShuriken(),
            new EerieImpulse(),
            new ElectronCrush("xy1-46"),
            new ElectronCrush("xy1-143"),
            new TrickySteps(),
            new Mine(),
            new UpsideDownEvolution(),
            new MentalTrash(),
            new GatherEnergy(),
            new FairyTransfer(),
            new DriveOff(),
            new EnergySalon(),
            new BonusForSleep(),
            new Pickup()
        );
    }

    // --- attacks that ask before they are declared ("You may ... If you do, ...") ---

    /** Gogoat: 20 more damage, and 20 damage to itself. */
    private static final class BonusForDamage extends Asking {
        BonusForDamage() {
            super("xy1-19", "Charge Dash");
        }

        @Override
        public PendingChoice choiceBeforeAttack(String attack, InPlayPokemon attacker, InPlayPokemon defender, GameContext ctx) {
            return !name.equals(attack) ? null
                : yesOrNo(ctx, "BONUS_FOR_DAMAGE", decidesKnockOut(defender, 70, 20)).beforeAttack(true).build();
        }

        @Override
        public void onBeforeWeaknessCalculation(AttackRequest request, GameContext ctx) {
            if (accepted(request)) {
                addDamage(request, 20);
            }
        }

        @Override
        public void onAfterDamageApplied(AttackRequest request, GameContext ctx) {
            if (accepted(request)) {
                putDamage(ctx, request.getAttacker(), request.getAttacker(), 20, "RECOIL");
            }
        }
    }

    /** Bibarel: 30 more damage, and it falls Asleep. */
    private static final class BonusForSleep extends Asking {
        BonusForSleep() {
            super("xy1-107", "Hypno Headbutt");
        }

        @Override
        public PendingChoice choiceBeforeAttack(String attack, InPlayPokemon attacker, InPlayPokemon defender, GameContext ctx) {
            return !name.equals(attack) ? null
                : yesOrNo(ctx, "BONUS_FOR_SLEEP", decidesKnockOut(defender, 60, 30)).beforeAttack(true).build();
        }

        @Override
        public void onBeforeWeaknessCalculation(AttackRequest request, GameContext ctx) {
            if (accepted(request)) {
                addDamage(request, 30);
            }
        }

        @Override
        public void onAfterDamageApplied(AttackRequest request, GameContext ctx) {
            if (accepted(request)) {
                request.getStatusEffects().applyStatus(request.getAttacker(), StatusCondition.ASLEEP, ctx);
            }
        }
    }

    /** Magcargo: discard the top card of the deck; 50 more damage if it is a Fire Energy. */
    private static final class MagmaMantle extends Asking {
        MagmaMantle() {
            super("xy1-21", "Magma Mantle");
        }

        @Override
        public PendingChoice choiceBeforeAttack(String attack, InPlayPokemon attacker, InPlayPokemon defender, GameContext ctx) {
            return !name.equals(attack) || current(ctx).getDeck().isEmpty() ? null
                : yesOrNo(ctx, "DISCARD_TOP_FOR_DAMAGE", decidesKnockOut(defender, 30, 50)).beforeAttack(true).build();
        }

        @Override
        public void onBeforeWeaknessCalculation(AttackRequest request, GameContext ctx) {
            if (!accepted(request) || current(ctx).getDeck().isEmpty()) {
                return;
            }
            String top = current(ctx).getDeck().remove(0);
            current(ctx).getDiscardPile().add(top);
            if ("Fire Energy".equals(cardName(ctx, top))) {
                addDamage(request, 50);
            }
        }
    }

    /** Emolga-EX: discard one of its Energy for 30 more damage. */
    private static final class ElectronCrush extends Asking {
        ElectronCrush(String cardId) {
            super(cardId, "Electron Crush");
        }

        @Override
        public PendingChoice choiceBeforeAttack(String attack, InPlayPokemon attacker, InPlayPokemon defender, GameContext ctx) {
            if (!name.equals(attack)) {
                return null;
            }
            List<ChoiceOption> energies = attachedEnergies(attacker);
            return ask(ctx, "DISCARD_ENERGY_FOR_DAMAGE", 0, 1, energies)
                .beforeAttack(true)
                .suggested(decidesKnockOut(defender, 60, 30) ? firstIds(energies, 1) : List.of())
                .build();
        }

        @Override
        public void onBeforeWeaknessCalculation(AttackRequest request, GameContext ctx) {
            if (!isThisAttack(request, name) || request.getChosen().isEmpty()) {
                return;
            }
            attachedEnergies(request.getAttacker()).stream()
                .filter(energy -> energy.getId().equals(request.getChosen().get(0)))
                .findFirst()
                .ifPresent(energy -> {
                    discardEnergy(ctx, current(ctx), energy);
                    addDamage(request, 30);
                });
        }
    }

    // --- attacks that ask after the damage ---

    /** Vivillon: the attacker chooses which Special Condition. */
    private static final class ConversionPowder extends Asking {
        ConversionPowder() {
            super("xy1-17", "Conversion Powder");
        }

        @Override
        void afterAttack(AttackRequest request, GameContext ctx) {
            pause(ctx, ask(ctx, "CONDITION", 1, 1, List.of(
                new ChoiceOption(StatusCondition.ASLEEP.name(), null, null),
                new ChoiceOption(StatusCondition.POISONED.name(), null, null))));
        }

        @Override
        void answered(ChoiceMade made) {
            made.statusEffects().applyStatus(
                made.opponent().getActive(), StatusCondition.valueOf(made.first().getId()), made.ctx());
        }
    }

    /** Gogoat: up to 2 Supporter cards from the deck. */
    private static final class GogoatLead extends Asking {
        GogoatLead() {
            super("xy1-19", "Lead");
        }

        @Override
        void afterAttack(AttackRequest request, GameContext ctx) {
            searchDeck(ctx, "TAKE_SUPPORTERS", 2, cards(ctx, current(ctx).getDeck(), card -> hasSubtype(card, "Supporter")));
        }

        @Override
        void answered(ChoiceMade made) {
            takeFromDeck(made);
        }
    }

    /** Braixen: puts the top 3 cards of the deck back in any order. */
    private static final class ClairvoyantEye extends Asking {
        ClairvoyantEye() {
            super("xy1-25", "Clairvoyant Eye");
        }

        @Override
        void afterAttack(AttackRequest request, GameContext ctx) {
            List<String> deck = current(ctx).getDeck();
            List<ChoiceOption> top = cards(ctx, deck.subList(0, Math.min(3, deck.size())), card -> true);
            if (!top.isEmpty()) {
                pause(ctx, ask(ctx, "ORDER_TOP", top.size(), top.size(), top).ordered(true));
            }
        }

        @Override
        void answered(ChoiceMade made) {
            List<String> deck = made.chooser().getDeck();
            deck.subList(0, made.selected().size()).clear();
            deck.addAll(0, made.options().stream().map(ChoiceOption::getCardId).toList());
        }
    }

    /** Simipour: one card from the discard pile goes on top of the deck. */
    private static final class Recycle extends Asking {
        Recycle() {
            super("xy1-38", "Recycle");
        }

        @Override
        void afterAttack(AttackRequest request, GameContext ctx) {
            List<ChoiceOption> discard = cards(ctx, current(ctx).getDiscardPile(), card -> true);
            if (!discard.isEmpty()) {
                pause(ctx, ask(ctx, "DISCARD_TO_TOP", 1, 1, discard));
            }
        }

        @Override
        void answered(ChoiceMade made) {
            made.chooser().getDiscardPile().remove(made.first().getCardId());
            made.chooser().getDeck().add(0, made.first().getCardId());
        }
    }

    /** Electrode: if heads, discard an Energy from any of the opponent's Pokémon. */
    private static final class EerieImpulse extends Asking {
        EerieImpulse() {
            super("xy1-45", "Eerie Impulse");
        }

        @Override
        void afterAttack(AttackRequest request, GameContext ctx) {
            if (flipCoin(ctx, name) != CoinResult.HEADS) {
                return;
            }
            List<ChoiceOption> energies = attachedEnergies(rival(ctx).getAllPokemonInPlay());
            if (!energies.isEmpty()) {
                pause(ctx, ask(ctx, "DISCARD_RIVAL_ENERGY", 1, 1, energies));
            }
        }

        @Override
        void answered(ChoiceMade made) {
            discardEnergy(made.ctx(), made.opponent(), made.first());
        }
    }

    /** Grumpig: may move an Energy from the opponent's Active Pokémon to the opponent's Bench. */
    private static final class TrickySteps extends Asking {
        TrickySteps() {
            super("xy1-50", "Tricky Steps");
        }

        @Override
        void afterAttack(AttackRequest request, GameContext ctx) {
            List<ChoiceOption> energies = attachedEnergies(rival(ctx).getActive());
            if (!energies.isEmpty() && !rival(ctx).getBench().isEmpty()) {
                pause(ctx, ask(ctx, "RIVAL_ENERGY_TO_MOVE", 0, 1, energies));
            }
        }

        @Override
        void answered(ChoiceMade made) {
            if (made.choice().getPrevious() != null) {
                moveEnergy(made, made.opponent());
            } else if (made.first() != null) {
                pause(made.ctx(), ask(made.ctx(), "RIVAL_ENERGY_TARGET", 1, 1, pokemon(made.opponent().getBench()))
                    .previous(made.first()));
            }
        }
    }

    /** Diglett: looks at the top card of the opponent's deck and may have it shuffled. */
    private static final class Mine extends Asking {
        Mine() {
            super("xy1-58", "Mine");
        }

        @Override
        void afterAttack(AttackRequest request, GameContext ctx) {
            if (!rival(ctx).getDeck().isEmpty()) {
                pause(ctx, yesOrNo(ctx, "SHUFFLE_RIVAL_DECK", false).shownCardId(rival(ctx).getDeck().get(0)));
            }
        }

        @Override
        void answered(ChoiceMade made) {
            if (made.selected().contains(PendingChoice.YES)) {
                SecureShuffle.shuffle(made.opponent().getDeck());
            }
        }
    }

    /** Malamar: the opponent flips 4 coins and discards a card from the hand for each tails. */
    private static final class MentalTrash extends Asking {
        MentalTrash() {
            super("xy1-76", "Mental Trash");
        }

        @Override
        void afterAttack(AttackRequest request, GameContext ctx) {
            List<String> results = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                results.add(ctx.getRandomizer().flipCoin().name());
            }
            int heads = (int) results.stream().filter(CoinResult.HEADS.name()::equals).count();
            List<ChoiceOption> hand = cards(ctx, rival(ctx).getHand(), card -> true);
            int count = Math.min(4 - heads, hand.size());
            ctx.enqueueEvent(GameEvent.builder()
                .eventType(COIN_FLIP)
                .gameId(ctx.getGameId())
                .payload(Map.of(
                    "context", "ATTACK_EFFECT",
                    "reason", "FLIP_TAILS_DISCARD_FROM_HAND",
                    "actorPlayerId", rival(ctx).getUserId(),
                    "attackName", name,
                    "results", results,
                    "tailsCount", 4 - heads,
                    "discardCount", count,
                    "coins", 4))
                .build());
            if (count > 0) {
                pause(ctx, ask(ctx, "DISCARD_FROM_HAND", count, count, hand).playerId(rival(ctx).getUserId()));
            }
        }

        @Override
        void answered(ChoiceMade made) {
            made.options().forEach(option -> {
                made.chooser().getHand().remove(option.getCardId());
                made.chooser().getDiscardPile().add(option.getCardId());
            });
        }
    }

    /** Wigglytuff: a basic Energy from the deck, attached to one of the player's Pokémon. */
    private static final class GatherEnergy extends Asking {
        GatherEnergy() {
            super("xy1-89", "Gather Energy");
        }

        @Override
        void afterAttack(AttackRequest request, GameContext ctx) {
            searchDeck(ctx, "ENERGY_TO_ATTACH", 1, oneOfEachName(ctx, basicEnergies(ctx, current(ctx).getDeck())));
        }

        @Override
        void answered(ChoiceMade made) {
            GameContext ctx = made.ctx();
            PlayerBoard board = made.chooser();
            ChoiceOption energy = made.choice().getPrevious();
            if (energy == null && made.first() != null) {
                pause(ctx, ask(ctx, "ENERGY_TARGET", 1, 1, pokemon(board.getAllPokemonInPlay())).previous(made.first()));
                return;
            }
            if (energy != null && board.getDeck().remove(energy.getCardId())) {
                InPlayPokemon target = find(board, made.first().getPokemonInstanceId());
                target.getAttachedEnergies().add(energy.getCardId());
                ctx.enqueueEvent(GameEvent.builder()
                    .eventType("ENERGY_ATTACHED")
                    .gameId(ctx.getGameId())
                    .payload(Map.of("playerId", board.getUserId(), "cardId", energy.getCardId(),
                        "targetInstanceId", target.getInstanceId()))
                    .build());
            }
            SecureShuffle.shuffle(board.getDeck());
        }
    }

    /** Delcatty: 3 different types of basic Energy. */
    private static final class EnergySalon extends Asking {
        EnergySalon() {
            super("xy1-105", "Energy Salon");
        }

        @Override
        void afterAttack(AttackRequest request, GameContext ctx) {
            searchDeck(ctx, "TAKE_ENERGY_TYPES", 3, oneOfEachName(ctx, basicEnergies(ctx, current(ctx).getDeck())));
        }

        @Override
        void answered(ChoiceMade made) {
            takeFromDeck(made);
        }
    }

    /** Diggersby: 2 Item cards from the discard pile. */
    private static final class Pickup extends Asking {
        Pickup() {
            super("xy1-112", "Pickup");
        }

        @Override
        void afterAttack(AttackRequest request, GameContext ctx) {
            List<ChoiceOption> items = cards(ctx, current(ctx).getDiscardPile(), 
                // A Pokémon Tool is a kind of Item card, as its own rules box says.
                card -> hasSubtype(card, "Item") || hasSubtype(card, "Pokémon Tool"));
            int count = Math.min(2, items.size());
            if (count > 0) {
                pause(ctx, ask(ctx, "ITEMS_FROM_DISCARD", count, count, items));
            }
        }

        @Override
        void answered(ChoiceMade made) {
            made.options().forEach(option -> {
                made.chooser().getDiscardPile().remove(option.getCardId());
                made.chooser().getHand().add(option.getCardId());
            });
        }
    }

    // --- Abilities ---

    /** Greninja: discard a Water Energy from the hand to put 3 damage counters on any opponent's Pokémon. */
    private static final class WaterShuriken extends Asking {
        WaterShuriken() {
            super("xy1-41", "Water Shuriken");
        }

        @Override
        void abilityUsed(InPlayPokemon user, GameContext ctx) {
            if (waterEnergy(ctx, current(ctx)) == null) {
                throw blocked("there is no Water Energy in your hand.");
            }
            pause(ctx, ask(ctx, "THREE_COUNTERS_TARGET", 0, 1, pokemon(rival(ctx).getAllPokemonInPlay()))
                .previous(new ChoiceOption(null, null, user.getInstanceId())));
        }

        @Override
        void answered(ChoiceMade made) {
            InPlayPokemon user = find(made.chooser(), made.choice().getPrevious().getPokemonInstanceId());
            if (made.first() == null) {
                user.getAbilitiesUsedThisTurn().remove(name);
                return;
            }
            String energy = waterEnergy(made.ctx(), made.chooser());
            made.chooser().getHand().remove(energy);
            made.chooser().getDiscardPile().add(energy);
            putDamage(made.ctx(), user, find(made.opponent(), made.first().getPokemonInstanceId()), 30, "DIRECT_DAMAGE");
        }

        private String waterEnergy(GameContext ctx, PlayerBoard board) {
            return board.getHand().stream()
                .filter(id -> "Water Energy".equals(cardName(ctx, id)))
                .findFirst()
                .orElse(null);
        }
    }

    /** Inkay: while Confused, evolves with a card from the deck. */
    private static final class UpsideDownEvolution extends Asking {
        UpsideDownEvolution() {
            super("xy1-74", "Upside-Down Evolution");
        }

        @Override
        void abilityUsed(InPlayPokemon user, GameContext ctx) {
            if (!user.getStatusConditions().contains(StatusCondition.CONFUSED)) {
                throw blocked("this Pokemon is not Confused.");
            }
            if (Evolution.isFirstTurnOfAPlayer(ctx.getTurnNumber())) {
                throw blocked("you cannot evolve on your first turn.");
            }
            if (user.getTurnsInPlay() < 1 || user.isEvolvedThisTurn()) {
                throw blocked("this Pokemon cannot evolve this turn.");
            }
            List<ChoiceOption> evolutions =
                cards(ctx, current(ctx).getDeck(), card -> EvosodaRules.canEvolve(user, card));
            searchDeck(ctx, "EVOLUTION_FROM_DECK", 1, evolutions);
            if (ctx.getPendingChoice() != null) {
                ctx.getPendingChoice().setPrevious(new ChoiceOption(null, null, user.getInstanceId()));
            }
        }

        @Override
        void answered(ChoiceMade made) {
            PlayerBoard board = made.chooser();
            if (made.first() != null) {
                board.getDeck().remove(made.first().getCardId());
                Evolution.evolve(made.ctx(), board, find(board, made.choice().getPrevious().getPokemonInstanceId()),
                    made.ctx().getCardLookup().get(made.first().getCardId()));
            }
            SecureShuffle.shuffle(board.getDeck());
        }
    }

    /** Aromatisse: moves a Fairy Energy between the player's Pokémon, as often as the player likes. */
    private static final class FairyTransfer extends Asking {
        FairyTransfer() {
            super("xy1-93", "Fairy Transfer");
        }

        @Override
        void abilityUsed(InPlayPokemon user, GameContext ctx) {
            List<InPlayPokemon> mine = current(ctx).getAllPokemonInPlay();
            List<ChoiceOption> fairy = attachedEnergies(mine).stream()
                .filter(energy -> AttachedEnergies.provides(energy.getCardId(), "Fairy", ctx))
                .toList();
            if (fairy.isEmpty() || mine.size() < 2) {
                throw blocked("there is no Fairy Energy to move.");
            }
            pause(ctx, ask(ctx, "FAIRY_ENERGY_TO_MOVE", 0, 1, fairy));
        }

        @Override
        void answered(ChoiceMade made) {
            if (made.choice().getPrevious() != null) {
                moveEnergy(made, made.chooser());
            } else if (made.first() != null) {
                List<InPlayPokemon> others = made.chooser().getAllPokemonInPlay().stream()
                    .filter(p -> !p.getInstanceId().equals(made.first().getPokemonInstanceId()))
                    .toList();
                pause(made.ctx(), ask(made.ctx(), "ENERGY_TARGET", 1, 1, pokemon(others)).previous(made.first()));
            }
        }
    }

    /** Swellow: the opponent switches the Active Pokémon and chooses the new one. */
    private static final class DriveOff extends Asking {
        DriveOff() {
            super("xy1-103", "Drive Off");
        }

        @Override
        void abilityUsed(InPlayPokemon user, GameContext ctx) {
            if (rival(ctx).getBench().isEmpty()) {
                throw blocked("the opponent has no Benched Pokemon.");
            }
            pause(ctx, ask(ctx, "NEW_ACTIVE", 1, 1, pokemon(rival(ctx).getBench())).playerId(rival(ctx).getUserId()));
        }

        @Override
        void answered(ChoiceMade made) {
            PlayerBoard board = made.chooser();
            InPlayPokemon leaving = board.getActive();
            InPlayPokemon entering = find(board, made.first().getPokemonInstanceId());
            board.getBench().set(board.getBench().indexOf(entering), leaving);
            board.setActive(entering);
            leaving.getStatusConditions().clear();
            made.ctx().enqueueEvent(ActivePokemonEventFactory.entered(
                made.ctx().getGameId(), board.getUserId(), entering, ActivePokemonEventFactory.SOURCE_SWITCH));
            made.ctx().enqueueEvent(GameEvent.builder()
                .eventType("POKEMON_SWITCHED")
                .gameId(made.ctx().getGameId())
                .payload(Map.of("playerId", board.getUserId(), "fromInstanceId", leaving.getInstanceId(),
                    "toInstanceId", entering.getInstanceId(), "reason", "ABILITY"))
                .build());
        }
    }

    /** What these cards have in common: one attack or Ability that asks, and waits for the answer. */
    private abstract static class Asking extends Xy1CardHandler {

        private final String cardId;
        final String name;

        Asking(String cardId, String name) {
            this.cardId = cardId;
            this.name = name;
        }

        void afterAttack(AttackRequest request, GameContext ctx) {
        }

        void abilityUsed(InPlayPokemon user, GameContext ctx) {
        }

        void answered(ChoiceMade made) {
        }

        @Override
        public String getCardId() {
            return cardId;
        }

        @Override
        public void onAfterDamageApplied(AttackRequest request, GameContext ctx) {
            if (isThisAttack(request, name)) {
                afterAttack(request, ctx);
            }
        }

        @Override
        public void onBeforeUseAbility(UseAbilityContext ability, GameContext ctx) {
            if (name.equals(ability.getAbilityName()) && hasCard(ability.getPokemon(), cardId)) {
                abilityUsed(ability.getPokemon(), ctx);
            }
        }

        @Override
        public void onChoiceMade(ChoiceMade made) {
            if (name.equals(made.choice().getSourceName())) {
                answered(made);
            }
        }

        PlayerBoard current(GameContext ctx) {
            return ctx.getPlayerBoard(ctx.getCurrentTurnPlayerId());
        }

        PlayerBoard rival(GameContext ctx) {
            return ctx.getOpponentBoard(ctx.getCurrentTurnPlayerId());
        }

        GameActionBlockedException blocked(String reason) {
            return new GameActionBlockedException(name + ": " + reason);
        }

        /** Asks the player whose turn it is; the first options are the suggested ones. */
        PendingChoice.PendingChoiceBuilder ask(GameContext ctx, String prompt, int min, int max, List<ChoiceOption> options) {
            return PendingChoice.builder()
                .playerId(ctx.getCurrentTurnPlayerId())
                .sourceCardId(cardId)
                .sourceName(name)
                .prompt(prompt)
                .min(min)
                .max(Math.min(max, options.size()))
                .options(new ArrayList<>(options))
                .suggested(firstIds(options, max));
        }

        PendingChoice.PendingChoiceBuilder yesOrNo(GameContext ctx, String prompt, boolean suggestYes) {
            return ask(ctx, prompt, 1, 1, List.of(
                new ChoiceOption(PendingChoice.YES, null, null), new ChoiceOption(PendingChoice.NO, null, null)))
                .suggested(List.of(suggestYes ? PendingChoice.YES : PendingChoice.NO));
        }

        void pause(GameContext ctx, PendingChoice.PendingChoiceBuilder choice) {
            ctx.setPendingChoice(choice.build());
        }

        boolean accepted(AttackRequest request) {
            return isThisAttack(request, name) && request.getChosen().contains(PendingChoice.YES);
        }

        /** Searches the player's deck. With nothing to take, the deck is shuffled anyway, as the cards say. */
        void searchDeck(GameContext ctx, String prompt, int max, List<ChoiceOption> found) {
            if (!found.isEmpty()) {
                pause(ctx, ask(ctx, prompt, 0, max, found));
                return;
            }
            SecureShuffle.shuffle(current(ctx).getDeck());
            ctx.enqueueEvent(GameEvent.builder()
                .eventType("DECK_SEARCH_NOOP")
                .gameId(ctx.getGameId())
                .payload(Map.of("playerId", ctx.getCurrentTurnPlayerId(), "attackName", name, "reason", "NO_ELIGIBLE"))
                .build());
        }

        /** The chosen cards are revealed and go to the hand; the deck is shuffled. */
        void takeFromDeck(ChoiceMade made) {
            List<String> taken = made.options().stream().map(ChoiceOption::getCardId).toList();
            taken.forEach(id -> {
                made.chooser().getDeck().remove(id);
                made.chooser().getHand().add(id);
            });
            SecureShuffle.shuffle(made.chooser().getDeck());
            if (!taken.isEmpty()) {
                reveal(made.ctx(), made.chooser(), made.choice().getSourceCardId(), name, "TAKEN_FROM_DECK", taken);
            }
        }
    }

    // --- shared by the cards above ---

    /** Shows cards of a player to the other one. */
    static void reveal(GameContext ctx, PlayerBoard owner, String sourceCardId, String source, String reason,
                       List<String> cardIds) {
        ctx.enqueueEvent(GameEvent.builder()
            .eventType("CARDS_REVEALED")
            .gameId(ctx.getGameId())
            .payload(Map.of("playerId", owner.getUserId(), "sourceCardId", sourceCardId, "attackName", source,
                "reason", reason, "cardIds", cardIds))
            .build());
    }

    private static void addDamage(AttackRequest request, int amount) {
        request.setBonusDamage(request.getBonusDamage() + amount);
    }

    /** The bonus is worth its cost when it turns the attack into a knock out. */
    private static boolean decidesKnockOut(InPlayPokemon defender, int damage, int bonus) {
        return defender.getCurrentHp() > damage && defender.getCurrentHp() <= damage + bonus;
    }

    private static List<String> firstIds(List<ChoiceOption> options, int count) {
        return options.stream().limit(count).map(ChoiceOption::getId).toList();
    }

    private static List<ChoiceOption> cards(GameContext ctx, List<String> zone, Predicate<Card> filter) {
        List<ChoiceOption> options = new ArrayList<>();
        for (int i = 0; i < zone.size(); i++) {
            Card card = ctx.getCardLookup().get(zone.get(i));
            if (card != null && filter.test(card)) {
                options.add(new ChoiceOption("card:" + i, card.getId(), null));
            }
        }
        return options;
    }

    private static List<ChoiceOption> basicEnergies(GameContext ctx, List<String> zone) {
        return cards(ctx, zone, card -> "Energy".equals(card.getSupertype()) && hasSubtype(card, "Basic"));
    }

    private static List<ChoiceOption> oneOfEachName(GameContext ctx, List<ChoiceOption> options) {
        Set<String> seen = new HashSet<>();
        return options.stream().filter(option -> seen.add(cardName(ctx, option.getCardId()))).toList();
    }

    private static boolean hasSubtype(Card card, String subtype) {
        return card.getSubtypes() != null && card.getSubtypes().contains(subtype);
    }

    private static String cardName(GameContext ctx, String cardId) {
        Card card = ctx.getCardLookup().get(cardId);
        return card == null ? "" : card.getName();
    }

    private static List<ChoiceOption> pokemon(List<InPlayPokemon> inPlay) {
        return inPlay.stream()
            .filter(p -> p.getCurrentHp() > 0)
            .map(p -> new ChoiceOption(p.getInstanceId(), p.getCardId(), p.getInstanceId()))
            .toList();
    }

    private static List<ChoiceOption> attachedEnergies(InPlayPokemon pokemon) {
        List<ChoiceOption> options = new ArrayList<>();
        for (int i = 0; i < pokemon.getAttachedEnergies().size(); i++) {
            options.add(new ChoiceOption(pokemon.getInstanceId() + ":" + i,
                pokemon.getAttachedEnergies().get(i), pokemon.getInstanceId()));
        }
        return options;
    }

    private static List<ChoiceOption> attachedEnergies(List<InPlayPokemon> inPlay) {
        return inPlay.stream().flatMap(p -> attachedEnergies(p).stream()).toList();
    }

    private static InPlayPokemon find(PlayerBoard board, String instanceId) {
        return board.getAllPokemonInPlay().stream()
            .filter(p -> Objects.equals(p.getInstanceId(), instanceId))
            .findFirst()
            .orElseThrow();
    }

    private static void discardEnergy(GameContext ctx, PlayerBoard owner, ChoiceOption energy) {
        InPlayPokemon pokemon = find(owner, energy.getPokemonInstanceId());
        pokemon.getAttachedEnergies().remove(energy.getCardId());
        owner.getDiscardPile().add(energy.getCardId());
        ctx.enqueueEvent(GameEvent.builder()
            .eventType("ENERGY_DISCARDED")
            .gameId(ctx.getGameId())
            .payload(Map.of("playerId", owner.getUserId(), "pokemonInstanceId", pokemon.getInstanceId(),
                "cardIds", List.of(energy.getCardId())))
            .build());
    }

    /** Second step of moving an Energy: from the Pokémon chosen before to the one chosen now. */
    private static void moveEnergy(ChoiceMade made, PlayerBoard owner) {
        ChoiceOption energy = made.choice().getPrevious();
        InPlayPokemon from = find(owner, energy.getPokemonInstanceId());
        InPlayPokemon to = find(owner, made.first().getPokemonInstanceId());
        from.getAttachedEnergies().remove(energy.getCardId());
        to.getAttachedEnergies().add(energy.getCardId());
        made.ctx().enqueueEvent(GameEvent.builder()
            .eventType("ENERGY_MOVED")
            .gameId(made.ctx().getGameId())
            .payload(Map.of("playerId", made.choice().getPlayerId(), "attackName", made.choice().getSourceName(),
                "fromInstanceId", from.getInstanceId(), "toInstanceId", to.getInstanceId(),
                "energyCardId", energy.getCardId()))
            .build());
    }

    private static void putDamage(GameContext ctx, InPlayPokemon source, InPlayPokemon target, int amount, String cause) {
        target.applyDamage(amount);
        boolean self = source == target;
        ctx.enqueueEvent(GameEvent.builder()
            .eventType("DAMAGE_DEALT")
            .gameId(ctx.getGameId())
            .payload(Map.of(
                "attackerId", source.getInstanceId(),
                "defenderId", target.getInstanceId(),
                "baseDamage", 0,
                "bonusDamage", 0,
                "finalDamage", amount,
                "direct", true,
                "selfDamage", self,
                "selfDamageCause", self ? cause : "",
                "damageSteps", DamageNarration.direct(cause, amount, source.getCardId(), "")))
            .build());
    }
}
