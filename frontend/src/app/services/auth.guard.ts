import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { ApiService } from './api.service';

/** Bloque une page si l'utilisateur n'est pas connecté avec le bon rôle (le backend revérifie de toute façon). */
export function roleGuard(role: 'ENSEIGNANT' | 'ETUDIANT'): CanActivateFn {
  return () => {
    const api = inject(ApiService);
    return api.isLoggedIn() && api.role() === role ? true : inject(Router).createUrlTree(['/']);
  };
}
