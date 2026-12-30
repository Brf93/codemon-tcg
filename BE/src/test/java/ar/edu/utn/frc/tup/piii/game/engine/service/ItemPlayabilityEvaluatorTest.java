package ar.edu.utn.frc.tup.piii.game.engine.service;

import ar.edu.utn.frc.tup.piii.cards.entity.Card;
import ar.edu.utn.frc.tup.piii.game.engine.model.InPlayPokemon;
import ar.edu.utn.frc.tup.piii.game.engine.model.PlayerBoard;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ItemPlayabilityEvaluatorTest {

    // ── helpers ──────────────────────────────────────────────────────────────

    private static Card card(String id, String name, String supertype, String... subtypes) {
        Card c = new Card();
        c.setId(id);
        c.setName(name);
        c.setSupertype(supertype);
        c.setSubtypes(subtypes.length > 0 ? List.of(subtypes) : null);
        return c;
    }

    private static Card item(String id, String name) {
        return card(id, name, "Trainer", "Item");
    }

    private static PlayerBoard board(List<String> hand, List<String> deck, List<String> discard) {
        return PlayerBoard.builder()
            .userId(1L)
            .hand(new ArrayList<>(hand))
            .deck(new ArrayList<>(deck))
            .discardPile(new ArrayList<>(discard))
            .bench(new ArrayList<>())
            .build();
    }

    // ── Evosoda ──────────────────────────────────────────────────────────────

    @Test
    void evosoda_unplayable_when_deck_has_no_evolution() {
        Card evosoda = item("evo", "Evosoda");
        Card basicPoke = card("pika", "Pikachu", "Pokémon", "Basic");
        Card energy = card("fire", "Fire Energy", "Energy", "Basic");

        PlayerBoard pb = board(List.of("evo"), List.of("pika", "fire"), List.of());
        Map<String, Card> lookup = Map.of("evo", evosoda, "pika", basicPoke, "fire", energy);

        Set<String> unplayable = ItemPlayabilityEvaluator.unplayableIds(pb, lookup, 3);
        assertThat(unplayable).contains("evo");
    }

    @Test
    void evosoda_playable_only_when_a_pokemon_in_play_can_evolve_now() {
        Map<String, Card> lookup = Map.of("evo", item("evo", "Evosoda"), "raichu", evolution("raichu", "Raichu", "Pikachu"));
        PlayerBoard pb = board(List.of("evo"), List.of("raichu"), List.of());
        assertThat(ItemPlayabilityEvaluator.unplayableIds(pb, lookup, 3)).contains("evo");

        InPlayPokemon pikachu = InPlayPokemon.builder().instanceId("p").name("Pikachu").turnsInPlay(1).build();
        pb.getBench().add(pikachu);
        assertThat(ItemPlayabilityEvaluator.unplayableIds(pb, lookup, 3)).doesNotContain("evo");
        assertThat(ItemPlayabilityEvaluator.unplayableIds(pb, lookup, 2)).as("first turn").contains("evo");

        pikachu.setTurnsInPlay(0);
        assertThat(ItemPlayabilityEvaluator.unplayableIds(pb, lookup, 3)).as("just played").contains("evo");
    }

    private Card evolution(String id, String name, String from) {
        return Card.builder().id(id).name(name).supertype("Pokémon").subtypes(List.of("Stage 1")).evolvesFrom(from).build();
    }

    // ── Great Ball ───────────────────────────────────────────────────────────

    @Test
    void greatball_unplayable_when_top7_has_no_pokemon() {
        Card gb = item("gb", "Great Ball");
        Card energy1 = card("e1", "Water Energy", "Energy", "Basic");
        Card energy2 = card("e2", "Fire Energy", "Energy", "Basic");
        Card trainer = card("t1", "Potion", "Trainer", "Item");

        // Deck is 3 cards, all non-Pokémon — top 7 has no Pokémon
        PlayerBoard pb = board(List.of("gb"), List.of("e1", "e2", "t1"), List.of());
        Map<String, Card> lookup = Map.of("gb", gb, "e1", energy1, "e2", energy2, "t1", trainer);

        assertThat(ItemPlayabilityEvaluator.unplayableIds(pb, lookup, 3)).contains("gb");
    }

    @Test
    void greatball_playable_when_top7_has_pokemon() {
        Card gb = item("gb", "Great Ball");
        Card poke = card("squirtle", "Squirtle", "Pokémon", "Basic");
        // Deck: 8 cards, Pokémon is at position 0 (within top 7)
        List<String> deck = new ArrayList<>(List.of("squirtle", "e1", "e2", "e3", "e4", "e5", "e6", "e7"));
        Card energy = card("e1", "Water Energy", "Energy", "Basic");

        PlayerBoard pb = board(List.of("gb"), deck, List.of());
        Map<String, Card> lookup = Map.of("gb", gb, "squirtle", poke,
            "e1", energy, "e2", energy, "e3", energy, "e4", energy, "e5", energy, "e6", energy, "e7", energy);

        assertThat(ItemPlayabilityEvaluator.unplayableIds(pb, lookup, 3)).doesNotContain("gb");
    }

    @Test
    void greatball_unplayable_when_pokemon_only_at_position8() {
        Card gb = item("gb", "Great Ball");
        Card poke = card("squirtle", "Squirtle", "Pokémon", "Basic");
        Card energy = card("e", "Water Energy", "Energy", "Basic");
        // 7 energies then Pokémon at index 7 (outside top-7 window)
        List<String> deck = new ArrayList<>(List.of("e", "e", "e", "e", "e", "e", "e", "squirtle"));

        PlayerBoard pb = board(List.of("gb"), deck, List.of());

        // Need unique keys for lookup — reuse same Card object
        Map<String, Card> lookup = new java.util.HashMap<>();
        lookup.put("gb", gb);
        lookup.put("squirtle", poke);
        for (int i = 0; i < 7; i++) lookup.put("e", energy);

        assertThat(ItemPlayabilityEvaluator.unplayableIds(pb, lookup, 3)).contains("gb");
    }

    // ── Professor's Letter ───────────────────────────────────────────────────

    @Test
    void professorsLetter_unplayable_when_no_basic_energy_in_deck() {
        Card pl = item("pl", "Professor's Letter");
        Card stage1 = card("raichu", "Raichu", "Pokémon", "Stage 1");
        Card special = card("dce", "Double Colorless Energy", "Energy", "Special");

        PlayerBoard pb = board(List.of("pl"), List.of("raichu", "dce"), List.of());
        Map<String, Card> lookup = Map.of("pl", pl, "raichu", stage1, "dce", special);

        assertThat(ItemPlayabilityEvaluator.unplayableIds(pb, lookup, 3)).contains("pl");
    }

    @Test
    void professorsLetter_playable_when_basic_energy_in_deck() {
        Card pl = item("pl", "Professor's Letter");
        Card basicE = card("fire", "Fire Energy", "Energy", "Basic");

        PlayerBoard pb = board(List.of("pl"), List.of("fire"), List.of());
        Map<String, Card> lookup = Map.of("pl", pl, "fire", basicE);

        assertThat(ItemPlayabilityEvaluator.unplayableIds(pb, lookup, 3)).doesNotContain("pl");
    }

    // ── Max Revive ───────────────────────────────────────────────────────────

    @Test
    void maxRevive_unplayable_when_no_pokemon_in_discard() {
        Card mr = item("mr", "Max Revive");
        Card energy = card("fire", "Fire Energy", "Energy", "Basic");

        PlayerBoard pb = board(List.of("mr"), List.of(), List.of("fire"));
        Map<String, Card> lookup = Map.of("mr", mr, "fire", energy);

        assertThat(ItemPlayabilityEvaluator.unplayableIds(pb, lookup, 3)).contains("mr");
    }

    @Test
    void maxRevive_playable_when_bench_is_full() {
        Card mr = item("mr", "Max Revive");
        Card poke = card("squirtle", "Squirtle", "Pokémon", "Basic");

        PlayerBoard pb = board(List.of("mr"), List.of(), List.of("squirtle"));
        // Fill bench with 5 slots
        for (int i = 0; i < 5; i++) {
            InPlayPokemon slot = InPlayPokemon.builder()
                    .instanceId("bench-" + i).cardId("pika").name("Pikachu").build();
            pb.getBench().add(slot);
        }

        Map<String, Card> lookup = Map.of("mr", mr, "squirtle", poke);

        assertThat(ItemPlayabilityEvaluator.unplayableIds(pb, lookup, 3)).doesNotContain("mr");
    }

    @Test
    void maxRevive_playable_when_pokemon_in_discard_and_bench_has_room() {
        Card mr = item("mr", "Max Revive");
        Card poke = card("squirtle", "Squirtle", "Pokémon", "Basic");

        PlayerBoard pb = board(List.of("mr"), List.of(), List.of("squirtle"));
        Map<String, Card> lookup = Map.of("mr", mr, "squirtle", poke);

        assertThat(ItemPlayabilityEvaluator.unplayableIds(pb, lookup, 3)).doesNotContain("mr");
    }

    @Test
    void potion_unplayable_when_no_damaged_pokemon() {
        Card potion = item("pot", "Potion");
        PlayerBoard pb = PlayerBoard.builder().userId(1L).hand(new ArrayList<>(List.of("pot")))
            .deck(new ArrayList<>()).discardPile(new ArrayList<>()).bench(new ArrayList<>())
            .active(ar.edu.utn.frc.tup.piii.game.engine.model.InPlayPokemon.builder()
                .instanceId("pika-iid").cardId("pika").name("Pikachu").maxHp(100).currentHp(100).build())
            .build();
        assertThat(ItemPlayabilityEvaluator.unplayableIds(pb, Map.of("pot", potion), 3)).contains("pot");
    }

    @Test
    void potion_playable_when_active_is_damaged() {
        Card potion = item("pot", "Potion");
        ar.edu.utn.frc.tup.piii.game.engine.model.InPlayPokemon active =
            ar.edu.utn.frc.tup.piii.game.engine.model.InPlayPokemon.builder()
                .instanceId("pika-iid").cardId("pika").name("Pikachu").maxHp(100).currentHp(70).damage(30).build();
        PlayerBoard pb = PlayerBoard.builder().userId(1L).hand(new ArrayList<>(List.of("pot")))
            .deck(new ArrayList<>()).discardPile(new ArrayList<>()).bench(new ArrayList<>())
            .active(active).build();
        assertThat(ItemPlayabilityEvaluator.unplayableIds(pb, Map.of("pot", potion), 3)).doesNotContain("pot");
    }

    @Test
    void super_potion_unplayable_when_no_damaged_pokemon_with_energy() {
        Card sp = item("sp", "Super Potion");
        ar.edu.utn.frc.tup.piii.game.engine.model.InPlayPokemon active =
            ar.edu.utn.frc.tup.piii.game.engine.model.InPlayPokemon.builder()
                .instanceId("pika-iid").cardId("pika").name("Pikachu").maxHp(100).currentHp(70).damage(30).build();
        // damaged but no attached energies
        PlayerBoard pb = PlayerBoard.builder().userId(1L).hand(new ArrayList<>(List.of("sp")))
            .deck(new ArrayList<>()).discardPile(new ArrayList<>()).bench(new ArrayList<>())
            .active(active).build();
        assertThat(ItemPlayabilityEvaluator.unplayableIds(pb, Map.of("sp", sp), 3)).contains("sp");
    }

    @Test
    void super_potion_playable_when_damaged_pokemon_has_energy() {
        Card sp = item("sp", "Super Potion");
        ar.edu.utn.frc.tup.piii.game.engine.model.InPlayPokemon active =
            ar.edu.utn.frc.tup.piii.game.engine.model.InPlayPokemon.builder()
                .instanceId("pika-iid").cardId("pika").name("Pikachu").maxHp(100).currentHp(70).damage(30)
                .attachedEnergies(new java.util.ArrayList<>(List.of("fire-energy"))).build();
        PlayerBoard pb = PlayerBoard.builder().userId(1L).hand(new ArrayList<>(List.of("sp")))
            .deck(new ArrayList<>()).discardPile(new ArrayList<>()).bench(new ArrayList<>())
            .active(active).build();
        assertThat(ItemPlayabilityEvaluator.unplayableIds(pb, Map.of("sp", sp), 3)).doesNotContain("sp");
    }

    @Test
    void non_trainer_card_is_not_unplayable() {
        // Item check only applies to Trainer/Item cards; a Pokémon card should never appear
        Card poke = card("pika", "Pikachu", "Pokémon", "Basic");
        PlayerBoard pb = board(List.of("pika"), List.of(), List.of());
        assertThat(ItemPlayabilityEvaluator.unplayableIds(pb, Map.of("pika", poke), 3)).doesNotContain("pika");
    }

    @Test
    void trainer_without_item_subtype_is_not_unplayable() {
        Card supporter = card("prof", "Professor Sycamore", "Trainer", "Supporter");
        PlayerBoard pb = board(List.of("prof"), List.of(), List.of());
        assertThat(ItemPlayabilityEvaluator.unplayableIds(pb, Map.of("prof", supporter), 3)).doesNotContain("prof");
    }

    @Test
    void unknown_card_name_is_always_playable() {
        Card item = item("mystery", "Mystery Item");
        PlayerBoard pb = board(List.of("mystery"), List.of(), List.of());
        assertThat(ItemPlayabilityEvaluator.unplayableIds(pb, Map.of("mystery", item), 3)).doesNotContain("mystery");
    }

    @Test
    void basic_energy_with_null_subtypes_is_valid_basic_energy() {
        Card energy = card("basic-fire", "Fire Energy", "Energy"); // no subtypes
        Card pl = item("pl", "Professor's Letter");
        PlayerBoard pb = board(List.of("pl"), List.of("basic-fire"), List.of());
        assertThat(ItemPlayabilityEvaluator.unplayableIds(pb, Map.of("pl", pl, "basic-fire", energy), 3))
            .doesNotContain("pl");
    }
}
