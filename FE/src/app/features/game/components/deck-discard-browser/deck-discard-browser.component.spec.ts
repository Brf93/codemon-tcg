import { ComponentFixture, TestBed } from '@angular/core/testing';
import { DeckDiscardBrowserComponent, DeckDiscardBrowserConfig, BrowserCardPreview } from './deck-discard-browser.component';
import { provideTranslateService } from '@ngx-translate/core';
import { ComponentRef } from '@angular/core';

const CARD: BrowserCardPreview = {
  cardId: 'card-1', instanceKey: 'card-1:0', name: 'Pikachu',
  imageUrl: '', supertype: 'Pokémon', subtypes: [], eligible: true,
};

const CONFIG: DeckDiscardBrowserConfig = {
  title: 'Pick a card', cards: [CARD], maxSelectable: 1, confirmLabel: 'OK', allowSkip: false,
};

describe('DeckDiscardBrowserComponent', () => {
  let fixture: ComponentFixture<DeckDiscardBrowserComponent>;
  let component: DeckDiscardBrowserComponent;
  let ref: ComponentRef<DeckDiscardBrowserComponent>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [DeckDiscardBrowserComponent],
      providers: [provideTranslateService()],
    }).compileComponents();

    fixture = TestBed.createComponent(DeckDiscardBrowserComponent);
    ref = fixture.componentRef;
    ref.setInput('config', CONFIG);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should be created', () => { expect(component).toBeTruthy(); });
  it('selectedCount() starts at 0', () => { expect(component.selectedCount()).toBe(0); });
  it('canConfirm() is false without allowSkip and no selection', () => {
    expect(component.canConfirm()).toBe(false);
  });
  it('canConfirm() is true when allowSkip is true', () => {
    ref.setInput('config', { ...CONFIG, allowSkip: true });
    fixture.detectChanges();
    expect(component.canConfirm()).toBe(true);
  });
  it('isSelected() returns false initially', () => {
    expect(component.isSelected('card-1:0')).toBe(false);
  });
  it('toggle() selects eligible card', () => {
    component.toggle(CARD);
    expect(component.isSelected('card-1:0')).toBe(true);
    expect(component.selectedCount()).toBe(1);
  });
  it('toggle() deselects already selected card', () => {
    component.toggle(CARD);
    component.toggle(CARD);
    expect(component.isSelected('card-1:0')).toBe(false);
  });
  it('toggle() ignores ineligible cards', () => {
    component.toggle({ ...CARD, eligible: false });
    expect(component.isSelected('card-1:0')).toBe(false);
  });
  it('cancelled output emits on cancel', () => {
    let emitted = 0;
    component.cancelled.subscribe(() => emitted++);
    component.cancelled.emit();
    expect(emitted).toBe(1);
  });

  it('reveal-only window can be closed with its single button', () => {
    let closed = 0;
    let confirmed = 0;
    component.cancelled.subscribe(() => closed++);
    component.confirmed.subscribe(() => confirmed++);
    ref.setInput('config', { ...CONFIG, cards: [{ ...CARD, eligible: false }], maxSelectable: 0 });
    fixture.detectChanges();
    const buttons: HTMLButtonElement[] = Array.from(
      fixture.nativeElement.querySelectorAll('.game-modal-actions button'));
    expect(buttons.length).toBe(1);
    expect(buttons[0].disabled).toBe(false);
    buttons[0].click();
    expect(closed).toBe(1);
    expect(confirmed).toBe(0);
  });

  describe('choices a card asks for', () => {
    const SECOND: BrowserCardPreview = { ...CARD, cardId: 'card:1', instanceKey: 'card:1', caption: '40/60 PS · Banca 1' };

    const show = (config: Partial<DeckDiscardBrowserConfig>) => {
      ref.setInput('config', { ...CONFIG, ...config });
      fixture.detectChanges();
    };
    const all = (selector: string): HTMLElement[] => Array.from(fixture.nativeElement.querySelectorAll(selector));
    const actions = () => all('.game-modal-actions button') as HTMLButtonElement[];
    const emitted = () => {
      const values: string[][] = [];
      component.confirmed.subscribe((ids) => values.push(ids));
      return values;
    };

    it('answers with one click on a button, without grid or counter', () => {
      const values = emitted();
      show({ cards: [], dismissible: false, choices: [{ id: 'YES', label: 'Sí' }, { id: 'NO', label: 'No' }] });
      expect(actions().map((b) => b.textContent?.trim())).toEqual(['Sí', 'No']);
      expect(all('.browser-empty, .browser-toolbar').length).toBe(0);
      actions()[1].click();
      expect(values).toEqual([['NO']]);
    });

    it('only shows the card that comes with a plain answer', () => {
      show({ choices: [{ id: 'YES', label: 'Sí' }] });
      expect((all('.browser-card')[0] as HTMLButtonElement).disabled).toBe(true);
      expect(all('.browser-card--disabled').length).toBe(0);
    });

    it('cannot be dismissed or skipped when an answer is required', () => {
      let closed = 0;
      component.cancelled.subscribe(() => closed++);
      show({ dismissible: false });
      expect(all('.game-modal-panel__close').length).toBe(0);
      expect(actions().length).toBe(1);
      document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));
      (all('.game-modal-backdrop')[0]).dispatchEvent(new MouseEvent('mousedown'));
      expect(closed).toBe(0);
    });

    it('confirms only between the minimum and the maximum', () => {
      show({ cards: [CARD, SECOND], minSelectable: 2, maxSelectable: 2 });
      component.toggle(CARD);
      expect(component.canConfirm()).toBe(false);
      component.toggle(SECOND);
      expect(component.canConfirm()).toBe(true);
    });

    it('skips with an empty list', () => {
      const values = emitted();
      show({ allowSkip: true, minSelectable: 0 });
      actions()[0].click();
      expect(values).toEqual([[]]);
    });

    it('numbers an ordered selection and keeps its order', () => {
      const values = emitted();
      show({ cards: [CARD, SECOND], maxSelectable: 2, minSelectable: 2, ordered: true });
      component.toggle(SECOND);
      component.toggle(CARD);
      fixture.detectChanges();
      expect(all('.browser-card__check').map((e) => e.textContent?.trim())).toEqual(['2', '1']);
      component.onConfirm();
      expect(values).toEqual([['card:1', 'card-1']]);
    });

    it('wraps a long card name to a second line instead of cutting it', () => {
      show({ cards: [{ ...CARD, name: 'Professor Sycamore' }] });
      const card = all('.browser-card')[0];
      card.style.width = '6rem';
      const name = all('.browser-card__name')[0];
      expect(getComputedStyle(name).whiteSpace).toBe('normal');
      expect(name.clientHeight).toBeGreaterThan(parseFloat(getComputedStyle(name).lineHeight) * 1.5);
      expect(name.scrollHeight).toBeLessThanOrEqual(name.clientHeight + 1);
    });

    it('shows the caption that tells which Pokémon it is', () => {
      show({ cards: [SECOND] });
      expect(all('.browser-card__name--caption')[0].textContent).toContain('40/60 PS · Banca 1');
    });
  });

  const cardStyle = () => getComputedStyle(fixture.nativeElement.querySelector('.browser-card'));
  const button = () => fixture.nativeElement.querySelector('.browser-card') as HTMLButtonElement;

  it('muestra las cartas reveladas a todo color y sin poder elegirlas', () => {
    button().style.transition = 'none';
    ref.setInput('config', { ...CONFIG, maxSelectable: 0, cards: [{ ...CARD, eligible: false }] });
    fixture.detectChanges();

    expect(button().disabled).toBeTrue();
    expect(cardStyle().filter).toBe('none');
    expect(cardStyle().opacity).toBe('1');
    expect(cardStyle().cursor).toBe('default');
  });

  it('deja en gris las cartas que no se pueden elegir', () => {
    button().style.transition = 'none';
    ref.setInput('config', { ...CONFIG, cards: [{ ...CARD, eligible: false }] });
    fixture.detectChanges();

    expect(button().disabled).toBeTrue();
    expect(cardStyle().filter).toBe('grayscale(0.7)');
    expect(cardStyle().opacity).toBe('0.35');
    expect(cardStyle().cursor).toBe('not-allowed');
  });

  it('la explicación se lee sobre el panel (contraste de al menos 4.5:1)', () => {
    ref.setInput('config', { ...CONFIG, subtitle: 'Cartas del rival' });
    fixture.detectChanges();
    const luminance = (color: string) => {
      const [r, g, b] = color.match(/[\d.]+/g)!.slice(0, 3).map((v) => {
        const c = Number(v) / 255;
        return c <= 0.04045 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4;
      });
      return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    };
    const text = getComputedStyle(fixture.nativeElement.querySelector('.game-modal-description'));
    const panel = getComputedStyle(fixture.nativeElement.querySelector('.game-modal-panel'));

    const ratio = (luminance(text.color) + 0.05) / (luminance(panel.backgroundColor) + 0.05);
    expect(ratio).toBeGreaterThanOrEqual(4.5);
    expect(Number(text.fontWeight)).toBeGreaterThanOrEqual(400);
  });
});
