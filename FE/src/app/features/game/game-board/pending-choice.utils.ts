import { Signal, computed, effect, signal, untracked } from '@angular/core';
import { TranslateService } from '@ngx-translate/core';
import { Observable } from 'rxjs';
import { Card } from '../../../shared/models/card.models';
import {
  BrowserCardPreview,
  DeckDiscardBrowserConfig,
} from '../components/deck-discard-browser/deck-discard-browser.component';
import {
  ChoiceOptionDTO,
  GameStateDTO,
  PendingChoiceDTO,
  PlayerBoardDTO,
} from './game.models';

export interface ChoiceWindowSource {
  state: () => GameStateDTO | null;
  userId: () => number | null;
  /** True while no question may be on screen. */
  blocked: () => boolean;
  load: (choice: PendingChoiceDTO) => Observable<DeckDiscardBrowserConfig>;
}

/**
 * The window for the question the state says I have to answer, or null. A new state with the
 * same question keeps the window (and what is selected in it); once unblocked, a question
 * that is still pending (a rejected answer) is asked again.
 * Must be called in an injection context.
 */
export function choiceWindowSignal(source: ChoiceWindowSource): Signal<DeckDiscardBrowserConfig | null> {
  const question = computed(() => {
    const state = source.state();
    const choice = state?.pendingChoice;
    if (!choice || state.finished || choice.playerId !== source.userId() || source.blocked()) return null;
    return choice;
  }, { equal: (a, b) => JSON.stringify(a) === JSON.stringify(b) });

  const shown = signal<DeckDiscardBrowserConfig | null>(null);
  effect((onCleanup) => {
    const choice = question();
    untracked(() => {
      shown.set(null);
      if (!choice) return;
      const loading = source.load(choice).subscribe((config) => shown.set(config));
      onCleanup(() => loading.unsubscribe());
    });
  });
  return shown.asReadonly();
}

/**
 * `source`, but true only after it has held for `ms`: a bot answers at once and must not
 * make a notice flash. Must be called in an injection context.
 */
export function lastingSignal(source: () => boolean, ms: number): Signal<boolean> {
  const lasting = signal(false);
  const current = computed(source);
  effect((onCleanup) => {
    if (!current()) {
      lasting.set(false);
      return;
    }
    const timer = setTimeout(() => lasting.set(true), ms);
    onCleanup(() => clearTimeout(timer));
  });
  return computed(() => current() && lasting());
}

/** Every card whose image or name the window needs. */
export function choiceCardIds(choice: PendingChoiceDTO): string[] {
  const ids = [choice.sourceCardId, choice.shownCardId, ...choice.options.map((o) => o.cardId)];
  return [...new Set(ids.filter((id): id is string => !!id))];
}

export function buildChoiceWindow(
  choice: PendingChoiceDTO,
  cards: Map<string, Card>,
  boards: PlayerBoardDTO[],
  translate: TranslateService,
): DeckDiscardBrowserConfig {
  const base = {
    title: sourceName(choice.sourceName, cards.get(choice.sourceCardId), translate),
    subtitle: translate.instant(`GAME.CHOICE.${choice.prompt}`),
    confirmLabel: translate.instant('GAME.MODAL.CONFIRM_SELECTION'),
    minSelectable: choice.min,
    maxSelectable: choice.max,
    allowSkip: choice.min === 0,
    dismissible: choice.min === 0,
    ordered: choice.ordered,
  };

  if (choice.options.every((o) => !o.cardId)) {
    const shown = choice.shownCardId ? [preview(choice.shownCardId, choice.shownCardId, cards)] : [];
    return {
      ...base,
      cards: shown,
      choices: choice.options.map((o) => ({ id: o.id, label: translate.instant(`GAME.CHOICE.OPTION.${o.id}`) })),
    };
  }

  return {
    ...base,
    cards: choice.options.map((o) => ({
      ...preview(o.id, o.cardId ?? '', cards),
      caption: pokemonCaption(o, boards, translate),
    })),
  };
}

/** `key` is what the picker emits back: the option id, not the card id. */
function preview(key: string, cardId: string, cards: Map<string, Card>): BrowserCardPreview {
  const card = cards.get(cardId);
  return {
    cardId: key,
    instanceKey: key,
    name: card?.name ?? cardId,
    imageUrl: card?.imageSmallUrl ?? '',
    supertype: card?.supertype ?? '',
    subtypes: card?.subtypes ?? [],
    eligible: true,
  };
}

/** Tells which Pokémon in play an option is, or which one holds the Energy. */
function pokemonCaption(
  option: ChoiceOptionDTO,
  boards: PlayerBoardDTO[],
  translate: TranslateService,
): string | undefined {
  if (!option.pokemonInstanceId) return undefined;
  for (const board of boards) {
    const bench = board.bench.findIndex((p) => p?.instanceId === option.pokemonInstanceId);
    const pokemon = board.active?.instanceId === option.pokemonInstanceId ? board.active : board.bench[bench];
    if (!pokemon) continue;
    const place = bench < 0
      ? translate.instant('GAME.CHOICE.CAPTION.ACTIVE')
      : translate.instant('GAME.CHOICE.CAPTION.BENCH', { number: bench + 1 });
    // A Pokémon option is identified by its instance; an attached Energy by instance and position.
    return option.id === pokemon.instanceId
      ? translate.instant('GAME.CHOICE.CAPTION.POKEMON', { hp: pokemon.currentHp, max: pokemon.maxHp, place })
      : translate.instant('GAME.CHOICE.CAPTION.ENERGY', { pokemon: pokemon.name, place });
  }
  return undefined;
}

/** Name of a card's attack or Ability, in the player's language when there is a text for it. */
export function sourceName(name: string, card: Card | undefined, translate: TranslateService): string {
  if (!card) return name;
  const textId = (card.cardId || card.id).toUpperCase().replace(/-/g, '_');
  for (const [kind, list] of [['ATTACKS', card.attacks], ['ABILITIES', card.abilities]] as const) {
    const index = (list ?? []).findIndex((entry) => entry.name === name);
    if (index < 0) continue;
    const key = `CARD_TEXT.${textId}.${kind}.${index}.NAME`;
    const translated = translate.instant(key);
    return translated && translated !== key ? translated : name;
  }
  return name;
}
