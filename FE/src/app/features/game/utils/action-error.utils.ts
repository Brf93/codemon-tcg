import { TranslateService } from '@ngx-translate/core';

interface Reason {
  pattern: RegExp;
  key: string;
  /** Names of the i18n params taken from the pattern's capture groups, in order. */
  params?: string[];
}

/**
 * The game engine explains a rejected action in English. Each entry links that
 * sentence to a text in the player's language (`GAME.REJECTED.*`).
 */
const REASONS: Reason[] = [
  // Unanchored and first: the Ability sends the same words behind its name.
  { pattern: /you cannot evolve on your first turn/i, key: 'EVOLVE_FIRST_TURN' },
  { pattern: /^Already attached energy this turn/i, key: 'ENERGY_ALREADY_ATTACHED' },
  { pattern: /^Already played a Supporter this turn/i, key: 'SUPPORTER_ALREADY_PLAYED' },
  { pattern: /^Already retreated this turn/i, key: 'ALREADY_RETREATED' },
  { pattern: /^Ability already used this turn/i, key: 'ABILITY_ALREADY_USED' },
  { pattern: /^Pokemon already evolved this turn/i, key: 'ALREADY_EVOLVED' },
  { pattern: /^Pokemon already has a Tool/i, key: 'TOOL_ALREADY_ATTACHED' },
  { pattern: /^Stadium already in play/i, key: 'STADIUM_ALREADY_IN_PLAY' },
  { pattern: /^Active Pokemon is Paralyzed and cannot attack/i, key: 'PARALYZED_ATTACK' },
  { pattern: /^Active Pokemon is Paralyzed and cannot retreat/i, key: 'PARALYZED_RETREAT' },
  { pattern: /^Active Pokemon is Asleep and cannot attack/i, key: 'ASLEEP_ATTACK' },
  { pattern: /^Active Pokemon is Asleep and cannot retreat/i, key: 'ASLEEP_RETREAT' },
  { pattern: /^Cannot attack on the first turn/i, key: 'FIRST_TURN_ATTACK' },
  { pattern: /^Insufficient energy for attack/i, key: 'NOT_ENOUGH_ENERGY_ATTACK' },
  { pattern: /^Insufficient energy to retreat \(cost=(\d+)\)/i, key: 'NOT_ENOUGH_ENERGY_RETREAT', params: ['cost'] },
  { pattern: /^Selected energies do not cover retreat cost/i, key: 'RETREAT_COST_NOT_COVERED' },
  { pattern: /^Bench is full/i, key: 'BENCH_FULL' },
  { pattern: /^Pokemon must be in play for at least 1 turn/i, key: 'EVOLVE_TOO_SOON' },
  { pattern: /^Cannot evolve (.+) with (.+)$/i, key: 'CANNOT_EVOLVE', params: ['pokemon', 'evolution'] },
  { pattern: /^Mega Evolution can only be placed/i, key: 'MEGA_ONLY_ON_EX' },
  { pattern: /Evosoda can't be used during your first turn/i, key: 'EVOSODA_FIRST_TURN' },
  { pattern: /No Pokémon in play can evolve into (.+)$/i, key: 'NOTHING_EVOLVES_INTO', params: ['evolution'] },
  { pattern: /No damaged Pokémon with Energy attached/i, key: 'NO_DAMAGED_WITH_ENERGY' },
  { pattern: /No damaged Pokémon to heal|Target Pokémon has no damage to heal/i, key: 'NOTHING_TO_HEAL' },
  { pattern: /Target Pokémon has no Energy to discard|No Energy attached to discard/i, key: 'NO_ENERGY_TO_DISCARD' },
  { pattern: /^Bother: player cannot play Supporter/i, key: 'SUPPORTERS_BLOCKED' },
  { pattern: /^Forest's Curse: opponent cannot play Item/i, key: 'ITEMS_BLOCKED' },
  { pattern: /^Gastro Acid: this Pokemon has no Abilities/i, key: 'ABILITIES_BLOCKED' },
  { pattern: /^Mental Panic: this attack does nothing/i, key: 'ATTACK_DOES_NOTHING' },
  { pattern: /^Mystical Fire: there are no cards to draw/i, key: 'NO_CARDS_TO_DRAW' },
  { pattern: /^Stance Change: Aegislash must be your Active/i, key: 'MUST_BE_ACTIVE' },
  { pattern: /^(.+): this Pokemon cannot retreat this turn/i, key: 'RETREAT_BLOCKED', params: ['effect'] },
  { pattern: /^Torment: this Pokemon cannot use the chosen attack/i, key: 'THAT_ATTACK_BLOCKED' },
  { pattern: /^.+: this Pokemon cannot use .+ this turn/i, key: 'THAT_ATTACK_BLOCKED' },
  { pattern: /^(.+): this Pokemon cannot attack this turn/i, key: 'ATTACK_BLOCKED', params: ['effect'] },
  { pattern: /Water Shuriken: there is no Water Energy in your hand/i, key: 'NO_WATER_ENERGY_IN_HAND' },
  { pattern: /Upside-Down Evolution: this Pokemon is not Confused/i, key: 'NOT_CONFUSED' },
  { pattern: /Upside-Down Evolution: this Pokemon cannot evolve this turn/i, key: 'CANNOT_EVOLVE_THIS_TURN' },
  { pattern: /Fairy Transfer: there is no Fairy Energy to move/i, key: 'NO_FAIRY_ENERGY_TO_MOVE' },
  { pattern: /Drive Off: the opponent has no Benched Pokemon/i, key: 'NO_RIVAL_BENCH' },
  { pattern: /^Invalid selection for /i, key: 'INVALID_SELECTION' },
  { pattern: /^(Not your turn|It is not your turn)/i, key: 'NOT_YOUR_TURN' },
  { pattern: /^Waiting for (.+ from player \d+|coin flip winner to choose)/i, key: 'RIVAL_DECIDING' },
  { pattern: /Stance Change: the other Aegislash form is not in your hand/i, key: 'OTHER_FORM_NOT_IN_HAND' },
  { pattern: /^You must pick exactly (\d+) bench target/i, key: 'PICK_EXACTLY', params: ['count'] },
  { pattern: /take your prize first/i, key: 'TAKE_PRIZE_FIRST' },
  { pattern: /must choose a (new Active|replacement) Pokemon first/i, key: 'CHOOSE_ACTIVE_FIRST' },
  { pattern: /^(You )?must (pick|choose) .* first$/i, key: 'FINISH_CHOICE_FIRST' },
  { pattern: /^(Card must be a Basic|Card is not a Basic)/i, key: 'NOT_BASIC' },
  { pattern: /^Active Pokemon (is required|must be placed)/i, key: 'PLACE_ACTIVE_FIRST' },
  { pattern: /^Game is already finished/i, key: 'GAME_FINISHED' },
  { pattern: /not supported in/i, key: 'NOT_NOW' },
];

/** The reason of a rejected action, in the player's language. */
export function actionErrorMessage(translate: TranslateService, message: string | null | undefined): string {
  const text = (message ?? '').trim();
  for (const { pattern, key, params } of REASONS) {
    const match = pattern.exec(text);
    if (!match) continue;
    const values = Object.fromEntries((params ?? []).map((name, i) => [name, match[i + 1]]));
    return translate.instant(`GAME.REJECTED.${key}`, values);
  }
  return translate.instant('GAME.BOARD.ACTION_ERROR');
}
