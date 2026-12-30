package ar.edu.utn.frc.tup.piii.game.engine;

import ar.edu.utn.frc.tup.piii.game.engine.model.CoinResult;
import ar.edu.utn.frc.tup.piii.game.engine.model.InPlayPokemon;
import ar.edu.utn.frc.tup.piii.game.engine.model.PendingChoice;
import ar.edu.utn.frc.tup.piii.game.engine.model.StatusCondition;
import ar.edu.utn.frc.tup.piii.game.engine.service.GameSnapshotService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static ar.edu.utn.frc.tup.piii.game.engine.RealCardMatch.P1;
import static ar.edu.utn.frc.tup.piii.game.engine.RealCardMatch.P2;
import static ar.edu.utn.frc.tup.piii.game.engine.RealCardMatch.energy;
import static ar.edu.utn.frc.tup.piii.game.engine.model.CoinResult.HEADS;
import static ar.edu.utn.frc.tup.piii.game.engine.model.CoinResult.TAILS;
import static org.assertj.core.api.Assertions.assertThat;

/** Attacks and Abilities that stop to ask a player, against the text of the real cards. */
class Xy1ChoiceCardsTest {

    /** Yveltal: 130 HP, so only an attack it is weak to (Lightning) knocks it out by accident. */
    private static final String STURDY = "xy1-78";
    private static final String GREAT_BALL = cardNamed("Great Ball");
    private static final String POTION = cardNamed("Super Potion");
    private static final String SHAUNA = cardNamed("Shauna");
    private static final String SYCAMORE = cardNamed("Professor Sycamore");

    // --- before the attack ---

    @ParameterizedTest
    @CsvSource({"YES,90,20", "NO,70,0"})
    void chargeDash(String answer, int damage, int recoil) {
        RealCardMatch match = match("xy1-19").attack("Charge Dash");
        assertThat(match.theirs.getActive().getDamage()).as("nothing happens until the player answers").isZero();
        choose(match, P1, answer);
        assertThat(match.theirs.getActive().getDamage()).isEqualTo(damage);
        assertThat(match.mine.getActive().getDamage()).isEqualTo(recoil);
        assertTurnPassed(match);
    }

    @ParameterizedTest
    @CsvSource({"YES,90,true", "NO,60,false"})
    void hypnoHeadbutt(String answer, int damage, boolean asleep) {
        RealCardMatch match = match("xy1-107");
        InPlayPokemon bibarel = match.mine.getActive();
        match.attack("Hypno Headbutt");
        match.coins.add(TAILS); // Asleep: flips between turns
        choose(match, P1, answer);
        assertThat(match.theirs.getActive().getDamage()).isEqualTo(damage);
        assertThat(bibarel.getStatusConditions().contains(StatusCondition.ASLEEP)).isEqualTo(asleep);
    }

    @ParameterizedTest
    @CsvSource({"YES,Fire,80", "YES,Water,30", "NO,Fire,30"})
    void magmaMantle(String answer, String topCard, int damage) {
        RealCardMatch match = match("xy1-21");
        match.mine.getDeck().add(0, energy(topCard));
        match.attack("Magma Mantle");
        choose(match, P1, answer);
        assertThat(match.theirs.getActive().getDamage()).isEqualTo(damage);
        assertThat(match.mine.getDiscardPile()).hasSize("YES".equals(answer) ? 1 : 0);
    }

    @ParameterizedTest
    @ValueSource(strings = {"xy1-46", "xy1-143"})
    void electronCrush(String emolga) {
        String vivillon = "xy1-17"; // 130 HP and no weakness to Lightning
        RealCardMatch match = new RealCardMatch(emolga, vivillon).attack("Electron Crush");
        PendingChoice choice = match.ctx.getPendingChoice();
        assertThat(choice.getOptions()).hasSameSizeAs(match.mine.getActive().getAttachedEnergies());
        int before = match.mine.getActive().getAttachedEnergies().size();
        choose(match, P1, choice.getOptions().get(0).getId());
        assertThat(match.theirs.getActive().getDamage()).isEqualTo(90);
        assertThat(match.mine.getActive().getAttachedEnergies()).hasSize(before - 1);
        assertThat(match.mine.getDiscardPile()).hasSize(1);

        RealCardMatch declined = new RealCardMatch(emolga, vivillon).attack("Electron Crush");
        choose(declined, P1);
        assertThat(declined.theirs.getActive().getDamage()).isEqualTo(60);
        assertThat(declined.mine.getDiscardPile()).isEmpty();
    }

    // --- after the damage ---

    @ParameterizedTest
    @ValueSource(strings = {"ASLEEP", "POISONED"})
    void conversionPowder(String condition) {
        RealCardMatch match = match("xy1-17").attack("Conversion Powder");
        match.coins.add(TAILS);
        choose(match, P1, condition);
        assertThat(match.theirs.getActive().getStatusConditions()).containsExactly(StatusCondition.valueOf(condition));
    }

    @Test
    void gogoatLeadTakesUpToTwoSupporters() {
        RealCardMatch match = match("xy1-19");
        match.mine.getDeck().addAll(List.of(SHAUNA, SYCAMORE, SHAUNA, POTION));
        match.attack("Lead");
        assertThat(cards(match)).containsExactlyInAnyOrder(SHAUNA, SYCAMORE, SHAUNA);
        List<String> ids = match.ctx.getPendingChoice().getOptions().stream().map(o -> o.getId()).limit(2).toList();
        choose(match, P1, ids.toArray(String[]::new));
        assertThat(match.mine.getHand()).containsExactlyInAnyOrder(SHAUNA, SYCAMORE);
        assertThat(match.mine.getDeck()).hasSize(22);
        assertThat(payload(match, "CARDS_REVEALED")).containsEntry("sourceCardId", "xy1-19");
    }

    @Test
    void clairvoyantEyeOrdersTheTopThreeCards() {
        RealCardMatch match = match("xy1-25");
        match.mine.getDeck().addAll(0, List.of(SHAUNA, POTION, SYCAMORE));
        match.attack("Clairvoyant Eye");
        choose(match, P1, optionFor(match, SYCAMORE), optionFor(match, SHAUNA), optionFor(match, POTION));
        assertThat(match.mine.getDeck().subList(0, 3)).containsExactly(SYCAMORE, SHAUNA, POTION);
        assertThat(match.mine.getDeck()).hasSize(23);
    }

    @Test
    void recyclePutsTheChosenCardOnTopOfTheDeck() {
        RealCardMatch match = match("xy1-38");
        match.mine.getDiscardPile().addAll(List.of(POTION, SHAUNA));
        match.attack("Recycle");
        choose(match, P1, optionFor(match, SHAUNA));
        assertThat(match.mine.getDeck().get(0)).isEqualTo(SHAUNA);
        assertThat(match.mine.getDiscardPile()).containsExactly(POTION);
    }

    @Test
    void eerieImpulseReachesTheBench() {
        RealCardMatch match = match("xy1-45");
        InPlayPokemon benched = match.inPlay("xy1-3");
        benched.getAttachedEnergies().add(energy("Grass"));
        match.theirs.getBench().add(benched);
        match.attack("Eerie Impulse", HEADS);
        choose(match, P1, optionFor(match, energy("Grass")));
        assertThat(benched.getAttachedEnergies()).isEmpty();
        assertThat(match.theirs.getDiscardPile()).containsExactly(energy("Grass"));

        RealCardMatch tails = match("xy1-45");
        tails.theirs.getActive().getAttachedEnergies().add(energy("Grass"));
        tails.attack("Eerie Impulse", TAILS);
        assertThat(tails.ctx.getPendingChoice()).isNull();
        assertTurnPassed(tails);
    }

    @Test
    void trickyStepsMovesAnEnergyBeforeTheKnockOut() {
        RealCardMatch match = match("xy1-50");
        InPlayPokemon benched = match.inPlay("xy1-3");
        match.theirs.getBench().add(benched);
        match.theirs.getActive().getAttachedEnergies().add(energy("Darkness"));
        match.theirs.getActive().applyDamage(match.theirs.getActive().getMaxHp() - 20);
        match.attack("Tricky Steps");
        choose(match, P1, optionFor(match, energy("Darkness")));
        choose(match, P1, benched.getInstanceId());
        assertThat(benched.getAttachedEnergies()).containsExactly(energy("Darkness"));
        assertThat(match.events("POKEMON_KO")).as("the knock out comes after the effect").isEqualTo(1);

        RealCardMatch declined = match("xy1-50");
        declined.theirs.getBench().add(declined.inPlay("xy1-3"));
        declined.theirs.getActive().getAttachedEnergies().add(energy("Darkness"));
        declined.attack("Tricky Steps");
        choose(declined, P1);
        assertThat(declined.theirs.getActive().getAttachedEnergies()).containsExactly(energy("Darkness"));
        assertTurnPassed(declined);
    }

    @Test
    void mineShowsTheTopCardOfTheOpponentsDeck() {
        RealCardMatch match = match("xy1-58");
        match.theirs.getDeck().add(0, SHAUNA);
        match.attack("Mine");
        assertThat(match.ctx.getPendingChoice().getShownCardId()).isEqualTo(SHAUNA);
        choose(match, P1, "NO");
        assertThat(match.theirs.getHand()).as("not shuffled: the opponent draws it").containsExactly(SHAUNA);
    }

    @Test
    void mentalTrashLetsTheOpponentChooseWhatToDiscard() {
        RealCardMatch match = match("xy1-76");
        match.theirs.getHand().addAll(List.of(POTION, SHAUNA, SYCAMORE));
        match.attack("Mental Trash", HEADS, TAILS, HEADS, TAILS);
        assertThat(match.ctx.getPendingChoice().getPlayerId()).isEqualTo(P2);
        assertThat(payload(match, "COIN_FLIP"))
            .containsEntry("reason", "FLIP_TAILS_DISCARD_FROM_HAND")
            .containsEntry("tailsCount", 2)
            .containsEntry("discardCount", 2)
            .containsEntry("coins", 4);
        choose(match, P2, optionFor(match, POTION), optionFor(match, SYCAMORE));
        assertThat(match.theirs.getDiscardPile()).containsExactlyInAnyOrder(POTION, SYCAMORE);
        assertThat(match.theirs.getHand()).contains(SHAUNA);
        assertTurnPassed(match);
    }

    @Test
    void gatherEnergyAttachesABasicEnergyFromTheDeck() {
        RealCardMatch match = match("xy1-89");
        InPlayPokemon benched = match.inPlay("xy1-3");
        match.mine.getBench().add(benched);
        match.mine.getDeck().addAll(List.of(energy("Fairy"), POTION));
        match.attack("Gather Energy");
        assertThat(cards(match)).as("one of each type").containsExactlyInAnyOrder(energy("Metal"), energy("Fairy"));
        choose(match, P1, optionFor(match, energy("Fairy")));
        choose(match, P1, benched.getInstanceId());
        assertThat(benched.getAttachedEnergies()).containsExactly(energy("Fairy"));
        assertThat(match.mine.getDeck()).hasSize(21).doesNotContain(energy("Fairy"));
    }

    @Test
    void energySalonTakesThreeDifferentTypes() {
        RealCardMatch match = match("xy1-105");
        match.mine.getDeck().addAll(List.of(energy("Fire"), energy("Fire"), energy("Water"), energy("Grass")));
        match.attack("Energy Salon");
        choose(match, P1, optionFor(match, energy("Fire")), optionFor(match, energy("Water")), optionFor(match, energy("Grass")));
        assertThat(match.mine.getHand()).containsExactlyInAnyOrder(energy("Fire"), energy("Water"), energy("Grass"));
    }

    @Test
    void pickupTakesTwoItemsFromTheDiscardPile() {
        RealCardMatch match = match("xy1-112");
        String muscleBand = cardNamed("Muscle Band"); // a Pokémon Tool is an Item card
        match.mine.getDiscardPile().addAll(List.of(muscleBand, SHAUNA, GREAT_BALL));
        match.attack("Pickup");
        choose(match, P1, optionFor(match, muscleBand), optionFor(match, GREAT_BALL));
        assertThat(match.mine.getHand()).containsExactlyInAnyOrder(muscleBand, GREAT_BALL);
        assertThat(match.mine.getDiscardPile()).containsExactly(SHAUNA);
    }

    @Test
    void anAttackWithNothingToChooseEndsTheTurn() {
        for (String[] attack : new String[][] {{"xy1-19", "Lead"}, {"xy1-38", "Recycle"}, {"xy1-112", "Pickup"}}) {
            assertTurnPassed(match(attack[0]).attack(attack[1]));
        }
    }

    // --- Abilities ---

    @Test
    void waterShurikenDiscardsAWaterEnergyAndCanKnockOutTheBench() {
        RealCardMatch match = match("xy1-41");
        InPlayPokemon benched = match.inPlay("xy1-3");
        benched.applyDamage(benched.getMaxHp() - 30);
        match.theirs.getBench().add(benched);
        assertThat(ability(match, "Water Shuriken")).contains("no Water Energy");

        match.mine.getHand().add(energy("Water"));
        assertThat(ability(match, "Water Shuriken")).isNull();
        choose(match, P1, benched.getInstanceId());
        assertThat(match.mine.getHand()).isEmpty();
        assertThat(match.mine.getDiscardPile()).containsExactly(energy("Water"));
        assertThat(match.events("POKEMON_KO")).isEqualTo(1);
    }

    @Test
    void theMatchGoesOnAfterAnAbilityKnocksOutTheActive() {
        RealCardMatch match = match("xy1-41");
        match.mine.getHand().add(energy("Water"));
        match.theirs.getActive().applyDamage(match.theirs.getActive().getMaxHp() - 30);
        InPlayPokemon benched = match.inPlay("xy1-3");
        match.theirs.getBench().add(benched);
        ability(match, "Water Shuriken");
        choose(match, P1, match.theirs.getActive().getInstanceId());

        match.act(new GameAction(ActionType.TAKE_PRIZE, P1, null, null, null, null));
        match.act(new GameAction(ActionType.REPLACE_ACTIVE_AFTER_KO, P2, null, benched.getInstanceId(), null, null));

        assertThat(match.theirs.getActive()).isSameAs(benched);
        assertThat(match.mine.getPrizesCount()).isEqualTo(5);
        assertThat(match.ctx.getCurrentTurnPlayerId()).as("the Ability does not end the turn").isEqualTo(P1);
        assertThat(match.ctx.getCurrentState().getName()).isEqualTo("MAIN_PHASE");
    }

    @ParameterizedTest
    @CsvSource({"HEADS,90,20", "TAILS,0,30"})
    void aConfusedAttackerAnswersBeforeFlipping(String coin, int damage, int selfDamage) {
        RealCardMatch match = match("xy1-19");
        match.mine.getActive().getStatusConditions().add(StatusCondition.CONFUSED);
        match.attack("Charge Dash");
        match.coins.add(CoinResult.valueOf(coin));
        choose(match, P1, "YES");
        assertThat(match.theirs.getActive().getDamage()).isEqualTo(damage);
        assertThat(match.mine.getActive().getDamage()).isEqualTo(selfDamage);
        assertTurnPassed(match);
    }

    @Test
    void waterShurikenCanBeCancelledAndUsedLater() {
        RealCardMatch match = match("xy1-41");
        match.mine.getHand().add(energy("Water"));
        ability(match, "Water Shuriken");
        choose(match, P1);
        assertThat(match.mine.getHand()).containsExactly(energy("Water"));
        assertThat(match.events("ABILITY_USED")).isZero();

        assertThat(ability(match, "Water Shuriken")).isNull();
        choose(match, P1, match.theirs.getActive().getInstanceId());
        assertThat(match.theirs.getActive().getDamage()).isEqualTo(30);
        assertThat(match.events("ABILITY_USED")).isEqualTo(1);
    }

    @Test
    void upsideDownEvolutionNeedsConfusion() {
        RealCardMatch match = match("xy1-74");
        match.mine.getDeck().addAll(List.of("xy1-76", POTION));
        assertThat(ability(match, "Upside-Down Evolution")).contains("not Confused");

        match.mine.getActive().getStatusConditions().add(StatusCondition.CONFUSED);
        match.mine.getActive().applyDamage(10);
        assertThat(ability(match, "Upside-Down Evolution")).isNull();
        assertThat(cards(match)).containsExactly("xy1-76");
        choose(match, P1, optionFor(match, "xy1-76"));
        assertThat(match.mine.getActive().getName()).isEqualTo("Malamar");
        assertThat(match.mine.getActive().getDamage()).isEqualTo(10);
        assertThat(match.mine.getActive().getStatusConditions()).isEmpty();
    }

    @Test
    void fairyTransferCanBeUsedMoreThanOncePerTurn() {
        RealCardMatch match = match("xy1-93");
        InPlayPokemon benched = match.inPlay("xy1-3");
        match.mine.getBench().add(benched);
        match.mine.getActive().getAttachedEnergies().addAll(List.of(energy("Fairy"), energy("Water"), energy("Fairy")));
        for (int i = 0; i < 2; i++) {
            assertThat(ability(match, "Fairy Transfer")).isNull();
            choose(match, P1, optionFor(match, energy("Fairy")));
            choose(match, P1, benched.getInstanceId());
        }
        assertThat(benched.getAttachedEnergies()).containsExactly(energy("Fairy"), energy("Fairy"));
        assertThat(match.mine.getActive().getAttachedEnergies()).containsExactly(energy("Water"));
    }

    @Test
    void driveOffLetsTheOpponentChooseTheNewActive() {
        RealCardMatch match = match("xy1-103");
        InPlayPokemon first = match.inPlay("xy1-3");
        InPlayPokemon second = match.inPlay("xy1-17");
        match.theirs.getBench().addAll(List.of(first, second));
        InPlayPokemon leaving = match.theirs.getActive();
        leaving.getStatusConditions().add(StatusCondition.CONFUSED);
        assertThat(ability(match, "Drive Off")).isNull();
        assertThat(match.ctx.getPendingChoice().getPlayerId()).isEqualTo(P2);
        choose(match, P2, second.getInstanceId());
        assertThat(match.theirs.getActive()).isSameAs(second);
        assertThat(match.theirs.getBench()).containsExactly(first, leaving);
        assertThat(leaving.getStatusConditions()).isEmpty();
        assertThat(match.ctx.getCurrentTurnPlayerId()).as("player 1 keeps playing").isEqualTo(P1);
        assertThat(ability(match, "Drive Off")).contains("already used");
    }

    // --- the choice itself ---

    @Test
    void rejectsAnswersThatAreNotOffered() {
        RealCardMatch match = match("xy1-19").attack("Charge Dash");
        for (List<String> answer : List.of(List.<String>of(), List.of("YES", "NO"), List.of("MAYBE"))) {
            match.ctx.handleAction(answer(P1, answer));
            assertThat(match.ctx.getLastResult().success()).as("%s", answer).isFalse();
        }
        match.ctx.handleAction(answer(P2, List.of("YES")));
        assertThat(match.ctx.getLastResult().success()).as("the other player cannot answer").isFalse();
        assertThat(match.ctx.getPendingChoice()).isNotNull();
    }

    @Test
    void theSuggestedAnswerIsAlwaysValid() {
        RealCardMatch match = match("xy1-76");
        match.theirs.getHand().addAll(List.of(POTION, SHAUNA, SYCAMORE));
        match.attack("Mental Trash", TAILS, TAILS, HEADS, HEADS);
        choose(match, P2, match.ctx.getPendingChoice().getSuggested().toArray(String[]::new));
        assertThat(match.theirs.getDiscardPile()).hasSize(2);
    }

    @Test
    void aPendingChoiceSurvivesSavingTheMatch() {
        RealCardMatch match = match("xy1-50");
        match.theirs.getBench().add(match.inPlay("xy1-3"));
        match.theirs.getActive().getAttachedEnergies().add(energy("Darkness"));
        match.attack("Tricky Steps");
        choose(match, P1, optionFor(match, energy("Darkness")));
        GameSnapshotService snapshots = new GameSnapshotService();
        GameContext loaded = snapshots.deserialize(snapshots.serialize(match.ctx));
        assertThat(loaded.getPendingChoice()).isEqualTo(match.ctx.getPendingChoice());
    }

    private static RealCardMatch match(String active) {
        return new RealCardMatch(active, STURDY);
    }

    private static void choose(RealCardMatch match, Long player, String... ids) {
        assertThat(match.ctx.getPendingChoice()).as("a pending choice").isNotNull();
        match.act(answer(player, Arrays.asList(ids)));
    }

    private static GameAction answer(Long player, List<String> ids) {
        return new GameAction(ActionType.SELECT_CHOICE, player, null, null, null, Map.of("selectedOptionIds", ids));
    }

    /** @return why the Ability was rejected, or null if it was accepted */
    private static String ability(RealCardMatch match, String name) {
        try {
            match.ctx.handleAction(new GameAction(ActionType.USE_ABILITY, P1, null,
                match.mine.getActive().getInstanceId(), name, null));
        } catch (RuntimeException e) {
            return e.getMessage();
        }
        return match.ctx.getLastResult().success() ? null : match.ctx.getLastResult().error();
    }

    private static List<String> cards(RealCardMatch match) {
        return match.ctx.getPendingChoice().getOptions().stream().map(o -> o.getCardId()).toList();
    }

    private static String optionFor(RealCardMatch match, String cardId) {
        return match.ctx.getPendingChoice().getOptions().stream()
            .filter(o -> cardId.equals(o.getCardId())).findFirst().orElseThrow().getId();
    }

    @Test
    void mentalTrashSaysHowManyCardsAreReallyDiscarded() {
        RealCardMatch match = match("xy1-76");
        match.theirs.getHand().add(POTION);
        match.attack("Mental Trash", TAILS, TAILS, TAILS, HEADS);
        assertThat(payload(match, "COIN_FLIP")).containsEntry("tailsCount", 3).containsEntry("discardCount", 1);
    }

    private static Map<String, Object> payload(RealCardMatch match, String eventType) {
        return match.ctx.getPendingEvents().stream()
            .filter(e -> eventType.equals(e.getEventType()))
            .findFirst().orElseThrow().getPayload();
    }

    private static String cardNamed(String name) {
        return RealCardMatch.CARDS.values().stream().filter(c -> name.equals(c.getName())).findFirst().orElseThrow().getId();
    }

    private static void assertTurnPassed(RealCardMatch match) {
        assertThat(match.ctx.getPendingChoice()).isNull();
        assertThat(match.ctx.getCurrentTurnPlayerId()).isEqualTo(P2);
    }
}
