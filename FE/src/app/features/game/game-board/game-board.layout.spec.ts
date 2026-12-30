import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { By } from '@angular/platform-browser';
import { provideTranslateService, TranslateService } from '@ngx-translate/core';
import { of } from 'rxjs';
import en from '../../../../../public/i18n/en.json';
import es from '../../../../../public/i18n/es.json';
import { AuthService } from '../../auth/shared/auth.service';
import { Card } from '../../../shared/models/card.models';
import { CardService } from '../../../shared/services/card.service';
import { NotificationCenterComponent } from '../notification-center/notification-center.component';
import { OptimisticGameStore } from '../services/optimistic-game-store.service';
import { GameBoardComponent } from './game-board.component';
import { GameService } from './game.service';
import { ActionType, GameStateDTO } from './game.models';
import { WebSocketService } from './websocket.service';

const SIZES = [
  { width: 390, height: 844 }, { width: 1600, height: 900 },
  // Smaller phones: the strip has less room between the rival's Bench and Active.
  { width: 375, height: 667 }, { width: 360, height: 740 },
];

describe('GameBoardComponent: avisos sobre el tablero', () => {
  let fixture: ComponentFixture<GameBoardComponent>;
  let board: GameBoardComponent;
  let frame: HTMLIFrameElement;

  const pokemon = (instanceId: string) => ({
    instanceId, cardId: 'xy1-1', name: 'Pikachu', currentHp: 60, maxHp: 60, damage: 0, types: [],
    attacks: [], abilities: [], conditions: [], statusConditions: [], attachedEnergies: [], turnsInPlay: 2,
  });
  const side = (userId: number, prefix: string) => ({
    userId, hand: [], handCount: 3, deck: [], deckSize: 40, discardPile: [], prizesCount: 6,
    active: pokemon(`${prefix}-active`), bench: [0, 1, 2, 3, 4].map((i) => pokemon(`${prefix}-bench-${i}`)),
    activeEnergySummaries: [], benchEnergySummaries: {},
  });

  function sync(extra: Partial<GameStateDTO> = {}): void {
    TestBed.inject(OptimisticGameStore).setServerState({
      gameId: 1, currentStateName: 'MAIN_PHASE', currentTurnPlayerId: 1, turnNumber: 3, matchType: 'PVP',
      finished: false, setupConfirmedPlayerIds: [], pendingMulliganReveals: [],
      player1: side(1, 'me'), player2: side(2, 'rival'), ...extra,
    } as unknown as GameStateDTO);
    fixture.detectChanges();
  }

  beforeEach(async () => {
    spyOn(WebSocketService.prototype, 'connect');
    spyOn(HTMLMediaElement.prototype, 'play').and.resolveTo();
    await TestBed.configureTestingModule({
      imports: [GameBoardComponent],
      providers: [
        provideHttpClient(), provideHttpClientTesting(), provideRouter([]), provideTranslateService(),
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: convertToParamMap({ id: '1' }) } } },
        { provide: AuthService, useValue: { getMe: () => of({ id: 1, username: 'Vos' }) } },
        { provide: CardService, useValue: { getCardById: (id: string) => of({ id, name: id } as Card) } },
        { provide: GameService, useValue: { processAction: () => of({}), getActiveGame: () => of(null) } },
      ],
    }).compileComponents();
    const translate = TestBed.inject(TranslateService);
    translate.setTranslation('es', es);
    translate.use('es');
    fixture = TestBed.createComponent(GameBoardComponent);
    board = fixture.componentInstance;
    board.matchStarted.set(true);
    fixture.detectChanges();
    sync();
  });

  afterEach(() => {
    frame?.remove();
    fixture.destroy();
  });

  /** Lays the board out in a document of that size, so media queries and vh are real. */
  function resize({ width, height }: { width: number; height: number }): Document {
    frame?.remove();
    frame = document.createElement('iframe');
    frame.style.cssText = `position:fixed;left:0;top:0;border:0;width:${width}px;height:${height}px`;
    document.body.appendChild(frame);
    const page = frame.contentDocument!;
    page.open();
    page.write('<!doctype html><html><head></head><body></body></html>');
    page.close();
    // Only inline styles: they are there at once, unlike a <link> that has to load again.
    for (const sheet of Array.from(document.styleSheets)) {
      const style = page.createElement('style');
      style.textContent = Array.from(sheet.cssRules, (rule) => rule.cssText).join('\n');
      page.head.appendChild(style);
    }
    const still = page.createElement('style');
    still.textContent = '*, *::before, *::after { animation: none !important; transition: none !important }'
      + ' html, body { overflow: hidden !important }'; // phones have no scrollbar taking width
    page.head.appendChild(still);
    page.body.appendChild(fixture.nativeElement);
    return page;
  }

  const boxes = (page: Document, selector: string) =>
    Array.from(page.querySelectorAll(selector), (el) => el.getBoundingClientRect())
      .filter((r) => r.width > 0 && r.height > 0);

  const overlap = (a: DOMRect, b: DOMRect) =>
    a.left < b.right && b.left < a.right && a.top < b.bottom && b.top < a.bottom;

  function expectClear(page: Document, banner: Element, selectors: string[]): void {
    const own = banner.getBoundingClientRect();
    for (const selector of selectors) {
      const others = boxes(page, selector);
      expect(others.length).withContext(`${selector} en pantalla`).toBeGreaterThan(0);
      for (const other of others) {
        expect(overlap(own, other))
          .withContext(`${selector}: aviso ${JSON.stringify(own)} sobre ${JSON.stringify(other)}`)
          .toBeFalse();
      }
    }
  }

  /** The element is what a tap on its middle reaches. */
  function expectTappable(page: Document, el: Element): void {
    const r = el.getBoundingClientRect();
    const hit = page.elementFromPoint(r.left + r.width / 2, r.top + r.height / 2);
    expect(hit !== null && el.contains(hit)).withContext(`${el.className} tocable`).toBeTrue();
  }

  const CARDS = ['app-active-pokemon .active-card', 'app-bench-zone .bench-slot--occupied'];

  for (const size of SIZES) {
    for (const opponent of [false, true]) {
      it(`el pedido de objetivo no tapa Activos ni Bancas (${size.width}px${opponent ? ', rival' : ''})`, () => {
        const pending = { card: { id: 'c', name: 'Fire Energy' } as Card, actionType: ActionType.ATTACH_ENERGY };
        (opponent ? board.pendingOpponentTarget : board.pendingTargetAction).set(pending);
        fixture.detectChanges();
        const page = resize(size);

        const banner = page.querySelector('.target-select-banner')!;
        const cancel = banner.querySelector('.target-select-cancel')!;
        expect(banner.getBoundingClientRect().height).toBeLessThan(size.width < 640 ? 52 : 110);
        expectClear(page, banner, CARDS);
        expectTappable(page, cancel);
        if (size.width < 640) {
          expect(banner.getBoundingClientRect().left).withContext('ancho de teléfono').toBe(12);
          expect(banner.getBoundingClientRect().right).withContext('ancho de teléfono').toBe(size.width - 12);
        }
        const prompt = banner.querySelector('.target-select-prompt') as HTMLElement;
        expect(prompt.scrollWidth).toBeLessThanOrEqual(prompt.clientWidth || prompt.scrollWidth);
        expect(banner.scrollHeight).toBeLessThanOrEqual(banner.clientHeight);
      });
    }

    if (size.width < 640) {
      it(`el recordatorio de tomar Premio no tapa Activos, Bancas ni mis Premios (${size.width}px)`, () => {
        sync({ currentStateName: 'AWAIT_PRIZE', awaitingPrize: true, awaitingPrizePlayerId: 1 });
        const page = resize(size);

        const banner = page.querySelector('.prize-reminder-banner')!;
        expectClear(page, banner, [...CARDS, 'app-prize-stack[side="player"], [slot="my-prizes"]']);
      });
    }

  }

  // Also a phone on its side, a tablet and a small desktop.
  const EVERY = [...SIZES, { width: 844, height: 390 }, { width: 768, height: 1024 }, { width: 1366, height: 768 }];

  for (const size of EVERY) {
    for (const turn of [1, 2]) {
      it(`el aviso de que el rival elige se lee junto a los demás (${size.width}px, turno ${turn})`, async () => {
        sync({ awaitingChoicePlayerId: 2, currentTurnPlayerId: turn });
        await new Promise((resolve) => setTimeout(resolve, 700));
        const notices = fixture.debugElement.query(By.directive(NotificationCenterComponent)).componentInstance;
        for (const lane of ['turn', 'action', 'action']) {
          notices.pushMessage('El rival se desconectó. Tiene 90 s para volver.', 'status', lane);
        }
        fixture.detectChanges();
        const page = resize(size);

        const banner = page.querySelector('.rival-choosing-banner')!;
        expect(banner.getAttribute('role')).toBe('status');
        expect(banner.textContent!.trim()).toBe('Tu rival está eligiendo…');
        const own = banner.getBoundingClientRect();
        expect(own.left >= 0 && own.right <= size.width && own.top >= 0).withContext('entero').toBeTrue();
        expect(banner.scrollWidth).toBeLessThanOrEqual(banner.clientWidth);
        expectClear(page, banner, [
          ...CARDS, '.toast', 'app-prize-stack', '.prize-controls', 'app-deck-discard', 'app-stadium-zone', 'app-hand-zone',
          ...(turn === 1 ? ['.btn-hex', '.btn--retreat'] : ['.opp-turn-pill']),
        ]);
      });
    }
  }

  for (const size of SIZES.filter((s) => s.width < 640)) {
    for (const [lang, label] of [['es', es], ['en', en]] as const) {
      it(`el botón de tomar Premio entra entero en la pantalla (${size.width}px, ${lang})`, () => {
        const translate = TestBed.inject(TranslateService);
        translate.setTranslation(lang, label);
        translate.use(lang);
        sync({ currentStateName: 'AWAIT_PRIZE', awaitingPrize: true, awaitingPrizePlayerId: 1 });
        const page = resize(size);

        const button = page.querySelector('.take-prize:not(:disabled)')!;
        const own = button.getBoundingClientRect();
        expect(own.left).toBeGreaterThanOrEqual(0);
        expect(own.right).toBeLessThanOrEqual(size.width);
        expect(button.scrollHeight).toBeLessThanOrEqual(button.clientHeight);
        expectClear(page, button, CARDS);
        expectTappable(page, button);
      });
    }
  }

  it('mientras el rival elige, no deja terminar el turno ni jugar, y al responder vuelve', async () => {
    const page = resize(SIZES[1]);
    expect(page.defaultView!.innerWidth).toBe(1600);
    const endTurn = () => page.querySelector<HTMLButtonElement>('.btn-hex')!;
    expect(endTurn().disabled).toBeFalse();
    expect(board.handPlayable()).toBeTrue();

    sync({ awaitingChoicePlayerId: 2 });
    expect(endTurn().disabled).toBeTrue();
    expect(board.handPlayable()).toBeFalse();
    // A bot answers at once: nothing has been shown yet.
    expect(page.querySelector('.rival-choosing-banner')).toBeNull();

    await new Promise((resolve) => setTimeout(resolve, 700));
    fixture.detectChanges();
    expect(page.querySelector('.rival-choosing-banner')).not.toBeNull();

    sync({ awaitingChoicePlayerId: null });
    expect(page.querySelector('.rival-choosing-banner')).toBeNull();
    expect(endTurn().disabled).toBeFalse();
    expect(board.handPlayable()).toBeTrue();
  });

  it('no avisa cuando la pregunta es para mí o se contesta enseguida', async () => {
    sync({ awaitingChoicePlayerId: 1 });
    expect(board.rivalChoosing()).toBeFalse();
    sync({ awaitingChoicePlayerId: 2 });
    await new Promise((resolve) => setTimeout(resolve, 100));
    sync({ awaitingChoicePlayerId: null });
    await new Promise((resolve) => setTimeout(resolve, 700));
    fixture.detectChanges();
    expect(board.rivalChoosingNotice()).toBeFalse();
  });
});
