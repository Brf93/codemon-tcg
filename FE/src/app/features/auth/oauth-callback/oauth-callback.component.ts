import { ChangeDetectionStrategy, Component, OnInit, inject } from '@angular/core';
import { Location } from '@angular/common';
import { ActivatedRoute, Router } from '@angular/router';
import { catchError, of, tap } from 'rxjs';
import { TranslatePipe } from '@ngx-translate/core';
import {
  ACCESS_TOKEN_KEY,
  AuthService,
  LAUNCHER_ENTRY_KEY,
  PENDING_2FA_TOKEN_KEY,
  REFRESH_TOKEN_KEY,
} from '../shared/auth.service';

@Component({
  selector: 'app-oauth-callback',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [TranslatePipe],
  template: `
    <div class="min-h-screen flex flex-col items-center justify-center bg-gray-950 gap-4">
      <div class="w-10 h-10 border-4 border-blue-500 border-t-transparent rounded-full animate-spin"></div>
      <p class="text-gray-400 text-sm">{{ 'OAUTH.SIGNING_IN' | translate }}</p>
    </div>
  `,
})
export class OAuthCallbackComponent implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly location = inject(Location);
  private readonly router = inject(Router);
  private readonly authService = inject(AuthService);

  ngOnInit(): void {
    const error = this.route.snapshot.queryParams['error'];
    const rawFragment = this.route.snapshot.fragment;
    const fragment = new URLSearchParams(rawFragment ?? '');
    const verificationToken = fragment.get('2fa');
    const token = fragment.get('token');
    const refreshToken = fragment.get('refreshToken');

    // Los tokens salen de la barra de direcciones y del historial apenas se leen.
    if (rawFragment) {
      this.location.replaceState('/auth/callback');
    }

    if (error) {
      this.router.navigate(['/auth/login'], { queryParams: { error } });
      return;
    }

    if (verificationToken) {
      // La cuenta tiene segundo factor: falta el código en la pantalla de siempre.
      sessionStorage.setItem(PENDING_2FA_TOKEN_KEY, verificationToken);
      void this.router.navigate(['/auth/2fa'], { replaceUrl: true });
      return;
    }

    if (!token || !refreshToken) {
      this.router.navigate(['/auth/login']);
      return;
    }

    localStorage.setItem(ACCESS_TOKEN_KEY, token);
    localStorage.setItem(REFRESH_TOKEN_KEY, refreshToken);

    this.authService
      .getMe()
      .pipe(
        tap(user => this.authService.setCurrentUser(user)),
        catchError(() => of(null)),
      )
      .subscribe(() => {
        sessionStorage.setItem(LAUNCHER_ENTRY_KEY, 'true');
        void this.router.navigate(['/launcher/play'], { replaceUrl: true });
      });
  }
}
