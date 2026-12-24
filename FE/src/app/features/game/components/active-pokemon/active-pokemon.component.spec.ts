import { ComponentFixture, TestBed } from '@angular/core/testing';
import { TranslateService, provideTranslateService } from '@ngx-translate/core';
import en from '../../../../../../public/i18n/en.json';
import es from '../../../../../../public/i18n/es.json';
import { InPlayPokemonDTO, StatusCondition } from '../../game-board/game.models';
import { ActivePokemonComponent } from './active-pokemon.component';

const POKEMON: InPlayPokemonDTO = {
  instanceId: 'p1', cardId: 'xy1-1', name: 'Tauros', maxHp: 110, currentHp: 110, damage: 0,
  types: ['Colorless'], weaknesses: [], resistances: [], retreatCost: 2, attacks: [], abilities: [],
  abilitiesUsedThisTurn: [], attachedEnergies: [], attachedTool: null, statusConditions: [],
  turnsInPlay: 1, evolvedThisTurn: false, ex: false, mega: false,
};

describe('ActivePokemonComponent: status texts', () => {
  let fixture: ComponentFixture<ActivePokemonComponent>;

  const text = (selector: string): string =>
    fixture.nativeElement.querySelector(selector)?.textContent.trim() ?? '';

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [ActivePokemonComponent],
      providers: [provideTranslateService()],
    }).compileComponents();
    const translate = TestBed.inject(TranslateService);
    translate.setTranslation('es', es as never);
    translate.setTranslation('en', en as never);
    translate.use('es');
    fixture = TestBed.createComponent(ActivePokemonComponent);
  });

  const EXPECTED: [StatusCondition, string, string][] = [
    [StatusCondition.POISONED, 'ENV', '¡ENVENENADO!'],
    [StatusCondition.BURNED, 'QMD', '¡QUEMADO!'],
    [StatusCondition.PARALYZED, 'PAR', '¡PARALIZADO!'],
    [StatusCondition.ASLEEP, 'DOR', '¡DORMIDO!'],
    [StatusCondition.CONFUSED, 'CNF', '¡CONFUSO!'],
  ];

  for (const [condition, tag, banner] of EXPECTED) {
    it(`announces ${condition} in Spanish on the banner and the card chip`, () => {
      fixture.componentRef.setInput('pokemon', { ...POKEMON, statusConditions: [condition] });
      fixture.componentRef.setInput('incomingStatusApplied', { tick: 1, targetInstanceId: 'p1', condition });
      fixture.detectChanges();
      fixture.detectChanges();
      expect(text('.status-applied-banner__tag')).toBe(tag);
      expect(text('.status-applied-banner__txt')).toBe(banner);
      expect(text('.status-chip')).toBe(tag);
    });
  }

  it('keeps the English text when the app is in English', () => {
    TestBed.inject(TranslateService).use('en');
    fixture.componentRef.setInput('pokemon', POKEMON);
    fixture.componentRef.setInput('incomingStatusApplied', { tick: 1, targetInstanceId: 'p1', condition: 'CONFUSED' });
    fixture.detectChanges();
    fixture.detectChanges();
    expect(text('.status-applied-banner__txt')).toBe('CONFUSED!');
  });
});
