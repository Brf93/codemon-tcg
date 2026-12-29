import { Location } from '@angular/common';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { OAuthCallbackComponent } from './oauth-callback.component';
import { AuthService, ACCESS_TOKEN_KEY, REFRESH_TOKEN_KEY, LAUNCHER_ENTRY_KEY, PENDING_2FA_TOKEN_KEY } from '../shared/auth.service';
import { ActivatedRoute, Router, provideRouter } from '@angular/router';
import { provideTranslateService } from '@ngx-translate/core';
import { of, throwError } from 'rxjs';

function makeRoute(params: Record<string, string>, fragment: string | null = null) {
  return { snapshot: { queryParams: params, fragment } };
}

describe('OAuthCallbackComponent', () => {
  let fixture: ComponentFixture<OAuthCallbackComponent>;
  let authSpy: jasmine.SpyObj<AuthService>;
  let router: Router;

  function setup(queryParams: Record<string, string>, fragment: string | null = null) {
    authSpy = jasmine.createSpyObj<AuthService>('AuthService', ['getMe', 'setCurrentUser', 'logout']);
    authSpy.getMe.and.returnValue(of({ id: 1, username: 'ash' } as any));

    TestBed.configureTestingModule({
      imports: [OAuthCallbackComponent],
      providers: [
        provideRouter([]),
        provideTranslateService(),
        { provide: AuthService, useValue: authSpy },
        { provide: ActivatedRoute, useValue: makeRoute(queryParams, fragment) },
      ],
    });

    fixture = TestBed.createComponent(OAuthCallbackComponent);
    router = TestBed.inject(Router);
    spyOn(router, 'navigate').and.returnValue(Promise.resolve(true));
  }

  afterEach(() => {
    localStorage.removeItem(ACCESS_TOKEN_KEY);
    localStorage.removeItem(REFRESH_TOKEN_KEY);
    sessionStorage.removeItem(LAUNCHER_ENTRY_KEY);
  });

  it('navigates to login with error param when error is present', () => {
    setup({ error: 'access_denied' });
    fixture.detectChanges();
    expect(router.navigate).toHaveBeenCalledWith(
      ['/auth/login'], { queryParams: { error: 'access_denied' } }
    );
  });

  it('navigates to login when token is missing', () => {
    setup({});
    fixture.detectChanges();
    expect(router.navigate).toHaveBeenCalledWith(['/auth/login']);
  });

  it('sends accounts with second factor to the code screen without a session', () => {
    setup({}, '2fa=challenge-token');
    fixture.detectChanges();
    expect(sessionStorage.getItem(PENDING_2FA_TOKEN_KEY)).toBe('challenge-token');
    expect(localStorage.getItem(ACCESS_TOKEN_KEY)).toBeNull();
    expect(router.navigate).toHaveBeenCalledWith(['/auth/2fa'], { replaceUrl: true });
    sessionStorage.removeItem(PENDING_2FA_TOKEN_KEY);
  });

  it('stores tokens and navigates to launcher on success', () => {
    setup({}, 'token=acc&refreshToken=ref');
    fixture.detectChanges();
    expect(localStorage.getItem(ACCESS_TOKEN_KEY)).toBe('acc');
    expect(authSpy.setCurrentUser).toHaveBeenCalled();
    expect(router.navigate).toHaveBeenCalledWith(['/launcher/play'], { replaceUrl: true });
  });

  it('removes the tokens from the address and history', () => {
    setup({}, 'token=acc&refreshToken=ref');
    const location = TestBed.inject(Location);
    const replaceState = spyOn(location, 'replaceState');
    fixture.detectChanges();
    expect(replaceState).toHaveBeenCalledWith('/auth/callback');
  });

  it('still navigates to launcher when getMe errors', () => {
    setup({}, 'token=acc&refreshToken=ref');
    authSpy.getMe.and.returnValue(throwError(() => new Error('fail')));
    fixture.detectChanges();
    expect(router.navigate).toHaveBeenCalledWith(['/launcher/play'], { replaceUrl: true });
  });
});
