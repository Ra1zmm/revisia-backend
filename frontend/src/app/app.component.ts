import { Component } from '@angular/core';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { ApiService } from './services/api.service';

/** Composant principal (racine) : barre de navigation + <router-outlet> où s'affichent les pages. */
@Component({
  selector: 'app-root',
  standalone: true,
  imports: [RouterOutlet, RouterLink, RouterLinkActive],
  templateUrl: './app.html',
  styleUrl: './app.css',
})
export class AppComponent {
  constructor(public api: ApiService, private router: Router) {}

  logout(): void {
    this.api.logout();
    this.router.navigate(['/']);
  }
}
