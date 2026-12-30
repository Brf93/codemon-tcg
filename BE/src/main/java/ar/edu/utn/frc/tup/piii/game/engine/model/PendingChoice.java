package ar.edu.utn.frc.tup.piii.game.engine.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/**
 * Something a card tells a player to choose while the match waits. The same shape serves every card:
 * cards of a deck, hand or discard pile, attached Energy, Pokémon in play, or a plain answer.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PendingChoice {

    public static final String YES = "YES";
    public static final String NO = "NO";

    /** Who chooses. It may be the opponent of the player whose turn it is. */
    private Long playerId;
    private String sourceCardId;
    /** Name of the attack or Ability that asks. */
    private String sourceName;
    /** Which question the screen shows. */
    private String prompt;
    private int min;
    private int max;
    /** The order of the selection matters. */
    private boolean ordered;
    /** The answer is needed before the attack is declared. */
    private boolean beforeAttack;
    @Builder.Default
    private List<ChoiceOption> options = new ArrayList<>();
    /** What a bot answers, and also what is answered for a player who runs out of time. */
    @Builder.Default
    private List<String> suggested = new ArrayList<>();
    /** Card the player looks at to decide. */
    private String shownCardId;
    /** What was already chosen in the previous step of the same card. */
    private ChoiceOption previous;

    public ChoiceOption option(String id) {
        return options.stream().filter(o -> o.getId().equals(id)).findFirst().orElseThrow();
    }

    @JsonIgnore
    public boolean accepts(List<String> selected) {
        return selected != null
            && selected.size() >= min
            && selected.size() <= max
            && new HashSet<>(selected).size() == selected.size()
            && selected.stream().allMatch(id -> options.stream().anyMatch(o -> o.getId().equals(id)));
    }

    /** One thing that can be chosen: a card, a Pokémon in play, or an Energy attached to one. */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ChoiceOption {
        private String id;
        private String cardId;
        private String pokemonInstanceId;
    }
}
