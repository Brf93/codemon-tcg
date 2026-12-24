import { GameStateDTO, InPlayPokemonDTO } from './game.models';
import { benchSelectionPromptFromState, switchSelectionPromptFromState } from './pending-selection.utils';

const bench = [
  { instanceId: 'alive', currentHp: 60 },
  { instanceId: 'knocked-out', currentHp: 0 },
] as InPlayPokemonDTO[];

describe('pending selection helpers', () => {
  describe('switchSelectionPromptFromState', () => {
    const state = {
      awaitingSwitchSelection: true,
      awaitingSwitchPlayerId: 7,
      pendingSwitch: { playerId: 7, reason: 'FORCED_BY_OPPONENT', sourceCardId: 'xy1-31', sourceAttackName: 'Rapid Spin' },
    } as GameStateDTO;

    it('restores the prompt with the live bench only', () => {
      expect(switchSelectionPromptFromState(state, 7, bench)).toEqual({
        reason: 'FORCED_BY_OPPONENT',
        sourceAttackName: 'Rapid Spin',
        sourceCardId: 'xy1-31',
        availableInstanceIds: ['alive'],
      });
    });
    it('ignores the other player and a state with nothing pending', () => {
      expect(switchSelectionPromptFromState(state, 8, bench)).toBeNull();
      expect(switchSelectionPromptFromState({ ...state, awaitingSwitchSelection: false }, 7, bench)).toBeNull();
    });
    it('does not open an empty prompt', () => {
      expect(switchSelectionPromptFromState(state, 7, [bench[1]])).toBeNull();
    });
  });

  describe('benchSelectionPromptFromState', () => {
    const state = {
      awaitingBenchSelection: true,
      awaitingBenchSelectionPlayerId: 7,
      pendingBenchDamage: { attackName: 'Water Shuriken', amount: 30, count: 1 },
    } as GameStateDTO;

    it('restores the prompt with no target selected', () => {
      expect(benchSelectionPromptFromState(state, 7, bench)).toEqual({
        attackName: 'Water Shuriken',
        amount: 30,
        count: 1,
        availableInstanceIds: ['alive'],
        selected: [],
      });
    });
    it('ignores the other player and a state with nothing pending', () => {
      expect(benchSelectionPromptFromState(state, 8, bench)).toBeNull();
      expect(benchSelectionPromptFromState({ ...state, pendingBenchDamage: null }, 7, bench)).toBeNull();
    });
  });
});
