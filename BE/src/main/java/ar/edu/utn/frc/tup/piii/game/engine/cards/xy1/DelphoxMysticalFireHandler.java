package ar.edu.utn.frc.tup.piii.game.engine.cards.xy1;

import ar.edu.utn.frc.tup.piii.game.engine.GameContext;
import ar.edu.utn.frc.tup.piii.game.engine.cards.context.UseAbilityContext;
import ar.edu.utn.frc.tup.piii.game.engine.model.PlayerBoard;
import ar.edu.utn.frc.tup.piii.shared.exception.GameActionBlockedException;

/** "Once during your turn (before your attack), you may draw cards until you have 6 cards in your hand." */
public class DelphoxMysticalFireHandler extends Xy1CardHandler {

    private static final int HAND_SIZE = 6;

    @Override
    public String getCardId() {
        return "xy1-26";
    }

    @Override
    public void onBeforeUseAbility(UseAbilityContext abilityCtx, GameContext ctx) {
        if (!"Mystical Fire".equals(abilityCtx.getAbilityName())) {
            return;
        }
        PlayerBoard owner = findOwnerOfPokemon(ctx, abilityCtx.getPokemon());
        if (owner == null || owner.getHand().size() >= HAND_SIZE || owner.getDeck().isEmpty()) {
            throw new GameActionBlockedException("Mystical Fire: there are no cards to draw.");
        }
        Xy1AttackEffects.draw(ctx, owner, HAND_SIZE - owner.getHand().size());
    }
}
