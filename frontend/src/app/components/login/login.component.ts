import { Component, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { ApiService } from '../../services/api.service';

@Component({
  selector: 'app-login', standalone: true, imports: [FormsModule],
  template: `
    <div class="login-container">
      <h1>RévisIA</h1>
      <p class="subtitle">L'IA propose, l'enseignant décide</p>
      <form (ngSubmit)="onLogin()">
        <input [(ngModel)]="email" name="email" type="email" placeholder="Email" required />
        <input [(ngModel)]="password" name="password" type="password" placeholder="Mot de passe" required />
        <button type="submit" [disabled]="loading()">{{ loading() ? 'Connexion...' : 'Se connecter' }}</button>
        <p class="hint">Prof : prof&#64;revisia.fr / password</p>
        <p class="hint">Étudiant : etudiant1&#64;revisia.fr / password</p>
      </form>
      @if (error()) { <p class="error">{{ error() }}</p> }
    </div>
  `,
  styles: [`.login-container { max-width: 400px; margin: 100px auto; padding: 40px; background: white; border-radius: 12px; box-shadow: 0 4px 20px rgba(0,0,0,0.1); } h1 { color: #4f46e5; text-align: center; margin: 0; } .subtitle { text-align: center; color: #666; font-size: 13px; margin-bottom: 30px; } input { width: 100%; padding: 12px; margin-bottom: 15px; border: 1px solid #ddd; border-radius: 8px; font-size: 14px; } button { width: 100%; padding: 12px; background: #4f46e5; color: white; border: none; border-radius: 8px; font-size: 15px; cursor: pointer; } button:hover:not(:disabled) { background: #4338ca; } .hint { font-size: 12px; color: #888; text-align: center; margin: 5px 0; } .error { color: #dc2626; text-align: center; font-size: 13px; }`]
})
export class LoginComponent {
  email = ''; password = '';
  // signals : en mode "zoneless" (Angular 22), un signal modifié rafraîchit automatiquement la vue
  loading = signal(false); error = signal('');

  constructor(private api: ApiService, private router: Router) {
    // déjà connecté : on va directement à la page d'accueil du rôle
    if (api.isLoggedIn()) this.goHome();
  }

  onLogin() {
    this.loading.set(true); this.error.set('');
    this.api.login(this.email, this.password).subscribe({
      // réponse de auth-service : { token, tokenType, expiresInSeconds, user: { id, email, fullName, role } }
      next: (res) => { this.api.saveSession(res); this.goHome(); },
      error: (e) => {
        this.error.set(e.status === 0 ? 'Serveur injoignable (la gateway tourne-t-elle sur le port 8080 ?)' : 'Email ou mot de passe incorrect');
        this.loading.set(false);
      }
    });
  }

  private goHome() {
    this.router.navigate([this.api.role() === 'ENSEIGNANT' ? '/teacher/quizzes' : '/student/quizzes']);
  }
}
