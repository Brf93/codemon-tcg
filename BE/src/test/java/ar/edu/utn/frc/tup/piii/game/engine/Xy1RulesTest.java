package ar.edu.utn.frc.tup.piii.game.engine;

import ar.edu.utn.frc.tup.piii.game.engine.model.InPlayPokemon;
import ar.edu.utn.frc.tup.piii.game.engine.model.StatusCondition;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;
import java.util.Map;

import static ar.edu.utn.frc.tup.piii.game.engine.RealCardMatch.P1;
import static ar.edu.utn.frc.tup.piii.game.engine.RealCardMatch.P2;
import static ar.edu.utn.frc.tup.piii.game.engine.model.CoinResult.HEADS;
import static ar.edu.utn.frc.tup.piii.game.engine.model.CoinResult.TAILS;
import static org.assertj.core.api.Assertions.assertThat;

/** What the cards say, checked by playing them. */
class Xy1RulesTest {

    private static final String TANK = "xy1-1"; // Venusaur-EX, 180 HP, no resistances

    @ParameterizedTest
    @CsvSource({
        "xy1-16, Stun Spore", "xy1-32, Clamp Crush", "xy1-40, Lick", "xy1-42, Nuzzle",
        "xy1-88, Body Slam", "xy1-101, Glare", "xy1-105, Fake Out",
    })
    void paralyzing_attacks_need_heads(String card, String attack) {
        RealCardMatch heads = new RealCardMatch(card, TANK).attack(attack, HEADS);
        assertThat(heads.theirs.getActive().getStatusConditions()).containsExactly(StatusCondition.PARALYZED);
        assertThat(heads.events("COIN_FLIP")).isEqualTo(1);

        RealCardMatch tails = new RealCardMatch(card, TANK).attack(attack, TAILS);
        assertThat(tails.theirs.getActive().getStatusConditions()).isEmpty();
    }

    @Test
    void a_paralyzed_pokemon_cannot_attack_nor_retreat_during_its_owners_turn_only() {
        RealCardMatch match = new RealCardMatch("xy1-88", TANK);
        InPlayPokemon bench = match.inPlay("xy1-42");
        match.theirs.getBench().add(bench);
        match.theirs.getActive().getAttachedEnergies().addAll(List.of("xy1-132", "xy1-132", "xy1-132", "xy1-132"));
        match.attack("Body Slam", HEADS);
        assertThat(match.ctx.getCurrentTurnPlayerId()).isEqualTo(P2);

        match.ctx.handleAction(new GameAction(ActionType.DECLARE_ATTACK, P2, null, null, "Poison Powder", null));
        assertThat(match.ctx.getLastResult().success()).isFalse();
        match.ctx.handleAction(new GameAction(ActionType.RETREAT, P2, null, bench.getInstanceId(), null, null));
        assertThat(match.ctx.getLastResult().success()).isFalse();

        match.act(new GameAction(ActionType.END_TURN, P2, null, null, null, null));
        assertThat(match.theirs.getActive().getStatusConditions()).isEmpty();
    }

    @Test
    void clamp_crush_decides_both_effects_with_one_coin() {
        RealCardMatch heads = new RealCardMatch("xy1-32", TANK);
        heads.theirs.getActive().getAttachedEnergies().add("xy1-132");
        heads.attack("Clamp Crush", HEADS);
        assertThat(heads.theirs.getActive().getAttachedEnergies()).isEmpty();

        RealCardMatch tails = new RealCardMatch("xy1-32", TANK);
        tails.theirs.getActive().getAttachedEnergies().add("xy1-132");
        tails.attack("Clamp Crush", TAILS);
        assertThat(tails.theirs.getActive().getAttachedEnergies()).hasSize(1);
    }

    @Test
    void dynamic_punch_decides_damage_and_confusion_with_one_coin() {
        RealCardMatch heads = new RealCardMatch("xy1-67", TANK).attack("Dynamic Punch", HEADS);
        assertThat(heads.theirs.getActive().getDamage()).isEqualTo(100);
        assertThat(heads.theirs.getActive().getStatusConditions()).containsExactly(StatusCondition.CONFUSED);

        RealCardMatch tails = new RealCardMatch("xy1-67", TANK).attack("Dynamic Punch", TAILS);
        assertThat(tails.theirs.getActive().getDamage()).isEqualTo(60);
        assertThat(tails.theirs.getActive().getStatusConditions()).isEmpty();
    }

    @Test
    void distortion_beam_sleeps_on_heads_and_confuses_on_tails() {
        // The second coin on heads is the sleep check between turns.
        RealCardMatch heads = new RealCardMatch("xy1-76", TANK).attack("Distortion Beam", HEADS, TAILS);
        assertThat(heads.theirs.getActive().getStatusConditions()).containsExactly(StatusCondition.ASLEEP);

        RealCardMatch tails = new RealCardMatch("xy1-76", TANK).attack("Distortion Beam", TAILS);
        assertThat(tails.theirs.getActive().getStatusConditions()).containsExactly(StatusCondition.CONFUSED);
    }

    @Test
    void night_claw_discards_two_energy_only_on_tails() {
        RealCardMatch heads = new RealCardMatch("xy1-73", TANK).attack("Night Claw", HEADS);
        assertThat(heads.mine.getActive().getAttachedEnergies()).hasSize(3);

        RealCardMatch tails = new RealCardMatch("xy1-73", TANK).attack("Night Claw", TAILS);
        assertThat(tails.mine.getActive().getAttachedEnergies()).hasSize(1);
        assertThat(tails.mine.getDiscardPile()).hasSize(2);
    }

    @Test
    void nasty_plot_takes_any_card_without_showing_it() {
        RealCardMatch match = new RealCardMatch("xy1-72", TANK);
        match.mine.getDeck().add("xy1-122");
        match.attack("Nasty Plot");
        assertThat(match.ctx.getPendingDeckSearch().getEligibleCardIds()).contains("xy1-122", "xy1-139");

        match.act(new GameAction(ActionType.SELECT_DECK_SEARCH_TARGET, P1, "xy1-122", null, null, null));

        assertThat(match.mine.getHand()).containsExactly("xy1-122");
        assertThat(match.ctx.getCurrentTurnPlayerId()).isEqualTo(P2);
        assertThat(match.ctx.getPendingEvents())
            .filteredOn(e -> "DECK_SEARCH_RESOLVED".equals(e.getEventType()))
            .singleElement()
            .satisfies(e -> assertThat(e.getPayload()).containsEntry("took", true).containsEntry("cardId", ""));
    }

    @Test
    void running_out_of_cards_loses_only_when_the_player_cannot_draw() {
        RealCardMatch match = new RealCardMatch("xy1-94", TANK);
        match.mine.getDeck().clear();

        match.act(new GameAction(ActionType.END_TURN, P1, null, null, null, null));
        assertThat(match.ctx.isFinished()).isFalse();

        match.act(new GameAction(ActionType.END_TURN, P2, null, null, null, null));
        assertThat(match.ctx.getWinnerId()).isEqualTo(P2);
        assertThat(match.ctx.getEndReason()).isEqualTo("DECK_EMPTY");
    }

    @Test
    void y_cyclone_resolves_the_knock_out_after_moving_the_energy() {
        RealCardMatch match = new RealCardMatch("xy1-79", "xy1-42");
        match.theirs.getBench().add(match.inPlay("xy1-42"));
        InPlayPokemon mine = match.inPlay("xy1-72");
        match.mine.getBench().add(mine);
        match.attack("Y Cyclone");

        match.act(new GameAction(ActionType.SELECT_ENERGY_MOVE, P1, null, mine.getInstanceId(), null,
            Map.of("energyIndex", 0)));

        assertThat(match.theirs.getActive()).isNull();
        assertThat(match.ctx.getAwaitingPrizePlayerId()).isEqualTo(P1);
        assertThat(match.ctx.getCurrentStateName()).isEqualTo("AWAIT_PRIZE");
    }

    @Test
    void break_through_resolves_the_active_and_the_bench_knock_outs_together() {
        RealCardMatch match = new RealCardMatch("xy1-97", "xy1-42");
        InPlayPokemon hurt = match.inPlay("xy1-42");
        hurt.applyDamage(40);
        match.theirs.getBench().addAll(List.of(hurt, match.inPlay("xy1-42")));
        match.attack("Break Through");

        match.act(new GameAction(ActionType.SELECT_BENCH_TARGETS, P1, null, null, null,
            Map.of("selectedInstanceIds", List.of(hurt.getInstanceId()))));

        assertThat(match.events("POKEMON_KO")).isEqualTo(2);
        assertThat(match.ctx.getPendingPrizesCount()).isEqualTo(2);
    }

    @Test
    void double_knock_out_of_the_last_pokemon_restarts_the_match_with_one_prize_each() {
        RealCardMatch match = new RealCardMatch("xy1-90", "xy1-42");
        match.mine.getActive().applyDamage(90);
        for (var board : List.of(match.mine, match.theirs)) {
            board.getDeck().clear();
            // 60 cards: Active, 6 prizes, 2 discarded and the deck; the attack cost is paid with 3 more.
            board.getDiscardPile().addAll(List.of("xy1-42", "xy1-42"));
            while (board.getDeck().size() < (board == match.mine ? 48 : 51)) {
                board.getDeck().add("xy1-42");
            }
        }
        match.attack("Double-Edge");

        assertThat(match.ctx.isSuddenDeath()).isTrue();
        assertThat(match.ctx.isFinished()).isFalse();
        assertThat(match.ctx.getCurrentStateName()).isEqualTo("SETUP");
        assertThat(match.ctx.getTurnNumber()).isZero();
        for (var board : List.of(match.mine, match.theirs)) {
            assertThat(board.getHand()).hasSize(7);
            assertThat(board.getDeck()).hasSize(53);
            assertThat(board.getDiscardPile()).isEmpty();
        }
    }
}
