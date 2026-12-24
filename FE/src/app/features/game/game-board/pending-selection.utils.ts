import { GameStateDTO, InPlayPokemonDTO } from './game.models';

export interface SwitchSelectionPrompt {
  reason: string;
  sourceAttackName: string;
  sourceCardId: string;
  availableInstanceIds: string[];
}

export interface BenchSelectionPrompt {
  attackName: string;
  amount: number;
  count: number;
  availableInstanceIds: string[];
  selected: string[];
}

function aliveIds(bench: InPlayPokemonDTO[] | undefined): string[] {
  return (bench ?? []).filter((p) => !!p && p.currentHp > 0).map((p) => p.instanceId);
}

/** Rebuilds the "choose your new Active" prompt after a reload, when SWITCH_REQUESTED is gone. */
export function switchSelectionPromptFromState(
  state: GameStateDTO | null,
  userId: number | null,
  myBench: InPlayPokemonDTO[] | undefined,
): SwitchSelectionPrompt | null {
  if (!state?.awaitingSwitchSelection || userId === null || state.awaitingSwitchPlayerId !== userId) {
    return null;
  }
  const availableInstanceIds = aliveIds(myBench);
  if (availableInstanceIds.length === 0) return null;
  return {
    reason: state.pendingSwitch?.reason ?? 'ATTACK',
    sourceAttackName: state.pendingSwitch?.sourceAttackName ?? '',
    sourceCardId: state.pendingSwitch?.sourceCardId ?? '',
    availableInstanceIds,
  };
}

/** Rebuilds the bench-damage target prompt after a reload, when BENCH_TARGETS_REQUESTED is gone. */
export function benchSelectionPromptFromState(
  state: GameStateDTO | null,
  userId: number | null,
  opponentBench: InPlayPokemonDTO[] | undefined,
): BenchSelectionPrompt | null {
  const pending = state?.pendingBenchDamage;
  if (!state?.awaitingBenchSelection
      || userId === null
      || state.awaitingBenchSelectionPlayerId !== userId
      || !pending) {
    return null;
  }
  return {
    attackName: pending.attackName,
    amount: pending.amount,
    count: pending.count,
    availableInstanceIds: aliveIds(opponentBench),
    selected: [],
  };
}
