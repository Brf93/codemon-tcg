import {
  AfterViewChecked,
  ChangeDetectionStrategy,
  Component,
  ElementRef,
  ViewChild,
  computed,
  effect,
  inject,
  input,
  output,
  signal,
} from '@angular/core';
import { TranslatePipe, TranslateService } from '@ngx-translate/core';
import { GameEvent } from '../../game-board/game.models';
import { EventSequencerService } from '../../services/event-sequencer.service';
import { actionErrorMessage } from '../../utils/action-error.utils';
import { playedCardPhrase } from '../../utils/played-card.utils';

interface BattleLogEntry {
  id: number;
  eventType: string;
  message: string;
  time: string;
  tone: 'action' | 'battle' | 'system';
}

/** Server events that tell the player nothing: plumbing, setup steps and prompts for one player. */
export const SILENT_EVENTS: ReadonlySet<string> = new Set([
  'STATE_SYNC',
  'MATCH_RESULT',
  'ACTIVE_POKEMON_ENTERED',
  'INITIAL_HAND_DEALT',
  'PRIZES_SET',
  'MULLIGAN_REVEAL', // MULLIGAN already says it
  'ATTACH_ENERGY_TARGETS_REQUESTED',
  'BENCH_TARGETS_REQUESTED',
  'DECK_SEARCH_REQUESTED',
  'ENERGY_MOVE_REQUESTED',
  'SWITCH_REQUESTED',
]);

const BATTLE_EVENTS = new Set([
  'ATTACK_DECLARED',
  'DAMAGE_DEALT',
  'POKEMON_KO',
  'STATUS_APPLIED',
  'STATUS_BLOCKED',
  'STATUS_REMOVED',
  'BETWEEN_TURNS_DAMAGE',
  'POKEMON_HEALED',
]);

const SYSTEM_EVENTS = new Set([
  'GAME_START',
  'GAME_OVER',
  'TURN_START',
  'TURN_DEADLINE_EXPIRED',
  'TURN_TIMEOUT',
  'PLAYER_DISCONNECTED',
  'PLAYER_RECONNECTED',
  'SUDDEN_DEATH_START',
  'MULLIGAN',
  'COIN_FLIP',
]);

@Component({
  selector: 'app-battle-log-toggle',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [TranslatePipe],
  templateUrl: './battle-log-toggle.component.html',
  styleUrl: './battle-log-toggle.component.css',
  host: { class: 'block' },
})
export class BattleLogToggleComponent implements AfterViewChecked {
  /** Backend corre con TZ America/Argentina/Buenos_Aires y serializa LocalDateTime sin offset. */
  private static readonly AR_TZ = 'America/Argentina/Buenos_Aires';
  private static readonly AR_OFFSET = '-03:00';

  @ViewChild('entriesContainer') private entriesContainer?: ElementRef<HTMLDivElement>;

  readonly myUserId = input<number | null>(null);
  readonly opened = output<void>();

  private readonly sequencer = inject(EventSequencerService);
  private readonly translate = inject(TranslateService);
  private readonly _open = signal(false);
  private readonly _events = signal<GameEvent[]>([]);
  private processedEventCount = 0;
  private shouldScroll = false;

  readonly isOpen = this._open.asReadonly();
  readonly entries = computed<BattleLogEntry[]>(() =>
    this._events()
      .map((event, index) => ({
        id: index,
        eventType: event.eventType,
        message: this.messageFor(event),
        time: this.formatTime(event.timestamp),
        tone: this.toneFor(event.eventType),
      }))
      // The server may ask twice for the same replacement: say it once.
      .filter((entry, index, all) => entry.message !== '' && !(
        entry.eventType === 'ACTIVE_REPLACEMENT_REQUIRED'
        && all[index - 1]?.message === entry.message
      ))
  );

  constructor() {
    effect(() => {
      const events = this.sequencer.sequencedEvents();
      if (this.processedEventCount > events.length) {
        this.processedEventCount = 0;
        this._events.set([]);
      }

      const incoming = events
        .slice(this.processedEventCount)
        .filter((event) => !SILENT_EVENTS.has(event.eventType));
      this.processedEventCount = events.length;

      if (incoming.length > 0) {
        this._events.update((current) => [...current, ...incoming]);
        this.shouldScroll = true;
      }
    });
  }

  ngAfterViewChecked(): void {
    if (!this.shouldScroll || !this._open()) return;
    this.scrollToBottom();
    this.shouldScroll = false;
  }

  toggle(): void {
    const next = !this._open();
    this._open.set(next);
    if (next) {
      this.shouldScroll = true;
      this.opened.emit();
    }
  }

  close(): void {
    this._open.set(false);
  }

  private messageFor(event: GameEvent): string {
    const p = event.payload ?? {};
    const player = this.translate.instant('GAME.NOTIFICATION.OPPONENT_LABEL');

    switch (event.eventType) {
      case 'GAME_START':
        return this.translate.instant(this.sentenceKey('GAME.LOG.GAME_START', p['firstPlayerId']), {
          player,
        });
      case 'TURN_START':
        return this.translate.instant(this.sentenceKey('GAME.LOG.TURN_START', p['playerId']), {
          turn: p['turnNumber'] ?? '',
          player,
        });
      case 'CARD_DRAWN':
        return this.translate.instant(this.sentenceKey('GAME.LOG.CARD_DRAWN', p['playerId']), { player });
      case 'CARDS_DRAWN':
        return this.translate.instant(this.sentenceKey('GAME.LOG.CARDS_DRAWN', p['playerId']), {
          player,
          count: p['count'] ?? p['cardsDrawn'] ?? '',
        });
      case 'MULLIGAN':
        return this.translate.instant(this.sentenceKey('GAME.LOG.MULLIGAN', p['playerId']), {
          player,
          count: p['mulliganCount'] ?? 1,
        });
      case 'POKEMON_PLAYED':
        return this.translate.instant(this.sentenceKey('GAME.LOG.POKEMON_PLAYED', p['playerId']), {
          player,
          pokemon: p['pokemonName'] ?? this.translate.instant('GAME.LOG.A_POKEMON'),
        });
      case 'POKEMON_EVOLVED':
        return this.translate.instant(this.sentenceKey('GAME.LOG.POKEMON_EVOLVED', p['playerId']), {
          player,
          pokemon: p['pokemonName'] ?? this.translate.instant('GAME.LOG.A_POKEMON'),
        });
      case 'ENERGY_ATTACHED':
        return this.translate.instant(this.sentenceKey('GAME.LOG.ENERGY_ATTACHED', p['playerId']), { player });
      case 'TRAINER_PLAYED':
        return this.translate.instant(this.sentenceKey('GAME.LOG.TRAINER_PLAYED', p['playerId']), {
          player,
          card: playedCardPhrase(this.translate, p['trainerType']),
        });
      case 'ABILITY_USED':
        return this.translate.instant(this.sentenceKey('GAME.LOG.ABILITY_USED', p['playerId']), {
          player,
          ability: p['abilityName'] ?? '',
        });
      case 'RETREAT':
        return this.translate.instant(this.sentenceKey('GAME.LOG.RETREAT', p['playerId']), { player });
      case 'ACTIVE_REPLACED':
      case 'POKEMON_SWITCHED':
        return this.translate.instant(this.sentenceKey('GAME.LOG.ACTIVE_REPLACED', p['playerId']), { player });
      case 'ATTACK_DECLARED':
        return this.translate.instant('GAME.LOG.ATTACK_DECLARED', {
          attack: p['attackName'] ?? '',
        });
      case 'DAMAGE_DEALT':
        return this.translate.instant('GAME.LOG.DAMAGE_DEALT', {
          damage: p['finalDamage'] ?? 0,
        });
      case 'POKEMON_KO':
        return this.translate.instant('GAME.LOG.POKEMON_KO');
      case 'PRIZE_AVAILABLE':
        return this.translate.instant(this.sentenceKey('GAME.LOG.PRIZE_AVAILABLE', p['playerId']), { player });
      case 'PRIZE_TAKEN':
        return this.translate.instant(this.sentenceKey('GAME.LOG.PRIZE_TAKEN', p['playerId']), { player });
      case 'ENERGY_DISCARDED':
        return this.translate.instant('GAME.LOG.ENERGY_DISCARDED', {
          count: Array.isArray(p['cardIds']) ? p['cardIds'].length : 1,
        });
      case 'ENERGY_MOVED':
        return this.translate.instant(this.sentenceKey('GAME.LOG.ENERGY_MOVED', p['playerId']), { player });
      case 'STATUS_APPLIED':
        return this.translate.instant('GAME.LOG.STATUS_APPLIED', {
          pokemon: p['pokemonName'] ?? this.translate.instant('GAME.LOG.A_POKEMON'),
          condition: this.conditionLabel(p['condition']),
        });
      case 'STATUS_BLOCKED':
        return this.translate.instant('GAME.LOG.STATUS_BLOCKED', {
          pokemon: p['targetPokemonName'] ?? this.translate.instant('GAME.LOG.A_POKEMON'),
          condition: this.conditionLabel(p['attemptedStatus']),
        });
      case 'STATUS_REMOVED':
        return this.translate.instant('GAME.LOG.STATUS_REMOVED', {
          pokemon: p['pokemonName'] ?? this.translate.instant('GAME.LOG.A_POKEMON'),
          condition: this.conditionLabel(p['condition']),
        });
      case 'BETWEEN_TURNS_DAMAGE':
        return this.translate.instant('GAME.LOG.BETWEEN_TURNS_DAMAGE', {
          pokemon: p['pokemonName'] ?? this.translate.instant('GAME.LOG.A_POKEMON'),
          damage: p['amount'] ?? 0,
          condition: this.conditionLabel(p['source']),
        });
      case 'POKEMON_HEALED':
        return this.translate.instant('GAME.LOG.POKEMON_HEALED', {
          amount: p['amount'] ?? 0,
        });
      case 'COIN_FLIP':
        return this.translate.instant('GAME.LOG.COIN_FLIP', {
          result: this.translate.instant(`GAME.LOG.${String(p['result'] ?? 'HEADS')}`),
        });
      case 'PLAYER_DISCONNECTED':
        return this.translate.instant(this.sentenceKey('GAME.LOG.PLAYER_DISCONNECTED', p['playerId']), { player });
      case 'PLAYER_RECONNECTED':
        return this.translate.instant(this.sentenceKey('GAME.LOG.PLAYER_RECONNECTED', p['playerId']), { player });
      case 'TURN_TIMEOUT':
        return this.translate.instant(this.sentenceKey('GAME.LOG.TURN_TIMEOUT', p['playerId']), { player });
      case 'TURN_DEADLINE_EXPIRED':
        return this.translate.instant(this.sentenceKey('GAME.LOG.TURN_DEADLINE_EXPIRED', p['playerId']), { player });
      case 'SUDDEN_DEATH_START':
        return this.translate.instant('GAME.LOG.SUDDEN_DEATH_START');
      case 'GAME_OVER':
        return this.translate.instant(this.sentenceKey('GAME.LOG.GAME_OVER', p['winnerId']), {
          player,
        });
      case 'ACTION_REJECTED':
        return this.translate.instant('GAME.LOG.ACTION_REJECTED', {
          reason: actionErrorMessage(this.translate, String(p['message'] ?? p['reason'] ?? '')),
        });
      case 'ACTIVE_REPLACEMENT_REQUIRED':
        return this.translate.instant(this.sentenceKey('GAME.LOG.REPLACEMENT_REQUIRED', p['playerId']), { player });
      // Only how many: card names could tell more than the log should.
      case 'CARDS_REVEALED':
        return this.translate.instant(this.sentenceKey('GAME.LOG.CARDS_REVEALED', p['playerId']), {
          player,
          count: Array.isArray(p['cardIds']) ? p['cardIds'].length : 1,
        });
      case 'CARD_SEARCHED':
        return this.translate.instant(this.sentenceKey('GAME.LOG.CARD_TAKEN', p['playerId']), { player });
      case 'DECK_SEARCH_RESOLVED':
        return this.translate.instant(
          this.sentenceKey(p['took'] ? 'GAME.LOG.CARD_TAKEN' : 'GAME.LOG.NO_CARD_TAKEN', p['playerId']),
          { player },
        );
      case 'DECK_SEARCH_NOOP':
        return this.translate.instant(this.sentenceKey('GAME.LOG.NO_CARD_TAKEN', p['playerId']), { player });
      case 'ATTACH_FROM_DISCARD_RESOLVED':
        return this.translate.instant(this.sentenceKey('GAME.LOG.ENERGIES_ATTACHED', p['playerId']), {
          player,
          count: Array.isArray(p['attaches']) ? p['attaches'].length : 1,
        });
      case 'ATTACH_FROM_DISCARD_NOOP':
      case 'GEOMANCY_SKIPPED':
        return this.translate.instant(this.sentenceKey('GAME.LOG.NO_ENERGY_ATTACHED', p['playerId']), { player });
      case 'ENERGY_MOVE_SKIPPED':
        return this.translate.instant(this.sentenceKey('GAME.LOG.NO_ENERGY_MOVED', p['playerId']), { player });
      default:
        // Never an internal name: an event without a sentence is not logged.
        return '';
    }
  }

  /** Sentences about me are in second person and have their own `_OWN` key. */
  private sentenceKey(key: string, playerId: unknown): string {
    return Number(playerId) === this.myUserId() ? `${key}_OWN` : key;
  }

  private conditionLabel(value: unknown): string {
    const condition = String(value ?? '');
    const key = `GAME.NOTIFICATION.CONDITION_${condition}`;
    const translated = this.translate.instant(key);
    return translated === key ? this.humanize(condition) : translated;
  }

  private toneFor(eventType: string): BattleLogEntry['tone'] {
    if (BATTLE_EVENTS.has(eventType)) return 'battle';
    if (SYSTEM_EVENTS.has(eventType)) return 'system';
    return 'action';
  }

  private humanize(value: string): string {
    return value
      .toLowerCase()
      .split('_')
      .filter(Boolean)
      .map((word) => word.charAt(0).toUpperCase() + word.slice(1))
      .join(' ');
  }

  private formatTime(timestamp: string): string {
    const adjusted = !/[+-]\d{2}:\d{2}$/.test(timestamp)
      ? timestamp.substring(0, 23) + BattleLogToggleComponent.AR_OFFSET
      : timestamp;
    const date = new Date(adjusted);
    if (Number.isNaN(date.getTime())) return '';
    return date.toLocaleTimeString('es-AR', {
      timeZone: BattleLogToggleComponent.AR_TZ,
      hour: '2-digit',
      minute: '2-digit',
    });
  }

  private scrollToBottom(): void {
    const element = this.entriesContainer?.nativeElement;
    if (element) element.scrollTop = element.scrollHeight;
  }
}
