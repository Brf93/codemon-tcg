import { ComponentFixture, TestBed } from '@angular/core/testing';
import { GameOverModalComponent } from './game-over-modal.component';
import { provideRouter } from '@angular/router';
import { provideTranslateService, TranslateService } from '@ngx-translate/core';
import { ComponentRef } from '@angular/core';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import es from '../../../../../../public/i18n/es.json';
import en from '../../../../../../public/i18n/en.json';

describe('GameOverModalComponent', () => {
  let fixture: ComponentFixture<GameOverModalComponent>;
  let component: GameOverModalComponent;
  let ref: ComponentRef<GameOverModalComponent>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [GameOverModalComponent],
      providers: [
        provideRouter([]),
        provideTranslateService(),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(GameOverModalComponent);
    ref = fixture.componentRef;
    ref.setInput('winnerId', 1);
    ref.setInput('reason', 'PRIZE_TAKEN');
    ref.setInput('myUserId', 1);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should be created', () => { expect(component).toBeTruthy(); });
  it('isWinner() is true when winnerId === myUserId', () => { expect(component.isWinner()).toBe(true); });
  it('isWinner() is false when ids differ', () => {
    ref.setInput('winnerId', 2);
    fixture.detectChanges();
    expect(component.isWinner()).toBe(false);
  });
  it('isRanked() is false for PVE default', () => { expect(component.isRanked()).toBe(false); });
  it('isRanked() is true when matchType is QUEUE', () => {
    ref.setInput('matchType', 'QUEUE');
    fixture.detectChanges();
    expect(component.isRanked()).toBe(true);
  });
  it('tells the player who conceded that they conceded', () => {
    ref.setInput('reason', 'CONCEDED');
    ref.setInput('winnerId', 2);
    fixture.detectChanges();
    expect(component.reasonLabel()).toBe('GAME.OVER.REASON_CONCEDED_YOU');
  });
  it('tells the winner that the opponent conceded', () => {
    ref.setInput('reason', 'CONCEDED');
    fixture.detectChanges();
    expect(component.reasonLabel()).toBe('GAME.OVER.REASON_CONCEDED');
  });
  // Reasons the server sends (GameEngine and VictoryConditionChecker).
  for (const [lang, texts] of Object.entries({ es, en })) {
    for (const reason of ['PRIZES', 'DECK_EMPTY', 'NO_POKEMON']) {
      it(`has a "${lang}" text for the reason ${reason}`, () => {
        const translate = TestBed.inject(TranslateService);
        translate.setTranslation(lang, texts);
        translate.use(lang);
        ref.setInput('reason', reason);
        expect(component.reasonLabel()).not.toBe(reason);
        expect(component.reasonLabel()).toBe((texts.GAME.OVER as Record<string, string>)[`REASON_${reason}`]);
      });
    }
  }
  it('shows the league through its translation key in ranked matches', () => {
    ref.setInput('matchType', 'QUEUE');
    ref.setInput('matchResult', {
      ratingAfter: 1541, ratingDelta: -16, leagueAfter: 'DIAMOND', awardedXp: 40,
    });
    fixture.detectChanges();
    const text = fixture.nativeElement.querySelector('.go-rewards').textContent;
    expect(text).toContain('PROFILE.INFO.LEAGUE.DIAMOND');
  });

  it('matchResult defaults to null', () => { expect(component.matchResult()).toBeNull(); });
});
