import { TranslateService } from '@ngx-translate/core';

const PLAYED_TYPES = new Set(['ITEM', 'SUPPORTER', 'STADIUM', 'TOOL', 'ENERGY']);

/** «una carta de Objeto», «un Partidario»…: what was played, to complete a sentence. */
export function playedCardPhrase(translate: TranslateService, trainerType: unknown): string {
  const type = String(trainerType ?? '').toUpperCase();
  return translate.instant(`GAME.PLAYED_CARD.${PLAYED_TYPES.has(type) ? type : 'TRAINER'}`);
}
