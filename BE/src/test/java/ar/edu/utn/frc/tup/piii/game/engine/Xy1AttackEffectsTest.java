package ar.edu.utn.frc.tup.piii.game.engine;

import ar.edu.utn.frc.tup.piii.game.engine.model.CoinResult;
import ar.edu.utn.frc.tup.piii.game.engine.model.InPlayPokemon;
import ar.edu.utn.frc.tup.piii.game.engine.model.StatusCondition;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static ar.edu.utn.frc.tup.piii.game.engine.RealCardMatch.P1;
import static ar.edu.utn.frc.tup.piii.game.engine.RealCardMatch.P2;
import static ar.edu.utn.frc.tup.piii.game.engine.RealCardMatch.energy;
import static ar.edu.utn.frc.tup.piii.game.engine.model.CoinResult.HEADS;
import static ar.edu.utn.frc.tup.piii.game.engine.model.CoinResult.TAILS;
import static org.assertj.core.api.Assertions.assertThat;

/** Attacks and abilities that resolve on their own, played with the real cards. */
class Xy1AttackEffectsTest {

    private static final String TANK = "xy1-1"; // Venusaur-EX: Grass, 180 HP, weak to Fire
    private static final String RAINBOW = "xy1-131";

    private int damage(RealCardMatch match) {
        return match.theirs.getActive().getDamage();
    }

    private RealCardMatch match(String attacker) {
        return new RealCardMatch(attacker, TANK);
    }

    @Test
    void leaf_munch_hurts_grass_pokemon_more() {
        assertThat(damage(match("xy1-3").attack("Leaf Munch"))).isEqualTo(30);
        assertThat(damage(new RealCardMatch("xy1-3", "xy1-97").attack("Leaf Munch"))).isEqualTo(10);
    }

    @Test
    void colorful_wind_counts_each_type_of_basic_energy_once() {
        RealCardMatch match = match("xy1-17");
        match.mine.getActive().getAttachedEnergies()
            .addAll(List.of(energy("Water"), energy("Water"), energy("Fairy"), RAINBOW));
        int types = (int) (2 + costTypes("xy1-17", "Colorful Wind"));
        assertThat(damage(match.attack("Colorful Wind"))).isEqualTo(30 + 30 * types);
    }

    /** Types the cost adds on top of Water and Fairy. */
    private long costTypes(String card, String attack) {
        java.util.Set<String> paid = new java.util.HashSet<>();
        RealCardMatch.CARDS.get(card).getAttacks().forEach(a -> {
            if (attack.equals(a.path("name").asText())) {
                a.path("cost").forEach(c -> paid.add(energy(c.asText())));
            }
        });
        paid.removeAll(List.of(energy("Water"), energy("Fairy")));
        return paid.size();
    }

    @Test
    void core_splash_needs_psychic_energy_and_rainbow_is_psychic() {
        assertThat(damage(match("xy1-34").attack("Core Splash"))).isEqualTo(60);
        for (String extra : List.of(energy("Psychic"), RAINBOW)) {
            RealCardMatch match = match("xy1-34");
            match.mine.getActive().getAttachedEnergies().add(extra);
            assertThat(damage(match.attack("Core Splash"))).isEqualTo(90);
        }
    }

    @Test
    void cosmic_spin_needs_lunatone_on_the_bench() {
        assertThat(damage(match("xy1-64").attack("Cosmic Spin"))).isEqualTo(10);
        RealCardMatch match = match("xy1-64");
        match.mine.getBench().add(match.inPlay("xy1-63"));
        assertThat(damage(match.attack("Cosmic Spin"))).isEqualTo(40);
    }

    @Test
    void rock_black_flips_a_coin_per_fighting_energy() {
        RealCardMatch match = match("xy1-62");
        int fighting = 0;
        for (var attack : RealCardMatch.CARDS.get("xy1-62").getAttacks()) {
            if ("Rock Black".equals(attack.path("name").asText())) {
                for (var c : attack.path("cost")) {
                    fighting += "Fighting".equals(c.asText()) ? 1 : 0;
                }
            }
        }
        CoinResult[] coins = java.util.stream.IntStream.range(0, fighting)
            .mapToObj(i -> i == 0 ? TAILS : HEADS).toArray(CoinResult[]::new);
        assertThat(damage(match.attack("Rock Black", coins))).isEqualTo(50 * (fighting - 1));
        assertThat(match.events("COIN_FLIP")).isEqualTo(1);
    }

    @Test
    void wake_up_slap_hits_harder_and_cures_the_target() {
        assertThat(damage(match("xy1-67").attack("Wake-Up Slap"))).isEqualTo(30);
        RealCardMatch match = match("xy1-67");
        match.theirs.getActive().getStatusConditions()
            .addAll(List.of(StatusCondition.POISONED, StatusCondition.CONFUSED));
        assertThat(damage(match.attack("Wake-Up Slap"))).isEqualTo(90);
        assertThat(match.theirs.getActive().getStatusConditions()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"xy1-80", "xy1-145"})
    void skarmory_ex(String skarmory) {
        RealCardMatch joust = match(skarmory);
        joust.theirs.getActive().setAttachedTool("xy1-119"); // Hard Charm would take 20 off
        assertThat(damage(joust.attack("Joust"))).isEqualTo(30);
        assertThat(joust.theirs.getActive().getAttachedTool()).isNull();
        assertThat(joust.theirs.getDiscardPile()).contains("xy1-119");

        assertThat(damage(match(skarmory).attack("Tailspin Piledriver"))).isEqualTo(80);
        RealCardMatch hurt = match(skarmory);
        hurt.theirs.getActive().applyDamage(10);
        assertThat(damage(hurt.attack("Tailspin Piledriver"))).isEqualTo(10 + 120);
    }

    @Test
    void attacks_that_count_damage_counters() {
        RealCardMatch rage = match("xy1-99");
        rage.mine.getActive().applyDamage(30);
        assertThat(damage(rage.attack("Rage"))).isEqualTo(50);

        RealCardMatch bite = match("xy1-101");
        bite.theirs.getActive().applyDamage(40);
        assertThat(damage(bite.attack("Second Bite"))).isEqualTo(40 + 50);

        RealCardMatch anger = match("xy1-100");
        anger.mine.getActive().applyDamage(30);
        assertThat(damage(anger.attack("Seething Anger", HEADS, TAILS, HEADS))).isEqualTo(60);

        assertThat(damage(match("xy1-100").attack("Seething Anger"))).isZero();
    }

    @Test
    void eerie_voice_reaches_every_opposing_pokemon() {
        RealCardMatch match = match("xy1-57");
        match.theirs.getBench().addAll(List.of(match.inPlay("xy1-42"), match.inPlay("xy1-42")));
        match.attack("Eerie Voice");
        assertThat(match.theirs.getAllPokemonInPlay()).extracting(InPlayPokemon::getDamage).containsOnly(20);
    }

    @Test
    void spirit_scream_leaves_both_active_pokemon_with_ten_hp() {
        RealCardMatch match = match("xy1-57").attack("Spirit Scream");
        assertThat(match.theirs.getActive().getCurrentHp()).isEqualTo(10);
        assertThat(match.mine.getActive().getCurrentHp()).isEqualTo(10);
    }

    @Test
    void mad_mountain_discards_one_card_per_counter_only_with_two_heads() {
        RealCardMatch match = match("xy1-61");
        match.mine.getActive().applyDamage(30);
        match.attack("Mad Mountain", HEADS, HEADS);
        assertThat(match.theirs.getDiscardPile()).hasSize(3);

        RealCardMatch tails = match("xy1-61");
        tails.mine.getActive().applyDamage(30);
        assertThat(tails.attack("Mad Mountain", HEADS, TAILS).theirs.getDiscardPile()).isEmpty();
    }

    @Test
    void hammer_arm_discards_the_top_card_of_the_other_deck() {
        RealCardMatch match = match("xy1-66");
        match.theirs.getDeck().add(0, "xy1-122");
        assertThat(match.attack("Hammer Arm").theirs.getDiscardPile()).containsExactly("xy1-122");
    }

    @Test
    void dig_out_attaches_only_a_fighting_energy() {
        RealCardMatch match = match("xy1-60");
        match.mine.getDeck().add(0, energy("Fighting"));
        int attached = match.attack("Dig Out").mine.getActive().getAttachedEnergies().size();
        assertThat(match.mine.getDiscardPile()).isEmpty();

        RealCardMatch other = match("xy1-60").attack("Dig Out");
        assertThat(other.mine.getActive().getAttachedEnergies()).hasSize(attached - 1);
        assertThat(other.mine.getDiscardPile()).containsExactly(energy("Metal"));
    }

    @Test
    void devastating_wind_gives_the_opponent_a_new_hand_of_four() {
        RealCardMatch match = match("xy1-28");
        match.theirs.getHand().addAll(List.of("xy1-122", "xy1-122", "xy1-122", "xy1-122", "xy1-122", "xy1-122"));
        match.attack("Devastating Wind");
        // 4 cards plus the one drawn at the start of the turn that just began.
        assertThat(match.theirs.getHand()).hasSize(5);
        assertThat(match.theirs.getDeck()).hasSize(21);
    }

    @Test
    void astonish_sends_a_hand_card_back_to_the_deck() {
        RealCardMatch match = match("xy1-54");
        match.theirs.getHand().addAll(List.of("xy1-122", "xy1-123"));
        match.attack("Astonish");
        assertThat(match.theirs.getHand()).hasSize(2);
        assertThat(match.theirs.getDeck()).hasSize(20);
    }

    @Test
    void flame_charge_attaches_a_fire_energy_from_the_deck() {
        RealCardMatch match = match("xy1-27");
        match.mine.getDeck().add(energy("Fire"));
        match.attack("Flame Charge");
        assertThat(match.mine.getActive().getAttachedEnergies()).contains(energy("Fire")).hasSize(2);
        assertThat(match.mine.getDeck()).hasSize(20).doesNotContain(energy("Fire"));
    }

    @Test
    void energy_glide_switches_only_if_it_attached_energy() {
        RealCardMatch without = match("xy1-46");
        without.mine.getBench().add(without.inPlay("xy1-42"));
        assertThat(without.attack("Energy Glide").ctx.isAwaitingSwitchSelection()).isFalse();

        RealCardMatch with = match("xy1-46");
        with.mine.getBench().add(with.inPlay("xy1-42"));
        with.mine.getDeck().add(energy("Lightning"));
        assertThat(with.attack("Energy Glide").ctx.isAwaitingSwitchSelection()).isTrue();
        assertThat(with.mine.getActive().getAttachedEnergies()).contains(energy("Lightning"));
    }

    @Test
    void knock_back_makes_the_opponent_choose_a_new_active() {
        RealCardMatch match = match("xy1-71");
        InPlayPokemon bench = match.inPlay("xy1-42");
        match.theirs.getBench().add(bench);
        match.attack("Knock Back");
        assertThat(match.ctx.getAwaitingSwitchPlayerId()).isEqualTo(P2);

        RealCardMatch ko = new RealCardMatch("xy1-71", "xy1-42");
        ko.theirs.getBench().add(ko.inPlay("xy1-42"));
        ko.attack("Knock Back");
        assertThat(ko.ctx.isAwaitingSwitchSelection()).isFalse();
        assertThat(ko.ctx.getAwaitingPrizePlayerId()).isEqualTo(P1);
    }

    @Test
    void lead_finds_a_supporter_on_heads() {
        RealCardMatch match = match("xy1-18");
        match.mine.getDeck().addAll(List.of("xy1-122", "xy1-116"));
        match.attack("Lead", HEADS);
        assertThat(match.ctx.getPendingDeckSearch().getEligibleCardIds()).containsExactly("xy1-122");

        RealCardMatch tails = match("xy1-18");
        tails.mine.getDeck().add("xy1-122");
        assertThat(tails.attack("Lead", TAILS).ctx.getPendingDeckSearch()).isNull();
    }

    @Test
    void earthquake_hurts_the_attackers_own_bench() {
        RealCardMatch match = match("xy1-59");
        match.mine.getBench().add(match.inPlay("xy1-42"));
        match.theirs.getBench().add(match.inPlay("xy1-42"));
        match.attack("Earthquake");
        assertThat(match.mine.getBench().get(0).getDamage()).isEqualTo(10);
        assertThat(match.theirs.getBench().get(0).getDamage()).isZero();
    }

    @Test
    void confusion_wave_confuses_both_active_pokemon() {
        RealCardMatch match = match("xy1-74").attack("Confusion Wave");
        assertThat(match.theirs.getActive().getStatusConditions()).containsExactly(StatusCondition.CONFUSED);
        assertThat(match.mine.getActive().getStatusConditions()).containsExactly(StatusCondition.CONFUSED);
    }

    @Test
    void flash_needle_flips_three_coins_and_protects_with_three_heads() {
        RealCardMatch match = match("xy1-5").attack("Flash Needle", HEADS, HEADS, HEADS);
        assertThat(damage(match)).isEqualTo(120);
        assertThat(match.mine.getActive().getMarker().getMarkers()).isNotEmpty();

        RealCardMatch two = match("xy1-5").attack("Flash Needle", HEADS, TAILS, HEADS);
        assertThat(damage(two)).isEqualTo(80);
        assertThat(two.mine.getActive().getMarker().getMarkers()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"xy1-26, Blaze Ball, Fire", "xy1-35, Hydro Pump, Water"})
    void damage_grows_with_the_energy_of_the_named_type(String card, String attack, String type) {
        RealCardMatch base = new RealCardMatch(card, "xy1-97").attack(attack);
        RealCardMatch more = new RealCardMatch(card, "xy1-97");
        more.mine.getActive().getAttachedEnergies().add(energy(type));
        more.attack(attack);
        assertThat(damage(more) - damage(base)).isEqualTo(20);
    }

    @Test
    void heartfelt_song_discards_only_darkness_energy() {
        RealCardMatch match = match("xy1-87");
        match.theirs.getActive().getAttachedEnergies().addAll(List.of(energy("Grass"), energy("Darkness")));
        match.attack("Heartfelt Song");
        assertThat(match.theirs.getActive().getAttachedEnergies()).containsExactly(energy("Grass"));
    }

    @ParameterizedTest
    @CsvSource({"xy1-107, Hypno Headbutt, 60", "xy1-19, Charge Dash, 70", "xy1-46, Electron Crush, 60"})
    void optional_bonus_costs_nothing_when_it_is_not_taken(String card, String attack, int expected) {
        RealCardMatch match = match(card);
        match.attack(attack);
        assertThat(damage(match)).isEqualTo(expected);
        assertThat(match.theirs.getActive().getStatusConditions()).isEmpty();
        assertThat(match.mine.getActive().getDamage()).isZero();
        assertThat(match.mine.getDiscardPile()).isEmpty();
    }

    @Test
    void rainbow_energy_knocks_out_a_benched_pokemon_with_ten_hp() {
        RealCardMatch match = match("xy1-42");
        InPlayPokemon hurt = match.inPlay("xy1-42");
        hurt.applyDamage(50);
        match.mine.getBench().add(hurt);
        match.mine.getHand().add(RAINBOW);
        match.act(new GameAction(ActionType.ATTACH_ENERGY, P1, RAINBOW, hurt.getInstanceId(), null, null));
        assertThat(match.mine.getBench()).isEmpty();
        assertThat(match.mine.getDiscardPile()).contains("xy1-42", RAINBOW);
        assertThat(match.ctx.getAwaitingPrizePlayerId()).isEqualTo(P2);
    }

    @Test
    void mystical_fire_draws_up_to_six_cards() {
        RealCardMatch match = match("xy1-26");
        match.mine.getHand().add("xy1-122");
        match.act(new GameAction(ActionType.USE_ABILITY, P1, null,
            match.mine.getActive().getInstanceId(), "Mystical Fire", null));
        assertThat(match.mine.getHand()).hasSize(6);
    }
}
