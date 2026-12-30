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
import { HandZoneComponent } from '../hand-zone/hand-zone.component';
import { GameBoardComponent } from './game-board.component';
import { GameService } from './game.service';
import { ActionType, GameStateDTO } from './game.models';
import { WebSocketService } from './websocket.service';

const SIZES = [
  { width: 390, height: 844 }, { width: 1600, height: 900 },
  // Smaller phones: the strip has less room between the rival's Bench and Active.
  { width: 375, height: 667 }, { width: 360, height: 740 },
];

/** Tablets both ways and phones on their side. */
const SMALL_SCREENS = [
  { width: 768, height: 1024 }, { width: 820, height: 1180 }, { width: 1024, height: 768 },
  { width: 844, height: 390 }, { width: 667, height: 375 },
];
/** The longest name the register form accepts. */
const LONG_NAME = 'W'.repeat(20);

/** WCAG contrast of the text on the label, painted over the lightest thing behind it (white). */
function contrastOverWhite(label: Element): number {
  const view = label.ownerDocument.defaultView!;
  const box = view.getComputedStyle(label);
  const layers = [box.backgroundColor, box.backgroundImage.match(/rgba?\([^)]*\)/)?.[0] ?? '', ''].slice(0, 2);
  const parse = (color: string) => (color.match(/[\d.]+/g) ?? ['0', '0', '0', '0']).map(Number);
  const back = layers.map(parse).reduce((under, [r, g, b, a = 1]) =>
    under.map((v, i) => [r, g, b][i] * a + v * (1 - a)), [255, 255, 255]);
  const luminance = (rgb: number[]) => rgb.slice(0, 3)
    .map((v) => v / 255 <= .04045 ? v / 255 / 12.92 : ((v / 255 + .055) / 1.055) ** 2.4)
    .reduce((sum, v, i) => sum + v * [.2126, .7152, .0722][i], 0);
  const text = parse(view.getComputedStyle(label.querySelector('.target-select-prompt')!).color);
  return (luminance(text) + .05) / (luminance(back) + .05);
}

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
      + ' html, body { overflow: hidden !important }' // phones have no scrollbar taking width
      // Without its entry animation the board would stay at 97%.
      + ' .stage-frame { opacity: 1 !important; transform: none !important }';
    page.head.appendChild(still);
    page.body.appendChild(fixture.nativeElement);
    return page;
  }

  const boxes = (page: Document, selector: string) =>
    Array.from(page.querySelectorAll(selector), (el) => el.getBoundingClientRect())
      .filter((r) => r.width > 0 && r.height > 0);

  const overlap = (a: DOMRect, b: DOMRect, slack = 0) => a.left < b.right - slack && b.left < a.right - slack
    && a.top < b.bottom - slack && b.top < a.bottom - slack;

  function expectClear(page: Document, banner: Element, selectors: string[], slack = 0): void {
    const own = banner.getBoundingClientRect();
    for (const selector of selectors) {
      const others = boxes(page, selector);
      expect(others.length).withContext(`${selector} en pantalla`).toBeGreaterThan(0);
      for (const other of others) {
        expect(overlap(own, other, slack))
          .withContext(`${selector}: aviso ${JSON.stringify(own)} sobre ${JSON.stringify(other)}`)
          .toBeFalse();
      }
    }
  }

  /** The element is what a tap on its middle reaches. */
  function expectTappable(page: Document, el: Element): void {
    const r = el.getBoundingClientRect();
    const hit = page.elementFromPoint(r.left + r.width / 2, r.top + r.height / 2);
    expect(hit !== null && el.contains(hit)).withContext(`${el.className} tocable, lo tapa ${hit?.tagName}.${hit?.className} en ${JSON.stringify(r)}`).toBeTrue();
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
        // At 375x667 the portrait strip touches the Active by a pixel and a half.
        expectClear(page, banner, CARDS, size.width === 375 ? 1.5 : 0);
        expectTappable(page, cancel);
        if (size.width < 640) {
          expect(banner.getBoundingClientRect().left).withContext('deja ver los Premios').toBe(68);
          expectClear(page, banner, ['app-prize-stack .badge']);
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
        expectClear(page, banner, [...CARDS, 'app-prize-stack[side="player"], [slot="my-prizes"]'],
          size.width === 375 ? 1.5 : 0);
      });
    }

  }

  // Also a phone on its side, a tablet and a small desktop.
  const EVERY = [...SIZES, ...SMALL_SCREENS, { width: 1366, height: 768 }];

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
        expect(contrastOverWhite(banner)).withContext('contraste').toBeGreaterThanOrEqual(4.5);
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

  // What a player may need to see or press while a prompt is up.
  const NEEDED = [...CARDS, 'app-stadium-zone', 'app-deck-discard', 'app-hand-zone', '.turn-pill--hud'];
  const playerHud = (page: Document) => [
    page.querySelector('app-player-frame')!,
    page.querySelector('app-chat-toggle button')!,
    page.querySelector('app-battle-log-toggle button')!,
  ];

  for (const size of SMALL_SCREENS) {
    for (const scene of ['objetivo', 'objetivo rival', 'premio']) {
      it(`el cartel no tapa cartas ni botones (${size.width}x${size.height}, ${scene})`, () => {
        board.youLabel.set(LONG_NAME);
        const pending = { card: { id: 'c', name: 'Fire Energy' } as Card, actionType: ActionType.ATTACH_ENERGY };
        if (scene === 'premio') {
          sync({ currentStateName: 'AWAIT_PRIZE', awaitingPrize: true, awaitingPrizePlayerId: 1 });
        } else {
          (scene === 'objetivo' ? board.pendingTargetAction : board.pendingOpponentTarget).set(pending);
          fixture.detectChanges();
        }
        const page = resize(size);

        const banner = page.querySelector(scene === 'premio' ? '.prize-reminder-banner' : '.target-select-banner')!;
        const own = banner.getBoundingClientRect();
        expect(own.left >= 0 && own.right <= size.width && own.top >= 0 && own.bottom <= size.height)
          .withContext('entero').toBeTrue();
        expect(banner.scrollWidth).toBeLessThanOrEqual(banner.clientWidth);
        expect(banner.scrollHeight).toBeLessThanOrEqual(banner.clientHeight);
        expectClear(page, banner, [
          ...NEEDED, '.prize-controls', ...(scene === 'premio' ? [] : ['.btn-hex', '.btn--retreat']),
        ]);
        for (const el of playerHud(page)) {
          expect(overlap(own, el.getBoundingClientRect())).withContext(el.tagName + el.className).toBeFalse();
        }
        if (scene !== 'premio') expectTappable(page, banner.querySelector('.target-select-cancel')!);
      });
    }

    it(`los controles de Premio de los dos entran enteros (${size.width}x${size.height})`, () => {
      sync({ currentStateName: 'AWAIT_PRIZE', awaitingPrize: true, awaitingPrizePlayerId: 1 });
      const page = resize(size);

      const controls = Array.from(page.querySelectorAll('.prize-controls'));
      expect(controls.length).toBe(2);
      for (const el of controls) {
        const r = el.getBoundingClientRect();
        expect(r.left >= 0 && r.right <= size.width).withContext(`entero: ${r.left}..${r.right}`).toBeTrue();
        expectClear(page, el, CARDS);
      }
      expect(overlap(controls[0].getBoundingClientRect(), controls[1].getBoundingClientRect())).toBeFalse();
      for (const button of Array.from(page.querySelectorAll('.take-prize'))) {
        expect(button.scrollHeight).toBeLessThanOrEqual(button.clientHeight);
      }
      expectTappable(page, page.querySelector('.take-prize:not(:disabled)')!);
    });
  }

  for (const size of SIZES.filter((s) => s.width < 640)) {
    it(`con el nombre más largo, los botones no pisan «Fin turno» (${size.width}px)`, () => {
      const endTurn = (page: Document) => JSON.stringify(page.querySelector('.btn-hex')!.getBoundingClientRect());
      const before = endTurn(resize(size));
      board.youLabel.set(LONG_NAME);
      fixture.detectChanges();
      const page = resize(size);

      expect(endTurn(page)).toBe(before);
      const nick = page.querySelector('app-player-frame .nick') as HTMLElement;
      expect(page.defaultView!.getComputedStyle(nick).textOverflow).toBe('ellipsis');
      expect(nick.scrollWidth).toBeGreaterThan(nick.clientWidth);
      const [frameEl, ...buttons] = playerHud(page);
      for (const el of [frameEl, ...buttons]) {
        const r = el.getBoundingClientRect();
        expect(r.left >= 0 && r.right <= size.width).withContext('entero').toBeTrue();
        expectClear(page, el, ['.btn-hex', '.btn--retreat', 'app-prize-stack', 'app-hand-zone']);
      }
      for (const button of buttons) {
        expect(button.getBoundingClientRect().width).toBeGreaterThanOrEqual(25);
        expect(overlap(button.getBoundingClientRect(), frameEl.getBoundingClientRect())).toBeFalse();
        expectTappable(page, button);
      }
      expect(overlap(buttons[0].getBoundingClientRect(), buttons[1].getBoundingClientRect())).toBeFalse();
    });
  }

  for (const turnNumber of [1, 2, 3]) {
    const offered = turnNumber > 2;
    it(`${offered ? 'ofrece' : 'no ofrece'} evolucionar en el turno ${turnNumber} de la partida`, () => {
      sync({ turnNumber, firstTurnAttackBlocked: false });
      const card = { id: 'xy1-2', name: 'Raichu', supertype: 'Pokémon', subtypes: ['Stage 1'], evolvesFrom: 'Pikachu' } as Card;
      const target = board.gameState()!.player1.active!;
      const rules = board as unknown as {
        isEligibleTarget(pending: unknown, pokemon: unknown, isActive: boolean): boolean;
        hasEligibleEvolveTarget(card: Card): boolean;
      };

      expect(rules.isEligibleTarget({ card, actionType: ActionType.EVOLVE_POKEMON }, target, true)).toBe(offered);
      expect(rules.hasEligibleEvolveTarget(card)).toBe(offered);
      expect(fixture.debugElement.query(By.directive(HandZoneComponent)).componentInstance.evolutionBlocked())
        .toBe(!offered);
    });
  }

  /** Points over the part of the element that is on screen, away from its rounded or tilted edges. */
  function points(page: Document, el: Element, inset: number): [number, number][] {
    const r = el.getBoundingClientRect();
    const view = page.defaultView!;
    const [x0, x1] = [Math.max(r.left, 0) + inset, Math.min(r.right, view.innerWidth) - inset];
    const [y0, y1] = [Math.max(r.top, 0) + inset, Math.min(r.bottom, view.innerHeight) - inset];
    const steps = [0, 1, 2, 3, 4];
    return steps.flatMap((i) => steps.map((j): [number, number] => [x0 + (x1 - x0) * i / 4, y0 + (y1 - y0) * j / 4]));
  }

  /** How many of those points a tap would take somewhere else. */
  const missed = (page: Document, el: Element, inset: number) =>
    points(page, el, inset).filter(([x, y]) => !el.contains(page.elementFromPoint(x, y))).length;

  function deal(count: number): Partial<GameStateDTO> {
    const ids = Array.from({ length: count }, (_, i) => `mano-${i}`);
    board.myHand.set(ids.map((id) => ({ id, name: id, supertype: 'Energy', subtypes: ['Basic'] } as Card)));
    return { player1: { ...side(1, 'me'), hand: ids, handCount: count } } as unknown as Partial<GameStateDTO>;
  }

  for (const size of SMALL_SCREENS) {
    for (const count of [1, 7, 10]) {
      it(`la mano entera se ve y se toca (${size.width}x${size.height}, ${count} cartas)`, () => {
        sync(deal(count));
        board.youLabel.set(LONG_NAME);
        fixture.detectChanges();
        const page = resize(size);

        const cards = Array.from(page.querySelectorAll('.hand-card'));
        expect(cards.length).toBe(count);
        for (const card of cards) {
          const r = card.getBoundingClientRect();
          expect(r.left >= 0 && r.right <= size.width).withContext(`en pantalla: ${r.left}..${r.right}`).toBeTrue();
          // Only a neighbouring card may be over it.
          const hits = points(page, card, 8).map(([x, y]) => page.elementFromPoint(x, y)?.closest('.hand-card'));
          expect(hits.filter((hit) => !hit).length).withContext(`${card.getAttribute('data-card-id')} tapada`).toBe(0);
          expect(hits.filter((hit) => hit === card).length).withContext('parte propia').toBeGreaterThanOrEqual(10);
        }

        const hand = fixture.debugElement.query(By.directive(HandZoneComponent)).componentInstance;
        for (let i = 0; i < count; i++) {
          hand.selectedCardId.set(`mano-${i}`);
          fixture.detectChanges();
          const buttons = Array.from(page.querySelectorAll('.hand-card .hand-action'));
          expect(buttons.length).toBeGreaterThan(1);
          for (const button of buttons) {
            const r = button.getBoundingClientRect();
            expect(r.left >= 0 && r.right <= size.width).withContext(`${button.textContent} en pantalla`).toBeTrue();
            expect(missed(page, button, 6)).withContext(`${button.textContent!.trim()} de la carta ${i}`).toBe(0);
          }
        }
      });
    }

    for (const name of ['lucasbnn', LONG_NAME]) {
      for (const chat of [true, false]) {
        it(`el cuadro del jugador no tapa cartas (${size.width}x${size.height}, ${name.length} letras, ${chat ? 'con' : 'sin'} chat)`, () => {
          sync(deal(10));
          board.youLabel.set(name);
          fixture.detectChanges();
          const page = resize(size);
          if (!chat) page.querySelector('app-chat-toggle')!.remove();

          const [frameEl, chatButton, logButton] = playerHud(page);
          for (const el of [frameEl, chatButton, logButton].filter((el) => !!el)) {
            expectClear(page, el, [
              ...CARDS, '.hand-card', 'app-prize-stack', 'app-deck-discard', '.btn-hex', '.btn--retreat',
            ]);
          }
          expect(frameEl.querySelector('.avatar')!.getBoundingClientRect().width).toBeGreaterThanOrEqual(30);
          expect(frameEl.querySelector('.turn-pill')!.getBoundingClientRect().width).toBeGreaterThan(0);
          const nick = frameEl.querySelector('.nick') as HTMLElement;
          expect(nick.scrollWidth > nick.clientWidth).withContext('solo el nombre largo se corta').toBe(name === LONG_NAME);
          for (const button of [chatButton, logButton].filter((el) => !!el)) expectTappable(page, button);

          // Each panel opens on screen and can be closed.
          for (const button of [logButton, chatButton].filter((el) => !!el)) {
            (button as HTMLButtonElement).click();
            fixture.detectChanges();
            const panel = button.parentElement!.querySelector('.panel--open') ?? button.closest('app-chat-toggle, app-battle-log-toggle')!.querySelector('.panel--open')!;
            const r = panel.getBoundingClientRect();
            expect(r.left >= 0 && r.right <= size.width && r.top >= 0 && r.bottom <= size.height).withContext('panel en pantalla').toBeTrue();
            const close = panel.querySelector<HTMLButtonElement>('.close, [class*="close"]')!;
            expectTappable(page, close);
            close.click();
            fixture.detectChanges();
          }
        });
      }
    }

    it(`«Tomar una carta de Premio» se toca entero (${size.width}x${size.height})`, () => {
      sync({ ...deal(7), currentStateName: 'AWAIT_PRIZE', awaitingPrize: true, awaitingPrizePlayerId: 1 });
      const page = resize(size);

      expect(missed(page, page.querySelector('.take-prize:not(:disabled)')!, 4)).toBe(0);
    });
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
